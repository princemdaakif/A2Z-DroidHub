package com.example.core.compat

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.example.core.crash.GlobalCrashHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// SDK 35 triggers a known Robolectric 4.16.1 DefaultNativeRuntimeLoader.maybeCopyFonts ZipFileSystemProvider collision
// when switching sandboxes in the same class; API 23, 29, 33, and 36 cover every guarded branch here.
@Config(sdk = [23, 29, 33, 36])
class AndroidCompatHardeningTest {

    @Test
    fun getCurrentProcessName_returnsNonBlankAcrossApiMatrix() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val processName = AndroidCompatHelpers.getCurrentProcessName(context)
        assertTrue("Expected non-blank process name on API ${Build.VERSION.SDK_INT}", processName.isNotBlank())
    }

    @Test
    fun isBatterySaverActive_safeAcrossApiMatrix() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val result = runCatching { AndroidCompatHelpers.isBatterySaverActive(context) }
        assertTrue(result.isSuccess)
    }

    @Test
    fun ensureNotificationChannelCompat_safeAcrossApiMatrix() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val result = runCatching {
            AndroidCompatHelpers.ensureNotificationChannelCompat(
                context = context,
                channelId = "compat_test_channel",
                name = "Compat Test",
                importance = NotificationManager.IMPORTANCE_LOW,
                description = "Verifies safe channel creation on API 23-36"
            )
        }
        assertTrue("Channel creation threw on API ${Build.VERSION.SDK_INT}: ${result.exceptionOrNull()}", result.isSuccess)
    }

    @Test
    fun overlayWindowType_matchesOsVersion() {
        val type = AndroidCompatHelpers.overlayWindowType()
        @Suppress("DEPRECATION")
        val expected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        assertEquals(expected, type)
    }

    @Test
    fun globalCrashHandler_isCrashProcess_safeAcrossApiMatrix() {
        val result = runCatching { GlobalCrashHandler.isCrashProcess() }
        assertTrue(result.isSuccess)
        assertFalse(result.getOrDefault(true))
    }
}
