package com.joe.watchbeam.kids

import com.android.apksig.ApkSigner
import com.joe.watchbeam.crypto.AdbKeyManager
import com.joe.watchbeam.studio.BinaryResourcePatcher
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Compiles, packages (4-byte-aligned uncompressed `resources.arsc`), and signs (v1+v2+v3 via
 * official Google AOSP `apksig`) a native Wear OS 5/6 WFF v2 Watch Face APK right on the phone
 * from any [KidsWatchFaceSpec].
 */
object KidsWatchFaceApkBuilder {

    const val TEMPLATE_ASSET_NAME = "wff_studio_template.apk"

    data class RenderedKidsAssets(
        val previewPng: ByteArray,
        val backdropPng: ByteArray,
        val dialOverlayPng: ByteArray,
        val handHourPng: ByteArray,
        val handMinutePng: ByteArray,
        val handSecondPng: ByteArray,
        val stickerSlotPngs: List<ByteArray>, // exactly 6 entries matching STICKER_SLOT_RESOURCES
        val plasmaAmbientPng: ByteArray = ByteArray(0),
        val lightningBoltPngs: Map<String, ByteArray> = emptyMap()
    )

    fun buildAndSign(
        templateStream: InputStream,
        spec: KidsWatchFaceSpec,
        assets: RenderedKidsAssets,
        signingIdentity: AdbKeyManager.AdbIdentity,
        workDir: File,
        outputSignedApk: File
    ): File {
        require(assets.stickerSlotPngs.size == 6) { "Expected 6 sticker slot PNGs." }
        if (!workDir.exists()) workDir.mkdirs()
        outputSignedApk.parentFile?.mkdirs()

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

        val cleanName = spec.name.trim().ifBlank { "My Fun Watch" }.take(32)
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

        val watchFaceXmlBytes = KidsWffXmlGenerator.generate(spec).toByteArray(Charsets.UTF_8)
        val unsignedApk = File(workDir, "kids_unsigned_${spec.id}.apk")

        val fallback1x1 = templateEntries["res/drawable-nodpi-v4/plasma_ambient.png"] ?: assets.backdropPng
        val entries = linkedMapOf(
            "AndroidManifest.xml" to patchedManifest,
            "res/raw/watchface.xml" to watchFaceXmlBytes,
            "res/xml/watch_face_info.xml" to rawWatchFaceInfo,
            "res/drawable-nodpi-v4/preview.png" to assets.previewPng,
            "res/drawable-nodpi-v4/custom_bg.png" to assets.backdropPng,
            "res/drawable-nodpi-v4/dial_overlay.png" to assets.dialOverlayPng,
            "res/drawable-nodpi-v4/hand_hour.png" to assets.handHourPng,
            "res/drawable-nodpi-v4/hand_minute.png" to assets.handMinutePng,
            "res/drawable-nodpi-v4/hand_second.png" to assets.handSecondPng,
            "res/drawable-nodpi-v4/plasma_ambient.png" to (assets.plasmaAmbientPng.takeIf { it.isNotEmpty() } ?: fallback1x1)
        )
        KidsWffXmlGenerator.STICKER_SLOT_RESOURCES.forEachIndexed { idx, resName ->
            entries["res/drawable-nodpi-v4/$resName.png"] = assets.stickerSlotPngs[idx]
        }
        KidsWffXmlGenerator.LIGHTNING_BOLT_RESOURCES.forEach { resName ->
            val pngBytes = assets.lightningBoltPngs[resName]?.takeIf { it.isNotEmpty() }
                ?: templateEntries["res/drawable-nodpi-v4/$resName.png"]
                ?: fallback1x1
            entries["res/drawable-nodpi-v4/$resName.png"] = pngBytes
        }

        writeAlignedUnsignedApk(
            outFile = unsignedApk,
            arscBytes = patchedArsc,
            compressedEntries = entries
        )

        val signerConfig = ApkSigner.SignerConfig.Builder(
            "WATCHBEAM_KIDS",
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

    private fun writeAlignedUnsignedApk(
        outFile: File,
        arscBytes: ByteArray,
        compressedEntries: Map<String, ByteArray>
    ) {
        val countingOut = CountingOutputStream(FileOutputStream(outFile))
        ZipOutputStream(countingOut).use { zos ->
            val arscName = "resources.arsc"
            val nameLen = arscName.toByteArray(Charsets.UTF_8).size
            val dataOffsetWithoutExtra = countingOut.bytesWritten + 30L + nameLen
            val padLen = ((4 - (dataOffsetWithoutExtra % 4)) % 4).toInt()

            val crc = CRC32().apply { update(arscBytes) }.value
            val arscEntry = ZipEntry(arscName).apply {
                method = ZipEntry.STORED
                size = arscBytes.size.toLong()
                compressedSize = arscBytes.size.toLong()
                this.crc = crc
                time = 0L
                if (padLen > 0) extra = ByteArray(padLen)
            }
            zos.putNextEntry(arscEntry)
            zos.write(arscBytes)
            zos.closeEntry()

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
