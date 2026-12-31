package com.joe.watchbeam.kids

import com.joe.watchbeam.adb.ApkInspector
import com.joe.watchbeam.crypto.AdbKeyManager
import com.joe.watchbeam.preview.WffValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.Random
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipFile

class KidsWatchFaceEndToEndTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun minimalPng(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        fun writeChunk(tag: String, data: ByteArray) {
            val len = data.size
            out.write((len ushr 24) and 0xFF)
            out.write((len ushr 16) and 0xFF)
            out.write((len ushr 8) and 0xFF)
            out.write(len and 0xFF)
            val tagBytes = tag.toByteArray(Charsets.US_ASCII)
            out.write(tagBytes)
            out.write(data)
            val crc = CRC32().apply { update(tagBytes); update(data) }.value
            out.write(((crc ushr 24) and 0xFF).toInt())
            out.write(((crc ushr 16) and 0xFF).toInt())
            out.write(((crc ushr 8) and 0xFF).toInt())
            out.write((crc and 0xFF).toInt())
        }
        writeChunk("IHDR", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0))
        val def = Deflater().apply { setInput(byteArrayOf(0, 0, 0, 0, 0)); finish() }
        val buf = ByteArray(64)
        val n = def.deflate(buf)
        def.end()
        writeChunk("IDAT", buf.copyOf(n))
        writeChunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun runTool(vararg cmd: String): Pair<Int, String> {
        val pb = ProcessBuilder(*cmd).redirectErrorStream(true)
        val proc = pb.start()
        val output = proc.inputStream.bufferedReader().readText()
        return proc.waitFor() to output
    }

    @Test
    fun buildsValidSignedAlignedWffV2KidsApksAcrossAllMotionsAndClockStyles() {
        val templateFile = File("src/main/assets/wff_studio_template.apk")
        assertTrue("Template APK must exist", templateFile.exists())

        val keyManager = AdbKeyManager(tempFolder.newFolder("kids_key"))
        val identity = keyManager.getOrCreateIdentity("WatchBeamKidsTest")
        val png = minimalPng()
        val assets = KidsWatchFaceApkBuilder.RenderedKidsAssets(
            previewPng = png,
            backdropPng = png,
            dialOverlayPng = png,
            handHourPng = png,
            handMinutePng = png,
            handSecondPng = png,
            stickerSlotPngs = List(6) { png }
        )

        val specs = listOf(
            KidsWatchFaceSpec.starterScene().copy(
                customName = "Gomesy61",
                nameSize = KidsTextSize.LARGE,
                nameColorHex = "#DC2626"
            ),
            KidsWatchFaceSpec(
                id = "allmotions",
                name = "All Motions Party",
                versionCode = 2,
                backdrop = KidsBackdrop.OUTER_SPACE,
                clockStyle = KidsClockStyle.KIDS_ANALOG,
                customName = "Kiddo",
                stickers = listOf(
                    KidsPlacedSticker(1L, KidsStickerKind.STEAM_TRAIN, 0.5f, 0.65f, KidsStickerSize.BIG, KidsStickerMotion.ZOOM_ACROSS),
                    KidsPlacedSticker(2L, KidsStickerKind.MONSTER_CRUSHER, 0.3f, 0.65f, KidsStickerSize.MEDIUM, KidsStickerMotion.BOUNCE),
                    KidsPlacedSticker(3L, KidsStickerKind.BIPLANE, 0.7f, 0.3f, KidsStickerSize.SMALL, KidsStickerMotion.ORBIT_RIM),
                    KidsPlacedSticker(4L, KidsStickerKind.WAVING_ROBOT, 0.3f, 0.35f, KidsStickerSize.MEDIUM, KidsStickerMotion.WIGGLE),
                    KidsPlacedSticker(5L, KidsStickerKind.SMILING_SUN, 0.75f, 0.7f, KidsStickerSize.SMALL, KidsStickerMotion.SPIN),
                    KidsPlacedSticker(6L, KidsStickerKind.ASTRONAUT, 0.5f, 0.35f, KidsStickerSize.SMALL, KidsStickerMotion.WRIST_TILT)
                )
            ),
            KidsWatchFaceSpec.randomSurprise("Star", Random(42)).copy(clockStyle = KidsClockStyle.FUN_ARMS),
            KidsWatchFaceSpec.randomSurprise("Turbo", Random(99)).copy(clockStyle = KidsClockStyle.HYBRID),
            KidsWatchFaceSpec(
                id = "teengamerpro",
                name = "Teen Cyber Pro",
                versionCode = 3,
                backdrop = KidsBackdrop.GAMER_RGB,
                clockStyle = KidsClockStyle.BIG_DIGITAL,
                customName = "Gomesy61",
                nameColorHex = "#38BDF8",
                nameSize = KidsTextSize.LARGE,
                stickers = listOf(
                    KidsPlacedSticker(10L, KidsStickerKind.GAME_CONTROLLER, 0.50f, 0.66f, KidsStickerSize.BIG, KidsStickerMotion.PULSE),
                    KidsPlacedSticker(11L, KidsStickerKind.SUPERCAR, 0.72f, 0.30f, KidsStickerSize.SMALL, KidsStickerMotion.ORBIT_RIM),
                    KidsPlacedSticker(12L, KidsStickerKind.SKATEBOARD, 0.30f, 0.68f, KidsStickerSize.MEDIUM, KidsStickerMotion.ZOOM_ACROSS),
                    KidsPlacedSticker(13L, KidsStickerKind.CYBER_WOLF, 0.28f, 0.32f, KidsStickerSize.SMALL, KidsStickerMotion.PULSE)
                )
            ),
            KidsWatchFaceSpec.blankCanvas(light = false),
            KidsWatchFaceSpec.blankCanvas(light = true).copy(
                customName = "Gomesy61",
                stickers = listOf(
                    KidsPlacedSticker(20L, KidsStickerKind.STICKMAN_RED_CAP, 0.50f, 0.62f, KidsStickerSize.BIG, KidsStickerMotion.WIGGLE),
                    KidsPlacedSticker(21L, KidsStickerKind.STICKMAN_SKATER, 0.28f, 0.34f, KidsStickerSize.SMALL, KidsStickerMotion.ZOOM_ACROSS)
                )
            ),
            KidsWatchFaceSpec.stickManClassic("Gomesy61").copy(
                id = "stickman_roller",
                name = "Roller Hoodie StickMan",
                backdrop = KidsBackdrop.SKATE_PARK,
                stickManOutfit = StickManOutfit.HOODIE,
                stickManRide = StickManRide.ROLLER_BLADES,
                stickManCap = StickManCap.BLUE_CAP,
                stickers = listOf(
                    KidsPlacedSticker(30L, KidsStickerKind.STICKMAN_ROLLER_BLADES, 0.26f, 0.34f, KidsStickerSize.SMALL, KidsStickerMotion.ZOOM_ACROSS),
                    KidsPlacedSticker(31L, KidsStickerKind.STICKMAN_HOVERBOARD, 0.74f, 0.34f, KidsStickerSize.SMALL, KidsStickerMotion.BOUNCE)
                )
            ),
            KidsWatchFaceSpec.stickManClassic("Hero61").copy(
                id = "stickman_digital",
                name = "Neon Digital StickMan",
                backdrop = KidsBackdrop.NEON_DIGITAL,
                clockStyle = KidsClockStyle.BIG_DIGITAL,
                stickManOutfit = StickManOutfit.GAMER_JACKET,
                stickManRide = StickManRide.HOVERBOARD,
                stickManCap = StickManCap.BLACK_NEON
            ),
            KidsWatchFaceSpec.plasmaPreset(KidsBackdrop.PLASMA_BLUE, "Gomesy61"),
            KidsWatchFaceSpec.plasmaPreset(KidsBackdrop.PLASMA_RAINBOW, "Zapper").copy(
                id = "plasma_rainbow_stick",
                clockStyle = KidsClockStyle.HYBRID,
                stickManHeroEnabled = true,
                stickManOutfit = StickManOutfit.SUPERHERO,
                stickManRide = StickManRide.HOVERBOARD
            )
        )

        val sdkBuildTools = File("/opt/android-sdk/build-tools/35.0.0")
        val aapt2 = File(sdkBuildTools, "aapt2")
        val apksigner = File(sdkBuildTools, "apksigner")
        val zipalign = File(sdkBuildTools, "zipalign")

        for ((specIdx, spec) in specs.withIndex()) {
            val outApk = File(tempFolder.root, "${specIdx}_${spec.id}.apk")
            FileInputStream(templateFile).use { tpl ->
                KidsWatchFaceApkBuilder.buildAndSign(
                    templateStream = tpl,
                    spec = spec,
                    assets = assets,
                    signingIdentity = identity,
                    workDir = tempFolder.newFolder("work_${specIdx}_${spec.id}"),
                    outputSignedApk = outApk
                )
            }

            assertTrue(outApk.exists() && outApk.length() > 1024)
            val meta = ApkInspector.inspectZipOnly(outApk, spec.name)
            assertTrue("ApkInspector failed: ${meta.validationError}", meta.isValidApk)
            assertTrue("Must be detected as WFF watch face", meta.isWatchFaceFormat)

            val report = WffValidator.validateApk(outApk)
            assertTrue("WffValidator issues=${report.issues}", report.isCleanWff)

            ZipFile(outApk).use { zf ->
                assertEquals(java.util.zip.ZipEntry.STORED, zf.getEntry("resources.arsc").method)
                val xml = zf.getInputStream(zf.getEntry("res/raw/watchface.xml")).bufferedReader().readText()
                assertTrue(xml.contains("<WatchFace width=\"450\" height=\"450\" clipShape=\"CIRCLE\">"))
                if (spec.stickManHeroEnabled) {
                    assertTrue("Center StickMan requires dial_overlay in XML", xml.contains("resource=\"dial_overlay\""))
                }
                if (spec.backdrop.isPlasma || spec.touchLightningEnabled) {
                    assertTrue("Touch lightning requires PartAnimatedImage TAP zones", xml.contains("play=\"TAP\""))
                    assertTrue("Touch lightning requires bolt_d1 frames", xml.contains("resource=\"bolt_d1\""))
                }
                if (spec.backdrop.isPlasma) {
                    assertTrue("Plasma backdrop requires plasma_ambient tendrils", xml.contains("resource=\"plasma_ambient\""))
                }
                if (spec.customName.isNotBlank()) {
                    assertTrue("Custom name should appear in XML", xml.contains(spec.customName))
                }
            }

            if (aapt2.exists()) {
                val (code, out) = runTool(aapt2.absolutePath, "dump", "badging", outApk.absolutePath)
                assertEquals("aapt2 failed:\n$out", 0, code)
                assertTrue(out.contains("package: name='${spec.packageName}'"))
                assertTrue(out.contains("application-label:'${spec.name}'"))
            }
            if (apksigner.exists()) {
                val (code, out) = runTool(apksigner.absolutePath, "verify", "--verbose", "--min-sdk-version", "26", outApk.absolutePath)
                assertEquals("apksigner failed:\n$out", 0, code)
                assertTrue(out.contains("Verified using v2 scheme (APK Signature Scheme v2): true"))
                assertTrue(out.contains("Verified using v3 scheme (APK Signature Scheme v3): true"))
            }
            if (zipalign.exists()) {
                val (code, out) = runTool(zipalign.absolutePath, "-c", "-v", "4", outApk.absolutePath)
                assertEquals("zipalign failed:\n$out", 0, code)
            }
        }
    }

    @Test
    fun toyboxStoreSerializesAndRestoresAllStickersAndSettings() {
        val original = KidsWatchFaceSpec.plasmaPreset(KidsBackdrop.PLASMA_PURPLE, "Gomesy61").copy(
            nameSize = KidsTextSize.XL,
            nameColorHex = "#1D4ED8",
            nameXRatio = 0.42f,
            nameYRatio = 0.78f,
            stickManHeroEnabled = true,
            stickManOutfit = StickManOutfit.SUPERHERO,
            stickManRide = StickManRide.ROLLER_BLADES,
            stickManCap = StickManCap.BLACK_NEON,
            touchLightningEnabled = true,
            lightningColorHex = "#C084FC",
            stickers = listOf(
                KidsPlacedSticker(99L, KidsStickerKind.STICKMAN_SCOOTER, 0.25f, 0.35f, KidsStickerSize.SMALL, KidsStickerMotion.ZOOM_ACROSS)
            )
        )
        val raw = KidsToyboxStore.serialize(listOf(original))
        val restored = KidsToyboxStore.deserialize(raw)
        assertEquals(1, restored.size)
        val r = restored.first()
        assertEquals(original.name, r.name)
        assertEquals(original.customName, r.customName)
        assertEquals(original.nameSize, r.nameSize)
        assertEquals(true, r.stickManHeroEnabled)
        assertEquals(StickManOutfit.SUPERHERO, r.stickManOutfit)
        assertEquals(StickManRide.ROLLER_BLADES, r.stickManRide)
        assertEquals(StickManCap.BLACK_NEON, r.stickManCap)
        assertEquals(true, r.touchLightningEnabled)
        assertEquals("#C084FC", r.lightningColorHex)
        assertEquals(KidsBackdrop.PLASMA_PURPLE, r.backdrop)
        assertEquals(original.stickers.size, r.stickers.size)
        assertEquals(original.stickers.first().kind, r.stickers.first().kind)
    }
}
