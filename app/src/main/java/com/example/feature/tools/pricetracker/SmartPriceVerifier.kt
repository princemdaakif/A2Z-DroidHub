package com.example.feature.tools.pricetracker

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

enum class PriceVerificationDecision {
    CONFIRMED,
    NEEDS_REVERIFY,
    REJECTED
}

data class PriceVerificationOutcome(
    val decision: PriceVerificationDecision,
    val nextPendingPrice: Double?,
    val reason: String
)

data class TextWatchOutcome(
    val triggered: Boolean,
    val matchedKeyword: String = "",
    val snippet: String = ""
)

/**
 * Smart anti-false-alarm verifier, custom webpage text watcher, and visual
 * CSS selector builder for universal price & availability tracking.
 */
object SmartPriceVerifier {

    const val MAX_DROP_FRACTION_BEFORE_REVERIFY = 0.60 // >60% drop held for second confirmation
    const val MAX_SPIKE_MULTIPLIER_BEFORE_REVERIFY = 3.0 // >200% jump held for second confirmation
    const val REVERIFY_AGREEMENT_TOLERANCE = 0.05 // 5% agreement confirms an unusual change

    fun evaluatePriceReading(
        previousPrice: Double?,
        candidatePrice: Double?,
        pendingVerifyPrice: Double?,
        smartGuardEnabled: Boolean
    ): PriceVerificationOutcome {
        if (candidatePrice == null || !candidatePrice.isFinite() || candidatePrice <= 0.0) {
            return PriceVerificationOutcome(
                decision = PriceVerificationDecision.REJECTED,
                nextPendingPrice = pendingVerifyPrice,
                reason = "Invalid or zero price reading ignored"
            )
        }
        if (!smartGuardEnabled || previousPrice == null || !previousPrice.isFinite() || previousPrice <= 0.0) {
            return PriceVerificationOutcome(
                decision = PriceVerificationDecision.CONFIRMED,
                nextPendingPrice = null,
                reason = "Confirmed"
            )
        }

        val isSharpDrop = candidatePrice < previousPrice * (1.0 - MAX_DROP_FRACTION_BEFORE_REVERIFY)
        val isSharpSpike = candidatePrice > previousPrice * MAX_SPIKE_MULTIPLIER_BEFORE_REVERIFY
        if (!isSharpDrop && !isSharpSpike) {
            return PriceVerificationOutcome(
                decision = PriceVerificationDecision.CONFIRMED,
                nextPendingPrice = null,
                reason = "Verified"
            )
        }

        if (pendingVerifyPrice != null && pendingVerifyPrice > 0.0) {
            val diffRatio = abs(candidatePrice - pendingVerifyPrice) / max(1.0, pendingVerifyPrice)
            if (diffRatio <= REVERIFY_AGREEMENT_TOLERANCE) {
                return PriceVerificationOutcome(
                    decision = PriceVerificationDecision.CONFIRMED,
                    nextPendingPrice = null,
                    reason = "Confirmed on re-verification"
                )
            }
        }

        val label = if (isSharpDrop) "drop" else "jump"
        return PriceVerificationOutcome(
            decision = PriceVerificationDecision.NEEDS_REVERIFY,
            nextPendingPrice = candidatePrice,
            reason = "Unusual $label held for re-verification"
        )
    }

    fun evaluateCustomTextChange(
        previousText: String,
        currentText: String,
        watchEnabled: Boolean,
        keyword: String
    ): TextWatchOutcome {
        if (!watchEnabled) return TextWatchOutcome(triggered = false)
        val cleanCurrent = normalizeText(currentText)
        if (cleanCurrent.isBlank()) return TextWatchOutcome(triggered = false)
        val cleanPrevious = normalizeText(previousText)
        val cleanKeyword = normalizeText(keyword)
        val snippet = currentText.trim().replace(Regex("\\s+"), " ").take(120)

        return if (cleanKeyword.isNotBlank()) {
            val nowMatches = cleanCurrent.contains(cleanKeyword)
            val previouslyMatched = cleanPrevious.contains(cleanKeyword)
            if (nowMatches && !previouslyMatched) {
                TextWatchOutcome(
                    triggered = true,
                    matchedKeyword = keyword.trim(),
                    snippet = snippet
                )
            } else {
                TextWatchOutcome(triggered = false, snippet = snippet)
            }
        } else {
            if (cleanPrevious.isNotBlank() && cleanPrevious != cleanCurrent) {
                TextWatchOutcome(
                    triggered = true,
                    matchedKeyword = "",
                    snippet = snippet
                )
            } else {
                TextWatchOutcome(triggered = false, snippet = snippet)
            }
        }
    }

    private fun normalizeText(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").lowercase()

    fun isDeviceOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(active) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        }.getOrDefault(true)
    }

    /**
     * Generates safe JavaScript that reads text & candidate price from a user-picked CSS selector.
     */
    fun buildSelectorExtractionJs(cssSelector: String): String {
        val quoted = JSONObject.quote(cssSelector.trim())
        return """
            (function() {
              try {
                var sel = $quoted;
                if (!sel) return JSON.stringify({ text: '', price: '', found: false });
                var el = document.querySelector(sel);
                if (!el) return JSON.stringify({ text: '', price: '', found: false });
                var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                var m = txt.replace(/,/g, '').match(/(\d+(?:\.\d{1,2})?)/);
                var p = m ? m[1] : '';
                return JSON.stringify({ text: txt.slice(0, 240), price: p, found: true });
              } catch (e) {
                return JSON.stringify({ text: '', price: '', found: false });
              }
            })();
        """.trimIndent()
    }

    /**
     * Installs an interactive tap-to-pick overlay in WebView. Tapping any visible element
     * highlights it, builds a compact CSS selector, and forwards { selector, text, price }
     * to the injected Kotlin JS bridge (`window.__a2zPickerBridge.onElementPicked`).
     */
    val VISUAL_PICKER_ENABLE_JS: String = """
        (function() {
          try {
            if (window.__a2zPickerActive) return;
            window.__a2zPickerActive = true;
            var prevEl = null;
            var prevOutline = '';
            function cssEscapeSafe(str) {
              return (str || '').replace(/([!"#$%&'()*+,.\/:;<=>?@[\\\]^`{|}~])/g, '\\$1');
            }
            function buildSelector(el) {
              if (!el || el.nodeType !== 1) return '';
              if (el.id && el.id.length < 48 && !/\d{5,}/.test(el.id)) {
                return '#' + cssEscapeSafe(el.id);
              }
              var itemprop = el.getAttribute('itemprop');
              if (itemprop) return el.tagName.toLowerCase() + '[itemprop="' + itemprop + '"]';
              var testid = el.getAttribute('data-testid');
              if (testid && testid.length < 48) return '[data-testid="' + testid + '"]';
              var parts = [];
              var cur = el;
              var depth = 0;
              while (cur && cur.nodeType === 1 && cur.tagName.toLowerCase() !== 'body' && depth < 4) {
                var seg = cur.tagName.toLowerCase();
                if (cur.id && cur.id.length < 40 && !/\d{5,}/.test(cur.id)) {
                  seg = '#' + cssEscapeSafe(cur.id);
                  parts.unshift(seg);
                  break;
                }
                var cls = (typeof cur.className === 'string' ? cur.className : '')
                  .trim().split(/\s+/)
                  .filter(function(c) { return c.length >= 2 && c.length <= 28 && !/\d{4,}/.test(c); })
                  .slice(0, 2);
                if (cls.length) seg += '.' + cls.map(cssEscapeSafe).join('.');
                var parent = cur.parentElement;
                if (parent) {
                  var same = Array.prototype.filter.call(parent.children, function(s) { return s.tagName === cur.tagName; });
                  if (same.length > 1) seg += ':nth-of-type(' + (same.indexOf(cur) + 1) + ')';
                }
                parts.unshift(seg);
                cur = parent;
                depth++;
              }
              return parts.join(' > ');
            }
            window.__a2zPickerHandler = function(ev) {
              if (!window.__a2zPickerActive) return;
              ev.preventDefault();
              ev.stopPropagation();
              var el = ev.target;
              if (!el || el.nodeType !== 1) return;
              if (prevEl) { try { prevEl.style.outline = prevOutline; } catch (_) {} }
              prevEl = el;
              prevOutline = el.style.outline || '';
              el.style.outline = '3px solid #22D3EE';
              var sel = buildSelector(el);
              var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
              var m = txt.replace(/,/g, '').match(/(\d+(?:\.\d{1,2})?)/);
              var price = m ? m[1] : '';
              var payload = JSON.stringify({ selector: sel, text: txt.slice(0, 220), price: price });
              if (window.__a2zPickerBridge && window.__a2zPickerBridge.onElementPicked) {
                window.__a2zPickerBridge.onElementPicked(payload);
              }
            };
            document.addEventListener('click', window.__a2zPickerHandler, true);
          } catch (e) {}
        })();
    """.trimIndent()

    val VISUAL_PICKER_DISABLE_JS: String = """
        (function() {
          try {
            window.__a2zPickerActive = false;
            if (window.__a2zPickerHandler) {
              document.removeEventListener('click', window.__a2zPickerHandler, true);
              window.__a2zPickerHandler = null;
            }
          } catch (e) {}
        })();
    """.trimIndent()

    fun formatCheckIntervalLabel(minutes: Int): String = when {
        minutes <= 0 -> "Global"
        minutes < 60 -> "$minutes min"
        minutes == 60 -> "1 hour"
        else -> "${minutes / 60} hours"
    }
}
