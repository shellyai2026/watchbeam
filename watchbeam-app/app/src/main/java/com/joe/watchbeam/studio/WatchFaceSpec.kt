package com.joe.watchbeam.studio

import android.content.Context
import java.util.Locale

enum class ClockStyle(val label: String) {
    DIGITAL("Digital"),
    ANALOG("Analog"),
    HYBRID("Hybrid")
}

enum class ClockFontStyle(val label: String) {
    BOLD_MODERN("Bold Modern"),
    TACTICAL_MONO("Tactical Mono"),
    THIN_ELEGANT("Thin Elegant"),
    GIANT_CENTER("Giant Display")
}

enum class HandStyle(val label: String) {
    CLASSIC_SWORD("Classic Sword"),
    DAUPHINE_LUXURY("Dauphine"),
    DIVER_LUMINOUS("Diver Lume"),
    MINIMAL_BATON("Minimal Baton"),
    SKELETON_SPORT("Skeleton Sport")
}

enum class BackdropStyle(val label: String) {
    DEEP_SPACE("Deep Space"),
    MIDNIGHT_BLACK("AMOLED Black"),
    EMERALD_NEBULA("Emerald Nebula"),
    SOLAR_EMBER("Solar Ember"),
    OCEAN_DEPTH("Ocean Depth"),
    TITANIUM_RADIAL("Brushed Titanium"),
    CARBON_FIBER("Carbon Fiber"),
    SUNBURST_BLUE("Sunburst Blue"),
    CYBER_GRID("Cyber Grid"),
    SUNSET_HORIZON("Sunset Horizon"),
    CUSTOM_PHOTO("My Photo")
}

enum class DialStyle(val label: String) {
    NONE("Clean"),
    MINIMAL_DOTS("Minimal Dots"),
    CLASSIC_TICKS("Classic Ticks"),
    CARDINAL_NUMERALS("12·3·6·9"),
    SPORT_CHRONO("Sport Chrono"),
    ROMAN_NUMERALS("Roman XII"),
    FULL_NUMERALS("Full 1–12"),
    COMPASS_BEZEL("Compass Ring"),
    DIVER_BEZEL("Diver Bezel")
}

enum class OuterRingMode(val label: String) {
    NONE("No Ring"),
    BATTERY_ARC("Battery Arc"),
    STEPS_ARC("Steps Goal Arc"),
    DUAL_SPLIT("Battery + Steps"),
    ACCENT_RIM("Accent Rim")
}

enum class DateFormatStyle(val label: String) {
    DAY_DATE_MONTH("SUN 27 DEC"),
    SHORT_NUMERIC("27 / 12"),
    MONTH_DAY("DEC 27")
}

enum class ComplicationPreset(
    val label: String,
    val systemProvider: String,
    val primaryProviderComponent: String? = null,
    val primaryProviderType: String = "SHORT_TEXT",
    val previewSample: String
) {
    STEPS("Steps", "STEP_COUNT", null, "SHORT_TEXT", "6.4k"),
    BATTERY("Battery", "WATCH_BATTERY", null, "SHORT_TEXT", "88%"),
    DATE("Date", "DAY_AND_DATE", null, "SHORT_TEXT", "27 DEC"),
    SUNRISE("Sun", "SUNRISE_SUNSET", null, "SHORT_TEXT", "06:12"),
    WORLD_CLOCK("World", "WORLD_CLOCK", null, "SHORT_TEXT", "UTC"),
    TERRANAV_COMPASS(
        "Compass",
        "EMPTY",
        "com.joe.terranav.sensors/com.joe.terranav.sensors.CompassComplicationService",
        "SHORT_TEXT",
        "321° NW"
    ),
    TERRANAV_GPS(
        "GPS/Wx",
        "EMPTY",
        "com.joe.terranav.sensors/com.joe.terranav.sensors.GpsWeatherComplicationService",
        "SHORT_TEXT",
        "26°C"
    )
}

enum class RobotHeadStyle(val label: String) {
    CLASSIC_VISOR("Rounded Helm"),
    MECH_COMMANDER("Angular Mech"),
    CYCLOPS_DOME("Astro Dome"),
    CYBER_NINJA("Stealth Hood"),
    TV_RETRO("Retro CRT"),
    CROWN_TITAN("Titan Skull")
}

enum class RobotEyeStyle(val label: String) {
    TWIN_OPTICS("Twin Optics"),
    FIERCE_SLIT("Fierce Slit"),
    CYCLOPS_LENS("Cyclops Lens"),
    HAPPY_CRT("Happy ^ ^"),
    CYLON_BAR("Scanner Bar"),
    TRI_SENSOR("Tri-Sensor"),
    LASER_CROSS("Target Cross")
}

enum class RobotHeadTopStyle(val label: String) {
    NONE("Clean Top"),
    RADIO_ANTENNA("Radio Orb"),
    MECH_V_FIN("Mech V-Fin"),
    TWIN_HORNS("Titan Horns"),
    BUNNY_EARS("Dual Aerials"),
    RADAR_DISH("Radar Dish"),
    CROWN_SPIKES("Crown Fin")
}

enum class RobotBodyStyle(val label: String) {
    ARC_REACTOR("Sculpted Chest"),
    HEAVY_ARMOR("Heavy Fortress"),
    RETRO_CONSOLE("Retro Chassis"),
    STEALTH_CARBON("Stealth V-Plate"),
    JETPACK_AERO("Aero Torso"),
    BATTERY_TANK("Industrial Box")
}

enum class RobotChestCoreStyle(val label: String) {
    ARC_REACTOR("Arc Reactor"),
    TRI_CORE("Tri-Core"),
    PLASMA_TUBE("Plasma Cell"),
    ANALOG_GAUGE("Retro Console"),
    CHEVRON_ENERGY("Stealth V-Glow"),
    HEART_PULSE("Pulse Core"),
    NONE("Armor Only")
}

enum class RobotBackGearStyle(val label: String) {
    NONE("No Back Gear"),
    JETPACK_WINGS("Jetpack Wings"),
    SHOULDER_CANNONS("Shoulder Guns"),
    HEAVY_PAULDRONS("Heavy Pauldrons"),
    SOLAR_PANELS("Solar Wings"),
    ROCKET_PODS("Missile Pods"),
    CYBER_HALO("Energy Halo")
}

enum class RobotArmStyle(val label: String) {
    CLASSIC_CLAW("Classic Claw"),
    MECH_BLASTER("Plasma Cannon"),
    HYDRAULIC_FIST("Heavy Fist"),
    LASER_BLADE("Energy Blade"),
    TENTACLE_FLEX("Flex Coil"),
    SHIELD_KNIGHT("Aegis Shield"),
    POWER_DRILL("Power Drill"),
    GRAPPLE_HOOK("Grapple Claw")
}

enum class RobotLegStyle(val label: String) {
    STANDARD_MECH("Mech Bipedal"),
    JET_THRUSTERS("Hover Jets"),
    TANK_TREADS("Tank Treads"),
    SPRING_BOUNCE("Coil Springs"),
    SPIDER_WALKER("Quad Walker"),
    MONOWHEEL("Gyro Wheel")
}

enum class RobotArmorFinish(
    val label: String,
    val highlightHex: String,
    val primaryHex: String,
    val shadowHex: String,
    val jointHex: String
) {
    TITANIUM_SILVER("Titanium", "#F1F5F9", "#94A3B8", "#334155", "#1E293B"),
    OBSIDIAN_STEALTH("Obsidian", "#64748B", "#273042", "#0F172A", "#090D16"),
    SOLAR_GOLD("Gold Alloy", "#FEF08A", "#D97706", "#78350F", "#292524"),
    COBALT_MECH("Cobalt Blue", "#93C5FD", "#2563EB", "#1E3A8A", "#1E293B"),
    CRIMSON_PRIME("Crimson", "#FCA5A5", "#DC2626", "#7F1D1D", "#1F2937"),
    EMERALD_CYBER("Emerald", "#6EE7B7", "#059669", "#064E3B", "#1E293B")
}

enum class RobotAnimMode(val label: String) {
    IDLE_BREATHE("Live Idle"),
    HAPPY_WAVE("Wave Hello"),
    GYRO_TILT("Wrist Gyro"),
    POWER_HOVER("Thruster Hover")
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
    val showComplications: Boolean = true,
    // v2.3.0 Expanded Component Builder fields (defaults preserve full backward compatibility!)
    val clockFontStyle: ClockFontStyle = ClockFontStyle.BOLD_MODERN,
    val handStyle: HandStyle = HandStyle.CLASSIC_SWORD,
    val outerRingMode: OuterRingMode = OuterRingMode.BATTERY_ARC,
    val dateFormatStyle: DateFormatStyle = DateFormatStyle.DAY_DATE_MONTH,
    val showWeather: Boolean = false,
    val showDistanceKm: Boolean = false,
    val showBatteryText: Boolean = false,
    val customSignature: String = "",
    val leftComplication: ComplicationPreset = ComplicationPreset.STEPS,
    val rightComplication: ComplicationPreset = ComplicationPreset.BATTERY,
    // v2.4.0 + v2.5.0 Individual Modular Robot Builder fields
    val robotEnabled: Boolean = false,
    val robotHead: RobotHeadStyle = RobotHeadStyle.CLASSIC_VISOR,
    val robotBody: RobotBodyStyle = RobotBodyStyle.ARC_REACTOR,
    val robotArms: RobotArmStyle = RobotArmStyle.CLASSIC_CLAW,       // Left Arm
    val robotLegs: RobotLegStyle = RobotLegStyle.STANDARD_MECH,
    val robotArmor: RobotArmorFinish = RobotArmorFinish.TITANIUM_SILVER,
    val robotAnim: RobotAnimMode = RobotAnimMode.IDLE_BREATHE,
    val robotRightArm: RobotArmStyle = robotArms,                    // Independent Right Arm!
    val robotEyes: RobotEyeStyle = RobotEyeStyle.TWIN_OPTICS,
    val robotHeadTop: RobotHeadTopStyle = RobotHeadTopStyle.RADIO_ANTENNA,
    val robotChestCore: RobotChestCoreStyle = RobotChestCoreStyle.ARC_REACTOR,
    val robotBackGear: RobotBackGearStyle = RobotBackGearStyle.NONE
) {
    /**
     * Effective outer ring mode (keeps legacy `showBatteryArc = false` callers working seamlessly).
     */
    val effectiveOuterRing: OuterRingMode
        get() = if (!showBatteryArc && outerRingMode == OuterRingMode.BATTERY_ARC) {
            OuterRingMode.NONE
        } else {
            outerRingMode
        }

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
            "Lavender" to "#F5D0FE",
            "Crimson Glow" to "#FCA5A5"
        )

        val STARTER_TEMPLATES: List<Pair<String, WatchFaceSpec>> = listOf(
            "Tactical HUD" to WatchFaceSpec(
                id = idFromName("Tactical HUD"),
                name = "Tactical HUD",
                clockStyle = ClockStyle.HYBRID,
                clockFontStyle = ClockFontStyle.TACTICAL_MONO,
                handStyle = HandStyle.DIVER_LUMINOUS,
                use24Hour = true,
                showSeconds = true,
                sweepSeconds = true,
                backdropStyle = BackdropStyle.CARBON_FIBER,
                bgDimPercent = 20,
                dialStyle = DialStyle.COMPASS_BEZEL,
                outerRingMode = OuterRingMode.DUAL_SPLIT,
                accentColorHex = "#F59E0B",
                timeColorHex = "#FFFFFF",
                showDate = true,
                showBatteryArc = true,
                showWeather = true,
                showSteps = true,
                showDistanceKm = true,
                showHeartRate = true,
                showBatteryText = true,
                showComplications = true,
                leftComplication = ComplicationPreset.TERRANAV_COMPASS,
                rightComplication = ComplicationPreset.TERRANAV_GPS
            ),
            "Luxury Dress" to WatchFaceSpec(
                id = idFromName("Luxury Dress"),
                name = "Luxury Dress",
                clockStyle = ClockStyle.ANALOG,
                clockFontStyle = ClockFontStyle.THIN_ELEGANT,
                handStyle = HandStyle.DAUPHINE_LUXURY,
                use24Hour = false,
                showSeconds = true,
                sweepSeconds = true,
                backdropStyle = BackdropStyle.SUNBURST_BLUE,
                bgDimPercent = 15,
                dialStyle = DialStyle.ROMAN_NUMERALS,
                outerRingMode = OuterRingMode.ACCENT_RIM,
                accentColorHex = "#F59E0B",
                timeColorHex = "#FDE68A",
                showDate = true,
                dateFormatStyle = DateFormatStyle.MONTH_DAY,
                showBatteryArc = false,
                showWeather = false,
                showSteps = false,
                showDistanceKm = false,
                showHeartRate = false,
                showBatteryText = false,
                customSignature = "CHRONOMETRE",
                showComplications = false
            ),
            "Sport Chrono" to WatchFaceSpec(
                id = idFromName("Sport Chrono"),
                name = "Sport Chrono",
                clockStyle = ClockStyle.HYBRID,
                clockFontStyle = ClockFontStyle.BOLD_MODERN,
                handStyle = HandStyle.SKELETON_SPORT,
                use24Hour = true,
                showSeconds = true,
                sweepSeconds = true,
                backdropStyle = BackdropStyle.TITANIUM_RADIAL,
                bgDimPercent = 25,
                dialStyle = DialStyle.SPORT_CHRONO,
                outerRingMode = OuterRingMode.STEPS_ARC,
                accentColorHex = "#EF4444",
                timeColorHex = "#FFFFFF",
                showDate = true,
                showBatteryArc = true,
                showWeather = false,
                showSteps = true,
                showDistanceKm = true,
                showHeartRate = true,
                showBatteryText = true,
                showComplications = true,
                leftComplication = ComplicationPreset.STEPS,
                rightComplication = ComplicationPreset.BATTERY
            ),
            "Neon Cyber" to WatchFaceSpec(
                id = idFromName("Neon Cyber"),
                name = "Neon Cyber",
                clockStyle = ClockStyle.DIGITAL,
                clockFontStyle = ClockFontStyle.GIANT_CENTER,
                handStyle = HandStyle.MINIMAL_BATON,
                use24Hour = true,
                showSeconds = true,
                sweepSeconds = true,
                backdropStyle = BackdropStyle.CYBER_GRID,
                bgDimPercent = 20,
                dialStyle = DialStyle.MINIMAL_DOTS,
                outerRingMode = OuterRingMode.DUAL_SPLIT,
                accentColorHex = "#38BDF8",
                timeColorHex = "#BAE6FD",
                showDate = true,
                showBatteryArc = true,
                showWeather = true,
                showSteps = true,
                showDistanceKm = true,
                showHeartRate = true,
                showBatteryText = true,
                showComplications = true,
                leftComplication = ComplicationPreset.STEPS,
                rightComplication = ComplicationPreset.BATTERY
            ),
            "Minimal AMOLED" to WatchFaceSpec(
                id = idFromName("Minimal AMOLED"),
                name = "Minimal AMOLED",
                clockStyle = ClockStyle.DIGITAL,
                clockFontStyle = ClockFontStyle.THIN_ELEGANT,
                handStyle = HandStyle.MINIMAL_BATON,
                use24Hour = false,
                showSeconds = false,
                sweepSeconds = false,
                backdropStyle = BackdropStyle.MIDNIGHT_BLACK,
                bgDimPercent = 0,
                dialStyle = DialStyle.NONE,
                outerRingMode = OuterRingMode.BATTERY_ARC,
                accentColorHex = "#22C55E",
                timeColorHex = "#FFFFFF",
                showDate = true,
                dateFormatStyle = DateFormatStyle.DAY_DATE_MONTH,
                showBatteryArc = true,
                showWeather = true,
                showSteps = true,
                showDistanceKm = false,
                showHeartRate = false,
                showBatteryText = true,
                showComplications = false
            )
        )

        val ROBOT_PRESETS: List<Pair<String, WatchFaceSpec>> = listOf(
            "Cyber Mech" to WatchFaceSpec(
                id = idFromName("Cyber Mech Bot"),
                name = "Cyber Mech Bot",
                clockStyle = ClockStyle.DIGITAL,
                clockFontStyle = ClockFontStyle.TACTICAL_MONO,
                use24Hour = true,
                showSeconds = true,
                backdropStyle = BackdropStyle.CYBER_GRID,
                bgDimPercent = 25,
                dialStyle = DialStyle.MINIMAL_DOTS,
                outerRingMode = OuterRingMode.DUAL_SPLIT,
                accentColorHex = "#38BDF8",
                timeColorHex = "#FFFFFF",
                showDate = true,
                showSteps = true,
                showBatteryText = true,
                showComplications = true,
                robotEnabled = true,
                robotHead = RobotHeadStyle.MECH_COMMANDER,
                robotEyes = RobotEyeStyle.FIERCE_SLIT,
                robotHeadTop = RobotHeadTopStyle.MECH_V_FIN,
                robotBody = RobotBodyStyle.HEAVY_ARMOR,
                robotChestCore = RobotChestCoreStyle.ARC_REACTOR,
                robotBackGear = RobotBackGearStyle.JETPACK_WINGS,
                robotArms = RobotArmStyle.SHIELD_KNIGHT,
                robotRightArm = RobotArmStyle.MECH_BLASTER,
                robotLegs = RobotLegStyle.JET_THRUSTERS,
                robotArmor = RobotArmorFinish.COBALT_MECH,
                robotAnim = RobotAnimMode.POWER_HOVER
            ),
            "Retro Bot" to WatchFaceSpec(
                id = idFromName("Retro Buddy Bot"),
                name = "Retro Buddy Bot",
                clockStyle = ClockStyle.DIGITAL,
                clockFontStyle = ClockFontStyle.BOLD_MODERN,
                use24Hour = false,
                showSeconds = true,
                backdropStyle = BackdropStyle.DEEP_SPACE,
                bgDimPercent = 20,
                dialStyle = DialStyle.CLASSIC_TICKS,
                outerRingMode = OuterRingMode.BATTERY_ARC,
                accentColorHex = "#22C55E",
                timeColorHex = "#D9F99D",
                showDate = true,
                showSteps = true,
                showHeartRate = true,
                showComplications = false,
                robotEnabled = true,
                robotHead = RobotHeadStyle.TV_RETRO,
                robotEyes = RobotEyeStyle.HAPPY_CRT,
                robotHeadTop = RobotHeadTopStyle.BUNNY_EARS,
                robotBody = RobotBodyStyle.RETRO_CONSOLE,
                robotChestCore = RobotChestCoreStyle.ANALOG_GAUGE,
                robotBackGear = RobotBackGearStyle.NONE,
                robotArms = RobotArmStyle.CLASSIC_CLAW,
                robotRightArm = RobotArmStyle.CLASSIC_CLAW,
                robotLegs = RobotLegStyle.SPRING_BOUNCE,
                robotArmor = RobotArmorFinish.TITANIUM_SILVER,
                robotAnim = RobotAnimMode.HAPPY_WAVE
            ),
            "Stealth Ninja" to WatchFaceSpec(
                id = idFromName("Stealth Cyber Bot"),
                name = "Stealth Cyber Bot",
                clockStyle = ClockStyle.DIGITAL,
                clockFontStyle = ClockFontStyle.TACTICAL_MONO,
                use24Hour = true,
                showSeconds = true,
                backdropStyle = BackdropStyle.CARBON_FIBER,
                bgDimPercent = 20,
                dialStyle = DialStyle.SPORT_CHRONO,
                outerRingMode = OuterRingMode.ACCENT_RIM,
                accentColorHex = "#EF4444",
                timeColorHex = "#FFFFFF",
                showDate = true,
                showSteps = true,
                showHeartRate = true,
                showComplications = true,
                robotEnabled = true,
                robotHead = RobotHeadStyle.CYBER_NINJA,
                robotEyes = RobotEyeStyle.CYLON_BAR,
                robotHeadTop = RobotHeadTopStyle.TWIN_HORNS,
                robotBody = RobotBodyStyle.STEALTH_CARBON,
                robotChestCore = RobotChestCoreStyle.CHEVRON_ENERGY,
                robotBackGear = RobotBackGearStyle.CYBER_HALO,
                robotArms = RobotArmStyle.LASER_BLADE,
                robotRightArm = RobotArmStyle.GRAPPLE_HOOK,
                robotLegs = RobotLegStyle.STANDARD_MECH,
                robotArmor = RobotArmorFinish.OBSIDIAN_STEALTH,
                robotAnim = RobotAnimMode.GYRO_TILT
            ),
            "Astro Droid" to WatchFaceSpec(
                id = idFromName("Astro Gold Droid"),
                name = "Astro Gold Droid",
                clockStyle = ClockStyle.DIGITAL,
                clockFontStyle = ClockFontStyle.BOLD_MODERN,
                use24Hour = false,
                showSeconds = true,
                backdropStyle = BackdropStyle.SOLAR_EMBER,
                bgDimPercent = 25,
                dialStyle = DialStyle.COMPASS_BEZEL,
                outerRingMode = OuterRingMode.STEPS_ARC,
                accentColorHex = "#F59E0B",
                timeColorHex = "#FDE68A",
                showDate = true,
                showSteps = true,
                showDistanceKm = true,
                showComplications = false,
                robotEnabled = true,
                robotHead = RobotHeadStyle.CYCLOPS_DOME,
                robotEyes = RobotEyeStyle.CYCLOPS_LENS,
                robotHeadTop = RobotHeadTopStyle.RADAR_DISH,
                robotBody = RobotBodyStyle.JETPACK_AERO,
                robotChestCore = RobotChestCoreStyle.PLASMA_TUBE,
                robotBackGear = RobotBackGearStyle.SOLAR_PANELS,
                robotArms = RobotArmStyle.TENTACLE_FLEX,
                robotRightArm = RobotArmStyle.POWER_DRILL,
                robotLegs = RobotLegStyle.MONOWHEEL,
                robotArmor = RobotArmorFinish.SOLAR_GOLD,
                robotAnim = RobotAnimMode.IDLE_BREATHE
            )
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
 * (100% backward-compatible with v1 18-col, v2.3 28-col, v2.4 35-col, and v2.5 40-col Robot Builder drafts).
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
                    if (s.showComplications) "1" else "0",
                    // v2.3.0 extended columns (18..27)
                    s.clockFontStyle.name,
                    s.handStyle.name,
                    s.outerRingMode.name,
                    s.dateFormatStyle.name,
                    if (s.showWeather) "1" else "0",
                    if (s.showDistanceKm) "1" else "0",
                    if (s.showBatteryText) "1" else "0",
                    esc(s.customSignature),
                    s.leftComplication.name,
                    s.rightComplication.name,
                    // v2.4.0 Robot Builder columns (28..34)
                    if (s.robotEnabled) "1" else "0",
                    s.robotHead.name,
                    s.robotBody.name,
                    s.robotArms.name,
                    s.robotLegs.name,
                    s.robotArmor.name,
                    s.robotAnim.name,
                    // v2.5.0 Individual Robot Component columns (35..39)
                    s.robotRightArm.name,
                    s.robotEyes.name,
                    s.robotHeadTop.name,
                    s.robotChestCore.name,
                    s.robotBackGear.name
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
                        val legacyBatArc = c[14] == "1"
                        val outerRing = c.getOrNull(20)?.let {
                            runCatching { OuterRingMode.valueOf(it) }.getOrNull()
                        } ?: if (legacyBatArc) OuterRingMode.BATTERY_ARC else OuterRingMode.NONE
                        val leftArm = c.getOrNull(31)?.let { runCatching { RobotArmStyle.valueOf(it) }.getOrNull() }
                            ?: RobotArmStyle.CLASSIC_CLAW
                        val rightArm = c.getOrNull(35)?.let { runCatching { RobotArmStyle.valueOf(it) }.getOrNull() }
                            ?: leftArm
                        WatchFaceSpec(
                            id = unesc(c[0]),
                            name = unesc(c[1]),
                            versionCode = c[2].toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            clockStyle = ClockStyle.valueOf(c[3]),
                            use24Hour = c[4] == "1",
                            showSeconds = c[5] == "1",
                            sweepSeconds = c[6] == "1",
                            backdropStyle = runCatching { BackdropStyle.valueOf(c[7]) }.getOrDefault(BackdropStyle.DEEP_SPACE),
                            customPhotoPath = unesc(c[8]).ifBlank { null },
                            bgDimPercent = c[9].toIntOrNull()?.coerceIn(0, 85) ?: 35,
                            dialStyle = runCatching { DialStyle.valueOf(c[10]) }.getOrDefault(DialStyle.CLASSIC_TICKS),
                            accentColorHex = unesc(c[11]).ifBlank { "#F59E0B" },
                            timeColorHex = unesc(c[12]).ifBlank { "#FFFFFF" },
                            showDate = c[13] == "1",
                            showBatteryArc = legacyBatArc,
                            showSteps = c[15] == "1",
                            showHeartRate = c[16] == "1",
                            showComplications = c[17] == "1",
                            clockFontStyle = c.getOrNull(18)?.let { runCatching { ClockFontStyle.valueOf(it) }.getOrNull() } ?: ClockFontStyle.BOLD_MODERN,
                            handStyle = c.getOrNull(19)?.let { runCatching { HandStyle.valueOf(it) }.getOrNull() } ?: HandStyle.CLASSIC_SWORD,
                            outerRingMode = outerRing,
                            dateFormatStyle = c.getOrNull(21)?.let { runCatching { DateFormatStyle.valueOf(it) }.getOrNull() } ?: DateFormatStyle.DAY_DATE_MONTH,
                            showWeather = c.getOrNull(22) == "1",
                            showDistanceKm = c.getOrNull(23) == "1",
                            showBatteryText = c.getOrNull(24) == "1",
                            customSignature = c.getOrNull(25)?.let { unesc(it) }.orEmpty(),
                            leftComplication = c.getOrNull(26)?.let { runCatching { ComplicationPreset.valueOf(it) }.getOrNull() } ?: ComplicationPreset.STEPS,
                            rightComplication = c.getOrNull(27)?.let { runCatching { ComplicationPreset.valueOf(it) }.getOrNull() } ?: ComplicationPreset.BATTERY,
                            robotEnabled = c.getOrNull(28) == "1",
                            robotHead = c.getOrNull(29)?.let { runCatching { RobotHeadStyle.valueOf(it) }.getOrNull() } ?: RobotHeadStyle.CLASSIC_VISOR,
                            robotBody = c.getOrNull(30)?.let { runCatching { RobotBodyStyle.valueOf(it) }.getOrNull() } ?: RobotBodyStyle.ARC_REACTOR,
                            robotArms = leftArm,
                            robotLegs = c.getOrNull(32)?.let { runCatching { RobotLegStyle.valueOf(it) }.getOrNull() } ?: RobotLegStyle.STANDARD_MECH,
                            robotArmor = c.getOrNull(33)?.let { runCatching { RobotArmorFinish.valueOf(it) }.getOrNull() } ?: RobotArmorFinish.TITANIUM_SILVER,
                            robotAnim = c.getOrNull(34)?.let { runCatching { RobotAnimMode.valueOf(it) }.getOrNull() } ?: RobotAnimMode.IDLE_BREATHE,
                            robotRightArm = rightArm,
                            robotEyes = c.getOrNull(36)?.let { runCatching { RobotEyeStyle.valueOf(it) }.getOrNull() } ?: RobotEyeStyle.TWIN_OPTICS,
                            robotHeadTop = c.getOrNull(37)?.let { runCatching { RobotHeadTopStyle.valueOf(it) }.getOrNull() } ?: RobotHeadTopStyle.RADIO_ANTENNA,
                            robotChestCore = c.getOrNull(38)?.let { runCatching { RobotChestCoreStyle.valueOf(it) }.getOrNull() } ?: RobotChestCoreStyle.ARC_REACTOR,
                            robotBackGear = c.getOrNull(39)?.let { runCatching { RobotBackGearStyle.valueOf(it) }.getOrNull() } ?: RobotBackGearStyle.NONE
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
