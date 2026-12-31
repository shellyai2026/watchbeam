package com.joe.watchbeam.kids

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.Random

enum class KidsStickerCategory(val label: String) {
    STICKMEN("Stickmen"),
    TRAINS("Trains"),
    TRUCKS("Trucks"),
    CARS("Cars"),
    PLANES("Planes"),
    ROBOTS("Robots"),
    GAMING("Gaming"),
    SPORTS_SKATE("Sports"),
    SUPERCARS("Supercars"),
    COOL_CYBER("Cyber"),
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
    PULSE("Neon Pulse"),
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
    // Stickmen with Shoes, Gloves, Outfits, Skateboards, Roller Blades & Baseball Caps!
    STICKMAN_RED_CAP("Red Cap Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.WIGGLE),
    STICKMAN_BLUE_CAP("Blue Cap Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.BOUNCE),
    STICKMAN_GOLD_CAP("Champ Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.BOUNCE),
    STICKMAN_NEON_CAP("Cool Shades", KidsStickerCategory.STICKMEN, KidsStickerMotion.PULSE),
    STICKMAN_SKATER("Skate Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.ZOOM_ACROSS),
    STICKMAN_ROLLER_BLADES("Roller Blades", KidsStickerCategory.STICKMEN, KidsStickerMotion.ZOOM_ACROSS),
    STICKMAN_SCOOTER("Scooter Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.ZOOM_ACROSS),
    STICKMAN_HOVERBOARD("Hover Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.BOUNCE),
    STICKMAN_SUPERHERO("Hero Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.BOUNCE),
    STICKMAN_HOODIE("Hoodie Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.WIGGLE),
    STICKMAN_SURF("Surf Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.WIGGLE),
    STICKMAN_SPORT("Sport Stick", KidsStickerCategory.STICKMEN, KidsStickerMotion.BOUNCE),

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

    // Teen Pack 1: Gaming & Esports
    GAME_CONTROLLER("RGB Gamepad", KidsStickerCategory.GAMING, KidsStickerMotion.PULSE),
    VR_HEADSET("VR Visor", KidsStickerCategory.GAMING, KidsStickerMotion.BOUNCE),
    ENERGY_SWORD("Neon Katana", KidsStickerCategory.GAMING, KidsStickerMotion.WIGGLE),
    HEADPHONES("RGB Headset", KidsStickerCategory.GAMING, KidsStickerMotion.PULSE),
    CYBER_SKULL("Glitch Crest", KidsStickerCategory.GAMING, KidsStickerMotion.PULSE),
    ESPORTS_TROPHY("Pro Trophy", KidsStickerCategory.GAMING, KidsStickerMotion.BOUNCE),

    // Teen Pack 2: Sports, Skate & Surf
    SKATEBOARD("Skateboard", KidsStickerCategory.SPORTS_SKATE, KidsStickerMotion.ZOOM_ACROSS),
    BMX_BIKE("Stunt BMX", KidsStickerCategory.SPORTS_SKATE, KidsStickerMotion.BOUNCE),
    SURFBOARD("Surfboard", KidsStickerCategory.SPORTS_SKATE, KidsStickerMotion.WIGGLE),
    BASKETBALL("Basketball", KidsStickerCategory.SPORTS_SKATE, KidsStickerMotion.SPIN),
    FOOTY_BALL("Footy Ball", KidsStickerCategory.SPORTS_SKATE, KidsStickerMotion.SPIN),
    SNEAKER("Hype Sneaker", KidsStickerCategory.SPORTS_SKATE, KidsStickerMotion.BOUNCE),

    // Teen Pack 3: Supercars, Bikes & Drones
    SUPERCAR("Hypercar", KidsStickerCategory.SUPERCARS, KidsStickerMotion.ORBIT_RIM),
    JDM_DRIFT("JDM Drift", KidsStickerCategory.SUPERCARS, KidsStickerMotion.ZOOM_ACROSS),
    DIRT_BIKE("Dirt Bike", KidsStickerCategory.SUPERCARS, KidsStickerMotion.BOUNCE),
    CYBER_MOTO("Lightcycle", KidsStickerCategory.SUPERCARS, KidsStickerMotion.ORBIT_RIM),
    DRONE_FPV("FPV Drone", KidsStickerCategory.SUPERCARS, KidsStickerMotion.WRIST_TILT),
    STEALTH_JET("Stealth Jet", KidsStickerCategory.SUPERCARS, KidsStickerMotion.ORBIT_RIM),

    // Teen Pack 4: Cool & Cyber
    CYBER_WOLF("Cyber Wolf", KidsStickerCategory.COOL_CYBER, KidsStickerMotion.PULSE),
    SAMURAI_MASK("Oni Mask", KidsStickerCategory.COOL_CYBER, KidsStickerMotion.WIGGLE),
    MECHA_WING("Winged Mech", KidsStickerCategory.COOL_CYBER, KidsStickerMotion.BOUNCE),
    LIGHTNING_BOLT("Volt Bolt", KidsStickerCategory.COOL_CYBER, KidsStickerMotion.PULSE),
    MUSIC_EQ("Synth Deck", KidsStickerCategory.COOL_CYBER, KidsStickerMotion.PULSE),
    GALAXY_PORTAL("Vortex", KidsStickerCategory.COOL_CYBER, KidsStickerMotion.SPIN),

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

enum class StickManOutfit(val label: String) {
    CLASSIC("Classic Stick"),
    HOODIE("Street Hoodie"),
    JERSEY("Sports #61"),
    SUPERHERO("Superhero"),
    ASTRONAUT("Space Suit"),
    GAMER_JACKET("Cyber Jacket"),
    PIRATE("Pirate Vest"),
    NINJA("Cyber Ninja")
}

enum class StickManRide(val label: String) {
    CARTOON_SHOES("Big Shoes"),
    SKATEBOARD("Skateboard"),
    ROLLER_BLADES("Roller Blades"),
    SCOOTER("Kick Scooter"),
    SURFBOARD("Surfboard"),
    HOVERBOARD("Hoverboard"),
    BMX_BIKE("BMX Bike"),
    JET_BOOTS("Jet Boots")
}

enum class StickManCap(val label: String, val capHex: String, val backwards: Boolean, val shades: Boolean) {
    RED_CAP("Red Cap", "#DC2626", false, false),
    BLUE_CAP("Blue Backwards", "#2563EB", true, false),
    GOLD_CAP("Gold Champ", "#F59E0B", false, false),
    BLACK_NEON("Neon + Shades", "#0F172A", true, true),
    GREEN_AUSSIE("Aussie Green", "#16A34A", false, false),
    PINK_CAP("Coral Pink", "#EC4899", false, false),
    NONE("No Cap", "#000000", false, false)
}

enum class KidsBackdrop(val label: String, val accentHex: String, val isLight: Boolean) {
    PLASMA_BLUE("Blue Plasma", "#38BDF8", false),
    PLASMA_PURPLE("Purple Plasma", "#C084FC", false),
    PLASMA_RED("Red Plasma", "#F87171", false),
    PLASMA_GREEN("Green Plasma", "#4ADE80", false),
    PLASMA_GOLD("Gold Plasma", "#FACC15", false),
    PLASMA_RAINBOW("Rainbow Plasma", "#EC4899", false),
    VINTAGE_CREAM("Vintage Analog", "#DC2626", true),
    CLASSIC_SLATE("Slate Analog", "#F59E0B", false),
    RETRO_DIGITAL("Retro Digital", "#22C55E", false),
    NEON_DIGITAL("Neon Digital", "#22D3EE", false),
    COMIC_POP("Comic Pop", "#F59E0B", true),
    SKATE_PARK("Skate Ramp", "#38BDF8", true),
    BLANK_BLACK("Blank Black", "#38BDF8", false),
    BLANK_WHITE("Blank White", "#2563EB", true),
    SUNNY_PARK("Sunny Park", "#16A34A", true),
    RACE_TRACK("Race Track", "#EF4444", false),
    TRAIN_VALLEY("Train Valley", "#F59E0B", true),
    OUTER_SPACE("Outer Space", "#38BDF8", false),
    NEON_CYBER("Cyber City", "#EC4899", false),
    GAMER_RGB("Gamer RGB", "#22D3EE", false),
    SKATE_GRAFFITI("Street Art", "#FACC15", false),
    SUNSET_SURF("Sunset Surf", "#FB923C", false),
    AURORA_PEAKS("Aurora Night", "#34D399", false),
    STADIUM_LIGHTS("Night Turf", "#4ADE80", false),
    CARBON_SPEED("Carbon Fiber", "#EF4444", false),
    OCEAN_WAVES("Ocean", "#0EA5E9", true),
    DINO_JUNGLE("Dino Jungle", "#22C55E", false),
    RAINBOW_SKY("Rainbow Sky", "#EC4899", true),
    NIGHT_STARS("Starry Night", "#A78BFA", false),
    CONSTRUCTION("Builders", "#F59E0B", true),
    CUSTOM_PHOTO("My Photo", "#38BDF8", false);

    val isPlasma: Boolean
        get() = this == PLASMA_BLUE || this == PLASMA_PURPLE || this == PLASMA_RED ||
            this == PLASMA_GREEN || this == PLASMA_GOLD || this == PLASMA_RAINBOW
}

enum class KidsClockStyle(val label: String) {
    STICKMAN_ANALOG("Analog + Pill"),
    BIG_DIGITAL("Big Digital"),
    KIDS_ANALOG("Classic Analog"),
    FUN_ARMS("Cartoon Arms"),
    HYBRID("Digital + Hands")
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
    val stickManHeroEnabled: Boolean = false,
    val stickManOutfit: StickManOutfit = StickManOutfit.CLASSIC,
    val stickManRide: StickManRide = StickManRide.CARTOON_SHOES,
    val stickManCap: StickManCap = StickManCap.RED_CAP,
    val touchLightningEnabled: Boolean = false,
    val lightningColorHex: String = "#38BDF8",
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

        fun blankCanvas(light: Boolean = false): KidsWatchFaceSpec {
            val suffix = (System.currentTimeMillis() % 10000L).toInt()
            return KidsWatchFaceSpec(
                id = idFromName("blank$suffix"),
                name = "My Blank Watch",
                backdrop = if (light) KidsBackdrop.BLANK_WHITE else KidsBackdrop.BLANK_BLACK,
                clockStyle = KidsClockStyle.BIG_DIGITAL,
                timeColorHex = if (light) "#111827" else "#FFFFFF",
                showDate = true,
                showBattery = true,
                showSteps = true,
                customName = "",
                nameColorHex = if (light) "#111827" else "#38BDF8",
                stickManHeroEnabled = false,
                stickers = emptyList()
            )
        }

        fun stickManClassic(existingName: String = ""): KidsWatchFaceSpec = KidsWatchFaceSpec(
            id = "stickman_classic",
            name = "StickMan Cap",
            backdrop = KidsBackdrop.VINTAGE_CREAM,
            clockStyle = KidsClockStyle.STICKMAN_ANALOG,
            use24Hour = true,
            timeColorHex = "#FDE047",
            showDate = true,
            showBattery = true,
            showSteps = true,
            customName = existingName.take(MAX_NAME_LENGTH),
            nameColorHex = "#111827",
            nameSize = KidsTextSize.SMALL,
            nameXRatio = 0.50f,
            nameYRatio = 0.23f,
            stickManHeroEnabled = true,
            stickManOutfit = StickManOutfit.CLASSIC,
            stickManRide = StickManRide.CARTOON_SHOES,
            stickManCap = StickManCap.RED_CAP,
            stickers = emptyList()
        )

        fun plasmaPreset(backdrop: KidsBackdrop = KidsBackdrop.PLASMA_BLUE, existingName: String = ""): KidsWatchFaceSpec {
            val chosen = if (backdrop.isPlasma) backdrop else KidsBackdrop.PLASMA_BLUE
            return KidsWatchFaceSpec(
                id = idFromName(chosen.label),
                name = chosen.label,
                backdrop = chosen,
                clockStyle = KidsClockStyle.BIG_DIGITAL,
                use24Hour = true,
                timeColorHex = "#FFFFFF",
                showDate = true,
                showBattery = true,
                showSteps = true,
                customName = existingName.take(MAX_NAME_LENGTH),
                nameColorHex = chosen.accentHex,
                nameSize = KidsTextSize.MEDIUM,
                nameXRatio = 0.50f,
                nameYRatio = 0.85f,
                stickManHeroEnabled = false,
                touchLightningEnabled = true,
                lightningColorHex = chosen.accentHex,
                stickers = emptyList()
            )
        }

        fun starterScene(): KidsWatchFaceSpec = stickManClassic()

        fun randomSurprise(existingName: String = "", rng: Random = Random()): KidsWatchFaceSpec {
            val roll = rng.nextInt(100)
            // 25% chance to create a crackling coloured Plasma Ball watch face!
            if (roll < 25) {
                val plasmas = listOf(
                    KidsBackdrop.PLASMA_BLUE, KidsBackdrop.PLASMA_PURPLE, KidsBackdrop.PLASMA_RED,
                    KidsBackdrop.PLASMA_GREEN, KidsBackdrop.PLASMA_GOLD, KidsBackdrop.PLASMA_RAINBOW
                )
                val bg = plasmas[rng.nextInt(plasmas.size)]
                val clock = if (rng.nextBoolean()) KidsClockStyle.BIG_DIGITAL else KidsClockStyle.HYBRID
                return plasmaPreset(bg, existingName).copy(
                    id = idFromName("${bg.label}${10 + rng.nextInt(89)}"),
                    clockStyle = clock
                )
            }
            // 30% chance to build a fun customized Center StickMan watch face!
            if (roll < 55) {
                val outfit = StickManOutfit.entries[rng.nextInt(StickManOutfit.entries.size)]
                val ride = StickManRide.entries[rng.nextInt(StickManRide.entries.size)]
                val cap = StickManCap.entries[rng.nextInt(StickManCap.entries.size)]
                val bgs = listOf(
                    KidsBackdrop.VINTAGE_CREAM, KidsBackdrop.CLASSIC_SLATE, KidsBackdrop.SKATE_PARK,
                    KidsBackdrop.COMIC_POP, KidsBackdrop.NEON_DIGITAL, KidsBackdrop.RETRO_DIGITAL,
                    KidsBackdrop.SUNSET_SURF, KidsBackdrop.GAMER_RGB
                )
                val bg = bgs[rng.nextInt(bgs.size)]
                val clock = if (rng.nextBoolean()) KidsClockStyle.STICKMAN_ANALOG else KidsClockStyle.BIG_DIGITAL
                val title = "${outfit.label.substringBefore(' ')} ${ride.label.substringBefore(' ')}"
                return KidsWatchFaceSpec(
                    id = idFromName("$title${10 + rng.nextInt(89)}"),
                    name = title.take(26),
                    backdrop = bg,
                    clockStyle = clock,
                    use24Hour = true,
                    timeColorHex = if (clock == KidsClockStyle.STICKMAN_ANALOG) "#FDE047" else if (bg.isLight) "#111827" else "#FFFFFF",
                    customName = existingName.take(MAX_NAME_LENGTH),
                    nameColorHex = if (bg.isLight) "#111827" else "#38BDF8",
                    nameSize = KidsTextSize.SMALL,
                    nameXRatio = 0.50f,
                    nameYRatio = 0.23f,
                    stickManHeroEnabled = true,
                    stickManOutfit = outfit,
                    stickManRide = ride,
                    stickManCap = cap,
                    stickers = emptyList()
                )
            }

            val themes = listOf(
                // Kids Themes
                Triple("Stickman Fun", KidsBackdrop.SUNNY_PARK, listOf(KidsStickerKind.STICKMAN_RED_CAP, KidsStickerKind.STICKMAN_SKATER, KidsStickerKind.STICKMAN_ROLLER_BLADES, KidsStickerKind.SMILING_SUN)),
                Triple("Space Blast", KidsBackdrop.OUTER_SPACE, listOf(KidsStickerKind.SPACE_ROCKET, KidsStickerKind.ASTRONAUT, KidsStickerKind.RINGED_PLANET, KidsStickerKind.JETPACK_ROBOT)),
                Triple("Monster Rally", KidsBackdrop.RACE_TRACK, listOf(KidsStickerKind.MONSTER_CRUSHER, KidsStickerKind.FLAME_MONSTER, KidsStickerKind.RACE_CAR, KidsStickerKind.HELICOPTER)),
                Triple("Dino World", KidsBackdrop.DINO_JUNGLE, listOf(KidsStickerKind.T_REX, KidsStickerKind.PTERODACTYL, KidsStickerKind.BRONTOSAURUS, KidsStickerKind.SMILING_SUN)),
                Triple("Choo Choo Express", KidsBackdrop.TRAIN_VALLEY, listOf(KidsStickerKind.STEAM_TRAIN, KidsStickerKind.BIPLANE, KidsStickerKind.PUPPY, KidsStickerKind.SMILING_SUN)),
                Triple("Ocean Splash", KidsBackdrop.OCEAN_WAVES, listOf(KidsStickerKind.SHARK, KidsStickerKind.DOLPHIN, KidsStickerKind.PIRATE_SHIP, KidsStickerKind.HOT_AIR_BALLOON)),
                Triple("Robo Party", KidsBackdrop.NIGHT_STARS, listOf(KidsStickerKind.WAVING_ROBOT, KidsStickerKind.RETRO_ROBOT, KidsStickerKind.JET_FIGHTER, KidsStickerKind.RINGED_PLANET)),
                Triple("Rainbow Magic", KidsBackdrop.RAINBOW_SKY, listOf(KidsStickerKind.UNICORN, KidsStickerKind.BUTTERFLY, KidsStickerKind.RAINBOW, KidsStickerKind.KITTY)),
                Triple("Rescue Heroes", KidsBackdrop.CONSTRUCTION, listOf(KidsStickerKind.FIRE_TRUCK, KidsStickerKind.POLICE_CAR, KidsStickerKind.DIGGER, KidsStickerKind.HELICOPTER)),
                // Teen Themes (14+)
                Triple("Pro Gamer RGB", KidsBackdrop.GAMER_RGB, listOf(KidsStickerKind.GAME_CONTROLLER, KidsStickerKind.HEADPHONES, KidsStickerKind.VR_HEADSET, KidsStickerKind.LIGHTNING_BOLT)),
                Triple("Cyber Drift", KidsBackdrop.NEON_CYBER, listOf(KidsStickerKind.JDM_DRIFT, KidsStickerKind.CYBER_MOTO, KidsStickerKind.SAMURAI_MASK, KidsStickerKind.GALAXY_PORTAL)),
                Triple("Street Skate", KidsBackdrop.SKATE_GRAFFITI, listOf(KidsStickerKind.SKATEBOARD, KidsStickerKind.STICKMAN_ROLLER_BLADES, KidsStickerKind.SNEAKER, KidsStickerKind.MUSIC_EQ)),
                Triple("Sunset Surf", KidsBackdrop.SUNSET_SURF, listOf(KidsStickerKind.SURFBOARD, KidsStickerKind.STICKMAN_SURF, KidsStickerKind.DRONE_FPV, KidsStickerKind.SMILING_SUN)),
                Triple("Hyper Carbon", KidsBackdrop.CARBON_SPEED, listOf(KidsStickerKind.SUPERCAR, KidsStickerKind.STEALTH_JET, KidsStickerKind.DIRT_BIKE, KidsStickerKind.LIGHTNING_BOLT)),
                Triple("Aurora Cyber", KidsBackdrop.AURORA_PEAKS, listOf(KidsStickerKind.CYBER_WOLF, KidsStickerKind.MECHA_WING, KidsStickerKind.ENERGY_SWORD, KidsStickerKind.GALAXY_PORTAL)),
                Triple("Night Match", KidsBackdrop.STADIUM_LIGHTS, listOf(KidsStickerKind.FOOTY_BALL, KidsStickerKind.BASKETBALL, KidsStickerKind.SOCCER_BALL, KidsStickerKind.ESPORTS_TROPHY))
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
                nameColorHex = if (backdrop.isLight) "#DC2626" else "#38BDF8",
                stickManHeroEnabled = false,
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
                    put("stickManHeroEnabled", s.stickManHeroEnabled)
                    put("stickManOutfit", s.stickManOutfit.name)
                    put("stickManRide", s.stickManRide.name)
                    put("stickManCap", s.stickManCap.name)
                    put("touchLightningEnabled", s.touchLightningEnabled)
                    put("lightningColorHex", s.lightningColorHex)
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
                val outfit = runCatching { StickManOutfit.valueOf(o.optString("stickManOutfit")) }.getOrDefault(StickManOutfit.CLASSIC)
                val ride = runCatching { StickManRide.valueOf(o.optString("stickManRide")) }.getOrDefault(StickManRide.CARTOON_SHOES)
                val cap = runCatching { StickManCap.valueOf(o.optString("stickManCap")) }.getOrDefault(StickManCap.RED_CAP)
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
                        stickManHeroEnabled = o.optBoolean("stickManHeroEnabled", false),
                        stickManOutfit = outfit,
                        stickManRide = ride,
                        stickManCap = cap,
                        touchLightningEnabled = o.optBoolean("touchLightningEnabled", backdrop.isPlasma),
                        lightningColorHex = o.optString("lightningColorHex", backdrop.accentHex),
                        stickers = stList.take(KidsWatchFaceSpec.MAX_STICKERS)
                    )
                )
            }
            return list
        }
    }
}
