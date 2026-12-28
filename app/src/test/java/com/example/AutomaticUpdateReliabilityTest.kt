package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.TokenCipher
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.feature.selfupdate.MigrationBackupManager
import com.example.feature.selfupdate.SelfUpdateCandidate
import com.example.feature.selfupdate.SelfUpdateManager
import com.example.feature.selfupdate.SelfUpdatePreferences
import com.example.feature.selfupdate.SelfUpdateStage
import com.example.feature.selfupdate.SelfUpdateUiState
import com.example.feature.selfupdate.SelfUpdateVerifier
import com.example.feature.store.ApkDownloadInstallManager
import com.example.feature.store.AppUpdateNotificationManager
import com.example.feature.store.DownloadPhase
import com.example.feature.tools.edgepanel.EdgePanelPreferences
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutomaticUpdateReliabilityTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var selfUpdateManager: SelfUpdateManager
    private lateinit var downloadManager: ApkDownloadInstallManager
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefsRepo = PreferencesRepository(context, TokenCipher())
        val selfUpdatePrefs = SelfUpdatePreferences(context)
        val edgePrefs = EdgePanelPreferences(context)
        val migrationBackupManager = MigrationBackupManager(
            context = context,
            preferencesRepository = prefsRepo,
            edgePanelPreferences = edgePrefs,
            selfUpdatePreferences = selfUpdatePrefs,
            quickNoteDao = db.quickNoteDao(),
            dnsRuleDao = db.dnsRuleDao(),
            clipboardDao = db.clipboardDao(),
            savedUserAppDao = db.savedUserAppDao(),
            automationDao = db.automationDao(),
            edgePanelDao = db.edgePanelDao(),
            catalogDao = db.catalogDao(),
            wallpaperDao = db.wallpaperDao(),
            downloadItemDao = db.downloadItemDao(),
            qrHistoryDao = db.qrHistoryDao(),
            scanPdfHistoryDao = db.scanPdfHistoryDao(),
            priceTrackerDao = db.priceTrackerDao()
        )
        selfUpdateManager = SelfUpdateManager(
            context = context,
            okHttpClient = OkHttpClient(),
            moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
            preferencesRepository = prefsRepo,
            selfUpdatePreferences = selfUpdatePrefs,
            migrationBackupManager = migrationBackupManager
        )
        val updateNotifManager = AppUpdateNotificationManager(
            context = context,
            catalogDao = db.catalogDao(),
            savedUserAppDao = db.savedUserAppDao(),
            appUpdateStateDao = db.appUpdateStateDao(),
            installedBuildRecordDao = db.installedBuildRecordDao(),
            microGPreferenceDao = db.microGPreferenceDao(),
            preferencesRepository = prefsRepo
        )
        downloadManager = ApkDownloadInstallManager(
            context = context,
            okHttpClient = OkHttpClient(),
            preferencesRepository = prefsRepo,
            updateNotificationManager = updateNotifManager,
            installedBuildRecordDao = db.installedBuildRecordDao(),
            downloadTaskDao = db.downloadTaskDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    @Test
    fun selfUpdate_handlePendingUserActionWhenNotResumed_neverStaysStuckInstalling() = runBlocking {
        setSelfUpdateState(
            SelfUpdateUiState(
                stage = SelfUpdateStage.INSTALLING,
                showUpdateDialog = true,
                candidate = SelfUpdateCandidate(
                    tagName = "v99.0.0",
                    versionName = "99.0.0",
                    versionCode = 999_000_000,
                    assetName = "app.apk"
                )
            )
        )
        selfUpdateManager.setForegroundActivityResumed(false)

        val confirmIntent = Intent("com.android.packageinstaller.CONFIRM_INSTALL")
        selfUpdateManager.handlePendingUserAction(confirmIntent)

        val updated = selfUpdateManager.uiState.value
        assertEquals(SelfUpdateStage.READY_TO_INSTALL, updated.stage)
        assertTrue(updated.hasPendingUserAction)
    }

    @Test
    fun selfUpdate_reconcileStateOnResumeAndCancelRecoverStuckInstalling() = runBlocking {
        val fakeApk = File.createTempFile("self_update_ready_", ".apk").apply {
            writeText("dummy-apk-content")
        }
        tempFiles += fakeApk

        setSelfUpdateState(
            SelfUpdateUiState(
                stage = SelfUpdateStage.INSTALLING,
                cachedApkPath = fakeApk.absolutePath,
                candidate = SelfUpdateCandidate(
                    tagName = "v99.0.0",
                    versionName = "99.0.0",
                    versionCode = 999_000_000,
                    assetName = fakeApk.name
                )
            )
        )

        selfUpdateManager.cancelOngoingInstall()
        assertEquals(SelfUpdateStage.READY_TO_INSTALL, selfUpdateManager.uiState.value.stage)
        assertFalse(selfUpdateManager.uiState.value.hasPendingUserAction)

        // Simulate returning to app after OEM installer was dismissed without callback
        setSelfUpdateState(
            selfUpdateManager.uiState.value.copy(stage = SelfUpdateStage.INSTALLING)
        )
        selfUpdateManager.reconcileStateOnResume()
        assertEquals(SelfUpdateStage.READY_TO_INSTALL, selfUpdateManager.uiState.value.stage)
    }

    @Test
    fun selfUpdate_reconcileStateOnResumeMarksSucceededWhenAlreadyInstalled() = runBlocking {
        val (_, installedCode) = selfUpdateManager.getInstalledVersionInfo()
        setSelfUpdateState(
            SelfUpdateUiState(
                stage = SelfUpdateStage.INSTALLING,
                candidate = SelfUpdateCandidate(
                    tagName = "v1.0.0",
                    versionName = "1.0.0",
                    versionCode = installedCode,
                    assetName = "app.apk"
                )
            )
        )

        selfUpdateManager.reconcileStateOnResume()
        assertEquals(SelfUpdateStage.SUCCEEDED, selfUpdateManager.uiState.value.stage)
    }

    @Test
    fun storeDownloadManager_queuesMultiplePendingConfirmsFifoAndRefusesNonActivityLaunch() {
        val confirm1 = Intent("action.CONFIRM_1")
        val confirm2 = Intent("action.CONFIRM_2")

        downloadManager.handleInstallResult(
            appIdExtra = "app-one",
            sessionId = 101,
            status = PackageInstaller.STATUS_PENDING_USER_ACTION,
            statusMessage = null,
            packageNameExtra = "org.example.one",
            apkPath = null,
            apkSizeBytes = 1000L,
            confirmIntent = confirm1
        )
        downloadManager.handleInstallResult(
            appIdExtra = "app-two",
            sessionId = 102,
            status = PackageInstaller.STATUS_PENDING_USER_ACTION,
            statusMessage = null,
            packageNameExtra = "org.example.two",
            apkPath = null,
            apkSizeBytes = 2000L,
            confirmIntent = confirm2
        )

        assertEquals(2, downloadManager.pendingConfirmQueueSize())
        assertEquals(DownloadPhase.INSTALLING, downloadManager.downloads.value["app-one"]?.phase)
        assertNotNull(downloadManager.downloads.value["app-two"]?.confirmIntent)

        // Non-Activity context (like BroadcastReceiver / Service) must NOT drop queued confirmations
        assertFalse(downloadManager.consumeAndLaunchPendingConfirmIntent(context))
        assertEquals(2, downloadManager.pendingConfirmQueueSize())

        // Foreground Activity consumes them strictly in FIFO order
        val activity = Robolectric.buildActivity(Activity::class.java).create().resume().get()
        assertTrue(downloadManager.consumeAndLaunchPendingConfirmIntent(activity))
        assertEquals("action.CONFIRM_1", shadowOf(activity).nextStartedActivity.action)
        assertEquals(1, downloadManager.pendingConfirmQueueSize())

        assertTrue(downloadManager.consumeAndLaunchPendingConfirmIntent(activity))
        assertEquals("action.CONFIRM_2", shadowOf(activity).nextStartedActivity.action)
        assertEquals(0, downloadManager.pendingConfirmQueueSize())
    }

    @Test
    fun selfUpdateVerifier_silentSupportAccurateForShizukuAndStandard() {
        val (shizukuSupported, shizukuReason) = SelfUpdateVerifier.evaluateSilentUpdateSupport(
            context = context,
            shizukuReady = true
        )
        assertTrue(shizukuSupported)
        assertTrue(shizukuReason.contains("Shizuku", ignoreCase = true))

        val (standardSupported, standardReason) = SelfUpdateVerifier.evaluateSilentUpdateSupport(
            context = context,
            shizukuReady = false
        )
        assertFalse(standardSupported)
        assertTrue(standardReason.isNotBlank())
    }

    @Test
    fun partFile_neverPassedToPackageManagerAndVersionParsedFromName() {
        assertEquals(20100040, SelfUpdateVerifier.parsePartFileVersionCode("update-v20100040.apk.part"))
        assertEquals(null, SelfUpdateVerifier.parsePartFileVersionCode("A2Z-DroidHub-latest.apk"))
        assertEquals(null, SelfUpdateVerifier.parsePartFileVersionCode("corrupt.part"))

        val partFile = java.io.File(context.cacheDir, "update-v20100040.apk.part").apply {
            writeBytes(ByteArray(2048) { 0x41 })
        }
        try {
            assertEquals(0, SelfUpdateVerifier.getApkArchiveVersionCode(context, partFile))
        } finally {
            partFile.delete()
        }
    }

    private fun setSelfUpdateState(state: SelfUpdateUiState) {
        val field = SelfUpdateManager::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(selfUpdateManager) as kotlinx.coroutines.flow.MutableStateFlow<SelfUpdateUiState>
        flow.value = state
    }
}
