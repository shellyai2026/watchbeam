package com.joe.watchbeam.adb

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Inspects and stages either a standalone `.apk` OR a multi-APK split bundle
 * (`.apks`, `.xapk`, `.apkm`, or `.zip` containing nested `.apk` splits).
 *
 * Includes strict zip-slip path validation and automatically picks the base APK
 * to extract package ID, version, and Watch Face Format metadata.
 */
object SplitApkExtractor {

    data class StagedPackage(
        val displayName: String,
        val isSplitBundle: Boolean,
        val apkFiles: List<File>,
        val totalBytes: Long,
        val packageName: String?,
        val versionName: String?,
        val isWatchFaceFormat: Boolean,
        val sha256Short: String,
        val isValid: Boolean,
        val validationError: String? = null,
        val wffReport: com.joe.watchbeam.preview.WffValidator.ValidationReport? = null
    ) {
        val splitCount: Int get() = apkFiles.size
    }

    /**
     * Stages [sourceFile] (either a regular `.apk` or a split bundle `.apks`/`.xapk`/`.zip`)
     * into [stagingDir], returning a validated [StagedPackage].
     */
    fun inspectAndStage(
        context: Context?,
        sourceFile: File,
        displayName: String,
        stagingDir: File
    ): StagedPackage {
        if (!sourceFile.exists() || sourceFile.length() < 64) {
            return invalid(displayName, "File is empty or unreadable.")
        }

        val shaShort = sha256Short(sourceFile)
        val zipEntries: List<String> = try {
            ZipFile(sourceFile).use { zip ->
                zip.entries().asSequence().filter { !it.isDirectory }.map { it.name }.toList()
            }
        } catch (e: Exception) {
            return invalid(displayName, "Not a valid APK or split bundle archive (${e.message}).")
        }

        // Case 1: Standard single APK (contains AndroidManifest.xml at root)
        if (zipEntries.any { it == "AndroidManifest.xml" }) {
            val singleMeta = if (context != null) {
                ApkInspector.inspect(context, sourceFile, displayName)
            } else {
                ApkInspector.inspectZipOnly(sourceFile, displayName)
            }
            val wffReport = if (singleMeta.isValidApk) {
                com.joe.watchbeam.preview.WffValidator.validateApk(sourceFile)
            } else {
                null
            }
            return StagedPackage(
                displayName = singleMeta.displayName,
                isSplitBundle = false,
                apkFiles = listOf(sourceFile),
                totalBytes = singleMeta.sizeBytes,
                packageName = singleMeta.packageName,
                versionName = singleMeta.versionName,
                isWatchFaceFormat = singleMeta.isWatchFaceFormat,
                sha256Short = singleMeta.sha256Short,
                isValid = singleMeta.isValidApk,
                validationError = singleMeta.validationError,
                wffReport = wffReport
            )
        }

        // Case 2: Split APK bundle (.apks / .xapk / .zip containing nested .apk files)
        val nestedApkNames = zipEntries
            .filter { it.endsWith(".apk", ignoreCase = true) && !it.startsWith("__MACOSX/") }
        if (nestedApkNames.isEmpty()) {
            return invalid(
                displayName,
                "Archive contains neither AndroidManifest.xml nor nested .apk split files."
            )
        }

        // Clean & recreate stagingDir
        if (stagingDir.exists()) stagingDir.deleteRecursively()
        stagingDir.mkdirs()
        val canonicalStaging = stagingDir.canonicalFile

        val extractedApks = mutableListOf<File>()
        try {
            ZipFile(sourceFile).use { zip ->
                nestedApkNames.forEachIndexed { idx, entryName ->
                    val entry = zip.getEntry(entryName) ?: return@forEachIndexed
                    val safeLeaf = entryName.substringAfterLast('/')
                        .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        .ifBlank { "split_$idx.apk" }
                    val outFile = File(canonicalStaging, "${idx}_$safeLeaf")
                    if (!outFile.canonicalPath.startsWith(canonicalStaging.canonicalPath + File.separator)) {
                        throw SecurityException("Blocked unsafe zip entry path: $entryName")
                    }
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(outFile).use { output -> input.copyTo(output) }
                    }
                    extractedApks.add(outFile)
                }
            }
        } catch (e: Exception) {
            return invalid(displayName, "Failed to extract split APK bundle: ${e.message}")
        }

        // Validate every extracted split is a real APK with AndroidManifest.xml
        val validSplits = extractedApks.filter { f ->
            ApkInspector.inspectZipOnly(f, f.name).isValidApk
        }
        if (validSplits.isEmpty()) {
            return invalid(displayName, "None of the extracted .apk entries are valid Android APKs.")
        }

        // Order base APK first (prefer base.apk / main package APK, else largest)
        val orderedSplits = validSplits.sortedWith(
            compareByDescending<File> { it.name.contains("base", ignoreCase = true) && !it.name.contains("config", ignoreCase = true) }
                .thenByDescending { !it.name.contains("split_config", ignoreCase = true) && !it.name.contains("config.", ignoreCase = true) }
                .thenByDescending { it.length() }
        )

        val baseApk = orderedSplits.first()
        val baseMeta = if (context != null) {
            ApkInspector.inspect(context, baseApk, displayName)
        } else {
            ApkInspector.inspectZipOnly(baseApk, displayName)
        }

        val totalSplitBytes = orderedSplits.sumOf { it.length() }
        val wffReport = com.joe.watchbeam.preview.WffValidator.validateApk(baseApk)
        return StagedPackage(
            displayName = displayName,
            isSplitBundle = orderedSplits.size > 1,
            apkFiles = orderedSplits,
            totalBytes = totalSplitBytes,
            packageName = baseMeta.packageName,
            versionName = baseMeta.versionName,
            isWatchFaceFormat = baseMeta.isWatchFaceFormat,
            sha256Short = shaShort,
            isValid = true,
            wffReport = wffReport
        )
    }

    /**
     * Parses the numeric session ID from `pm install-create` output:
     * e.g., `Success: created install session [1849203812]`
     */
    fun parseInstallSessionId(output: String): String? {
        val match = Regex("""\[(\d+)]""").find(output)
        return match?.groupValues?.getOrNull(1)
    }

    private fun invalid(name: String, reason: String) = StagedPackage(
        displayName = name,
        isSplitBundle = false,
        apkFiles = emptyList(),
        totalBytes = 0L,
        packageName = null,
        versionName = null,
        isWatchFaceFormat = false,
        sha256Short = "",
        isValid = false,
        validationError = reason
    )

    private fun sha256Short(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().take(6).joinToString("") { "%02x".format(it) }
    }
}
