package com.joe.watchbeam.studio

import java.util.Locale

/**
 * Generates Watch Face Format (WFF v2, XSD 1.1 compliant) `res/raw/watchface.xml`
 * directly from a [WatchFaceSpec] for Wear OS 5/6 devices (Samsung Galaxy Watch8).
 */
object WffXmlGenerator {

    fun generate(spec: WatchFaceSpec): String {
        val accentArgb = toArgbHex(spec.accentColorHex, "#FFF59E0B")
        val timeArgb = toArgbHex(spec.timeColorHex, "#FFFFFFFF")
        val clockType = if (spec.clockStyle == ClockStyle.ANALOG) "ANALOG" else "DIGITAL"
        val hourFormat = if (spec.use24Hour) "24" else "12"
        val timeFormat = if (spec.use24Hour) "HH:mm" else "hh:mm"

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

            // 2. Dial Overlay (ticks / dots / numerals)
            if (spec.dialStyle != DialStyle.NONE) {
                appendLine("""        <PartImage x="0" y="0" width="450" height="450" alpha="235">""")
                appendLine("""            <Variant mode="AMBIENT" target="alpha" value="90" />""")
                appendLine("""            <Image resource="dial_overlay" />""")
                appendLine("""        </PartImage>""")
            }

            // 3. Outer Battery Arc (live [BATTERY_PERCENT])
            if (spec.showBatteryArc) {
                appendLine("""        <PartDraw x="0" y="0" width="450" height="450" alpha="220">""")
                appendLine("""            <Variant mode="AMBIENT" target="alpha" value="70" />""")
                appendLine("""            <Arc centerX="225" centerY="225" width="430" height="430" startAngle="0" endAngle="360">""")
                appendLine("""                <Stroke thickness="6" color="#33FFFFFF" cap="ROUND" />""")
                appendLine("""            </Arc>""")
                appendLine("""            <Arc centerX="225" centerY="225" width="430" height="430" startAngle="0" endAngle="360">""")
                appendLine("""                <Transform target="endAngle" value="([BATTERY_PERCENT] / 100.0) * 360.0" />""")
                appendLine("""                <Stroke thickness="6" color="[CONFIGURATION.themeColor.0]" cap="ROUND" />""")
                appendLine("""            </Arc>""")
                appendLine("""        </PartDraw>""")
            }

            // 4. Date Line (e.g. SAT 26 DEC)
            if (spec.showDate) {
                val dateY = if (spec.clockStyle == ClockStyle.DIGITAL) 88 else 112
                appendLine("""        <PartText x="105" y="$dateY" width="240" height="32" alpha="255">""")
                appendLine("""            <Variant mode="AMBIENT" target="alpha" value="150" />""")
                appendLine("""            <Text align="CENTER">""")
                appendLine("""                <Font family="SYNC_TO_DEVICE" size="21" weight="BOLD" color="[CONFIGURATION.themeColor.0]">""")
                appendLine("""                    <Template>%s %d %s<Parameter expression="[DAY_OF_WEEK_S]" /><Parameter expression="[DAY]" /><Parameter expression="[MONTH_S]" /></Template>""")
                appendLine("""                </Font>""")
                appendLine("""            </Text>""")
                appendLine("""        </PartText>""")
            }

            // 5. Clock Layer (Digital / Analog / Hybrid)
            when (spec.clockStyle) {
                ClockStyle.DIGITAL -> appendDigitalClock(this, timeFormat, hourFormat, spec.showSeconds)
                ClockStyle.ANALOG -> appendAnalogClock(this, spec.showSeconds, spec.sweepSeconds)
                ClockStyle.HYBRID -> {
                    appendHybridDigitalPill(this, timeFormat, hourFormat)
                    appendAnalogClock(this, spec.showSeconds, spec.sweepSeconds)
                }
            }

            // 6. Live Health / Stats Row (Steps and/or Heart Rate)
            if (spec.showSteps || spec.showHeartRate) {
                val statsY = when {
                    spec.showComplications -> 296
                    spec.clockStyle == ClockStyle.DIGITAL -> 312
                    else -> 322
                }
                appendStatsRow(this, statsY, spec.showSteps, spec.showHeartRate)
            }

            // 7. Two Interactive Wear OS Complication Slots (Customizable on Watch8)
            if (spec.showComplications) {
                appendComplicationSlot(this, slotId = 1, x = 104, y = 344, displayName = "slot_left_label", defaultProvider = "STEP_COUNT", exprName = "hasIconLeft")
                appendComplicationSlot(this, slotId = 2, x = 234, y = 344, displayName = "slot_right_label", defaultProvider = "WATCH_BATTERY", exprName = "hasIconRight")
            }

            appendLine("""    </Scene>""")
            appendLine("""</WatchFace>""")
        }
    }

    private fun appendDigitalClock(sb: StringBuilder, timeFormat: String, hourFormat: String, showSeconds: Boolean) {
        sb.appendLine("""        <DigitalClock x="35" y="138" width="380" height="110" alpha="255">""")
        sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="200" />""")
        sb.appendLine("""            <TimeText x="0" y="0" width="380" height="110" format="$timeFormat" hourFormat="$hourFormat" align="CENTER">""")
        sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="92" weight="BOLD" color="[CONFIGURATION.themeColor.1]" />""")
        sb.appendLine("""            </TimeText>""")
        sb.appendLine("""        </DigitalClock>""")

        if (showSeconds) {
            sb.appendLine("""        <DigitalClock x="155" y="246" width="140" height="36" alpha="230">""")
            sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
            sb.appendLine("""            <TimeText x="0" y="0" width="140" height="36" format="ss" hourFormat="$hourFormat" align="CENTER">""")
            sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="28" weight="SEMI_BOLD" color="[CONFIGURATION.themeColor.0]" />""")
            sb.appendLine("""            </TimeText>""")
            sb.appendLine("""        </DigitalClock>""")
        }
    }

    private fun appendHybridDigitalPill(sb: StringBuilder, timeFormat: String, hourFormat: String) {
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
        sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="24" weight="BOLD" color="[CONFIGURATION.themeColor.1]" />""")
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
                sb.appendLine("""                <Tick />""")
            }
            sb.appendLine("""            </SecondHand>""")
        }
        sb.appendLine("""        </AnalogClock>""")
    }

    private fun appendStatsRow(sb: StringBuilder, y: Int, showSteps: Boolean, showHeartRate: Boolean) {
        when {
            showSteps && showHeartRate -> {
                sb.appendLine("""        <PartText x="85" y="$y" width="135" height="28" alpha="235">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
                sb.appendLine("""            <Text align="CENTER">""")
                sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="18" weight="SEMI_BOLD" color="#FFE2E8F0">""")
                sb.appendLine("""                    <Template>%d STEPS<Parameter expression="[STEP_COUNT]" /></Template>""")
                sb.appendLine("""                </Font>""")
                sb.appendLine("""            </Text>""")
                sb.appendLine("""        </PartText>""")
                sb.appendLine("""        <PartText x="230" y="$y" width="135" height="28" alpha="235">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
                sb.appendLine("""            <Text align="CENTER">""")
                sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="18" weight="SEMI_BOLD" color="#FFFCA5A5">""")
                sb.appendLine("""                    <Template>%d BPM<Parameter expression="[HEART_RATE]" /></Template>""")
                sb.appendLine("""                </Font>""")
                sb.appendLine("""            </Text>""")
                sb.appendLine("""        </PartText>""")
            }
            showSteps -> {
                sb.appendLine("""        <PartText x="115" y="$y" width="220" height="28" alpha="235">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
                sb.appendLine("""            <Text align="CENTER">""")
                sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="19" weight="SEMI_BOLD" color="#FFE2E8F0">""")
                sb.appendLine("""                    <Template>%d STEPS<Parameter expression="[STEP_COUNT]" /></Template>""")
                sb.appendLine("""                </Font>""")
                sb.appendLine("""            </Text>""")
                sb.appendLine("""        </PartText>""")
            }
            showHeartRate -> {
                sb.appendLine("""        <PartText x="115" y="$y" width="220" height="28" alpha="235">""")
                sb.appendLine("""            <Variant mode="AMBIENT" target="alpha" value="0" />""")
                sb.appendLine("""            <Text align="CENTER">""")
                sb.appendLine("""                <Font family="SYNC_TO_DEVICE" size="19" weight="SEMI_BOLD" color="#FFFCA5A5">""")
                sb.appendLine("""                    <Template>%d BPM<Parameter expression="[HEART_RATE]" /></Template>""")
                sb.appendLine("""                </Font>""")
                sb.appendLine("""            </Text>""")
                sb.appendLine("""        </PartText>""")
            }
        }
    }

    private fun appendComplicationSlot(
        sb: StringBuilder,
        slotId: Int,
        x: Int,
        y: Int,
        displayName: String,
        defaultProvider: String,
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
        sb.appendLine("""            <DefaultProviderPolicy defaultSystemProvider="$defaultProvider" defaultSystemProviderType="SHORT_TEXT" />""")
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
        sb.appendLine("""                                <Font family="SYNC_TO_DEVICE" size="17" weight="SEMI_BOLD" color="#FFF1F5F9">""")
        sb.appendLine("""                                    <Template>%s<Parameter expression="[COMPLICATION.TEXT]" /></Template>""")
        sb.appendLine("""                                </Font>""")
        sb.appendLine("""                            </Text>""")
        sb.appendLine("""                        </PartText>""")
        sb.appendLine("""                    </Compare>""")
        sb.appendLine("""                    <Default>""")
        sb.appendLine("""                        <PartText x="10" y="8" width="92" height="24">""")
        sb.appendLine("""                            <Text align="CENTER" ellipsis="TRUE">""")
        sb.appendLine("""                                <Font family="SYNC_TO_DEVICE" size="17" weight="SEMI_BOLD" color="#FFF1F5F9">""")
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
        sb.appendLine("""                        <Font family="SYNC_TO_DEVICE" size="17" weight="SEMI_BOLD" color="#FFF1F5F9">""")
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
        sb.appendLine("""                        <Font family="SYNC_TO_DEVICE" size="17" weight="SEMI_BOLD" color="#FFF1F5F9">""")
        sb.appendLine("""                            <Template>%s<Parameter expression="[COMPLICATION.TEXT]" /></Template>""")
        sb.appendLine("""                        </Font>""")
        sb.appendLine("""                    </Text>""")
        sb.appendLine("""                </PartText>""")
        sb.appendLine("""            </Complication>""")
        sb.appendLine("""        </ComplicationSlot>""")
    }

    fun toArgbHex(hex: String, fallback: String): String {
        val clean = hex.trim().removePrefix("#").uppercase(Locale.US)
        return when (clean.length) {
            6 -> "#FF$clean"
            8 -> "#$clean"
            else -> fallback
        }
    }
}
