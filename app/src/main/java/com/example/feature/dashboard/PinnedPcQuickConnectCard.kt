package com.example.feature.dashboard

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.feature.tools.pchid.PcHidPreferencesRepository
import com.example.ui.theme.PoppinsFontFamily

internal data class PinnedPcTarget(
    val displayName: String,
    val transportLabel: String,
    val subtitle: String,
    val isWifi: Boolean
)

/**
 * Resolves a real paired Bluetooth PC or saved LAN PC for the Dashboard quick-connect card.
 * Never fabricates placeholder devices — returns null if none are paired or saved.
 */
@SuppressLint("MissingPermission")
internal fun findPinnedPcTarget(context: Context): PinnedPcTarget? {
    val repo = runCatching { PcHidPreferencesRepository(context) }.getOrNull()
    val savedLanPcs = repo?.loadSavedLanPcs().orEmpty()
    val lastBtAddress = repo?.loadSettings()?.lastConnectedAddress.orEmpty()

    val hasBtPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    if (hasBtPerm) {
        val bonded = runCatching {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            bm?.adapter?.bondedDevices.orEmpty()
        }.getOrDefault(emptySet())

        // 1. Exact last-connected Bluetooth PC
        if (lastBtAddress.isNotBlank()) {
            bonded.firstOrNull { it.address.equals(lastBtAddress, ignoreCase = true) }?.let { dev ->
                val name = runCatching { dev.name }.getOrNull().orEmpty().ifBlank { dev.address }
                return PinnedPcTarget(
                    displayName = name,
                    transportLabel = "Bluetooth",
                    subtitle = "Paired PC • Ready to connect",
                    isWifi = false
                )
            }
        }

        // 2. Saved Wi-Fi LAN PC (e.g., DESKTOP-...)
        savedLanPcs.firstOrNull()?.let { pc ->
            return PinnedPcTarget(
                displayName = pc.name,
                transportLabel = "Wi-Fi",
                subtitle = "${pc.host} • Saved LAN PC",
                isWifi = true
            )
        }

        // 3. Any bonded computer Bluetooth device
        bonded.firstOrNull { dev ->
            val major = runCatching { dev.bluetoothClass?.majorDeviceClass }.getOrNull()
            val name = runCatching { dev.name }.getOrNull().orEmpty()
            major == BluetoothClass.Device.Major.COMPUTER || looksLikePcName(name)
        }?.let { dev ->
            val name = runCatching { dev.name }.getOrNull().orEmpty().ifBlank { dev.address }
            return PinnedPcTarget(
                displayName = name,
                transportLabel = "Bluetooth",
                subtitle = "Paired PC • Tap Connect to open",
                isWifi = false
            )
        }
    } else {
        // Without BLUETOOTH_CONNECT on Android 12+, still surface real saved Wi-Fi LAN PCs
        savedLanPcs.firstOrNull()?.let { pc ->
            return PinnedPcTarget(
                displayName = pc.name,
                transportLabel = "Wi-Fi",
                subtitle = "${pc.host} • Saved LAN PC",
                isWifi = true
            )
        }
    }

    return null
}

internal fun looksLikePcName(name: String): Boolean {
    val upper = name.uppercase()
    return listOf("DESKTOP", "LAPTOP", "WORKSTATION", "MACBOOK", "IMAC", "WIN-", "PC").any { upper.contains(it) }
}

@Composable
internal fun PinnedPcQuickConnectSection(
    onConnectClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var target by remember { mutableStateOf(findPinnedPcTarget(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                target = findPinnedPcTarget(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pc = target ?: return

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color(0x38FFFFFF)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_pinned_pc_card")
            .clickable(onClick = onConnectClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xE0141E38),
                            Color(0xE00F2730),
                            Color(0xE0231325)
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0x442EE6A6), Color(0x4438BDF8))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Computer,
                        contentDescription = "Pinned PC",
                        tint = Color(0xFF7DD3FC),
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = pc.displayName,
                            color = Color(0xFFF8FAFC),
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = if (pc.isWifi) Icons.Rounded.Wifi else Icons.Rounded.Bluetooth,
                            contentDescription = pc.transportLabel,
                            tint = Color(0xFF2EE6A6),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = pc.subtitle,
                        color = Color(0xFFCBD5E1),
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF2EE6A6), Color(0xFF38BDF8))
                            )
                        )
                        .testTag("dashboard_pinned_pc_connect_btn")
                        .clickable(onClick = onConnectClick)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Connect",
                        color = Color(0xFF06131C),
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
