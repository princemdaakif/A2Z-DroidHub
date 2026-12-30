package com.example.feature.vpn

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VpnDefaultsTest {

    @Test
    fun freshInstallDefaults_disableAutoReconnectAutoFailoverAndStandbyNotification() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = VpnPrefsStore(context)
        assertFalse("Standby notification must default OFF", prefs.isNotificationToggleEnabled())
        assertFalse("Auto-failover must default OFF", prefs.isAutoFailoverEnabled())
        assertFalse("Auto-reconnect must default OFF", prefs.isAutoReconnectEnabled())
    }
}
