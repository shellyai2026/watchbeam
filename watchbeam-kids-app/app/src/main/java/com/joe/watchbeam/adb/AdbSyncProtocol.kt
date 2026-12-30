package com.joe.watchbeam.adb

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure implementation of the AOSP ADB `sync:` binary file transfer protocol:
 *  - Upload (`SEND` / `DATA` / `DONE` / `OKAY`|`FAIL` / `QUIT`)
 *  - Download (`RECV` / `DATA`... / `DONE` / `QUIT`)
 *
 * Guarantees exact binary integrity (no PTY newline mangling) and accurate byte-level progress
 * on Wear OS 3/4/5/6 watches.
 */
object AdbSyncProtocol {

    const val MAX_DATA_CHUNK_BYTES = 32 * 1024 // Well within ADB SYNC_DATA_MAX (64 KB)
    const val DEFAULT_FILE_MODE = 33188        // 0100644 (S_IFREG | rw-r--r--)

    private val ID_SEND = "SEND".toByteArray(Charsets.US_ASCII)
    private val ID_RECV = "RECV".toByteArray(Charsets.US_ASCII)
    private val ID_DATA = "DATA".toByteArray(Charsets.US_ASCII)
    private val ID_DONE = "DONE".toByteArray(Charsets.US_ASCII)
    private val ID_QUIT = "QUIT".toByteArray(Charsets.US_ASCII)

    sealed class SyncResult {
        data object Ok : SyncResult()
        data class Fail(val message: String) : SyncResult()
    }

    sealed class PullResult {
        data class Ok(val bytesReceived: Long) : PullResult()
        data class Fail(val message: String) : PullResult()
    }

    fun encodeSendHeader(remotePath: String, mode: Int = DEFAULT_FILE_MODE): ByteArray {
        require(remotePath.startsWith("/")) { "Remote path must be absolute: $remotePath" }
        val spec = "$remotePath,$mode".toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(8 + spec.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(ID_SEND)
            .putInt(spec.size)
            .put(spec)
            .array()
    }

    fun encodeRecvHeader(remotePath: String): ByteArray {
        require(remotePath.startsWith("/")) { "Remote path must be absolute: $remotePath" }
        val pathBytes = remotePath.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(8 + pathBytes.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(ID_RECV)
            .putInt(pathBytes.size)
            .put(pathBytes)
            .array()
    }

    fun encodeDataChunk(data: ByteArray, offset: Int, length: Int): ByteArray {
        require(length in 1..MAX_DATA_CHUNK_BYTES) {
            "DATA chunk length must be 1..$MAX_DATA_CHUNK_BYTES, got $length"
        }
        return ByteBuffer.allocate(8 + length)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(ID_DATA)
            .putInt(length)
            .put(data, offset, length)
            .array()
    }

    fun encodeDone(mtimeSeconds: Long): ByteArray {
        return ByteBuffer.allocate(8)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(ID_DONE)
            .putInt(mtimeSeconds.toInt())
            .array()
    }

    fun encodeQuit(): ByteArray {
        return ByteBuffer.allocate(8)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(ID_QUIT)
            .putInt(0)
            .array()
    }

    @Throws(IOException::class)
    fun readSyncResponse(input: InputStream): SyncResult {
        val header = readExactly(input, 8)
        val status = String(header, 0, 4, Charsets.US_ASCII)
        val len = ByteBuffer.wrap(header, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        return when (status) {
            "OKAY" -> {
                if (len > 0) {
                    readExactly(input, len)
                }
                SyncResult.Ok
            }
            "FAIL" -> {
                val msg = if (len > 0 && len <= 4096) {
                    String(readExactly(input, len), Charsets.UTF_8)
                } else {
                    "Unknown sync failure (len=$len)"
                }
                SyncResult.Fail(msg)
            }
            else -> throw IOException("Unexpected ADB sync status: '$status'")
        }
    }

    /**
     * Streams [source] to [remotePath] over an open ADB `sync:` stream.
     * Returns [SyncResult.Ok] on verified transfer or [SyncResult.Fail] with daemon message.
     */
    @Throws(IOException::class)
    fun pushStream(
        source: InputStream,
        totalBytes: Long,
        remotePath: String,
        syncOut: OutputStream,
        syncIn: InputStream,
        mtimeSeconds: Long = System.currentTimeMillis() / 1000L,
        onProgress: (sentBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): SyncResult {
        // 1. SEND <path>,<mode>
        syncOut.write(encodeSendHeader(remotePath))
        syncOut.flush()

        // 2. DATA chunks
        val buffer = ByteArray(MAX_DATA_CHUNK_BYTES)
        var sent = 0L
        while (true) {
            val read = source.read(buffer)
            if (read <= 0) break
            syncOut.write(encodeDataChunk(buffer, 0, read))
            syncOut.flush()
            sent += read
            onProgress(sent, if (totalBytes > 0) totalBytes else sent)
        }

        // 3. DONE <mtime>
        syncOut.write(encodeDone(mtimeSeconds))
        syncOut.flush()

        // 4. Read OKAY / FAIL response from adbd
        val result = readSyncResponse(syncIn)

        // 5. Politely close sync session
        runCatching {
            syncOut.write(encodeQuit())
            syncOut.flush()
        }
        return result
    }

    /**
     * Pulls [remotePath] from the watch into [destination] over an open ADB `sync:` stream
     * using AOSP's binary `RECV` protocol (`DATA` chunks terminated by `DONE`).
     */
    @Throws(IOException::class)
    fun pullStream(
        remotePath: String,
        destination: OutputStream,
        syncOut: OutputStream,
        syncIn: InputStream,
        onProgress: (receivedBytes: Long) -> Unit = {}
    ): PullResult {
        // 1. RECV <path>
        syncOut.write(encodeRecvHeader(remotePath))
        syncOut.flush()

        // 2. Read DATA chunks until DONE or FAIL
        var totalReceived = 0L
        val chunkBuf = ByteArray(64 * 1024)
        while (true) {
            val header = readExactly(syncIn, 8)
            val tag = String(header, 0, 4, Charsets.US_ASCII)
            val len = ByteBuffer.wrap(header, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            when (tag) {
                "DATA" -> {
                    if (len < 0 || len > 1024 * 1024) {
                        throw IOException("Invalid ADB sync DATA length: $len")
                    }
                    var remaining = len
                    while (remaining > 0) {
                        val toRead = minOf(remaining, chunkBuf.size)
                        val n = syncIn.read(chunkBuf, 0, toRead)
                        if (n < 0) throw EOFException("ADB sync RECV closed mid-chunk ($remaining bytes left)")
                        destination.write(chunkBuf, 0, n)
                        remaining -= n
                        totalReceived += n
                    }
                    onProgress(totalReceived)
                }
                "DONE" -> {
                    destination.flush()
                    runCatching {
                        syncOut.write(encodeQuit())
                        syncOut.flush()
                    }
                    return PullResult.Ok(totalReceived)
                }
                "FAIL" -> {
                    val msg = if (len > 0 && len <= 4096) {
                        String(readExactly(syncIn, len), Charsets.UTF_8)
                    } else {
                        "Pull failed (len=$len)"
                    }
                    runCatching {
                        syncOut.write(encodeQuit())
                        syncOut.flush()
                    }
                    return PullResult.Fail(msg)
                }
                else -> throw IOException("Unexpected ADB sync RECV tag: '$tag'")
            }
        }
    }

    private fun readExactly(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(out, offset, count - offset)
            if (n < 0) throw EOFException("ADB sync stream closed after $offset/$count bytes")
            offset += n
        }
        return out
    }
}
