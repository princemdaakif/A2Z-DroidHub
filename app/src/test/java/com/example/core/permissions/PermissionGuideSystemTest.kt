package com.example.core.permissions

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23, 34])
class PermissionGuideSystemTest {

    @Test
    fun everyPermissionKind_hasSpecStepsAndSafeIntents() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ToolPermissionKind.entries.forEach { kind ->
            val spec = ToolPermissionHelper.specFor(kind)
            assertTrue("${kind.name} title blank", spec.title.isNotBlank())
            assertTrue("${kind.name} whyNeeded blank", spec.whyNeeded.isNotBlank())
            assertTrue("${kind.name} settingsPathSteps empty", spec.settingsPathSteps.isNotEmpty())
            val intents = ToolPermissionHelper.buildTargetIntents(context, kind)
            assertTrue("${kind.name} intents empty", intents.isNotEmpty())
            // Check that querying status never throws on API 23 or API 34.
            val granted = ToolPermissionHelper.isGranted(context, kind)
            assertNotNull(granted)
        }
    }

    @Test
    fun customReasonOverridesDefaultExplanation() {
        val spec = ToolPermissionHelper.specFor(
            ToolPermissionKind.OVERLAY,
            customReason = "Custom overlay reason for test"
        )
        assertTrue(spec.whyNeeded.contains("Custom overlay reason"))
        assertFalse(spec.settingsPathSteps.isEmpty())
    }
}
