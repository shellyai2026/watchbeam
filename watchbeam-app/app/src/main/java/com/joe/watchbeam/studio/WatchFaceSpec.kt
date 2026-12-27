package com.joe.watchbeam.studio

import android.content.Context
import java.util.Locale

enum class ClockStyle(val label: String) {
    DIGITAL("Digital"),
    ANALOG("Analog"),
    HYBRID("Hybrid")
}

enum class BackdropStyle(val label: String) {
    DEEP_SPACE("Deep Space"),
    MIDNIGHT_BLACK("Midnight Black"),
    EMERALD_NEBULA("Emerald Nebula"),
    SOLAR_EMBER("Solar Ember"),
    OCEAN_DEPTH("Ocean Depth"),
    TITANIUM_RADIAL("Brushed Titanium"),
    CUSTOM_PHOTO("My Photo")
}

enum class DialStyle(val label: String) {
    NONE("Clean"),
    MINIMAL_DOTS("Minimal Dots"),
    CLASSIC_TICKS("Classic Ticks"),
    CARDINAL_NUMERALS("12·3·6·9 Dial"),
    SPORT_CHRONO("Sport Chrono")
}

data class WatchFaceSpec(
    val id: String = "custom0001",
    val name: String = "My Watch8 Face",
    val versionCode: Int = 1,
    val clockStyle: ClockStyle = ClockStyle.DIGITAL,
    val use24Hour: Boolean = false,
    val showSeconds: Boolean = true,
    val sweepSeconds: Boolean = true,
    val backdropStyle: BackdropStyle = BackdropStyle.DEEP_SPACE,
    val customPhotoPath: String? = null,
    val bgDimPercent: Int = 35,
    val dialStyle: DialStyle = DialStyle.CLASSIC_TICKS,
    val accentColorHex: String = "#F59E0B",
    val timeColorHex: String = "#FFFFFF",
    val showDate: Boolean = true,
    val showBatteryArc: Boolean = true,
    val showSteps: Boolean = true,
    val showHeartRate: Boolean = false,
    val showComplications: Boolean = true
) {
    /**
     * Deterministic, valid Android package ID unique to this watch face design.
     * Always matches `com.joe.watchbeam.wf.<slug>` so multiple custom faces install side-by-side.
     */
    val packageName: String
        get() = "com.joe.watchbeam.wf.${sanitizeId(id)}"

    companion object {
        val ACCENT_PALETTE = listOf(
            "Solar Gold" to "#F59E0B",
            "Electric Cyan" to "#38BDF8",
            "Neon Mint" to "#22C55E",
            "Crimson" to "#EF4444",
            "Royal Violet" to "#A855F7",
            "Ice Blue" to "#60A5FA",
            "Warm Coral" to "#FB923C",
            "Pure White" to "#F8FAFC"
        )

        val TIME_COLOR_PALETTE = listOf(
            "Pure White" to "#FFFFFF",
            "Warm Gold" to "#FDE68A",
            "Sky Tint" to "#BAE6FD",
            "Mint Glow" to "#D9F99D",
            "Lavender" to "#F5D0FE"
        )

        fun sanitizeId(raw: String): String {
            val cleaned = raw.lowercase(Locale.US).filter { it in 'a'..'z' || it in '0'..'9' }
            val prefix = if (cleaned.isEmpty() || cleaned[0].isDigit()) "f$cleaned" else cleaned
            return prefix.take(16).ifBlank { "face01" }
        }

        fun idFromName(name: String): String {
            val base = name.lowercase(Locale.US)
                .filter { it in 'a'..'z' || it in '0'..'9' }
                .take(10)
                .ifBlank { "face" }
            val safeBase = if (base[0].isDigit()) "f$base" else base
            val hash = (name.trim().lowercase(Locale.US).hashCode().toUInt() % 10000u)
                .toString().padStart(4, '0')
            return sanitizeId("${safeBase}$hash")
        }
    }
}

/**
 * Persists custom watch face drafts in SharedPreferences using a pure-Kotlin format
 * (no Android org.json stubs required in JVM unit tests).
 */
class WatchFaceDraftStore(context: Context) {

    companion object {
        private const val PREFS_NAME = "watchbeam_studio_drafts"
        private const val KEY_DRAFTS = "drafts_v1"
        private const val MAX_DRAFTS = 25

        private fun esc(s: String): String =
            s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n").replace("\r", "")

        private fun unesc(s: String): String {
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

        fun serialize(specs: List<WatchFaceSpec>): String {
            return specs.take(MAX_DRAFTS).joinToString("\n") { s ->
                listOf(
                    esc(s.id),
                    esc(s.name),
                    s.versionCode.toString(),
                    s.clockStyle.name,
                    if (s.use24Hour) "1" else "0",
                    if (s.showSeconds) "1" else "0",
                    if (s.sweepSeconds) "1" else "0",
                    s.backdropStyle.name,
                    esc(s.customPhotoPath.orEmpty()),
                    s.bgDimPercent.toString(),
                    s.dialStyle.name,
                    esc(s.accentColorHex),
                    esc(s.timeColorHex),
                    if (s.showDate) "1" else "0",
                    if (s.showBatteryArc) "1" else "0",
                    if (s.showSteps) "1" else "0",
                    if (s.showHeartRate) "1" else "0",
                    if (s.showComplications) "1" else "0"
                ).joinToString("|")
            }
        }

        fun deserialize(raw: String?): List<WatchFaceSpec> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.lineSequence()
                .filter { it.isNotBlank() }
                .mapNotNull { line ->
                    val c = line.split('|')
                    if (c.size < 18) return@mapNotNull null
                    runCatching {
                        WatchFaceSpec(
                            id = unesc(c[0]),
                            name = unesc(c[1]),
                            versionCode = c[2].toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            clockStyle = ClockStyle.valueOf(c[3]),
                            use24Hour = c[4] == "1",
                            showSeconds = c[5] == "1",
                            sweepSeconds = c[6] == "1",
                            backdropStyle = BackdropStyle.valueOf(c[7]),
                            customPhotoPath = unesc(c[8]).ifBlank { null },
                            bgDimPercent = c[9].toIntOrNull()?.coerceIn(0, 85) ?: 35,
                            dialStyle = DialStyle.valueOf(c[10]),
                            accentColorHex = unesc(c[11]).ifBlank { "#F59E0B" },
                            timeColorHex = unesc(c[12]).ifBlank { "#FFFFFF" },
                            showDate = c[13] == "1",
                            showBatteryArc = c[14] == "1",
                            showSteps = c[15] == "1",
                            showHeartRate = c[16] == "1",
                            showComplications = c[17] == "1"
                        )
                    }.getOrNull()
                }
                .take(MAX_DRAFTS)
                .toList()
        }
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<WatchFaceSpec> = deserialize(prefs.getString(KEY_DRAFTS, null))

    fun saveOrUpdate(spec: WatchFaceSpec): List<WatchFaceSpec> {
        val existing = loadAll().filterNot { it.id == spec.id }
        val updated = (listOf(spec) + existing).take(MAX_DRAFTS)
        prefs.edit().putString(KEY_DRAFTS, serialize(updated)).apply()
        return updated
    }

    fun delete(id: String): List<WatchFaceSpec> {
        val updated = loadAll().filterNot { it.id == id }
        prefs.edit().putString(KEY_DRAFTS, serialize(updated)).apply()
        return updated
    }
}
