package com.joe.watchbeam.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.util.Calendar
import kotlin.math.hypot

/**
 * Interactive circular Galaxy Watch8 preview widget that renders the current [WatchFaceSpec]
 * live at 15 fps (with realistic dark graphite watch bezel and Interactive / AOD mode toggle),
 * or displays a loaded Watch Face APK with draggable 12-character custom text!
 */
class WatchFacePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onTextDragged: ((xRatio: Float, yRatio: Float) -> Unit)? = null

    private var spec: WatchFaceSpec = WatchFaceSpec()
    private var ambientPreview: Boolean = false
    private var cachedPhotoPath: String? = null
    private var cachedPhoto: Bitmap? = null
    private var cachedBg: Bitmap? = null
    private var cachedDial: Bitmap? = null
    private var cachedRobot: RobotArtworkRenderer.RobotBitmaps? = null
    private var loadedApkBitmap: Bitmap? = null
    private var loadedApkTextStamp: WffApkEditor.CustomTextStamp? = null
    private var blankCanvas: Boolean = true
    private var isDraggingText: Boolean = false

    private val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        color = 0xFF2B3447.toInt()
    }
    private val bezelHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = 0x5594A3B8
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (isAttachedToWindow && visibility == VISIBLE) {
                invalidate()
                val delayMs = when {
                    blankCanvas || loadedApkBitmap != null -> 1000L
                    spec.robotEnabled && !ambientPreview -> 33L // smooth 30fps animated robot!
                    spec.clockStyle != ClockStyle.DIGITAL && spec.sweepSeconds && !ambientPreview -> 66L
                    else -> 1000L
                }
                postDelayed(this, delayMs)
            }
        }
    }

    fun setBlankCanvas(blank: Boolean) {
        blankCanvas = blank
        invalidate()
    }

    fun setLoadedApkPreview(bitmap: Bitmap?, stamp: WffApkEditor.CustomTextStamp?) {
        blankCanvas = false
        if (loadedApkBitmap !== bitmap) {
            loadedApkBitmap?.recycle()
            loadedApkBitmap = bitmap
        }
        loadedApkTextStamp = stamp
        invalidate()
    }

    fun updateLoadedApkTextStamp(stamp: WffApkEditor.CustomTextStamp?) {
        loadedApkTextStamp = stamp
        invalidate()
    }

    fun clearLoadedApkPreview() {
        loadedApkBitmap?.recycle()
        loadedApkBitmap = null
        loadedApkTextStamp = null
        isDraggingText = false
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val stamp = loadedApkTextStamp
        val canDrag = loadedApkBitmap != null && stamp != null && stamp.text.trim().isNotEmpty()
        if (!canDrag) return super.onTouchEvent(event)

        val side = minOf(width, height).toFloat()
        if (side <= 24f) return super.onTouchEvent(event)
        val pad = 12f
        val drawDiameter = side - pad * 2f
        val scale = drawDiameter / WatchFaceArtworkRenderer.SIZE.toFloat()
        val left = (width - drawDiameter) / 2f
        val top = (height - drawDiameter) / 2f

        fun updateFromTouch(tx: Float, ty: Float): Pair<Float, Float> {
            var cx450 = (tx - left) / scale
            var cy450 = (ty - top) / scale
            // Keep comfortably inside circular watch dial
            val dx = cx450 - 225f
            val dy = cy450 - 225f
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            val maxRadius = 175f
            if (dist > maxRadius && dist > 0.01f) {
                cx450 = 225f + dx * (maxRadius / dist)
                cy450 = 225f + dy * (maxRadius / dist)
            }
            val xr = (cx450 / 450f).coerceIn(0.18f, 0.82f)
            val yr = (cy450 / 450f).coerceIn(0.10f, 0.90f)
            loadedApkTextStamp = loadedApkTextStamp?.copy(xRatio = xr, yRatio = yr)
            invalidate()
            return xr to yr
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                isDraggingText = true
                updateFromTouch(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDraggingText) {
                    updateFromTouch(event.x, event.y)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDraggingText) {
                    val (xr, yr) = updateFromTouch(event.x, event.y)
                    isDraggingText = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    invalidate()
                    onTextDragged?.invoke(xr, yr)
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    fun updateSpec(newSpec: WatchFaceSpec) {
        val bgChanged = newSpec.backdropStyle != spec.backdropStyle ||
            newSpec.customPhotoPath != spec.customPhotoPath ||
            newSpec.bgDimPercent != spec.bgDimPercent ||
            (newSpec.backdropStyle == BackdropStyle.CYBER_GRID && newSpec.accentColorHex != spec.accentColorHex) ||
            cachedBg == null
        val dialChanged = newSpec.dialStyle != spec.dialStyle ||
            newSpec.accentColorHex != spec.accentColorHex ||
            newSpec.effectiveOuterRing != spec.effectiveOuterRing ||
            cachedDial == null
        val robotChanged = newSpec.robotEnabled != spec.robotEnabled ||
            newSpec.robotHead != spec.robotHead ||
            newSpec.robotEyes != spec.robotEyes ||
            newSpec.robotHeadTop != spec.robotHeadTop ||
            newSpec.robotBody != spec.robotBody ||
            newSpec.robotChestCore != spec.robotChestCore ||
            newSpec.robotBackGear != spec.robotBackGear ||
            newSpec.robotArms != spec.robotArms ||
            newSpec.robotRightArm != spec.robotRightArm ||
            newSpec.robotLegs != spec.robotLegs ||
            newSpec.robotArmor != spec.robotArmor ||
            newSpec.accentColorHex != spec.accentColorHex ||
            (newSpec.robotEnabled && cachedRobot == null)

        val animRateChanged = newSpec.robotEnabled != spec.robotEnabled
        spec = newSpec

        if (bgChanged) {
            if (newSpec.customPhotoPath != cachedPhotoPath) {
                cachedPhoto?.recycle()
                cachedPhoto = WatchFaceArtworkRenderer.loadPhotoBitmap(newSpec.customPhotoPath)
                cachedPhotoPath = newSpec.customPhotoPath
            }
            cachedBg?.recycle()
            val bg = Bitmap.createBitmap(
                WatchFaceArtworkRenderer.SIZE,
                WatchFaceArtworkRenderer.SIZE,
                Bitmap.Config.ARGB_8888
            )
            WatchFaceArtworkRenderer.drawBackground(Canvas(bg), newSpec, cachedPhoto)
            cachedBg = bg
        }

        if (dialChanged) {
            cachedDial?.recycle()
            cachedDial = WatchFaceArtworkRenderer.renderDialOverlayBitmap(newSpec)
        }

        if (robotChanged) {
            cachedRobot?.recycleAll()
            cachedRobot = if (newSpec.robotEnabled) {
                RobotArtworkRenderer.renderBitmaps(newSpec)
            } else {
                null
            }
        }

        if (animRateChanged && isAttachedToWindow) {
            removeCallbacks(tickRunnable)
            post(tickRunnable)
        }

        invalidate()
    }

    fun setAmbientPreview(ambient: Boolean) {
        ambientPreview = ambient
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(tickRunnable)
        post(tickRunnable)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tickRunnable)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val maxSide = (resources.displayMetrics.density * 260).toInt()
        val size = if (hMode == MeasureSpec.EXACTLY && h > 0) {
            minOf(w, h)
        } else {
            w.coerceAtMost(maxSide)
        }
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        if (side <= 0f) return

        val pad = 12f
        val drawDiameter = side - pad * 2f
        val scale = drawDiameter / WatchFaceArtworkRenderer.SIZE.toFloat()

        // Watch body outer circle
        val cx = width / 2f
        val cy = height / 2f
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        canvas.drawCircle(cx, cy, drawDiameter / 2f + 4f, bodyPaint)

        canvas.save()
        canvas.translate(cx - drawDiameter / 2f, cy - drawDiameter / 2f)
        canvas.scale(scale, scale)

        val apkBmp = loadedApkBitmap
        if (apkBmp != null && !apkBmp.isRecycled) {
            drawLoadedApkPreview(canvas, apkBmp, loadedApkTextStamp)
        } else if (blankCanvas) {
            drawBlankWatchCanvas(canvas)
        } else {
            val cal = Calendar.getInstance()
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val minute = cal.get(Calendar.MINUTE)
            val sec = cal.get(Calendar.SECOND) +
                if (spec.sweepSeconds || spec.robotEnabled) cal.get(Calendar.MILLISECOND) / 1000f else 0f

            WatchFaceArtworkRenderer.drawFullWatchFace(
                canvas = canvas,
                spec = spec,
                bgBitmap = cachedBg,
                dialBitmap = cachedDial,
                ambientMode = ambientPreview,
                hour = hour,
                minute = minute,
                second = sec,
                robotBitmaps = cachedRobot
            )
        }
        canvas.restore()

        // Galaxy Watch8 graphite metallic bezel ring
        canvas.drawCircle(cx, cy, drawDiameter / 2f + 4f, bezelPaint)
        canvas.drawCircle(cx, cy, drawDiameter / 2f + 9f, bezelHighlight)
    }

    private fun drawBlankWatchCanvas(canvas: Canvas) {
        val clipPath = android.graphics.Path().apply {
            addCircle(225f, 225f, 225f, android.graphics.Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawColor(0xFF0A0F1A.toInt())

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = 0x4464748B
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 10f), 0f)
        }
        canvas.drawCircle(225f, 225f, 190f, ringPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE2E8F0.toInt()
            textSize = 24f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF94A3B8.toInt()
            textSize = 18f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Ready to Build", 225f, 206f, titlePaint)
        canvas.drawText("Tap a face below", 225f, 240f, subPaint)
        canvas.drawText("or open Robots", 225f, 266f, subPaint)
        canvas.restore()
    }

    private fun drawLoadedApkPreview(
        canvas: Canvas,
        apkBmp: Bitmap,
        stamp: WffApkEditor.CustomTextStamp?
    ) {
        val clipPath = android.graphics.Path().apply {
            addCircle(225f, 225f, 225f, android.graphics.Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawColor(Color.BLACK)

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = if (ambientPreview) 115 else 255
        }
        val dest = android.graphics.RectF(0f, 0f, 450f, 450f)
        canvas.drawBitmap(apkBmp, null, dest, imgPaint)

        // Draw live 12-character custom text stamp at exact WffApkEditor coordinates!
        val text = stamp?.text?.trim()?.take(WffApkEditor.MAX_CUSTOM_TEXT_LENGTH).orEmpty()
        if (text.isNotEmpty() && stamp != null) {
            val pillW = stamp.size.pillW.toFloat()
            val pillH = stamp.size.pillH.toFloat()
            val clampedX = stamp.xRatio.coerceIn(0.18f, 0.82f)
            val clampedY = stamp.yRatio.coerceIn(0.10f, 0.90f)
            val pillX = ((450f * clampedX) - pillW / 2f).coerceIn(16f, 450f - pillW - 16f)
            val pillY = ((450f * clampedY) - pillH / 2f).coerceIn(18f, 450f - pillH - 18f)
            val radius = pillH / 2f
            val accentColor = runCatching { Color.parseColor(stamp.colorHex) }.getOrDefault(0xFFF59E0B.toInt())

            if (isDraggingText) {
                val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                    color = 0xAA38BDF8.toInt()
                    pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f, 6f), 0f)
                }
                val guideRect = android.graphics.RectF(pillX - 6f, pillY - 6f, pillX + pillW + 6f, pillY + pillH + 6f)
                canvas.drawRoundRect(guideRect, radius + 6f, radius + 6f, guidePaint)
            }

            if (stamp.showPill && !ambientPreview) {
                val pillRect = android.graphics.RectF(pillX + 1f, pillY + 1f, pillX + pillW - 1f, pillY + pillH - 1f)
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = 0xCC080D18.toInt()
                }
                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.6f
                    color = accentColor
                }
                canvas.drawRoundRect(pillRect, radius, radius, fillPaint)
                canvas.drawRoundRect(pillRect, radius, radius, strokePaint)
            }

            val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                alpha = if (ambientPreview) 150 else 255
                textSize = stamp.size.fontSize.toFloat()
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val fm = txtPaint.fontMetrics
            val baseline = pillY + pillH / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(text, pillX + pillW / 2f, baseline, txtPaint)
        }
        canvas.restore()
    }
}
