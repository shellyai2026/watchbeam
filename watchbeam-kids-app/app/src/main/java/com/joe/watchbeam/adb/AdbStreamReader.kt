package com.joe.watchbeam.adb

import io.github.muntashirakon.adb.AdbStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.lang.reflect.Field
import java.nio.ByteBuffer
import java.util.Queue

/**
 * Safe reader for [AdbStream] that works around two upstream bugs in `libadb-android:3.1.1`:
 *
 * 1. **Pending-close deadlock**: When remote `adbd` sends `WRTE` followed immediately by `CLSE`
 *    (common for fast shell commands like `getprop`, `rm -f`, or `pm install`), `AdbStream.notifyClose(true)`
 *    sets `mPendingClose = true` while leaving `mIsClosed = false`. When the caller drains the last
 *    queued packet via `read(buf)`, `AdbStream.read()` returns early without updating `mIsClosed`,
 *    causing the next `read(buf)` to deadlock indefinitely in `mReadQueue.wait()`.
 * 2. **EOF thrown as IOException**: If `CLSE` arrives while `read(buf)` is blocked waiting for data,
 *    `AdbStream.read()` throws `IOException("Stream closed.")` instead of returning `-1`.
 *
 * This helper drains every buffered and queued byte deterministically without ever deadlocking.
 */
object AdbStreamReader {

    private val pendingCloseField: Field? = runCatching {
        AdbStream::class.java.getDeclaredField("mPendingClose").apply { isAccessible = true }
    }.getOrNull()

    private val readQueueField: Field? = runCatching {
        AdbStream::class.java.getDeclaredField("mReadQueue").apply { isAccessible = true }
    }.getOrNull()

    private val readBufferField: Field? = runCatching {
        AdbStream::class.java.getDeclaredField("mReadBuffer").apply { isAccessible = true }
    }.getOrNull()

    fun readAllText(stream: AdbStream, timeoutMs: Long = 120_000L): String {
        return readAllBytes(stream, timeoutMs).toString(Charsets.UTF_8)
    }

    fun readAllBytes(stream: AdbStream, timeoutMs: Long = 120_000L): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L

        val queue = readQueueField?.let { runCatching { it.get(stream) as? Queue<*> }.getOrNull() }
        val readBuffer = readBufferField?.let { runCatching { it.get(stream) as? ByteBuffer }.getOrNull() }

        if (queue != null && pendingCloseField != null) {
            while (true) {
                // First drain any bytes already buffered in mReadBuffer
                if (readBuffer != null && readBuffer.hasRemaining()) {
                    val n = safeReadChunk(stream, buf)
                    if (n < 0) break
                    if (n > 0) out.write(buf, 0, n)
                    continue
                }

                // Wait on mReadQueue until either data arrives OR stream closes/pending-closes
                val shouldRead = synchronized(queue) {
                    while (queue.isEmpty() && !stream.isClosed && !isPendingClose(stream)) {
                        val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000L
                        if (remainingMs <= 0L) {
                            throw IOException("Timed out waiting for ADB shell output after ${timeoutMs}ms")
                        }
                        @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
                        (queue as Object).wait(minOf(remainingMs, 200L))
                    }
                    !queue.isEmpty()
                }

                if (!shouldRead) {
                    // Queue is empty and either mIsClosed or mPendingClose is true -> clean EOF!
                    break
                }

                val n = safeReadChunk(stream, buf)
                if (n < 0) break
                if (n > 0) out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        // Fallback if reflection fields ever change in a future libadb-android version
        stream.openInputStream().use { input ->
            while (true) {
                val n = try {
                    input.read(buf)
                } catch (e: IOException) {
                    if (e.message?.contains("Stream closed", ignoreCase = true) == true) -1 else throw e
                }
                if (n <= 0) break
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }

    private fun safeReadChunk(stream: AdbStream, buf: ByteArray): Int {
        return try {
            stream.read(buf, 0, buf.size)
        } catch (e: IOException) {
            if (e.message?.contains("Stream closed", ignoreCase = true) == true) -1 else throw e
        }
    }

    private fun isPendingClose(stream: AdbStream): Boolean {
        return pendingCloseField?.let {
            runCatching { it.getBoolean(stream) }.getOrDefault(false)
        } ?: false
    }
}
