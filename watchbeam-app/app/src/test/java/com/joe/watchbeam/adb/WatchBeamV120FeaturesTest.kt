package com.joe.watchbeam.adb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WatchBeamV120FeaturesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun syncPullStream_transfersBundledApkBitExactOverPipedMockServer() {
        val bundledApk = File("src/main/assets/SolarDigital-Watch8-v1.0.1.apk")
        assertTrue(bundledApk.exists())
        val expected = bundledApk.readBytes()

        val clientToServerOut = PipedOutputStream()
        val serverIn = PipedInputStream(clientToServerOut, 64 * 1024)
        val serverToClientOut = PipedOutputStream()
        val clientIn = PipedInputStream(serverToClientOut, 64 * 1024)

        var requestedPath = ""
        var quitSeen = false

        val serverThread = Thread {
            val header = ByteArray(8)
            var read = 0
            while (read < 8) {
                val n = serverIn.read(header, read, 8 - read)
                if (n < 0) break
                read += n
            }
            assertEquals("RECV", String(header, 0, 4, Charsets.US_ASCII))
            val pathLen = ByteBuffer.wrap(header, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val pathBytes = ByteArray(pathLen)
            var pr = 0
            while (pr < pathLen) {
                val n = serverIn.read(pathBytes, pr, pathLen - pr)
                if (n < 0) break
                pr += n
            }
            requestedPath = String(pathBytes, Charsets.UTF_8)

            // Stream file in 24 KB DATA chunks
            var offset = 0
            while (offset < expected.size) {
                val chunkLen = minOf(24 * 1024, expected.size - offset)
                val hdr = ByteBuffer.allocate(8)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .put("DATA".toByteArray(Charsets.US_ASCII))
                    .putInt(chunkLen)
                    .array()
                serverToClientOut.write(hdr)
                serverToClientOut.write(expected, offset, chunkLen)
                serverToClientOut.flush()
                offset += chunkLen
            }

            // Send DONE
            val done = ByteBuffer.allocate(8)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put("DONE".toByteArray(Charsets.US_ASCII))
                .putInt(0)
                .array()
            serverToClientOut.write(done)
            serverToClientOut.flush()

            // Expect QUIT
            val quitBuf = ByteArray(8)
            val qn = serverIn.read(quitBuf)
            if (qn == 8 && String(quitBuf, 0, 4, Charsets.US_ASCII) == "QUIT") {
                quitSeen = true
            }
        }
        serverThread.start()

        val dest = ByteArrayOutputStream()
        var lastProgress = 0L
        val res = AdbSyncProtocol.pullStream(
            remotePath = "/data/app/base.apk",
            destination = dest,
            syncOut = clientToServerOut,
            syncIn = clientIn
        ) { rec -> lastProgress = rec }

        serverThread.join(5000)

        assertTrue(res is AdbSyncProtocol.PullResult.Ok)
        assertEquals(expected.size.toLong(), (res as AdbSyncProtocol.PullResult.Ok).bytesReceived)
        assertEquals(expected.size.toLong(), lastProgress)
        assertEquals("/data/app/base.apk", requestedPath)
        assertTrue("Expected QUIT frame after RECV DONE", quitSeen)
        assertArrayEquals(
            MessageDigest.getInstance("SHA-256").digest(expected),
            MessageDigest.getInstance("SHA-256").digest(dest.toByteArray())
        )
    }

    @Test
    fun syncPullStream_returnsFailOnRemoteError() {
        val msg = "No such file or directory".toByteArray(Charsets.UTF_8)
        val failFrame = ByteBuffer.allocate(8 + msg.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put("FAIL".toByteArray(Charsets.US_ASCII))
            .putInt(msg.size)
            .put(msg)
            .array()

        val res = AdbSyncProtocol.pullStream(
            remotePath = "/data/local/tmp/missing.png",
            destination = ByteArrayOutputStream(),
            syncOut = ByteArrayOutputStream(),
            syncIn = failFrame.inputStream()
        )
        assertTrue(res is AdbSyncProtocol.PullResult.Fail)
        assertEquals("No such file or directory", (res as AdbSyncProtocol.PullResult.Fail).message)
    }

    @Test
    fun splitApkExtractor_extractsOrdersAndValidatesXapkSplitBundle() {
        val bundledApk = File("src/main/assets/SolarDigital-Watch8-v1.0.1.apk")
        val realApkBytes = bundledApk.readBytes()

        val xapkFile = File(tempFolder.root, "sample_wear_app.xapk")
        ZipOutputStream(xapkFile.outputStream()).use { zos ->
            // Include non-APK metadata + macOS junk + traversal name + base/split APKs
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write("""{"package_name":"com.example.wear"}""".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("__MACOSX/._base.apk"))
            zos.write("junk".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("splits/split_config.arm64_v8a.apk"))
            zos.write(realApkBytes)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("../../base.apk"))
            zos.write(realApkBytes)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("splits/split_config.xxhdpi.apk"))
            zos.write(realApkBytes)
            zos.closeEntry()
        }

        val stagingDir = File(tempFolder.root, "staged_splits")
        val staged = SplitApkExtractor.inspectAndStage(
            context = null,
            sourceFile = xapkFile,
            displayName = "sample_wear_app.xapk",
            stagingDir = stagingDir
        )

        assertTrue("Split bundle should be valid: ${staged.validationError}", staged.isValid)
        assertTrue("Should detect split bundle", staged.isSplitBundle)
        assertEquals(3, staged.splitCount)
        assertTrue(
            "Base APK must be ordered first, got ${staged.apkFiles.first().name}",
            staged.apkFiles.first().name.contains("base", ignoreCase = true)
        )
        // Verify zip-slip stayed strictly inside stagingDir
        staged.apkFiles.forEach { file ->
            assertTrue(file.canonicalPath.startsWith(stagingDir.canonicalPath))
        }
    }

    @Test
    fun splitApkExtractor_parsesPmInstallSessionId() {
        assertEquals(
            "1849203812",
            SplitApkExtractor.parseInstallSessionId("Success: created install session [1849203812]\n")
        )
        assertEquals(null, SplitApkExtractor.parseInstallSessionId("Failure [INSTALL_FAILED]"))
    }

    @Test
    fun watchShellParsers_parseDfStorageAndPackagesWithPaths() {
        val dfOutput = """
            Filesystem       1K-blocks    Used Available Use% Mounted on
            /dev/block/dm-30  24117248 9437184  14680064  40% /data
        """.trimIndent()
        val (freeMb, totalMb) = WatchShellParsers.parseDfKilobytes(dfOutput)
        assertEquals(14336L, freeMb)
        assertEquals(23552L, totalMb)

        val pmOutput = """
            package:/data/app/~~aaa/com.spotify.music-1/base.apk=com.spotify.music
            package:/data/app/~~bbb/com.joe.watchface.solardigital-2/base.apk=com.joe.watchface.solardigital
        """.trimIndent()
        val pkgs = WatchShellParsers.parsePackageList(pmOutput)
        assertEquals(2, pkgs.size)
        // Watch face candidate should sort first
        assertEquals("com.joe.watchface.solardigital", pkgs[0].packageName)
        assertTrue(pkgs[0].isWatchFaceCandidate)
        assertEquals("/data/app/~~bbb/com.joe.watchface.solardigital-2/base.apk", pkgs[0].apkPath)
        assertEquals("com.spotify.music", pkgs[1].packageName)
        assertFalse(pkgs[1].isWatchFaceCandidate)
        assertEquals("Music", pkgs[1].displayLabel)
    }

    @Test
    fun installHistoryStore_roundTripsEscapedFieldsAndCapsAtTwenty() {
        val entries = (1..25).map { idx ->
            InstallHistoryEntry(
                displayName = "App |$idx| \\ Test",
                packageName = "com.example.app$idx",
                versionName = "1.0.$idx",
                isSplitBundle = idx % 2 == 0,
                success = idx % 3 != 0,
                summary = if (idx % 3 != 0) "Installed" else "Failure [ERR_$idx]",
                timestampMs = 1_700_000_000_000L + idx * 1000L
            )
        }
        val raw = InstallHistoryStore.serialize(entries)
        val restored = InstallHistoryStore.deserialize(raw)
        assertEquals(20, restored.size)
        assertEquals("App |1| \\ Test", restored.first().displayName)
        assertEquals("com.example.app1", restored.first().packageName)
        assertEquals(true, restored[1].isSplitBundle)
        assertEquals(false, restored[2].success)
    }
}
