package com.joe.watchbeam.kids

import java.util.Locale

/**
 * Generates 100% official Wear OS 5/6 Watch Face Format (WFF v2 XSD 1.1) `watchface.xml`
 * for any [KidsWatchFaceSpec]. Every placed sticker maps to one of the 6 pre-indexed
 * template drawable slots (`part_head`, `part_body`, `part_arm_left`, `part_arm_right`,
 * `part_legs`, `part_fx`) with genuine smooth 60 FPS `<Transform>` animations!
 */
object KidsWffXmlGenerator {

    val STICKER_SLOT_RESOURCES = listOf(
        "part_head",
        "part_body",
        "part_arm_left",
        "part_arm_right",
        "part_legs",
        "part_fx"
    )

    val LIGHTNING_BOLT_RESOURCES = listOf(
        "bolt_d1", "bolt_d2", "bolt_d3",
        "bolt_c1", "bolt_c2", "bolt_c3",
        "bolt_o1", "bolt_o2", "bolt_o3"
    )

    fun generate(spec: KidsWatchFaceSpec): String {
        val timeArgb = toArgb(spec.timeColorHex, "#FFFFFFFF")
        val accentArgb = toArgb(spec.backdrop.accentHex, "#FF38BDF8")
        val subArgb = if (spec.backdrop.isLight) "#FF1E293B" else "#FFE2E8F0"
        val shadowArgb = if (spec.backdrop.isLight) "#55FFFFFF" else "#88000000"

        return buildString {
            appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
            appendLine("""<WatchFace width="450" height="450" clipShape="CIRCLE">""")
            appendLine("""    <Metadata key="CLOCK_TYPE" value="${if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL) "DIGITAL" else "ANALOG"}" />""")
            appendLine("""    <Metadata key="PREVIEW_TIME" value="10:10:00" />""")
            appendLine()
            appendLine("""    <Scene backgroundColor="#FF000000">""")

            // 1. Illustrated Scene / Plasma Orb / Photo Background
            appendLine("""        <PartImage x="0" y="0" width="450" height="450" alpha="255">""")
            appendLine("""            <Variant mode="AMBIENT" target="alpha" value="40" />""")
            appendLine("""            <Image resource="custom_bg" />""")
            appendLine("""        </PartImage>""")

            // 1b. Live 60 FPS Dual-Rotating Electric Plasma Tendrils (for all Plasma watch faces!)
            if (spec.backdrop.isPlasma) {
                appendLine("""        <Group name="plasma_spin_cw" x="0" y="0" width="450" height="450" pivotX="0.5" pivotY="0.5" alpha="235">""")
                appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
                appendLine("""            <Transform target="angle" value="[SECOND_MILLISECOND] * 0.012" />""")
                appendLine("""            <Transform target="scaleX" value="0.96 + abs(sin([SECOND_MILLISECOND] * 0.00314)) * 0.08" />""")
                appendLine("""            <Transform target="scaleY" value="0.96 + abs(sin([SECOND_MILLISECOND] * 0.00314)) * 0.08" />""")
                appendLine("""            <PartImage x="0" y="0" width="450" height="450" alpha="255">""")
                appendLine("""                <Image resource="plasma_ambient" />""")
                appendLine("""            </PartImage>""")
                appendLine("""        </Group>""")
                appendLine("""        <Group name="plasma_spin_ccw" x="0" y="0" width="450" height="450" pivotX="0.5" pivotY="0.5" alpha="185">""")
                appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
                appendLine("""            <Transform target="angle" value="180 - ([SECOND_MILLISECOND] * 0.018)" />""")
                appendLine("""            <PartImage x="0" y="0" width="450" height="450" alpha="255">""")
                appendLine("""                <Image resource="plasma_ambient" />""")
                appendLine("""            </PartImage>""")
                appendLine("""        </Group>""")
            }

            // 2. Dial Numbers / Ring / Center Hero StickMan Overlay
            if (spec.clockStyle != KidsClockStyle.BIG_DIGITAL || spec.stickManHeroEnabled) {
                appendLine("""        <PartImage x="0" y="0" width="450" height="450" alpha="255">""")
                appendLine("""            <Variant mode="AMBIENT" target="alpha" value="140" />""")
                appendLine("""            <Image resource="dial_overlay" />""")
                appendLine("""        </PartImage>""")
            }

            // 3. Automated Animated Stickers (up to 6 independent WFF v2 animated layers!)
            spec.stickers.take(KidsWatchFaceSpec.MAX_STICKERS).forEachIndexed { idx, sticker ->
                val resName = STICKER_SLOT_RESOURCES[idx]
                appendAnimatedSticker(this, idx, resName, sticker)
            }

            // 4–6. Date, Clock & Telemetry Badges
            if (spec.clockStyle == KidsClockStyle.STICKMAN_ANALOG) {
                if (spec.showDate) {
                    val dateColor = if (spec.backdrop.isLight) "#FFDC2626" else "#FFFDE047"
                    appendLine("""        <PartText x="150" y="55" width="150" height="22" alpha="255">""")
                    appendLine("""            <Variant mode="AMBIENT" target="alpha" value="150" />""")
                    appendLine("""            <Text align="CENTER" ellipsis="TRUE">""")
                    appendLine("""                <Font family="SYNC_TO_DEVICE" size="14" weight="BOLD" color="$dateColor">""")
                    appendLine("""                    <Template>%s %s %s""")
                    appendLine("""                        <Parameter expression="[DAY_OF_WEEK_S]" />""")
                    appendLine("""                        <Parameter expression="[MONTH_S]" />""")
                    appendLine("""                        <Parameter expression="[DAY]" />""")
                    appendLine("""                    </Template>""")
                    appendLine("""                </Font>""")
                    appendLine("""            </Text>""")
                    appendLine("""        </PartText>""")
                }
                if (spec.showSteps) {
                    appendLine("""        <PartText x="56" y="218" width="80" height="22" alpha="255">""")
                    appendLine("""            <Variant mode="AMBIENT" target="alpha" value="130" />""")
                    appendLine("""            <Text align="CENTER" ellipsis="TRUE">""")
                    appendLine("""                <Font family="SYNC_TO_DEVICE" size="15" weight="BOLD" color="$subArgb">""")
                    appendLine("""                    <Template>%s""")
                    appendLine("""                        <Parameter expression="[STEP_COUNT]" />""")
                    appendLine("""                    </Template>""")
                    appendLine("""                </Font>""")
                    appendLine("""            </Text>""")
                    appendLine("""        </PartText>""")
                }
                if (spec.showBattery) {
                    val batCol = if (spec.backdrop.isLight) "#FF15803D" else "#FF4ADE80"
                    appendLine("""        <PartText x="314" y="218" width="80" height="22" alpha="255">""")
                    appendLine("""            <Variant mode="AMBIENT" target="alpha" value="130" />""")
                    appendLine("""            <Text align="CENTER" ellipsis="TRUE">""")
                    appendLine("""                <Font family="SYNC_TO_DEVICE" size="15" weight="BOLD" color="$batCol">""")
                    appendLine("""                    <Template>%s%%""")
                    appendLine("""                        <Parameter expression="[BATTERY_PERCENT]" />""")
                    appendLine("""                    </Template>""")
                    appendLine("""                </Font>""")
                    appendLine("""            </Text>""")
                    appendLine("""        </PartText>""")
                }
                // Bottom Digital Time Pill (WFF v2 XSD requires lowercase hh:mm; hourFormat controls 12/24h!)
                val hourFmt = if (spec.use24Hour) "24" else "12"
                appendLine("""        <DigitalClock x="164" y="356" width="122" height="30" alpha="255">""")
                appendLine("""            <Variant mode="AMBIENT" target="alpha" value="220" />""")
                appendLine("""            <TimeText x="0" y="0" width="122" height="30" format="hh:mm" hourFormat="$hourFmt" align="CENTER">""")
                appendLine("""                <Font family="SYNC_TO_DEVICE" size="23" weight="BOLD" color="$timeArgb" />""")
                appendLine("""            </TimeText>""")
                appendLine("""        </DigitalClock>""")
                // Analog Gloved Hands on top!
                appendAnalogHands(this)
            } else {
                if (spec.showDate) {
                    val dateY = if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL) 50 else 86
                    appendLine("""        <PartText x="110" y="$dateY" width="230" height="28" alpha="245">""")
                    appendLine("""            <Variant mode="AMBIENT" target="alpha" value="150" />""")
                    appendLine("""            <Text align="CENTER" ellipsis="TRUE">""")
                    appendLine("""                <Font family="SYNC_TO_DEVICE" size="18" weight="BOLD" color="$subArgb">""")
                    appendLine("""                    <Template>%s %s %s""")
                    appendLine("""                        <Parameter expression="[DAY_OF_WEEK_S]" />""")
                    appendLine("""                        <Parameter expression="[DAY]" />""")
                    appendLine("""                        <Parameter expression="[MONTH_S]" />""")
                    appendLine("""                    </Template>""")
                    appendLine("""                </Font>""")
                    appendLine("""            </Text>""")
                    appendLine("""        </PartText>""")
                }

                when (spec.clockStyle) {
                    KidsClockStyle.BIG_DIGITAL -> {
                        val digitalY = if (spec.stickManHeroEnabled) 66 else 86
                        appendDigitalClock(this, spec.use24Hour, timeArgb, shadowArgb, y = digitalY, fontSize = 72)
                    }
                    KidsClockStyle.HYBRID -> {
                        appendDigitalClock(this, spec.use24Hour, timeArgb, shadowArgb, y = 122, fontSize = 46)
                        appendAnalogHands(this)
                    }
                    KidsClockStyle.KIDS_ANALOG, KidsClockStyle.FUN_ARMS -> {
                        appendAnalogHands(this)
                    }
                    KidsClockStyle.STICKMAN_ANALOG -> Unit
                }

                if (spec.showSteps) {
                    val stepsX = if (spec.showBattery) 72 else 145
                    appendLine("""        <PartText x="$stepsX" y="348" width="145" height="26" alpha="245">""")
                    appendLine("""            <Variant mode="AMBIENT" target="alpha" value="130" />""")
                    appendLine("""            <Text align="CENTER" ellipsis="TRUE">""")
                    appendLine("""                <Font family="SYNC_TO_DEVICE" size="16" weight="BOLD" color="$subArgb">""")
                    appendLine("""                    <Template>%s STEPS""")
                    appendLine("""                        <Parameter expression="[STEP_COUNT]" />""")
                    appendLine("""                    </Template>""")
                    appendLine("""                </Font>""")
                    appendLine("""            </Text>""")
                    appendLine("""        </PartText>""")
                }

                if (spec.showBattery) {
                    val batX = if (spec.showSteps) 233 else 152
                    appendLine("""        <PartText x="$batX" y="348" width="145" height="26" alpha="245">""")
                    appendLine("""            <Variant mode="AMBIENT" target="alpha" value="130" />""")
                    appendLine("""            <Text align="CENTER" ellipsis="TRUE">""")
                    appendLine("""                <Font family="SYNC_TO_DEVICE" size="16" weight="BOLD" color="$accentArgb">""")
                    appendLine("""                    <Template>BAT %s%%""")
                    appendLine("""                        <Parameter expression="[BATTERY_PERCENT]" />""")
                    appendLine("""                    </Template>""")
                    appendLine("""                </Font>""")
                    appendLine("""            </Text>""")
                    appendLine("""        </PartText>""")
                }
            }

            // 7. Borderless Custom Kid Name Stamp (up to 12 chars, draggable anywhere!)
            val cleanName = escapeXml(spec.customName.trim().take(KidsWatchFaceSpec.MAX_NAME_LENGTH))
            if (cleanName.isNotEmpty()) {
                val boxW = spec.nameSize.boxW
                val boxH = spec.nameSize.boxH
                val minX = 12
                val maxX = (450 - boxW - minX).coerceAtLeast(minX)
                val minY = 14
                val maxY = (450 - boxH - minY).coerceAtLeast(minY)
                val tx = ((450f * spec.nameXRatio.coerceIn(0.18f, 0.82f)) - boxW / 2f).toInt().coerceIn(minX, maxX)
                val ty = ((450f * spec.nameYRatio.coerceIn(0.10f, 0.90f)) - boxH / 2f).toInt().coerceIn(minY, maxY)
                val nameArgb = toArgb(spec.nameColorHex, "#FF111827")

                appendLine("""        <PartText x="$tx" y="$ty" width="$boxW" height="$boxH" alpha="255">""")
                appendLine("""            <Variant mode="AMBIENT" target="alpha" value="160" />""")
                appendLine("""            <Text align="CENTER" ellipsis="TRUE">""")
                appendLine("""                <Font family="SYNC_TO_DEVICE" size="${spec.nameSize.fontSize}" weight="BOLD" color="$nameArgb">$cleanName</Font>""")
                appendLine("""            </Text>""")
                appendLine("""        </PartText>""")
            }

            // 8. 9-Zone Interactive Touch-Anywhere Plasma Lightning (native Wear OS WFF v2 TAP!)
            if (spec.touchLightningEnabled || spec.backdrop.isPlasma) {
                appendTouchLightningZones(this)
            }

            appendLine("""    </Scene>""")
            appendLine("""</WatchFace>""")
        }
    }

    private fun appendTouchLightningZones(sb: StringBuilder) {
        fun addZone(name: String, x: Int, y: Int, w: Int, h: Int, angle: Int, f1: String, f2: String, f3: String) {
            sb.appendLine("""        <PartAnimatedImage name="$name" x="$x" y="$y" width="$w" height="$h" pivotX="0.5" pivotY="0.5" angle="$angle" alpha="255">""")
            sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
            sb.appendLine("""            <AnimationController play="TAP" beforePlaying="HIDE" afterPlaying="HIDE" repeat="FALSE" loopCount="1" />""")
            sb.appendLine("""            <SequenceImages frameRate="15" loopCount="1">""")
            sb.appendLine("""                <Image resource="$f1" />""")
            sb.appendLine("""                <Image resource="$f2" />""")
            sb.appendLine("""                <Image resource="$f3" />""")
            sb.appendLine("""                <Image resource="$f2" />""")
            sb.appendLine("""                <Image resource="$f1" />""")
            sb.appendLine("""                <Image resource="$f3" />""")
            sb.appendLine("""            </SequenceImages>""")
            sb.appendLine("""        </PartAnimatedImage>""")
        }

        // Layer 1: 4 full corner quadrants (225x225 each, meeting at exact watch center 225,225)
        addZone("bolt_nw", 0, 0, 225, 225, 0, "bolt_d1", "bolt_d2", "bolt_d3")
        addZone("bolt_ne", 225, 0, 225, 225, 90, "bolt_d1", "bolt_d2", "bolt_d3")
        addZone("bolt_se", 225, 225, 225, 225, 180, "bolt_d1", "bolt_d2", "bolt_d3")
        addZone("bolt_sw", 0, 225, 225, 225, 270, "bolt_d1", "bolt_d2", "bolt_d3")

        // Layer 2: 4 cardinal zones (N, E, S, W — touching exact watch center 225,225)
        addZone("bolt_n", 125, 25, 200, 200, 0, "bolt_c1", "bolt_c2", "bolt_c3")
        addZone("bolt_e", 225, 125, 200, 200, 90, "bolt_c1", "bolt_c2", "bolt_c3")
        addZone("bolt_s", 125, 225, 200, 200, 180, "bolt_c1", "bolt_c2", "bolt_c3")
        addZone("bolt_w", 25, 125, 200, 200, 270, "bolt_c1", "bolt_c2", "bolt_c3")

        // Layer 3: Center Plasma Core Starburst (160x160 centered at 225,225)
        addZone("bolt_center", 145, 145, 160, 160, 0, "bolt_o1", "bolt_o2", "bolt_o3")
    }

    private fun appendAnimatedSticker(
        sb: StringBuilder,
        idx: Int,
        resName: String,
        sticker: KidsPlacedSticker
    ) {
        val sz = sticker.size.px
        val cx = (450f * sticker.xRatio.coerceIn(0.12f, 0.88f)).toInt()
        val cy = (450f * sticker.yRatio.coerceIn(0.12f, 0.88f)).toInt()
        val x = (cx - sz / 2).coerceIn(4, 450 - sz - 4)
        val y = (cy - sz / 2).coerceIn(4, 450 - sz - 4)
        val phaseOffset = idx * 1.15

        when (sticker.motion) {
            KidsStickerMotion.ORBIT_RIM -> {
                // Smooth 60-second circular track around the watch edge!
                val startAngle = ((idx * 60) % 360)
                val orbitY = 24
                val orbitX = (225 - sz / 2).coerceIn(4, 450 - sz - 4)
                sb.appendLine("""        <Group name="kids_sticker_$idx" x="0" y="0" width="450" height="450" pivotX="0.5" pivotY="0.5" alpha="255">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="85" />""")
                sb.appendLine("""            <Transform target="angle" value="$startAngle + ([SECOND_MILLISECOND] * 0.006)" />""")
                sb.appendLine("""            <PartImage x="$orbitX" y="$orbitY" width="$sz" height="$sz" alpha="255">""")
                sb.appendLine("""                <Image resource="$resName" />""")
                sb.appendLine("""            </PartImage>""")
                sb.appendLine("""        </Group>""")
            }
            KidsStickerMotion.BOUNCE -> {
                val ph = String.format(Locale.US, "%.2f", phaseOffset)
                sb.appendLine("""        <Group name="kids_sticker_$idx" x="$x" y="$y" width="$sz" height="$sz" pivotX="0.5" pivotY="0.5" alpha="255">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="95" />""")
                sb.appendLine("""            <Transform target="y" value="$y - abs(sin(([SECOND_MILLISECOND] * 0.006283) + $ph)) * 16" />""")
                sb.appendLine("""            <PartImage x="0" y="0" width="$sz" height="$sz" alpha="255">""")
                sb.appendLine("""                <Image resource="$resName" />""")
                sb.appendLine("""            </PartImage>""")
                sb.appendLine("""        </Group>""")
            }
            KidsStickerMotion.WIGGLE -> {
                val ph = String.format(Locale.US, "%.2f", phaseOffset)
                sb.appendLine("""        <Group name="kids_sticker_$idx" x="$x" y="$y" width="$sz" height="$sz" pivotX="0.5" pivotY="0.5" alpha="255">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="95" />""")
                sb.appendLine("""            <Transform target="angle" value="sin(([SECOND_MILLISECOND] * 0.012566) + $ph) * 14" />""")
                sb.appendLine("""            <PartImage x="0" y="0" width="$sz" height="$sz" alpha="255">""")
                sb.appendLine("""                <Image resource="$resName" />""")
                sb.appendLine("""            </PartImage>""")
                sb.appendLine("""        </Group>""")
            }
            KidsStickerMotion.ZOOM_ACROSS -> {
                val ph = String.format(Locale.US, "%.2f", phaseOffset)
                val travel = minOf(x - 16, 450 - (x + sz) - 16).coerceIn(28, 110)
                sb.appendLine("""        <Group name="kids_sticker_$idx" x="$x" y="$y" width="$sz" height="$sz" pivotX="0.5" pivotY="0.5" alpha="255">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="95" />""")
                sb.appendLine("""            <Transform target="x" value="$x + sin(([SECOND_MILLISECOND] * 0.002094) + $ph) * $travel" />""")
                sb.appendLine("""            <Transform target="y" value="$y - abs(sin(([SECOND_MILLISECOND] * 0.012566) + $ph)) * 5" />""")
                sb.appendLine("""            <PartImage x="0" y="0" width="$sz" height="$sz" alpha="255">""")
                sb.appendLine("""                <Image resource="$resName" />""")
                sb.appendLine("""            </PartImage>""")
                sb.appendLine("""        </Group>""")
            }
            KidsStickerMotion.SPIN -> {
                sb.appendLine("""        <Group name="kids_sticker_$idx" x="$x" y="$y" width="$sz" height="$sz" pivotX="0.5" pivotY="0.5" alpha="255">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="95" />""")
                sb.appendLine("""            <Transform target="angle" value="[SECOND_MILLISECOND] * 0.036" />""")
                sb.appendLine("""            <PartImage x="0" y="0" width="$sz" height="$sz" alpha="255">""")
                sb.appendLine("""                <Image resource="$resName" />""")
                sb.appendLine("""            </PartImage>""")
                sb.appendLine("""        </Group>""")
            }
            KidsStickerMotion.PULSE -> {
                val ph = String.format(Locale.US, "%.2f", phaseOffset)
                sb.appendLine("""        <Group name="kids_sticker_$idx" x="$x" y="$y" width="$sz" height="$sz" pivotX="0.5" pivotY="0.5" alpha="255">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="95" />""")
                sb.appendLine("""            <Transform target="scaleX" value="0.92 + abs(sin(([SECOND_MILLISECOND] * 0.006283) + $ph)) * 0.16" />""")
                sb.appendLine("""            <Transform target="scaleY" value="0.92 + abs(sin(([SECOND_MILLISECOND] * 0.006283) + $ph)) * 0.16" />""")
                sb.appendLine("""            <PartImage x="0" y="0" width="$sz" height="$sz" alpha="255">""")
                sb.appendLine("""                <Image resource="$resName" />""")
                sb.appendLine("""            </PartImage>""")
                sb.appendLine("""        </Group>""")
            }
            KidsStickerMotion.WRIST_TILT -> {
                sb.appendLine("""        <Group name="kids_sticker_$idx" x="$x" y="$y" width="$sz" height="$sz" pivotX="0.5" pivotY="0.5" alpha="255">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="95" />""")
                sb.appendLine("""            <Transform target="x" value="$x + clamp([ACCELEROMETER_ANGLE_X], -35, 35) * 0.8" />""")
                sb.appendLine("""            <Transform target="y" value="$y + clamp([ACCELEROMETER_ANGLE_Y], -35, 35) * 0.8" />""")
                sb.appendLine("""            <PartImage x="0" y="0" width="$sz" height="$sz" alpha="255">""")
                sb.appendLine("""                <Image resource="$resName" />""")
                sb.appendLine("""            </PartImage>""")
                sb.appendLine("""        </Group>""")
            }
            KidsStickerMotion.STILL -> {
                sb.appendLine("""        <PartImage x="$x" y="$y" width="$sz" height="$sz" alpha="255">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="95" />""")
                sb.appendLine("""            <Image resource="$resName" />""")
                sb.appendLine("""        </PartImage>""")
            }
        }
    }

    private fun appendDigitalClock(
        sb: StringBuilder,
        use24h: Boolean,
        timeArgb: String,
        shadowArgb: String,
        y: Int,
        fontSize: Int
    ) {
        val fmt = "hh:mm"
        val hourFmt = if (use24h) "24" else "12"
        val h = (fontSize * 1.25f).toInt()
        // Subtle offset shadow for crisp readability over colourful kids scenes
        sb.appendLine("""        <DigitalClock x="42" y="${y + 2}" width="370" height="$h" alpha="160">""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
        sb.appendLine("""            <TimeText x="0" y="0" width="370" height="$h" format="$fmt" hourFormat="$hourFmt" align="CENTER">""")
        sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="$fontSize" weight="BOLD" color="$shadowArgb" />""")
        sb.appendLine("""            </TimeText>""")
        sb.appendLine("""        </DigitalClock>""")
        sb.appendLine("""        <DigitalClock x="40" y="$y" width="370" height="$h" alpha="255">""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="220" />""")
        sb.appendLine("""            <TimeText x="0" y="0" width="370" height="$h" format="$fmt" hourFormat="$hourFmt" align="CENTER">""")
        sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="$fontSize" weight="BOLD" color="$timeArgb" />""")
        sb.appendLine("""            </TimeText>""")
        sb.appendLine("""        </DigitalClock>""")
    }

    private fun appendAnalogHands(sb: StringBuilder) {
        sb.appendLine("""        <AnalogClock x="0" y="0" width="450" height="450" alpha="255">""")
        sb.appendLine("""            <HourHand resource="hand_hour" x="200" y="65" width="50" height="190" pivotX="0.5" pivotY="0.842" />""")
        sb.appendLine("""            <MinuteHand resource="hand_minute" x="200" y="30" width="50" height="225" pivotX="0.5" pivotY="0.867" />""")
        sb.appendLine("""            <SecondHand resource="hand_second" x="210" y="25" width="30" height="235" pivotX="0.5" pivotY="0.851">""")
        sb.appendLine("""                <Variant mode="AMBIENT" target="alpha" value="0" />""")
        sb.appendLine("""                <Sweep frequency="15" />""")
        sb.appendLine("""            </SecondHand>""")
        sb.appendLine("""        </AnalogClock>""")
    }

    private fun toArgb(hex: String, fallback: String): String {
        val clean = hex.trim().removePrefix("#")
        return when (clean.length) {
            6 -> "#FF${clean.uppercase(Locale.US)}"
            8 -> "#${clean.uppercase(Locale.US)}"
            else -> fallback
        }
    }

    private fun escapeXml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
