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
 * High-craft modular procedural vector renderer for WatchBeam's Individual Component Robot Builder.
 *
 * Supports independent selection of EVERY robot component:
 *  - Head Shape (6) + Eyes / Visor (7) + Head Top / Crest (7) -> `part_head.png`
 *  - Back / Shoulder Gear (7) + Torso Chassis (6) + Chest Core (7) -> `part_body.png`
 *  - Independent Left Arm (8) -> `part_arm_left.png`
 *  - Independent Right Arm (8) -> `part_arm_right.png`
 *  - Legs / Mobility (6) -> `part_legs.png`
 *  - Pulsing Visor / Core / Thruster Glow -> `part_fx.png`
 *
 * Also renders crisp miniature visual thumbnails for every individual component button in the UI!
 */
object RobotArtworkRenderer {

    // Exact canvas coordinates in 450x450 Wear OS WatchFace space (shared with WffXmlGenerator!)
    const val HEAD_X = 155
    const val HEAD_Y = 92
    const val HEAD_W = 140
    const val HEAD_H = 112
    const val HEAD_PIVOT_X = 0.50f
    const val HEAD_PIVOT_Y = 0.86f

    // Wider body canvas so Back Gear (Jetpack Wings, Shoulder Cannons, Solar Panels, Halo) extends behind arms!
    const val BODY_X = 115
    const val BODY_Y = 160
    const val BODY_W = 220
    const val BODY_H = 124

    const val ARM_LEFT_X = 86
    const val ARM_LEFT_Y = 178
    const val ARM_RIGHT_X = 274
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
    const val FX_Y = 92
    const val FX_W = 260
    const val FX_H = 256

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
            accent = accent
        )
    }

    fun renderBitmaps(spec: WatchFaceSpec): RobotBitmaps {
        val pal = paletteFor(spec)
        return RobotBitmaps(
            head = Bitmap.createBitmap(HEAD_W, HEAD_H, Bitmap.Config.ARGB_8888).apply {
                drawComposedHead(Canvas(this), spec.robotHead, spec.robotEyes, spec.robotHeadTop, pal)
            },
            body = Bitmap.createBitmap(BODY_W, BODY_H, Bitmap.Config.ARGB_8888).apply {
                drawComposedBody(Canvas(this), spec.robotBody, spec.robotChestCore, spec.robotBackGear, pal)
            },
            armLeft = Bitmap.createBitmap(ARM_W, ARM_H, Bitmap.Config.ARGB_8888).apply {
                drawArm(Canvas(this), spec.robotArms, pal, isRight = false)
            },
            armRight = Bitmap.createBitmap(ARM_W, ARM_H, Bitmap.Config.ARGB_8888).apply {
                drawArm(Canvas(this), spec.robotRightArm, pal, isRight = true)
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

    // ==================== VISUAL THUMBNAIL RENDERER FOR COMPONENT PICKER CARDS ====================

    fun renderHeadThumbnail(spec: WatchFaceSpec, head: RobotHeadStyle, sizePx: Int = 96): Bitmap =
        renderScaledThumb(HEAD_W, HEAD_H, sizePx) { c ->
            drawComposedHead(c, head, spec.robotEyes, spec.robotHeadTop, paletteFor(spec))
        }

    fun renderEyesThumbnail(spec: WatchFaceSpec, eyes: RobotEyeStyle, sizePx: Int = 96): Bitmap =
        renderScaledThumb(HEAD_W, HEAD_H, sizePx) { c ->
            drawComposedHead(c, spec.robotHead, eyes, RobotHeadTopStyle.NONE, paletteFor(spec))
        }

    fun renderHeadTopThumbnail(spec: WatchFaceSpec, top: RobotHeadTopStyle, sizePx: Int = 96): Bitmap =
        renderScaledThumb(HEAD_W, HEAD_H, sizePx) { c ->
            drawComposedHead(c, spec.robotHead, spec.robotEyes, top, paletteFor(spec))
        }

    fun renderBodyThumbnail(spec: WatchFaceSpec, body: RobotBodyStyle, sizePx: Int = 96): Bitmap =
        renderScaledThumb(140, 112, sizePx) { c ->
            c.save()
            c.translate(-40f, -12f)
            drawComposedBody(c, body, spec.robotChestCore, RobotBackGearStyle.NONE, paletteFor(spec))
            c.restore()
        }

    fun renderCoreThumbnail(spec: WatchFaceSpec, core: RobotChestCoreStyle, sizePx: Int = 96): Bitmap =
        renderScaledThumb(120, 100, sizePx) { c ->
            c.save()
            c.translate(-50f, -18f)
            drawComposedBody(c, spec.robotBody, core, RobotBackGearStyle.NONE, paletteFor(spec))
            c.restore()
        }

    fun renderBackGearThumbnail(spec: WatchFaceSpec, gear: RobotBackGearStyle, sizePx: Int = 96): Bitmap =
        renderScaledThumb(BODY_W, BODY_H, sizePx) { c ->
            drawComposedBody(c, spec.robotBody, spec.robotChestCore, gear, paletteFor(spec))
        }

    fun renderArmThumbnail(spec: WatchFaceSpec, arm: RobotArmStyle, isRight: Boolean, sizePx: Int = 96): Bitmap =
        renderScaledThumb(ARM_W, ARM_H, sizePx) { c ->
            drawArm(c, arm, paletteFor(spec), isRight = isRight)
        }

    fun renderLegsThumbnail(spec: WatchFaceSpec, legs: RobotLegStyle, sizePx: Int = 96): Bitmap =
        renderScaledThumb(LEGS_W, LEGS_H, sizePx) { c ->
            drawLegs(c, legs, paletteFor(spec))
        }

    private fun renderScaledThumb(srcW: Int, srcH: Int, sizePx: Int, drawFn: (Canvas) -> Unit): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val pad = sizePx * 0.08f
        val avail = sizePx - pad * 2f
        val scale = minOf(avail / srcW.toFloat(), avail / srcH.toFloat())
        val dx = (sizePx - srcW * scale) / 2f
        val dy = (sizePx - srcH * scale) / 2f
        c.save()
        c.translate(dx, dy)
        c.scale(scale, scale)
        drawFn(c)
        c.restore()
        return out
    }

    /**
     * Renders the assembled, live-animated robot onto a 450×450 watch face canvas
     * using the exact same Z-order & motion curves as [WffXmlGenerator].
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

            // Z-Order: 1. Legs -> 2. Body (with Back Gear behind shoulders) -> 3. Left & Right Arms -> 4. Head -> 5. FX Glow
            canvas.drawBitmap(b.legs, LEGS_X.toFloat(), LEGS_Y + legsY, basePaint)
            canvas.drawBitmap(b.body, BODY_X.toFloat(), BODY_Y + bobY, basePaint)

            canvas.save()
            val lpx = ARM_LEFT_X + ARM_W * ARM_LEFT_PIVOT_X
            val lpy = ARM_LEFT_Y + bobY + ARM_H * ARM_PIVOT_Y
            canvas.rotate(leftArmDeg, lpx, lpy)
            canvas.drawBitmap(b.armLeft, ARM_LEFT_X.toFloat(), ARM_LEFT_Y + bobY, basePaint)
            canvas.restore()

            canvas.save()
            val rpx = ARM_RIGHT_X + ARM_W * ARM_RIGHT_PIVOT_X
            val rpy = ARM_RIGHT_Y + bobY + ARM_H * ARM_PIVOT_Y
            canvas.rotate(rightArmDeg, rpx, rpy)
            canvas.drawBitmap(b.armRight, ARM_RIGHT_X.toFloat(), ARM_RIGHT_Y + bobY, basePaint)
            canvas.restore()

            canvas.save()
            val hpx = HEAD_X + HEAD_W * HEAD_PIVOT_X
            val hpy = HEAD_Y + bobY + HEAD_H * HEAD_PIVOT_Y
            canvas.rotate(headDeg, hpx, hpy)
            canvas.drawBitmap(b.head, HEAD_X.toFloat(), HEAD_Y + bobY, basePaint)
            canvas.restore()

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

    // ==================== COMPOSED HEAD (140 x 112, center X = 70, neck at y = 94) ====================

    private fun drawComposedHead(
        c: Canvas,
        head: RobotHeadStyle,
        eyes: RobotEyeStyle,
        top: RobotHeadTopStyle,
        p: Palette
    ) {
        val stroke = outlinePaint(p, 2.4f)

        // 1. Neck piston
        val neckRect = RectF(55f, 88f, 85f, 106f)
        c.drawRoundRect(neckRect, 6f, 6f, solidPaint(p.joint))
        c.drawLine(63f, 90f, 63f, 104f, strokePaint(p.mid, 2f))
        c.drawLine(77f, 90f, 77f, 104f, strokePaint(p.mid, 2f))
        c.drawRoundRect(neckRect, 6f, 6f, stroke)

        // 2. Back-attached Head Top gear (drawn behind helmet top if horns/dishes)
        if (top == RobotHeadTopStyle.TWIN_HORNS || top == RobotHeadTopStyle.RADAR_DISH || top == RobotHeadTopStyle.BUNNY_EARS) {
            drawHeadTop(c, top, p, stroke)
        }

        // 3. Head Helmet Shell (centered at x = 70, face window around y = 52..76)
        when (head) {
            RobotHeadStyle.CLASSIC_VISOR -> {
                c.drawRoundRect(RectF(18f, 50f, 32f, 78f), 6f, 6f, metalPaint(18f, 50f, 32f, 78f, p))
                c.drawRoundRect(RectF(108f, 50f, 122f, 78f), 6f, 6f, metalPaint(108f, 50f, 122f, 78f, p))
                c.drawRoundRect(RectF(18f, 50f, 32f, 78f), 6f, 6f, stroke)
                c.drawRoundRect(RectF(108f, 50f, 122f, 78f), 6f, 6f, stroke)
                val rect = RectF(28f, 32f, 112f, 94f)
                c.drawRoundRect(rect, 22f, 22f, metalPaint(28f, 32f, 112f, 94f, p))
                c.drawRoundRect(rect, 22f, 22f, stroke)
                c.drawRoundRect(RectF(40f, 37f, 100f, 44f), 4f, 4f, solidPaint(0x55FFFFFF))
                for (i in 0..3) {
                    val gx = 53f + i * 11f
                    c.drawLine(gx, 82f, gx, 88f, strokePaint(p.dark, 2.5f))
                }
            }
            RobotHeadStyle.MECH_COMMANDER -> {
                val helm = Path().apply {
                    moveTo(34f, 38f); lineTo(70f, 26f); lineTo(106f, 38f)
                    lineTo(114f, 74f); lineTo(93f, 94f); lineTo(47f, 94f); lineTo(26f, 74f); close()
                }
                c.drawPath(helm, metalPaint(26f, 26f, 114f, 94f, p))
                c.drawPath(helm, stroke)
                val chin = Path().apply { moveTo(59f, 82f); lineTo(81f, 82f); lineTo(77f, 94f); lineTo(63f, 94f); close() }
                c.drawPath(chin, solidPaint(p.accent)); c.drawPath(chin, stroke)
            }
            RobotHeadStyle.CYCLOPS_DOME -> {
                val dome = RectF(28f, 26f, 112f, 94f)
                c.drawArc(dome, 180f, 180f, true, metalPaint(28f, 26f, 112f, 94f, p))
                c.drawRoundRect(RectF(28f, 58f, 112f, 92f), 10f, 10f, metalPaint(28f, 58f, 112f, 92f, p))
                c.drawArc(dome, 180f, 180f, false, stroke)
                c.drawRoundRect(RectF(28f, 58f, 112f, 92f), 10f, 10f, stroke)
                c.drawRect(30f, 79f, 110f, 86f, solidPaint(p.accent))
            }
            RobotHeadStyle.CYBER_NINJA -> {
                val hood = Path().apply {
                    moveTo(70f, 24f); lineTo(108f, 42f); lineTo(103f, 82f)
                    lineTo(70f, 96f); lineTo(37f, 82f); lineTo(32f, 42f); close()
                }
                c.drawPath(hood, metalPaint(32f, 24f, 108f, 96f, p))
                c.drawPath(hood, stroke)
                val mask = Path().apply {
                    moveTo(39f, 68f); lineTo(70f, 74f); lineTo(101f, 68f)
                    lineTo(97f, 83f); lineTo(70f, 95f); lineTo(43f, 83f); close()
                }
                c.drawPath(mask, solidPaint(p.joint)); c.drawPath(mask, stroke)
            }
            RobotHeadStyle.TV_RETRO -> {
                val box = RectF(22f, 32f, 118f, 94f)
                c.drawRoundRect(box, 14f, 14f, metalPaint(22f, 32f, 118f, 94f, p))
                c.drawRoundRect(box, 14f, 14f, stroke)
                c.drawCircle(109f, 52f, 4.5f, solidPaint(p.joint)); c.drawCircle(109f, 52f, 2f, solidPaint(p.accent))
                c.drawCircle(109f, 68f, 4.5f, solidPaint(p.joint)); c.drawCircle(109f, 68f, 2f, solidPaint(p.hi))
            }
            RobotHeadStyle.CROWN_TITAN -> {
                val skull = Path().apply {
                    moveTo(32f, 30f); lineTo(108f, 30f); lineTo(116f, 58f)
                    lineTo(101f, 94f); lineTo(39f, 94f); lineTo(24f, 58f); close()
                }
                c.drawPath(skull, metalPaint(24f, 30f, 116f, 94f, p))
                c.drawPath(skull, stroke)
                c.drawRoundRect(RectF(46f, 76f, 94f, 90f), 4f, 4f, solidPaint(p.joint))
                for (i in 0..4) {
                    val x = 52f + i * 9f
                    c.drawLine(x, 78f, x, 88f, strokePaint(p.hi, 2f))
                }
            }
        }

        // 4. Independent Eyes / Visor Module (centered at x = 70, y = 60)
        drawEyes(c, eyes, p, stroke)

        // 5. Front-attached Head Top gear (V-Fin, Radio Antenna, Crown Fin)
        if (top == RobotHeadTopStyle.RADIO_ANTENNA || top == RobotHeadTopStyle.MECH_V_FIN || top == RobotHeadTopStyle.CROWN_SPIKES) {
            drawHeadTop(c, top, p, stroke)
        }
    }

    private fun drawEyes(c: Canvas, eyes: RobotEyeStyle, p: Palette, stroke: Paint) {
        when (eyes) {
            RobotEyeStyle.TWIN_OPTICS -> {
                val visor = RectF(36f, 49f, 104f, 73f)
                c.drawRoundRect(visor, 10f, 10f, solidPaint(0xFF070B14.toInt()))
                c.drawRoundRect(visor, 10f, 10f, strokePaint(p.accent, 2f))
                c.drawCircle(54f, 61f, 7.5f, solidPaint(p.accent))
                c.drawCircle(86f, 61f, 7.5f, solidPaint(p.accent))
                c.drawCircle(52f, 58.5f, 2.5f, solidPaint(Color.WHITE))
                c.drawCircle(84f, 58.5f, 2.5f, solidPaint(Color.WHITE))
            }
            RobotEyeStyle.FIERCE_SLIT -> {
                val visor = Path().apply {
                    moveTo(38f, 51f); lineTo(70f, 58f); lineTo(102f, 51f)
                    lineTo(97f, 67f); lineTo(70f, 71f); lineTo(43f, 67f); close()
                }
                c.drawPath(visor, solidPaint(0xFF060A12.toInt()))
                val eyeL = Path().apply { moveTo(43f, 55f); lineTo(63f, 60f); lineTo(60f, 67f); lineTo(45f, 63f); close() }
                val eyeR = Path().apply { moveTo(97f, 55f); lineTo(77f, 60f); lineTo(80f, 67f); lineTo(95f, 63f); close() }
                c.drawPath(eyeL, solidPaint(p.accent))
                c.drawPath(eyeR, solidPaint(p.accent))
            }
            RobotEyeStyle.CYCLOPS_LENS -> {
                c.drawCircle(70f, 60f, 18f, solidPaint(p.joint)); c.drawCircle(70f, 60f, 18f, stroke)
                c.drawCircle(70f, 60f, 13.5f, solidPaint(0xFF040810.toInt()))
                c.drawCircle(70f, 60f, 9.5f, solidPaint(p.accent))
                c.drawCircle(70f, 60f, 4.5f, solidPaint(Color.WHITE))
                c.drawCircle(64f, 54f, 2.8f, solidPaint(0xCCFFFFFF.toInt()))
            }
            RobotEyeStyle.HAPPY_CRT -> {
                val crt = RectF(34f, 46f, 100f, 78f)
                c.drawRoundRect(crt, 10f, 10f, solidPaint(0xFF06111B.toInt()))
                c.drawRoundRect(crt, 10f, 10f, strokePaint(p.accent, 2f))
                val eyeP = strokePaint(p.accent, 4f)
                c.drawArc(RectF(42f, 52f, 60f, 69f), 200f, 140f, false, eyeP)
                c.drawArc(RectF(72f, 52f, 90f, 69f), 200f, 140f, false, eyeP)
                c.drawArc(RectF(56f, 60f, 78f, 74f), 15f, 150f, false, strokePaint(Color.WHITE, 2.8f))
            }
            RobotEyeStyle.CYLON_BAR -> {
                val bar = RectF(36f, 53f, 104f, 67f)
                c.drawRoundRect(bar, 7f, 7f, solidPaint(0xFF050810.toInt()))
                c.drawRoundRect(RectF(41f, 56f, 99f, 64f), 4f, 4f, solidPaint(p.accent))
                c.drawRoundRect(RectF(56f, 57.5f, 84f, 62.5f), 2.5f, 2.5f, solidPaint(Color.WHITE))
            }
            RobotEyeStyle.TRI_SENSOR -> {
                c.drawRoundRect(RectF(36f, 51f, 104f, 69f), 6f, 6f, solidPaint(0xFF050810.toInt()))
                c.drawCircle(48f, 60f, 5.5f, solidPaint(p.accent))
                c.drawRoundRect(RectF(60f, 54f, 80f, 66f), 4f, 4f, solidPaint(p.accent))
                c.drawCircle(92f, 60f, 5.5f, solidPaint(p.accent))
                c.drawCircle(70f, 60f, 2.8f, solidPaint(Color.WHITE))
            }
            RobotEyeStyle.LASER_CROSS -> {
                c.drawRoundRect(RectF(36f, 49f, 104f, 73f), 8f, 8f, solidPaint(0xFF060B14.toInt()))
                for (ex in listOf(53f, 87f)) {
                    c.drawCircle(ex, 61f, 8f, strokePaint(p.accent, 2.4f))
                    c.drawLine(ex - 9f, 61f, ex + 9f, 61f, strokePaint(p.accent, 2f))
                    c.drawLine(ex, 52f, ex, 70f, strokePaint(p.accent, 2f))
                    c.drawCircle(ex, 61f, 2.5f, solidPaint(Color.WHITE))
                }
            }
        }
    }

    private fun drawHeadTop(c: Canvas, top: RobotHeadTopStyle, p: Palette, stroke: Paint) {
        when (top) {
            RobotHeadTopStyle.NONE -> Unit
            RobotHeadTopStyle.RADIO_ANTENNA -> {
                c.drawLine(70f, 12f, 70f, 34f, strokePaint(p.hi, 3.5f))
                c.drawCircle(70f, 10f, 6.5f, solidPaint(p.accent))
                c.drawCircle(70f, 10f, 6.5f, stroke)
            }
            RobotHeadTopStyle.MECH_V_FIN -> {
                val vfin = Path().apply {
                    moveTo(70f, 41f); lineTo(18f, 10f); lineTo(25f, 24f); lineTo(70f, 49f)
                    lineTo(115f, 24f); lineTo(122f, 10f); close()
                }
                c.drawPath(vfin, solidPaint(p.accent)); c.drawPath(vfin, stroke)
                c.drawRect(65f, 26f, 75f, 38f, solidPaint(Color.WHITE))
            }
            RobotHeadTopStyle.TWIN_HORNS -> {
                val hornL = Path().apply { moveTo(36f, 48f); lineTo(12f, 14f); lineTo(48f, 30f); close() }
                val hornR = Path().apply { moveTo(104f, 48f); lineTo(128f, 14f); lineTo(92f, 30f); close() }
                c.drawPath(hornL, solidPaint(p.accent)); c.drawPath(hornL, stroke)
                c.drawPath(hornR, solidPaint(p.accent)); c.drawPath(hornR, stroke)
            }
            RobotHeadTopStyle.BUNNY_EARS -> {
                c.drawLine(54f, 34f, 34f, 10f, strokePaint(p.hi, 3.5f))
                c.drawLine(86f, 34f, 106f, 10f, strokePaint(p.hi, 3.5f))
                c.drawCircle(34f, 10f, 5f, solidPaint(p.accent)); c.drawCircle(34f, 10f, 5f, stroke)
                c.drawCircle(106f, 10f, 5f, solidPaint(p.accent)); c.drawCircle(106f, 10f, 5f, stroke)
            }
            RobotHeadTopStyle.RADAR_DISH -> {
                c.drawLine(98f, 36f, 114f, 18f, strokePaint(p.hi, 3.5f))
                c.drawArc(RectF(96f, 4f, 130f, 34f), 205f, 150f, true, metalPaint(96f, 4f, 130f, 34f, p))
                c.drawArc(RectF(96f, 4f, 130f, 34f), 205f, 150f, true, stroke)
                c.drawCircle(117f, 14f, 4.5f, solidPaint(p.accent))
            }
            RobotHeadTopStyle.CROWN_SPIKES -> {
                val crown = Path().apply {
                    moveTo(42f, 36f); lineTo(46f, 12f); lineTo(58f, 26f); lineTo(70f, 6f)
                    lineTo(82f, 26f); lineTo(94f, 12f); lineTo(98f, 36f); close()
                }
                c.drawPath(crown, solidPaint(p.accent)); c.drawPath(crown, stroke)
                c.drawCircle(70f, 24f, 4f, solidPaint(Color.WHITE))
            }
        }
    }

    // ==================== COMPOSED BODY (220 x 124, torso center X = 110, y = 14..118) ====================

    private fun drawComposedBody(
        c: Canvas,
        body: RobotBodyStyle,
        core: RobotChestCoreStyle,
        backGear: RobotBackGearStyle,
        p: Palette
    ) {
        val stroke = outlinePaint(p, 2.5f)

        // 1. Back / Shoulder Gear (drawn behind torso & arms!)
        drawBackGear(c, backGear, p, stroke)

        // 2. Waist actuator & pelvis block (centered at X = 110, Y = 98..118)
        val waist = RectF(86f, 98f, 134f, 118f)
        c.drawRoundRect(waist, 8f, 8f, solidPaint(p.joint))
        c.drawRoundRect(waist, 8f, 8f, stroke)
        c.drawRect(96f, 104f, 124f, 112f, solidPaint(p.accent))

        // 3. Torso Chassis (offset +40 in X, +14 in Y relative to old 140x108 torso!)
        val ox = 40f
        val oy = 14f
        when (body) {
            RobotBodyStyle.ARC_REACTOR -> {
                val chest = Path().apply {
                    moveTo(ox + 20f, oy + 14f); lineTo(ox + 120f, oy + 14f); lineTo(ox + 114f, oy + 64f)
                    lineTo(ox + 96f, oy + 88f); lineTo(ox + 44f, oy + 88f); lineTo(ox + 26f, oy + 64f); close()
                }
                c.drawPath(chest, metalPaint(ox + 20f, oy + 14f, ox + 120f, oy + 88f, p))
                c.drawPath(chest, stroke)
                c.drawRoundRect(RectF(ox + 46f, oy + 8f, ox + 94f, oy + 20f), 6f, 6f, solidPaint(p.dark))
                c.drawRoundRect(RectF(ox + 46f, oy + 8f, ox + 94f, oy + 20f), 6f, 6f, stroke)
                c.drawLine(ox + 30f, oy + 44f, ox + 46f, oy + 52f, strokePaint(p.dark, 2.5f))
                c.drawLine(ox + 110f, oy + 44f, ox + 94f, oy + 52f, strokePaint(p.dark, 2.5f))
            }
            RobotBodyStyle.HEAVY_ARMOR -> {
                val torso = RectF(ox + 18f, oy + 12f, ox + 122f, oy + 88f)
                c.drawRoundRect(torso, 12f, 12f, metalPaint(ox + 18f, oy + 12f, ox + 122f, oy + 88f, p))
                c.drawRoundRect(torso, 12f, 12f, stroke)
                c.drawRoundRect(RectF(ox + 26f, oy + 20f, ox + 114f, oy + 48f), 6f, 6f, solidPaint(p.dark))
                for (r in 0..2) {
                    val ry = oy + 58f + r * 9f
                    c.drawRoundRect(RectF(ox + 42f, ry, ox + 98f, ry + 6f), 3f, 3f, solidPaint(p.joint))
                }
            }
            RobotBodyStyle.RETRO_CONSOLE -> {
                val box = RectF(ox + 20f, oy + 12f, ox + 120f, oy + 88f)
                c.drawRoundRect(box, 14f, 14f, metalPaint(ox + 20f, oy + 12f, ox + 120f, oy + 88f, p))
                c.drawRoundRect(box, 14f, 14f, stroke)
                for ((rx, ry) in listOf(28f to 20f, 112f to 20f, 28f to 80f, 112f to 80f)) {
                    c.drawCircle(ox + rx, oy + ry, 3f, solidPaint(p.joint))
                }
            }
            RobotBodyStyle.STEALTH_CARBON -> {
                val vChest = Path().apply {
                    moveTo(ox + 14f, oy + 14f); lineTo(ox + 126f, oy + 14f); lineTo(ox + 106f, oy + 72f)
                    lineTo(ox + 86f, oy + 88f); lineTo(ox + 54f, oy + 88f); lineTo(ox + 34f, oy + 72f); close()
                }
                c.drawPath(vChest, metalPaint(ox + 14f, oy + 14f, ox + 126f, oy + 88f, p))
                c.drawPath(vChest, stroke)
            }
            RobotBodyStyle.JETPACK_AERO -> {
                val oval = RectF(ox + 22f, oy + 12f, ox + 118f, oy + 88f)
                c.drawRoundRect(oval, 32f, 26f, metalPaint(ox + 22f, oy + 12f, ox + 118f, oy + 88f, p))
                c.drawRoundRect(oval, 32f, 26f, stroke)
                c.drawLine(ox + 42f, oy + 16f, ox + 52f, oy + 84f, strokePaint(p.joint, 5f))
                c.drawLine(ox + 98f, oy + 16f, ox + 88f, oy + 84f, strokePaint(p.joint, 5f))
            }
            RobotBodyStyle.BATTERY_TANK -> {
                val frame = RectF(ox + 20f, oy + 12f, ox + 120f, oy + 88f)
                c.drawRoundRect(frame, 12f, 12f, metalPaint(ox + 20f, oy + 12f, ox + 120f, oy + 88f, p))
                c.drawRoundRect(frame, 12f, 12f, stroke)
                for (y in listOf(26f, 40f, 54f, 68f)) {
                    c.drawLine(ox + 26f, oy + y, ox + 40f, oy + y, strokePaint(p.dark, 3f))
                    c.drawLine(ox + 100f, oy + y, ox + 114f, oy + y, strokePaint(p.dark, 3f))
                }
            }
        }

        // 4. Independent Chest Core / Emblem (centered at X = 110, Y = 62)
        drawChestCore(c, core, p, stroke)
    }

    private fun drawChestCore(c: Canvas, core: RobotChestCoreStyle, p: Palette, stroke: Paint) {
        val cx = 110f
        val cy = 62f
        when (core) {
            RobotChestCoreStyle.NONE -> Unit
            RobotChestCoreStyle.ARC_REACTOR -> {
                c.drawCircle(cx, cy, 20f, solidPaint(p.joint)); c.drawCircle(cx, cy, 20f, stroke)
                c.drawCircle(cx, cy, 14f, solidPaint(p.accent))
                c.drawCircle(cx, cy, 7.5f, solidPaint(Color.WHITE))
                for (i in 0 until 6) {
                    val a = i * PI / 3.0
                    c.drawLine(
                        (cx + cos(a) * 8).toFloat(), (cy + sin(a) * 8).toFloat(),
                        (cx + cos(a) * 15).toFloat(), (cy + sin(a) * 15).toFloat(),
                        strokePaint(p.joint, 2f)
                    )
                }
            }
            RobotChestCoreStyle.TRI_CORE -> {
                val tri = Path().apply {
                    moveTo(cx - 21f, cy - 14f); lineTo(cx + 21f, cy - 14f); lineTo(cx, cy + 20f); close()
                }
                c.drawPath(tri, solidPaint(p.joint)); c.drawPath(tri, stroke)
                val inner = Path().apply {
                    moveTo(cx - 14f, cy - 10f); lineTo(cx + 14f, cy - 10f); lineTo(cx, cy + 13f); close()
                }
                c.drawPath(inner, solidPaint(p.accent))
                c.drawCircle(cx, cy - 2f, 4.5f, solidPaint(Color.WHITE))
            }
            RobotChestCoreStyle.PLASMA_TUBE -> {
                val chamber = RectF(cx - 18f, cy - 24f, cx + 18f, cy + 24f)
                c.drawRoundRect(chamber, 10f, 10f, solidPaint(0xFF060C18.toInt()))
                c.drawRoundRect(RectF(cx - 13f, cy - 17f, cx + 13f, cy + 18f), 6f, 6f, solidPaint(p.accent))
                c.drawRoundRect(RectF(cx - 9f, cy - 13f, cx - 3f, cy + 14f), 3f, 3f, solidPaint(0x88FFFFFF.toInt()))
                for (y in listOf(cy - 10f, cy, cy + 10f)) {
                    c.drawLine(cx - 18f, y, cx + 18f, y, strokePaint(p.joint, 3.5f))
                }
                c.drawRoundRect(chamber, 10f, 10f, stroke)
            }
            RobotChestCoreStyle.ANALOG_GAUGE -> {
                val panel = RectF(cx - 32f, cy - 22f, cx + 32f, cy + 22f)
                c.drawRoundRect(panel, 8f, 8f, solidPaint(0xFF0A1220.toInt()))
                c.drawRoundRect(panel, 8f, 8f, strokePaint(p.dark, 2f))
                c.drawArc(RectF(cx - 26f, cy - 16f, cx + 2f, cy + 12f), 190f, 160f, false, strokePaint(p.accent, 2.8f))
                c.drawLine(cx - 12f, cy + 2f, cx - 2f, cy - 11f, strokePaint(Color.WHITE, 2.2f))
                c.drawCircle(cx + 14f, cy - 9f, 4.5f, solidPaint(0xFF22C55E.toInt()))
                c.drawCircle(cx + 24f, cy - 9f, 4.5f, solidPaint(0xFFF59E0B.toInt()))
                c.drawCircle(cx + 19f, cy + 3f, 4.5f, solidPaint(p.accent))
                for (i in 0..4) {
                    val sx = cx - 22f + i * 11f
                    c.drawLine(sx, cy + 12f, sx, cy + 18f, strokePaint(p.mid, 2.5f))
                }
            }
            RobotChestCoreStyle.CHEVRON_ENERGY -> {
                val chev = Path().apply { moveTo(cx - 30f, cy - 10f); lineTo(cx, cy + 8f); lineTo(cx + 30f, cy - 10f) }
                c.drawPath(chev, strokePaint(p.accent, 4.5f))
                val chev2 = Path().apply { moveTo(cx - 20f, cy + 8f); lineTo(cx, cy + 20f); lineTo(cx + 20f, cy + 8f) }
                c.drawPath(chev2, strokePaint(p.accent, 3f))
                val gem = Path().apply { moveTo(cx, cy - 20f); lineTo(cx + 10f, cy - 10f); lineTo(cx, cy); lineTo(cx - 10f, cy - 10f); close() }
                c.drawPath(gem, solidPaint(Color.WHITE)); c.drawPath(gem, strokePaint(p.accent, 2.5f))
            }
            RobotChestCoreStyle.HEART_PULSE -> {
                val box = RectF(cx - 30f, cy - 16f, cx + 30f, cy + 16f)
                c.drawRoundRect(box, 8f, 8f, solidPaint(0xFF070C18.toInt()))
                c.drawRoundRect(box, 8f, 8f, strokePaint(p.accent, 2f))
                val ecg = Path().apply {
                    moveTo(cx - 24f, cy + 2f); lineTo(cx - 12f, cy + 2f); lineTo(cx - 6f, cy - 11f)
                    lineTo(cx, cy + 11f); lineTo(cx + 7f, cy - 6f); lineTo(cx + 13f, cy + 2f); lineTo(cx + 24f, cy + 2f)
                }
                c.drawPath(ecg, strokePaint(p.accent, 3.2f))
            }
        }
    }

    private fun drawBackGear(c: Canvas, gear: RobotBackGearStyle, p: Palette, stroke: Paint) {
        when (gear) {
            RobotBackGearStyle.NONE -> Unit
            RobotBackGearStyle.JETPACK_WINGS -> {
                val wingL = Path().apply { moveTo(68f, 38f); lineTo(8f, 8f); lineTo(18f, 68f); lineTo(68f, 78f); close() }
                val wingR = Path().apply { moveTo(152f, 38f); lineTo(212f, 8f); lineTo(202f, 68f); lineTo(152f, 78f); close() }
                c.drawPath(wingL, metalPaint(8f, 8f, 68f, 78f, p)); c.drawPath(wingL, stroke)
                c.drawPath(wingR, metalPaint(152f, 8f, 212f, 78f, p)); c.drawPath(wingR, stroke)
                c.drawLine(20f, 24f, 60f, 46f, strokePaint(p.accent, 4f))
                c.drawLine(200f, 24f, 160f, 46f, strokePaint(p.accent, 4f))
            }
            RobotBackGearStyle.SHOULDER_CANNONS -> {
                for (side in listOf(-1f, 1f)) {
                    val x = 110f + side * 62f
                    val barrel = RectF(x - 12f, 6f, x + 12f, 52f)
                    c.drawRoundRect(barrel, 6f, 6f, metalPaint(x - 12f, 6f, x + 12f, 52f, p))
                    c.drawRoundRect(barrel, 6f, 6f, stroke)
                    c.drawOval(RectF(x - 9f, 4f, x + 9f, 15f), solidPaint(p.accent))
                    c.drawRect(x - 7f, 22f, x + 7f, 28f, solidPaint(p.accent))
                }
            }
            RobotBackGearStyle.HEAVY_PAULDRONS -> {
                val padL = RectF(32f, 16f, 76f, 62f)
                val padR = RectF(144f, 16f, 188f, 62f)
                c.drawRoundRect(padL, 14f, 14f, metalPaint(32f, 16f, 76f, 62f, p)); c.drawRoundRect(padL, 14f, 14f, stroke)
                c.drawRoundRect(padR, 14f, 14f, metalPaint(144f, 16f, 188f, 62f, p)); c.drawRoundRect(padR, 14f, 14f, stroke)
                c.drawRect(40f, 34f, 68f, 42f, solidPaint(p.accent))
                c.drawRect(152f, 34f, 180f, 42f, solidPaint(p.accent))
            }
            RobotBackGearStyle.SOLAR_PANELS -> {
                for (side in listOf(-1f, 1f)) {
                    val left = if (side < 0) 6f else 154f
                    val right = if (side < 0) 66f else 214f
                    val panel = RectF(left, 22f, right, 84f)
                    c.drawRoundRect(panel, 6f, 6f, solidPaint(0xFF0F2942.toInt()))
                    c.drawRoundRect(panel, 6f, 6f, strokePaint(p.accent, 2.5f))
                    val midX = (left + right) / 2f
                    c.drawLine(midX, 24f, midX, 82f, strokePaint(p.accent, 1.5f))
                    c.drawLine(left + 2f, 44f, right - 2f, 44f, strokePaint(p.accent, 1.5f))
                    c.drawLine(left + 2f, 64f, right - 2f, 64f, strokePaint(p.accent, 1.5f))
                }
            }
            RobotBackGearStyle.ROCKET_PODS -> {
                for (side in listOf(-1f, 1f)) {
                    val cx = 110f + side * 66f
                    val pod = RectF(cx - 18f, 10f, cx + 18f, 52f)
                    c.drawRoundRect(pod, 8f, 8f, solidPaint(p.dark)); c.drawRoundRect(pod, 8f, 8f, stroke)
                    for (dx in listOf(-8f, 8f)) for (dy in listOf(22f, 38f)) {
                        c.drawCircle(cx + dx, dy, 5f, solidPaint(p.accent))
                        c.drawCircle(cx + dx, dy, 2f, solidPaint(Color.WHITE))
                    }
                }
            }
            RobotBackGearStyle.CYBER_HALO -> {
                c.drawCircle(110f, 56f, 66f, strokePaint(p.accent, 5f))
                c.drawCircle(110f, 56f, 58f, strokePaint(0x66FFFFFF, 2f))
                for (i in 0 until 8) {
                    val a = i * PI / 4.0
                    c.drawCircle((110 + cos(a) * 66).toFloat(), (56 + sin(a) * 66).toFloat(), 4f, solidPaint(Color.WHITE))
                }
            }
        }
    }

    // ==================== ARM RENDERERS (90 x 128, 8 styles, independent left/right!) ====================

    private fun drawArm(c: Canvas, style: RobotArmStyle, p: Palette, isRight: Boolean) {
        c.save()
        if (isRight) {
            c.scale(-1f, 1f, ARM_W / 2f, ARM_H / 2f)
        }
        val stroke = outlinePaint(p, 2.3f)
        val sx = 72f
        val sy = 21f

        // Shoulder armor cap + glowing hub
        c.drawCircle(sx, sy, 14f, metalPaint(sx - 14f, sy - 14f, sx + 14f, sy + 14f, p))
        c.drawCircle(sx, sy, 14f, stroke)
        c.drawCircle(sx, sy, 5.5f, solidPaint(p.accent))

        when (style) {
            RobotArmStyle.CLASSIC_CLAW -> {
                c.drawLine(sx - 6f, sy + 8f, 44f, 56f, strokePaint(p.joint, 14f))
                c.drawLine(sx - 6f, sy + 8f, 44f, 56f, strokePaint(p.mid, 8f))
                c.drawCircle(44f, 56f, 10f, solidPaint(p.dark)); c.drawCircle(44f, 56f, 10f, stroke)
                c.drawLine(44f, 62f, 40f, 94f, strokePaint(p.mid, 14f))
                c.drawLine(44f, 62f, 40f, 94f, strokePaint(p.hi, 4f))
                val clawL = Path().apply { moveTo(32f, 92f); quadTo(18f, 106f, 30f, 122f); lineTo(36f, 114f); quadTo(28f, 105f, 38f, 94f); close() }
                val clawR = Path().apply { moveTo(48f, 92f); quadTo(62f, 106f, 50f, 122f); lineTo(44f, 114f); quadTo(52f, 105f, 42f, 94f); close() }
                c.drawPath(clawL, solidPaint(p.accent)); c.drawPath(clawL, stroke)
                c.drawPath(clawR, solidPaint(p.accent)); c.drawPath(clawR, stroke)
            }
            RobotArmStyle.MECH_BLASTER -> {
                c.drawRoundRect(RectF(42f, 24f, 68f, 60f), 8f, 8f, metalPaint(42f, 24f, 68f, 60f, p))
                c.drawRoundRect(RectF(42f, 24f, 68f, 60f), 8f, 8f, stroke)
                val barrel = RectF(28f, 54f, 60f, 112f)
                c.drawRoundRect(barrel, 10f, 10f, metalPaint(28f, 54f, 60f, 112f, p))
                c.drawRoundRect(barrel, 10f, 10f, stroke)
                for (y in listOf(66f, 78f, 90f)) {
                    c.drawRoundRect(RectF(33f, y, 55f, y + 6f), 3f, 3f, solidPaint(p.accent))
                }
                c.drawOval(RectF(31f, 106f, 57f, 122f), solidPaint(p.accent))
                c.drawOval(RectF(37f, 110f, 51f, 118f), solidPaint(Color.WHITE))
            }
            RobotArmStyle.HYDRAULIC_FIST -> {
                c.drawLine(sx - 6f, sy + 6f, 48f, 54f, strokePaint(p.hi, 6f))
                c.drawLine(sx - 14f, sy + 10f, 40f, 58f, strokePaint(p.joint, 8f))
                val forearm = RectF(26f, 52f, 62f, 94f)
                c.drawRoundRect(forearm, 9f, 9f, metalPaint(26f, 52f, 62f, 94f, p))
                c.drawRoundRect(forearm, 9f, 9f, stroke)
                c.drawRect(30f, 66f, 58f, 74f, solidPaint(p.accent))
                val fist = RectF(22f, 90f, 62f, 120f)
                c.drawRoundRect(fist, 10f, 10f, metalPaint(22f, 90f, 62f, 120f, p))
                c.drawRoundRect(fist, 10f, 10f, stroke)
                for (kx in listOf(32f, 42f, 52f)) {
                    c.drawLine(kx, 106f, kx, 119f, strokePaint(p.joint, 2.5f))
                }
            }
            RobotArmStyle.LASER_BLADE -> {
                c.drawLine(sx - 4f, sy + 8f, 46f, 64f, strokePaint(p.dark, 15f))
                c.drawLine(sx - 4f, sy + 8f, 46f, 64f, strokePaint(p.mid, 9f))
                c.drawRoundRect(RectF(34f, 60f, 56f, 92f), 8f, 8f, metalPaint(34f, 60f, 56f, 92f, p))
                c.drawRoundRect(RectF(34f, 60f, 56f, 92f), 8f, 8f, stroke)
                val blade = Path().apply { moveTo(36f, 70f); lineTo(16f, 118f); lineTo(34f, 126f); lineTo(46f, 88f); close() }
                c.drawPath(blade, solidPaint(p.accent))
                val coreBlade = Path().apply { moveTo(36f, 76f); lineTo(23f, 115f); lineTo(32f, 119f); lineTo(42f, 86f); close() }
                c.drawPath(coreBlade, solidPaint(Color.WHITE))
            }
            RobotArmStyle.TENTACLE_FLEX -> {
                val pts = listOf(64f to 34f, 54f to 48f, 44f to 62f, 38f to 78f, 40f to 94f)
                pts.forEachIndexed { idx, (px, py) ->
                    val r = 10f - idx * 0.5f
                    c.drawCircle(px, py, r, metalPaint(px - r, py - r, px + r, py + r, p))
                    c.drawCircle(px, py, r, stroke)
                    if (idx % 2 == 1) c.drawCircle(px, py, 3f, solidPaint(p.accent))
                }
                c.drawCircle(42f, 108f, 9f, solidPaint(p.joint))
                c.drawCircle(42f, 108f, 5f, solidPaint(p.accent))
                c.drawLine(34f, 114f, 28f, 124f, strokePaint(p.hi, 3f))
                c.drawLine(42f, 116f, 42f, 126f, strokePaint(p.accent, 3f))
                c.drawLine(50f, 114f, 56f, 124f, strokePaint(p.hi, 3f))
            }
            RobotArmStyle.SHIELD_KNIGHT -> {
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
            RobotArmStyle.POWER_DRILL -> {
                c.drawLine(sx - 6f, sy + 8f, 46f, 56f, strokePaint(p.joint, 14f))
                val collar = RectF(28f, 50f, 62f, 74f)
                c.drawRoundRect(collar, 8f, 8f, metalPaint(28f, 50f, 62f, 74f, p))
                c.drawRoundRect(collar, 8f, 8f, stroke)
                c.drawRect(32f, 58f, 58f, 65f, solidPaint(p.accent))
                // Spiraling conical drill bit
                val cone = Path().apply { moveTo(26f, 74f); lineTo(64f, 74f); lineTo(45f, 125f); close() }
                c.drawPath(cone, metalPaint(26f, 74f, 64f, 125f, p))
                c.drawPath(cone, stroke)
                c.drawLine(31f, 86f, 59f, 80f, strokePaint(p.accent, 3.5f))
                c.drawLine(35f, 99f, 55f, 94f, strokePaint(p.accent, 3.2f))
                c.drawLine(39f, 111f, 51f, 108f, strokePaint(p.accent, 2.8f))
            }
            RobotArmStyle.GRAPPLE_HOOK -> {
                c.drawRoundRect(RectF(40f, 24f, 64f, 66f), 8f, 8f, metalPaint(40f, 24f, 64f, 66f, p))
                c.drawRoundRect(RectF(40f, 24f, 64f, 66f), 8f, 8f, stroke)
                // Tether cable
                c.drawLine(48f, 66f, 44f, 94f, strokePaint(p.hi, 4.5f))
                c.drawLine(48f, 66f, 44f, 94f, strokePaint(p.accent, 2f))
                // 3-prong grapple anchor
                c.drawCircle(44f, 96f, 8f, solidPaint(p.joint)); c.drawCircle(44f, 96f, 4f, solidPaint(p.accent))
                val hookL = Path().apply { moveTo(38f, 98f); lineTo(20f, 108f); lineTo(24f, 122f); lineTo(32f, 110f); close() }
                val hookR = Path().apply { moveTo(50f, 98f); lineTo(68f, 108f); lineTo(64f, 122f); lineTo(56f, 110f); close() }
                val hookM = Path().apply { moveTo(40f, 102f); lineTo(44f, 125f); lineTo(48f, 102f); close() }
                c.drawPath(hookL, solidPaint(p.hi)); c.drawPath(hookL, stroke)
                c.drawPath(hookR, solidPaint(p.hi)); c.drawPath(hookR, stroke)
                c.drawPath(hookM, solidPaint(p.accent)); c.drawPath(hookM, stroke)
            }
        }
        c.restore()
    }

    // ==================== LEG RENDERERS (160 x 92, hips at y = 6) ====================

    private fun drawLegs(c: Canvas, style: RobotLegStyle, p: Palette) {
        val stroke = outlinePaint(p, 2.4f)
        when (style) {
            RobotLegStyle.STANDARD_MECH -> {
                for (side in listOf(-1f, 1f)) {
                    val cx = 80f + side * 28f
                    c.drawRoundRect(RectF(cx - 12f, 6f, cx + 12f, 40f), 7f, 7f, metalPaint(cx - 12f, 6f, cx + 12f, 40f, p))
                    c.drawRoundRect(RectF(cx - 12f, 6f, cx + 12f, 40f), 7f, 7f, stroke)
                    c.drawCircle(cx, 42f, 9f, solidPaint(p.joint)); c.drawCircle(cx, 42f, 4f, solidPaint(p.accent))
                    c.drawRoundRect(RectF(cx - 14f, 46f, cx + 14f, 76f), 6f, 6f, metalPaint(cx - 14f, 46f, cx + 14f, 76f, p))
                    c.drawRoundRect(RectF(cx - 14f, 46f, cx + 14f, 76f), 6f, 6f, stroke)
                    val bootLeft = if (side < 0) cx - 22f else cx - 14f
                    val bootRight = if (side < 0) cx + 14f else cx + 22f
                    c.drawRoundRect(RectF(bootLeft, 72f, bootRight, 88f), 7f, 7f, solidPaint(p.dark))
                    c.drawRoundRect(RectF(bootLeft, 72f, bootRight, 88f), 7f, 7f, stroke)
                }
            }
            RobotLegStyle.JET_THRUSTERS -> {
                val skirt = Path().apply { moveTo(46f, 4f); lineTo(114f, 4f); lineTo(104f, 42f); lineTo(56f, 42f); close() }
                c.drawPath(skirt, metalPaint(46f, 4f, 114f, 42f, p)); c.drawPath(skirt, stroke)
                for (cx in listOf(58f, 102f)) {
                    val nozzle = Path().apply { moveTo(cx - 14f, 38f); lineTo(cx + 14f, 38f); lineTo(cx + 18f, 56f); lineTo(cx - 18f, 56f); close() }
                    c.drawPath(nozzle, solidPaint(p.joint)); c.drawPath(nozzle, stroke)
                    val flame = Path().apply { moveTo(cx - 12f, 56f); quadTo(cx, 92f, cx + 12f, 56f); close() }
                    c.drawPath(flame, solidPaint(p.accent))
                    val core = Path().apply { moveTo(cx - 6f, 56f); quadTo(cx, 78f, cx + 6f, 56f); close() }
                    c.drawPath(core, solidPaint(Color.WHITE))
                }
            }
            RobotLegStyle.TANK_TREADS -> {
                c.drawRoundRect(RectF(42f, 6f, 118f, 42f), 10f, 10f, metalPaint(42f, 6f, 118f, 42f, p))
                c.drawRoundRect(RectF(42f, 6f, 118f, 42f), 10f, 10f, stroke)
                val track = RectF(18f, 38f, 142f, 86f)
                c.drawRoundRect(track, 24f, 24f, solidPaint(p.joint))
                c.drawRoundRect(track, 24f, 24f, strokePaint(p.hi, 3f))
                for (wx in listOf(40f, 66f, 94f, 120f)) {
                    c.drawCircle(wx, 62f, 12f, solidPaint(p.dark)); c.drawCircle(wx, 62f, 12f, stroke)
                    c.drawCircle(wx, 62f, 5f, solidPaint(p.accent))
                }
            }
            RobotLegStyle.SPRING_BOUNCE -> {
                for (side in listOf(-1f, 1f)) {
                    val cx = 80f + side * 26f
                    val spring = Path().apply {
                        moveTo(cx, 8f); lineTo(cx - 12f, 18f); lineTo(cx + 12f, 28f)
                        lineTo(cx - 12f, 38f); lineTo(cx + 12f, 48f); lineTo(cx - 12f, 58f); lineTo(cx, 68f)
                    }
                    c.drawPath(spring, strokePaint(p.joint, 7f))
                    c.drawPath(spring, strokePaint(p.hi, 3.5f))
                    c.drawRoundRect(RectF(cx - 18f, 68f, cx + 18f, 86f), 9f, 9f, metalPaint(cx - 18f, 68f, cx + 18f, 86f, p))
                    c.drawRoundRect(RectF(cx - 18f, 68f, cx + 18f, 86f), 9f, 9f, stroke)
                    c.drawRect(cx - 12f, 80f, cx + 12f, 85f, solidPaint(p.accent))
                }
            }
            RobotLegStyle.SPIDER_WALKER -> {
                c.drawRoundRect(RectF(52f, 6f, 108f, 34f), 12f, 12f, metalPaint(52f, 6f, 108f, 34f, p))
                c.drawRoundRect(RectF(52f, 6f, 108f, 34f), 12f, 12f, stroke)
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
                c.drawLine(64f, 6f, 64f, 54f, strokePaint(p.mid, 9f))
                c.drawLine(96f, 6f, 96f, 54f, strokePaint(p.mid, 9f))
                c.drawCircle(80f, 56f, 31f, solidPaint(p.joint))
                c.drawCircle(80f, 56f, 31f, strokePaint(p.hi, 3f))
                c.drawCircle(80f, 56f, 21f, strokePaint(p.accent, 5f))
                c.drawCircle(80f, 56f, 11f, metalPaint(69f, 45f, 91f, 67f, p))
                c.drawCircle(80f, 56f, 5f, solidPaint(Color.WHITE))
            }
        }
    }

    // ==================== FX / PULSING GLOW OVERLAY (260 x 256 at FX_X=95, FX_Y=92) ====================

    private fun drawFxGlow(c: Canvas, spec: WatchFaceSpec, p: Palette) {
        drawRadialHalo(c, 130f, 60f, 42f, p.accent, 0x62)
        if (spec.robotChestCore != RobotChestCoreStyle.NONE) {
            drawRadialHalo(c, 130f, 130f, 44f, p.accent, 0x6C)
        }
        if (spec.robotLegs == RobotLegStyle.JET_THRUSTERS) {
            drawRadialHalo(c, 108f, 230f, 32f, p.accent, 0x88)
            drawRadialHalo(c, 152f, 230f, 32f, p.accent, 0x88)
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
