package com.joe.watchbeam.kids

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Giant interactive circular Galaxy Watch8 canvas for WatchBeam Kids:
 *  - Animates all placed stickers live at 30 FPS matching the exact WFF v2 watch animations
 *  - Supports tap-to-select and 1-finger drag-and-drop for EVERY sticker AND the kid's name stamp!
 */
class KidsWatchCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onStickerSelected: ((uid: Long?) -> Unit)? = null
    var onStickerMoved: ((uid: Long, xRatio: Float, yRatio: Float) -> Unit)? = null
    var onNameMoved: ((xRatio: Float, yRatio: Float) -> Unit)? = null

    private var spec: KidsWatchFaceSpec = KidsWatchFaceSpec.starterScene()
    private var selectedStickerUid: Long? = null
    private var draggingStickerUid: Long? = null
    private var draggingName: Boolean = false

    private var cachedPhotoPath: String? = null
    private var cachedPhoto: Bitmap? = null
    private var cachedBackdrop: Bitmap? = null
    private var cachedDial: Bitmap? = null
    private var cachedPlasmaAmbient: Bitmap? = null
    private var cachedBackdropKey: String = ""
    private var cachedDialKey: String = ""
    private var cachedPlasmaKey: String = ""

    private var touchBoltX: Float? = null
    private var touchBoltY: Float? = null
    private var touchBoltHeld: Boolean = false
    private var touchBoltReleaseMs: Long = 0L

    private val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        color = 0xFF334A82.toInt()
    }
    private val bezelAccent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = 0xFF38BDF8.toInt()
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (isAttachedToWindow && visibility == VISIBLE) {
                invalidate()
                postDelayed(this, 33L) // Smooth 30 FPS animated preview!
            }
        }
    }

    fun setSpec(newSpec: KidsWatchFaceSpec, selectedUid: Long? = selectedStickerUid) {
        spec = newSpec
        selectedStickerUid = selectedUid?.takeIf { uid -> newSpec.stickers.any { it.uid == uid } }

        val bgKey = "${newSpec.backdrop.name}|${newSpec.customPhotoPath.orEmpty()}"
        if (bgKey != cachedBackdropKey || cachedBackdrop == null) {
            if (newSpec.customPhotoPath != cachedPhotoPath) {
                cachedPhoto?.recycle()
                cachedPhoto = KidsArtworkRenderer.loadPhotoBitmap(newSpec.customPhotoPath)
                cachedPhotoPath = newSpec.customPhotoPath
            }
            cachedBackdrop?.recycle()
            cachedBackdrop = KidsArtworkRenderer.renderBackdropBitmap(newSpec, cachedPhoto)
            cachedBackdropKey = bgKey
        }

        val dialKey = "${newSpec.clockStyle.name}|${newSpec.backdrop.name}|${newSpec.showDate}|${newSpec.showSteps}|${newSpec.showBattery}|${newSpec.stickManHeroEnabled}|${newSpec.stickManOutfit.name}|${newSpec.stickManRide.name}|${newSpec.stickManCap.name}"
        if (dialKey != cachedDialKey || cachedDial == null) {
            cachedDial?.recycle()
            cachedDial = KidsArtworkRenderer.renderDialOverlayBitmap(newSpec)
            cachedDialKey = dialKey
        }

        val plasmaKey = if (newSpec.backdrop.isPlasma) newSpec.backdrop.name else "NONE"
        if (plasmaKey != cachedPlasmaKey) {
            cachedPlasmaAmbient?.recycle()
            cachedPlasmaAmbient = if (newSpec.backdrop.isPlasma) {
                KidsArtworkRenderer.renderPlasmaAmbientBitmap(newSpec)
            } else {
                null
            }
            cachedPlasmaKey = plasmaKey
        }
        invalidate()
    }

    fun setSelectedSticker(uid: Long?) {
        selectedStickerUid = uid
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

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val side = minOf(width, height).toFloat()
        if (side <= 24f) return super.onTouchEvent(event)
        val pad = 12f
        val drawDiameter = side - pad * 2f
        val scale = drawDiameter / KidsArtworkRenderer.SIZE.toFloat()
        val left = (width - drawDiameter) / 2f
        val top = (height - drawDiameter) / 2f

        fun toCanvas450(tx: Float, ty: Float, clampRadius: Float = 182f): Pair<Float, Float> {
            var cx450 = (tx - left) / scale
            var cy450 = (ty - top) / scale
            val dx = cx450 - 225f
            val dy = cy450 - 225f
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist > clampRadius && dist > 0.01f) {
                cx450 = 225f + dx * (clampRadius / dist)
                cy450 = 225f + dy * (clampRadius / dist)
            }
            return cx450 to cy450
        }

        val (cx450, cy450) = toCanvas450(event.x, event.y, clampRadius = 182f)
        val (boltX, boltY) = toCanvas450(event.x, event.y, clampRadius = 212f)
        val lightningActive = spec.touchLightningEnabled || spec.backdrop.isPlasma

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // 1. Check if kid tapped their custom name stamp
                val cleanName = spec.customName.trim()
                if (cleanName.isNotEmpty()) {
                    val nx = 450f * spec.nameXRatio
                    val ny = 450f * spec.nameYRatio
                    if (abs(cx450 - nx) <= spec.nameSize.boxW * 0.55f &&
                        abs(cy450 - ny) <= spec.nameSize.boxH * 0.85f
                    ) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                        draggingName = true
                        draggingStickerUid = null
                        invalidate()
                        return true
                    }
                }

                // 2. Check stickers topmost-first
                val cal = Calendar.getInstance()
                val secFloat = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
                val secMs = secFloat * 1000f
                val hit = spec.stickers.indices.reversed().firstOrNull { idx ->
                    val st = spec.stickers[idx]
                    val (sx, sy) = currentStickerCenter(idx, st, secMs)
                    val hitR = maxOf(st.size.px * 0.60f, 52f)
                    hypot((cx450 - sx).toDouble(), (cy450 - sy).toDouble()) <= hitR
                }

                if (hit != null) {
                    val st = spec.stickers[hit]
                    parent?.requestDisallowInterceptTouchEvent(true)
                    selectedStickerUid = st.uid
                    draggingStickerUid = st.uid
                    draggingName = false
                    onStickerSelected?.invoke(st.uid)
                    invalidate()
                    return true
                } else {
                    if (selectedStickerUid != null) {
                        selectedStickerUid = null
                        onStickerSelected?.invoke(null)
                        invalidate()
                    }
                    // 3. Touch anywhere on the watch screen -> LIVE CRACKLING LIGHTNING!
                    if (lightningActive) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                        touchBoltX = boltX
                        touchBoltY = boltY
                        touchBoltHeld = true
                        touchBoltReleaseMs = 0L
                        invalidate()
                        return true
                    }
                    return false
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val xr = (cx450 / 450f).coerceIn(0.14f, 0.86f)
                val yr = (cy450 / 450f).coerceIn(0.14f, 0.86f)
                if (draggingName) {
                    spec = spec.copy(nameXRatio = xr.coerceIn(0.18f, 0.82f), nameYRatio = yr.coerceIn(0.10f, 0.90f))
                    invalidate()
                    return true
                }
                val uid = draggingStickerUid
                if (uid != null) {
                    spec = spec.copy(
                        stickers = spec.stickers.map { st ->
                            if (st.uid == uid) {
                                val nextMotion = if (st.motion == KidsStickerMotion.ORBIT_RIM) KidsStickerMotion.BOUNCE else st.motion
                                st.copy(xRatio = xr, yRatio = yr, motion = nextMotion)
                            } else st
                        }
                    )
                    invalidate()
                    return true
                }
                if (touchBoltHeld && lightningActive) {
                    touchBoltX = boltX
                    touchBoltY = boltY
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val xr = (cx450 / 450f).coerceIn(0.14f, 0.86f)
                val yr = (cy450 / 450f).coerceIn(0.14f, 0.86f)
                if (draggingName) {
                    draggingName = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    onNameMoved?.invoke(xr.coerceIn(0.18f, 0.82f), yr.coerceIn(0.10f, 0.90f))
                    invalidate()
                    return true
                }
                val uid = draggingStickerUid
                if (uid != null) {
                    draggingStickerUid = null
                    parent?.requestDisallowInterceptTouchEvent(false)
                    onStickerMoved?.invoke(uid, xr, yr)
                    invalidate()
                    return true
                }
                if (touchBoltHeld) {
                    touchBoltHeld = false
                    touchBoltReleaseMs = System.currentTimeMillis()
                    parent?.requestDisallowInterceptTouchEvent(false)
                    invalidate()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun currentStickerCenter(idx: Int, st: KidsPlacedSticker, secMs: Float): Pair<Float, Float> {
        if (st.motion == KidsStickerMotion.ORBIT_RIM) {
            val deg = ((idx * 60) % 360) + secMs * 0.006f
            val rad = Math.toRadians(deg.toDouble())
            val r = 225f - (24f + st.size.px / 2f)
            val cx = 225f + (sin(rad) * r).toFloat()
            val cy = 225f - (cos(rad) * r).toFloat()
            return cx to cy
        }
        return (450f * st.xRatio) to (450f * st.yRatio)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        if (side <= 0f) return

        val pad = 12f
        val drawDiameter = side - pad * 2f
        val scale = drawDiameter / KidsArtworkRenderer.SIZE.toFloat()
        val cx = width / 2f
        val cy = height / 2f

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        canvas.drawCircle(cx, cy, drawDiameter / 2f + 4f, bodyPaint)

        canvas.save()
        canvas.translate(cx - drawDiameter / 2f, cy - drawDiameter / 2f)
        canvas.scale(scale, scale)

        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val secFloat = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
        val nowMs = System.currentTimeMillis()
        val boltIntensity = when {
            touchBoltHeld -> 1f
            touchBoltReleaseMs > 0L -> {
                val elapsed = (nowMs - touchBoltReleaseMs).coerceAtLeast(0L)
                if (elapsed < 420L) 1f - (elapsed / 420f) else 0f
            }
            else -> 0f
        }

        KidsArtworkRenderer.drawLiveWatchFace(
            canvas = canvas,
            spec = spec,
            backdropBmp = cachedBackdrop,
            dialBmp = cachedDial,
            hour = hour,
            minute = minute,
            secondFloat = secFloat,
            selectedStickerUid = selectedStickerUid,
            selectedName = draggingName,
            plasmaAmbientBmp = cachedPlasmaAmbient,
            touchBoltX = touchBoltX,
            touchBoltY = touchBoltY,
            touchBoltIntensity = boltIntensity,
            nowMs = nowMs
        )
        canvas.restore()

        canvas.drawCircle(cx, cy, drawDiameter / 2f + 4f, bezelPaint)
        canvas.drawCircle(cx, cy, drawDiameter / 2f + 9f, bezelAccent)
    }
}
