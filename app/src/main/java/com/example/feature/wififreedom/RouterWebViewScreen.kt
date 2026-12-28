package com.example.feature.wififreedom

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.http.SslCertificate
import android.net.http.SslError
import android.os.Build
import android.webkit.HttpAuthHandler
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.PoppinsFontFamily
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * In-app WebView strictly scoped to the local router admin page:
 * - Temporarily binds process traffic to the active Wi-Fi Network (not mobile data) and restores on exit.
 * - Blocks navigation to outside internet sites or non-private HTTP URLs.
 * - Explicitly prompts the user before accepting any self-signed HTTPS certificate.
 * - Never guesses default passwords or bypasses login.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun RouterWebViewContent(
    initialUrl: String,
    wifiNetwork: Network?,
    savedUsername: String,
    savedPassword: String,
    tokens: WiFiFreedomVisualTokens,
    isCertificateApproved: suspend (String, String) -> Boolean,
    onApproveCertificate: suspend (CertificateTrustInfo) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var blockedExternalHost by remember { mutableStateOf<String?>(null) }
    var pendingSslPrompt by remember { mutableStateOf<Pair<SslErrorHandler, CertificateTrustInfo>?>(null) }
    var pendingHttpAuth by remember { mutableStateOf<Pair<HttpAuthHandler, String>?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val initialHost = remember(initialUrl) { RouterDiscoveryEngine.sanitizeGatewayHost(initialUrl) }

    // Route WebView HTTP/HTTPS over the Wi-Fi network while open, restoring on exit
    DisposableEffect(wifiNetwork) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (wifiNetwork != null) {
            runCatching { cm?.bindProcessToNetwork(wifiNetwork) }
        }
        onDispose {
            runCatching { cm?.bindProcessToNetwork(null) }
        }
    }

    pendingSslPrompt?.let { (handler, certInfo) ->
        CertificateTrustPromptDialog(
            cert = certInfo,
            tokens = tokens,
            onTrust = {
                pendingSslPrompt = null
                scope.launch {
                    onApproveCertificate(certInfo)
                    handler.proceed()
                }
            },
            onReject = {
                pendingSslPrompt = null
                handler.cancel()
            }
        )
    }

    pendingHttpAuth?.let { (handler, realm) ->
        WebAuthPromptDialog(
            host = initialHost,
            realm = realm,
            initialUser = savedUsername,
            initialPass = savedPassword,
            tokens = tokens,
            onSubmit = { u, p ->
                pendingHttpAuth = null
                handler.proceed(u, p)
            },
            onCancel = {
                pendingHttpAuth = null
                handler.cancel()
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.bg)
    ) {
        Surface(
            color = tokens.card,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (currentUrl.startsWith("https://")) Icons.Rounded.Lock else Icons.Rounded.PublicOff,
                    contentDescription = "Connection security",
                    tint = if (currentUrl.startsWith("https://")) tokens.accent else tokens.warn,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = currentUrl,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
                IconButton(
                    onClick = {
                        loadError = null
                        webViewRef?.reload()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reload page",
                        tint = tokens.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                color = tokens.accent,
                trackColor = tokens.gaugeTrack,
                modifier = Modifier.fillMaxWidth()
            )
        }

        blockedExternalHost?.let { host ->
            Surface(
                color = tokens.warn.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Blocked outside website: $host",
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp,
                    color = tokens.textPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val uri = request?.url ?: return true
                                val scheme = uri.scheme?.lowercase().orEmpty()
                                val host = uri.host.orEmpty()
                                val allowed = (scheme == "http" || scheme == "https") &&
                                    (host.equals(initialHost, ignoreCase = true) ||
                                        RouterDiscoveryEngine.isAllowedLocalGatewayHost(host))
                                return if (!allowed) {
                                    blockedExternalHost = host.ifBlank { uri.toString() }
                                    true
                                } else {
                                    blockedExternalHost = null
                                    currentUrl = uri.toString()
                                    false
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (!url.isNullOrBlank()) currentUrl = url
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    loadError = "Router page did not load (${error?.description ?: "unreachable"})."
                                }
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?
                            ) {
                                if (handler == null) return
                                val host = error?.url?.let { RouterDiscoveryEngine.sanitizeGatewayHost(it) }
                                    ?.ifBlank { initialHost } ?: initialHost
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
                                scope.launch {
                                    if (fp != "Unavailable" && isCertificateApproved(host, fp)) {
                                        handler.proceed()
                                    } else {
                                        pendingSslPrompt = handler to certInfo
                                    }
                                }
                            }

                            override fun onReceivedHttpAuthRequest(
                                view: WebView?,
                                handler: HttpAuthHandler?,
                                host: String?,
                                realm: String?
                            ) {
                                if (handler == null) return
                                pendingHttpAuth = handler to (realm ?: host ?: "Router")
                            }
                        }

                        loadUrl(initialUrl)
                        webViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            loadError?.let { err ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(tokens.bg.copy(alpha = 0.94f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    StateNoticeCard(
                        title = "Router web page unreachable",
                        message = err,
                        tokens = tokens,
                        actionLabel = "Try again",
                        onAction = {
                            loadError = null
                            webViewRef?.loadUrl(initialUrl)
                        }
                    )
                }
            }
        }
    }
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

@Composable
private fun WebAuthPromptDialog(
    host: String,
    realm: String,
    initialUser: String,
    initialPass: String,
    tokens: WiFiFreedomVisualTokens,
    onSubmit: (String, String) -> Unit,
    onCancel: () -> Unit
) {
    var user by remember { mutableStateOf(initialUser) }
    var pass by remember { mutableStateOf(initialPass) }

    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = tokens.card,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text("Router login ($host)", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter credentials for $realm", fontFamily = PoppinsFontFamily, fontSize = 12.5.sp)
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("Username", fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Password", fontFamily = PoppinsFontFamily) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(user, pass) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Log in", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", fontFamily = PoppinsFontFamily, color = tokens.textSecondary)
            }
        }
    )
}
