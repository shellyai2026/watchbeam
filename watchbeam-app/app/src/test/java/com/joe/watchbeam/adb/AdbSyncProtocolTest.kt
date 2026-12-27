package com.joe.watchbeam.adb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AdbSyncProtocolTest {

    @Test
    fun endToEndPushMultiChunkPayloadMatchesBitForBit() {
        val payload = ByteArray(120_123) // spans 4 chunks (32K + 32K + 32K + 24K + 123B)
        Random(42).nextBytes(payload)

        val receivedPath = StringBuilder()
        val receivedData = ByteArrayOutputStream()
        var receivedMtime = 0L
        var receivedQuit = false

        val clientToServerIn = PipedInputStream(65536)
        val clientToServerOut = PipedOutputStream(clientToServerIn)
        val serverToClientIn = PipedInputStream(4096)
        val serverToClientOut = PipedOutputStream(serverToClientIn)

        val exec = Executors.newSingleThreadExecutor()
        val serverFuture = exec.submit {
            val dis = DataInputStream(clientToServerIn)
            // 1. Expect SEND
            val sendId = ByteArray(4).also { dis.readFully(it) }
            assertEquals("SEND", String(sendId, Charsets.US_ASCII))
            val pathLen = readLeInt(dis)
            val pathBytes = ByteArray(pathLen).also { dis.readFully(it) }
            receivedPath.append(String(pathBytes, Charsets.UTF_8))

            // 2. Read DATA chunks until DONE
            while (true) {
                val id = String(ByteArray(4).also { dis.readFully(it) }, Charsets.US_ASCII)
                val arg = readLeInt(dis)
                when (id) {
                    "DATA" -> {
                        assertTrue(arg in 1..AdbSyncProtocol.MAX_DATA_CHUNK_BYTES)
                        val chunk = ByteArray(arg).also { dis.readFully(it) }
                        receivedData.write(chunk)
                    }
                    "DONE" -> {
                        receivedMtime = arg.toLong() and 0xFFFFFFFFL
                        break
                    }
                    else -> throw AssertionError("Unexpected sync token: $id")
                }
            }

            // 3. Reply OKAY
            val okay = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                .put("OKAY".toByteArray(Charsets.US_ASCII))
                .putInt(0)
                .array()
            serverToClientOut.write(okay)
            serverToClientOut.flush()

            // 4. Expect QUIT
            val quitId = String(ByteArray(4).also { dis.readFully(it) }, Charsets.US_ASCII)
            readLeInt(dis)
            receivedQuit = (quitId == "QUIT")
        }

        val progressMarks = mutableListOf<Long>()
        val result = AdbSyncProtocol.pushStream(
            source = ByteArrayInputStream(payload),
            totalBytes = payload.size.toLong(),
            remotePath = "/data/local/tmp/test_watch.apk",
            syncOut = clientToServerOut,
            syncIn = serverToClientIn,
            mtimeSeconds = 1766640000L
        ) { sent, _ ->
            progressMarks.add(sent)
        }

        serverFuture.get(5, TimeUnit.SECONDS)
        exec.shutdownNow()

        assertEquals(AdbSyncProtocol.SyncResult.Ok, result)
        assertEquals("/data/local/tmp/test_watch.apk,33188", receivedPath.toString())
        assertArrayEquals(payload, receivedData.toByteArray())
        assertEquals(1766640000L, receivedMtime)
        assertTrue(receivedQuit)
        assertEquals(payload.size.toLong(), progressMarks.last())
        assertTrue(progressMarks.size >= 4)
    }

    @Test
    fun handlesDaemonFailResponseCleanly() {
        val failMsg = "No space left on device".toByteArray(Charsets.UTF_8)
        val failResp = ByteBuffer.allocate(8 + failMsg.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put("FAIL".toByteArray(Charsets.US_ASCII))
            .putInt(failMsg.size)
            .put(failMsg)
            .array()

        val result = AdbSyncProtocol.pushStream(
            source = ByteArrayInputStream("hello".toByteArray()),
            totalBytes = 5L,
            remotePath = "/data/local/tmp/fail.apk",
            syncOut = ByteArrayOutputStream(),
            syncIn = ByteArrayInputStream(failResp)
        )

        assertTrue(result is AdbSyncProtocol.SyncResult.Fail)
        assertEquals("No space left on device", (result as AdbSyncProtocol.SyncResult.Fail).message)
    }

    @Test
    fun streamsBundledSolarDigitalApkBitIdentically() {
        val bundled = File("src/main/assets/SolarDigital-Watch8-v1.0.1.apk")
        assertTrue("Bundled Solar Digital APK must exist for test", bundled.exists())
        val expectedBytes = bundled.readBytes()

        val received = ByteArrayOutputStream()
        val c2sIn = PipedInputStream(65536)
        val c2sOut = PipedOutputStream(c2sIn)
        val s2cIn = PipedInputStream(4096)
        val s2cOut = PipedOutputStream(s2cIn)

        val exec = Executors.newSingleThreadExecutor()
        val fut = exec.submit {
            val dis = DataInputStream(c2sIn)
            dis.readFully(ByteArray(4)) // SEND
            val pathLen = readLeInt(dis)
            dis.readFully(ByteArray(pathLen))
            while (true) {
                val id = String(ByteArray(4).also { dis.readFully(it) }, Charsets.US_ASCII)
                val arg = readLeInt(dis)
                if (id == "DATA") {
                    val buf = ByteArray(arg).also { dis.readFully(it) }
                    received.write(buf)
                } else if (id == "DONE") {
                    break
                }
            }
            s2cOut.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                .put("OKAY".toByteArray(Charsets.US_ASCII)).putInt(0).array())
            s2cOut.flush()
            dis.readFully(ByteArray(8)) // QUIT
        }

        val res = FileInputStream(bundled).use { fis ->
            AdbSyncProtocol.pushStream(
                source = fis,
                totalBytes = bundled.length(),
                remotePath = "/data/local/tmp/SolarDigital.apk",
                syncOut = c2sOut,
                syncIn = s2cIn
            )
        }
        fut.get(5, TimeUnit.SECONDS)
        exec.shutdownNow()

        assertEquals(AdbSyncProtocol.SyncResult.Ok, res)
        assertArrayEquals(expectedBytes, received.toByteArray())
    }

    private fun readLeInt(dis: DataInputStream): Int {
        val b = ByteArray(4)
        dis.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int
    }
}
