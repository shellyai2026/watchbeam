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
        val secBmp = renderSecondHandBitmap(spec)
        val robotPngs = RobotArtworkRenderer.renderPngAssets(spec)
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
                handSecondPng = toPngBytes(secBmp),
                partHeadPng = robotPngs.headPng,
                partBodyPng = robotPngs.bodyPng,
                partArmLeftPng = robotPngs.armLeftPng,
                partArmRightPng = robotPngs.armRightPng,
                partLegsPng = robotPngs.legsPng,
                partFxPng = robotPngs.fxPng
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
        val accent = parseColorSafe(spec.accentColorHex, 0xFFF59E0B.toInt())

        if (spec.backdropStyle == BackdropStyle.CUSTOM_PHOTO && customPhoto != null) {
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
                    paint.shader = null
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1f
                    paint.color = 0x14FFFFFF
                    for (rad in 40..215 step 10) {
                        canvas.drawCircle(cx, cy, rad.toFloat(), paint)
                    }
                }
                BackdropStyle.CARBON_FIBER -> {
                    canvas.drawColor(0xFF0B0E14.toInt())
                    val cell = 12
                    val light = Paint().apply { color = 0xFF18202C.toInt() }
                    val mid = Paint().apply { color = 0xFF111620.toInt() }
                    val hi = Paint().apply { color = 0x18FFFFFF }
                    for (y in 0 until SIZE step cell) {
                        val rowIdx = y / cell
                        for (x in 0 until SIZE step cell) {
                            val colIdx = x / cell
                            val p = if ((rowIdx + colIdx) % 2 == 0) light else mid
                            canvas.drawRect(x.toFloat(), y.toFloat(), (x + cell - 1).toFloat(), (y + cell - 1).toFloat(), p)
                            if ((rowIdx + colIdx) % 2 == 0) {
                                canvas.drawRect(x.toFloat(), y.toFloat(), (x + cell - 1).toFloat(), (y + 3).toFloat(), hi)
                            }
                        }
                    }
                }
                BackdropStyle.SUNBURST_BLUE -> {
                    paint.shader = RadialGradient(
                        cx, cy * 0.72f, r * 1.15f,
                        intArrayOf(0xFF1E4E8C.toInt(), 0xFF0F274A.toInt(), 0xFF050D1A.toInt()),
                        floatArrayOf(0f, 0.56f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), paint)
                    paint.shader = null
                    val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 2.5f
                        color = 0x14BAE6FD
                    }
                    for (deg in 0 until 360 step 6) {
                        val rad = Math.toRadians(deg.toDouble())
                        canvas.drawLine(cx, cy, cx + (cos(rad) * r).toFloat(), cy + (sin(rad) * r).toFloat(), rayPaint)
                    }
                }
                BackdropStyle.CYBER_GRID -> {
                    paint.shader = RadialGradient(
                        cx, cy, r * 1.1f,
                        intArrayOf(0xFF0E1B30.toInt(), 0xFF070C18.toInt(), 0xFF020408.toInt()),
                        floatArrayOf(0f, 0.6f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), paint)
                    paint.shader = null
                    val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1f
                        color = Color.argb(42, Color.red(accent), Color.green(accent), Color.blue(accent))
                    }
                    for (step in 25 until SIZE step 25) {
                        canvas.drawLine(step.toFloat(), 0f, step.toFloat(), SIZE.toFloat(), gridPaint)
                        canvas.drawLine(0f, step.toFloat(), SIZE.toFloat(), step.toFloat(), gridPaint)
                    }
                    canvas.drawCircle(cx, cy, 130f, gridPaint)
                    canvas.drawCircle(cx, cy, 78f, gridPaint)
                }
                BackdropStyle.SUNSET_HORIZON -> {
                    paint.shader = LinearGradient(
                        0f, 0f, 0f, SIZE.toFloat(),
                        intArrayOf(0xFF1A1038.toInt(), 0xFF4C1D4E.toInt(), 0xFF8C2F39.toInt(), 0xFF1F0D18.toInt()),
                        floatArrayOf(0f, 0.42f, 0.72f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), paint)
                    paint.shader = null
                    drawStarfield(canvas, seed = 77L)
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

        val hasOuterRing = spec.effectiveOuterRing != OuterRingMode.NONE
        val outerR = if (hasOuterRing) 202f else 214f

        when (spec.dialStyle) {
            DialStyle.MINIMAL_DOTS -> {
                for (i in 0 until 12) {
                    val angle = Math.toRadians((i * 30 - 90).toDouble())
                    val dotR = if (i % 3 == 0) 4.8f else 2.6f
                    val dist = outerR - 8f
                    fillPaint.color = if (i % 3 == 0) accent else 0xAAFFFFFF.toInt()
                    canvas.drawCircle(cx + (cos(angle) * dist).toFloat(), cy + (sin(angle) * dist).toFloat(), dotR, fillPaint)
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
                    drawRadialTick(canvas, cx, cy, outerR, outerR - len, angle, tickPaint)
                }
            }
            DialStyle.CARDINAL_NUMERALS -> {
                for (i in 0 until 12) {
                    if (i % 3 == 0) continue
                    val angle = Math.toRadians((i * 30 - 90).toDouble())
                    tickPaint.strokeWidth = 2.6f
                    tickPaint.color = 0xAAFFFFFF.toInt()
                    drawRadialTick(canvas, cx, cy, outerR, outerR - 11f, angle, tickPaint)
                }
                drawDialLabels(canvas, cx, cy, outerR - 16f, 26f, accent, Typeface.SANS_SERIF, listOf("12" to -90.0, "3" to 0.0, "6" to 90.0, "9" to 180.0))
            }
            DialStyle.SPORT_CHRONO -> {
                tickPaint.strokeWidth = 1.6f
                tickPaint.color = 0x44FFFFFF
                canvas.drawCircle(cx, cy, outerR, tickPaint)
                for (i in 0 until 60) {
                    val angle = Math.toRadians((i * 6 - 90).toDouble())
                    val isFive = i % 5 == 0
                    val len = if (isFive) 14f else 6f
                    tickPaint.strokeWidth = if (isFive) 3.2f else 1.4f
                    tickPaint.color = if (i % 15 == 0) accent else if (isFive) 0xEEFFFFFF.toInt() else 0x66FFFFFF
                    drawRadialTick(canvas, cx, cy, outerR, outerR - len, angle, tickPaint)
                }
                val labels = (5..60 step 5).map { m -> m.toString().padStart(2, '0') to (m * 6 - 90).toDouble() }
                drawDialLabels(canvas, cx, cy, outerR - 25f, 14f, 0xCCCBD5E1.toInt(), Typeface.MONOSPACE, labels)
            }
            DialStyle.ROMAN_NUMERALS -> {
                // Classic luxury railway minute track + XII · III · VI · IX
                tickPaint.strokeWidth = 1.2f
                tickPaint.color = 0x55FFFFFF
                canvas.drawCircle(cx, cy, outerR, tickPaint)
                canvas.drawCircle(cx, cy, outerR - 7f, tickPaint)
                for (i in 0 until 60) {
                    val angle = Math.toRadians((i * 6 - 90).toDouble())
                    tickPaint.strokeWidth = if (i % 5 == 0) 2.2f else 1.0f
                    tickPaint.color = if (i % 15 == 0) accent else 0x88FFFFFF.toInt()
                    drawRadialTick(canvas, cx, cy, outerR, outerR - 7f, angle, tickPaint)
                }
                drawDialLabels(canvas, cx, cy, outerR - 24f, 22f, accent, Typeface.SERIF, listOf("XII" to -90.0, "III" to 0.0, "VI" to 90.0, "IX" to 180.0))
                val minorRomans = listOf("I" to -60.0, "II" to -30.0, "IV" to 30.0, "V" to 60.0, "VII" to 120.0, "VIII" to 150.0, "X" to 210.0, "XI" to 240.0)
                drawDialLabels(canvas, cx, cy, outerR - 24f, 15f, 0xCCFFFFFF.toInt(), Typeface.SERIF, minorRomans)
            }
            DialStyle.FULL_NUMERALS -> {
                for (i in 0 until 60) {
                    val angle = Math.toRadians((i * 6 - 90).toDouble())
                    tickPaint.strokeWidth = if (i % 5 == 0) 2.4f else 1.0f
                    tickPaint.color = if (i % 5 == 0) accent else 0x55FFFFFF
                    drawRadialTick(canvas, cx, cy, outerR, outerR - (if (i % 5 == 0) 9f else 4f), angle, tickPaint)
                }
                val labels = (1..12).map { h -> h.toString() to (h * 30 - 90).toDouble() }
                drawDialLabels(canvas, cx, cy, outerR - 23f, 20f, 0xF0FFFFFF.toInt(), Typeface.SANS_SERIF, labels)
            }
            DialStyle.COMPASS_BEZEL -> {
                tickPaint.strokeWidth = 1.4f
                tickPaint.color = 0x5594A3B8
                canvas.drawCircle(cx, cy, outerR, tickPaint)
                canvas.drawCircle(cx, cy, outerR - 32f, tickPaint)
                for (deg in 0 until 360 step 5) {
                    val angle = Math.toRadians((deg - 90).toDouble())
                    val isCard = deg % 90 == 0
                    val is30 = deg % 30 == 0
                    val len = when {
                        isCard -> 12f
                        is30 -> 10f
                        else -> 5f
                    }
                    tickPaint.strokeWidth = if (isCard) 2.8f else if (is30) 1.8f else 1.0f
                    tickPaint.color = if (deg == 0) 0xFFF43F5E.toInt() else if (isCard) accent else 0x88CBD5E1.toInt()
                    drawRadialTick(canvas, cx, cy, outerR, outerR - len, angle, tickPaint)
                }
                drawDialLabels(canvas, cx, cy, outerR - 20f, 16f, 0xFFF43F5E.toInt(), Typeface.SANS_SERIF, listOf("N" to -90.0))
                drawDialLabels(canvas, cx, cy, outerR - 20f, 16f, accent, Typeface.SANS_SERIF, listOf("E" to 0.0, "S" to 90.0, "W" to 180.0))
                val bearings = listOf("30" to -60.0, "60" to -30.0, "120" to 30.0, "150" to 60.0, "210" to 120.0, "240" to 150.0, "300" to 210.0, "330" to 240.0)
                drawDialLabels(canvas, cx, cy, outerR - 20f, 11f, 0xAACBD5E1.toInt(), Typeface.MONOSPACE, bearings)
            }
            DialStyle.DIVER_BEZEL -> {
                // Bold diver inverted 12 o'clock triangle + luminous baton/dot indices + 15/30/45
                val tri = Path().apply {
                    moveTo(cx, cy - outerR + 22f)
                    lineTo(cx - 11f, cy - outerR + 3f)
                    lineTo(cx + 11f, cy - outerR + 3f)
                    close()
                }
                fillPaint.color = accent
                canvas.drawPath(tri, fillPaint)
                for (i in 1 until 12) {
                    val angle = Math.toRadians((i * 30 - 90).toDouble())
                    val dist = outerR - 13f
                    val x = cx + (cos(angle) * dist).toFloat()
                    val y = cy + (sin(angle) * dist).toFloat()
                    if (i % 3 == 0) {
                        tickPaint.strokeWidth = 6.5f
                        tickPaint.color = 0xF0FFFFFF.toInt()
                        drawRadialTick(canvas, cx, cy, outerR - 3f, outerR - 21f, angle, tickPaint)
                    } else {
                        fillPaint.color = 0xEEFFFFFF.toInt()
                        canvas.drawCircle(x, y, 5.5f, fillPaint)
                    }
                }
                for (i in 0 until 60) {
                    if (i % 5 == 0) continue
                    val angle = Math.toRadians((i * 6 - 90).toDouble())
                    tickPaint.strokeWidth = 1.4f
                    tickPaint.color = if (i <= 15) accent else 0x55FFFFFF
                    drawRadialTick(canvas, cx, cy, outerR, outerR - 6f, angle, tickPaint)
                }
            }
            DialStyle.NONE -> Unit
        }
    }

    private fun drawRadialTick(canvas: Canvas, cx: Float, cy: Float, r1: Float, r2: Float, angleRad: Double, paint: Paint) {
        val ca = cos(angleRad).toFloat()
        val sa = sin(angleRad).toFloat()
        canvas.drawLine(cx + ca * r1, cy + sa * r1, cx + ca * r2, cy + sa * r2, paint)
    }

    private fun drawDialLabels(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        textSize: Float,
        color: Int,
        family: Typeface,
        labels: List<Pair<String, Double>>
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = textSize
            typeface = Typeface.create(family, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val fm = p.fontMetrics
        val textHalf = (fm.descent + fm.ascent) / 2f
        labels.forEach { (label, deg) ->
            val rad = Math.toRadians(deg)
            val x = cx + (cos(rad) * radius).toFloat()
            val y = cy + (sin(rad) * radius).toFloat() - textHalf
            canvas.drawText(label, x, y, p)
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
        val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = timeColor
            style = Paint.Style.FILL
            setShadowLayer(4f, 0f, 2f, 0xAA000000.toInt())
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.FILL
        }

        when (spec.handStyle) {
            HandStyle.CLASSIC_SWORD -> {
                val body = Path().apply {
                    moveTo(16f, 8f); lineTo(24f, 34f); lineTo(21f, 136f); lineTo(11f, 136f); lineTo(8f, 34f); close()
                }
                canvas.drawPath(body, mainPaint)
                canvas.drawRoundRect(RectF(14f, 28f, 18f, 96f), 2f, 2f, accentPaint)
            }
            HandStyle.DAUPHINE_LUXURY -> {
                val leftFacet = Path().apply {
                    moveTo(16f, 6f); lineTo(7f, 124f); lineTo(16f, 136f); close()
                }
                val rightFacet = Path().apply {
                    moveTo(16f, 6f); lineTo(25f, 124f); lineTo(16f, 136f); close()
                }
                canvas.drawPath(leftFacet, mainPaint)
                val darkFacet = Paint(mainPaint).apply { color = darkenColor(timeColor, 0.72f) }
                canvas.drawPath(rightFacet, darkFacet)
            }
            HandStyle.DIVER_LUMINOUS -> {
                canvas.drawRoundRect(RectF(12.5f, 24f, 19.5f, 136f), 3.5f, 3.5f, mainPaint)
                // Bold luminous arrow tip + diver circle
                val arrow = Path().apply {
                    moveTo(16f, 6f); lineTo(26f, 32f); lineTo(6f, 32f); close()
                }
                canvas.drawPath(arrow, mainPaint)
                canvas.drawCircle(16f, 58f, 9f, mainPaint)
                canvas.drawCircle(16f, 58f, 5.5f, accentPaint)
            }
            HandStyle.MINIMAL_BATON -> {
                canvas.drawRoundRect(RectF(12.5f, 14f, 19.5f, 134f), 3.5f, 3.5f, mainPaint)
            }
            HandStyle.SKELETON_SPORT -> {
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = timeColor
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }
                canvas.drawRoundRect(RectF(10.5f, 22f, 21.5f, 132f), 4f, 4f, stroke)
                val tip = Path().apply {
                    moveTo(16f, 6f); lineTo(22f, 26f); lineTo(10f, 26f); close()
                }
                canvas.drawPath(tip, accentPaint)
            }
        }
        canvas.drawCircle(16f, 124f, 7f, mainPaint)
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
        val accent = parseColorSafe(spec.accentColorHex, 0xFFF59E0B.toInt())
        val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = timeColor
            style = Paint.Style.FILL
            setShadowLayer(4f, 0f, 2f, 0xAA000000.toInt())
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }

        when (spec.handStyle) {
            HandStyle.CLASSIC_SWORD -> {
                val body = Path().apply {
                    moveTo(12f, 6f); lineTo(18f, 30f); lineTo(16f, 184f); lineTo(8f, 184f); lineTo(6f, 30f); close()
                }
                canvas.drawPath(body, mainPaint)
                val spine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 }
                canvas.drawRoundRect(RectF(10.8f, 34f, 13.2f, 145f), 1.5f, 1.5f, spine)
            }
            HandStyle.DAUPHINE_LUXURY -> {
                val leftFacet = Path().apply {
                    moveTo(12f, 4f); lineTo(5.5f, 170f); lineTo(12f, 184f); close()
                }
                val rightFacet = Path().apply {
                    moveTo(12f, 4f); lineTo(18.5f, 170f); lineTo(12f, 184f); close()
                }
                canvas.drawPath(leftFacet, mainPaint)
                val darkFacet = Paint(mainPaint).apply { color = darkenColor(timeColor, 0.72f) }
                canvas.drawPath(rightFacet, darkFacet)
            }
            HandStyle.DIVER_LUMINOUS -> {
                canvas.drawRoundRect(RectF(8.5f, 12f, 15.5f, 184f), 3.5f, 3.5f, mainPaint)
                canvas.drawRoundRect(RectF(10.2f, 22f, 13.8f, 128f), 1.8f, 1.8f, accentPaint)
            }
            HandStyle.MINIMAL_BATON -> {
                canvas.drawRoundRect(RectF(9.2f, 10f, 14.8f, 182f), 2.8f, 2.8f, mainPaint)
            }
            HandStyle.SKELETON_SPORT -> {
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = timeColor
                    style = Paint.Style.STROKE
                    strokeWidth = 2.6f
                }
                canvas.drawRoundRect(RectF(7.5f, 24f, 16.5f, 180f), 3.5f, 3.5f, stroke)
                val tip = Path().apply {
                    moveTo(12f, 5f); lineTo(16.5f, 26f); lineTo(7.5f, 26f); close()
                }
                canvas.drawPath(tip, accentPaint)
            }
        }
        canvas.drawCircle(12f, 170f, 6f, mainPaint)
        return bmp
    }

    /**
     * 16x220 white-tinted second hand (tinted dynamically via WFF `tintColor` on watch)
     * with pivot at (8, 180) -> pivotX=0.5, pivotY=0.8182.
     */
    fun renderSecondHandBitmap(spec: WatchFaceSpec = WatchFaceSpec()): Bitmap {
        val w = 16
        val h = 220
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(6.8f, 8f, 9.2f, 212f), 1.2f, 1.2f, paint)
        if (spec.handStyle == HandStyle.DIVER_LUMINOUS || spec.handStyle == HandStyle.SKELETON_SPORT) {
            // Lollipop counterweight tip on diver/sport second hand
            canvas.drawCircle(8f, 38f, 4.5f, paint)
        }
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
        second: Float,
        robotBitmaps: RobotArtworkRenderer.RobotBitmaps? = null
    ) {
        val cx = SIZE / 2f
        val cy = SIZE / 2f
        val accent = parseColorSafe(spec.accentColorHex, 0xFFF59E0B.toInt())
        val timeColor = parseColorSafe(spec.timeColorHex, Color.WHITE)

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

        // 3. Outer Ring Gauge
        drawPreviewOuterRing(canvas, spec.effectiveOuterRing, accent, ambientMode)

        // 4. Modular Animated Robot Assembly
        if (spec.robotEnabled) {
            RobotArtworkRenderer.drawRobotLive(
                canvas = canvas,
                spec = spec,
                bitmaps = robotBitmaps,
                ambientMode = ambientMode,
                second = second
            )
        }

        // 5. Custom Text Signature / Nameplate (up to 12 chars, works on BOTH Robot & Classic faces!)
        val cleanSig = spec.customSignature.trim().take(WffApkEditor.MAX_CUSTOM_TEXT_LENGTH)
        if (cleanSig.isNotEmpty()) {
            if (spec.robotEnabled) {
                val pillRect = RectF(136f, 309f, 314f, 333f)
                if (!ambientMode) {
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = 0xCC080D18.toInt()
                    }
                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.4f
                        color = accent
                    }
                    canvas.drawRoundRect(pillRect, 12f, 12f, fillPaint)
                    canvas.drawRoundRect(pillRect, 12f, 12f, strokePaint)
                }
                val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    alpha = if (ambientMode) 145 else 255
                    textSize = 15f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(cleanSig, cx, 326f, sigPaint)
            } else {
                val sigY = if (spec.showDate) 77f else 97f
                val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFE2E8F0.toInt()
                    alpha = if (ambientMode) 120 else 235
                    textSize = 15f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(cleanSig, cx, sigY, sigPaint)
            }
        }

        // 6. Date line
        if (spec.showDate) {
            val dateY = when {
                spec.robotEnabled -> 44f
                spec.clockStyle == ClockStyle.DIGITAL -> 108f
                else -> 130f
            }
            val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                alpha = if (ambientMode) 150 else 255
                textSize = if (spec.robotEnabled) 15f else 20f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val dateLabel = when (spec.dateFormatStyle) {
                DateFormatStyle.DAY_DATE_MONTH -> "SUN 27 DEC"
                DateFormatStyle.SHORT_NUMERIC -> "27 / 12"
                DateFormatStyle.MONTH_DAY -> "DEC 27"
            }
            canvas.drawText(dateLabel, cx, dateY, datePaint)
        }

        // 7. Weather strip
        if (spec.showWeather && !spec.robotEnabled && !ambientMode) {
            val wxY = if (spec.clockStyle == ClockStyle.DIGITAL) 134f else 154f
            val wxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFBAE6FD.toInt()
                textSize = 15f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("26°C · Partly Cloudy", cx, wxY, wxPaint)
        }

        // 8. Clock
        val displayHour = if (spec.use24Hour) hour else {
            val h12 = hour % 12
            if (h12 == 0) 12 else h12
        }
        val timeText = "${displayHour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

        if (spec.robotEnabled && spec.clockStyle == ClockStyle.DIGITAL) {
            val headerText = if (spec.showSeconds && !ambientMode) {
                "$timeText:${second.toInt().toString().padStart(2, '0')}"
            } else {
                timeText
            }
            val headerSize = if (spec.showSeconds) 36f else 46f
            val headerTf = when (spec.clockFontStyle) {
                ClockFontStyle.TACTICAL_MONO -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                ClockFontStyle.THIN_ELEGANT -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = timeColor
                alpha = if (ambientMode) 195 else 255
                textSize = headerSize
                typeface = headerTf
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(headerText, cx, 84f, headerPaint)
        } else if (spec.clockStyle == ClockStyle.DIGITAL) {
            val (fontSize, tf) = when (spec.clockFontStyle) {
                ClockFontStyle.BOLD_MODERN -> 90f to Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                ClockFontStyle.TACTICAL_MONO -> 82f to Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                ClockFontStyle.THIN_ELEGANT -> 88f to Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                ClockFontStyle.GIANT_CENTER -> 100f to Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val timeY = if (spec.showWeather) 228f else 222f
            val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = timeColor
                alpha = if (ambientMode) 195 else 255
                textSize = fontSize
                typeface = tf
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(timeText, cx, timeY, timePaint)

            if (spec.showSeconds && !ambientMode) {
                val secPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accent
                    textSize = 26f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(second.toInt().toString().padStart(2, '0'), cx, if (spec.showWeather) 276f else 272f, secPaint)
            }
        } else {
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
                    typeface = Typeface.create(
                        if (spec.clockFontStyle == ClockFontStyle.TACTICAL_MONO) Typeface.MONOSPACE else Typeface.SANS_SERIF,
                        if (spec.clockFontStyle == ClockFontStyle.THIN_ELEGANT) Typeface.NORMAL else Typeface.BOLD
                    )
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(timeText, cx, 273f, pillText)
            }

            // Draw exact sculpted hand bitmaps matching the compiled APK!
            val hourAngle = ((hour % 12) + minute / 60f) * 30f
            val minAngle = (minute + second / 60f) * 6f
            val secAngle = second * 6f

            val hourBmp = renderHourHandBitmap(spec)
            val minBmp = renderMinuteHandBitmap(spec)
            val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                isFilterBitmap = true
                alpha = if (ambientMode) 185 else 255
            }

            canvas.save()
            canvas.rotate(hourAngle, cx, cy)
            canvas.drawBitmap(hourBmp, 209f, 101f, handPaint)
            canvas.restore()

            canvas.save()
            canvas.rotate(minAngle, cx, cy)
            canvas.drawBitmap(minBmp, 213f, 55f, handPaint)
            canvas.restore()

            hourBmp.recycle()
            minBmp.recycle()

            if (spec.showSeconds && !ambientMode) {
                canvas.save()
                canvas.rotate(secAngle, cx, cy)
                val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
                canvas.drawRoundRect(RectF(cx - 1.3f, cy - 172f, cx + 1.3f, cy + 32f), 1.3f, 1.3f, sp)
                if (spec.handStyle == HandStyle.DIVER_LUMINOUS || spec.handStyle == HandStyle.SKELETON_SPORT) {
                    canvas.drawCircle(cx, cy - 142f, 4.5f, sp)
                }
                canvas.drawCircle(cx, cy, 5.5f, sp)
                canvas.restore()
            }
        }

        // 9. Telemetry row (Steps / Distance km / Heart Rate / Battery %)
        if (!ambientMode) {
            val items = mutableListOf<Pair<Int, String>>()
            if (spec.showSteps) items.add(0xFFE2E8F0.toInt() to "6420 STP")
            if (spec.showDistanceKm) items.add(0xFF34D399.toInt() to "4.9 km")
            if (spec.showHeartRate) items.add(0xFFFCA5A5.toInt() to "72 BPM")
            if (spec.showBatteryText) items.add(0xFFFDE68A.toInt() to "BAT 84%")
            if (items.isNotEmpty()) {
                val statsY = when {
                    spec.robotEnabled && spec.showComplications -> 358f
                    spec.robotEnabled -> 372f
                    spec.showComplications -> 316f
                    spec.clockStyle == ClockStyle.DIGITAL -> 334f
                    else -> 344f
                }
                val totalW = when (items.size) {
                    1 -> 220f
                    2 -> 280f
                    3 -> 318f
                    else -> 340f
                }
                val startX = (SIZE - totalW) / 2f
                val colW = totalW / items.size
                val statPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = when (items.size) {
                        1 -> 19f
                        2 -> 17f
                        3 -> 14f
                        else -> 12f
                    }
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                items.forEachIndexed { idx, (col, txt) ->
                    statPaint.color = col
                    canvas.drawText(txt, startX + idx * colW + colW / 2f, statsY, statPaint)
                }
            }
        }

        // 10. Two Complication Pills
        if (!ambientMode && spec.showComplications) {
            val compY = if (spec.robotEnabled) 368f else 344f
            val leftX = if (spec.robotEnabled) 108f else 104f
            val rightX = if (spec.robotEnabled) 230f else 234f
            drawPreviewPill(canvas, leftX, compY, spec.leftComplication.previewSample, accent)
            drawPreviewPill(canvas, rightX, compY, spec.rightComplication.previewSample, accent)
        }

        canvas.restore()
    }

    private fun drawPreviewOuterRing(canvas: Canvas, mode: OuterRingMode, accent: Int, ambientMode: Boolean) {
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            color = 0x33FFFFFF
            alpha = if (ambientMode) 40 else 220
        }
        val fillPaint = Paint(trackPaint).apply {
            color = accent
            alpha = if (ambientMode) 90 else 225
        }
        val arcRect = RectF(10f, 10f, 440f, 440f)
        when (mode) {
            OuterRingMode.NONE -> Unit
            OuterRingMode.BATTERY_ARC -> {
                canvas.drawArc(arcRect, -90f, 360f, false, trackPaint)
                canvas.drawArc(arcRect, -90f, 360f * 0.84f, false, fillPaint)
            }
            OuterRingMode.STEPS_ARC -> {
                canvas.drawArc(arcRect, -90f, 360f, false, trackPaint)
                canvas.drawArc(arcRect, -90f, 360f * 0.64f, false, fillPaint)
            }
            OuterRingMode.DUAL_SPLIT -> {
                val r = RectF(9f, 9f, 441f, 441f)
                // Left hemisphere (195..345 WFF -> +105..+255 Android degrees): Battery
                canvas.drawArc(r, 105f, 150f, false, trackPaint)
                canvas.drawArc(r, 105f, 150f * 0.84f, false, fillPaint)
                // Right hemisphere (15..165 WFF -> -75..+75 Android degrees): Steps
                canvas.drawArc(r, -75f, 150f, false, trackPaint)
                val stepPaint = Paint(fillPaint).apply { color = 0xFF34D399.toInt() }
                canvas.drawArc(r, -75f, 150f * 0.64f, false, stepPaint)
            }
            OuterRingMode.ACCENT_RIM -> {
                val rim = Paint(fillPaint).apply { strokeWidth = 3f }
                canvas.drawArc(RectF(8f, 8f, 442f, 442f), -90f, 360f, false, rim)
            }
        }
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
        canvas.drawCircle(x + 20f, y + 20f, 4.5f, dot)

        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF1F5F9.toInt()
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(text, x + 65f, y + 25f, tp)
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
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
