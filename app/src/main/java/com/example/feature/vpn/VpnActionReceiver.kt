package com.example.feature.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles direct notification action buttons (Connect, Disconnect, Switch Country, Next Country)
 * so the user can toggle/switch VPN right from the notification shade without opening the app.
 */
class VpnActionReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface VpnReceiverEntryPoint {
        fun vpnController(): VpnController
    }

    override fun onReceive(context: Context, intent: Intent) {
        val appCtx = context.applicationContext
        val action = intent.action ?: return
        val controller = runCatching {
            EntryPointAccessors.fromApplication(appCtx, VpnReceiverEntryPoint::class.java)
                .vpnController()
        }.getOrNull() ?: return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_CONNECT -> {
                        if (VpnService.prepare(appCtx) != null) {
                            launchPermissionTrampoline(appCtx)
                        } else {
                            controller.connectQuickFromBackground()
                        }
                    }

                    ACTION_DISCONNECT -> {
                        controller.disconnect(userInitiated = true)
                    }

                    ACTION_SWITCH_COUNTRY -> {
                        if (VpnService.prepare(appCtx) != null) {
                            launchPermissionTrampoline(appCtx)
                        } else {
                            controller.switchCountryFromBackground()
                        }
                    }

                    ACTION_CYCLE_READY_COUNTRY -> {
                        controller.cycleReadyCountryFromBackground()
                    }

                    ACTION_SERVICE_STOPPED -> {
                        controller.onServiceStoppedBroadcast()
                    }

                    ACTION_HIDE_NOTIFICATION -> {
                        controller.setNotificationToggleEnabled(false)
                    }
                }
            } catch (t: Throwable) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(
                        appCtx,
                        "VPN action failed: ${t.localizedMessage ?: "error"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun launchPermissionTrampoline(context: Context) {
        runCatching {
            context.startActivity(
                Intent(context, VpnPrepareTrampolineActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
        }
    }

    companion object {
        const val ACTION_CONNECT = "com.example.feature.vpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.feature.vpn.ACTION_DISCONNECT"
        const val ACTION_SWITCH_COUNTRY = "com.example.feature.vpn.ACTION_SWITCH_COUNTRY"
        const val ACTION_CYCLE_READY_COUNTRY = "com.example.feature.vpn.ACTION_CYCLE_READY_COUNTRY"
        const val ACTION_SERVICE_STOPPED = "com.example.feature.vpn.ACTION_SERVICE_STOPPED"
        const val ACTION_HIDE_NOTIFICATION = "com.example.feature.vpn.ACTION_HIDE_NOTIFICATION"
    }
}
