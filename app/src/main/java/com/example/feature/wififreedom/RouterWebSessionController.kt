package com.example.feature.wififreedom

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.http.SslCertificate
import android.net.http.SslError
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.JsResult
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.feature.wififreedom.adapters.GponGatewayAdapter
import com.example.feature.wififreedom.adapters.WebDomEvaluationSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URI
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

data class WebSessionUiState(
    val currentUrl: String = "",
    val progress: Int = 0,
    val loadError: String? = null,
    val blockedExternalHost: String? = null,
    val manualLoginNotice: String? = null,
    val pendingSslCert: CertificateTrustInfo? = null,
    val pendingHttpAuthRealm: String? = null,
    val loginPhase: WebLoginPhase = WebLoginPhase.IDLE,
    val lastSnapshot: WebDomEvaluationSnapshot? = null,
    val autoMapEnabled: Boolean = true,
    val lastAutoMapNote: String = ""
)

/**
 * Holds a single live in-app WebView session for the lifetime of Universal WiFi Freedom.
 * - Preserves cookies, frames, and authenticated DOM state while navigating native screens.
 * - Scopes all HTTP/HTTPS navigation and sub-requests strictly to local/private router addresses.
 * - Fills user-provided credentials at most once per login action and ONLY when the active
 *   WebView URL matches the router's own address. Never guesses passwords or logs secrets.
 */
class RouterWebSessionController(
    private val context: Context,
    private val isCertificateApproved: suspend (String, String) -> Boolean,
    private val onApproveCertificate: suspend (CertificateTrustInfo) -> Unit,
    private val onPageLoggedIn: (WebDomEvaluationSnapshot) -> Unit,
    private val onLoginErrorDetected: (String) -> Unit,
    private val onPageInspected: (WebDomEvaluationSnapshot) -> Unit = {}
) {
    private val _state = MutableStateFlow(WebSessionUiState())
    val state: StateFlow<WebSessionUiState> = _state.asStateFlow()

    private var webView: WebView? = null
    private var pendingSslHandler: SslErrorHandler? = null
    private var pendingHttpAuthHandler: HttpAuthHandler? = null
    private var expectedHost: String = ""
    private var boundNetwork: Network? = null

    private var pendingUser: String = ""
    private var pendingPass: String = ""
    private var shouldAttemptAutoFill: Boolean = false
    private var autoFillDispatchedForAttempt: Boolean = false
    private var autoMapEnabled: Boolean = true

    private var pageFinishSignal: CompletableDeferred<String>? = null

    fun setAutoMapEnabled(enabled: Boolean) {
        autoMapEnabled = enabled
        _state.update {
            it.copy(
                autoMapEnabled = enabled,
                lastAutoMapNote = if (enabled) "Auto-map active" else "Auto-map paused"
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(): WebView {
        webView?.let { return it }
        val wv = WebView(context)
        wv.apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setInitialScale(0)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            @Suppress("DEPRECATION")
            settings.databaseEnabled = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT

            runCatching {
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(wv, true)
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    _state.update { it.copy(progress = newProgress) }
                }

                override fun onJsAlert(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?
                ): Boolean {
                    if (!message.isNullOrBlank()) {
                        _state.update { it.copy(manualLoginNotice = message.take(180)) }
                    }
                    result?.confirm()
                    return true
                }

                override fun onJsConfirm(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?
                ): Boolean {
                    // Never silently confirm destructive router actions triggered unexpectedly.
                    result?.cancel()
                    if (!message.isNullOrBlank()) {
                        _state.update { it.copy(manualLoginNotice = message.take(180)) }
                    }
                    return true
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return true
                    val urlStr = uri.toString()
                    if (urlStr.equals("about:blank", ignoreCase = true) ||
                        urlStr.startsWith("javascript:", ignoreCase = true)
                    ) {
                        return false
                    }
                    if (!isAllowedRouterUrl(urlStr, expectedHost)) {
                        val hostLabel = uri.host?.ifBlank { urlStr } ?: urlStr
                        _state.update { it.copy(blockedExternalHost = hostLabel) }
                        return true
                    }
                    if (request.isForMainFrame) {
                        _state.update { it.copy(blockedExternalHost = null, currentUrl = urlStr) }
                    } else {
                        _state.update { it.copy(blockedExternalHost = null) }
                    }
                    return false
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val urlStr = request?.url?.toString().orEmpty()
                    if (urlStr.startsWith("http://", ignoreCase = true) || urlStr.startsWith("https://", ignoreCase = true)) {
                        if (!isAllowedRouterUrl(urlStr, expectedHost)) {
                            return WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                403,
                                "Blocked external request",
                                emptyMap(),
                                ByteArrayInputStream(ByteArray(0))
                            )
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    runCatching { CookieManager.getInstance().flush() }
                    val resolvedUrl = url ?: view?.url.orEmpty()
                    if (resolvedUrl.isNotBlank() && !resolvedUrl.equals("about:blank", ignoreCase = true)) {
                        _state.update { it.copy(currentUrl = resolvedUrl, loadError = null) }
                    }
                    view?.requestLayout()
                    pageFinishSignal?.complete(resolvedUrl)
                    handlePageLoaded(view ?: return, resolvedUrl)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        val desc = error?.description?.toString().orEmpty().ifBlank { "unreachable" }
                        _state.update {
                            it.copy(
                                loadError = "Router page did not load ($desc).",
                                loginPhase = if (it.loginPhase == WebLoginPhase.LOADING_PAGE) WebLoginPhase.FAILED else it.loginPhase
                            )
                        }
                        pageFinishSignal?.complete("")
                    }
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: SslError?
                ) {
                    if (handler == null) return
                    val host = error?.url?.let { RouterDiscoveryEngine.sanitizeGatewayHost(it) }
                        ?.ifBlank { expectedHost } ?: expectedHost
                    val x509 = extractX509Cert(error?.certificate)
                    val fp = x509?.let { RouterDiscoveryEngine.formatSha256Fingerprint(it.encoded) }
                        ?: "Unavailable"
                    val certInfo = CertificateTrustInfo(
                        host = host,
                        port = 443,
                        sha256Fingerprint = fp,
                        subject = x509?.subjectX500Principal?.name ?: host,
                        issuer = x509?.issuerX500Principal?.name ?: "Self-signed router certificate",
                        validFrom = x509?.notBefore?.toString().orEmpty(),
                        validUntil = x509?.notAfter?.toString().orEmpty(),
                        isTrustedBySystem = false
                    )
                    pendingSslHandler = handler
                    _state.update { it.copy(pendingSslCert = certInfo) }
                }

                override fun onReceivedHttpAuthRequest(
                    view: WebView?,
                    handler: HttpAuthHandler?,
                    host: String?,
                    realm: String?
                ) {
                    if (handler == null) return
                    val cleanPageHost = host ?: expectedHost
                    if (shouldAttemptAutoFill &&
                        !autoFillDispatchedForAttempt &&
                        pendingUser.isNotBlank() &&
                        isHostMatch(cleanPageHost, expectedHost)
                    ) {
                        autoFillDispatchedForAttempt = true
                        handler.proceed(pendingUser, pendingPass)
                        clearPendingCredentialsFromMemory()
                        return
                    }
                    pendingHttpAuthHandler = handler
                    _state.update { it.copy(pendingHttpAuthRealm = realm ?: cleanPageHost.ifBlank { "Router" }) }
                }
            }
        }
        webView = wv
        return wv
    }

    fun bindWifiNetwork(network: Network?) {
        boundNetwork = network
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { cm?.bindProcessToNetwork(network) }
    }

    fun unbindWifiNetwork() {
        boundNetwork = null
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { cm?.bindProcessToNetwork(null) }
    }

    suspend fun approveSslError(certInfo: CertificateTrustInfo) {
        onApproveCertificate(certInfo)
        val handler = pendingSslHandler
        pendingSslHandler = null
        _state.update { it.copy(pendingSslCert = null) }
        handler?.proceed()
    }

    fun rejectSslError() {
        val handler = pendingSslHandler
        pendingSslHandler = null
        _state.update {
            it.copy(
                pendingSslCert = null,
                loadError = "Certificate rejected.",
                loginPhase = WebLoginPhase.FAILED
            )
        }
        handler?.cancel()
    }

    fun submitHttpAuth(username: String, password: String) {
        val handler = pendingHttpAuthHandler
        pendingHttpAuthHandler = null
        _state.update { it.copy(pendingHttpAuthRealm = null) }
        handler?.proceed(username, password)
    }

    fun cancelHttpAuth() {
        val handler = pendingHttpAuthHandler
        pendingHttpAuthHandler = null
        _state.update { it.copy(pendingHttpAuthRealm = null, loginPhase = WebLoginPhase.AWAITING_MANUAL_LOGIN) }
        handler?.cancel()
    }

    fun openPortalOnly(targetUrl: String, wifiNetwork: Network?) {
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(targetUrl)
        if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(host)) return
        expectedHost = host
        bindWifiNetwork(wifiNetwork)
        val wv = getOrCreateWebView()
        runCatching {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        }
        if (_state.value.currentUrl.isBlank() || !isHostMatch(_state.value.currentUrl, host)) {
            _state.update { it.copy(currentUrl = targetUrl, loadError = null, manualLoginNotice = null) }
            wv.loadUrl(targetUrl)
        }
    }

    /**
     * Begins a single-shot WebView login for ANY router:
     * - Loads the router's own URL on Wi-Fi.
     * - Once loaded, verifies URL matches [expectedHost], fills user-entered credentials and submits ONCE.
     * - If the form isn't recognized, prompts the user to log in manually inside the WebView.
     */
    fun startLogin(
        targetUrl: String,
        routerHost: String,
        username: String,
        password: String,
        wifiNetwork: Network?
    ) {
        val cleanHost = RouterDiscoveryEngine.sanitizeGatewayHost(routerHost)
        if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(cleanHost)) {
            _state.update { it.copy(loginPhase = WebLoginPhase.FAILED) }
            onLoginErrorDetected("Only private router addresses can be opened.")
            return
        }
        expectedHost = cleanHost
        bindWifiNetwork(wifiNetwork)
        pendingUser = username
        pendingPass = password
        shouldAttemptAutoFill = true
        autoFillDispatchedForAttempt = false

        _state.update {
            it.copy(
                currentUrl = targetUrl,
                loadError = null,
                blockedExternalHost = null,
                manualLoginNotice = null,
                loginPhase = WebLoginPhase.LOADING_PAGE
            )
        }

        val wv = getOrCreateWebView()
        wv.loadUrl(targetUrl)
    }

    private fun handlePageLoaded(wv: WebView, loadedUrl: String) {
        if (!isHostAuthorizedForCredentialFill(loadedUrl, expectedHost)) return

        wv.evaluateJavascript(buildDomInspectScript()) { raw ->
            val snap = GponGatewayAdapter.parseDomSnapshotJson(raw.orEmpty())
            if (snap != null) {
                _state.update { it.copy(lastSnapshot = snap) }
                if (snap.isLikelyLoggedIn) {
                    shouldAttemptAutoFill = false
                    clearPendingCredentialsFromMemory()
                    val firstLogin = _state.value.loginPhase != WebLoginPhase.LOGGED_IN
                    _state.update {
                        it.copy(
                            loginPhase = WebLoginPhase.LOGGED_IN,
                            manualLoginNotice = null
                        )
                    }
                    if (firstLogin || autoMapEnabled) {
                        onPageInspected(snap)
                        if (autoMapEnabled && snap.mappedPages.isNotEmpty()) {
                            _state.update { it.copy(lastAutoMapNote = "Mapped ${snap.mappedPages.last().pagePath}") }
                        }
                    }
                    if (firstLogin) {
                        onPageLoggedIn(snap)
                    }
                    return@evaluateJavascript
                }
                if (autoMapEnabled) {
                    onPageInspected(snap)
                }
                if (snap.hasLoginError && autoFillDispatchedForAttempt) {
                    shouldAttemptAutoFill = false
                    clearPendingCredentialsFromMemory()
                    val msg = snap.loginErrorMessage.ifBlank { "Router rejected username or password." }
                    _state.update {
                        it.copy(
                            loginPhase = WebLoginPhase.AWAITING_MANUAL_LOGIN,
                            manualLoginNotice = "$msg Log in below if needed."
                        )
                    }
                    onLoginErrorDetected(msg)
                    return@evaluateJavascript
                }
            }

            if (shouldAttemptAutoFill && !autoFillDispatchedForAttempt && pendingUser.isNotBlank()) {
                val fillScript = buildCredentialFillScript(expectedHost, pendingUser, pendingPass)
                if (fillScript == null) {
                    shouldAttemptAutoFill = false
                    clearPendingCredentialsFromMemory()
                    onLoginErrorDetected("WebView host did not match router address.")
                    return@evaluateJavascript
                }
                autoFillDispatchedForAttempt = true
                // Immediately drop credentials from Kotlin memory after injecting into JS call
                clearPendingCredentialsFromMemory()
                wv.evaluateJavascript(fillScript) { fillRaw ->
                    val fillObj = runCatching {
                        val unwrapped = if (fillRaw != null && fillRaw.startsWith("\"") && fillRaw.endsWith("\"")) {
                            JSONObject("{\"v\":$fillRaw}").getString("v")
                        } else {
                            fillRaw.orEmpty()
                        }
                        JSONObject(unwrapped)
                    }.getOrNull()
                    when (fillObj?.optString("status")) {
                        "submitted" -> {
                            _state.update { it.copy(manualLoginNotice = null) }
                        }
                        "no_form" -> {
                            shouldAttemptAutoFill = false
                            _state.update {
                                it.copy(
                                    loginPhase = WebLoginPhase.AWAITING_MANUAL_LOGIN,
                                    manualLoginNotice = "Login form wasn't recognised automatically. Please sign in by hand below."
                                )
                            }
                            onLoginErrorDetected("Could not find login form automatically — log in manually on the router page.")
                        }
                        "host_mismatch" -> {
                            shouldAttemptAutoFill = false
                            _state.update { it.copy(loginPhase = WebLoginPhase.FAILED) }
                            onLoginErrorDetected("Blocked credential fill because page address changed.")
                        }
                    }
                }
            } else if (autoFillDispatchedForAttempt && snap != null && snap.hasLoginForm && snap.loginErrorMessage.isBlank()) {
                // Login form reloaded after submit — show manual prompt so user sees the page cleanly
                shouldAttemptAutoFill = false
                _state.update {
                    it.copy(
                        loginPhase = WebLoginPhase.AWAITING_MANUAL_LOGIN,
                        manualLoginNotice = "Router stayed on the login page. Check your details or log in below."
                    )
                }
                onLoginErrorDetected("Router stayed on the login page. Check username/password or finish logging in on the web page.")
            }
        }
    }

    suspend fun inspectCurrentDom(): WebDomEvaluationSnapshot? = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext null
        val deferred = CompletableDeferred<WebDomEvaluationSnapshot?>()
        wv.evaluateJavascript(buildDomInspectScript()) { raw ->
            val snap = GponGatewayAdapter.parseDomSnapshotJson(raw.orEmpty())
            if (snap != null) {
                _state.update { it.copy(lastSnapshot = snap) }
                onPageInspected(snap)
            }
            deferred.complete(snap)
        }
        withTimeoutOrNull(3_000L) { deferred.await() }
    }

    suspend fun navigateToMenuDestination(dest: WebMenuDestination): WebDomEvaluationSnapshot? =
        withContext(Dispatchers.Main) {
            val wv = webView ?: return@withContext null
            val url = dest.url.trim()
            if (url.isNotBlank() && !isAllowedRouterUrl(url, expectedHost)) return@withContext null
            val signal = CompletableDeferred<String>()
            pageFinishSignal = signal
            val script = buildNavigateMenuScript(dest.docKey, url, dest.domId)
            val evalDone = CompletableDeferred<Unit>()
            wv.evaluateJavascript(script) { evalDone.complete(Unit) }
            withTimeoutOrNull(1_500L) { evalDone.await() }
            withTimeoutOrNull(3_000L) { signal.await() }
            delay(350)
            inspectCurrentDom()
        }

    suspend fun applyWifiFormAndVerify(
        wifiForm: RouterWifiSummary,
        newSsid: String,
        newPassword: String?
    ): Pair<Boolean, WebDomEvaluationSnapshot?> = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext (false to null)
        if (!isHostAuthorizedForCredentialFill(wv.url, expectedHost)) {
            return@withContext (false to null)
        }
        val script = buildApplyWifiFormScript(
            expectedHost = expectedHost,
            formIndex = wifiForm.formIndex,
            docKey = wifiForm.docKey,
            ssidField = wifiForm.ssidFieldName,
            passwordField = wifiForm.passwordFieldName,
            newSsid = newSsid,
            newPassword = newPassword
        ) ?: return@withContext (false to null)

        val signal = CompletableDeferred<String>()
        pageFinishSignal = signal
        val submitted = CompletableDeferred<Boolean>()
        wv.evaluateJavascript(script) { raw ->
            val ok = raw?.contains("submitted") == true
            submitted.complete(ok)
        }
        val didSubmit = withTimeoutOrNull(2_000L) { submitted.await() } == true
        if (!didSubmit) return@withContext (false to null)

        withTimeoutOrNull(4_000L) { signal.await() }
        delay(500)
        val readback = inspectCurrentDom()
        val verified = readback?.wifiSummary?.ssid == newSsid
        (verified to readback)
    }

    suspend fun triggerRebootAndVerify(docKey: String, selector: String): Boolean =
        withContext(Dispatchers.Main) {
            val wv = webView ?: return@withContext false
            if (!isHostAuthorizedForCredentialFill(wv.url, expectedHost)) return@withContext false
            val script = buildClickRebootScript(expectedHost, docKey, selector) ?: return@withContext false
            val done = CompletableDeferred<Boolean>()
            wv.evaluateJavascript(script) { raw ->
                done.complete(raw?.contains("clicked") == true)
            }
            withTimeoutOrNull(2_000L) { done.await() } == true
        }

    suspend fun applyGenericFormAndVerify(
        form: MappedGenericForm,
        valuesByFieldName: Map<String, String>
    ): Pair<Boolean, WebDomEvaluationSnapshot?> = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext (false to null)
        if (!isHostAuthorizedForCredentialFill(wv.url, expectedHost)) {
            return@withContext (false to null)
        }
        val script = buildApplyGenericFormScript(
            expectedHost = expectedHost,
            docKey = form.docKey,
            formIndex = form.formIndex,
            valuesByFieldName = valuesByFieldName
        ) ?: return@withContext (false to null)

        val signal = CompletableDeferred<String>()
        pageFinishSignal = signal
        val submitted = CompletableDeferred<Boolean>()
        wv.evaluateJavascript(script) { raw ->
            submitted.complete(raw?.contains("submitted") == true)
        }
        val didSubmit = withTimeoutOrNull(2_500L) { submitted.await() } == true
        if (!didSubmit) return@withContext (false to null)

        withTimeoutOrNull(4_000L) { signal.await() }
        delay(500)
        (true to inspectCurrentDom())
    }

    suspend fun clickElementAndVerify(
        docKey: String,
        selector: String
    ): Pair<Boolean, WebDomEvaluationSnapshot?> = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext (false to null)
        if (!isHostAuthorizedForCredentialFill(wv.url, expectedHost)) {
            return@withContext (false to null)
        }
        val script = buildClickElementScript(expectedHost, docKey, selector) ?: return@withContext (false to null)
        val signal = CompletableDeferred<String>()
        pageFinishSignal = signal
        val clicked = CompletableDeferred<Boolean>()
        wv.evaluateJavascript(script) { raw ->
            clicked.complete(raw?.contains("clicked") == true)
        }
        if (withTimeoutOrNull(2_000L) { clicked.await() } != true) return@withContext (false to null)
        withTimeoutOrNull(3_500L) { signal.await() }
        delay(450)
        (true to inspectCurrentDom())
    }

    suspend fun applyAdminPasswordAndVerify(
        form: MappedAdminPasswordForm,
        currentPassword: String,
        newPassword: String
    ): Pair<Boolean, WebDomEvaluationSnapshot?> = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext (false to null)
        if (!isHostAuthorizedForCredentialFill(wv.url, expectedHost)) {
            return@withContext (false to null)
        }
        val fieldValues = buildMap {
            if (form.currentPasswordField.isNotBlank() && currentPassword.isNotEmpty()) {
                put(form.currentPasswordField, currentPassword)
            }
            put(form.newPasswordField, newPassword)
            if (form.confirmPasswordField.isNotBlank()) {
                put(form.confirmPasswordField, newPassword)
            }
        }
        val script = buildApplyGenericFormScript(
            expectedHost = expectedHost,
            docKey = form.docKey,
            formIndex = form.formIndex,
            valuesByFieldName = fieldValues
        ) ?: return@withContext (false to null)

        val signal = CompletableDeferred<String>()
        pageFinishSignal = signal
        val submitted = CompletableDeferred<Boolean>()
        wv.evaluateJavascript(script) { raw ->
            submitted.complete(raw?.contains("submitted") == true)
        }
        if (withTimeoutOrNull(2_500L) { submitted.await() } != true) return@withContext (false to null)
        withTimeoutOrNull(4_500L) { signal.await() }
        delay(600)
        val readback = inspectCurrentDom()
        val ok = readback != null && !readback.hasLoginError
        (ok to readback)
    }

    fun reload() {
        _state.update { it.copy(loadError = null) }
        webView?.reload()
    }

    fun retryInitial(url: String) {
        _state.update { it.copy(loadError = null) }
        webView?.loadUrl(url)
    }

    fun canGoBack(): Boolean = webView?.canGoBack() == true

    fun goBack(): Boolean {
        val wv = webView ?: return false
        return if (wv.canGoBack()) {
            wv.goBack()
            true
        } else {
            false
        }
    }

    fun clearSession() {
        shouldAttemptAutoFill = false
        autoFillDispatchedForAttempt = false
        clearPendingCredentialsFromMemory()
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        webView?.loadUrl("about:blank")
        _state.value = WebSessionUiState()
    }

    fun destroy() {
        clearPendingCredentialsFromMemory()
        unbindWifiNetwork()
        webView?.destroy()
        webView = null
    }

    private fun clearPendingCredentialsFromMemory() {
        pendingUser = ""
        pendingPass = ""
    }

    companion object {
        fun isHostMatch(urlOrHost: String?, expectedHost: String): Boolean {
            if (urlOrHost.isNullOrBlank() || expectedHost.isBlank()) return false
            val cleanPageHost = RouterDiscoveryEngine.sanitizeGatewayHost(urlOrHost)
            val cleanExpected = RouterDiscoveryEngine.sanitizeGatewayHost(expectedHost)
            return cleanPageHost.equals(cleanExpected, ignoreCase = true)
        }

        fun isAllowedRouterUrl(url: String, expectedHost: String): Boolean {
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host?.trim().orEmpty()
            if (host.isBlank()) return false
            val localHostAllowed = RouterDiscoveryEngine.isAllowedLocalGatewayHost(host)
            if (!localHostAllowed) return false
            return when (scheme) {
                "http" -> true // Private router IP only, verified above
                "https" -> host.equals(RouterDiscoveryEngine.sanitizeGatewayHost(expectedHost), ignoreCase = true) || localHostAllowed
                else -> false
            }
        }

        fun isHostAuthorizedForCredentialFill(pageUrl: String?, expectedHost: String): Boolean {
            if (pageUrl.isNullOrBlank() || expectedHost.isBlank()) return false
            val cleanExpected = RouterDiscoveryEngine.sanitizeGatewayHost(expectedHost)
            if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(cleanExpected)) return false
            val parsedHost = runCatching { URI(pageUrl).host }.getOrNull()
                ?: RouterDiscoveryEngine.sanitizeGatewayHost(pageUrl)
            return parsedHost.equals(cleanExpected, ignoreCase = true)
        }

        fun buildCredentialFillScript(
            expectedHost: String,
            username: String,
            password: String
        ): String? {
            val cleanHost = RouterDiscoveryEngine.sanitizeGatewayHost(expectedHost)
            if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(cleanHost)) return null
            val hostJson = JSONObject.quote(cleanHost)
            val userJson = JSONObject.quote(username)
            val passJson = JSONObject.quote(password)
            return """
                (function() {
                  var expected = $hostJson.toLowerCase();
                  var host = (window.location.hostname || '').toLowerCase();
                  if (!host || host !== expected) {
                    return JSON.stringify({ status: 'host_mismatch' });
                  }
                  var uVal = $userJson;
                  var pVal = $passJson;
                  function collectDocs(win, out) {
                    if (!win || out.length > 16) return;
                    try {
                      if (win.document) out.push(win.document);
                      for (var i = 0; i < win.frames.length; i++) {
                        collectDocs(win.frames[i], out);
                      }
                    } catch (e) {}
                  }
                  function isVisible(el) {
                    if (!el || el.disabled) return false;
                    var st = el.ownerDocument.defaultView.getComputedStyle(el);
                    if (st && (st.display === 'none' || st.visibility === 'hidden')) return false;
                    return el.type !== 'hidden';
                  }
                  var docs = [];
                  collectDocs(window, docs);
                  for (var d = 0; d < docs.length; d++) {
                    var doc = docs[d];
                    var passInputs = doc.querySelectorAll('input[type="password"]');
                    var passEl = null;
                    for (var i = 0; i < passInputs.length; i++) {
                      if (isVisible(passInputs[i])) { passEl = passInputs[i]; break; }
                    }
                    if (!passEl) continue;
                    var form = passEl.form || passEl.closest('form');
                    var scope = form || doc;
                    var candidates = scope.querySelectorAll('input[type="text"], input[type="email"], input:not([type])');
                    var userEl = null;
                    for (var j = 0; j < candidates.length; j++) {
                      if (isVisible(candidates[j])) { userEl = candidates[j]; break; }
                    }
                    function setVal(el, val) {
                      if (!el) return;
                      el.focus();
                      el.value = val;
                      el.dispatchEvent(new Event('input', { bubbles: true }));
                      el.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                    if (userEl) setVal(userEl, uVal);
                    setVal(passEl, pVal);
                    var submitBtn = scope.querySelector('button[type="submit"], input[type="submit"], button[name*="login" i], input[name*="login" i], button[id*="login" i], input[id*="login" i]');
                    if (submitBtn && isVisible(submitBtn)) {
                      submitBtn.click();
                      return JSON.stringify({ status: 'submitted' });
                    }
                    if (form) {
                      if (typeof form.requestSubmit === 'function') {
                        form.requestSubmit();
                      } else {
                        form.submit();
                      }
                      return JSON.stringify({ status: 'submitted' });
                    }
                    var anyBtn = scope.querySelector('button, input[type="button"]');
                    if (anyBtn && isVisible(anyBtn)) {
                      anyBtn.click();
                      return JSON.stringify({ status: 'submitted' });
                    }
                  }
                  return JSON.stringify({ status: 'no_form' });
                })();
            """.trimIndent()
        }

        fun buildDomInspectScript(): String = """
            (function() {
              function collectDocs(win, prefix, out) {
                if (!win || out.length > 20) return;
                try {
                  if (win.document) out.push({ key: prefix, doc: win.document, win: win });
                  for (var i = 0; i < win.frames.length; i++) {
                    collectDocs(win.frames[i], prefix + '.' + i, out);
                  }
                } catch (e) {}
              }
              function isVisible(el) {
                if (!el || el.disabled) return false;
                try {
                  var st = el.ownerDocument.defaultView.getComputedStyle(el);
                  if (st && (st.display === 'none' || st.visibility === 'hidden')) return false;
                } catch (e) {}
                return el.type !== 'hidden';
              }
              var docs = [];
              collectDocs(window, '0', docs);
              var hasLoginForm = false;
              var hasLoginError = false;
              var loginErrorMessage = '';
              var hasLogoutControl = false;
              var menuLinks = [];
              var statusRows = [];
              var deviceRows = [];
              var wifiForm = null;
              var rebootFound = false;
              var rebootDocKey = '';
              var rebootSelector = '';

              var mappedPages = [];
              var macFilterForm = null;
              var macFilterEntries = [];
              var urlFilterForm = null;
              var urlFilterEntries = [];
              var adminPasswordForm = null;
              var dnsForm = null;
              var parentalForm = null;
              var portForwardForm = null;
              var qosForm = null;
              var guestWifiForm = null;

              function safePath(href) {
                try {
                  var u = new URL(href || window.location.href);
                  return u.pathname || '/';
                } catch (e) {
                  return '/';
                }
              }
              function sanitizeMetaText(str) {
                if (!str) return '';
                return String(str)
                  .replace(/\s+/g, ' ')
                  .replace(/\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\b/g, '[MAC]')
                  .replace(/\b(?:\d{1,3}\.){3}\d{1,3}\b/g, '[IP]')
                  .trim()
                  .slice(0, 64);
              }
              function fieldLabelText(el) {
                try {
                  if (el.id) {
                    var lbl = el.ownerDocument.querySelector('label[for=' + JSON.stringify(el.id) + ']');
                    if (lbl && lbl.innerText) return sanitizeMetaText(lbl.innerText);
                  }
                  var tr = el.closest('tr');
                  if (tr) {
                    var th = tr.querySelector('th, td');
                    if (th && th !== el.closest('td') && th.innerText) return sanitizeMetaText(th.innerText);
                  }
                } catch (e) {}
                return sanitizeMetaText(el.placeholder || '');
              }
              function detectCategory(text) {
                var low = (text || '').toLowerCase();
                if (low.indexOf('mac filter') !== -1 || low.indexOf('macfilter') !== -1 || low.indexOf('blacklist') !== -1) return 'mac_filter';
                if (low.indexOf('url filter') !== -1 || low.indexOf('urlfilter') !== -1 || low.indexOf('domain filter') !== -1 || low.indexOf('website') !== -1) return 'url_filter';
                if (low.indexOf('parental') !== -1 || low.indexOf('time limit') !== -1 || low.indexOf('schedule') !== -1) return 'parental_control';
                if (low.indexOf('qos') !== -1 || low.indexOf('bandwidth') !== -1 || low.indexOf('speed limit') !== -1 || low.indexOf('rate limit') !== -1 || low.indexOf('traffic control') !== -1) return 'qos';
                if (low.indexOf('guest') !== -1 && (low.indexOf('ssid') !== -1 || low.indexOf('wi-fi') !== -1 || low.indexOf('wifi') !== -1 || low.indexOf('wlan') !== -1)) return 'guest_wifi';
                if (low.indexOf('port forward') !== -1 || low.indexOf('virtual server') !== -1 || low.indexOf('nat') !== -1) return 'port_forwarding';
                if (low.indexOf('dns') !== -1) return 'dns';
                if (low.indexOf('ssid') !== -1 || low.indexOf('wlan') !== -1 || low.indexOf('wireless') !== -1) return 'wifi';
                if (low.indexOf('change password') !== -1 || low.indexOf('new password') !== -1 || low.indexOf('old password') !== -1 || low.indexOf('admin password') !== -1) return 'admin_password';
                return '';
              }

              for (var d = 0; d < docs.length; d++) {
                var docKey = docs[d].key;
                var doc = docs[d].doc;
                var docWin = docs[d].win;
                var docPath = safePath(docWin && docWin.location ? docWin.location.href : '');
                var docTitle = sanitizeMetaText(doc.title || '');
                var docBodySample = (doc.body && doc.body.innerText ? doc.body.innerText.slice(0, 600) : '');
                var pageCat = detectCategory(docPath + ' ' + docTitle + ' ' + docBodySample);
                var pageFields = [];
                var pageButtons = [];
                var pageTables = [];

                var passInputs = doc.querySelectorAll('input[type="password"]');
                var visiblePassCount = 0;
                for (var p = 0; p < passInputs.length; p++) {
                  if (isVisible(passInputs[p])) {
                    var nm = (passInputs[p].name || passInputs[p].id || '').toLowerCase();
                    if (nm.indexOf('psk') === -1 && nm.indexOf('wpa') === -1 && nm.indexOf('wifi') === -1 && nm.indexOf('key') === -1) {
                      visiblePassCount++;
                    }
                  }
                }
                if (visiblePassCount >= 1 && !hasLogoutControl && pageCat !== 'admin_password') {
                  hasLoginForm = true;
                }

                var bodyTxt = (doc.body && doc.body.innerText ? doc.body.innerText : '').toLowerCase();
                if (bodyTxt) {
                  var errPhrases = ['invalid password', 'incorrect password', 'wrong password', 'login failed', 'authentication failed', 'invalid username'];
                  for (var eIdx = 0; eIdx < errPhrases.length; eIdx++) {
                    if (bodyTxt.indexOf(errPhrases[eIdx]) !== -1) {
                      hasLoginError = true;
                      loginErrorMessage = errPhrases[eIdx];
                      break;
                    }
                  }
                }

                var clickables = doc.querySelectorAll('a, button, li[onclick], span[onclick], div[onclick], input[type="button"], input[type="submit"]');
                for (var c = 0; c < clickables.length; c++) {
                  var el = clickables[c];
                  var txt = (el.innerText || el.textContent || el.value || '').replace(/\s+/g, ' ').trim();
                  if (!txt || txt.length > 48) continue;
                  var low = txt.toLowerCase();
                  if (low.indexOf('logout') !== -1 || low.indexOf('log out') !== -1 || low.indexOf('sign out') !== -1) {
                    hasLogoutControl = true;
                  }
                  if ((low === 'reboot' || low === 'restart' || low.indexOf('reboot device') !== -1 || low.indexOf('restart router') !== -1) && (el.tagName === 'BUTTON' || el.tagName === 'INPUT' || el.tagName === 'A')) {
                    if (!rebootFound) {
                      rebootFound = true;
                      rebootDocKey = docKey;
                      if (!el.getAttribute('data-a2z-id')) el.setAttribute('data-a2z-id', 'a2z_rb_' + d + '_' + c);
                      rebootSelector = el.getAttribute('data-a2z-id');
                    }
                  }
                  if (el.tagName === 'BUTTON' || el.tagName === 'INPUT') {
                    pageButtons.push({
                      label: sanitizeMetaText(txt),
                      name: sanitizeMetaText(el.name || ''),
                      id: sanitizeMetaText(el.id || ''),
                      type: (el.type || 'button').toLowerCase(),
                      formIndex: el.form ? Array.prototype.indexOf.call(doc.querySelectorAll('form'), el.form) : -1
                    });
                  }
                  var href = (el.tagName === 'A' && el.href && el.href.indexOf('javascript:') !== 0) ? el.href : '';
                  var domId = '';
                  if (href || el.getAttribute('onclick') || el.tagName === 'A') {
                    if (!el.getAttribute('data-a2z-id')) el.setAttribute('data-a2z-id', 'a2z_m_' + d + '_' + c);
                    domId = el.getAttribute('data-a2z-id');
                    menuLinks.push({ label: txt, url: href, docKey: docKey, domId: domId });
                  }
                }

                var tables = doc.querySelectorAll('table');
                for (var tIdx = 0; tIdx < tables.length; tIdx++) {
                  var tbl = tables[tIdx];
                  var hdrCells = tbl.querySelectorAll('tr:first-child th, thead th');
                  var hdrs = [];
                  for (var hIdx = 0; hIdx < hdrCells.length; hIdx++) {
                    var ht = sanitizeMetaText(hdrCells[hIdx].innerText || hdrCells[hIdx].textContent || '');
                    if (ht) hdrs.push(ht);
                  }
                  if (hdrs.length >= 2) {
                    pageTables.push({ headers: hdrs.slice(0, 10), rowCount: tbl.querySelectorAll('tr').length });
                  }
                }

                var rows = doc.querySelectorAll('tr');
                for (var r = 0; r < rows.length; r++) {
                  var cells = rows[r].querySelectorAll('th, td');
                  if (cells.length === 2) {
                    var k = (cells[0].innerText || cells[0].textContent || '').replace(/\s+/g, ' ').trim();
                    var v = (cells[1].innerText || cells[1].textContent || '').replace(/\s+/g, ' ').trim();
                    if (k && v && k.length < 48 && v.length < 100 && k !== v) {
                      statusRows.push({ label: k, value: v });
                    }
                  }
                  if (cells.length >= 2 && cells.length <= 8) {
                    var rowVals = [];
                    var hasNetPattern = false;
                    var macVal = '';
                    for (var cc = 0; cc < cells.length; cc++) {
                      var cv = (cells[cc].innerText || cells[cc].textContent || '').replace(/\s+/g, ' ').trim();
                      if (cv) {
                        rowVals.push(cv);
                        var macHit = cv.match(/([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}/);
                        if (macHit) { macVal = macHit[0].toUpperCase(); hasNetPattern = true; }
                        if (/\b(?:\d{1,3}\.){3}\d{1,3}\b/.test(cv)) hasNetPattern = true;
                      }
                    }
                    if (hasNetPattern && rowVals.length >= 2) {
                      deviceRows.push(rowVals);
                    }
                    if (pageCat === 'mac_filter' && macVal) {
                      var delBtnM = rows[r].querySelector('button, input[type="button"], input[type="submit"], a');
                      var delSelM = '';
                      if (delBtnM) {
                        if (!delBtnM.getAttribute('data-a2z-id')) delBtnM.setAttribute('data-a2z-id', 'a2z_mf_' + d + '_' + r);
                        delSelM = delBtnM.getAttribute('data-a2z-id');
                      }
                      macFilterEntries.push({
                        id: macVal,
                        value: macVal,
                        label: rowVals.join(' • ').slice(0, 60),
                        enabled: true,
                        docKey: docKey,
                        deleteSelector: delSelM
                      });
                    }
                    if (pageCat === 'url_filter' && rowVals.length >= 1) {
                      var urlCand = rowVals.find(function(x) { return /[a-z0-9-]+\.[a-z]{2,}/i.test(x) && !/\b(?:\d{1,3}\.){3}\d{1,3}\b/.test(x); });
                      if (urlCand) {
                        var delBtnU = rows[r].querySelector('button, input[type="button"], input[type="submit"], a');
                        var delSelU = '';
                        if (delBtnU) {
                          if (!delBtnU.getAttribute('data-a2z-id')) delBtnU.setAttribute('data-a2z-id', 'a2z_uf_' + d + '_' + r);
                          delSelU = delBtnU.getAttribute('data-a2z-id');
                        }
                        urlFilterEntries.push({
                          id: urlCand,
                          value: urlCand,
                          label: rowVals.join(' • ').slice(0, 60),
                          enabled: true,
                          docKey: docKey,
                          deleteSelector: delSelU
                        });
                      }
                    }
                  }
                }

                var forms = doc.querySelectorAll('form');
                for (var f = 0; f < forms.length; f++) {
                  var formEl = forms[f];
                  var inputs = formEl.querySelectorAll('input, select, textarea');
                  var formFieldsMeta = [];
                  var ssidField = '';
                  var ssidVal = '';
                  var passField = '';
                  var secVal = '';
                  var chVal = '';
                  var passList = [];
                  var userFld = '';
                  var submitBtnEl = formEl.querySelector('input[type="submit"], button[type="submit"], button');
                  var submitLbl = submitBtnEl ? sanitizeMetaText(submitBtnEl.value || submitBtnEl.innerText || '') : '';

                  for (var kIdx = 0; kIdx < inputs.length; kIdx++) {
                    var inp = inputs[kIdx];
                    var inpType = (inp.type || inp.tagName || 'text').toLowerCase();
                    if (inpType === 'hidden' || inpType === 'submit' || inpType === 'button' || inpType === 'reset') continue;
                    var fName = inp.name || inp.id || '';
                    var fLabel = fieldLabelText(inp);
                    var idName = ((inp.name || '') + ' ' + (inp.id || '')).toLowerCase();
                    var trParent = inp.closest('tr');
                    var rowText = (trParent ? (trParent.innerText || '') : '').toLowerCase();
                    var hint = idName + ' ' + rowText + ' ' + fLabel.toLowerCase();
                    var isSens = inpType === 'password' || /pass|pwd|psk|wpa|token|csrf|nonce|secret|pin|serial|mac|bssid/i.test(hint);
                    if (fName || fLabel) {
                      var metaObj = {
                        name: sanitizeMetaText(fName),
                        id: sanitizeMetaText(inp.id || ''),
                        type: inpType,
                        label: fLabel,
                        formIndex: f,
                        sensitive: isSens
                      };
                      pageFields.push(metaObj);
                      formFieldsMeta.push(metaObj);
                    }

                    if (!wifiForm) {
                      if (!ssidField && inp.tagName === 'INPUT' && (inp.type === 'text' || !inp.type) &&
                          (hint.indexOf('ssid') !== -1 || hint.indexOf('network name') !== -1 || hint.indexOf('wi-fi name') !== -1)) {
                        ssidField = fName;
                        ssidVal = inp.value || '';
                      } else if (!passField && inp.tagName === 'INPUT' && (inp.type === 'password' || inp.type === 'text') &&
                          (hint.indexOf('psk') !== -1 || hint.indexOf('passphrase') !== -1 || hint.indexOf('wpa') !== -1 || hint.indexOf('pre-shared') !== -1 || hint.indexOf('wifi key') !== -1 || (ssidField && hint.indexOf('password') !== -1))) {
                        passField = fName;
                      } else if (!chVal && (hint.indexOf('channel') !== -1)) {
                        chVal = inp.value || '';
                      } else if (!secVal && (hint.indexOf('security') !== -1 || hint.indexOf('encrypt') !== -1 || hint.indexOf('auth') !== -1)) {
                        secVal = inp.value || '';
                      }
                    }

                    if (inpType === 'password' && fName) {
                      passList.push({ name: fName, hint: hint });
                    }
                    if (!userFld && inpType === 'text' && fName && (hint.indexOf('user') !== -1 || hint.indexOf('account') !== -1)) {
                      userFld = fName;
                    }
                  }

                  if (!wifiForm && ssidField) {
                    wifiForm = {
                      formIndex: f,
                      docKey: docKey,
                      ssidField: ssidField,
                      ssidValue: ssidVal,
                      passwordField: passField,
                      securityValue: secVal,
                      channelValue: chVal
                    };
                  }

                  if (!adminPasswordForm && passList.length >= 2) {
                    var curP = '';
                    var newP = '';
                    var cfmP = '';
                    for (var pi = 0; pi < passList.length; pi++) {
                      var h = passList[pi].hint;
                      if (!curP && (h.indexOf('old') !== -1 || h.indexOf('current') !== -1 || h.indexOf('orig') !== -1)) curP = passList[pi].name;
                      else if (!cfmP && (h.indexOf('confirm') !== -1 || h.indexOf('retype') !== -1 || h.indexOf('repeat') !== -1 || h.indexOf('verify') !== -1)) cfmP = passList[pi].name;
                      else if (!newP) newP = passList[pi].name;
                    }
                    if (!newP) newP = passList[0].name;
                    if (!cfmP && passList.length >= 2 && passList[passList.length - 1].name !== newP) cfmP = passList[passList.length - 1].name;
                    adminPasswordForm = {
                      formIndex: f,
                      docKey: docKey,
                      pagePath: docPath,
                      currentPasswordField: curP,
                      newPasswordField: newP,
                      confirmPasswordField: cfmP,
                      usernameField: userFld,
                      submitLabel: submitLbl
                    };
                  }

                  if (formFieldsMeta.length > 0) {
                    var formCat = detectCategory(pageCat + ' ' + (formEl.action || '') + ' ' + formFieldsMeta.map(function(x) { return x.name + ' ' + x.label; }).join(' '));
                    var gObj = {
                      formIndex: f,
                      docKey: docKey,
                      pagePath: docPath,
                      actionPath: safePath(formEl.action || docPath),
                      fields: formFieldsMeta.slice(0, 12),
                      submitLabel: submitLbl,
                      category: formCat
                    };
                    if (!macFilterForm && formCat === 'mac_filter') macFilterForm = gObj;
                    if (!urlFilterForm && formCat === 'url_filter') urlFilterForm = gObj;
                    if (!dnsForm && formCat === 'dns') dnsForm = gObj;
                    if (!parentalForm && formCat === 'parental_control') parentalForm = gObj;
                    if (!portForwardForm && formCat === 'port_forwarding') portForwardForm = gObj;
                    if (!qosForm && formCat === 'qos') qosForm = gObj;
                    if (!guestWifiForm && formCat === 'guest_wifi') guestWifiForm = gObj;
                  }
                }

                if (pageFields.length > 0 || pageButtons.length > 0 || pageTables.length > 0) {
                  mappedPages.push({
                    path: docPath,
                    frame: docKey,
                    title: docTitle,
                    category: pageCat,
                    fields: pageFields.slice(0, 60),
                    buttons: pageButtons.slice(0, 30),
                    tables: pageTables.slice(0, 10)
                  });
                }
              }

              return JSON.stringify({
                url: window.location.href || '',
                hasLoginForm: hasLoginForm,
                hasLoginError: hasLoginError,
                loginErrorMessage: loginErrorMessage,
                hasLogoutControl: hasLogoutControl,
                menuLinks: menuLinks.slice(0, 80),
                statusRows: statusRows.slice(0, 40),
                deviceRows: deviceRows.slice(0, 64),
                wifiForm: wifiForm,
                rebootFound: rebootFound,
                rebootDocKey: rebootDocKey,
                rebootSelector: rebootSelector,
                mappedPages: mappedPages.slice(0, 12),
                macFilterForm: macFilterForm,
                macFilterEntries: macFilterEntries.slice(0, 40),
                urlFilterForm: urlFilterForm,
                urlFilterEntries: urlFilterEntries.slice(0, 40),
                adminPasswordForm: adminPasswordForm,
                dnsForm: dnsForm,
                parentalForm: parentalForm,
                portForwardForm: portForwardForm,
                qosForm: qosForm,
                guestWifiForm: guestWifiForm
              });
            })();
        """.trimIndent()

        fun buildNavigateMenuScript(docKey: String, url: String, domId: String): String {
            val dk = JSONObject.quote(docKey)
            val u = JSONObject.quote(url)
            val dId = JSONObject.quote(domId)
            return """
                (function() {
                  function findWin(win, prefix) {
                    if (prefix === $dk) return win;
                    try {
                      for (var i = 0; i < win.frames.length; i++) {
                        var hit = findWin(win.frames[i], prefix + '.' + i);
                        if (hit) return hit;
                      }
                    } catch (e) {}
                    return null;
                  }
                  var targetWin = $dk ? findWin(window, '0') : window;
                  var doc = (targetWin && targetWin.document) ? targetWin.document : document;
                  if ($dId) {
                    var el = doc.querySelector('[data-a2z-id=' + $dId + ']');
                    if (el) { el.click(); return 'clicked'; }
                  }
                  if ($u) {
                    // Prefer loading into an existing content frame rather than replacing the outer frameset
                    var contentFrame = null;
                    try {
                      for (var j = 0; j < window.frames.length; j++) {
                        var fn = (window.frames[j].name || '').toLowerCase();
                        if (fn.indexOf('main') !== -1 || fn.indexOf('content') !== -1 || fn.indexOf('body') !== -1 || fn.indexOf('right') !== -1) {
                          contentFrame = window.frames[j];
                          break;
                        }
                      }
                    } catch (e) {}
                    if (contentFrame) {
                      contentFrame.location.href = $u;
                      return 'navigated_frame';
                    }
                    if (targetWin && targetWin !== window) {
                      targetWin.location.href = $u;
                      return 'navigated_target';
                    }
                    window.location.href = $u;
                    return 'navigated';
                  }
                  return 'none';
                })();
            """.trimIndent()
        }

        fun buildApplyGenericFormScript(
            expectedHost: String,
            docKey: String,
            formIndex: Int,
            valuesByFieldName: Map<String, String>
        ): String? {
            val cleanHost = RouterDiscoveryEngine.sanitizeGatewayHost(expectedHost)
            if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(cleanHost) || valuesByFieldName.isEmpty()) return null
            val hostQ = JSONObject.quote(cleanHost)
            val dkQ = JSONObject.quote(docKey)
            val mapJson = JSONObject().apply {
                valuesByFieldName.forEach { (k, v) -> if (k.isNotBlank()) put(k, v) }
            }.toString()
            return """
                (function() {
                  if ((window.location.hostname || '').toLowerCase() !== $hostQ.toLowerCase()) return 'host_mismatch';
                  function findWin(win, prefix) {
                    if (prefix === $dkQ) return win;
                    try {
                      for (var i = 0; i < win.frames.length; i++) {
                        var hit = findWin(win.frames[i], prefix + '.' + i);
                        if (hit) return hit;
                      }
                    } catch (e) {}
                    return null;
                  }
                  var w = findWin(window, '0') || window;
                  var doc = w.document;
                  var form = doc.querySelectorAll('form')[$formIndex];
                  if (!form) return 'no_form';
                  var vals = $mapJson;
                  var keys = Object.keys(vals);
                  var filled = 0;
                  for (var i = 0; i < keys.length; i++) {
                    var nameOrId = keys[i];
                    var el = form.elements[nameOrId] || doc.getElementById(nameOrId) || form.querySelector('[name=' + JSON.stringify(nameOrId) + ']');
                    if (el) {
                      el.value = vals[nameOrId];
                      el.dispatchEvent(new Event('input', { bubbles: true }));
                      el.dispatchEvent(new Event('change', { bubbles: true }));
                      filled++;
                    }
                  }
                  if (filled === 0) return 'no_fields';
                  var btn = form.querySelector('input[type="submit"], button[type="submit"], button, input[type="button"]');
                  if (btn) { btn.click(); return 'submitted'; }
                  form.submit();
                  return 'submitted';
                })();
            """.trimIndent()
        }

        fun buildClickElementScript(
            expectedHost: String,
            docKey: String,
            selector: String
        ): String? {
            val cleanHost = RouterDiscoveryEngine.sanitizeGatewayHost(expectedHost)
            if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(cleanHost) || selector.isBlank()) return null
            val hostQ = JSONObject.quote(cleanHost)
            val dkQ = JSONObject.quote(docKey)
            val selQ = JSONObject.quote(selector)
            return """
                (function() {
                  if ((window.location.hostname || '').toLowerCase() !== $hostQ.toLowerCase()) return 'host_mismatch';
                  function findWin(win, prefix) {
                    if (prefix === $dkQ) return win;
                    try {
                      for (var i = 0; i < win.frames.length; i++) {
                        var hit = findWin(win.frames[i], prefix + '.' + i);
                        if (hit) return hit;
                      }
                    } catch (e) {}
                    return null;
                  }
                  var w = findWin(window, '0') || window;
                  var doc = w.document;
                  var el = doc.querySelector('[data-a2z-id=' + $selQ + ']');
                  if (!el) return 'not_found';
                  w.confirm = function() { return true; };
                  el.click();
                  return 'clicked';
                })();
            """.trimIndent()
        }

        fun buildApplyWifiFormScript(
            expectedHost: String,
            formIndex: Int,
            docKey: String,
            ssidField: String,
            passwordField: String,
            newSsid: String,
            newPassword: String?
        ): String? {
            val cleanHost = RouterDiscoveryEngine.sanitizeGatewayHost(expectedHost)
            if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(cleanHost) || ssidField.isBlank()) return null
            val hostQ = JSONObject.quote(cleanHost)
            val dkQ = JSONObject.quote(docKey)
            val ssidFieldQ = JSONObject.quote(ssidField)
            val passFieldQ = JSONObject.quote(passwordField)
            val ssidValQ = JSONObject.quote(newSsid)
            val passValQ = if (!newPassword.isNullOrBlank()) JSONObject.quote(newPassword) else "null"
            return """
                (function() {
                  if ((window.location.hostname || '').toLowerCase() !== $hostQ.toLowerCase()) return 'host_mismatch';
                  function findWin(win, prefix) {
                    if (prefix === $dkQ) return win;
                    try {
                      for (var i = 0; i < win.frames.length; i++) {
                        var hit = findWin(win.frames[i], prefix + '.' + i);
                        if (hit) return hit;
                      }
                    } catch (e) {}
                    return null;
                  }
                  var w = findWin(window, '0') || window;
                  var doc = w.document;
                  var form = doc.querySelectorAll('form')[$formIndex];
                  if (!form) return 'no_form';
                  function findInput(nameOrId) {
                    if (!nameOrId) return null;
                    return form.elements[nameOrId] || doc.getElementById(nameOrId) || form.querySelector('[name=' + JSON.stringify(nameOrId) + ']');
                  }
                  var sEl = findInput($ssidFieldQ);
                  if (!sEl) return 'no_ssid';
                  sEl.value = $ssidValQ;
                  sEl.dispatchEvent(new Event('input', { bubbles: true }));
                  sEl.dispatchEvent(new Event('change', { bubbles: true }));
                  var newPass = $passValQ;
                  if (newPass !== null && $passFieldQ) {
                    var pEl = findInput($passFieldQ);
                    if (pEl) {
                      pEl.value = newPass;
                      pEl.dispatchEvent(new Event('input', { bubbles: true }));
                      pEl.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                  }
                  var btn = form.querySelector('input[type="submit"], button[type="submit"], button, input[type="button"]');
                  if (btn) { btn.click(); return 'submitted'; }
                  form.submit();
                  return 'submitted';
                })();
            """.trimIndent()
        }

        fun buildClickRebootScript(expectedHost: String, docKey: String, selector: String): String? {
            val cleanHost = RouterDiscoveryEngine.sanitizeGatewayHost(expectedHost)
            if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(cleanHost) || selector.isBlank()) return null
            val hostQ = JSONObject.quote(cleanHost)
            val dkQ = JSONObject.quote(docKey)
            val selQ = JSONObject.quote(selector)
            return """
                (function() {
                  if ((window.location.hostname || '').toLowerCase() !== $hostQ.toLowerCase()) return 'host_mismatch';
                  function findWin(win, prefix) {
                    if (prefix === $dkQ) return win;
                    try {
                      for (var i = 0; i < win.frames.length; i++) {
                        var hit = findWin(win.frames[i], prefix + '.' + i);
                        if (hit) return hit;
                      }
                    } catch (e) {}
                    return null;
                  }
                  var w = findWin(window, '0') || window;
                  var doc = w.document;
                  var el = doc.querySelector('[data-a2z-id=' + $selQ + ']');
                  if (!el) return 'not_found';
                  w.confirm = function() { return true; };
                  window.confirm = function() { return true; };
                  el.click();
                  return 'clicked';
                })();
            """.trimIndent()
        }

        private fun extractX509Cert(sslCert: SslCertificate?): X509Certificate? {
            if (sslCert == null) return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                sslCert.x509Certificate?.let { return it }
            }
            return runCatching {
                val bundle = SslCertificate.saveState(sslCert)
                val bytes = bundle.getByteArray("x509-certificate") ?: return@runCatching null
                CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(bytes)) as? X509Certificate
            }.getOrNull()
        }
    }
}
