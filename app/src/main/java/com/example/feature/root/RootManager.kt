package com.example.feature.root

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

enum class RootAccessState {
    NOT_ROOTED,
    ROOT_DETECTED_NEEDS_GRANT,
    ROOT_GRANTED
}

data class RootEnvironmentInfo(
    val accessState: RootAccessState = RootAccessState.NOT_ROOTED,
    val managerName: String = "None",
    val managerVersion: String = "",
    val detectedManagers: List<String> = emptyList(),
    val selinuxMode: String = "Unknown",
    val zygiskEnabled: Boolean? = null,
    val lsposedInstalled: Boolean = false,
    val lsposedVariant: String = "Not installed",
    val uidZeroConfirmed: Boolean = false,
    val diagnosticNote: String = "Tap Re-check Root to scan environment",
    val lastCheckedMs: Long = 0L
) {
    val isGranted: Boolean get() = accessState == RootAccessState.ROOT_GRANTED
    val isDetectedOrGranted: Boolean get() = accessState != RootAccessState.NOT_ROOTED

    val summaryLabel: String
        get() = when (accessState) {
            RootAccessState.ROOT_GRANTED -> buildString {
                append("Rooted (")
                append(managerName.ifBlank { "SU" })
                if (managerVersion.isNotBlank()) append(" ").append(managerVersion)
                append(")")
            }
            RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> buildString {
                val mgr = detectedManagers.firstOrNull() ?: managerName.takeIf { it != "None" } ?: "Root"
                append("$mgr detected (Grant required)")
            }
            RootAccessState.NOT_ROOTED -> "Not rooted"
        }
}

data class RootCmdResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
    val combinedOutput: String
        get() = listOf(stdout, stderr).filter { it.isNotBlank() }.joinToString("\n").trim()
}

/**
 * Centralized libsu-backed Root Engine on Dispatchers.IO.
 * Detects Magisk, KernelSU, KernelSU Next, and APatch accurately with a 3-state model
 * and supports explicit Re-check / Request Root triggers without blocking the main thread.
 */
object RootManager {

    private val configured = AtomicBoolean(false)
    private val checkMutex = Mutex()

    private val _envState = MutableStateFlow(RootEnvironmentInfo())
    val envState: StateFlow<RootEnvironmentInfo> = _envState.asStateFlow()

    private val managerPackages = listOf(
        "com.topjohnwu.magisk" to "Magisk",
        "io.github.vvb2060.magisk" to "Magisk Alpha",
        "me.weishu.kernelsu" to "KernelSU",
        "com.rifsxd.ksunext" to "KernelSU Next",
        "me.bmax.apatch" to "APatch",
        "eu.chainfire.supersu" to "SuperSU"
    )

    private val lsposedPackages = listOf(
        "org.lsposed.manager" to "LSPosed Manager",
        "io.github.lsposed.manager" to "LSPosed / Vector Manager"
    )

    private val suBinaryPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/vendor/bin/su",
        "/data/local/bin/su",
        "/data/local/xbin/su",
        "/data/adb/magisk/magisk",
        "/data/adb/ksu/bin/ksud",
        "/data/adb/ap/bin/apd"
    )

    private val rootDirHints = listOf(
        "/sbin/.magisk",
        "/debug_ramdisk/.magisk",
        "/data/adb/magisk",
        "/data/adb/ksu",
        "/data/adb/ap",
        "/data/adb/modules"
    )

    private fun ensureBuilderConfigured() {
        if (configured.compareAndSet(false, true)) {
            runCatching {
                Shell.enableVerboseLogging = false
                Shell.setDefaultBuilder(
                    Shell.Builder.create()
                        .setFlags(Shell.FLAG_MOUNT_MASTER)
                        .setTimeout(8)
                )
            }
        }
    }

    /**
     * Passive / safe startup check. Also attempts `Shell.getShell()` in IO to confirm grant
     * if su doesn't prompt or user already granted. Set [forceNewShell] = true when user taps
     * "Request / Re-check Root Access" so denied/stale shell caches are closed and re-prompted.
     */
    suspend fun refreshRootStatus(
        context: Context,
        forceNewShell: Boolean = false
    ): RootEnvironmentInfo = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            ensureBuilderConfigured()

            val detectedMgrs = detectInstalledManagerPackages(context)
            val pathHasSu = detectSuInPathOrStandardLocations()
            val dirHintExists = rootDirHints.any { runCatching { File(it).exists() }.getOrDefault(false) }

            val lsposedPkg = detectInstalledLsposedPackage(context)
            val nonRootSelinux = readNonRootSelinux()

            if (forceNewShell) {
                runCatching { Shell.getCachedShell()?.close() }
            }

            val shellResult = runCatching {
                val shell = Shell.getShell()
                val isRoot = shell.isRoot
                val idOut = if (isRoot) {
                    Shell.cmd("id").exec().out.joinToString("\n")
                } else ""
                isRoot to idOut
            }.getOrElse { false to "" }

            val shellIsRoot = shellResult.first
            val uidZeroConfirmed = shellIsRoot && shellResult.second.contains("uid=0")

            if (uidZeroConfirmed) {
                val probe = probeRootEnvironment(detectedMgrs, lsposedPkg)
                val info = RootEnvironmentInfo(
                    accessState = RootAccessState.ROOT_GRANTED,
                    managerName = probe.managerName,
                    managerVersion = probe.managerVersion,
                    detectedManagers = detectedMgrs.ifEmpty { listOf(probe.managerName) },
                    selinuxMode = probe.selinuxMode.ifBlank { nonRootSelinux },
                    zygiskEnabled = probe.zygiskEnabled,
                    lsposedInstalled = probe.lsposedInstalled,
                    lsposedVariant = probe.lsposedVariant,
                    uidZeroConfirmed = true,
                    diagnosticNote = "Root access active (uid=0) via ${probe.managerName}",
                    lastCheckedMs = System.currentTimeMillis()
                )
                _envState.value = info
                return@withLock info
            }

            // If we closed cached shell and got denied, re-evaluate hints
            val anyHintFound = detectedMgrs.isNotEmpty() || pathHasSu || dirHintExists
            val info = if (anyHintFound) {
                val mgr = detectedMgrs.firstOrNull() ?: "Root Manager"
                RootEnvironmentInfo(
                    accessState = RootAccessState.ROOT_DETECTED_NEEDS_GRANT,
                    managerName = mgr,
                    managerVersion = "",
                    detectedManagers = detectedMgrs,
                    selinuxMode = nonRootSelinux,
                    zygiskEnabled = null,
                    lsposedInstalled = lsposedPkg != null,
                    lsposedVariant = lsposedPkg ?: "Unknown (grant root to scan modules)",
                    uidZeroConfirmed = false,
                    diagnosticNote = "Root manager found — grant A2Z DroidHub in Magisk / KernelSU / APatch Superuser tab.",
                    lastCheckedMs = System.currentTimeMillis()
                )
            } else {
                RootEnvironmentInfo(
                    accessState = RootAccessState.NOT_ROOTED,
                    managerName = "None",
                    managerVersion = "",
                    detectedManagers = emptyList(),
                    selinuxMode = nonRootSelinux,
                    zygiskEnabled = null,
                    lsposedInstalled = lsposedPkg != null,
                    lsposedVariant = lsposedPkg ?: "Not installed",
                    uidZeroConfirmed = false,
                    diagnosticNote = if (Build.TAGS?.contains("test-keys") == true) {
                        "Test-keys firmware, no su binary or root manager found."
                    } else {
                        "No root manager or su binary detected."
                    },
                    lastCheckedMs = System.currentTimeMillis()
                )
            }
            _envState.value = info
            info
        }
    }

    suspend fun execRoot(command: String): RootCmdResult = withContext(Dispatchers.IO) {
        ensureBuilderConfigured()
        runCatching {
            val shell = Shell.getShell()
            if (!shell.isRoot) {
                return@withContext RootCmdResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "Root permission not granted. Grant A2Z DroidHub in your root manager first."
                )
            }
            val result = Shell.cmd(command).exec()
            RootCmdResult(
                exitCode = result.code,
                stdout = result.out.joinToString("\n").trim(),
                stderr = result.err.joinToString("\n").trim()
            )
        }.getOrElse { ex ->
            RootCmdResult(
                exitCode = -1,
                stdout = "",
                stderr = ex.message ?: "Root command execution failed"
            )
        }
    }

    suspend fun execRootScript(lines: List<String>): RootCmdResult = withContext(Dispatchers.IO) {
        ensureBuilderConfigured()
        runCatching {
            val shell = Shell.getShell()
            if (!shell.isRoot) {
                return@withContext RootCmdResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "Root permission not granted."
                )
            }
            val result = Shell.cmd(*lines.toTypedArray()).exec()
            RootCmdResult(
                exitCode = result.code,
                stdout = result.out.joinToString("\n").trim(),
                stderr = result.err.joinToString("\n").trim()
            )
        }.getOrElse { ex ->
            RootCmdResult(
                exitCode = -1,
                stdout = "",
                stderr = ex.message ?: "Root script failed"
            )
        }
    }

    fun isRootManagerPackage(pkg: String): Boolean =
        managerPackages.any { it.first == pkg }

    fun openRootManagerOrLsposed(context: Context): Boolean {
        val pm = context.packageManager
        val candidates = lsposedPackages.map { it.first } + managerPackages.map { it.first }
        for (pkg in candidates) {
            val launch = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launch != null) {
                launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                return runCatching {
                    context.startActivity(launch)
                    true
                }.getOrDefault(false)
            }
        }
        return false
    }

    fun openLsposedManager(context: Context): Boolean {
        val pm = context.packageManager
        for ((pkg, _) in lsposedPackages) {
            val launch = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launch != null) {
                launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                return runCatching {
                    context.startActivity(launch)
                    true
                }.getOrDefault(false)
            }
        }
        // Fallback: try Magisk / KSU / APatch manager since Vector / LSPosed can also open via notification
        for ((pkg, _) in managerPackages) {
            val launch = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launch != null) {
                launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                return runCatching {
                    context.startActivity(launch)
                    true
                }.getOrDefault(false)
            }
        }
        return false
    }

    private data class RootProbeResult(
        val managerName: String,
        val managerVersion: String,
        val selinuxMode: String,
        val zygiskEnabled: Boolean?,
        val lsposedInstalled: Boolean,
        val lsposedVariant: String
    )

    private fun probeRootEnvironment(
        detectedPkgs: List<String>,
        lsposedPkg: String?
    ): RootProbeResult {
        val magiskOut = runSingleRootLine("command -v magisk >/dev/null 2>&1 && magisk -v || true")
        val ksudOut = runSingleRootLine("command -v ksud >/dev/null 2>&1 && ksud -V || ([ -x /data/adb/ksu/bin/ksud ] && /data/adb/ksu/bin/ksud -V || true)")
        val apdOut = runSingleRootLine("command -v apd >/dev/null 2>&1 && apd -V || ([ -x /data/adb/ap/bin/apd ] && /data/adb/ap/bin/apd -V || true)")
        val selinux = runSingleRootLine("getenforce 2>/dev/null || cat /sys/fs/selinux/enforce 2>/dev/null").let { raw ->
            when {
                raw.equals("Enforcing", true) || raw == "1" -> "Enforcing"
                raw.equals("Permissive", true) || raw == "0" -> "Permissive"
                raw.equals("Disabled", true) -> "Disabled"
                else -> raw.ifBlank { "Unknown" }
            }
        }

        val (mgrName, mgrVer) = when {
            ksudOut.isNotBlank() -> {
                val isNext = detectedPkgs.any { it.contains("Next", true) }
                (if (isNext) "KernelSU Next" else "KernelSU") to ksudOut.lines().first().trim()
            }
            apdOut.isNotBlank() -> "APatch" to apdOut.lines().first().trim()
            magiskOut.isNotBlank() -> "Magisk" to magiskOut.lines().first().trim()
            else -> (detectedPkgs.firstOrNull() ?: "Superuser (su)") to ""
        }

        // Check Zygisk & LSPosed / Vector modules in /data/adb/modules
        val modulesRaw = runSingleRootLine("ls -1 /data/adb/modules 2>/dev/null || true")
        val moduleNames = modulesRaw.lines().map { it.trim() }.filter { it.isNotBlank() }

        val magiskZygiskSqlite = if (mgrName.contains("Magisk", true)) {
            runSingleRootLine("magisk --sqlite \"SELECT value FROM settings WHERE key='zygisk'\" 2>/dev/null || true")
        } else ""
        val zygiskActive = when {
            magiskZygiskSqlite.contains("value=1") || magiskZygiskSqlite.trim() == "1" -> true
            moduleNames.any { name ->
                name.contains("zygisk", true) && !isModuleDisabled(name)
            } -> true
            File("/data/adb/magisk/zygisk").exists() -> true
            magiskZygiskSqlite.contains("value=0") || magiskZygiskSqlite.trim() == "0" -> false
            else -> null
        }

        val vectorMod = moduleNames.firstOrNull { it.contains("vector", true) && !isModuleDisabled(it) }
        val lsposedMod = moduleNames.firstOrNull {
            (it.contains("lsposed", true) || it.contains("riru_lsposed", true) || it.contains("zygisk_lsposed", true)) &&
                !isModuleDisabled(it)
        }
        val lsposedInstalled = vectorMod != null || lsposedMod != null || lsposedPkg != null
        val lsposedVariant = when {
            vectorMod != null -> "Vector ($vectorMod)"
            lsposedMod != null -> "LSPosed ($lsposedMod)"
            lsposedPkg != null -> lsposedPkg
            else -> "Not installed"
        }

        return RootProbeResult(
            managerName = mgrName,
            managerVersion = mgrVer,
            selinuxMode = selinux,
            zygiskEnabled = zygiskActive,
            lsposedInstalled = lsposedInstalled,
            lsposedVariant = lsposedVariant
        )
    }

    private fun isModuleDisabled(moduleId: String): Boolean {
        val safe = moduleId.replace("'", "")
        return runSingleRootLine("[ -f '/data/adb/modules/$safe/disable' ] && echo 1 || echo 0").trim() == "1"
    }

    private fun runSingleRootLine(cmd: String): String = runCatching {
        Shell.cmd(cmd).exec().out.joinToString("\n").trim()
    }.getOrDefault("")

    private fun detectInstalledManagerPackages(context: Context): List<String> {
        val pm = context.packageManager
        return managerPackages.mapNotNull { (pkg, label) ->
            val installed = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
            if (installed) label else null
        }
    }

    private fun detectInstalledLsposedPackage(context: Context): String? {
        val pm = context.packageManager
        for ((pkg, label) in lsposedPackages) {
            val installed = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
            if (installed) return label
        }
        return null
    }

    private fun detectSuInPathOrStandardLocations(): Boolean {
        if (suBinaryPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }) {
            return true
        }
        val pathEnv = System.getenv("PATH").orEmpty()
        return pathEnv.split(':')
            .filter { it.isNotBlank() }
            .any { dir ->
                runCatching {
                    File(dir, "su").exists() ||
                        File(dir, "magisk").exists() ||
                        File(dir, "ksud").exists() ||
                        File(dir, "apd").exists()
                }.getOrDefault(false)
            }
    }

    private fun readNonRootSelinux(): String = runCatching {
        val f = File("/sys/fs/selinux/enforce")
        if (f.canRead()) {
            when (f.readText().trim()) {
                "1" -> "Enforcing"
                "0" -> "Permissive"
                else -> "Unknown"
            }
        } else {
            val prop = Class.forName("android.os.SystemProperties")
                .getMethod("get", String::class.java, String::class.java)
                .invoke(null, "ro.boot.selinux", "") as? String
            when {
                prop.equals("permissive", true) -> "Permissive"
                prop.equals("enforcing", true) -> "Enforcing"
                else -> "Enforcing (Restricted)"
            }
        }
    }.getOrDefault("Unknown")
}
