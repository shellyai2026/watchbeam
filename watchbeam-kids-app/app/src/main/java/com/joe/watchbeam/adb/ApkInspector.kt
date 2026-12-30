package com.joe.watchbeam.adb

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Inspects local APK files before pushing to the watch: verifies ZIP structure and
 * AndroidManifest.xml, computes SHA-256, detects Wear OS Watch Face Format (WFF) packages,
 * and reads package name / label / version.
 */
object ApkInspector {

    data class ApkMetadata(
        val file: File,
        val displayName: String,
        val packageName: String?,
        val versionName: String?,
        val sizeBytes: Long,
        val sha256Short: String,
        val isWatchFaceFormat: Boolean,
        val isValidApk: Boolean,
        val validationError: String? = null
    )

    /**
     * Pure JVM-safe ZIP inspection (no Android Context required).
     */
    fun inspectZipOnly(file: File, displayName: String = file.name): ApkMetadata {
        if (!file.exists() || !file.isFile || file.length() == 0L) {
            return ApkMetadata(
                file = file,
                displayName = displayName,
                packageName = null,
                versionName = null,
                sizeBytes = 0L,
                sha256Short = "",
                isWatchFaceFormat = false,
                isValidApk = false,
                validationError = "File does not exist or is empty."
            )
        }

        val sha256 = computeSha256(file).take(12)
        return try {
            ZipFile(file).use { zip ->
                val hasManifest = zip.getEntry("AndroidManifest.xml") != null
                if (!hasManifest) {
                    return ApkMetadata(
                        file = file,
                        displayName = displayName,
                        packageName = null,
                        versionName = null,
                        sizeBytes = file.length(),
                        sha256Short = sha256,
                        isWatchFaceFormat = false,
                        isValidApk = false,
                        validationError = "Missing AndroidManifest.xml — not a valid APK."
                    )
                }
                val hasWffXml = zip.getEntry("res/raw/watchface.xml") != null ||
                    zip.getEntry("res/xml/watch_face_info.xml") != null
                val hasDex = zip.getEntry("classes.dex") != null
                val isWff = hasWffXml && !hasDex

                ApkMetadata(
                    file = file,
                    displayName = displayName,
                    packageName = null,
                    versionName = null,
                    sizeBytes = file.length(),
                    sha256Short = sha256,
                    isWatchFaceFormat = isWff,
                    isValidApk = true
                )
            }
        } catch (e: Exception) {
            ApkMetadata(
                file = file,
                displayName = displayName,
                packageName = null,
                versionName = null,
                sizeBytes = file.length(),
                sha256Short = sha256,
                isWatchFaceFormat = false,
                isValidApk = false,
                validationError = "Corrupt or invalid APK archive: ${e.message}"
            )
        }
    }

    /**
     * Full Android inspection combining ZIP checks + PackageManager archive info.
     */
    fun inspect(context: Context, file: File, fallbackName: String = file.name): ApkMetadata {
        val base = inspectZipOnly(file, fallbackName)
        if (!base.isValidApk) return base

        return runCatching {
            val pm = context.packageManager
            val flags = PackageManager.GET_META_DATA
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, flags)
            }

            if (pkgInfo != null) {
                val appInfo = pkgInfo.applicationInfo
                appInfo?.sourceDir = file.absolutePath
                appInfo?.publicSourceDir = file.absolutePath
                val label = appInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: fallbackName
                base.copy(
                    displayName = label,
                    packageName = pkgInfo.packageName,
                    versionName = pkgInfo.versionName ?: "1.0"
                )
            } else {
                base
            }
        }.getOrDefault(base)
    }

    private fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
