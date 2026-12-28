package com.example.feature.tools.drivechecker

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks the currently active test subfolder and test filenames so that leftover
 * test data created by this tool can always be removed after cancel, crash, or restart
 * without ever touching any user files.
 */
@Singleton
class DriveCheckCleanupStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class PendingRun(
        val treeUriString: String,
        val folderName: String,
        val fileNames: Set<String>
    )

    fun loadPendingRun(): PendingRun? {
        val treeUri = prefs.getString(KEY_TREE_URI, null)?.takeIf { it.isNotBlank() } ?: return null
        val folderName = prefs.getString(KEY_FOLDER_NAME, null)?.takeIf { it.startsWith(FOLDER_PREFIX) } ?: return null
        val files = prefs.getStringSet(KEY_FILE_NAMES, emptySet())?.toSet() ?: emptySet()
        return PendingRun(treeUri, folderName, files)
    }

    fun recordFolder(treeUriString: String, folderName: String) {
        require(folderName.startsWith(FOLDER_PREFIX)) { "Refusing to track non-test folder name" }
        prefs.edit()
            .putString(KEY_TREE_URI, treeUriString)
            .putString(KEY_FOLDER_NAME, folderName)
            .putStringSet(KEY_FILE_NAMES, emptySet())
            .commit()
    }

    fun recordFile(fileName: String) {
        val current = prefs.getStringSet(KEY_FILE_NAMES, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(fileName)
        prefs.edit()
            .putStringSet(KEY_FILE_NAMES, current)
            .commit()
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_TREE_URI)
            .remove(KEY_FOLDER_NAME)
            .remove(KEY_FILE_NAMES)
            .commit()
    }

    companion object {
        const val FOLDER_PREFIX = ".a2z_drive_check_"
        private const val PREFS_NAME = "a2z_drive_check_cleanup"
        private const val KEY_TREE_URI = "pending_tree_uri"
        private const val KEY_FOLDER_NAME = "pending_folder_name"
        private const val KEY_FILE_NAMES = "pending_file_names"
    }
}
