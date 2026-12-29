package com.joe.watchbeam.studio

import java.util.Locale

/**
 * Generates Watch Face Format (WFF v2, XSD 1.1 compliant) `res/raw/watchface.xml`
 * directly from a [WatchFaceSpec] with full component builder support for Wear OS 5/6
 * (Samsung Galaxy Watch8).
 */
object WffXmlGenerator {

    fun generate(spec: WatchFaceSpec): String {
        val accentArgb = toArgbHex(spec.accentColorHex, "#FFF59E0B")
        val timeArgb = toArgbHex(spec.timeColorHex, "#FFFFFFFF")
        val clockType = if (spec.clockStyle == ClockStyle.ANALOG) "ANALOG" else "DIGITAL"
        val hourFormat = if (spec.use24Hour) "24" else "12"
        val timeFormat = "hh:mm"
        val ringMode = spec.effectiveOuterRing

        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<WatchFace width="450" height="450" clipShape="CIRCLE">""")
            appendLine("""    <Metadata key="CLOCK_TYPE" value="$clockType" />""")
            appendLine("""    <Metadata key="PREVIEW_TIME" value="10:08:32" />""")
            appendLine()

            // Allow on-watch accent theme switching right from Watch8's Customize menu!
            appendLine("""    <UserConfigurations>""")
            appendLine("""        <ColorConfiguration""")
            appendLine("""            id="themeColor"""")
            appendLine("""            defaultValue="custom"""")
            appendLine("""            displayName="theme_color_label"""")
            appendLine("""            screenReaderText="theme_color_label">""")
            appendLine("""            <ColorOption id="custom" displayName="theme_custom" colors="$accentArgb $timeArgb #64748B" />""")
            appendLine("""            <ColorOption id="gold" displayName="theme_gold" colors="#FFF59E0B #FFFDE68A #D97706" />""")
            appendLine("""            <ColorOption id="cyan" displayName="theme_cyan" colors="#FF38BDF8 #FFBAE6FD #0284C7" />""")
            appendLine("""            <ColorOption id="mint" displayName="theme_mint" colors="#FF22C55E #FFD9F99D #16A34A" />""")
            appendLine("""            <ColorOption id="crimson" displayName="theme_crimson" colors="#FFEF4444 #FFFECACA #DC2626" />""")
            appendLine("""        </ColorConfiguration>""")
            appendLine("""    </UserConfigurations>""")
            appendLine()

            appendLine("""    <Scene backgroundColor="#FF000000">""")

            // 1. Background image (custom photo or studio procedural backdrop; hidden in AOD to protect AMOLED)
            appendLine("""        <PartImage x="0" y="0" width="450" height="450" alpha="255">""")
            appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
            appendLine("""            <Image resource="custom_bg" />""")
            appendLine("""        </PartImage>""")

            // 2. Dial Overlay (ticks / dots / numerals / Roman / Compass / Diver bezel)
            if (spec.dialStyle != DialStyle.NONE) {
                appendLine("""        <PartImage x="0" y="0" width="450" height="450" alpha="235">""")
                appendLine("""            <Variant mode="AMBIENT" target="alpha" value="90" />""")
                appendLine("""            <Image resource="dial_overlay" />""")
                appendLine("""        </PartImage>""")
            }

            // 3. Outer Ring Gauge (Battery / Steps Goal / Dual Split / Accent Rim)
            appendOuterRing(this, ringMode)

            // 4. Modular Animated Robot Assembly (Head, Body, Left/Right Arms, Legs, Pulsing Glow FX)
            if (spec.robotEnabled) {
                appendRobotAssembly(this, spec.robotAnim)
            }

            // 5. Custom Text Signature / Nameplate (up to 12 chars, works on BOTH Robot & Classic watch faces!)
            val cleanSig = escapeXml(spec.customSignature.trim().take(WffApkEditor.MAX_CUSTOM_TEXT_LENGTH))
            if (cleanSig.isNotEmpty()) {
                if (spec.robotEnabled) {
                    val pillY = 308
                    appendLine("""        <Group name="robot_custom_nameplate" x="0" y="0" width="450" height="450" alpha="255">""")
                    appendLine("""            <Variant mode="AMBIENT" target="alpha" value="145" />""")
                    appendLine("""            <PartDraw x="135" y="$pillY" width="180" height="26" alpha="215">""")
                    appendLine("""                <Variant mode="AMBIENT" target="alpha" value="0" />""")
                    appendLine("""                <RoundRectangle x="1" y="1" width="178" height="24" cornerRadiusX="12" cornerRadiusY="12">""")
                    appendLine("""                    <Fill color="#CC080D18" />""")
                    appendLine("""                    <Stroke thickness="1.3" color="[CONFIGURATION.themeColor.0]" />""")
                    appendLine("""                </RoundRectangle>""")
                    appendLine("""            </PartDraw>""")
                    appendLine("""            <PartText x="141" y="${pillY + 2}" width="168" height="22" alpha="255">""")
                    appendLine("""                <Text align="CENTER" ellipsis="TRUE">""")
                    appendLine("""                    <Font family="SYNC_TO_DEVICE" size="15" weight="BOLD" color="#FFFFFFFF">$cleanSig</Font>""")
                    appendLine("""                </Text>""")
                    appendLine("""            </PartText>""")
                    appendLine("""        </Group>""")
                } else {
                    val sigY = if (spec.showDate) 60 else 80
                    appendLine("""        <PartText x="115" y="$sigY" width="220" height="24" alpha="235">""")
                    appendLine("""            <Variant mode="AMBIENT" target="alpha" value="120" />""")
                    appendLine("""            <Text align="CENTER" ellipsis="TRUE">""")
                    appendLine("""                <Font family="SYNC_TO_DEVICE" size="15" weight="BOLD" color="#FFE2E8F0">$cleanSig</Font>""")
                    appendLine("""            </Text>""")
                    appendLine("""        </PartText>""")
                }
            }

            // 6. Date Line
            if (spec.showDate) {
                val dateY = when {
                    spec.robotEnabled -> 26
                    spec.clockStyle == ClockStyle.DIGITAL -> 86
                    else -> 108
                }
                val dateFontSize = if (spec.robotEnabled) 15 else 20
                appendDateLine(this, dateY, spec.dateFormatStyle, dateFontSize)
            }

            // 7. Native Wear OS Weather Strip (WFF v2 [WEATHER.*])
            if (spec.showWeather && !spec.robotEnabled) {
                val wxY = if (spec.clockStyle == ClockStyle.DIGITAL) 116 else 136
                appendWeatherStrip(this, wxY)
            }

            // 8. Clock Layer (Digital / Analog / Hybrid — automatically positioned above Robot when Robot is enabled!)
            if (spec.robotEnabled && spec.clockStyle == ClockStyle.DIGITAL) {
                appendRobotHeaderDigitalClock(this, hourFormat, spec.showSeconds, spec.clockFontStyle)
            } else {
                when (spec.clockStyle) {
                    ClockStyle.DIGITAL -> appendDigitalClock(this, timeFormat, hourFormat, spec.showSeconds, spec.clockFontStyle, spec.showWeather)
                    ClockStyle.ANALOG -> appendAnalogClock(this, spec.showSeconds, spec.sweepSeconds)
                    ClockStyle.HYBRID -> {
                        appendHybridDigitalPill(this, timeFormat, hourFormat, spec.clockFontStyle)
                        appendAnalogClock(this, spec.showSeconds, spec.sweepSeconds)
                    }
                }
            }

            // 9. Live Telemetry Row (Steps, Distance km, Heart Rate BPM, Battery %)
            val hasPrimaryStats = spec.showSteps || spec.showDistanceKm || spec.showHeartRate || spec.showBatteryText
            if (hasPrimaryStats) {
                val statsY = when {
                    spec.robotEnabled && spec.showComplications -> 340
                    spec.robotEnabled -> 352
                    spec.showComplications -> 294
                    spec.clockStyle == ClockStyle.DIGITAL -> 312
                    else -> 322
                }
                appendTelemetryRow(
                    sb = this,
                    y = statsY,
                    showSteps = spec.showSteps,
                    showDistanceKm = spec.showDistanceKm,
                    showHeartRate = spec.showHeartRate,
                    showBatteryText = spec.showBatteryText
                )
            }

            // 10. Two Interactive Wear OS Complication Slots (Customizable on Watch8)
            if (spec.showComplications) {
                val compY = if (spec.robotEnabled) 368 else 344
                val leftX = if (spec.robotEnabled) 108 else 104
                val rightX = if (spec.robotEnabled) 230 else 234
                appendComplicationSlot(
                    sb = this,
                    slotId = 1,
                    x = leftX,
                    y = compY,
                    displayName = "slot_left_label",
                    preset = spec.leftComplication,
                    exprName = "hasIconLeft"
                )
                appendComplicationSlot(
                    sb = this,
                    slotId = 2,
                    x = rightX,
                    y = compY,
                    displayName = "slot_right_label",
                    preset = spec.rightComplication,
                    exprName = "hasIconRight"
                )
            }

            appendLine("""    </Scene>""")
            appendLine("""</WatchFace>""")
        }
    }

    private fun appendRobotAssembly(sb: StringBuilder, anim: RobotAnimMode) {
        val bobExpr = when (anim) {
            RobotAnimMode.IDLE_BREATHE -> "sin([SECOND_MILLISECOND] * 2.094) * 3.0"
            RobotAnimMode.HAPPY_WAVE -> "sin([SECOND_MILLISECOND] * 3.1416) * 4.0"
            RobotAnimMode.GYRO_TILT -> "sin([SECOND_MILLISECOND] * 1.8) * 2.5"
            RobotAnimMode.POWER_HOVER -> "sin([SECOND_MILLISECOND] * 2.618) * 7.5"
        }
        val legsYExpr = when (anim) {
            RobotAnimMode.IDLE_BREATHE -> "${RobotArtworkRenderer.LEGS_Y} + sin([SECOND_MILLISECOND] * 2.094) * 1.2"
            RobotAnimMode.HAPPY_WAVE -> "${RobotArtworkRenderer.LEGS_Y} + sin([SECOND_MILLISECOND] * 3.1416) * 1.8"
            RobotAnimMode.GYRO_TILT -> "${RobotArtworkRenderer.LEGS_Y}"
            RobotAnimMode.POWER_HOVER -> "${RobotArtworkRenderer.LEGS_Y} + sin([SECOND_MILLISECOND] * 2.618) * 7.5"
        }
        val headAngleExpr = when (anim) {
            RobotAnimMode.IDLE_BREATHE -> "sin([SECOND_MILLISECOND] * 1.571) * 5.0"
            RobotAnimMode.HAPPY_WAVE -> "sin([SECOND_MILLISECOND] * 3.1416) * 8.0"
            RobotAnimMode.GYRO_TILT -> "sin([SECOND_MILLISECOND] * 1.2) * 3.0"
            RobotAnimMode.POWER_HOVER -> "sin([SECOND_MILLISECOND] * 1.309) * 4.0"
        }
        val leftArmAngleExpr = when (anim) {
            RobotAnimMode.IDLE_BREATHE -> "sin([SECOND_MILLISECOND] * 2.094) * 9.0"
            RobotAnimMode.HAPPY_WAVE -> "8.0 + sin([SECOND_MILLISECOND] * 3.1416) * 6.0"
            RobotAnimMode.GYRO_TILT -> "sin([SECOND_MILLISECOND] * 1.5) * 4.0"
            RobotAnimMode.POWER_HOVER -> "16.0 + sin([SECOND_MILLISECOND] * 2.618) * 10.0"
        }
        val rightArmAngleExpr = when (anim) {
            RobotAnimMode.IDLE_BREATHE -> "-sin([SECOND_MILLISECOND] * 2.094) * 9.0"
            RobotAnimMode.HAPPY_WAVE -> "-125.0 + sin([SECOND_MILLISECOND] * 6.2832) * 22.0"
            RobotAnimMode.GYRO_TILT -> "-sin([SECOND_MILLISECOND] * 1.5) * 4.0"
            RobotAnimMode.POWER_HOVER -> "-16.0 - sin([SECOND_MILLISECOND] * 2.618) * 10.0"
        }
        val fxAlphaExpr = when (anim) {
            RobotAnimMode.POWER_HOVER -> "195 + sin([SECOND_MILLISECOND] * 6.2832) * 60"
            RobotAnimMode.HAPPY_WAVE -> "210 + sin([SECOND_MILLISECOND] * 4.188) * 45"
            else -> "205 + sin([SECOND_MILLISECOND] * 3.1416) * 50"
        }
        val isGyro = anim == RobotAnimMode.GYRO_TILT

        sb.appendLine("""        <Group name="robot_assembly" x="0" y="0" width="450" height="450" alpha="255">""")
        if (isGyro) {
            sb.appendLine("""            <Gyro x="clamp([ACCELEROMETER_ANGLE_X], -45, 45) * 0.25" y="clamp([ACCELEROMETER_ANGLE_Y], -45, 45) * 0.18" />""")
        }
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="115" />""")

        // 1. Legs
        sb.appendLine("""            <PartImage x="${RobotArtworkRenderer.LEGS_X}" y="${RobotArtworkRenderer.LEGS_Y}" width="${RobotArtworkRenderer.LEGS_W}" height="${RobotArtworkRenderer.LEGS_H}" alpha="255">""")
        if (anim != RobotAnimMode.GYRO_TILT) {
            sb.appendLine("""                <Transform target="y" value="$legsYExpr" />""")
        }
        sb.appendLine("""                <Image resource="part_legs" />""")
        sb.appendLine("""            </PartImage>""")

        // 2. Body / Torso + Back Gear (behind arms so Jetpack Wings / Shoulder Guns sit naturally behind shoulders)
        sb.appendLine("""            <PartImage x="${RobotArtworkRenderer.BODY_X}" y="${RobotArtworkRenderer.BODY_Y}" width="${RobotArtworkRenderer.BODY_W}" height="${RobotArtworkRenderer.BODY_H}" alpha="255">""")
        sb.appendLine("""                <Transform target="y" value="${RobotArtworkRenderer.BODY_Y} + $bobExpr" />""")
        sb.appendLine("""                <Image resource="part_body" />""")
        sb.appendLine("""            </PartImage>""")

        // 3. Left Arm (pivoted at shoulder)
        sb.appendLine("""            <PartImage x="${RobotArtworkRenderer.ARM_LEFT_X}" y="${RobotArtworkRenderer.ARM_LEFT_Y}" width="${RobotArtworkRenderer.ARM_W}" height="${RobotArtworkRenderer.ARM_H}" pivotX="${RobotArtworkRenderer.ARM_LEFT_PIVOT_X}" pivotY="${RobotArtworkRenderer.ARM_PIVOT_Y}" alpha="255">""")
        sb.appendLine("""                <Transform target="y" value="${RobotArtworkRenderer.ARM_LEFT_Y} + $bobExpr" />""")
        sb.appendLine("""                <Transform target="angle" value="$leftArmAngleExpr" />""")
        if (isGyro) {
            sb.appendLine("""                <Gyro angle="clamp([ACCELEROMETER_ANGLE_X], -45, 45) * 0.55" />""")
        }
        sb.appendLine("""                <Image resource="part_arm_left" />""")
        sb.appendLine("""            </PartImage>""")

        // 4. Right Arm (pivoted at shoulder)
        sb.appendLine("""            <PartImage x="${RobotArtworkRenderer.ARM_RIGHT_X}" y="${RobotArtworkRenderer.ARM_RIGHT_Y}" width="${RobotArtworkRenderer.ARM_W}" height="${RobotArtworkRenderer.ARM_H}" pivotX="${RobotArtworkRenderer.ARM_RIGHT_PIVOT_X}" pivotY="${RobotArtworkRenderer.ARM_PIVOT_Y}" alpha="255">""")
        sb.appendLine("""                <Transform target="y" value="${RobotArtworkRenderer.ARM_RIGHT_Y} + $bobExpr" />""")
        sb.appendLine("""                <Transform target="angle" value="$rightArmAngleExpr" />""")
        if (isGyro) {
            sb.appendLine("""                <Gyro angle="clamp([ACCELEROMETER_ANGLE_X], -45, 45) * 0.55" />""")
        }
        sb.appendLine("""                <Image resource="part_arm_right" />""")
        sb.appendLine("""            </PartImage>""")

        // 5. Head (pivoted at neck)
        sb.appendLine("""            <PartImage x="${RobotArtworkRenderer.HEAD_X}" y="${RobotArtworkRenderer.HEAD_Y}" width="${RobotArtworkRenderer.HEAD_W}" height="${RobotArtworkRenderer.HEAD_H}" pivotX="${RobotArtworkRenderer.HEAD_PIVOT_X}" pivotY="${RobotArtworkRenderer.HEAD_PIVOT_Y}" alpha="255">""")
        sb.appendLine("""                <Transform target="y" value="${RobotArtworkRenderer.HEAD_Y} + $bobExpr" />""")
        sb.appendLine("""                <Transform target="angle" value="$headAngleExpr" />""")
        if (isGyro) {
            sb.appendLine("""                <Gyro angle="clamp([ACCELEROMETER_ANGLE_X], -45, 45) * 0.40" />""")
        }
        sb.appendLine("""                <Image resource="part_head" />""")
        sb.appendLine("""            </PartImage>""")

        // 6. Pulsing Visor / Reactor / Thruster Glow FX
        sb.appendLine("""            <PartImage x="${RobotArtworkRenderer.FX_X}" y="${RobotArtworkRenderer.FX_Y}" width="${RobotArtworkRenderer.FX_W}" height="${RobotArtworkRenderer.FX_H}" alpha="220">""")
        sb.appendLine("""                <Transform target="y" value="${RobotArtworkRenderer.FX_Y} + $bobExpr" />""")
        sb.appendLine("""                <Transform target="alpha" value="$fxAlphaExpr" />""")
        sb.appendLine("""                <Variant mode="AMBIENT" target="alpha" value="0" />""")
        sb.appendLine("""                <Image resource="part_fx" />""")
        sb.appendLine("""            </PartImage>""")
        sb.appendLine("""        </Group>""")
    }

    private fun appendRobotHeaderDigitalClock(
        sb: StringBuilder,
        hourFormat: String,
        showSeconds: Boolean,
        fontStyle: ClockFontStyle
    ) {
        val fmt = if (showSeconds) "hh:mm:ss" else "hh:mm"
        val size = if (showSeconds) 36 else 46
        val weight = if (fontStyle == ClockFontStyle.THIN_ELEGANT) "NORMAL" else "BOLD"
        sb.appendLine("""        <DigitalClock x="95" y="46" width="260" height="52" alpha="255">""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="200" />""")
        sb.appendLine("""            <TimeText x="0" y="0" width="260" height="52" format="$fmt" hourFormat="$hourFormat" align="CENTER">""")
        sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="$size" weight="$weight" color="[CONFIGURATION.themeColor.1]" />""")
        sb.appendLine("""            </TimeText>""")
        sb.appendLine("""        </DigitalClock>""")
    }

    private fun appendOuterRing(sb: StringBuilder, mode: OuterRingMode) {
        when (mode) {
            OuterRingMode.NONE -> Unit
            OuterRingMode.BATTERY_ARC -> {
                sb.appendLine("""        <PartDraw x="0" y="0" width="450" height="450" alpha="220">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="70" />""")
                sb.appendLine("""            <Arc centerX="225" centerY="225" width="430" height="430" startAngle="0" endAngle="360">""")
                sb.appendLine("""                <Stroke thickness="6" color="#33FFFFFF" cap="ROUND" />""")
                sb.appendLine("""            </Arc>""")
                sb.appendLine("""            <Arc centerX="225" centerY="225" width="430" height="430" startAngle="0" endAngle="360">""")
                sb.appendLine("""                <Transform target="endAngle" value="([BATTERY_PERCENT] / 100.0) * 360.0" />""")
                sb.appendLine("""                <Stroke thickness="6" color="[CONFIGURATION.themeColor.0]" cap="ROUND" />""")
                sb.appendLine("""            </Arc>""")
                sb.appendLine("""        </PartDraw>""")
            }
            OuterRingMode.STEPS_ARC -> {
                sb.appendLine("""        <PartDraw x="0" y="0" width="450" height="450" alpha="220">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="65" />""")
                sb.appendLine("""            <Arc centerX="225" centerY="225" width="430" height="430" startAngle="0" endAngle="360">""")
                sb.appendLine("""                <Stroke thickness="6" color="#33FFFFFF" cap="ROUND" />""")
                sb.appendLine("""            </Arc>""")
                sb.appendLine("""            <Arc centerX="225" centerY="225" width="430" height="430" startAngle="0" endAngle="360">""")
                sb.appendLine("""                <Transform target="endAngle" value="clamp([STEP_COUNT] / 10000.0, 0.0, 1.0) * 360.0" />""")
                sb.appendLine("""                <Stroke thickness="6" color="[CONFIGURATION.themeColor.0]" cap="ROUND" />""")
                sb.appendLine("""            </Arc>""")
                sb.appendLine("""        </PartDraw>""")
            }
            OuterRingMode.DUAL_SPLIT -> {
                sb.appendLine("""        <PartDraw x="0" y="0" width="450" height="450" alpha="225">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="70" />""")
                // Left hemisphere (195..345 deg): Battery %
                sb.appendLine("""            <Arc centerX="225" centerY="225" width="432" height="432" startAngle="195" endAngle="345">""")
                sb.appendLine("""                <Stroke thickness="6" color="#33FFFFFF" cap="ROUND" />""")
                sb.appendLine("""            </Arc>""")
                sb.appendLine("""            <Arc centerX="225" centerY="225" width="432" height="432" startAngle="195" endAngle="345">""")
                sb.appendLine("""                <Transform target="endAngle" value="195.0 + (clamp([BATTERY_PERCENT], 0, 100) / 100.0) * 150.0" />""")
                sb.appendLine("""                <Stroke thickness="6" color="[CONFIGURATION.themeColor.0]" cap="ROUND" />""")
                sb.appendLine("""            </Arc>""")
                // Right hemisphere (15..165 deg): Steps Goal %
                sb.appendLine("""            <Arc centerX="225" centerY="225" width="432" height="432" startAngle="15" endAngle="165">""")
                sb.appendLine("""                <Stroke thickness="6" color="#33FFFFFF" cap="ROUND" />""")
                sb.appendLine("""            </Arc>""")
                sb.appendLine("""            <Arc centerX="225" centerY="225" width="432" height="432" startAngle="15" endAngle="165">""")
                sb.appendLine("""                <Transform target="endAngle" value="15.0 + clamp([STEP_COUNT] / 10000.0, 0.0, 1.0) * 150.0" />""")
                sb.appendLine("""                <Stroke thickness="6" color="#FF34D399" cap="ROUND" />""")
                sb.appendLine("""            </Arc>""")
                sb.appendLine("""        </PartDraw>""")
            }
            OuterRingMode.ACCENT_RIM -> {
                sb.appendLine("""        <PartDraw x="0" y="0" width="450" height="450" alpha="200">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="85" />""")
                sb.appendLine("""            <Arc centerX="225" centerY="225" width="434" height="434" startAngle="0" endAngle="360">""")
                sb.appendLine("""                <Stroke thickness="3" color="[CONFIGURATION.themeColor.0]" cap="ROUND" />""")
                sb.appendLine("""            </Arc>""")
                sb.appendLine("""        </PartDraw>""")
            }
        }
    }

    private fun appendDateLine(sb: StringBuilder, dateY: Int, style: DateFormatStyle, fontSize: Int = 20) {
        val template = when (style) {
            DateFormatStyle.DAY_DATE_MONTH ->
                """<Template>%s %d %s<Parameter expression="[DAY_OF_WEEK_S]" /><Parameter expression="[DAY]" /><Parameter expression="[MONTH_S]" /></Template>"""
            DateFormatStyle.SHORT_NUMERIC ->
                """<Template>%02d / %02d<Parameter expression="[DAY]" /><Parameter expression="[MONTH]" /></Template>"""
            DateFormatStyle.MONTH_DAY ->
                """<Template>%s %d<Parameter expression="[MONTH_S]" /><Parameter expression="[DAY]" /></Template>"""
        }
        sb.appendLine("""        <PartText x="105" y="$dateY" width="240" height="30" alpha="255">""")
        sb.appendLine("""            <Launch target="CALENDAR" />""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="150" />""")
        sb.appendLine("""            <Text align="CENTER">""")
        sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="$fontSize" weight="BOLD" color="[CONFIGURATION.themeColor.0]">""")
        sb.appendLine("""                    $template""")
        sb.appendLine("""                </Font>""")
        sb.appendLine("""            </Text>""")
        sb.appendLine("""        </PartText>""")
    }

    private fun appendWeatherStrip(sb: StringBuilder, wxY: Int) {
        sb.appendLine("""        <Group name="studio_weather" x="0" y="0" width="450" height="450" alpha="245">""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
        sb.appendLine("""            <Condition>""")
        sb.appendLine("""                <Expressions>""")
        sb.appendLine("""                    <Expression name="studioWxAvail"><![CDATA[[WEATHER.IS_AVAILABLE] == 1]]></Expression>""")
        sb.appendLine("""                </Expressions>""")
        sb.appendLine("""                <Compare expression="studioWxAvail">""")
        sb.appendLine("""                    <Condition>""")
        sb.appendLine("""                        <Expressions>""")
        sb.appendLine("""                            <Expression name="studioWxCelsius"><![CDATA[[WEATHER.TEMPERATURE_UNIT] == 1]]></Expression>""")
        sb.appendLine("""                        </Expressions>""")
        sb.appendLine("""                        <Compare expression="studioWxCelsius">""")
        sb.appendLine("""                            <PartText x="95" y="$wxY" width="260" height="24">""")
        sb.appendLine("""                                <Text align="CENTER" ellipsis="TRUE">""")
        sb.appendLine("""                                    <Font family="SYNC_TO_DEVICE" size="15" weight="SEMI_BOLD" color="#FFBAE6FD">""")
        sb.appendLine("""                                        <Template>%d°C · %s<Parameter expression="[WEATHER.TEMPERATURE]" /><Parameter expression="[WEATHER.CONDITION_NAME]" /></Template>""")
        sb.appendLine("""                                    </Font>""")
        sb.appendLine("""                                </Text>""")
        sb.appendLine("""                            </PartText>""")
        sb.appendLine("""                        </Compare>""")
        sb.appendLine("""                        <Default>""")
        sb.appendLine("""                            <PartText x="95" y="$wxY" width="260" height="24">""")
        sb.appendLine("""                                <Text align="CENTER" ellipsis="TRUE">""")
        sb.appendLine("""                                    <Font family="SYNC_TO_DEVICE" size="15" weight="SEMI_BOLD" color="#FFBAE6FD">""")
        sb.appendLine("""                                        <Template>%d°F · %s<Parameter expression="[WEATHER.TEMPERATURE]" /><Parameter expression="[WEATHER.CONDITION_NAME]" /></Template>""")
        sb.appendLine("""                                    </Font>""")
        sb.appendLine("""                                </Text>""")
        sb.appendLine("""                            </PartText>""")
        sb.appendLine("""                        </Default>""")
        sb.appendLine("""                    </Condition>""")
        sb.appendLine("""                </Compare>""")
        sb.appendLine("""                <Default>""")
        sb.appendLine("""                    <PartText x="115" y="$wxY" width="220" height="24">""")
        sb.appendLine("""                        <Text align="CENTER">""")
        sb.appendLine("""                            <Font family="SYNC_TO_DEVICE" size="14" weight="NORMAL" color="#FF94A3B8">Weather Syncing…</Font>""")
        sb.appendLine("""                        </Text>""")
        sb.appendLine("""                    </PartText>""")
        sb.appendLine("""                </Default>""")
        sb.appendLine("""            </Condition>""")
        sb.appendLine("""        </Group>""")
    }

    private fun appendDigitalClock(
        sb: StringBuilder,
        timeFormat: String,
        hourFormat: String,
        showSeconds: Boolean,
        fontStyle: ClockFontStyle,
        hasWeatherAbove: Boolean
    ) {
        val (fontSize, weight) = when (fontStyle) {
            ClockFontStyle.BOLD_MODERN -> 90 to "BOLD"
            ClockFontStyle.TACTICAL_MONO -> 84 to "BOLD"
            ClockFontStyle.THIN_ELEGANT -> 88 to "NORMAL"
            ClockFontStyle.GIANT_CENTER -> 102 to "BOLD"
        }
        val clockY = if (hasWeatherAbove) 144 else 136
        sb.appendLine("""        <DigitalClock x="25" y="$clockY" width="400" height="114" alpha="255">""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="200" />""")
        sb.appendLine("""            <TimeText x="0" y="0" width="400" height="114" format="$timeFormat" hourFormat="$hourFormat" align="CENTER">""")
        sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="$fontSize" weight="$weight" color="[CONFIGURATION.themeColor.1]" />""")
        sb.appendLine("""            </TimeText>""")
        sb.appendLine("""        </DigitalClock>""")

        if (showSeconds) {
            val secY = if (hasWeatherAbove) 252 else 248
            sb.appendLine("""        <DigitalClock x="155" y="$secY" width="140" height="34" alpha="230">""")
            sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
            sb.appendLine("""            <TimeText x="0" y="0" width="140" height="34" format="ss" hourFormat="$hourFormat" align="CENTER">""")
            sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="26" weight="SEMI_BOLD" color="[CONFIGURATION.themeColor.0]" />""")
            sb.appendLine("""            </TimeText>""")
            sb.appendLine("""        </DigitalClock>""")
        }
    }

    private fun appendHybridDigitalPill(
        sb: StringBuilder,
        timeFormat: String,
        hourFormat: String,
        fontStyle: ClockFontStyle
    ) {
        val weight = if (fontStyle == ClockFontStyle.THIN_ELEGANT) "NORMAL" else "BOLD"
        sb.appendLine("""        <PartDraw x="148" y="244" width="154" height="40" alpha="220">""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="110" />""")
        sb.appendLine("""            <RoundRectangle x="1" y="1" width="152" height="38" cornerRadiusX="19" cornerRadiusY="19">""")
        sb.appendLine("""                <Fill color="#B8050A14" />""")
        sb.appendLine("""                <Stroke thickness="1.4" color="[CONFIGURATION.themeColor.0]" />""")
        sb.appendLine("""            </RoundRectangle>""")
        sb.appendLine("""        </PartDraw>""")
        sb.appendLine("""        <DigitalClock x="150" y="247" width="150" height="34" alpha="255">""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="185" />""")
        sb.appendLine("""            <TimeText x="0" y="0" width="150" height="34" format="$timeFormat" hourFormat="$hourFormat" align="CENTER">""")
        sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="24" weight="$weight" color="[CONFIGURATION.themeColor.1]" />""")
        sb.appendLine("""            </TimeText>""")
        sb.appendLine("""        </DigitalClock>""")
    }

    private fun appendAnalogClock(sb: StringBuilder, showSeconds: Boolean, sweepSeconds: Boolean) {
        sb.appendLine("""        <AnalogClock x="0" y="0" width="450" height="450" alpha="255">""")
        sb.appendLine("""            <HourHand resource="hand_hour" x="209" y="101" width="32" height="148" pivotX="0.5" pivotY="0.8378" />""")
        sb.appendLine("""            <MinuteHand resource="hand_minute" x="213" y="55" width="24" height="196" pivotX="0.5" pivotY="0.8673" />""")
        if (showSeconds) {
            sb.appendLine("""            <SecondHand resource="hand_second" x="217" y="45" width="16" height="220" pivotX="0.5" pivotY="0.8182" tintColor="[CONFIGURATION.themeColor.0]">""")
            sb.appendLine("""                <Variant mode="AMBIENT" target="alpha" value="0" />""")
            if (sweepSeconds) {
                sb.appendLine("""                <Sweep frequency="15" />""")
            } else {
                sb.appendLine("""                <Tick strength="0.2" duration="0.15" />""")
            }
            sb.appendLine("""            </SecondHand>""")
        }
        sb.appendLine("""        </AnalogClock>""")
    }

    private fun appendTelemetryRow(
        sb: StringBuilder,
        y: Int,
        showSteps: Boolean,
        showDistanceKm: Boolean,
        showHeartRate: Boolean,
        showBatteryText: Boolean
    ) {
        data class StatItem(val color: String, val template: String, val launchTarget: String? = null)
        val items = mutableListOf<StatItem>()
        if (showSteps) {
            items.add(StatItem("#FFE2E8F0", """<Template>%d STP<Parameter expression="[STEP_COUNT]" /></Template>"""))
        }
        if (showDistanceKm) {
            items.add(StatItem("#FF34D399", """<Template>%s km<Parameter expression="numberFormat(&quot;0.0&quot;, [STEP_COUNT] * 0.00076)" /></Template>"""))
        }
        if (showHeartRate) {
            items.add(StatItem("#FFFCA5A5", """<Template>%d BPM<Parameter expression="[HEART_RATE]" /></Template>""", "HEALTH_HEART_RATE"))
        }
        if (showBatteryText) {
            items.add(StatItem("#FFFDE68A", """<Template>BAT %d%%<Parameter expression="[BATTERY_PERCENT]" /></Template>""", "BATTERY_STATUS"))
        }
        if (items.isEmpty()) return

        val totalWidth = when (items.size) {
            1 -> 220
            2 -> 280
            3 -> 318
            else -> 340
        }
        val startX = (450 - totalWidth) / 2
        val colW = totalWidth / items.size
        val fontSize = when (items.size) {
            1 -> 19
            2 -> 17
            3 -> 14
            else -> 12
        }

        items.forEachIndexed { idx, item ->
            val colX = startX + idx * colW
            sb.appendLine("""        <PartText x="$colX" y="$y" width="$colW" height="28" alpha="240">""")
            if (item.launchTarget != null) {
                sb.appendLine("""            <Launch target="${item.launchTarget}" />""")
            }
            sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
            sb.appendLine("""            <Text align="CENTER" ellipsis="TRUE">""")
            sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="$fontSize" weight="SEMI_BOLD" color="${item.color}">""")
            sb.appendLine("""                    ${item.template}""")
            sb.appendLine("""                </Font>""")
            sb.appendLine("""            </Text>""")
            sb.appendLine("""        </PartText>""")
        }
    }

    private fun appendComplicationSlot(
        sb: StringBuilder,
        slotId: Int,
        x: Int,
        y: Int,
        displayName: String,
        preset: ComplicationPreset,
        exprName: String
    ) {
        sb.appendLine("""        <ComplicationSlot""")
        sb.appendLine("""            x="$x"""")
        sb.appendLine("""            y="$y"""")
        sb.appendLine("""            width="112"""")
        sb.appendLine("""            height="40"""")
        sb.appendLine("""            slotId="$slotId"""")
        sb.appendLine("""            displayName="$displayName"""")
        sb.appendLine("""            supportedTypes="SHORT_TEXT RANGED_VALUE GOAL_PROGRESS EMPTY"""")
        sb.appendLine("""            isCustomizable="TRUE"""")
        sb.appendLine("""            alpha="255">""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
        sb.appendLine("""            <BoundingRoundBox x="0" y="0" width="112" height="40" cornerRadius="20" outlinePadding="2" />""")
        if (preset.primaryProviderComponent != null) {
            sb.appendLine(
                """            <DefaultProviderPolicy primaryProvider="${preset.primaryProviderComponent}" primaryProviderType="${preset.primaryProviderType}" defaultSystemProvider="${preset.systemProvider}" defaultSystemProviderType="EMPTY" />"""
            )
        } else {
            sb.appendLine("""            <DefaultProviderPolicy defaultSystemProvider="${preset.systemProvider}" defaultSystemProviderType="SHORT_TEXT" />""")
        }
        sb.appendLine("""            <Complication type="SHORT_TEXT">""")
        sb.appendLine("""                <PartDraw x="0" y="0" width="112" height="40">""")
        sb.appendLine("""                    <RoundRectangle x="1" y="1" width="110" height="38" cornerRadiusX="19" cornerRadiusY="19">""")
        sb.appendLine("""                        <Fill color="#C4060A12" />""")
        sb.appendLine("""                        <Stroke thickness="1.2" color="[CONFIGURATION.themeColor.2]" />""")
        sb.appendLine("""                    </RoundRectangle>""")
        sb.appendLine("""                </PartDraw>""")
        sb.appendLine("""                <Condition>""")
        sb.appendLine("""                    <Expressions>""")
        sb.appendLine("""                        <Expression name="$exprName"><![CDATA[[COMPLICATION.MONOCHROMATIC_IMAGE] != null]]></Expression>""")
        sb.appendLine("""                    </Expressions>""")
        sb.appendLine("""                    <Compare expression="$exprName">""")
        sb.appendLine("""                        <PartImage x="12" y="10" width="20" height="20" tintColor="[CONFIGURATION.themeColor.0]">""")
        sb.appendLine("""                            <Image resource="[COMPLICATION.MONOCHROMATIC_IMAGE]" />""")
        sb.appendLine("""                        </PartImage>""")
        sb.appendLine("""                        <PartText x="34" y="8" width="68" height="24">""")
        sb.appendLine("""                            <Text align="CENTER" ellipsis="TRUE">""")
        sb.appendLine("""                                <Font family="SYNC_TO_DEVICE" size="16" weight="SEMI_BOLD" color="#FFF1F5F9">""")
        sb.appendLine("""                                    <Template>%s<Parameter expression="[COMPLICATION.TEXT]" /></Template>""")
        sb.appendLine("""                                </Font>""")
        sb.appendLine("""                            </Text>""")
        sb.appendLine("""                        </PartText>""")
        sb.appendLine("""                    </Compare>""")
        sb.appendLine("""                    <Default>""")
        sb.appendLine("""                        <PartText x="10" y="8" width="92" height="24">""")
        sb.appendLine("""                            <Text align="CENTER" ellipsis="TRUE">""")
        sb.appendLine("""                                <Font family="SYNC_TO_DEVICE" size="16" weight="SEMI_BOLD" color="#FFF1F5F9">""")
        sb.appendLine("""                                    <Template>%s<Parameter expression="[COMPLICATION.TEXT]" /></Template>""")
        sb.appendLine("""                                </Font>""")
        sb.appendLine("""                            </Text>""")
        sb.appendLine("""                        </PartText>""")
        sb.appendLine("""                    </Default>""")
        sb.appendLine("""                </Condition>""")
        sb.appendLine("""            </Complication>""")
        sb.appendLine("""            <Complication type="RANGED_VALUE">""")
        sb.appendLine("""                <PartDraw x="0" y="0" width="112" height="40">""")
        sb.appendLine("""                    <RoundRectangle x="1" y="1" width="110" height="38" cornerRadiusX="19" cornerRadiusY="19">""")
        sb.appendLine("""                        <Fill color="#C4060A12" />""")
        sb.appendLine("""                        <Stroke thickness="1.2" color="[CONFIGURATION.themeColor.2]" />""")
        sb.appendLine("""                    </RoundRectangle>""")
        sb.appendLine("""                </PartDraw>""")
        sb.appendLine("""                <PartText x="10" y="8" width="92" height="24">""")
        sb.appendLine("""                    <Text align="CENTER" ellipsis="TRUE">""")
        sb.appendLine("""                        <Font family="SYNC_TO_DEVICE" size="16" weight="SEMI_BOLD" color="#FFF1F5F9">""")
        sb.appendLine("""                            <Template>%s<Parameter expression="[COMPLICATION.TEXT]" /></Template>""")
        sb.appendLine("""                        </Font>""")
        sb.appendLine("""                    </Text>""")
        sb.appendLine("""                </PartText>""")
        sb.appendLine("""            </Complication>""")
        sb.appendLine("""            <Complication type="GOAL_PROGRESS">""")
        sb.appendLine("""                <PartDraw x="0" y="0" width="112" height="40">""")
        sb.appendLine("""                    <RoundRectangle x="1" y="1" width="110" height="38" cornerRadiusX="19" cornerRadiusY="19">""")
        sb.appendLine("""                        <Fill color="#C4060A12" />""")
        sb.appendLine("""                        <Stroke thickness="1.2" color="[CONFIGURATION.themeColor.2]" />""")
        sb.appendLine("""                    </RoundRectangle>""")
        sb.appendLine("""                </PartDraw>""")
        sb.appendLine("""                <PartText x="10" y="8" width="92" height="24">""")
        sb.appendLine("""                    <Text align="CENTER" ellipsis="TRUE">""")
        sb.appendLine("""                        <Font family="SYNC_TO_DEVICE" size="16" weight="SEMI_BOLD" color="#FFF1F5F9">""")
        sb.appendLine("""                            <Template>%s<Parameter expression="[COMPLICATION.TEXT]" /></Template>""")
        sb.appendLine("""                        </Font>""")
        sb.appendLine("""                    </Text>""")
        sb.appendLine("""                </PartText>""")
        sb.appendLine("""            </Complication>""")
        sb.appendLine("""        </ComplicationSlot>""")
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    fun toArgbHex(hex: String, fallback: String): String {
        val clean = hex.trim().removePrefix("#").uppercase(Locale.US)
        return when (clean.length) {
            6 -> "#FF$clean"
            8 -> "#$clean"
            else -> fallback
        }
    }
}
