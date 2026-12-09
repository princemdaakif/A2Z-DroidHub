package com.example.feature.tools.edgepanel

import com.example.data.local.ClipItem
import com.example.data.local.FavoriteContact
import com.example.data.local.PinnedApp
import java.util.Locale

/**
 * Pure Kotlin domain helpers for Edge Panel caps, contact normalization,
 * floating calculator evaluation, and unit conversion (covered by JVM unit tests).
 */
object EdgePanelDomain {

    const val MAX_PINNED_APPS = 20
    const val MAX_FAVORITE_CONTACTS = 8
    const val MAX_CLIP_ITEMS = 30

    fun clampPinnedApps(apps: List<PinnedApp>): List<PinnedApp> =
        apps.distinctBy { it.packageName }
            .take(MAX_PINNED_APPS)
            .mapIndexed { idx, app -> app.copy(sortOrder = idx) }

    fun reorderPinnedApp(apps: List<PinnedApp>, index: Int, moveUp: Boolean): List<PinnedApp> {
        val list = apps.toMutableList()
        val target = if (moveUp) index - 1 else index + 1
        if (index !in list.indices || target !in list.indices) return list
        val item = list.removeAt(index)
        list.add(target, item)
        return clampPinnedApps(list)
    }

    fun clampFavoriteContacts(contacts: List<FavoriteContact>): List<FavoriteContact> =
        contacts.distinctBy { it.id }
            .take(MAX_FAVORITE_CONTACTS)
            .mapIndexed { idx, c -> c.copy(sortOrder = idx) }

    fun trimClipItems(items: List<ClipItem>): List<ClipItem> {
        val sorted = items.sortedWith(compareByDescending<ClipItem> { it.pinned }.thenByDescending { it.timestampMs })
        if (sorted.size <= MAX_CLIP_ITEMS) return sorted
        val pinned = sorted.filter { it.pinned }
        val unpinnedRoom = (MAX_CLIP_ITEMS - pinned.size).coerceAtLeast(0)
        return (pinned + sorted.filterNot { it.pinned }.take(unpinnedRoom)).take(MAX_CLIP_ITEMS)
    }

    fun normalizePhoneDigits(raw: String): String {
        val trimmed = raw.trim()
        val digits = buildString {
            trimmed.forEach { ch -> if (ch.isDigit()) append(ch) }
        }
        return when {
            digits.startsWith("00") && digits.length > 4 -> digits.drop(2)
            digits.length == 10 -> digits
            else -> digits
        }
    }

    fun evaluateCalculatorExpression(expression: String): String {
        val cleaned = expression
            .replace('×', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .replace(" ", "")
        if (cleaned.isBlank()) return "0"
        return runCatching {
            val parser = object {
                var pos = -1
                var ch = 0

                fun nextChar() {
                    ch = if (++pos < cleaned.length) cleaned[pos].code else -1
                }

                fun eat(charToEat: Int): Boolean {
                    while (ch == ' '.code) nextChar()
                    if (ch == charToEat) {
                        nextChar()
                        return true
                    }
                    return false
                }

                fun parse(): Double {
                    nextChar()
                    val x = parseExpression()
                    if (pos < cleaned.length) error("Unexpected character")
                    return x
                }

                fun parseExpression(): Double {
                    var x = parseTerm()
                    while (true) {
                        x = when {
                            eat('+'.code) -> x + parseTerm()
                            eat('-'.code) -> x - parseTerm()
                            else -> return x
                        }
                    }
                }

                fun parseTerm(): Double {
                    var x = parseFactor()
                    while (true) {
                        x = when {
                            eat('*'.code) -> x * parseFactor()
                            eat('/'.code) -> {
                                val d = parseFactor()
                                if (d == 0.0) error("Divide by zero")
                                x / d
                            }
                            eat('%'.code) -> x % parseFactor()
                            else -> return x
                        }
                    }
                }

                fun parseFactor(): Double {
                    if (eat('+'.code)) return parseFactor()
                    if (eat('-'.code)) return -parseFactor()
                    var x: Double
                    val startPos = pos
                    if (eat('('.code)) {
                        x = parseExpression()
                        if (!eat(')'.code)) error("Missing ')'")
                    } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                        while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                        x = cleaned.substring(startPos, pos).toDouble()
                    } else {
                        error("Syntax error")
                    }
                    return x
                }
            }
            val result = parser.parse()
            if (result.isNaN() || result.isInfinite()) {
                "Error"
            } else if (result == result.toLong().toDouble()) {
                result.toLong().toString()
            } else {
                String.format(Locale.US, "%.6f", result).trimEnd('0').trimEnd('.')
            }
        }.getOrDefault("Error")
    }

    fun convertUnit(category: String, value: Double, fromUnit: String, toUnit: String): Double {
        if (fromUnit == toUnit) return value
        return when (category) {
            "Length" -> {
                val meters = when (fromUnit) {
                    "km" -> value * 1000.0
                    "cm" -> value / 100.0
                    "ft" -> value * 0.3048
                    "in" -> value * 0.0254
                    else -> value
                }
                when (toUnit) {
                    "km" -> meters / 1000.0
                    "cm" -> meters * 100.0
                    "ft" -> meters / 0.3048
                    "in" -> meters / 0.0254
                    else -> meters
                }
            }
            "Weight" -> {
                val kg = when (fromUnit) {
                    "g" -> value / 1000.0
                    "lb" -> value * 0.45359237
                    else -> value
                }
                when (toUnit) {
                    "g" -> kg * 1000.0
                    "lb" -> kg / 0.45359237
                    else -> kg
                }
            }
            "Temp" -> {
                val c = when (fromUnit) {
                    "°F" -> (value - 32.0) * 5.0 / 9.0
                    "K" -> value - 273.15
                    else -> value
                }
                when (toUnit) {
                    "°F" -> c * 9.0 / 5.0 + 32.0
                    "K" -> c + 273.15
                    else -> c
                }
            }
            "Data" -> {
                val mb = when (fromUnit) {
                    "KB" -> value / 1024.0
                    "GB" -> value * 1024.0
                    else -> value
                }
                when (toUnit) {
                    "KB" -> mb * 1024.0
                    "GB" -> mb / 1024.0
                    else -> mb
                }
            }
            else -> value
        }
    }
}
