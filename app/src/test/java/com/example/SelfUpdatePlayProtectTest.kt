package com.example

import android.content.pm.PackageInstaller
import com.example.feature.selfupdate.SelfUpdateFailureType
import com.example.feature.selfupdate.SelfUpdateVerifier
import org.junit.Assert.assertEquals
import org.junit.Test

class SelfUpdatePlayProtectTest {

    @Test
    fun classifyInstallResult_verificationFailureIsPlayProtectBlockedNotCancelled() {
        val result = SelfUpdateVerifier.classifyInstallResult(
            status = PackageInstaller.STATUS_FAILURE_ABORTED,
            statusMessage = "INSTALL_FAILED_VERIFICATION_FAILURE: Install not allowed for file:///data/app/vmdl1298333246.tmp"
        )
        assertEquals(SelfUpdateFailureType.PLAY_PROTECT_BLOCKED, result)
    }

    @Test
    fun classifyInstallResult_plainUserCancelStaysUserCancelled() {
        val result = SelfUpdateVerifier.classifyInstallResult(
            status = PackageInstaller.STATUS_FAILURE_ABORTED,
            statusMessage = "User cancelled installation"
        )
        assertEquals(SelfUpdateFailureType.USER_CANCELLED, result)
    }
}
