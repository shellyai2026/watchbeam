package com.joe.watchbeam.studio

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
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipFile

/**
 * End-to-end verification of WatchBeam's on-phone Watch Face Builder APK compiler:
 *  - Generates real Digital, Analog, Hybrid, and all 5 Starter Template WFF v2 APKs using only
 *    WatchBeam's pure-Kotlin [BinaryResourcePatcher], [WffXmlGenerator], and [WatchFaceApkBuilder].
 *  - Verifies every generated APK using [WffValidator], real Android SDK `aapt2 dump badging`,
 *    `apksigner verify`, `zipalign -c -v 4`, and the official Wear OS WFF v2 XSD validator.
 */
class WatchFaceStudioEndToEndTest {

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
        val raw = byteArrayOf(0, 0, 0, 0, 0)
        val def = Deflater().apply { setInput(raw); finish() }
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
        val code = proc.waitFor()
        return code to output
    }

    private fun verifyCompiledSpecApk(
        templateFile: File,
        identity: AdbKeyManager.AdbIdentity,
        assets: WatchFaceApkBuilder.RenderedAssets,
        spec: WatchFaceSpec
    ) {
        val outApk = File(tempFolder.root, "${spec.id}.apk")
        FileInputStream(templateFile).use { tpl ->
            WatchFaceApkBuilder.buildAndSign(
                templateStream = tpl,
                spec = spec,
                assets = assets,
                signingIdentity = identity,
                workDir = tempFolder.newFolder("work_${spec.id}_${spec.versionCode}"),
                outputSignedApk = outApk
            )
        }

        assertTrue("Signed APK should exist for ${spec.name}", outApk.exists() && outApk.length() > 1024)

        // 1. Inspect with WatchBeam's own ApkInspector and WffValidator
        val meta = ApkInspector.inspectZipOnly(outApk, spec.name)
        assertTrue("ApkInspector must accept generated APK: ${meta.validationError}", meta.isValidApk)
        assertTrue("Generated APK must be detected as WFF watch face", meta.isWatchFaceFormat)

        val report = WffValidator.validateApk(outApk)
        assertTrue(
            "WffValidator must pass cleanly for ${spec.name}, issues=${report.issues}",
            report.isCleanWff
        )

        // 2. Verify resources.arsc is uncompressed (STORED) and validate watchface.xml against official WFF v2 XSD 1.1
        val wffXsd = File("/home/antigravity/.gemini/jetski/brain/v1/default/jetski_remote_agents_3p_devbox/14a28643-db34-47e0-88ce-a7e0e335f7c3/scratch/wff-spec/third_party/wff/specification/documents/2/watchface.xsd")
        ZipFile(outApk).use { zf ->
            val arsc = zf.getEntry("resources.arsc")
            assertEquals(java.util.zip.ZipEntry.STORED, arsc.method)
            val xml = zf.getInputStream(zf.getEntry("res/raw/watchface.xml")).bufferedReader().readText()
            assertTrue(xml.contains("<WatchFace width=\"450\" height=\"450\" clipShape=\"CIRCLE\">"))
            if (wffXsd.exists()) {
                val xmlTmp = File(tempFolder.root, "${spec.id}_watchface.xml").apply { writeText(xml) }
                validateWithWffXsd11(wffXsd, xmlTmp, spec.name)
            }
        }

        // 3. Verify with real Google Android SDK tools when present on build host
        val sdkBuildTools = File("/opt/android-sdk/build-tools/35.0.0")
        val aapt2 = File(sdkBuildTools, "aapt2")
        val apksigner = File(sdkBuildTools, "apksigner")
        val zipalign = File(sdkBuildTools, "zipalign")

        if (aapt2.exists()) {
            val (code, out) = runTool(aapt2.absolutePath, "dump", "badging", outApk.absolutePath)
            assertEquals("aapt2 dump badging failed for ${spec.name}:\n$out", 0, code)
            assertTrue("Expected package ${spec.packageName} in:\n$out", out.contains("package: name='${spec.packageName}'"))
            assertTrue("Expected versionCode='${spec.versionCode}' in:\n$out", out.contains("versionCode='${spec.versionCode}'"))
            assertTrue("Expected application-label:'${spec.name}' in:\n$out", out.contains("application-label:'${spec.name}'"))
            assertTrue("Expected WFF version 2 property in:\n$out", out.contains("com.google.wear.watchface.format.version' value='2'"))
        }

        if (apksigner.exists()) {
            val (code, out) = runTool(apksigner.absolutePath, "verify", "--verbose", "--min-sdk-version", "26", outApk.absolutePath)
            assertEquals("apksigner verify failed for ${spec.name}:\n$out", 0, code)
            assertTrue("Expected v2 verified:\n$out", out.contains("Verified using v2 scheme (APK Signature Scheme v2): true"))
            assertTrue("Expected v3 verified:\n$out", out.contains("Verified using v3 scheme (APK Signature Scheme v3): true"))
        }

        if (zipalign.exists()) {
            val (code, out) = runTool(zipalign.absolutePath, "-c", "-v", "4", outApk.absolutePath)
            assertEquals("zipalign -c -v 4 failed for ${spec.name}:\n$out", 0, code)
        }
    }

    @Test
    fun buildsValidSignedAlignedWffV2ApksForDigitalAnalogHybridAndAllTemplates() {
        val templateFile = File("src/main/assets/wff_studio_template.apk")
        assertTrue("Template APK must exist at ${templateFile.absolutePath}", templateFile.exists())

        val keyManager = AdbKeyManager(tempFolder.newFolder("signing_key"))
        val identity = keyManager.getOrCreateIdentity("WatchBeamStudioTest")
        val png = minimalPng()
        val assets = WatchFaceApkBuilder.RenderedAssets(
            previewPng = png,
            customBgPng = png,
            dialOverlayPng = png,
            handHourPng = png,
            handMinutePng = png,
            handSecondPng = png
        )

        val specs = listOf(
            WatchFaceSpec(
                id = WatchFaceSpec.idFromName("Joe Midnight"),
                name = "Joe Midnight",
                versionCode = 1,
                clockStyle = ClockStyle.DIGITAL,
                use24Hour = true,
                showSeconds = true,
                dialStyle = DialStyle.CLASSIC_TICKS,
                accentColorHex = "#38BDF8",
                timeColorHex = "#FFFFFF",
                showDate = true,
                showBatteryArc = true,
                showSteps = true,
                showHeartRate = true,
                showComplications = true
            ),
            WatchFaceSpec(
                id = WatchFaceSpec.idFromName("Ocean Chrono 2026"),
                name = "Ocean Chrono 2026",
                versionCode = 3,
                clockStyle = ClockStyle.ANALOG,
                showSeconds = true,
                sweepSeconds = true,
                dialStyle = DialStyle.CARDINAL_NUMERALS,
                accentColorHex = "#F59E0B",
                timeColorHex = "#FDE68A",
                showDate = true,
                showBatteryArc = true,
                showSteps = false,
                showHeartRate = true,
                showComplications = true
            ),
            WatchFaceSpec(
                id = WatchFaceSpec.idFromName("Solar Hybrid Ultra"),
                name = "Solar Hybrid Ultra",
                versionCode = 5,
                clockStyle = ClockStyle.HYBRID,
                use24Hour = false,
                showSeconds = true,
                sweepSeconds = false,
                dialStyle = DialStyle.SPORT_CHRONO,
                accentColorHex = "#22C55E",
                timeColorHex = "#FFFFFF",
                showDate = true,
                showBatteryArc = true,
                showSteps = true,
                showHeartRate = false,
                showComplications = false
            )
        ) + WatchFaceSpec.STARTER_TEMPLATES.map { it.second } + WatchFaceSpec.ROBOT_PRESETS.map { it.second }

        for (spec in specs) {
            verifyCompiledSpecApk(templateFile, identity, assets, spec)
        }
    }

    @Test
    fun draftStore_roundTripsAllStudioSpecFieldsAndLegacyV1DraftsCleanly() {
        val spec = WatchFaceSpec(
            id = "joemid01",
            name = "Joe | Night \\ Pro",
            versionCode = 4,
            clockStyle = ClockStyle.HYBRID,
            use24Hour = true,
            showSeconds = true,
            sweepSeconds = false,
            backdropStyle = BackdropStyle.CUSTOM_PHOTO,
            customPhotoPath = "/data/user/0/com.joe.watchbeam/files/photo.img",
            bgDimPercent = 45,
            dialStyle = DialStyle.COMPASS_BEZEL,
            accentColorHex = "#38BDF8",
            timeColorHex = "#FDE68A",
            showDate = true,
            showBatteryArc = true,
            showSteps = true,
            showHeartRate = true,
            showComplications = true,
            clockFontStyle = ClockFontStyle.TACTICAL_MONO,
            handStyle = HandStyle.DIVER_LUMINOUS,
            outerRingMode = OuterRingMode.DUAL_SPLIT,
            dateFormatStyle = DateFormatStyle.SHORT_NUMERIC,
            showWeather = true,
            showDistanceKm = true,
            showBatteryText = true,
            customSignature = "JOE | PRO",
            leftComplication = ComplicationPreset.TERRANAV_COMPASS,
            rightComplication = ComplicationPreset.TERRANAV_GPS,
            robotEnabled = true,
            robotHead = RobotHeadStyle.CYBER_NINJA,
            robotBody = RobotBodyStyle.JETPACK_AERO,
            robotArms = RobotArmStyle.LASER_BLADE,
            robotRightArm = RobotArmStyle.POWER_DRILL,
            robotEyes = RobotEyeStyle.LASER_CROSS,
            robotHeadTop = RobotHeadTopStyle.CROWN_SPIKES,
            robotChestCore = RobotChestCoreStyle.TRI_CORE,
            robotBackGear = RobotBackGearStyle.SHOULDER_CANNONS,
            robotLegs = RobotLegStyle.SPIDER_WALKER,
            robotArmor = RobotArmorFinish.CRIMSON_PRIME,
            robotAnim = RobotAnimMode.GYRO_TILT
        )
        val raw = WatchFaceDraftStore.serialize(listOf(spec))
        val restored = WatchFaceDraftStore.deserialize(raw)
        assertEquals(1, restored.size)
        assertEquals(spec, restored.first())

        // Legacy v1 (18-column) draft must still load cleanly with sensible defaults
        val legacyLine = listOf(
            "legacy01", "Legacy Face", "2", "DIGITAL", "1", "1", "1",
            "DEEP_SPACE", "", "35", "CLASSIC_TICKS", "#F59E0B", "#FFFFFF",
            "1", "0", "1", "0", "1"
        ).joinToString("|")
        val legacyRestored = WatchFaceDraftStore.deserialize(legacyLine)
        assertEquals(1, legacyRestored.size)
        assertEquals("Legacy Face", legacyRestored.first().name)
        assertEquals(OuterRingMode.NONE, legacyRestored.first().outerRingMode)
        assertEquals(ClockFontStyle.BOLD_MODERN, legacyRestored.first().clockFontStyle)
    }

    @Test
    fun loadsEditsRebuildsAndResignsRealSolarDigitalApkCleanly() {
        val solarApk = File("src/main/assets/SolarDigital-Watch8-v1.0.1.apk")
        assertTrue("Bundled SolarDigital APK must exist", solarApk.exists())

        val project = WffApkEditor.loadApk(context = null, apkFile = solarApk, fallbackName = "Solar Digital")
        assertEquals("com.joe.watchface.solardigital", project.originalPackageName)
        assertEquals(2, project.originalVersionCode)
        assertTrue(project.isWatchFaceFormat)
        assertTrue("Expected >= 10 drawables in SolarDigital", project.drawableEntries.size >= 10)
        assertTrue("Expected watchface.xml text", project.watchFaceXml?.contains("orbit_saturn") == true)

        // Test Visual Studio inference too
        val inferred = WffApkEditor.inferStudioSpec(project, tempFolder.newFolder("inferred_photos"))
        assertEquals(ClockStyle.DIGITAL, inferred.clockStyle)
        assertTrue(inferred.showDate)
        assertTrue(inferred.showComplications)
        assertTrue("Should extract background image", inferred.customPhotoPath != null && File(inferred.customPhotoPath!!).exists())

        // Test Direct APK Edit: rename, change package ID, tweak watchface.xml, replace solar_bg.png
        val editedXml = project.watchFaceXml!!.replace("#38BDF8", "#22C55E")
        val replacementPng = minimalPng()
        val keyManager = AdbKeyManager(tempFolder.newFolder("edit_signing_key"))
        val identity = keyManager.getOrCreateIdentity("WatchBeamEditTest")
        val outApk = File(tempFolder.root, "SolarEdited.apk")

        WffApkEditor.rebuildAndSign(
            project = project,
            newPackageName = "com.joe.watchface.solaredited",
            newDisplayName = "Joe Solar Remix",
            newVersionCode = 3,
            editedWatchFaceXml = editedXml,
            replacedDrawables = mapOf("res/drawable-nodpi-v4/solar_bg.png" to replacementPng),
            signingIdentity = identity,
            workDir = tempFolder.newFolder("edit_work"),
            outputSignedApk = outApk
        )

        assertTrue(outApk.exists() && outApk.length() > 10_000)

        // Verify edited XML + replaced drawable + valid WFF v2 XSD 1.1
        val wffXsd = File("/home/antigravity/.gemini/jetski/brain/v1/default/jetski_remote_agents_3p_devbox/14a28643-db34-47e0-88ce-a7e0e335f7c3/scratch/wff-spec/third_party/wff/specification/documents/2/watchface.xsd")
        ZipFile(outApk).use { zf ->
            val xml = zf.getInputStream(zf.getEntry("res/raw/watchface.xml")).bufferedReader().readText()
            assertTrue("Edited accent color should be persisted", xml.contains("#22C55E"))
            assertTrue("Original Saturn orbit animation should be preserved", xml.contains("orbit_saturn"))
            val bgBytes = zf.getInputStream(zf.getEntry("res/drawable-nodpi-v4/solar_bg.png")).readBytes()
            assertEquals(replacementPng.size, bgBytes.size)
            if (wffXsd.exists()) {
                val xmlTmp = File(tempFolder.root, "edited_solar_watchface.xml").apply { writeText(xml) }
                validateWithWffXsd11(wffXsd, xmlTmp, "SolarEdited")
            }
        }

        // Verify with Google Android SDK tools
        val sdkBuildTools = File("/opt/android-sdk/build-tools/35.0.0")
        val aapt2 = File(sdkBuildTools, "aapt2")
        val apksigner = File(sdkBuildTools, "apksigner")
        val zipalign = File(sdkBuildTools, "zipalign")

        if (aapt2.exists()) {
            val (code, out) = runTool(aapt2.absolutePath, "dump", "badging", outApk.absolutePath)
            assertEquals("aapt2 failed on edited Solar APK:\n$out", 0, code)
            assertTrue("Expected new package:\n$out", out.contains("package: name='com.joe.watchface.solaredited'"))
            assertTrue("Expected versionCode='3':\n$out", out.contains("versionCode='3'"))
            assertTrue("Expected new label:\n$out", out.contains("application-label:'Joe Solar Remix'"))
        }
        if (apksigner.exists()) {
            val (code, out) = runTool(apksigner.absolutePath, "verify", "--verbose", "--min-sdk-version", "26", outApk.absolutePath)
            assertEquals("apksigner verify failed on edited Solar APK:\n$out", 0, code)
            assertTrue(out.contains("Verified using v2 scheme (APK Signature Scheme v2): true"))
            assertTrue(out.contains("Verified using v3 scheme (APK Signature Scheme v3): true"))
        }
        if (zipalign.exists()) {
            val (code, out) = runTool(zipalign.absolutePath, "-c", "-v", "4", outApk.absolutePath)
            assertEquals("zipalign failed on edited Solar APK:\n$out", 0, code)
        }

        // Verify malformed XML is rejected cleanly before repacking
        assertTrue(WffApkEditor.validateXmlWellFormed("<WatchFace><unclosed>").isFailure)
    }

    @Test
    fun customTextOverlayStampsClampsTo12CharsAndWorksOnRobotFaces() {
        val solarApk = File("src/main/assets/SolarDigital-Watch8-v1.0.1.apk")
        val project = WffApkEditor.loadApk(context = null, apkFile = solarApk, fallbackName = "Solar Digital")
        val baseXml = requireNotNull(project.watchFaceXml)

        // 1. Stamp "Gomesy61" onto Solar Digital watchface.xml — borderless text-only by default!
        val stamped = WffApkEditor.upsertCustomTextOverlay(
            baseXml,
            WffApkEditor.CustomTextStamp(
                text = "Gomesy61",
                position = WffApkEditor.TextStampPosition.BOTTOM,
                colorHex = "#38BDF8"
            )
        )
        assertTrue(WffApkEditor.validateXmlWellFormed(stamped).isSuccess)
        assertTrue(stamped.contains("Gomesy61"))
        assertTrue(stamped.contains("watchbeam_custom_text"))
        val stampedBlock = stamped.substringAfter("WATCHBEAM_CUSTOM_TEXT_START").substringBefore("WATCHBEAM_CUSTOM_TEXT_END")
        assertTrue("Default custom text should be borderless (no PartDraw/Stroke)", !stampedBlock.contains("<PartDraw") && !stampedBlock.contains("<Stroke"))

        val extracted = WffApkEditor.extractCustomTextOverlay(stamped)
        assertEquals("Gomesy61", extracted?.text)
        assertEquals(WffApkEditor.TextStampPosition.BOTTOM, extracted?.position)
        assertEquals("#38BDF8", extracted?.colorHex)
        assertEquals(false, extracted?.showPill)

        // 2. Idempotent update + 12-char clamp + XML escaping + custom drag coords + XL font size
        val updated = WffApkEditor.upsertCustomTextOverlay(
            stamped,
            WffApkEditor.CustomTextStamp(
                text = "Gomesy61&MoreChars",
                position = WffApkEditor.TextStampPosition.TOP,
                colorHex = "#FFFFFF",
                showPill = false,
                xRatio = 0.34f,
                yRatio = 0.62f,
                size = WffApkEditor.TextStampSize.XL
            )
        )
        assertTrue(WffApkEditor.validateXmlWellFormed(updated).isSuccess)
        assertEquals(1, Regex("watchbeam_custom_text").findAll(updated).count())
        val updatedExtracted = WffApkEditor.extractCustomTextOverlay(updated)
        assertEquals("Gomesy61&Mor", updatedExtracted?.text)
        assertEquals(false, updatedExtracted?.showPill)
        assertEquals(WffApkEditor.TextStampSize.XL, updatedExtracted?.size)
        assertEquals(0.34f, updatedExtracted?.xRatio ?: 0f, 0.005f)
        assertEquals(0.62f, updatedExtracted?.yRatio ?: 0f, 0.005f)
        assertTrue(updated.contains("size=\"30\""))

        // 2b. Verify copy package name generator produces valid unique Android package IDs
        val copyPkg = WffApkEditor.makeCopyPackageName("com.joe.watchface.solardigital", "Gomesy61!")
        assertTrue("Copy package must differ from original", copyPkg != "com.joe.watchface.solardigital")
        assertTrue(
            "Copy package must match Android package rules: $copyPkg",
            Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$").matches(copyPkg)
        )
        assertTrue("Copy package should contain slug: $copyPkg", copyPkg.contains("gomesy61"))
        val copyPkgSame = WffApkEditor.makeCopyPackageName("com.joe.watchface.copy", "")
        assertTrue("Copy package must still differ if already named copy", copyPkgSame != "com.joe.watchface.copy")

        // 3. Clearing text removes the overlay cleanly
        val cleared = WffApkEditor.upsertCustomTextOverlay(
            updated,
            WffApkEditor.CustomTextStamp(text = "   ")
        )
        assertTrue(WffApkEditor.validateXmlWellFormed(cleared).isSuccess)
        assertTrue(!cleared.contains("watchbeam_custom_text"))
        assertEquals(null, WffApkEditor.extractCustomTextOverlay(cleared))

        // 4. Robot watch faces now also render customSignature (up to 12 chars)
        val robotXml = WffXmlGenerator.generate(
            WatchFaceSpec.ROBOT_PRESETS.first().second.copy(customSignature = "Gomesy61")
        )
        assertTrue(WffApkEditor.validateXmlWellFormed(robotXml).isSuccess)
        assertTrue(robotXml.contains("robot_custom_nameplate"))
        assertTrue(robotXml.contains("Gomesy61"))
    }

    private fun validateWithWffXsd11(xsdFile: File, xmlFile: File, label: String) {
        val (code, out) = runTool(
            "python3", "-c",
            "import sys, xmlschema; xmlschema.XMLSchema11(sys.argv[1]).validate(sys.argv[2])",
            xsdFile.absolutePath,
            xmlFile.absolutePath
        )
        assertEquals("Official WFF v2 XSD 1.1 validation failed for $label:\n$out", 0, code)
    }
}
