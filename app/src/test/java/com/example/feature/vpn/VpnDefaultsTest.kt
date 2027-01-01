package com.example.feature.vpn

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VpnDefaultsTest {

    @Test
    fun freshInstallDefaults_enableSmoothFailoverAndReconnectWhileKeepingNotificationOff() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = VpnPrefsStore(context)
        assertFalse("Standby notification must default OFF", prefs.isNotificationToggleEnabled())
        assertTrue("Auto-failover must default ON", prefs.isAutoFailoverEnabled())
        assertTrue("Auto-reconnect must default ON", prefs.isAutoReconnectEnabled())
    }
}
