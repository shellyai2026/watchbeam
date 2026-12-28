package com.joe.watchbeam.studio

import com.android.apksig.ApkSigner
import com.joe.watchbeam.crypto.AdbKeyManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Compiles, packages (with 4-byte-aligned uncompressed `resources.arsc` for Android 11+/Wear OS 5+),
 * and signs (APK Signature Scheme v1 + v2 + v3 via Google AOSP `apksig`) a complete native
 * Wear OS WFF v2 Watch Face APK right on the phone!
 */
object WatchFaceApkBuilder {

    const val TEMPLATE_ASSET_NAME = "wff_studio_template.apk"

    data class RenderedAssets(
        val previewPng: ByteArray,
        val customBgPng: ByteArray,
        val dialOverlayPng: ByteArray,
        val handHourPng: ByteArray,
        val handMinutePng: ByteArray,
        val handSecondPng: ByteArray,
        val partHeadPng: ByteArray = previewPng,
        val partBodyPng: ByteArray = previewPng,
        val partArmLeftPng: ByteArray = previewPng,
        val partArmRightPng: ByteArray = previewPng,
        val partLegsPng: ByteArray = previewPng,
        val partFxPng: ByteArray = previewPng
    )

    /**
     * Builds and signs a complete native Wear OS WFF v2 APK into [outputSignedApk].
     */
    fun buildAndSign(
        templateStream: InputStream,
        spec: WatchFaceSpec,
        assets: RenderedAssets,
        signingIdentity: AdbKeyManager.AdbIdentity,
        workDir: File,
        outputSignedApk: File
    ): File {
        if (!workDir.exists()) workDir.mkdirs()
        outputSignedApk.parentFile?.mkdirs()

        // 1. Read template entries into memory
        val templateEntries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(templateStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory) {
                    templateEntries[entry.name] = zis.readBytes()
                }
            }
        }

        val rawManifest = templateEntries["AndroidManifest.xml"]
            ?: error("Template APK missing AndroidManifest.xml")
        val rawArsc = templateEntries["resources.arsc"]
            ?: error("Template APK missing resources.arsc")
        val rawWatchFaceInfo = templateEntries["res/xml/watch_face_info.xml"]
            ?: error("Template APK missing res/xml/watch_face_info.xml")

        // 2. Patch binary AndroidManifest.xml and resources.arsc
        val cleanName = spec.name.trim().ifBlank { "Custom Watch Face" }.take(32)
        val versionName = "1.0.${spec.versionCode}"
        val patchedManifest = BinaryResourcePatcher.patchManifestXml(
            axmlBytes = rawManifest,
            newPackageName = spec.packageName,
            versionCode = spec.versionCode,
            versionName = versionName
        )
        val patchedArsc = BinaryResourcePatcher.patchResourcesArsc(
            arscBytes = rawArsc,
            newPackageName = spec.packageName,
            newDisplayName = cleanName
        )

        // 3. Generate WFF v2 watchface.xml
        val watchFaceXmlBytes = WffXmlGenerator.generate(spec).toByteArray(Charsets.UTF_8)

        // 4. Write unsigned APK with STORED 4-byte-aligned resources.arsc (mandatory for targetSdk >= 30)
        val unsignedApk = File(workDir, "unsigned_${spec.id}.apk")
        val embeddedSpecBytes = WatchFaceDraftStore.serialize(listOf(spec)).toByteArray(Charsets.UTF_8)
        writeAlignedUnsignedApk(
            outFile = unsignedApk,
            arscBytes = patchedArsc,
            compressedEntries = linkedMapOf(
                "AndroidManifest.xml" to patchedManifest,
                "res/raw/watchface.xml" to watchFaceXmlBytes,
                "res/xml/watch_face_info.xml" to rawWatchFaceInfo,
                "res/drawable-nodpi-v4/preview.png" to assets.previewPng,
                "res/drawable-nodpi-v4/custom_bg.png" to assets.customBgPng,
                "res/drawable-nodpi-v4/dial_overlay.png" to assets.dialOverlayPng,
                "res/drawable-nodpi-v4/hand_hour.png" to assets.handHourPng,
                "res/drawable-nodpi-v4/hand_minute.png" to assets.handMinutePng,
                "res/drawable-nodpi-v4/hand_second.png" to assets.handSecondPng,
                "res/drawable-nodpi-v4/part_head.png" to assets.partHeadPng,
                "res/drawable-nodpi-v4/part_body.png" to assets.partBodyPng,
                "res/drawable-nodpi-v4/part_arm_left.png" to assets.partArmLeftPng,
                "res/drawable-nodpi-v4/part_arm_right.png" to assets.partArmRightPng,
                "res/drawable-nodpi-v4/part_legs.png" to assets.partLegsPng,
                "res/drawable-nodpi-v4/part_fx.png" to assets.partFxPng,
                "assets/watchbeam_spec.txt" to embeddedSpecBytes
            )
        )

        // 5. Sign with official Google AOSP ApkSigner (v1 + v2 + v3)
        val signerConfig = ApkSigner.SignerConfig.Builder(
            "WATCHBEAM",
            signingIdentity.privateKey,
            listOf(signingIdentity.certificate)
        ).build()

        val apkSigner = ApkSigner.Builder(listOf(signerConfig))
            .setInputApk(unsignedApk)
            .setOutputApk(outputSignedApk)
            .setMinSdkVersion(26)
            .setV1SigningEnabled(true)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(true)
            .build()
        apkSigner.sign()

        unsignedApk.delete()
        return outputSignedApk
    }

    /**
     * Writes `resources.arsc` as the very first entry using `ZipEntry.STORED` with exact
     * extra-field padding so its payload starts on a 4-byte boundary (required by Wear OS 5/6
     * and verified by `zipalign -c -v 4`).
     */
    private fun writeAlignedUnsignedApk(
        outFile: File,
        arscBytes: ByteArray,
        compressedEntries: Map<String, ByteArray>
    ) {
        val countingOut = CountingOutputStream(FileOutputStream(outFile))
        ZipOutputStream(countingOut).use { zos ->
            // Write resources.arsc UNCOMPRESSED and 4-byte aligned
            val arscName = "resources.arsc"
            val nameLen = arscName.toByteArray(Charsets.UTF_8).size
            // Local file header is 30 bytes + filename + extra
            val dataOffsetWithoutExtra = countingOut.bytesWritten + 30L + nameLen
            val padLen = ((4 - (dataOffsetWithoutExtra % 4)) % 4).toInt()

            val crc = CRC32().apply { update(arscBytes) }.value
            val arscEntry = ZipEntry(arscName).apply {
                method = ZipEntry.STORED
                size = arscBytes.size.toLong()
                compressedSize = arscBytes.size.toLong()
                this.crc = crc
                time = 0L
                if (padLen > 0) {
                    extra = ByteArray(padLen)
                }
            }
            zos.putNextEntry(arscEntry)
            zos.write(arscBytes)
            zos.closeEntry()

            // Write remaining entries with standard DEFLATE compression
            for ((name, bytes) in compressedEntries) {
                val entry = ZipEntry(name).apply {
                    method = ZipEntry.DEFLATED
                    time = 0L
                }
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
            }
        }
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
