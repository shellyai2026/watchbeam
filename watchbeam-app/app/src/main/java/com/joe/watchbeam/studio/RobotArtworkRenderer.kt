package com.joe.watchbeam.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-craft procedural vector artwork renderer for WatchBeam's Modular Robot Builder.
 *
 * Renders each robot assembly part into its own transparent high-resolution PNG so Wear OS
 * Watch Face Format (WFF v2) can animate Head, Body, Left Arm, Right Arm, Legs, and Glowing FX
 * independently at 60 FPS on the Samsung Galaxy Watch8 (and identically in WatchBeam's Build &
 * 60 FPS Preview tabs).
 */
object RobotArtworkRenderer {

    // Exact canvas coordinates in 450x450 Wear OS WatchFace space (shared with WffXmlGenerator!)
    const val HEAD_X = 160
    const val HEAD_Y = 98
    const val HEAD_W = 130
    const val HEAD_H = 104
    const val HEAD_PIVOT_X = 0.50f
    const val HEAD_PIVOT_Y = 0.85f

    const val BODY_X = 155
    const val BODY_Y = 174
    const val BODY_W = 140
    const val BODY_H = 108

    const val ARM_LEFT_X = 88
    const val ARM_LEFT_Y = 178
    const val ARM_RIGHT_X = 272
    const val ARM_RIGHT_Y = 178
    const val ARM_W = 90
    const val ARM_H = 128
    const val ARM_LEFT_PIVOT_X = 0.82f
    const val ARM_RIGHT_PIVOT_X = 0.18f
    const val ARM_PIVOT_Y = 0.16f

    const val LEGS_X = 145
    const val LEGS_Y = 256
    const val LEGS_W = 160
    const val LEGS_H = 92

    const val FX_X = 95
    const val FX_Y = 98
    const val FX_W = 260
    const val FX_H = 250

    data class RobotBitmaps(
        val head: Bitmap,
        val body: Bitmap,
        val armLeft: Bitmap,
        val armRight: Bitmap,
        val legs: Bitmap,
        val fx: Bitmap
    ) {
        fun recycleAll() {
            head.recycle()
            body.recycle()
            armLeft.recycle()
            armRight.recycle()
            legs.recycle()
            fx.recycle()
        }
    }

    data class RobotPngAssets(
        val headPng: ByteArray,
        val bodyPng: ByteArray,
        val armLeftPng: ByteArray,
        val armRightPng: ByteArray,
        val legsPng: ByteArray,
        val fxPng: ByteArray
    )

    private data class Palette(
        val hi: Int,
        val mid: Int,
        val dark: Int,
        val joint: Int,
        val accent: Int,
        val glowSoft: Int,
        val outline: Int = 0xFF090D16.toInt()
    )

    private fun paletteFor(spec: WatchFaceSpec): Palette {
        val armor = spec.robotArmor
        val accent = parseColorSafe(spec.accentColorHex, 0xFF38BDF8.toInt())
        return Palette(
            hi = parseColorSafe(armor.highlightHex, 0xFFF1F5F9.toInt()),
            mid = parseColorSafe(armor.primaryHex, 0xFF94A3B8.toInt()),
            dark = parseColorSafe(armor.shadowHex, 0xFF334155.toInt()),
            joint = parseColorSafe(armor.jointHex, 0xFF1E293B.toInt()),
            accent = accent,
            glowSoft = (accent and 0x00FFFFFF) or 0x66000000
        )
    }

    fun renderBitmaps(spec: WatchFaceSpec): RobotBitmaps {
        val pal = paletteFor(spec)
        return RobotBitmaps(
            head = Bitmap.createBitmap(HEAD_W, HEAD_H, Bitmap.Config.ARGB_8888).apply {
                drawHead(Canvas(this), spec.robotHead, pal)
            },
            body = Bitmap.createBitmap(BODY_W, BODY_H, Bitmap.Config.ARGB_8888).apply {
                drawBody(Canvas(this), spec.robotBody, pal)
            },
            armLeft = Bitmap.createBitmap(ARM_W, ARM_H, Bitmap.Config.ARGB_8888).apply {
                drawArm(Canvas(this), spec.robotArms, pal, isRight = false)
            },
            armRight = Bitmap.createBitmap(ARM_W, ARM_H, Bitmap.Config.ARGB_8888).apply {
                drawArm(Canvas(this), spec.robotArms, pal, isRight = true)
            },
            legs = Bitmap.createBitmap(LEGS_W, LEGS_H, Bitmap.Config.ARGB_8888).apply {
                drawLegs(Canvas(this), spec.robotLegs, pal)
            },
            fx = Bitmap.createBitmap(FX_W, FX_H, Bitmap.Config.ARGB_8888).apply {
                drawFxGlow(Canvas(this), spec, pal)
            }
        )
    }

    fun renderPngAssets(spec: WatchFaceSpec): RobotPngAssets {
        if (!spec.robotEnabled) {
            val tiny = transparent1x1Png()
            return RobotPngAssets(tiny, tiny, tiny, tiny, tiny, tiny)
        }
        val bmps = renderBitmaps(spec)
        return try {
            RobotPngAssets(
                headPng = toPng(bmps.head),
                bodyPng = toPng(bmps.body),
                armLeftPng = toPng(bmps.armLeft),
                armRightPng = toPng(bmps.armRight),
                legsPng = toPng(bmps.legs),
                fxPng = toPng(bmps.fx)
            )
        } finally {
            bmps.recycleAll()
        }
    }

    /**
     * Renders the assembled, live-animated robot onto a 450×450 watch face canvas
     * using the exact same motion curves as [WffXmlGenerator].
     */
    fun drawRobotLive(
        canvas: Canvas,
        spec: WatchFaceSpec,
        bitmaps: RobotBitmaps?,
        ambientMode: Boolean,
        second: Float
    ) {
        if (!spec.robotEnabled) return
        val ownBitmaps = if (bitmaps == null) renderBitmaps(spec) else null
        val b = bitmaps ?: ownBitmaps!!
        try {
            val t = second.toDouble()
            val (bobY, headDeg, leftArmDeg, rightArmDeg, legsY, fxAlpha) = when {
                ambientMode -> AnimPose(0f, 0f, 0f, 0f, 0f, 95)
                spec.robotAnim == RobotAnimMode.IDLE_BREATHE -> AnimPose(
                    bobY = (sin(t * 2.094) * 3.0).toFloat(),
                    headDeg = (sin(t * 1.571) * 5.0).toFloat(),
                    leftArmDeg = (sin(t * 2.094) * 9.0).toFloat(),
                    rightArmDeg = (-sin(t * 2.094) * 9.0).toFloat(),
                    legsY = (sin(t * 2.094) * 1.2).toFloat(),
                    fxAlpha = (205 + sin(t * 3.1416) * 50).toInt().coerceIn(130, 255)
                )
                spec.robotAnim == RobotAnimMode.HAPPY_WAVE -> AnimPose(
                    bobY = (sin(t * 3.1416) * 4.0).toFloat(),
                    headDeg = (sin(t * 3.1416) * 8.0).toFloat(),
                    leftArmDeg = (8.0 + sin(t * 3.1416) * 6.0).toFloat(),
                    rightArmDeg = (-125.0 + sin(t * 6.2832) * 22.0).toFloat(),
                    legsY = (sin(t * 3.1416) * 1.8).toFloat(),
                    fxAlpha = (210 + sin(t * 4.188) * 45).toInt().coerceIn(140, 255)
                )
                spec.robotAnim == RobotAnimMode.GYRO_TILT -> AnimPose(
                    bobY = (sin(t * 1.8) * 2.5).toFloat(),
                    headDeg = (sin(t * 1.2) * 10.0).toFloat(),
                    leftArmDeg = (sin(t * 1.2) * 14.0).toFloat(),
                    rightArmDeg = (sin(t * 1.2) * 14.0).toFloat(),
                    legsY = 0f,
                    fxAlpha = (210 + sin(t * 2.6) * 40).toInt().coerceIn(140, 255)
                )
                else -> AnimPose( // POWER_HOVER
                    bobY = (sin(t * 2.618) * 7.5).toFloat(),
                    headDeg = (sin(t * 1.309) * 4.0).toFloat(),
                    leftArmDeg = (16.0 + sin(t * 2.618) * 10.0).toFloat(),
                    rightArmDeg = (-16.0 - sin(t * 2.618) * 10.0).toFloat(),
                    legsY = (sin(t * 2.618) * 7.5).toFloat(),
                    fxAlpha = (195 + sin(t * 6.2832) * 60).toInt().coerceIn(120, 255)
                )
            }

            val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = if (ambientMode) 115 else 255
            }

            // 1. Legs
            canvas.drawBitmap(b.legs, LEGS_X.toFloat(), LEGS_Y + legsY, basePaint)

            // 2. Left Arm (pivoted at shoulder)
            canvas.save()
            val lpx = ARM_LEFT_X + ARM_W * ARM_LEFT_PIVOT_X
            val lpy = ARM_LEFT_Y + bobY + ARM_H * ARM_PIVOT_Y
            canvas.rotate(leftArmDeg, lpx, lpy)
            canvas.drawBitmap(b.armLeft, ARM_LEFT_X.toFloat(), ARM_LEFT_Y + bobY, basePaint)
            canvas.restore()

            // 3. Right Arm (pivoted at shoulder)
            canvas.save()
            val rpx = ARM_RIGHT_X + ARM_W * ARM_RIGHT_PIVOT_X
            val rpy = ARM_RIGHT_Y + bobY + ARM_H * ARM_PIVOT_Y
            canvas.rotate(rightArmDeg, rpx, rpy)
            canvas.drawBitmap(b.armRight, ARM_RIGHT_X.toFloat(), ARM_RIGHT_Y + bobY, basePaint)
            canvas.restore()

            // 4. Body / Torso
            canvas.drawBitmap(b.body, BODY_X.toFloat(), BODY_Y + bobY, basePaint)

            // 5. Head (pivoted at neck)
            canvas.save()
            val hpx = HEAD_X + HEAD_W * HEAD_PIVOT_X
            val hpy = HEAD_Y + bobY + HEAD_H * HEAD_PIVOT_Y
            canvas.rotate(headDeg, hpx, hpy)
            canvas.drawBitmap(b.head, HEAD_X.toFloat(), HEAD_Y + bobY, basePaint)
            canvas.restore()

            // 6. Glowing FX Overlay
            val fxPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = fxAlpha
            }
            canvas.drawBitmap(b.fx, FX_X.toFloat(), FX_Y + bobY, fxPaint)
        } finally {
            ownBitmaps?.recycleAll()
        }
    }

    private data class AnimPose(
        val bobY: Float,
        val headDeg: Float,
        val leftArmDeg: Float,
        val rightArmDeg: Float,
        val legsY: Float,
        val fxAlpha: Int
    )

    // ==================== HEAD RENDERERS (130 x 104, neck bottom at y=92) ====================

    private fun drawHead(c: Canvas, style: RobotHeadStyle, p: Palette) {
        val stroke = outlinePaint(p, 2.4f)
        // Neck piston connecting smoothly into body collar
        val neckRect = RectF(50f, 80f, 80f, 98f)
        c.drawRoundRect(neckRect, 6f, 6f, solidPaint(p.joint))
        c.drawLine(58f, 82f, 58f, 96f, strokePaint(p.mid, 2f))
        c.drawLine(72f, 82f, 72f, 96f, strokePaint(p.mid, 2f))
        c.drawRoundRect(neckRect, 6f, 6f, stroke)

        when (style) {
            RobotHeadStyle.CLASSIC_VISOR -> {
                // Top antenna
                c.drawLine(65f, 12f, 65f, 30f, strokePaint(p.hi, 3.5f))
                c.drawCircle(65f, 10f, 6.5f, solidPaint(p.accent))
                c.drawCircle(65f, 10f, 6.5f, stroke)
                // Side ear pods
                c.drawRoundRect(RectF(14f, 44f, 28f, 72f), 6f, 6f, metalPaint(14f, 44f, 28f, 72f, p))
                c.drawRoundRect(RectF(102f, 44f, 116f, 72f), 6f, 6f, metalPaint(102f, 44f, 116f, 72f, p))
                c.drawRoundRect(RectF(14f, 44f, 28f, 72f), 6f, 6f, stroke)
                c.drawRoundRect(RectF(102f, 44f, 116f, 72f), 6f, 6f, stroke)
                // Main rounded helmet
                val headRect = RectF(24f, 26f, 106f, 86f)
                c.drawRoundRect(headRect, 22f, 22f, metalPaint(24f, 26f, 106f, 86f, p))
                c.drawRoundRect(headRect, 22f, 22f, stroke)
                // Specular highlight bar
                c.drawRoundRect(RectF(36f, 31f, 94f, 38f), 4f, 4f, solidPaint(0x55FFFFFF))
                // Recessed visor
                val visor = RectF(32f, 44f, 98f, 68f)
                c.drawRoundRect(visor, 10f, 10f, solidPaint(0xFF070B14.toInt()))
                c.drawRoundRect(visor, 10f, 10f, strokePaint(p.accent, 2f))
                // Glowing twin eyes
                c.drawCircle(49f, 56f, 7.5f, solidPaint(p.accent))
                c.drawCircle(81f, 56f, 7.5f, solidPaint(p.accent))
                c.drawCircle(47f, 53.5f, 2.5f, solidPaint(Color.WHITE))
                c.drawCircle(79f, 53.5f, 2.5f, solidPaint(Color.WHITE))
                // Chin grille
                for (i in 0..3) {
                    val gx = 48f + i * 11f
                    c.drawLine(gx, 74f, gx, 80f, strokePaint(p.dark, 2.5f))
                }
            }
            RobotHeadStyle.MECH_COMMANDER -> {
                // Angular Gundam-inspired armored helm
                val helm = Path().apply {
                    moveTo(30f, 32f); lineTo(65f, 20f); lineTo(100f, 32f)
                    lineTo(108f, 68f); lineTo(88f, 86f); lineTo(42f, 86f); lineTo(22f, 68f); close()
                }
                c.drawPath(helm, metalPaint(22f, 20f, 108f, 86f, p))
                c.drawPath(helm, stroke)
                // Side cheek vents
                c.drawLine(28f, 58f, 36f, 62f, strokePaint(p.joint, 3f))
                c.drawLine(102f, 58f, 94f, 62f, strokePaint(p.joint, 3f))
                // Fierce slanted visor slit
                val visor = Path().apply {
                    moveTo(34f, 48f); lineTo(65f, 54f); lineTo(96f, 48f)
                    lineTo(92f, 62f); lineTo(65f, 65f); lineTo(38f, 62f); close()
                }
                c.drawPath(visor, solidPaint(0xFF060A12.toInt()))
                // Glowing slanted optics
                val eyeL = Path().apply { moveTo(39f, 52f); lineTo(58f, 56f); lineTo(55f, 62f); lineTo(41f, 59f); close() }
                val eyeR = Path().apply { moveTo(91f, 52f); lineTo(72f, 56f); lineTo(75f, 62f); lineTo(89f, 59f); close() }
                c.drawPath(eyeL, solidPaint(p.accent))
                c.drawPath(eyeR, solidPaint(p.accent))
                // Iconic V-Fin crest!
                val vfin = Path().apply {
                    moveTo(65f, 38f); lineTo(18f, 10f); lineTo(24f, 22f); lineTo(65f, 46f)
                    lineTo(106f, 22f); lineTo(112f, 10f); close()
                }
                c.drawPath(vfin, solidPaint(p.accent))
                c.drawPath(vfin, stroke)
                // Forehead sensor jewel
                c.drawRect(60f, 24f, 70f, 36f, solidPaint(Color.WHITE))
                // Chin guard
                val chin = Path().apply { moveTo(54f, 74f); lineTo(76f, 74f); lineTo(72f, 86f); lineTo(58f, 86f); close() }
                c.drawPath(chin, solidPaint(p.accent))
                c.drawPath(chin, stroke)
            }
            RobotHeadStyle.CYCLOPS_DOME -> {
                // Sleek domed astro-droid head
                val dome = RectF(24f, 20f, 106f, 88f)
                c.drawArc(dome, 180f, 180f, true, metalPaint(24f, 20f, 106f, 88f, p))
                c.drawRoundRect(RectF(24f, 52f, 106f, 84f), 10f, 10f, metalPaint(24f, 52f, 106f, 84f, p))
                c.drawArc(dome, 180f, 180f, false, stroke)
                c.drawRoundRect(RectF(24f, 52f, 106f, 84f), 10f, 10f, stroke)
                // Accent collar band
                c.drawRect(26f, 70f, 104f, 78f, solidPaint(p.accent))
                // Side telemetry dish
                c.drawLine(104f, 54f, 118f, 44f, strokePaint(p.hi, 3f))
                c.drawCircle(119f, 42f, 6f, solidPaint(p.accent))
                c.drawCircle(119f, 42f, 6f, stroke)
                // Giant Cyclops optical lens
                c.drawCircle(65f, 50f, 20f, solidPaint(p.joint))
                c.drawCircle(65f, 50f, 20f, stroke)
                c.drawCircle(65f, 50f, 15f, solidPaint(0xFF040810.toInt()))
                c.drawCircle(65f, 50f, 11f, solidPaint(p.accent))
                c.drawCircle(65f, 50f, 5f, solidPaint(Color.WHITE))
                c.drawCircle(59f, 44f, 3f, solidPaint(0xCCFFFFFF.toInt()))
            }
            RobotHeadStyle.CYBER_NINJA -> {
                // Swept aerodynamic stealth horns
                val leftHorn = Path().apply { moveTo(34f, 36f); lineTo(12f, 14f); lineTo(48f, 26f); close() }
                val rightHorn = Path().apply { moveTo(96f, 36f); lineTo(118f, 14f); lineTo(82f, 26f); close() }
                c.drawPath(leftHorn, solidPaint(p.dark)); c.drawPath(leftHorn, stroke)
                c.drawPath(rightHorn, solidPaint(p.dark)); c.drawPath(rightHorn, stroke)
                // Sleek ninja hood silhouette
                val hood = Path().apply {
                    moveTo(65f, 18f); lineTo(102f, 36f); lineTo(98f, 76f)
                    lineTo(65f, 90f); lineTo(32f, 76f); lineTo(28f, 36f); close()
                }
                c.drawPath(hood, metalPaint(28f, 18f, 102f, 90f, p))
                c.drawPath(hood, stroke)
                // Face mask wrap
                val mask = Path().apply {
                    moveTo(34f, 58f); lineTo(65f, 64f); lineTo(96f, 58f)
                    lineTo(92f, 76f); lineTo(65f, 88f); lineTo(38f, 76f); close()
                }
                c.drawPath(mask, solidPaint(p.joint))
                c.drawPath(mask, stroke)
                // Razor-sharp glowing optical visor
                val slit = Path().apply {
                    moveTo(34f, 46f); lineTo(65f, 54f); lineTo(96f, 46f)
                    lineTo(90f, 56f); lineTo(65f, 61f); lineTo(40f, 56f); close()
                }
                c.drawPath(slit, solidPaint(p.accent))
                c.drawLine(42f, 50f, 65f, 56f, strokePaint(Color.WHITE, 2f))
                c.drawLine(88f, 50f, 65f, 56f, strokePaint(Color.WHITE, 2f))
            }
            RobotHeadStyle.TV_RETRO -> {
                // Bunny-ear antennas
                c.drawLine(50f, 28f, 34f, 8f, strokePaint(p.hi, 3f))
                c.drawLine(80f, 28f, 96f, 8f, strokePaint(p.hi, 3f))
                c.drawCircle(34f, 8f, 4.5f, solidPaint(p.accent))
                c.drawCircle(96f, 8f, 4.5f, solidPaint(p.accent))
                // Chunky retro CRT casing
                val box = RectF(18f, 26f, 112f, 86f)
                c.drawRoundRect(box, 14f, 14f, metalPaint(18f, 26f, 112f, 86f, p))
                c.drawRoundRect(box, 14f, 14f, stroke)
                // Recessed CRT glass screen
                val crt = RectF(28f, 35f, 92f, 77f)
                c.drawRoundRect(crt, 10f, 10f, solidPaint(0xFF06111B.toInt()))
                c.drawRoundRect(crt, 10f, 10f, strokePaint(p.accent, 2f))
                // Charming happy digital eyes ^ ^ + smile
                val eyePaint = strokePaint(p.accent, 4f)
                c.drawArc(RectF(36f, 44f, 54f, 62f), 200f, 140f, false, eyePaint)
                c.drawArc(RectF(66f, 44f, 84f, 62f), 200f, 140f, false, eyePaint)
                c.drawArc(RectF(49f, 54f, 71f, 70f), 15f, 150f, false, strokePaint(Color.WHITE, 3f))
                // Side tuning dials
                c.drawCircle(102f, 46f, 5f, solidPaint(p.joint)); c.drawCircle(102f, 46f, 2f, solidPaint(p.accent))
                c.drawCircle(102f, 62f, 5f, solidPaint(p.joint)); c.drawCircle(102f, 62f, 2f, solidPaint(p.hi))
                c.drawLine(98f, 74f, 106f, 74f, strokePaint(p.joint, 2f))
            }
            RobotHeadStyle.CROWN_TITAN -> {
                // Twin fortress crown horns
                val hornL = Path().apply { moveTo(24f, 44f); lineTo(10f, 16f); lineTo(34f, 28f); close() }
                val hornR = Path().apply { moveTo(106f, 44f); lineTo(120f, 16f); lineTo(96f, 28f); close() }
                c.drawPath(hornL, solidPaint(p.accent)); c.drawPath(hornL, stroke)
                c.drawPath(hornR, solidPaint(p.accent)); c.drawPath(hornR, stroke)
                // Heavy armored juggernaut brow + jaw
                val skull = Path().apply {
                    moveTo(28f, 24f); lineTo(102f, 24f); lineTo(110f, 52f)
                    lineTo(96f, 86f); lineTo(34f, 86f); lineTo(20f, 52f); close()
                }
                c.drawPath(skull, metalPaint(20f, 24f, 110f, 86f, p))
                c.drawPath(skull, stroke)
                // Center crown ridge
                c.drawRect(58f, 16f, 72f, 44f, solidPaint(p.hi))
                c.drawRect(58f, 16f, 72f, 44f, stroke)
                // 3-point glowing visor array
                c.drawRoundRect(RectF(32f, 46f, 98f, 62f), 5f, 5f, solidPaint(0xFF050810.toInt()))
                c.drawCircle(44f, 54f, 4.5f, solidPaint(p.accent))
                c.drawRect(55f, 49f, 75f, 59f, solidPaint(p.accent))
                c.drawCircle(86f, 54f, 4.5f, solidPaint(p.accent))
                // Heavy armored mouth grille
                c.drawRoundRect(RectF(42f, 68f, 88f, 82f), 4f, 4f, solidPaint(p.joint))
                for (i in 0..4) {
                    val x = 48f + i * 8.5f
                    c.drawLine(x, 70f, x, 80f, strokePaint(p.hi, 2f))
                }
            }
        }
    }

    // ==================== BODY / TORSO RENDERERS (140 x 108) ====================

    private fun drawBody(c: Canvas, style: RobotBodyStyle, p: Palette) {
        val stroke = outlinePaint(p, 2.5f)
        // Universal waist actuator & pelvis block
        val waist = RectF(46f, 84f, 94f, 104f)
        c.drawRoundRect(waist, 8f, 8f, solidPaint(p.joint))
        c.drawRoundRect(waist, 8f, 8f, stroke)
        c.drawRect(56f, 90f, 84f, 98f, solidPaint(p.accent))

        when (style) {
            RobotBodyStyle.ARC_REACTOR -> {
                // Sculpted metallic chest armor
                val chest = Path().apply {
                    moveTo(20f, 14f); lineTo(120f, 14f); lineTo(114f, 64f)
                    lineTo(96f, 88f); lineTo(44f, 88f); lineTo(26f, 64f); close()
                }
                c.drawPath(chest, metalPaint(20f, 14f, 120f, 88f, p))
                c.drawPath(chest, stroke)
                // Collar bevel
                c.drawRoundRect(RectF(46f, 8f, 94f, 20f), 6f, 6f, solidPaint(p.dark))
                c.drawRoundRect(RectF(46f, 8f, 94f, 20f), 6f, 6f, stroke)
                // Rib seam lines
                c.drawLine(30f, 44f, 48f, 52f, strokePaint(p.dark, 2.5f))
                c.drawLine(110f, 44f, 92f, 52f, strokePaint(p.dark, 2.5f))
                c.drawLine(34f, 62f, 50f, 68f, strokePaint(p.dark, 2.5f))
                c.drawLine(106f, 62f, 90f, 68f, strokePaint(p.dark, 2.5f))
                // Glowing Arc Reactor core
                c.drawCircle(70f, 48f, 21f, solidPaint(p.joint))
                c.drawCircle(70f, 48f, 21f, stroke)
                c.drawCircle(70f, 48f, 15f, solidPaint(p.accent))
                c.drawCircle(70f, 48f, 8f, solidPaint(Color.WHITE))
                // Core segments
                for (i in 0 until 6) {
                    val a = i * PI / 3.0
                    c.drawLine(
                        (70 + cos(a) * 9).toFloat(), (48 + sin(a) * 9).toFloat(),
                        (70 + cos(a) * 16).toFloat(), (48 + sin(a) * 16).toFloat(),
                        strokePaint(p.joint, 2f)
                    )
                }
            }
            RobotBodyStyle.HEAVY_ARMOR -> {
                // Broad shoulder pauldrons
                c.drawRoundRect(RectF(6f, 8f, 40f, 44f), 10f, 10f, metalPaint(6f, 8f, 40f, 44f, p))
                c.drawRoundRect(RectF(100f, 8f, 134f, 44f), 10f, 10f, metalPaint(100f, 8f, 134f, 44f, p))
                c.drawRoundRect(RectF(6f, 8f, 40f, 44f), 10f, 10f, stroke)
                c.drawRoundRect(RectF(100f, 8f, 134f, 44f), 10f, 10f, stroke)
                // Main fortress torso
                val torso = RectF(22f, 14f, 118f, 88f)
                c.drawRoundRect(torso, 12f, 12f, metalPaint(22f, 14f, 118f, 88f, p))
                c.drawRoundRect(torso, 12f, 12f, stroke)
                // Twin armored pectoral plates
                c.drawRoundRect(RectF(30f, 22f, 66f, 52f), 6f, 6f, solidPaint(p.dark))
                c.drawRoundRect(RectF(74f, 22f, 110f, 52f), 6f, 6f, solidPaint(p.dark))
                // Glowing chest vents
                c.drawRect(36f, 32f, 60f, 40f, solidPaint(p.accent))
                c.drawRect(80f, 32f, 104f, 40f, solidPaint(p.accent))
                // Abdominal armor slats
                for (r in 0..2) {
                    val ry = 58f + r * 9f
                    c.drawRoundRect(RectF(42f, ry, 98f, ry + 6f), 3f, 3f, solidPaint(p.joint))
                }
            }
            RobotBodyStyle.RETRO_CONSOLE -> {
                val box = RectF(20f, 12f, 120f, 88f)
                c.drawRoundRect(box, 14f, 14f, metalPaint(20f, 12f, 120f, 88f, p))
                c.drawRoundRect(box, 14f, 14f, stroke)
                // Corner rivets
                for ((rx, ry) in listOf(28f to 20f, 112f to 20f, 28f to 80f, 112f to 80f)) {
                    c.drawCircle(rx, ry, 3f, solidPaint(p.joint))
                }
                // Recessed console plate
                val panel = RectF(32f, 22f, 108f, 76f)
                c.drawRoundRect(panel, 8f, 8f, solidPaint(0xFF0A1220.toInt()))
                c.drawRoundRect(panel, 8f, 8f, strokePaint(p.dark, 2f))
                // Analog gauge + needle
                c.drawArc(RectF(40f, 28f, 74f, 62f), 190f, 160f, false, strokePaint(p.accent, 3f))
                c.drawLine(57f, 48f, 68f, 34f, strokePaint(Color.WHITE, 2.5f))
                // 3 Glowing status buttons
                c.drawCircle(86f, 35f, 5f, solidPaint(0xFF22C55E.toInt()))
                c.drawCircle(98f, 35f, 5f, solidPaint(0xFFF59E0B.toInt()))
                c.drawCircle(92f, 48f, 5f, solidPaint(p.accent))
                // Bottom speaker bars
                for (i in 0..4) {
                    val sx = 42f + i * 14f
                    c.drawLine(sx, 62f, sx, 70f, strokePaint(p.mid, 3f))
                }
            }
            RobotBodyStyle.STEALTH_CARBON -> {
                // Sleek V-taper stealth chest
                val vChest = Path().apply {
                    moveTo(14f, 14f); lineTo(126f, 14f); lineTo(106f, 72f)
                    lineTo(86f, 88f); lineTo(54f, 88f); lineTo(34f, 72f); close()
                }
                c.drawPath(vChest, metalPaint(14f, 14f, 126f, 88f, p))
                c.drawPath(vChest, stroke)
                // Glowing angular chevron core lines
                val chev = Path().apply {
                    moveTo(34f, 32f); lineTo(70f, 52f); lineTo(106f, 32f)
                }
                c.drawPath(chev, strokePaint(p.accent, 4.5f))
                val chev2 = Path().apply {
                    moveTo(46f, 54f); lineTo(70f, 68f); lineTo(94f, 54f)
                }
                c.drawPath(chev2, strokePaint(p.accent, 3f))
                // Diamond core gem
                val gem = Path().apply {
                    moveTo(70f, 22f); lineTo(82f, 34f); lineTo(70f, 46f); lineTo(58f, 34f); close()
                }
                c.drawPath(gem, solidPaint(Color.WHITE))
                c.drawPath(gem, strokePaint(p.accent, 2.5f))
            }
            RobotBodyStyle.JETPACK_AERO -> {
                // Twin jetpack stabilizer winglets peeking behind shoulders
                val wingL = Path().apply { moveTo(26f, 22f); lineTo(4f, 6f); lineTo(8f, 48f); lineTo(28f, 54f); close() }
                val wingR = Path().apply { moveTo(114f, 22f); lineTo(136f, 6f); lineTo(132f, 48f); lineTo(112f, 54f); close() }
                c.drawPath(wingL, solidPaint(p.accent)); c.drawPath(wingL, stroke)
                c.drawPath(wingR, solidPaint(p.accent)); c.drawPath(wingR, stroke)
                // Streamlined oval aerospace torso
                val oval = RectF(22f, 12f, 118f, 88f)
                c.drawRoundRect(oval, 32f, 26f, metalPaint(22f, 12f, 118f, 88f, p))
                c.drawRoundRect(oval, 32f, 26f, stroke)
                // Flight harness straps
                c.drawLine(42f, 16f, 52f, 84f, strokePaint(p.joint, 5f))
                c.drawLine(98f, 16f, 88f, 84f, strokePaint(p.joint, 5f))
                // Central cockpit horizon badge
                c.drawCircle(70f, 48f, 15f, solidPaint(0xFF07101E.toInt()))
                c.drawCircle(70f, 48f, 15f, strokePaint(p.accent, 2.5f))
                c.drawLine(58f, 48f, 82f, 48f, strokePaint(p.accent, 3f))
                c.drawCircle(70f, 48f, 4f, solidPaint(Color.WHITE))
            }
            RobotBodyStyle.BATTERY_TANK -> {
                val frame = RectF(20f, 12f, 120f, 88f)
                c.drawRoundRect(frame, 12f, 12f, metalPaint(20f, 12f, 120f, 88f, p))
                c.drawRoundRect(frame, 12f, 12f, stroke)
                // Recessed plasma tube chamber
                val chamber = RectF(46f, 20f, 94f, 80f)
                c.drawRoundRect(chamber, 12f, 12f, solidPaint(0xFF060C18.toInt()))
                // Glowing plasma fluid fill
                c.drawRoundRect(RectF(52f, 28f, 88f, 74f), 8f, 8f, solidPaint(p.accent))
                c.drawRoundRect(RectF(57f, 32f, 65f, 70f), 4f, 4f, solidPaint(0x88FFFFFF.toInt()))
                // Protective roll-cage bars
                for (y in listOf(36f, 50f, 64f)) {
                    c.drawLine(46f, y, 94f, y, strokePaint(p.joint, 4f))
                }
                c.drawRoundRect(chamber, 12f, 12f, stroke)
                // Side cooling fins
                for (y in listOf(26f, 40f, 54f, 68f)) {
                    c.drawLine(26f, y, 40f, y, strokePaint(p.dark, 3f))
                    c.drawLine(100f, y, 114f, y, strokePaint(p.dark, 3f))
                }
            }
        }
    }

    // ==================== ARM RENDERERS (90 x 128, shoulder pivot at (74,20) for left; mirrored for right) ====================

    private fun drawArm(c: Canvas, style: RobotArmStyle, p: Palette, isRight: Boolean) {
        c.save()
        if (isRight) {
            c.scale(-1f, 1f, ARM_W / 2f, ARM_H / 2f)
        }
        val stroke = outlinePaint(p, 2.3f)
        val sx = 72f // shoulder joint X (left arm)
        val sy = 21f // shoulder joint Y

        // Shoulder joint sphere
        c.drawCircle(sx, sy, 13f, metalPaint(sx - 13f, sy - 13f, sx + 13f, sy + 13f, p))
        c.drawCircle(sx, sy, 13f, stroke)
        c.drawCircle(sx, sy, 5f, solidPaint(p.accent))

        when (style) {
            RobotArmStyle.CLASSIC_CLAW -> {
                // Upper arm + elbow + forearm
                c.drawLine(sx - 6f, sy + 8f, 44f, 56f, strokePaint(p.joint, 14f))
                c.drawLine(sx - 6f, sy + 8f, 44f, 56f, strokePaint(p.mid, 8f))
                c.drawCircle(44f, 56f, 10f, solidPaint(p.dark)); c.drawCircle(44f, 56f, 10f, stroke)
                c.drawLine(44f, 62f, 40f, 94f, strokePaint(p.mid, 14f))
                c.drawLine(44f, 62f, 40f, 94f, strokePaint(p.hi, 4f))
                // Dual pincer claw
                val clawL = Path().apply { moveTo(32f, 92f); quadTo(18f, 106f, 30f, 122f); lineTo(36f, 114f); quadTo(28f, 105f, 38f, 94f); close() }
                val clawR = Path().apply { moveTo(48f, 92f); quadTo(62f, 106f, 50f, 122f); lineTo(44f, 114f); quadTo(52f, 105f, 42f, 94f); close() }
                c.drawPath(clawL, solidPaint(p.accent)); c.drawPath(clawL, stroke)
                c.drawPath(clawR, solidPaint(p.accent)); c.drawPath(clawR, stroke)
            }
            RobotArmStyle.MECH_BLASTER -> {
                // Armored bicep
                c.drawRoundRect(RectF(42f, 24f, 68f, 60f), 8f, 8f, metalPaint(42f, 24f, 68f, 60f, p))
                c.drawRoundRect(RectF(42f, 24f, 68f, 60f), 8f, 8f, stroke)
                // Plasma cannon barrel forearm
                val barrel = RectF(28f, 54f, 60f, 112f)
                c.drawRoundRect(barrel, 10f, 10f, metalPaint(28f, 54f, 60f, 112f, p))
                c.drawRoundRect(barrel, 10f, 10f, stroke)
                // Glowing energy coils along cannon
                for (y in listOf(66f, 78f, 90f)) {
                    c.drawRoundRect(RectF(33f, y, 55f, y + 6f), 3f, 3f, solidPaint(p.accent))
                }
                // Glowing muzzle flare
                c.drawOval(RectF(31f, 106f, 57f, 122f), solidPaint(p.accent))
                c.drawOval(RectF(37f, 110f, 51f, 118f), solidPaint(Color.WHITE))
            }
            RobotArmStyle.HYDRAULIC_FIST -> {
                // Piston upper arm
                c.drawLine(sx - 6f, sy + 6f, 48f, 54f, strokePaint(p.hi, 6f))
                c.drawLine(sx - 14f, sy + 10f, 40f, 58f, strokePaint(p.joint, 8f))
                // Oversized power-loader forearm & fist
                val forearm = RectF(26f, 52f, 62f, 94f)
                c.drawRoundRect(forearm, 9f, 9f, metalPaint(26f, 52f, 62f, 94f, p))
                c.drawRoundRect(forearm, 9f, 9f, stroke)
                c.drawRect(30f, 66f, 58f, 74f, solidPaint(p.accent))
                // Heavy blocky mechanical fist
                val fist = RectF(22f, 90f, 62f, 120f)
                c.drawRoundRect(fist, 10f, 10f, metalPaint(22f, 90f, 62f, 120f, p))
                c.drawRoundRect(fist, 10f, 10f, stroke)
                for (kx in listOf(32f, 42f, 52f)) {
                    c.drawLine(kx, 106f, kx, 119f, strokePaint(p.joint, 2.5f))
                }
            }
            RobotArmStyle.LASER_BLADE -> {
                // Sleek cybernetic arm
                c.drawLine(sx - 4f, sy + 8f, 46f, 64f, strokePaint(p.dark, 15f))
                c.drawLine(sx - 4f, sy + 8f, 46f, 64f, strokePaint(p.mid, 9f))
                c.drawRoundRect(RectF(34f, 60f, 56f, 92f), 8f, 8f, metalPaint(34f, 60f, 56f, 92f, p))
                c.drawRoundRect(RectF(34f, 60f, 56f, 92f), 8f, 8f, stroke)
                // Glowing plasma energy blade extending down & outward
                val blade = Path().apply {
                    moveTo(36f, 70f); lineTo(16f, 118f); lineTo(34f, 126f); lineTo(46f, 88f); close()
                }
                c.drawPath(blade, solidPaint(p.accent))
                val coreBlade = Path().apply {
                    moveTo(36f, 76f); lineTo(23f, 115f); lineTo(32f, 119f); lineTo(42f, 86f); close()
                }
                c.drawPath(coreBlade, solidPaint(Color.WHITE))
            }
            RobotArmStyle.TENTACLE_FLEX -> {
                // Articulated ribbed flex segments
                val pts = listOf(64f to 34f, 54f to 48f, 44f to 62f, 38f to 78f, 40f to 94f)
                pts.forEachIndexed { idx, (px, py) ->
                    val r = 10f - idx * 0.5f
                    c.drawCircle(px, py, r, metalPaint(px - r, py - r, px + r, py + r, p))
                    c.drawCircle(px, py, r, stroke)
                    if (idx % 2 == 1) c.drawCircle(px, py, 3f, solidPaint(p.accent))
                }
                // Tri-prong magnetic emitter tip
                c.drawCircle(42f, 108f, 9f, solidPaint(p.joint))
                c.drawCircle(42f, 108f, 5f, solidPaint(p.accent))
                c.drawLine(34f, 114f, 28f, 124f, strokePaint(p.hi, 3f))
                c.drawLine(42f, 116f, 42f, 126f, strokePaint(p.accent, 3f))
                c.drawLine(50f, 114f, 56f, 124f, strokePaint(p.hi, 3f))
            }
            RobotArmStyle.SHIELD_KNIGHT -> {
                // Armored arm + angular Aegis forearm shield
                c.drawLine(sx - 6f, sy + 8f, 48f, 54f, strokePaint(p.joint, 14f))
                val shield = Path().apply {
                    moveTo(22f, 44f); lineTo(58f, 40f); lineTo(62f, 94f)
                    lineTo(40f, 122f); lineTo(18f, 94f); close()
                }
                c.drawPath(shield, metalPaint(18f, 40f, 62f, 122f, p))
                c.drawPath(shield, stroke)
                val trim = Path().apply {
                    moveTo(28f, 52f); lineTo(52f, 50f); lineTo(54f, 90f)
                    lineTo(40f, 110f); lineTo(26f, 90f); close()
                }
                c.drawPath(trim, strokePaint(p.accent, 3f))
                c.drawCircle(40f, 76f, 6f, solidPaint(p.accent))
            }
        }
        c.restore()
    }

    // ==================== LEG RENDERERS (160 x 92, hips at y=6) ====================

    private fun drawLegs(c: Canvas, style: RobotLegStyle, p: Palette) {
        val stroke = outlinePaint(p, 2.4f)
        when (style) {
            RobotLegStyle.STANDARD_MECH -> {
                for (side in listOf(-1f, 1f)) {
                    val cx = 80f + side * 28f
                    // Thigh
                    c.drawRoundRect(RectF(cx - 12f, 6f, cx + 12f, 40f), 7f, 7f, metalPaint(cx - 12f, 6f, cx + 12f, 40f, p))
                    c.drawRoundRect(RectF(cx - 12f, 6f, cx + 12f, 40f), 7f, 7f, stroke)
                    // Knee hub
                    c.drawCircle(cx, 42f, 9f, solidPaint(p.joint)); c.drawCircle(cx, 42f, 4f, solidPaint(p.accent))
                    // Armored shin / greave
                    c.drawRoundRect(RectF(cx - 14f, 46f, cx + 14f, 76f), 6f, 6f, metalPaint(cx - 14f, 46f, cx + 14f, 76f, p))
                    c.drawRoundRect(RectF(cx - 14f, 46f, cx + 14f, 76f), 6f, 6f, stroke)
                    // Heavy stabilizer boot
                    val bootLeft = if (side < 0) cx - 22f else cx - 14f
                    val bootRight = if (side < 0) cx + 14f else cx + 22f
                    c.drawRoundRect(RectF(bootLeft, 72f, bootRight, 88f), 7f, 7f, solidPaint(p.dark))
                    c.drawRoundRect(RectF(bootLeft, 72f, bootRight, 88f), 7f, 7f, stroke)
                }
            }
            RobotLegStyle.JET_THRUSTERS -> {
                // Central tapered rocket skirt + twin hover pods
                val skirt = Path().apply { moveTo(46f, 4f); lineTo(114f, 4f); lineTo(104f, 42f); lineTo(56f, 42f); close() }
                c.drawPath(skirt, metalPaint(46f, 4f, 114f, 42f, p))
                c.drawPath(skirt, stroke)
                for (cx in listOf(58f, 102f)) {
                    // Thruster bell nozzle
                    val nozzle = Path().apply { moveTo(cx - 14f, 38f); lineTo(cx + 14f, 38f); lineTo(cx + 18f, 56f); lineTo(cx - 18f, 56f); close() }
                    c.drawPath(nozzle, solidPaint(p.joint)); c.drawPath(nozzle, stroke)
                    // Glowing twin plasma exhaust plumes
                    val flame = Path().apply { moveTo(cx - 12f, 56f); quadTo(cx, 92f, cx + 12f, 56f); close() }
                    c.drawPath(flame, solidPaint(p.accent))
                    val core = Path().apply { moveTo(cx - 6f, 56f); quadTo(cx, 78f, cx + 6f, 56f); close() }
                    c.drawPath(core, solidPaint(Color.WHITE))
                }
            }
            RobotLegStyle.TANK_TREADS -> {
                // Armored chassis base
                c.drawRoundRect(RectF(42f, 6f, 118f, 42f), 10f, 10f, metalPaint(42f, 6f, 118f, 42f, p))
                c.drawRoundRect(RectF(42f, 6f, 118f, 42f), 10f, 10f, stroke)
                // Wide caterpillar track loop
                val track = RectF(18f, 38f, 142f, 86f)
                c.drawRoundRect(track, 24f, 24f, solidPaint(p.joint))
                c.drawRoundRect(track, 24f, 24f, strokePaint(p.hi, 3f))
                // 4 drive wheels with glowing hubs
                for (wx in listOf(40f, 66f, 94f, 120f)) {
                    c.drawCircle(wx, 62f, 12f, solidPaint(p.dark))
                    c.drawCircle(wx, 62f, 12f, stroke)
                    c.drawCircle(wx, 62f, 5f, solidPaint(p.accent))
                }
            }
            RobotLegStyle.SPRING_BOUNCE -> {
                for (side in listOf(-1f, 1f)) {
                    val cx = 80f + side * 26f
                    // Zig-zag chrome shock coil
                    val spring = Path().apply {
                        moveTo(cx, 8f)
                        lineTo(cx - 12f, 18f); lineTo(cx + 12f, 28f)
                        lineTo(cx - 12f, 38f); lineTo(cx + 12f, 48f)
                        lineTo(cx - 12f, 58f); lineTo(cx, 68f)
                    }
                    c.drawPath(spring, strokePaint(p.joint, 7f))
                    c.drawPath(spring, strokePaint(p.hi, 3.5f))
                    // Magnetic suction boot
                    c.drawRoundRect(RectF(cx - 18f, 68f, cx + 18f, 86f), 9f, 9f, metalPaint(cx - 18f, 68f, cx + 18f, 86f, p))
                    c.drawRoundRect(RectF(cx - 18f, 68f, cx + 18f, 86f), 9f, 9f, stroke)
                    c.drawRect(cx - 12f, 80f, cx + 12f, 85f, solidPaint(p.accent))
                }
            }
            RobotLegStyle.SPIDER_WALKER -> {
                // Central spider hub
                c.drawRoundRect(RectF(52f, 6f, 108f, 34f), 12f, 12f, metalPaint(52f, 6f, 108f, 34f, p))
                c.drawRoundRect(RectF(52f, 6f, 108f, 34f), 12f, 12f, stroke)
                // 4 splayed articulated arachnid legs
                val legs = listOf(
                    Triple(56f to 20f, 20f to 36f, 10f to 82f),
                    Triple(66f to 26f, 44f to 48f, 42f to 86f),
                    Triple(94f to 26f, 116f to 48f, 118f to 86f),
                    Triple(104f to 20f, 140f to 36f, 150f to 82f)
                )
                for ((hip, knee, foot) in legs) {
                    c.drawLine(hip.first, hip.second, knee.first, knee.second, strokePaint(p.joint, 9f))
                    c.drawLine(hip.first, hip.second, knee.first, knee.second, strokePaint(p.mid, 5f))
                    c.drawLine(knee.first, knee.second, foot.first, foot.second, strokePaint(p.joint, 8f))
                    c.drawLine(knee.first, knee.second, foot.first, foot.second, strokePaint(p.hi, 4f))
                    c.drawCircle(knee.first, knee.second, 6f, solidPaint(p.accent))
                    c.drawCircle(foot.first, foot.second, 4f, solidPaint(p.accent))
                }
            }
            RobotLegStyle.MONOWHEEL -> {
                // Twin hydraulic fork struts
                c.drawLine(64f, 6f, 64f, 54f, strokePaint(p.mid, 9f))
                c.drawLine(96f, 6f, 96f, 54f, strokePaint(p.mid, 9f))
                // Central gyroscopic energy wheel
                c.drawCircle(80f, 56f, 31f, solidPaint(p.joint))
                c.drawCircle(80f, 56f, 31f, strokePaint(p.hi, 3f))
                c.drawCircle(80f, 56f, 21f, strokePaint(p.accent, 5f))
                c.drawCircle(80f, 56f, 11f, metalPaint(69f, 45f, 91f, 67f, p))
                c.drawCircle(80f, 56f, 5f, solidPaint(Color.WHITE))
            }
        }
    }

    // ==================== FX / PULSING GLOW OVERLAY (260 x 250, placed at FX_X=95, FX_Y=98) ====================

    private fun drawFxGlow(c: Canvas, spec: WatchFaceSpec, p: Palette) {
        // Soft radial aura behind/over visor eyes (center X = 225 - 95 = 130, eye Y = 154 - 98 = 56)
        drawRadialHalo(c, 130f, 56f, 42f, p.accent, 0x66)
        // Soft radial aura over chest energy core (center X = 130, core Y = 222 - 98 = 124)
        drawRadialHalo(c, 130f, 124f, 44f, p.accent, 0x70)
        // If Hover Jets legs, add glowing exhaust bloom at bottom!
        if (spec.robotLegs == RobotLegStyle.JET_THRUSTERS) {
            drawRadialHalo(c, 108f, 224f, 32f, p.accent, 0x88)
            drawRadialHalo(c, 152f, 224f, 32f, p.accent, 0x88)
        }
    }

    private fun drawRadialHalo(c: Canvas, cx: Float, cy: Float, radius: Float, rgbColor: Int, alphaHex: Int) {
        val center = (rgbColor and 0x00FFFFFF) or (alphaHex shl 24)
        val edge = rgbColor and 0x00FFFFFF
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, radius, intArrayOf(center, edge), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawCircle(cx, cy, radius, paint)
    }

    // ==================== SHARED PAINT HELPERS ====================

    private fun metalPaint(x0: Float, y0: Float, x1: Float, y1: Float, p: Palette): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                x0, y0, x1, y1,
                intArrayOf(p.hi, p.mid, p.dark),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }

    private fun solidPaint(color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }

    private fun strokePaint(color: Int, width: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
    }

    private fun outlinePaint(p: Palette, width: Float): Paint = strokePaint(p.outline, width)

    private fun parseColorSafe(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    private fun toPng(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun transparent1x1Png(): ByteArray {
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        return try {
            toPng(bmp)
        } finally {
            bmp.recycle()
        }
    }
}
