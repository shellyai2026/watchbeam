package com.joe.watchbeam.studio

import android.content.Context
import com.android.apksig.ApkSigner
import com.joe.watchbeam.adb.ApkInspector
import com.joe.watchbeam.crypto.AdbKeyManager
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Loads ANY existing Wear OS Watch Face APK (WatchBeam Studio APKs, Solar Digital, or
 * third-party WFF watch faces backed up from the watch) so the user can either:
 *  1. Edit it directly (rename, change package ID, replace any PNG drawable, edit `res/raw/watchface.xml`)
 *     and rebuild/re-sign v2+v3 on-device while preserving ALL original animations & assets, OR
 *  2. Import its style, colors, and background artwork into WatchBeam's Visual Studio!
 */
object WffApkEditor {

    data class LoadedApkProject(
        val sourceApkFile: File,
        val originalPackageName: String,
        val originalDisplayName: String,
        val originalVersionCode: Int,
        val isWatchFaceFormat: Boolean,
        val watchFaceXml: String?,
        val drawableEntries: List<String>,
        val embeddedStudioSpec: WatchFaceSpec?
    )

    fun loadApk(context: Context?, apkFile: File, fallbackName: String = apkFile.nameWithoutExtension): LoadedApkProject {
        require(apkFile.exists() && apkFile.length() > 64) { "APK file is empty or missing." }

        val meta = if (context != null) {
            ApkInspector.inspect(context, apkFile, fallbackName)
        } else {
            ApkInspector.inspectZipOnly(apkFile, fallbackName)
        }
        require(meta.isValidApk) { meta.validationError ?: "Selected file is not a valid APK." }

        var arscPkg: String? = null
        var axmlVersionCode: Int? = null
        var watchFaceXml: String? = null
        var embeddedSpec: WatchFaceSpec? = null
        val drawables = mutableListOf<String>()

        ZipFile(apkFile).use { zip ->
            zip.getEntry("resources.arsc")?.let { entry ->
                arscPkg = BinaryResourcePatcher.readPackageNameFromArsc(zip.getInputStream(entry).readBytes())
            }
            zip.getEntry("AndroidManifest.xml")?.let { entry ->
                axmlVersionCode = BinaryResourcePatcher.readVersionCodeFromAxml(zip.getInputStream(entry).readBytes())
            }
            zip.getEntry("res/raw/watchface.xml")?.let { entry ->
                watchFaceXml = zip.getInputStream(entry).readBytes().toString(Charsets.UTF_8)
            }
            zip.getEntry("assets/watchbeam_spec.txt")?.let { entry ->
                val raw = zip.getInputStream(entry).readBytes().toString(Charsets.UTF_8)
                embeddedSpec = WatchFaceDraftStore.deserialize(raw).firstOrNull()
            }
            zip.entries().asSequence().forEach { entry ->
                val n = entry.name
                if (!entry.isDirectory && n.startsWith("res/drawable") &&
                    (n.endsWith(".png", ignoreCase = true) || n.endsWith(".webp", ignoreCase = true) || n.endsWith(".jpg", ignoreCase = true))
                ) {
                    drawables.add(n)
                }
            }
        }

        val resolvedPkg = meta.packageName ?: arscPkg ?: "com.joe.watchbeam.wf.${WatchFaceSpec.idFromName(fallbackName)}"
        val resolvedName = meta.displayName.takeIf { it.isNotBlank() && it != fallbackName }
            ?: embeddedSpec?.name
            ?: fallbackName
        val resolvedVersion = axmlVersionCode ?: embeddedSpec?.versionCode ?: 1

        return LoadedApkProject(
            sourceApkFile = apkFile,
            originalPackageName = resolvedPkg,
            originalDisplayName = resolvedName,
            originalVersionCode = resolvedVersion,
            isWatchFaceFormat = meta.isWatchFaceFormat || watchFaceXml != null,
            watchFaceXml = watchFaceXml,
            drawableEntries = drawables.sorted(),
            embeddedStudioSpec = embeddedSpec
        )
    }

    /**
     * Reads raw bytes of a single entry (e.g. `res/drawable-nodpi-v4/solar_bg.png`) from the loaded APK.
     */
    fun readEntryBytes(apkFile: File, entryPath: String): ByteArray? {
        return runCatching {
            ZipFile(apkFile).use { zip ->
                val entry = zip.getEntry(entryPath) ?: return@use null
                zip.getInputStream(entry).readBytes()
            }
        }.getOrNull()
    }

    /**
     * Smartly imports a loaded WFF APK into a Visual [WatchFaceSpec]:
     *  - If created by WatchBeam Studio (`assets/watchbeam_spec.txt`), restores exact spec!
     *  - Otherwise infers clock style, 24h, seconds, accent color, widgets, and extracts the APK's
     *    background/preview image so the user can visually remix it in Studio.
     */
    fun inferStudioSpec(project: LoadedApkProject, extractedPhotosDir: File): WatchFaceSpec {
        project.embeddedStudioSpec?.let { saved ->
            // Also restore background image if it was a custom photo
            val bgBytes = readEntryBytes(project.sourceApkFile, "res/drawable-nodpi-v4/custom_bg.png")
            val restoredPhotoPath = if (saved.backdropStyle == BackdropStyle.CUSTOM_PHOTO && bgBytes != null) {
                extractedPhotosDir.mkdirs()
                val f = File(extractedPhotosDir, "imported_${saved.id}_bg.png")
                f.writeBytes(bgBytes)
                f.absolutePath
            } else {
                saved.customPhotoPath
            }
            return saved.copy(
                versionCode = maxOf(saved.versionCode, project.originalVersionCode),
                customPhotoPath = restoredPhotoPath
            )
        }

        val xml = project.watchFaceXml.orEmpty()
        val hasAnalog = xml.contains("<AnalogClock", ignoreCase = true)
        val hasDigital = xml.contains("<DigitalClock", ignoreCase = true)
        val clockStyle = when {
            hasAnalog && hasDigital -> ClockStyle.HYBRID
            hasAnalog -> ClockStyle.ANALOG
            else -> ClockStyle.DIGITAL
        }
        val use24h = xml.contains("format=\"HH:mm\"") || xml.contains("hourFormat=\"24\"")
        val showSeconds = xml.contains("format=\"ss\"") || xml.contains("<SecondHand")

        // Pick best background artwork from APK (prefer *_bg.png / background / preview.png)
        val bgEntry = project.drawableEntries.firstOrNull { it.contains("bg", ignoreCase = true) }
            ?: project.drawableEntries.firstOrNull { it.contains("background", ignoreCase = true) }
            ?: project.drawableEntries.firstOrNull { it.contains("preview", ignoreCase = true) }
        var extractedPath: String? = null
        if (bgEntry != null) {
            val bytes = readEntryBytes(project.sourceApkFile, bgEntry)
            if (bytes != null && bytes.size > 128) {
                extractedPhotosDir.mkdirs()
                val out = File(extractedPhotosDir, "imported_${System.currentTimeMillis()}.png")
                out.writeBytes(bytes)
                extractedPath = out.absolutePath
            }
        }

        // Extract first vivid accent hex from ColorOption or Font color if available
        val hexMatch = Regex("""#(?:FF)?([0-9A-Fa-f]{6})""").findAll(xml)
            .map { "#${it.groupValues[1].uppercase()}" }
            .firstOrNull { it !in setOf("#000000", "#FFFFFF", "#F1F5F9", "#E2E8F0", "#060A12") }
            ?: "#38BDF8"

        val baseName = project.originalDisplayName.take(26).ifBlank { "Remixed Face" }
        return WatchFaceSpec(
            id = WatchFaceSpec.idFromName("$baseName remix"),
            name = "$baseName Remix".take(32),
            versionCode = 1,
            clockStyle = clockStyle,
            use24Hour = use24h,
            showSeconds = showSeconds,
            sweepSeconds = xml.contains("<Sweep"),
            backdropStyle = if (extractedPath != null) BackdropStyle.CUSTOM_PHOTO else BackdropStyle.DEEP_SPACE,
            customPhotoPath = extractedPath,
            bgDimPercent = if (extractedPath != null) 20 else 35,
            dialStyle = if (hasAnalog) DialStyle.CLASSIC_TICKS else DialStyle.NONE,
            accentColorHex = hexMatch,
            timeColorHex = "#FFFFFF",
            showDate = xml.contains("[DAY") || xml.contains("[MONTH"),
            showBatteryArc = xml.contains("[BATTERY_PERCENT]"),
            showSteps = xml.contains("[STEP_COUNT]"),
            showHeartRate = xml.contains("[HEART_RATE]"),
            showComplications = xml.contains("<ComplicationSlot")
        )
    }

    /**
     * Validates that edited `watchface.xml` is well-formed XML before repacking.
     */
    fun validateXmlWellFormed(xml: String): Result<Unit> = runCatching {
        require(xml.contains("<WatchFace")) { "XML must contain a root <WatchFace> element." }
        val dbf = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val builder = dbf.newDocumentBuilder()
        builder.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        Unit
    }

    /**
     * Repackages ANY existing watch face APK with edited `watchface.xml`, replaced PNG drawables,
     * and updated display name / package ID / versionCode, keeping `resources.arsc` uncompressed &
     * 4-byte aligned and re-signing cleanly with Google AOSP `apksig` v1 + v2 + v3.
     */
    fun rebuildAndSign(
        project: LoadedApkProject,
        newPackageName: String,
        newDisplayName: String,
        newVersionCode: Int,
        editedWatchFaceXml: String?,
        replacedDrawables: Map<String, ByteArray>,
        signingIdentity: AdbKeyManager.AdbIdentity,
        workDir: File,
        outputSignedApk: File
    ): File {
        if (editedWatchFaceXml != null) {
            validateXmlWellFormed(editedWatchFaceXml).getOrThrow()
        }
        if (!workDir.exists()) workDir.mkdirs()
        outputSignedApk.parentFile?.mkdirs()

        val unsignedApk = File(workDir, "edited_unsigned_${System.currentTimeMillis()}.apk")

        val storedEntries = LinkedHashMap<String, ByteArray>()
        val deflatedEntries = LinkedHashMap<String, ByteArray>()

        ZipFile(project.sourceApkFile).use { zip ->
            zip.entries().asSequence().forEach { entry ->
                val name = entry.name
                if (entry.isDirectory) return@forEach
                // Strip old APK signatures so apksig writes fresh valid v1/v2/v3 signatures
                if (name.startsWith("META-INF/") && (
                        name.endsWith(".SF", ignoreCase = true) ||
                            name.endsWith(".RSA", ignoreCase = true) ||
                            name.endsWith(".DSA", ignoreCase = true) ||
                            name.endsWith(".EC", ignoreCase = true) ||
                            name.equals("META-INF/MANIFEST.MF", ignoreCase = true)
                        )
                ) {
                    return@forEach
                }

                var bytes = when {
                    name == "res/raw/watchface.xml" && editedWatchFaceXml != null ->
                        editedWatchFaceXml.toByteArray(Charsets.UTF_8)
                    replacedDrawables.containsKey(name) ->
                        replacedDrawables.getValue(name)
                    else ->
                        zip.getInputStream(entry).readBytes()
                }

                if (name == "AndroidManifest.xml") {
                    bytes = BinaryResourcePatcher.patchManifestXmlArbitrary(
                        axmlBytes = bytes,
                        oldPackageName = project.originalPackageName,
                        newPackageName = newPackageName.trim().ifBlank { project.originalPackageName },
                        newVersionCode = newVersionCode
                    )
                } else if (name == "resources.arsc") {
                    bytes = BinaryResourcePatcher.patchResourcesArscArbitrary(
                        arscBytes = bytes,
                        oldPackageName = project.originalPackageName,
                        newPackageName = newPackageName.trim().ifBlank { project.originalPackageName },
                        oldDisplayName = project.originalDisplayName,
                        newDisplayName = newDisplayName.trim().ifBlank { project.originalDisplayName }
                    )
                }

                // Always keep resources.arsc and any originally STORED entries uncompressed & 4-byte aligned
                if (name == "resources.arsc" || entry.method == ZipEntry.STORED) {
                    storedEntries[name] = bytes
                } else {
                    deflatedEntries[name] = bytes
                }
            }
        }

        // Write unsigned APK with all STORED entries first, each 4-byte aligned
        val countingOut = CountingOutputStream(FileOutputStream(unsignedApk))
        ZipOutputStream(countingOut).use { zos ->
            // Put resources.arsc first
            val orderedStored = LinkedHashMap<String, ByteArray>()
            storedEntries["resources.arsc"]?.let { orderedStored["resources.arsc"] = it }
            storedEntries.forEach { (k, v) -> if (k != "resources.arsc") orderedStored[k] = v }

            for ((name, bytes) in orderedStored) {
                val nameLen = name.toByteArray(Charsets.UTF_8).size
                val dataOff = countingOut.bytesWritten + 30L + nameLen
                val padLen = ((4 - (dataOff % 4)) % 4).toInt()
                val crc = CRC32().apply { update(bytes) }.value
                val ze = ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    compressedSize = bytes.size.toLong()
                    this.crc = crc
                    time = 0L
                    if (padLen > 0) extra = ByteArray(padLen)
                }
                zos.putNextEntry(ze)
                zos.write(bytes)
                zos.closeEntry()
            }

            for ((name, bytes) in deflatedEntries) {
                val ze = ZipEntry(name).apply {
                    method = ZipEntry.DEFLATED
                    time = 0L
                }
                zos.putNextEntry(ze)
                zos.write(bytes)
                zos.closeEntry()
            }
        }

        // Re-sign cleanly with Google AOSP ApkSigner (v1 + v2 + v3)
        val signerConfig = ApkSigner.SignerConfig.Builder(
            "WATCHBEAM",
            signingIdentity.privateKey,
            listOf(signingIdentity.certificate)
        ).build()

        ApkSigner.Builder(listOf(signerConfig))
            .setInputApk(unsignedApk)
            .setOutputApk(outputSignedApk)
            .setMinSdkVersion(26)
            .setV1SigningEnabled(true)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(true)
            .build()
            .sign()

        unsignedApk.delete()
        return outputSignedApk
    }

    private class CountingOutputStream(private val delegate: FileOutputStream) : java.io.OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len
        }

        override fun flush() = delegate.flush()
        override fun close() = delegate.close()
    }
}
