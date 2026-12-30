package com.joe.watchbeam.kids

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.Random

enum class KidsStickerCategory(val label: String) {
    TRAINS("Trains"),
    TRUCKS("Trucks"),
    CARS("Cars"),
    PLANES("Planes"),
    ROBOTS("Robots"),
    DINOS("Dinos"),
    ANIMALS("Animals"),
    SPACE_FUN("Space & Fun")
}

enum class KidsStickerMotion(val label: String) {
    BOUNCE("Bounce"),
    ORBIT_RIM("Orbit Edge"),
    WIGGLE("Wiggle"),
    ZOOM_ACROSS("Zoom"),
    SPIN("Spin"),
    WRIST_TILT("Wrist Tilt"),
    STILL("Still")
}

enum class KidsStickerSize(val label: String, val px: Int) {
    SMALL("Small", 74),
    MEDIUM("Medium", 104),
    BIG("Big", 136)
}

enum class KidsStickerKind(
    val label: String,
    val category: KidsStickerCategory,
    val defaultMotion: KidsStickerMotion
) {
    // Trains
    STEAM_TRAIN("Steam Train", KidsStickerCategory.TRAINS, KidsStickerMotion.ZOOM_ACROSS),
    BULLET_TRAIN("Bullet Train", KidsStickerCategory.TRAINS, KidsStickerMotion.ORBIT_RIM),
    RAINBOW_TRAIN("Rainbow Train", KidsStickerCategory.TRAINS, KidsStickerMotion.BOUNCE),
    CABOOSE("Red Caboose", KidsStickerCategory.TRAINS, KidsStickerMotion.WIGGLE),

    // Monster Trucks & Construction
    MONSTER_CRUSHER("Crusher Truck", KidsStickerCategory.TRUCKS, KidsStickerMotion.BOUNCE),
    FLAME_MONSTER("Flame Monster", KidsStickerCategory.TRUCKS, KidsStickerMotion.BOUNCE),
    SWAMP_MONSTER("Swamp Truck", KidsStickerCategory.TRUCKS, KidsStickerMotion.WIGGLE),
    DUMP_TRUCK("Dump Truck", KidsStickerCategory.TRUCKS, KidsStickerMotion.ZOOM_ACROSS),
    DIGGER("Excavator", KidsStickerCategory.TRUCKS, KidsStickerMotion.WIGGLE),

    // Cars & Rescue
    RACE_CAR("Race Car", KidsStickerCategory.CARS, KidsStickerMotion.ORBIT_RIM),
    POLICE_CAR("Police Car", KidsStickerCategory.CARS, KidsStickerMotion.ZOOM_ACROSS),
    FIRE_TRUCK("Fire Truck", KidsStickerCategory.CARS, KidsStickerMotion.BOUNCE),
    SCHOOL_BUS("School Bus", KidsStickerCategory.CARS, KidsStickerMotion.ZOOM_ACROSS),
    TAXI_CAB("Speed Taxi", KidsStickerCategory.CARS, KidsStickerMotion.ORBIT_RIM),

    // Planes & Sky
    BIPLANE("Red Biplane", KidsStickerCategory.PLANES, KidsStickerMotion.ORBIT_RIM),
    JET_FIGHTER("Super Jet", KidsStickerCategory.PLANES, KidsStickerMotion.ORBIT_RIM),
    HELICOPTER("Helicopter", KidsStickerCategory.PLANES, KidsStickerMotion.BOUNCE),
    SPACE_ROCKET("Space Rocket", KidsStickerCategory.PLANES, KidsStickerMotion.ORBIT_RIM),
    HOT_AIR_BALLOON("Air Balloon", KidsStickerCategory.PLANES, KidsStickerMotion.BOUNCE),

    // Robots
    WAVING_ROBOT("Happy Bot", KidsStickerCategory.ROBOTS, KidsStickerMotion.WIGGLE),
    JETPACK_ROBOT("Jetpack Bot", KidsStickerCategory.ROBOTS, KidsStickerMotion.BOUNCE),
    RETRO_ROBOT("Retro Bot", KidsStickerCategory.ROBOTS, KidsStickerMotion.WIGGLE),
    MINI_BOT("Turbo Bot", KidsStickerCategory.ROBOTS, KidsStickerMotion.WRIST_TILT),

    // Dinosaurs
    T_REX("T-Rex", KidsStickerCategory.DINOS, KidsStickerMotion.BOUNCE),
    BRONTOSAURUS("Long Neck", KidsStickerCategory.DINOS, KidsStickerMotion.WIGGLE),
    TRICERATOPS("Triceratops", KidsStickerCategory.DINOS, KidsStickerMotion.BOUNCE),
    PTERODACTYL("Flying Dino", KidsStickerCategory.DINOS, KidsStickerMotion.ORBIT_RIM),

    // Animals
    PUPPY("Happy Puppy", KidsStickerCategory.ANIMALS, KidsStickerMotion.WIGGLE),
    KITTY("Cute Kitty", KidsStickerCategory.ANIMALS, KidsStickerMotion.BOUNCE),
    BUTTERFLY("Butterfly", KidsStickerCategory.ANIMALS, KidsStickerMotion.ORBIT_RIM),
    SHARK("Cool Shark", KidsStickerCategory.ANIMALS, KidsStickerMotion.ZOOM_ACROSS),
    DOLPHIN("Dolphin", KidsStickerCategory.ANIMALS, KidsStickerMotion.BOUNCE),
    FROG("Hoppy Frog", KidsStickerCategory.ANIMALS, KidsStickerMotion.BOUNCE),

    // Space & Fun
    SMILING_SUN("Happy Sun", KidsStickerCategory.SPACE_FUN, KidsStickerMotion.SPIN),
    RINGED_PLANET("Saturn", KidsStickerCategory.SPACE_FUN, KidsStickerMotion.SPIN),
    ASTRONAUT("Astronaut", KidsStickerCategory.SPACE_FUN, KidsStickerMotion.WRIST_TILT),
    RAINBOW("Rainbow", KidsStickerCategory.SPACE_FUN, KidsStickerMotion.WIGGLE),
    UNICORN("Unicorn", KidsStickerCategory.SPACE_FUN, KidsStickerMotion.BOUNCE),
    BABY_DRAGON("Baby Dragon", KidsStickerCategory.SPACE_FUN, KidsStickerMotion.ORBIT_RIM),
    PIRATE_SHIP("Pirate Ship", KidsStickerCategory.SPACE_FUN, KidsStickerMotion.WIGGLE),
    SOCCER_BALL("Soccer Ball", KidsStickerCategory.SPACE_FUN, KidsStickerMotion.SPIN)
}

enum class KidsBackdrop(val label: String, val accentHex: String, val isLight: Boolean) {
    SUNNY_PARK("Sunny Park", "#16A34A", true),
    RACE_TRACK("Race Track", "#EF4444", false),
    TRAIN_VALLEY("Train Valley", "#F59E0B", true),
    OUTER_SPACE("Outer Space", "#38BDF8", false),
    OCEAN_WAVES("Ocean", "#0EA5E9", true),
    DINO_JUNGLE("Dino Jungle", "#22C55E", false),
    RAINBOW_SKY("Rainbow Sky", "#EC4899", true),
    NIGHT_STARS("Starry Night", "#A78BFA", false),
    CONSTRUCTION("Builders", "#F59E0B", true),
    CUSTOM_PHOTO("My Photo", "#38BDF8", false)
}

enum class KidsClockStyle(val label: String) {
    BIG_DIGITAL("Big Digital"),
    KIDS_ANALOG("Learn Analog"),
    FUN_ARMS("Cartoon Arms"),
    HYBRID("Both!")
}

enum class KidsTextSize(val label: String, val fontSize: Int, val boxW: Int, val boxH: Int) {
    SMALL("Small", 14, 156, 26),
    MEDIUM("Medium", 19, 206, 34),
    LARGE("Large", 25, 256, 42),
    XL("XL", 30, 304, 48)
}

data class KidsPlacedSticker(
    val uid: Long,
    val kind: KidsStickerKind,
    val xRatio: Float = 0.50f,
    val yRatio: Float = 0.64f,
    val size: KidsStickerSize = KidsStickerSize.MEDIUM,
    val motion: KidsStickerMotion = kind.defaultMotion,
    val flipped: Boolean = false
)

data class KidsWatchFaceSpec(
    val id: String = "my_kids_face",
    val name: String = "My Fun Watch",
    val versionCode: Int = 1,
    val backdrop: KidsBackdrop = KidsBackdrop.SUNNY_PARK,
    val customPhotoPath: String? = null,
    val clockStyle: KidsClockStyle = KidsClockStyle.BIG_DIGITAL,
    val use24Hour: Boolean = false,
    val timeColorHex: String = "#FFFFFF",
    val showDate: Boolean = true,
    val showBattery: Boolean = true,
    val showSteps: Boolean = true,
    val customName: String = "",
    val nameColorHex: String = "#111827",
    val nameSize: KidsTextSize = KidsTextSize.MEDIUM,
    val nameXRatio: Float = 0.50f,
    val nameYRatio: Float = 0.84f,
    val stickers: List<KidsPlacedSticker> = emptyList()
) {
    val packageName: String
        get() = "com.joe.watchbeam.kidswf.${sanitizeId(id)}"

    companion object {
        const val MAX_STICKERS = 6
        const val MAX_NAME_LENGTH = 12

        val TEXT_COLORS = listOf(
            "Black" to "#111827",
            "White" to "#FFFFFF",
            "Red" to "#DC2626",
            "Blue" to "#1D4ED8",
            "Gold" to "#F59E0B",
            "Cyan" to "#38BDF8",
            "Green" to "#16A34A",
            "Orange" to "#EA580C",
            "Purple" to "#9333EA",
            "Pink" to "#EC4899"
        )

        fun sanitizeId(raw: String): String {
            val cleaned = raw.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]"), "")
                .take(18)
            return when {
                cleaned.isEmpty() -> "kidsface"
                cleaned[0].isDigit() -> "k$cleaned"
                else -> cleaned
            }
        }

        fun idFromName(name: String): String = sanitizeId(name.ifBlank { "kidsface" })

        fun starterScene(): KidsWatchFaceSpec = KidsWatchFaceSpec(
            id = "train_adventure",
            name = "Train Adventure",
            backdrop = KidsBackdrop.TRAIN_VALLEY,
            clockStyle = KidsClockStyle.BIG_DIGITAL,
            timeColorHex = "#111827",
            nameColorHex = "#DC2626",
            stickers = listOf(
                KidsPlacedSticker(
                    uid = 1001L,
                    kind = KidsStickerKind.STEAM_TRAIN,
                    xRatio = 0.50f,
                    yRatio = 0.67f,
                    size = KidsStickerSize.BIG,
                    motion = KidsStickerMotion.ZOOM_ACROSS
                ),
                KidsPlacedSticker(
                    uid = 1002L,
                    kind = KidsStickerKind.SMILING_SUN,
                    xRatio = 0.23f,
                    yRatio = 0.25f,
                    size = KidsStickerSize.SMALL,
                    motion = KidsStickerMotion.SPIN
                ),
                KidsPlacedSticker(
                    uid = 1003L,
                    kind = KidsStickerKind.BIPLANE,
                    xRatio = 0.78f,
                    yRatio = 0.28f,
                    size = KidsStickerSize.SMALL,
                    motion = KidsStickerMotion.ORBIT_RIM
                )
            )
        )

        fun randomSurprise(existingName: String = "", rng: Random = Random()): KidsWatchFaceSpec {
            val themes = listOf(
                Triple("Space Blast", KidsBackdrop.OUTER_SPACE, listOf(KidsStickerKind.SPACE_ROCKET, KidsStickerKind.ASTRONAUT, KidsStickerKind.RINGED_PLANET, KidsStickerKind.JETPACK_ROBOT)),
                Triple("Monster Rally", KidsBackdrop.RACE_TRACK, listOf(KidsStickerKind.MONSTER_CRUSHER, KidsStickerKind.FLAME_MONSTER, KidsStickerKind.RACE_CAR, KidsStickerKind.HELICOPTER)),
                Triple("Dino World", KidsBackdrop.DINO_JUNGLE, listOf(KidsStickerKind.T_REX, KidsStickerKind.PTERODACTYL, KidsStickerKind.BRONTOSAURUS, KidsStickerKind.SMILING_SUN)),
                Triple("Choo Choo Express", KidsBackdrop.TRAIN_VALLEY, listOf(KidsStickerKind.STEAM_TRAIN, KidsStickerKind.BIPLANE, KidsStickerKind.PUPPY, KidsStickerKind.SMILING_SUN)),
                Triple("Ocean Splash", KidsBackdrop.OCEAN_WAVES, listOf(KidsStickerKind.SHARK, KidsStickerKind.DOLPHIN, KidsStickerKind.PIRATE_SHIP, KidsStickerKind.HOT_AIR_BALLOON)),
                Triple("Robo Party", KidsBackdrop.NIGHT_STARS, listOf(KidsStickerKind.WAVING_ROBOT, KidsStickerKind.RETRO_ROBOT, KidsStickerKind.JET_FIGHTER, KidsStickerKind.RINGED_PLANET)),
                Triple("Rainbow Magic", KidsBackdrop.RAINBOW_SKY, listOf(KidsStickerKind.UNICORN, KidsStickerKind.BUTTERFLY, KidsStickerKind.RAINBOW, KidsStickerKind.KITTY)),
                Triple("Rescue Heroes", KidsBackdrop.CONSTRUCTION, listOf(KidsStickerKind.FIRE_TRUCK, KidsStickerKind.POLICE_CAR, KidsStickerKind.DIGGER, KidsStickerKind.HELICOPTER))
            )
            val (title, backdrop, pool) = themes[rng.nextInt(themes.size)]
            val shuffled = pool.shuffled(rng).take(3)
            val spots = listOf(
                0.50f to 0.67f,
                0.26f to 0.34f,
                0.76f to 0.36f
            )
            val stickers = shuffled.mapIndexed { idx, kind ->
                val (xr, yr) = spots[idx]
                KidsPlacedSticker(
                    uid = System.currentTimeMillis() + idx + 1L,
                    kind = kind,
                    xRatio = xr,
                    yRatio = yr,
                    size = if (idx == 0) KidsStickerSize.BIG else KidsStickerSize.SMALL,
                    motion = kind.defaultMotion
                )
            }
            val clockStyle = listOf(KidsClockStyle.BIG_DIGITAL, KidsClockStyle.KIDS_ANALOG, KidsClockStyle.HYBRID)[rng.nextInt(3)]
            val textColor = if (backdrop.isLight) "#111827" else "#FFFFFF"
            return KidsWatchFaceSpec(
                id = idFromName("$title${10 + rng.nextInt(89)}"),
                name = title,
                backdrop = backdrop,
                clockStyle = clockStyle,
                timeColorHex = textColor,
                customName = existingName.take(MAX_NAME_LENGTH),
                nameColorHex = if (backdrop.isLight) "#DC2626" else "#FBBF24",
                stickers = stickers
            )
        }
    }
}

class KidsToyboxStore(private val context: Context) {

    private val file: File
        get() = File(context.filesDir, "kids_toybox.json")

    fun loadAll(): List<KidsWatchFaceSpec> {
        if (!file.exists()) return emptyList()
        return runCatching { deserialize(file.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
    }

    fun saveOrUpdate(spec: KidsWatchFaceSpec) {
        val current = loadAll().filterNot { it.id == spec.id }.toMutableList()
        current.add(0, spec)
        file.writeText(serialize(current.take(24)), Charsets.UTF_8)
    }

    fun delete(id: String) {
        val remaining = loadAll().filterNot { it.id == id }
        file.writeText(serialize(remaining), Charsets.UTF_8)
    }

    companion object {
        fun serialize(specs: List<KidsWatchFaceSpec>): String {
            val arr = JSONArray()
            specs.forEach { s ->
                val obj = JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("versionCode", s.versionCode)
                    put("backdrop", s.backdrop.name)
                    put("customPhotoPath", s.customPhotoPath ?: JSONObject.NULL)
                    put("clockStyle", s.clockStyle.name)
                    put("use24Hour", s.use24Hour)
                    put("timeColorHex", s.timeColorHex)
                    put("showDate", s.showDate)
                    put("showBattery", s.showBattery)
                    put("showSteps", s.showSteps)
                    put("customName", s.customName)
                    put("nameColorHex", s.nameColorHex)
                    put("nameSize", s.nameSize.name)
                    put("nameXRatio", s.nameXRatio.toDouble())
                    put("nameYRatio", s.nameYRatio.toDouble())
                    val stArr = JSONArray()
                    s.stickers.forEach { st ->
                        stArr.put(JSONObject().apply {
                            put("uid", st.uid)
                            put("kind", st.kind.name)
                            put("xRatio", st.xRatio.toDouble())
                            put("yRatio", st.yRatio.toDouble())
                            put("size", st.size.name)
                            put("motion", st.motion.name)
                            put("flipped", st.flipped)
                        })
                    }
                    put("stickers", stArr)
                }
                arr.put(obj)
            }
            return arr.toString()
        }

        fun deserialize(raw: String): List<KidsWatchFaceSpec> {
            val arr = JSONArray(raw)
            val list = mutableListOf<KidsWatchFaceSpec>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val stList = mutableListOf<KidsPlacedSticker>()
                val stArr = o.optJSONArray("stickers")
                if (stArr != null) {
                    for (j in 0 until stArr.length()) {
                        val so = stArr.optJSONObject(j) ?: continue
                        val kind = runCatching { KidsStickerKind.valueOf(so.optString("kind")) }.getOrNull() ?: continue
                        val size = runCatching { KidsStickerSize.valueOf(so.optString("size")) }.getOrDefault(KidsStickerSize.MEDIUM)
                        val motion = runCatching { KidsStickerMotion.valueOf(so.optString("motion")) }.getOrDefault(kind.defaultMotion)
                        stList.add(
                            KidsPlacedSticker(
                                uid = so.optLong("uid", (j + 1).toLong()),
                                kind = kind,
                                xRatio = so.optDouble("xRatio", 0.5).toFloat().coerceIn(0.12f, 0.88f),
                                yRatio = so.optDouble("yRatio", 0.64).toFloat().coerceIn(0.12f, 0.88f),
                                size = size,
                                motion = motion,
                                flipped = so.optBoolean("flipped", false)
                            )
                        )
                    }
                }
                val backdrop = runCatching { KidsBackdrop.valueOf(o.optString("backdrop")) }.getOrDefault(KidsBackdrop.SUNNY_PARK)
                val clockStyle = runCatching { KidsClockStyle.valueOf(o.optString("clockStyle")) }.getOrDefault(KidsClockStyle.BIG_DIGITAL)
                val nameSize = runCatching { KidsTextSize.valueOf(o.optString("nameSize")) }.getOrDefault(KidsTextSize.MEDIUM)
                val photoVal = if (o.isNull("customPhotoPath")) null else o.optString("customPhotoPath").takeIf { it.isNotBlank() }
                list.add(
                    KidsWatchFaceSpec(
                        id = o.optString("id", "kids_$i"),
                        name = o.optString("name", "My Fun Watch"),
                        versionCode = o.optInt("versionCode", 1).coerceAtLeast(1),
                        backdrop = backdrop,
                        customPhotoPath = photoVal,
                        clockStyle = clockStyle,
                        use24Hour = o.optBoolean("use24Hour", false),
                        timeColorHex = o.optString("timeColorHex", "#FFFFFF"),
                        showDate = o.optBoolean("showDate", true),
                        showBattery = o.optBoolean("showBattery", true),
                        showSteps = o.optBoolean("showSteps", true),
                        customName = o.optString("customName", "").take(KidsWatchFaceSpec.MAX_NAME_LENGTH),
                        nameColorHex = o.optString("nameColorHex", "#111827"),
                        nameSize = nameSize,
                        nameXRatio = o.optDouble("nameXRatio", 0.5).toFloat().coerceIn(0.18f, 0.82f),
                        nameYRatio = o.optDouble("nameYRatio", 0.84).toFloat().coerceIn(0.10f, 0.90f),
                        stickers = stList.take(KidsWatchFaceSpec.MAX_STICKERS)
                    )
                )
            }
            return list
        }
    }
}
