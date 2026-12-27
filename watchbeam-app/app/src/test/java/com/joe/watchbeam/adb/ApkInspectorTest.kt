package com.joe.watchbeam.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkInspectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun recognizesBundledSolarDigitalAsValidWatchFaceFormatApk() {
        val bundled = File("src/main/assets/SolarDigital-Watch8-v1.0.1.apk")
        assertTrue(bundled.exists())

        val meta = ApkInspector.inspectZipOnly(bundled, "Solar Digital")
        assertTrue(meta.isValidApk)
        assertTrue(meta.isWatchFaceFormat)
        assertTrue(meta.sizeBytes > 100_000L)
        assertEquals(12, meta.sha256Short.length)
    }

    @Test
    fun distinguishesRegularAppApkFromWatchFaceFormat() {
        val regularApk = tempFolder.newFile("regular.apk")
        ZipOutputStream(FileOutputStream(regularApk)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("fake-manifest".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write("fake-dex".toByteArray())
            zos.closeEntry()
        }

        val meta = ApkInspector.inspectZipOnly(regularApk)
        assertTrue(meta.isValidApk)
        assertFalse(meta.isWatchFaceFormat)
    }

    @Test
    fun rejectsCorruptAndMissingManifestFiles() {
        val garbage = tempFolder.newFile("corrupt.apk")
        garbage.writeText("not a zip archive")
        val corruptMeta = ApkInspector.inspectZipOnly(garbage)
        assertFalse(corruptMeta.isValidApk)
        assertTrue(corruptMeta.validationError?.contains("Corrupt") == true)

        val noManifest = tempFolder.newFile("plain.zip")
        ZipOutputStream(FileOutputStream(noManifest)).use { zos ->
            zos.putNextEntry(ZipEntry("readme.txt"))
            zos.write("hello".toByteArray())
            zos.closeEntry()
        }
        val noManifestMeta = ApkInspector.inspectZipOnly(noManifest)
        assertFalse(noManifestMeta.isValidApk)
        assertTrue(noManifestMeta.validationError?.contains("AndroidManifest.xml") == true)
    }
}
