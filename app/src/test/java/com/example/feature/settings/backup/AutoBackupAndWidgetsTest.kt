package com.example.feature.settings.backup

import com.example.feature.home.widget.WidgetRegistry
import com.example.feature.home.widget.formatDownloadMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class AutoBackupAndWidgetsTest {

    @Test
    fun widgetRegistryHasAll18UniqueWidgets() {
        val all = WidgetRegistry.allWidgets
        assertEquals(18, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.receiverClass }.toSet().size)

        val ids = all.map { it.id }.toSet()
        assertTrue(ids.contains(WidgetRegistry.ID_USEFUL_TOOLS))
        assertTrue(ids.contains(WidgetRegistry.ID_CHARGE_GUARD))
        assertTrue(ids.contains(WidgetRegistry.ID_VPN_DNS))
        assertTrue(ids.contains(WidgetRegistry.ID_DOWNLOADER_QUEUE))
        assertTrue(ids.contains(WidgetRegistry.ID_REMOTE_TRANSFER))
    }

    @Test
    fun retentionPruningRemovesOnlyOldestSnapshotsBeyondLimit() {
        val tempDir = createTempDirectory("auto_backup_test").toFile()
        try {
            val files = (1..7).map { idx ->
                val f = File(tempDir, "a2z_auto_backup_2026120${idx}_120000_000.json")
                f.writeText("{\"idx\":$idx}")
                f.setLastModified(idx * 10_000L)
                f
            }
            // Non-backup file must be ignored by retention logic
            val unrelated = File(tempDir, "notes.txt").apply { writeText("keep") }

            val expired = AutoBackupManager.selectExpiredSnapshots(files + unrelated, maxKeep = 3)
            assertEquals(4, expired.size)
            assertEquals(
                setOf(1, 2, 3, 4).map { "a2z_auto_backup_2026120${it}_120000_000.json" }.toSet(),
                expired.map { it.name }.toSet()
            )

            val removed = AutoBackupManager.pruneOldSnapshots(tempDir, maxKeep = 3)
            assertEquals(4, removed)
            assertTrue(unrelated.exists())
            assertEquals(3, tempDir.listFiles()?.count { it.name.startsWith("a2z_auto_backup_") })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun backupFrequencyParsingHandlesDefaultsSafely() {
        assertEquals(AutoBackupFrequency.OFF, AutoBackupFrequency.fromName(null))
        assertEquals(AutoBackupFrequency.OFF, AutoBackupFrequency.fromName("unknown"))
        assertEquals(AutoBackupFrequency.DAILY, AutoBackupFrequency.fromName("daily"))
        assertEquals(AutoBackupFrequency.WEEKLY, AutoBackupFrequency.fromName("WEEKLY"))
        assertEquals(AutoBackupFrequency.BIWEEKLY, AutoBackupFrequency.fromName("BIWEEKLY"))
    }

    @Test
    fun downloadMetaFormatsBytesAndSpeedCleanly() {
        val meta = formatDownloadMeta(5L * 1024L * 1024L, 10L * 1024L * 1024L, 1024L * 1024L)
        assertTrue(meta.contains("/"))
        assertTrue(meta.contains("/s"))
        assertEquals("", formatDownloadMeta(0L, 0L, 0L))
    }
}
