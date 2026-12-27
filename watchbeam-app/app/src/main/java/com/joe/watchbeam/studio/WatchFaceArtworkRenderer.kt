package com.joe.watchbeam.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders crisp 450x450 Wear OS Watch Face assets (`custom_bg.png`, `dial_overlay.png`,
 * `hand_hour.png`, `hand_minute.png`, `hand_second.png`, and `preview.png`) directly on the phone
 * using Android Canvas, and shares the exact same drawing logic with [WatchFacePreviewView].
 */
object WatchFaceArtworkRenderer {

    const val SIZE = 450

    fun renderAllAssets(spec: WatchFaceSpec): WatchFaceApkBuilder.RenderedAssets {
        val bgBmp = renderBackgroundBitmap(spec)
        val dialBmp = renderDialOverlayBitmap(spec)
        val hourBmp = renderHourHandBitmap(spec)
        val minBmp = renderMinuteHandBitmap(spec)
        val secBmp = renderSecondHandBitmap()
        val previewBmp = renderCompositePreviewBitmap(
            spec = spec,
            bgBitmap = bgBmp,
            dialBitmap = dialBmp,
            ambientMode = false,
            hour = 10,
            minute = 8,
            second = 32f
        )

        return try {
            WatchFaceApkBuilder.RenderedAssets(
                previewPng = toPngBytes(previewBmp),
                customBgPng = toPngBytes(bgBmp),
                dialOverlayPng = toPngBytes(dialBmp),
                handHourPng = toPngBytes(hourBmp),
                handMinutePng = toPngBytes(minBmp),
                handSecondPng = toPngBytes(secBmp)
            )
        } finally {
            bgBmp.recycle()
            dialBmp.recycle()
            hourBmp.recycle()
            minBmp.recycle()
            secBmp.recycle()
            previewBmp.recycle()
        }
    }

    fun renderBackgroundBitmap(spec: WatchFaceSpec): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawBackground(canvas, spec, loadPhotoBitmap(spec.customPhotoPath))
        return bmp
    }

    fun loadPhotoBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val f = File(path)
        if (!f.exists()) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > SIZE * 2 && opts.outHeight / sample > SIZE * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(f.absolutePath, decodeOpts)
        }.getOrNull()
    }

    fun drawBackground(canvas: Canvas, spec: WatchFaceSpec, customPhoto: Bitmap?) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = SIZE / 2f
        val cy = SIZE / 2f
        val r = SIZE / 2f

        if (spec.backdropStyle == BackdropStyle.CUSTOM_PHOTO && customPhoto != null) {
            // Center-crop user's photo cleanly to 450x450
            val srcW = customPhoto.width
            val srcH = customPhoto.height
            val side = minOf(srcW, srcH)
            val left = (srcW - side) / 2
            val top = (srcH - side) / 2
            canvas.drawBitmap(
                customPhoto,
                Rect(left, top, left + side, top + side),
                RectF(0f, 0f, SIZE.toFloat(), SIZE.toFloat()),
                paint
            )
        } else {
            when (spec.backdropStyle) {
                BackdropStyle.MIDNIGHT_BLACK -> {
                    canvas.drawColor(Color.BLACK)
                }
                BackdropStyle.DEEP_SPACE -> {
                    paint.shader = RadialGradient(
                        cx, cy * 0.85f, r * 1.1f,
                        intArrayOf(0xFF142244.toInt(), 0xFF070C1A.toInt(), 0xFF000000.toInt()),
                        floatArrayOf(0f, 0.58f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), paint)
                    paint.shader = null
                    drawStarfield(canvas, seed = 42L)
                }
                BackdropStyle.EMERALD_NEBULA -> {
                    paint.shader = RadialGradient(
                        cx * 0.8f, cy * 0.7f, r * 1.15f,
                        intArrayOf(0xFF0B3B2E.toInt(), 0xFF061A1B.toInt(), 0xFF020608.toInt()),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), paint)
                    paint.shader = null
                    drawStarfield(canvas, seed = 99L)
                }
                BackdropStyle.SOLAR_EMBER -> {
                    paint.shader = RadialGradient(
                        cx, cy, r * 1.05f,
                        intArrayOf(0xFF4A1D08.toInt(), 0xFF1D0A04.toInt(), 0xFF030202.toInt()),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), paint)
                }
                BackdropStyle.OCEAN_DEPTH -> {
                    paint.shader = LinearGradient(
                        0f, 0f, 0f, SIZE.toFloat(),
                        intArrayOf(0xFF0C2D48.toInt(), 0xFF07192B.toInt(), 0xFF02070D.toInt()),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), paint)
                }
                BackdropStyle.TITANIUM_RADIAL -> {
                    paint.shader = RadialGradient(
                        cx, cy * 0.6f, r * 1.1f,
                        intArrayOf(0xFF333B48.toInt(), 0xFF1B2029.toInt(), 0xFF0A0C10.toInt()),
                        floatArrayOf(0f, 0.6f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), paint)
                    // Subtle concentric brushed rings
                    paint.shader = null
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1f
                    paint.color = 0x12FFFFFF
                    for (rad in 40..215 step 10) {
                        canvas.drawCircle(cx, cy, rad.toFloat(), paint)
                    }
                }
                BackdropStyle.CUSTOM_PHOTO -> {
                    canvas.drawColor(0xFF090E1A.toInt())
                }
            }
        }

        // Apply readability darken + soft radial vignette
        val dimAlpha = ((spec.bgDimPercent.coerceIn(0, 85) / 100f) * 255f).toInt()
        if (dimAlpha > 0) {
            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(dimAlpha, 0, 0, 0)
            canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), paint)
        }
        val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r,
                intArrayOf(0x00000000, 0x22000000, 0x88000000.toInt()),
                floatArrayOf(0.55f, 0.82f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, r, vigPaint)
    }

    private fun drawStarfield(canvas: Canvas, seed: Long) {
        val rng = Random(seed)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(85) {
            val x = rng.nextFloat() * SIZE
            val y = rng.nextFloat() * SIZE
            val rad = 0.7f + rng.nextFloat() * 1.5f
            val alpha = 70 + rng.nextInt(150)
            p.color = Color.argb(alpha, 226, 238, 255)
            canvas.drawCircle(x, y, rad, p)
        }
    }

    fun renderDialOverlayBitmap(spec: WatchFaceSpec): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawDialOverlay(canvas, spec)
        return bmp
    }

    fun drawDialOverlay(canvas: Canvas, spec: WatchFaceSpec) {
        if (spec.dialStyle == DialStyle.NONE) return
        val cx = SIZE / 2f
        val cy = SIZE / 2f
        val accent = parseColorSafe(spec.accentColorHex, 0xFFF59E0B.toInt())
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        val outerR = if (spec.showBatteryArc) 202f else 214f

        when (spec.dialStyle) {
            DialStyle.MINIMAL_DOTS -> {
                for (i in 0 until 12) {
                    val angle = Math.toRadians((i * 30 - 90).toDouble())
                    val dotR = if (i % 3 == 0) 4.6f else 2.6f
                    val dist = outerR - 8f
                    val x = cx + (cos(angle) * dist).toFloat()
                    val y = cy + (sin(angle) * dist).toFloat()
                    fillPaint.color = if (i % 3 == 0) accent else 0xAAFFFFFF.toInt()
                    canvas.drawCircle(x, y, dotR, fillPaint)
                }
            }
            DialStyle.CLASSIC_TICKS -> {
                for (i in 0 until 60) {
                    val angle = Math.toRadians((i * 6 - 90).toDouble())
                    val isHour = i % 5 == 0
                    val isCardinal = i % 15 == 0
                    val len = when {
                        isCardinal -> 18f
                        isHour -> 12f
                        else -> 5f
                    }
                    tickPaint.strokeWidth = when {
                        isCardinal -> 4.0f
                        isHour -> 2.5f
                        else -> 1.2f
                    }
                    tickPaint.color = when {
                        isCardinal -> accent
                        isHour -> 0xDDFFFFFF.toInt()
                        else -> 0x55FFFFFF
                    }
                    val x1 = cx + (cos(angle) * outerR).toFloat()
                    val y1 = cy + (sin(angle) * outerR).toFloat()
                    val x2 = cx + (cos(angle) * (outerR - len)).toFloat()
                    val y2 = cy + (sin(angle) * (outerR - len)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, tickPaint)
                }
            }
            DialStyle.CARDINAL_NUMERALS -> {
                for (i in 0 until 12) {
                    if (i % 3 == 0) continue
                    val angle = Math.toRadians((i * 30 - 90).toDouble())
                    tickPaint.strokeWidth = 2.6f
                    tickPaint.color = 0xAAFFFFFF.toInt()
                    val x1 = cx + (cos(angle) * outerR).toFloat()
                    val y1 = cy + (sin(angle) * outerR).toFloat()
                    val x2 = cx + (cos(angle) * (outerR - 11f)).toFloat()
                    val y2 = cy + (sin(angle) * (outerR - 11f)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, tickPaint)
                }
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accent
                    textSize = 26f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val fm = textPaint.fontMetrics
                val textHalf = (fm.descent + fm.ascent) / 2f
                val numR = outerR - 16f
                listOf("12" to -90.0, "3" to 0.0, "6" to 90.0, "9" to 180.0).forEach { (label, deg) ->
                    val rad = Math.toRadians(deg)
                    val x = cx + (cos(rad) * numR).toFloat()
                    val y = cy + (sin(rad) * numR).toFloat() - textHalf
                    canvas.drawText(label, x, y, textPaint)
                }
            }
            DialStyle.SPORT_CHRONO -> {
                // Crisp outer bezel ring + 60 ticks + 05..60 numerals
                tickPaint.strokeWidth = 1.6f
                tickPaint.color = 0x44FFFFFF
                canvas.drawCircle(cx, cy, outerR, tickPaint)
                for (i in 0 until 60) {
                    val angle = Math.toRadians((i * 6 - 90).toDouble())
                    val isFive = i % 5 == 0
                    val len = if (isFive) 14f else 6f
                    tickPaint.strokeWidth = if (isFive) 3.2f else 1.4f
                    tickPaint.color = if (i % 15 == 0) accent else if (isFive) 0xEEFFFFFF.toInt() else 0x66FFFFFF
                    val x1 = cx + (cos(angle) * outerR).toFloat()
                    val y1 = cy + (sin(angle) * outerR).toFloat()
                    val x2 = cx + (cos(angle) * (outerR - len)).toFloat()
                    val y2 = cy + (sin(angle) * (outerR - len)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, tickPaint)
                }
                val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xCCCBD5E1.toInt()
                    textSize = 14f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val fm = numPaint.fontMetrics
                val textHalf = (fm.descent + fm.ascent) / 2f
                for (m in 5..60 step 5) {
                    val rad = Math.toRadians((m * 6 - 90).toDouble())
                    val x = cx + (cos(rad) * (outerR - 25f)).toFloat()
                    val y = cy + (sin(rad) * (outerR - 25f)).toFloat() - textHalf
                    canvas.drawText(m.toString().padStart(2, '0'), x, y, numPaint)
                }
            }
            DialStyle.NONE -> Unit
        }
    }

    /**
     * 32x148 hour hand with pivot at (16, 124) -> pivotX=0.5, pivotY=0.8378.
     */
    fun renderHourHandBitmap(spec: WatchFaceSpec): Bitmap {
        val w = 32
        val h = 148
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val timeColor = parseColorSafe(spec.timeColorHex, Color.WHITE)
        val accent = parseColorSafe(spec.accentColorHex, 0xFFF59E0B.toInt())

        val body = Path().apply {
            moveTo(16f, 8f)
            lineTo(24f, 34f)
            lineTo(21f, 136f)
            lineTo(11f, 136f)
            lineTo(8f, 34f)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = timeColor
            style = Paint.Style.FILL
            setShadowLayer(4f, 0f, 2f, 0xAA000000.toInt())
        }
        canvas.drawPath(body, paint)

        val lume = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(14f, 28f, 18f, 96f), 2f, 2f, lume)
        canvas.drawCircle(16f, 124f, 7f, paint)
        return bmp
    }

    /**
     * 24x196 minute hand with pivot at (12, 170) -> pivotX=0.5, pivotY=0.8673.
     */
    fun renderMinuteHandBitmap(spec: WatchFaceSpec): Bitmap {
        val w = 24
        val h = 196
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val timeColor = parseColorSafe(spec.timeColorHex, Color.WHITE)

        val body = Path().apply {
            moveTo(12f, 6f)
            lineTo(18f, 30f)
            lineTo(16f, 184f)
            lineTo(8f, 184f)
            lineTo(6f, 30f)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = timeColor
            style = Paint.Style.FILL
            setShadowLayer(4f, 0f, 2f, 0xAA000000.toInt())
        }
        canvas.drawPath(body, paint)

        val spine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x55000000
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(10.8f, 34f, 13.2f, 145f), 1.5f, 1.5f, spine)
        canvas.drawCircle(12f, 170f, 6f, paint)
        return bmp
    }

    /**
     * 16x220 white-tinted second hand (tinted dynamically via WFF `tintColor` on watch)
     * with pivot at (8, 180) -> pivotX=0.5, pivotY=0.8182.
     */
    fun renderSecondHandBitmap(): Bitmap {
        val w = 16
        val h = 220
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(6.8f, 8f, 9.2f, 212f), 1.2f, 1.2f, paint)
        canvas.drawCircle(8f, 180f, 5.5f, paint)
        return bmp
    }

    fun renderCompositePreviewBitmap(
        spec: WatchFaceSpec,
        bgBitmap: Bitmap?,
        dialBitmap: Bitmap?,
        ambientMode: Boolean,
        hour: Int,
        minute: Int,
        second: Float
    ): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawFullWatchFace(canvas, spec, bgBitmap, dialBitmap, ambientMode, hour, minute, second)
        return bmp
    }

    /**
     * Draws a full 450x450 circular watch face frame onto [canvas] (used both for live preview
     * and for generating the APK's `res/drawable-nodpi-v4/preview.png`).
     */
    fun drawFullWatchFace(
        canvas: Canvas,
        spec: WatchFaceSpec,
        bgBitmap: Bitmap?,
        dialBitmap: Bitmap?,
        ambientMode: Boolean,
        hour: Int,
        minute: Int,
        second: Float
    ) {
        val cx = SIZE / 2f
        val cy = SIZE / 2f
        val accent = parseColorSafe(spec.accentColorHex, 0xFFF59E0B.toInt())
        val timeColor = parseColorSafe(spec.timeColorHex, Color.WHITE)

        // Clip to circle
        val clipPath = Path().apply { addCircle(cx, cy, SIZE / 2f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawColor(Color.BLACK)

        // 1. Background
        if (!ambientMode) {
            if (bgBitmap != null) {
                canvas.drawBitmap(bgBitmap, 0f, 0f, null)
            } else {
                drawBackground(canvas, spec, null)
            }
        }

        // 2. Dial overlay
        if (spec.dialStyle != DialStyle.NONE) {
            val dialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = if (ambientMode) 90 else 235 }
            if (dialBitmap != null) {
                canvas.drawBitmap(dialBitmap, 0f, 0f, dialPaint)
            } else {
                drawDialOverlay(canvas, spec)
            }
        }

        // 3. Outer Battery Arc (preview at 84%)
        if (spec.showBatteryArc) {
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
                color = 0x33FFFFFF
                alpha = if (ambientMode) 40 else 220
            }
            val arcRect = RectF(10f, 10f, 440f, 440f)
            canvas.drawArc(arcRect, -90f, 360f, false, trackPaint)
            val fillArc = Paint(trackPaint).apply {
                color = accent
                alpha = if (ambientMode) 90 else 225
            }
            canvas.drawArc(arcRect, -90f, 360f * 0.84f, false, fillArc)
        }

        // 4. Date line
        if (spec.showDate) {
            val dateY = if (spec.clockStyle == ClockStyle.DIGITAL) 110f else 134f
            val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                alpha = if (ambientMode) 150 else 255
                textSize = 21f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("SAT 26 DEC", cx, dateY, datePaint)
        }

        // 5. Clock
        val displayHour = if (spec.use24Hour) hour else {
            val h12 = hour % 12
            if (h12 == 0) 12 else h12
        }
        val timeText = "${displayHour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

        if (spec.clockStyle == ClockStyle.DIGITAL) {
            val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = timeColor
                alpha = if (ambientMode) 195 else 255
                textSize = 92f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(timeText, cx, 224f, timePaint)

            if (spec.showSeconds && !ambientMode) {
                val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accent
                    textSize = 28f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(second.toInt().toString().padStart(2, '0'), cx, 274f, secPaint)
            }
        } else {
            // Hybrid digital pill behind hands
            if (spec.clockStyle == ClockStyle.HYBRID) {
                val pillRect = RectF(149f, 245f, 301f, 283f)
                val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xB8050A14.toInt()
                    alpha = if (ambientMode) 100 else 190
                }
                val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.4f
                    color = accent
                    alpha = if (ambientMode) 110 else 220
                }
                canvas.drawRoundRect(pillRect, 19f, 19f, pillBg)
                canvas.drawRoundRect(pillRect, 19f, 19f, pillBorder)
                val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = timeColor
                    alpha = if (ambientMode) 185 else 255
                    textSize = 24f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(timeText, cx, 273f, pillText)
            }

            // Analog hands
            val hourAngle = ((hour % 12) + minute / 60f) * 30f
            val minAngle = (minute + second / 60f) * 6f
            val secAngle = second * 6f

            // Hour hand
            canvas.save()
            canvas.rotate(hourAngle, cx, cy)
            val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = timeColor
                alpha = if (ambientMode) 180 else 255
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawRoundRect(RectF(cx - 6f, cy - 112f, cx + 6f, cy + 16f), 6f, 6f, hp)
            val lume = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            canvas.drawRoundRect(RectF(cx - 2f, cy - 92f, cx + 2f, cy - 28f), 2f, 2f, lume)
            canvas.restore()

            // Minute hand
            canvas.save()
            canvas.rotate(minAngle, cx, cy)
            val mp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = timeColor
                alpha = if (ambientMode) 180 else 255
            }
            canvas.drawRoundRect(RectF(cx - 4.2f, cy - 160f, cx + 4.2f, cy + 18f), 4f, 4f, mp)
            canvas.restore()

            // Second hand
            if (spec.showSeconds && !ambientMode) {
                canvas.save()
                canvas.rotate(secAngle, cx, cy)
                val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
                canvas.drawRoundRect(RectF(cx - 1.5f, cy - 172f, cx + 1.5f, cy + 32f), 1.5f, 1.5f, sp)
                canvas.drawCircle(cx, cy, 5.5f, sp)
                canvas.restore()
            } else {
                canvas.drawCircle(cx, cy, 5.5f, hp)
            }
        }

        // 6. Stats row (Steps / Heart Rate)
        if (!ambientMode && (spec.showSteps || spec.showHeartRate)) {
            val statsY = when {
                spec.showComplications -> 318f
                spec.clockStyle == ClockStyle.DIGITAL -> 334f
                else -> 344f
            }
            val statPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 18f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            when {
                spec.showSteps && spec.showHeartRate -> {
                    statPaint.color = 0xFFE2E8F0.toInt()
                    canvas.drawText("6,420 STEPS", 152f, statsY, statPaint)
                    statPaint.color = 0xFFFCA5A5.toInt()
                    canvas.drawText("72 BPM", 298f, statsY, statPaint)
                }
                spec.showSteps -> {
                    statPaint.color = 0xFFE2E8F0.toInt()
                    canvas.drawText("6,420 STEPS", cx, statsY, statPaint)
                }
                spec.showHeartRate -> {
                    statPaint.color = 0xFFFCA5A5.toInt()
                    canvas.drawText("72 BPM", cx, statsY, statPaint)
                }
            }
        }

        // 7. Two Complication Pills
        if (!ambientMode && spec.showComplications) {
            drawPreviewPill(canvas, 104f, 344f, "6.4k", accent)
            drawPreviewPill(canvas, 234f, 344f, "84%", accent)
        }

        canvas.restore()
    }

    private fun drawPreviewPill(canvas: Canvas, x: Float, y: Float, text: String, accent: Int) {
        val rect = RectF(x + 1f, y + 1f, x + 111f, y + 39f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xC4060A12.toInt() }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = 0xAA64748B.toInt()
        }
        canvas.drawRoundRect(rect, 19f, 19f, bg)
        canvas.drawRoundRect(rect, 19f, 19f, stroke)

        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        canvas.drawCircle(x + 22f, y + 20f, 5f, dot)

        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF1F5F9.toInt()
            textSize = 17f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(text, x + 66f, y + 26f, tp)
    }

    fun parseColorSafe(hex: String, fallback: Int): Int {
        return runCatching { Color.parseColor(hex) }.getOrDefault(fallback)
    }

    private fun toPngBytes(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }
}
