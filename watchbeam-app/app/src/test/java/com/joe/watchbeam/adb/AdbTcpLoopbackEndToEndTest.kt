package com.joe.watchbeam.adb

import com.joe.watchbeam.crypto.AdbKeyManager
import io.github.muntashirakon.adb.AdbConnection
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Full wire-protocol end-to-end test over real TCP loopback (`127.0.0.1`).
 * Uses WatchBeam's real [AdbKeyManager], [AdbSyncProtocol], [PmInstallParser], and
 * `libadb-android`'s real [AdbConnection] against a compliant in-process mock `adbd` server.
 *
 * Verifies:
 *  1. ADB CNXN + 2-step RSA AUTH handshake (TOKEN -> SIGNATURE -> TOKEN -> RSAPUBLICKEY -> CNXN)
 *  2. Opening a real `sync:` stream and pushing the bundled `SolarDigital-Watch8-v1.0.1.apk`
 *  3. Bit-exact SHA-256 verification of the received APK on the mock watch daemon
 *  4. Opening a `shell:pm install -r` stream and parsing both Success and Failure outputs
 */
class AdbTcpLoopbackEndToEndTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    companion object {
        private const val A_CNXN = 0x4e584e43
        private const val A_AUTH = 0x48545541
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257

        private const val AUTH_TOKEN = 1
        private const val AUTH_SIGNATURE = 2
        private const val AUTH_RSAPUBLICKEY = 3

        private const val A_VERSION = 0x01000001
        private const val MAX_PAYLOAD = 256 * 1024
    }

    private data class AdbPacket(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray
    )

    private class MockWatchAdbd(
        private val pmInstallOutput: String = "Success\n",
        private val failSyncMessage: String? = null
    ) : AutoCloseable {

        val serverSocket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = serverSocket.localPort

        val receivedSignatureBytes = AtomicInteger(0)
        val receivedPublicKey = AtomicReference<String?>(null)
        val pushedFiles = ConcurrentHashMap<String, ByteArray>()
        val executedShellCommands = mutableListOf<String>()

        private val nextLocalId = AtomicInteger(100)
        private val workerThread = Thread({ runServer() }, "MockWatchAdbd").apply {
            isDaemon = true
            start()
        }

        private fun runServer() {
            try {
                serverSocket.accept().use { socket ->
                    val input = DataInputStream(socket.getInputStream())
                    val output = socket.getOutputStream()

                    var authStep = 0
                    val syncStreams = HashMap<Int, SyncSession>()
                    val pendingCloseAfterOkay = HashSet<Int>()

                    while (!socket.isClosed) {
                        val pkt = readPacket(input) ?: break
                        when (pkt.command) {
                            A_CNXN -> {
                                val token = ByteArray(20) { (it + 1).toByte() }
                                writePacket(output, A_AUTH, AUTH_TOKEN, 0, token)
                            }
                            A_AUTH -> {
                                when (pkt.arg0) {
                                    AUTH_SIGNATURE -> {
                                        receivedSignatureBytes.set(pkt.payload.size)
                                        if (authStep == 0) {
                                            authStep = 1
                                            // Simulate watch not recognizing key yet -> request pubkey
                                            val token2 = ByteArray(20) { (it + 21).toByte() }
                                            writePacket(output, A_AUTH, AUTH_TOKEN, 0, token2)
                                        }
                                    }
                                    AUTH_RSAPUBLICKEY -> {
                                        receivedPublicKey.set(String(pkt.payload, Charsets.UTF_8))
                                        val banner = "device::ro.product.model=SM-L335F;ro.product.manufacturer=samsung;\u0000"
                                            .toByteArray(Charsets.UTF_8)
                                        writePacket(output, A_CNXN, A_VERSION, MAX_PAYLOAD, banner)
                                    }
                                }
                            }
                            A_OPEN -> {
                                val remoteId = pkt.arg0
                                val localId = nextLocalId.getAndIncrement()
                                val dest = String(pkt.payload, Charsets.UTF_8).trimEnd('\u0000')
                                writePacket(output, A_OKAY, localId, remoteId, ByteArray(0))

                                if (dest == "sync:") {
                                    syncStreams[localId] = SyncSession(localId, remoteId)
                                } else if (dest.startsWith("shell:")) {
                                    val cmd = dest.removePrefix("shell:")
                                    synchronized(executedShellCommands) {
                                        executedShellCommands.add(cmd)
                                    }
                                    val reply = when {
                                        cmd.startsWith("pm install") -> pmInstallOutput
                                        cmd.startsWith("rm -f") -> "cleaned\n"
                                        else -> "OK\n"
                                    }
                                    writePacket(output, A_WRTE, localId, remoteId, reply.toByteArray(Charsets.UTF_8))
                                    pendingCloseAfterOkay.add(localId)
                                } else {
                                    writePacket(output, A_CLSE, localId, remoteId, ByteArray(0))
                                }
                            }
                            A_WRTE -> {
                                val remoteId = pkt.arg0
                                val localId = pkt.arg1
                                writePacket(output, A_OKAY, localId, remoteId, ByteArray(0))

                                val sync = syncStreams[localId]
                                if (sync != null) {
                                    val response = sync.feed(pkt.payload, failSyncMessage)
                                    if (response != null) {
                                        if (failSyncMessage == null && sync.remotePath != null) {
                                            pushedFiles[sync.remotePath!!] = sync.fileBytes.toByteArray()
                                        }
                                        writePacket(output, A_WRTE, localId, remoteId, response)
                                    }
                                    if (sync.quitReceived) {
                                        syncStreams.remove(localId)
                                        writePacket(output, A_CLSE, localId, remoteId, ByteArray(0))
                                    }
                                }
                            }
                            A_OKAY -> {
                                val remoteId = pkt.arg0
                                val localId = pkt.arg1
                                if (pendingCloseAfterOkay.remove(localId)) {
                                    writePacket(output, A_CLSE, localId, remoteId, ByteArray(0))
                                }
                            }
                            A_CLSE -> {
                                syncStreams.remove(pkt.arg1)
                                pendingCloseAfterOkay.remove(pkt.arg1)
                            }
                        }
                    }
                }
            } catch (_: SocketException) {
                // Normal shutdown
            } catch (_: Exception) {
                // Socket closed
            }
        }

        private class SyncSession(val localId: Int, val remoteId: Int) {
            private val buffer = ByteArrayOutputStream()
            var remotePath: String? = null
            val fileBytes = ByteArrayOutputStream()
            var quitReceived = false

            fun feed(chunk: ByteArray, failMessage: String?): ByteArray? {
                buffer.write(chunk)
                var data = buffer.toByteArray()
                var offset = 0
                var responseToSend: ByteArray? = null

                while (offset + 8 <= data.size) {
                    val tag = String(data, offset, 4, Charsets.US_ASCII)
                    val len = ByteBuffer.wrap(data, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    when (tag) {
                        "SEND" -> {
                            if (offset + 8 + len > data.size) break
                            val spec = String(data, offset + 8, len, Charsets.UTF_8)
                            remotePath = spec.substringBeforeLast(',')
                            offset += 8 + len
                        }
                        "DATA" -> {
                            if (offset + 8 + len > data.size) break
                            fileBytes.write(data, offset + 8, len)
                            offset += 8 + len
                        }
                        "DONE" -> {
                            offset += 8
                            responseToSend = if (failMessage != null) {
                                val msgBytes = failMessage.toByteArray(Charsets.UTF_8)
                                ByteBuffer.allocate(8 + msgBytes.size)
                                    .order(ByteOrder.LITTLE_ENDIAN)
                                    .put("FAIL".toByteArray(Charsets.US_ASCII))
                                    .putInt(msgBytes.size)
                                    .put(msgBytes)
                                    .array()
                            } else {
                                ByteBuffer.allocate(8)
                                    .order(ByteOrder.LITTLE_ENDIAN)
                                    .put("OKAY".toByteArray(Charsets.US_ASCII))
                                    .putInt(0)
                                    .array()
                            }
                        }
                        "QUIT" -> {
                            offset += 8
                            quitReceived = true
                        }
                        else -> break
                    }
                }

                // Keep unparsed tail bytes
                buffer.reset()
                if (offset < data.size) {
                    buffer.write(data, offset, data.size - offset)
                }
                return responseToSend
            }
        }

        private fun readPacket(input: DataInputStream): AdbPacket? {
            val header = ByteArray(24)
            try {
                input.readFully(header)
            } catch (_: Exception) {
                return null
            }
            val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val cmd = bb.int
            val arg0 = bb.int
            val arg1 = bb.int
            val len = bb.int
            bb.int // checksum
            bb.int // magic
            val payload = ByteArray(len)
            if (len > 0) {
                input.readFully(payload)
            }
            return AdbPacket(cmd, arg0, arg1, payload)
        }

        private fun writePacket(out: OutputStream, cmd: Int, arg0: Int, arg1: Int, payload: ByteArray) {
            var checksum = 0
            for (b in payload) {
                checksum += (b.toInt() and 0xFF)
            }
            val header = ByteBuffer.allocate(24)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(cmd)
                .putInt(arg0)
                .putInt(arg1)
                .putInt(payload.size)
                .putInt(checksum)
                .putInt(cmd xor -1)
                .array()
            synchronized(out) {
                out.write(header)
                if (payload.isNotEmpty()) {
                    out.write(payload)
                }
                out.flush()
            }
        }

        override fun close() {
            runCatching { serverSocket.close() }
            workerThread.join(2000)
        }
    }

    @Test(timeout = 30_000L)
    fun realAdbConnection_authenticatesPushesBundledWatchFaceAndInstallsOverTcp() {
        val bundledApk = File("src/main/assets/SolarDigital-Watch8-v1.0.1.apk")
        assertTrue("Bundled watch face APK must exist", bundledApk.exists())
        val expectedBytes = bundledApk.readBytes()

        val keyManager = AdbKeyManager(tempFolder.newFolder("adb_identity"))
        val identity = keyManager.getOrCreateIdentity("WatchBeam")

        MockWatchAdbd(pmInstallOutput = "Success\n").use { mockWatch ->
            // Use API 28 on JVM loopback test (plain TCP ADB transport, no Android libconscrypt_jni.so required)
            val connection = AdbConnection.Builder("127.0.0.1", mockWatch.port)
                .setApi(28)
                .setDeviceName("WatchBeam")
                .setPrivateKey(identity.privateKey)
                .setCertificate(identity.certificate)
                .build()

            connection.use { conn ->
                val connected = conn.connect(10, TimeUnit.SECONDS, false)
                assertTrue("AdbConnection should complete RSA AUTH + CNXN handshake", connected)
                assertTrue("RSA signature must have been sent during AUTH", mockWatch.receivedSignatureBytes.get() >= 256)
                assertTrue(
                    "ADB public key payload should carry WatchBeam identity",
                    mockWatch.receivedPublicKey.get()?.contains("WatchBeam") == true
                )

                // Step 1: Push bundled Solar Digital APK via real ADB sync: stream
                val remotePath = "/data/local/tmp/watchbeam_e2e_test.apk"
                var lastSent = 0L
                val syncResult = conn.open("sync:").use { stream ->
                    FileInputStream(bundledApk).use { fis ->
                        AdbSyncProtocol.pushStream(
                            source = fis,
                            totalBytes = bundledApk.length(),
                            remotePath = remotePath,
                            syncOut = stream.openOutputStream(),
                            syncIn = stream.openInputStream()
                        ) { sent, _ -> lastSent = sent }
                    }
                }

                assertEquals(AdbSyncProtocol.SyncResult.Ok, syncResult)
                assertEquals(expectedBytes.size.toLong(), lastSent)

                // Verify bit-exact SHA-256 match on the mock watch daemon
                val receivedBytes = mockWatch.pushedFiles[remotePath]
                assertTrue("Mock watch should have received APK at $remotePath", receivedBytes != null)
                assertEquals(expectedBytes.size, receivedBytes!!.size)
                assertArrayEquals(sha256(expectedBytes), sha256(receivedBytes))

                // Step 2: Execute pm install -r over real ADB shell: stream
                val pmOutput = conn.open("shell:pm install -r \"$remotePath\"").use { stream ->
                    AdbStreamReader.readAllText(stream)
                }
                val parsed = PmInstallParser.parseInstallOutput(pmOutput)
                assertTrue("Expected InstallResult.Success, got $parsed", parsed is PmInstallParser.InstallResult.Success)

                // Step 3: Clean up temporary file
                conn.open("shell:rm -f \"$remotePath\"").use { stream ->
                    AdbStreamReader.readAllText(stream)
                }

                // Step 4: Rapid burst of 20 back-to-back shell commands (exercises WRTE+CLSE race)
                repeat(20) { i ->
                    val out = conn.open("shell:echo ping_$i").use { stream ->
                        AdbStreamReader.readAllText(stream)
                    }
                    assertEquals("OK\n", out)
                }

                assertTrue(
                    "Mock watch should have executed pm install -r",
                    mockWatch.executedShellCommands.any { it.contains("pm install -r") && it.contains(remotePath) }
                )
                assertTrue(
                    "Mock watch should have cleaned up temp APK",
                    mockWatch.executedShellCommands.any { it.contains("rm -f") && it.contains(remotePath) }
                )
            }
        }
    }

    @Test(timeout = 30_000L)
    fun realAdbConnection_propagatesSyncFailAndPmInstallFailureCleanly() {
        val keyManager = AdbKeyManager(tempFolder.newFolder("adb_identity_fail"))
        val identity = keyManager.getOrCreateIdentity("WatchBeam")

        MockWatchAdbd(
            pmInstallOutput = "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Signatures do not match]\n",
            failSyncMessage = "No space left on device"
        ).use { mockWatch ->
            val connection = AdbConnection.Builder("127.0.0.1", mockWatch.port)
                .setApi(28)
                .setDeviceName("WatchBeam")
                .setPrivateKey(identity.privateKey)
                .setCertificate(identity.certificate)
                .build()

            connection.use { conn ->
                assertTrue(conn.connect(10, TimeUnit.SECONDS, false))

                val syncResult = conn.open("sync:").use { stream ->
                    val payload = ByteArray(1024) { 0x42 }
                    AdbSyncProtocol.pushStream(
                        source = payload.inputStream(),
                        totalBytes = payload.size.toLong(),
                        remotePath = "/data/local/tmp/fail.apk",
                        syncOut = stream.openOutputStream(),
                        syncIn = stream.openInputStream()
                    )
                }
                assertTrue(syncResult is AdbSyncProtocol.SyncResult.Fail)
                assertEquals("No space left on device", (syncResult as AdbSyncProtocol.SyncResult.Fail).message)

                val pmOut = conn.open("shell:pm install -r \"/data/local/tmp/fail.apk\"").use { stream ->
                    AdbStreamReader.readAllText(stream)
                }
                val parsed = PmInstallParser.parseInstallOutput(pmOut)
                assertTrue("Expected InstallResult.Failure, got $parsed", parsed is PmInstallParser.InstallResult.Failure)
                val failure = parsed as PmInstallParser.InstallResult.Failure
                assertTrue(
                    "Expected INSTALL_FAILED_UPDATE_INCOMPATIBLE, got ${failure.errorCode}",
                    failure.errorCode.startsWith("INSTALL_FAILED_UPDATE_INCOMPATIBLE")
                )
                assertTrue(failure.friendlyMessage.contains("different signature", ignoreCase = true))
            }
        }
    }

    @Test(timeout = 30_000L, expected = io.github.muntashirakon.adb.AdbAuthenticationFailedException::class)
    fun realAdbConnection_throwsOnUnauthorizedWhenStrictFlagEnabled() {
        val keyManager = AdbKeyManager(tempFolder.newFolder("adb_identity_strict"))
        val identity = keyManager.getOrCreateIdentity("WatchBeam")

        MockWatchAdbd().use { mockWatch ->
            val connection = AdbConnection.Builder("127.0.0.1", mockWatch.port)
                .setApi(28)
                .setDeviceName("WatchBeam")
                .setPrivateKey(identity.privateKey)
                .setCertificate(identity.certificate)
                .build()

            connection.use { conn ->
                conn.connect(10, TimeUnit.SECONDS, true)
            }
        }
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)
}
