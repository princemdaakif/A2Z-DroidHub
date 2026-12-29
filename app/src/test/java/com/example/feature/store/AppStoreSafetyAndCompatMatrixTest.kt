package com.example.feature.store

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.feature.tools.pricetracker.SmartPriceVerifier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23, 29, 33, 35, 36])
class AppStoreSafetyAndCompatMatrixTest {

    @Test
    fun trustedDownloadHost_enforcesHttpsOnlyAndTrustedDomains() {
        assertTrue(ApkDownloadInstallManager.isTrustedDownloadHost("https://f-droid.org/repo/app.apk"))
        assertTrue(ApkDownloadInstallManager.isTrustedDownloadHost("https://github.com/org/repo/releases/download/v1/app.apk"))
        assertTrue(ApkDownloadInstallManager.isTrustedDownloadHost("https://objects.githubusercontent.com/some/file.apk"))

        // Non-HTTPS must be rejected even for trusted domains
        assertFalse(ApkDownloadInstallManager.isTrustedDownloadHost("http://f-droid.org/repo/app.apk"))
        assertFalse(ApkDownloadInstallManager.isTrustedDownloadHost("http://github.com/org/repo/app.apk"))
        assertFalse(ApkDownloadInstallManager.isTrustedDownloadHost("javascript:alert(1)"))
        assertFalse(ApkDownloadInstallManager.isTrustedDownloadHost("https://evil.example.com/fake.apk"))
        assertFalse(ApkDownloadInstallManager.isTrustedDownloadHost(""))
    }

    @Test
    fun hasMatchingSigner_acceptsMatchingAndRejectsMismatch() {
        val installed = setOf("AA:BB:CC:11")
        assertTrue(PackageSignatureHelper.hasMatchingSigner(installed, setOf("aa:bb:cc:11")))
        assertTrue(PackageSignatureHelper.hasMatchingSigner(installed, setOf("AA:BB:CC:11", "DD:EE:FF:22")))
        assertFalse(PackageSignatureHelper.hasMatchingSigner(installed, setOf("99:88:77:66")))
        assertFalse(PackageSignatureHelper.hasMatchingSigner(installed, emptySet()))
    }

    @Test
    fun packageSignatureHelper_isSafeAcrossAndroidVersions() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val inspection = PackageSignatureHelper.inspect(ctx, ctx.packageName)
        assertNotNull(inspection)

        val archiveSigners = PackageSignatureHelper.extractArchiveSignerSha256(ctx, "/nonexistent/fake.apk")
        assertTrue(archiveSigners.isEmpty())
    }

    @Test
    fun connectivityCheck_isSafeAcrossAndroidVersions() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // Just verify no SecurityException / NoSuchMethodError across API 23..36
        SmartPriceVerifier.isDeviceOnline(ctx)
    }
}
