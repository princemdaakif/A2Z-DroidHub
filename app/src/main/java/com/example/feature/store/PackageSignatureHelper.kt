package com.example.feature.store

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

data class InstalledPackageInspection(
    val packageName: String,
    val isInstalled: Boolean,
    val versionName: String?,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val isUpdatedSystemApp: Boolean,
    val signerSha256Set: Set<String>,
    val signerSubjects: List<String>,
    val isGoogleSigned: Boolean,
    val isMicroGSigned: Boolean,
    val systemConflictTitle: String?,
    val systemConflictReason: String?
) {
    val hasSystemConflict: Boolean
        get() = systemConflictReason != null
}

object PackageSignatureHelper {

    private const val GMS_PACKAGE = "com.google.android.gms"

    // Well-known SHA-256 signing certificate fingerprints for Google Play Services (GMS)
    private val GOOGLE_GMS_SHA256 = setOf(
        "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83",
        "7aae7e51f06dd918457f4dfa182b464f11e99b6f11ecc142799085921d051d9f",
        "1975b2f17177bc89a5dff31f9e64a6cae281a53dc1d1d59b1d147fe1c82afa00",
        "24bb24c05e47e0aefa68a58a766179d9b613a600fd317b5374d5f8e32b3432ef"
    )

    // Known microG / Nanolx / ReVanced / Morphe certificate SHA-256 fingerprints
    private val MICROG_SHA256 = setOf(
        "9bd06727e62796c0130eb6dab39b73157451582cbd138e86c468acc395d14165", // microG GmsCore
        "e2402c7b21010eb1b6067f9897be4fcbb2e249892170a8352f44d0e0470b1db1", // Nanolx microG
        "3c6205eb6b36888e02400147f9b86c57a3eb7806c7ef8374a66270e5e46b4827"  // ReVanced GmsCore
    )

    private val MICROG_SUBJECT_HINTS = listOf("microg", "nanolx", "revanced", "morphe", "marvin")
    private val GOOGLE_SUBJECT_HINTS = listOf("google", "android", "gms")

    @Suppress("DEPRECATION")
    fun inspect(context: Context, packageName: String): InstalledPackageInspection {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val pkgInfo: PackageInfo = runCatching {
            pm.getPackageInfo(packageName, flags)
        }.getOrNull() ?: return InstalledPackageInspection(
            packageName = packageName,
            isInstalled = false,
            versionName = null,
            versionCode = 0L,
            isSystemApp = false,
            isUpdatedSystemApp = false,
            signerSha256Set = emptySet(),
            signerSubjects = emptyList(),
            isGoogleSigned = false,
            isMicroGSigned = false,
            systemConflictTitle = null,
            systemConflictReason = null
        )

        val appFlags = pkgInfo.applicationInfo?.flags ?: 0
        val isSystem = (appFlags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSystem = (appFlags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            pkgInfo.versionCode.toLong()
        }

        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.signingInfo?.let { info ->
                if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            }?.toList().orEmpty()
        } else {
            pkgInfo.signatures?.toList().orEmpty()
        }

        val shaSet = mutableSetOf<String>()
        val subjects = mutableListOf<String>()
        val certFactory = runCatching { CertificateFactory.getInstance("X.509") }.getOrNull()
        val digest = runCatching { MessageDigest.getInstance("SHA-256") }.getOrNull()

        for (sig in signers) {
            val bytes = sig.toByteArray()
            if (digest != null) {
                val hash = digest.digest(bytes).joinToString("") { "%02x".format(it) }
                shaSet += hash.lowercase()
                digest.reset()
            }
            if (certFactory != null) {
                runCatching {
                    val cert = certFactory.generateCertificate(ByteArrayInputStream(bytes)) as? X509Certificate
                    if (cert != null) {
                        subjects += "${cert.subjectX500Principal.name} | ${cert.issuerX500Principal.name}"
                    }
                }
            }
        }

        val isMicroGSigned = shaSet.any { it in MICROG_SHA256 } ||
            subjects.any { subj ->
                val lower = subj.lowercase()
                MICROG_SUBJECT_HINTS.any { lower.contains(it) }
            }

        val isGoogleSigned = !isMicroGSigned && (
            shaSet.any { it in GOOGLE_GMS_SHA256 } ||
                subjects.any { subj ->
                    val lower = subj.lowercase()
                    GOOGLE_SUBJECT_HINTS.any { lower.contains(it) }
                }
            )

        val (conflictTitle, conflictReason) = when {
            packageName == GMS_PACKAGE && (isGoogleSigned || (isSystem && !isMicroGSigned)) -> {
                "Google Play Services is installed (not microG)" to
                    "Cannot be installed next to real Google services"
            }
            packageName != GMS_PACKAGE && (isSystem || isUpdatedSystem) -> {
                "System app installed (cannot replace)" to
                    "Preinstalled system app cannot be replaced"
            }
            else -> null to null
        }

        return InstalledPackageInspection(
            packageName = packageName,
            isInstalled = true,
            versionName = pkgInfo.versionName,
            versionCode = versionCode,
            isSystemApp = isSystem,
            isUpdatedSystemApp = isUpdatedSystem,
            signerSha256Set = shaSet,
            signerSubjects = subjects,
            isGoogleSigned = isGoogleSigned,
            isMicroGSigned = isMicroGSigned,
            systemConflictTitle = conflictTitle,
            systemConflictReason = conflictReason
        )
    }

    fun isGooglePlayServicesPresent(context: Context): Boolean {
        val gms = inspect(context, GMS_PACKAGE)
        return gms.isInstalled && (gms.isGoogleSigned || (gms.isSystemApp && !gms.isMicroGSigned))
    }

    fun isAuthenticMicroGInstalled(context: Context): Boolean {
        val revanced = inspect(context, "app.revanced.android.gms")
        if (revanced.isInstalled && !revanced.hasSystemConflict) return true
        val morphe = inspect(context, "app.morphe.android.gms")
        if (morphe.isInstalled && !morphe.hasSystemConflict) return true
        val vanced = inspect(context, "com.mgoogle.android.gms")
        if (vanced.isInstalled && !vanced.hasSystemConflict) return true
        val gms = inspect(context, GMS_PACKAGE)
        return gms.isInstalled && !gms.hasSystemConflict
    }

    fun isMicroGInstalledForPackage(context: Context, requiredMicroGPackage: String): Boolean {
        return when (requiredMicroGPackage) {
            ReleaseChannelFilter.MORPHE_GMS_PACKAGE -> {
                val morphe = inspect(context, ReleaseChannelFilter.MORPHE_GMS_PACKAGE)
                morphe.isInstalled && !morphe.hasSystemConflict
            }
            ReleaseChannelFilter.REVANCED_GMS_PACKAGE -> {
                val revanced = inspect(context, ReleaseChannelFilter.REVANCED_GMS_PACKAGE)
                if (revanced.isInstalled && !revanced.hasSystemConflict) return true
                val vanced = inspect(context, "com.mgoogle.android.gms")
                vanced.isInstalled && !vanced.hasSystemConflict
            }
            else -> isAuthenticMicroGInstalled(context)
        }
    }

    @Suppress("DEPRECATION")
    fun extractArchiveSignerSha256(context: Context, apkFilePath: String): Set<String> {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFilePath,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                pm.getPackageArchiveInfo(apkFilePath, flags)
            }
        }.getOrNull() ?: return emptySet()

        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.signingInfo?.let { info ->
                if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            }?.toList().orEmpty()
        } else {
            pkgInfo.signatures?.toList().orEmpty()
        }
        if (signers.isEmpty()) return emptySet()

        val digest = runCatching { MessageDigest.getInstance("SHA-256") }.getOrNull() ?: return emptySet()
        return buildSet {
            for (sig in signers) {
                val hash = digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
                add(hash.lowercase())
                digest.reset()
            }
        }
    }

    fun hasMatchingSigner(installedSigners: Set<String>, candidateSigners: Set<String>): Boolean {
        if (installedSigners.isEmpty()) return true
        if (candidateSigners.isEmpty()) return false
        val normalizedInstalled = installedSigners.map { it.replace(":", "").trim().lowercase() }.toSet()
        return candidateSigners.any { it.replace(":", "").trim().lowercase() in normalizedInstalled }
    }
}
