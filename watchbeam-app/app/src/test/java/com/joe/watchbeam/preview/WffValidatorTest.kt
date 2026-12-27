package com.joe.watchbeam.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WffValidatorTest {

    @Test
    fun validWffWatchFacePassesWithZeroErrors() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <WatchFace width="450" height="450" clipShape="CIRCLE">
                <Scene backgroundColor="#FF000000">
                    <PartImage x="0" y="0" width="450" height="450">
                        <Image resource="bg_dial" />
                    </PartImage>
                    <ListConfiguration id="theme">
                        <ListOption id="gold">
                            <Group x="0" y="0" width="450" height="450">
                                <PartImage x="0" y="0" width="450" height="450">
                                    <Image resource="hand_hour" />
                                </PartImage>
                            </Group>
                        </ListOption>
                    </ListConfiguration>
                    <ComplicationSlot x="0" y="0" width="100" height="100" slotId="1" supportedTypes="SMALL_IMAGE">
                        <Complication type="SMALL_IMAGE">
                            <PartImage x="0" y="0" width="100" height="100">
                                <Image resource="[COMPLICATION.SMALL_IMAGE]" />
                            </PartImage>
                        </Complication>
                    </ComplicationSlot>
                </Scene>
            </WatchFace>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val report = WffValidator.validateXmlBytes(xml, setOf("bg_dial", "hand_hour"))
        assertTrue(report.isCleanWff)
        assertEquals(0, report.errorCount)
        assertEquals(0, report.warningCount)
        assertEquals(450, report.width)
        assertEquals(2, report.drawableCount)
    }

    @Test
    fun detectsListOptionAndBooleanOptionWithMultipleChildren() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <WatchFace width="450" height="450">
                <Scene backgroundColor="#FF000000">
                    <ListConfiguration id="dialStyle">
                        <ListOption id="classic">
                            <PartImage x="0" y="0" width="450" height="450"><Image resource="bg" /></PartImage>
                            <PartImage x="0" y="0" width="450" height="450"><Image resource="ticks" /></PartImage>
                        </ListOption>
                    </ListConfiguration>
                    <BooleanConfiguration id="showTicks">
                        <BooleanOption id="TRUE">
                            <PartImage x="0" y="0" width="450" height="450"><Image resource="bg" /></PartImage>
                            <PartImage x="0" y="0" width="450" height="450"><Image resource="ticks" /></PartImage>
                        </BooleanOption>
                    </BooleanConfiguration>
                </Scene>
            </WatchFace>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val report = WffValidator.validateXmlBytes(xml, setOf("bg", "ticks"))
        assertFalse(report.isCleanWff)
        assertEquals(2, report.errorCount)
        assertTrue(report.issues.any { it.message.contains("<ListOption id=\"classic\">") })
        assertTrue(report.issues.any { it.message.contains("<BooleanOption id=\"TRUE\">") })
    }

    @Test
    fun detectsMissingDrawableResource() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <WatchFace width="450" height="450">
                <Scene>
                    <PartImage x="0" y="0" width="450" height="450">
                        <Image resource="missing_hand" />
                    </PartImage>
                </Scene>
            </WatchFace>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val report = WffValidator.validateXmlBytes(xml, setOf("bg_dial"))
        assertEquals(1, report.errorCount)
        assertTrue(report.issues.first().message.contains("missing_hand"))
    }

    @Test
    fun flagsNonWffCompanionApkAsWarningNotError() {
        val tmp = File.createTempFile("companion_test", ".apk")
        try {
            ZipOutputStream(FileOutputStream(tmp)).use { zos ->
                zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zos.write(byteArrayOf(1, 2, 3, 4))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("classes.dex"))
                zos.write(byteArrayOf(5, 6, 7, 8))
                zos.closeEntry()
            }
            val report = WffValidator.validateApk(tmp)
            assertFalse(report.hasWatchFaceXml)
            assertTrue(report.hasDex)
            assertEquals(0, report.errorCount)
            assertEquals(1, report.warningCount)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun bundledSolarDigitalAssetValidatesCleanly() {
        val asset = File("src/main/assets/SolarDigital-Watch8-v1.0.1.apk")
        if (asset.exists()) {
            val report = WffValidator.validateApk(asset)
            assertTrue("Expected bundled SolarDigital APK to be valid WFF v2, issues=${report.issues}", report.isCleanWff)
            assertFalse(report.hasDex)
            assertTrue(report.drawableCount > 0)
        }
    }
}
