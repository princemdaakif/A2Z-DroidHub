package com.example.feature.vpn

import android.app.Activity
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Tiny transparent trampoline Activity used ONLY on the very first VPN connection
 * triggered from Quick Settings or the Notification Toggle when Android still requires
 * the system OS `VpnService.prepare()` dialog. Never opens MainActivity.
 */
@AndroidEntryPoint
class VpnPrepareTrampolineActivity : ComponentActivity() {

    @Inject lateinit var vpnController: VpnController

    private val prepareLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                vpnController.connectQuickFromBackground()
            }
        } else {
            Toast.makeText(this, "VPN permission cancelled", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prepIntent = VpnService.prepare(this)
        if (prepIntent == null) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                vpnController.connectQuickFromBackground()
            }
            finish()
        } else {
            prepareLauncher.launch(prepIntent)
        }
    }
}
