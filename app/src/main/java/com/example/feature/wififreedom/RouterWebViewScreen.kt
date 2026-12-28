package com.example.feature.wififreedom

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.PoppinsFontFamily
import kotlinx.coroutines.launch

/**
 * In-app WebView viewport backed by the persistent [RouterWebSessionController] so
 * router login cookies, frames, and authenticated sessions stay alive across sub-screens.
 */
@Composable
internal fun RouterWebViewContent(
    controller: RouterWebSessionController,
    fallbackUrl: String,
    savedUsername: String,
    savedPassword: String,
    mappedPageCount: Int,
    mappedControlsCount: Int,
    autoMapEnabled: Boolean,
    tokens: WiFiFreedomVisualTokens,
    isCertificateApproved: suspend (String, String) -> Boolean,
    onToggleAutoMap: () -> Unit,
    onCapturePage: () -> Unit,
    onExportMap: () -> Unit
) {
    val webState by controller.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val displayUrl = webState.currentUrl.ifBlank { fallbackUrl }

    // Auto-proceed if user already approved this exact router certificate SHA-256 fingerprint earlier
    LaunchedEffect(webState.pendingSslCert) {
        val cert = webState.pendingSslCert ?: return@LaunchedEffect
        if (cert.sha256Fingerprint != "Unavailable" && isCertificateApproved(cert.host, cert.sha256Fingerprint)) {
            controller.approveSslError(cert)
        }
    }

    webState.pendingSslCert?.let { certInfo ->
        CertificateTrustPromptDialog(
            cert = certInfo,
            tokens = tokens,
            onTrust = { scope.launch { controller.approveSslError(certInfo) } },
            onReject = controller::rejectSslError
        )
    }

    webState.pendingHttpAuthRealm?.let { realm ->
        WebAuthPromptDialog(
            host = RouterDiscoveryEngine.sanitizeGatewayHost(displayUrl),
            realm = realm,
            initialUser = savedUsername,
            initialPass = savedPassword,
            tokens = tokens,
            onSubmit = controller::submitHttpAuth,
            onCancel = controller::cancelHttpAuth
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
                    imageVector = if (displayUrl.startsWith("https://")) Icons.Rounded.Lock else Icons.Rounded.PublicOff,
                    contentDescription = "Connection security",
                    tint = if (displayUrl.startsWith("https://")) tokens.accent else tokens.warn,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = displayUrl,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
                IconButton(onClick = controller::reload) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reload page",
                        tint = tokens.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (webState.progress in 1..99) {
            LinearProgressIndicator(
                progress = { webState.progress / 100f },
                color = tokens.accent,
                trackColor = tokens.gaugeTrack,
                modifier = Modifier.fillMaxWidth()
            )
        }

        webState.manualLoginNotice?.let { notice ->
            Surface(
                color = tokens.accent.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = notice,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp,
                    color = tokens.textPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        webState.blockedExternalHost?.let { host ->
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

        Surface(
            color = tokens.card,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = onToggleAutoMap,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("wifi_webview_automap_toggle")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    color = if (autoMapEnabled) tokens.accent else tokens.textSecondary,
                                    shape = CircleShape
                                )
                        )
                        Text(
                            text = if (autoMapEnabled) " Auto-map ON" else " Auto-map paused",
                            fontFamily = PoppinsFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (autoMapEnabled) tokens.accent else tokens.textSecondary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onCapturePage,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("wifi_webview_capture_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = "Capture current page",
                                tint = tokens.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = " Capture",
                                fontFamily = PoppinsFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = tokens.accent
                            )
                        }
                        TextButton(
                            onClick = onExportMap,
                            enabled = mappedPageCount > 0,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("wifi_webview_export_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Export router map",
                                tint = if (mappedPageCount > 0) tokens.accent else tokens.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = " Export",
                                fontFamily = PoppinsFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (mappedPageCount > 0) tokens.accent else tokens.textSecondary
                            )
                        }
                    }
                }
                val note = webState.lastAutoMapNote.ifBlank {
                    "Browse router menus — secrets, MACs & IPs are stripped automatically."
                }
                Text(
                    text = "$mappedPageCount pages · $mappedControlsCount controls · $note",
                    fontFamily = PoppinsFontFamily,
                    fontSize = 10.5.sp,
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val webView = remember { controller.getOrCreateWebView() }
            DisposableEffect(webView) {
                onDispose {
                    // Detach from temporary AndroidView parent WITHOUT destroying WebView so session stays alive!
                    (webView.parent as? android.view.ViewGroup)?.removeView(webView)
                }
            }
            AndroidView(
                factory = {
                    (webView.parent as? android.view.ViewGroup)?.removeView(webView)
                    webView.layoutParams = android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    webView
                },
                update = { wv ->
                    wv.requestLayout()
                },
                modifier = Modifier.fillMaxSize()
            )

            webState.loadError?.let { err ->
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
                        onAction = { controller.retryInitial(displayUrl) }
                    )
                }
            }
        }
    }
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
