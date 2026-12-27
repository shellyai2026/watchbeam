package com.joe.watchbeam.adb

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class InstallHistoryEntry(
    val displayName: String,
    val packageName: String,
    val versionName: String,
    val isSplitBundle: Boolean,
    val success: Boolean,
    val summary: String,
    val timestampMs: Long
) {
    fun formattedTime(): String {
        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)
        return fmt.format(Date(timestampMs))
    }
}

/**
 * Lightweight persistent install history store (keeps the 20 most recent WatchBeam installs).
 * Uses a pure-Kotlin delimiter-escaped format so it works identically on Android and JVM unit tests.
 */
class InstallHistoryStore(context: Context) {

    companion object {
        private const val PREFS_NAME = "watchbeam_history"
        private const val KEY_ENTRIES = "entries_v1"
        private const val MAX_ENTRIES = 20

        private fun escape(s: String): String =
            s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n").replace("\r", "")

        private fun unescape(s: String): String {
            val sb = StringBuilder(s.length)
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    when (s[i + 1]) {
                        '\\' -> sb.append('\\')
                        'p' -> sb.append('|')
                        'n' -> sb.append('\n')
                        else -> sb.append(s[i + 1])
                    }
                    i += 2
                } else {
                    sb.append(c)
                    i++
                }
            }
            return sb.toString()
        }

        fun serialize(entries: List<InstallHistoryEntry>): String {
            return entries.take(MAX_ENTRIES).joinToString("\n") { e ->
                listOf(
                    escape(e.displayName),
                    escape(e.packageName),
                    escape(e.versionName),
                    if (e.isSplitBundle) "1" else "0",
                    if (e.success) "1" else "0",
                    escape(e.summary),
                    e.timestampMs.toString()
                ).joinToString("|")
            }
        }

        fun deserialize(raw: String?): List<InstallHistoryEntry> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.lineSequence()
                .filter { it.isNotBlank() }
                .mapNotNull { line ->
                    val cols = line.split('|')
                    if (cols.size < 7) return@mapNotNull null
                    InstallHistoryEntry(
                        displayName = unescape(cols[0]),
                        packageName = unescape(cols[1]),
                        versionName = unescape(cols[2]),
                        isSplitBundle = cols[3] == "1",
                        success = cols[4] == "1",
                        summary = unescape(cols[5]),
                        timestampMs = cols[6].toLongOrNull() ?: 0L
                    )
                }
                .take(MAX_ENTRIES)
                .toList()
        }
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<InstallHistoryEntry> = deserialize(prefs.getString(KEY_ENTRIES, null))

    fun record(entry: InstallHistoryEntry): List<InstallHistoryEntry> {
        val updated = (listOf(entry) + load()).take(MAX_ENTRIES)
        prefs.edit().putString(KEY_ENTRIES, serialize(updated)).apply()
        return updated
    }

    fun clear() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }
}
