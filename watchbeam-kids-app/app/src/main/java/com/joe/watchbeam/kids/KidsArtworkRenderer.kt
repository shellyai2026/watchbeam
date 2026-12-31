package com.joe.watchbeam.kids

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Cartoon vector illustration engine for WatchBeam Kids:
 *  - Renders 9 bright illustrated 450x450 scenes (+ user photos)
 *  - Renders 41 distinct, bold-outlined animated cartoon stickers (trains, monster trucks,
 *    cars, planes, robots, dinosaurs, animals, space & fun)
 *  - Renders color-coded Learning Analog & Cartoon Gloved-Arm clock hands + 1–12 dial
 *  - Composites live animated previews & exports all PNG assets for Watch8 WFF v2 APKs
 */
object KidsArtworkRenderer {

    const val SIZE = 450
    private const val STICKER_RENDER_PX = 180

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF0F172A.toInt()
        strokeWidth = 4.5f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }

    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        this.color = color
        strokeWidth = width
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    fun loadPhotoBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val f = File(path)
        if (!f.exists()) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    fun renderBackdropBitmap(spec: KidsWatchFaceSpec, photo: Bitmap? = null): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        drawBackdrop(Canvas(bmp), spec, photo)
        return bmp
    }

    fun drawBackdrop(canvas: Canvas, spec: KidsWatchFaceSpec, photo: Bitmap? = null) {
        val w = SIZE.toFloat()
        val h = SIZE.toFloat()
        when (spec.backdrop) {
            KidsBackdrop.CUSTOM_PHOTO -> {
                if (photo != null && !photo.isRecycled) {
                    val scale = maxOf(w / photo.width, h / photo.height)
                    val sw = photo.width * scale
                    val sh = photo.height * scale
                    val left = (w - sw) / 2f
                    val top = (h - sh) / 2f
                    canvas.drawBitmap(photo, null, RectF(left, top, left + sw, top + sh), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    canvas.drawRect(0f, 0f, w, h, fill(0x38000000))
                } else {
                    drawSunnyPark(canvas)
                }
            }
            KidsBackdrop.PLASMA_BLUE -> drawPlasmaOrb(canvas, KidsBackdrop.PLASMA_BLUE)
            KidsBackdrop.PLASMA_PURPLE -> drawPlasmaOrb(canvas, KidsBackdrop.PLASMA_PURPLE)
            KidsBackdrop.PLASMA_RED -> drawPlasmaOrb(canvas, KidsBackdrop.PLASMA_RED)
            KidsBackdrop.PLASMA_GREEN -> drawPlasmaOrb(canvas, KidsBackdrop.PLASMA_GREEN)
            KidsBackdrop.PLASMA_GOLD -> drawPlasmaOrb(canvas, KidsBackdrop.PLASMA_GOLD)
            KidsBackdrop.PLASMA_RAINBOW -> drawPlasmaOrb(canvas, KidsBackdrop.PLASMA_RAINBOW)
            KidsBackdrop.VINTAGE_CREAM -> drawVintageCream(canvas)
            KidsBackdrop.CLASSIC_SLATE -> drawClassicSlate(canvas)
            KidsBackdrop.RETRO_DIGITAL -> drawRetroDigital(canvas)
            KidsBackdrop.NEON_DIGITAL -> drawNeonDigital(canvas)
            KidsBackdrop.COMIC_POP -> drawComicPop(canvas)
            KidsBackdrop.SKATE_PARK -> drawSkatePark(canvas)
            KidsBackdrop.BLANK_BLACK -> canvas.drawColor(Color.BLACK)
            KidsBackdrop.BLANK_WHITE -> canvas.drawColor(0xFFF8FAFC.toInt())
            KidsBackdrop.SUNNY_PARK -> drawSunnyPark(canvas)
            KidsBackdrop.RACE_TRACK -> drawRaceTrack(canvas)
            KidsBackdrop.TRAIN_VALLEY -> drawTrainValley(canvas)
            KidsBackdrop.OUTER_SPACE -> drawOuterSpace(canvas)
            KidsBackdrop.NEON_CYBER -> drawNeonCyber(canvas)
            KidsBackdrop.GAMER_RGB -> drawGamerRgb(canvas)
            KidsBackdrop.SKATE_GRAFFITI -> drawSkateGraffiti(canvas)
            KidsBackdrop.SUNSET_SURF -> drawSunsetSurf(canvas)
            KidsBackdrop.AURORA_PEAKS -> drawAuroraPeaks(canvas)
            KidsBackdrop.STADIUM_LIGHTS -> drawStadiumLights(canvas)
            KidsBackdrop.CARBON_SPEED -> drawCarbonSpeed(canvas)
            KidsBackdrop.OCEAN_WAVES -> drawOceanWaves(canvas)
            KidsBackdrop.DINO_JUNGLE -> drawDinoJungle(canvas)
            KidsBackdrop.RAINBOW_SKY -> drawRainbowSky(canvas)
            KidsBackdrop.NIGHT_STARS -> drawNightStars(canvas)
            KidsBackdrop.CONSTRUCTION -> drawConstruction(canvas)
        }
    }

    // ==================== 6 COLOURED PLASMA BALLS & HIGH-VOLTAGE LIGHTNING ====================

    private data class PlasmaPalette(
        val deepBg: Int,
        val midGlow: Int,
        val primaryArc: Int,
        val secondaryArc: Int,
        val rimGlow: Int,
        val rainbow: Boolean = false
    )

    private fun plasmaPaletteFor(spec: KidsWatchFaceSpec): PlasmaPalette =
        if (spec.backdrop.isPlasma) {
            plasmaPaletteForBackdrop(spec.backdrop)
        } else {
            val col = runCatching { Color.parseColor(spec.lightningColorHex) }.getOrDefault(0xFF38BDF8.toInt())
            PlasmaPalette(
                deepBg = 0xFF020617.toInt(),
                midGlow = (col and 0x00FFFFFF) or 0x55000000,
                primaryArc = col,
                secondaryArc = 0xFFA855F7.toInt(),
                rimGlow = col,
                rainbow = false
            )
        }

    private fun plasmaPaletteForBackdrop(bg: KidsBackdrop): PlasmaPalette = when (bg) {
        KidsBackdrop.PLASMA_PURPLE -> PlasmaPalette(
            deepBg = 0xFF070214.toInt(),
            midGlow = 0xFF4C1D95.toInt(),
            primaryArc = 0xFFC084FC.toInt(),
            secondaryArc = 0xFFEC4899.toInt(),
            rimGlow = 0xFFA855F7.toInt()
        )
        KidsBackdrop.PLASMA_RED -> PlasmaPalette(
            deepBg = 0xFF140305.toInt(),
            midGlow = 0xFF7F1D1D.toInt(),
            primaryArc = 0xFFEF4444.toInt(),
            secondaryArc = 0xFFF97316.toInt(),
            rimGlow = 0xFFF87171.toInt()
        )
        KidsBackdrop.PLASMA_GREEN -> PlasmaPalette(
            deepBg = 0xFF021409.toInt(),
            midGlow = 0xFF14532D.toInt(),
            primaryArc = 0xFF22C55E.toInt(),
            secondaryArc = 0xFFA3E635.toInt(),
            rimGlow = 0xFF4ADE80.toInt()
        )
        KidsBackdrop.PLASMA_GOLD -> PlasmaPalette(
            deepBg = 0xFF140D02.toInt(),
            midGlow = 0xFF78350F.toInt(),
            primaryArc = 0xFFFACC15.toInt(),
            secondaryArc = 0xFFFB923C.toInt(),
            rimGlow = 0xFFFDE047.toInt()
        )
        KidsBackdrop.PLASMA_RAINBOW -> PlasmaPalette(
            deepBg = 0xFF060416.toInt(),
            midGlow = 0xFF312E81.toInt(),
            primaryArc = 0xFF22D3EE.toInt(),
            secondaryArc = 0xFFEC4899.toInt(),
            rimGlow = 0xFFC084FC.toInt(),
            rainbow = true
        )
        else -> PlasmaPalette(
            deepBg = 0xFF020918.toInt(),
            midGlow = 0xFF1E3A8A.toInt(),
            primaryArc = 0xFF22D3EE.toInt(),
            secondaryArc = 0xFF3B82F6.toInt(),
            rimGlow = 0xFF38BDF8.toInt()
        )
    }

    private val rainbowArcColors = intArrayOf(
        0xFF22D3EE.toInt(), 0xFFEC4899.toInt(), 0xFFFACC15.toInt(),
        0xFF4ADE80.toInt(), 0xFFA855F7.toInt(), 0xFFFB923C.toInt()
    )

    private fun drawPlasmaOrb(c: Canvas, bg: KidsBackdrop) {
        val pal = plasmaPaletteForBackdrop(bg)
        // Deep glass globe interior radial glow
        val globe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                225f, 225f, 225f,
                intArrayOf(pal.primaryArc, pal.midGlow, pal.deepBg, 0xFF01030A.toInt()),
                floatArrayOf(0.0f, 0.34f, 0.78f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, 450f, 450f, globe)

        // Subtle electrified outer glass rim
        c.drawCircle(225f, 225f, 217f, stroke((pal.rimGlow and 0x00FFFFFF) or 0xAA000000.toInt(), 8f))
        c.drawCircle(225f, 225f, 209f, stroke((pal.primaryArc and 0x00FFFFFF) or 0x55000000, 2.5f))

        // Glossy 3D glass sphere top-left reflection arc
        c.drawArc(RectF(26f, 26f, 424f, 424f), 205f, 65f, false, stroke(0x28FFFFFF, 12f))

        // Center glowing Tesla electrode core!
        val coreGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                225f, 225f, 64f,
                intArrayOf(Color.WHITE, pal.primaryArc, (pal.secondaryArc and 0x00FFFFFF) or 0x44000000, 0x00000000),
                floatArrayOf(0.0f, 0.30f, 0.65f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(225f, 225f, 64f, coreGlow)
        c.drawCircle(225f, 225f, 17f, fill(Color.WHITE))
        c.drawCircle(225f, 225f, 22f, stroke((pal.primaryArc and 0x00FFFFFF) or 0xCC000000.toInt(), 4f))
    }

    /** Renders 450x450 transparent rotating electric plasma tendrils radiating from center orb! */
    fun renderPlasmaAmbientBitmap(spec: KidsWatchFaceSpec): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pal = plasmaPaletteFor(spec)
        val rays = 7
        for (i in 0 until rays) {
            val baseAngle = (i * (360.0 / rays) + 14.0) * PI / 180.0
            val len = 188f + (i % 3) * 10f
            val ex = (225.0 + cos(baseAngle) * len).toFloat()
            val ey = (225.0 + sin(baseAngle) * len).toFloat()
            val col = when {
                pal.rainbow -> rainbowArcColors[i % rainbowArcColors.size]
                i % 2 == 0 -> pal.primaryArc
                else -> pal.secondaryArc
            }
            drawCracklingBolt(c, 225f, 225f, ex, ey, col, seed = 100 + i * 37, thickness = 3.2f, branches = 2, impactFlare = true)
        }
        return bmp
    }

    /** Renders all 9 tap-triggered lightning animation frames (diagonal, cardinal, and center nova)! */
    fun renderLightningBoltFrames(spec: KidsWatchFaceSpec): Map<String, ByteArray> {
        val pal = plasmaPaletteFor(spec)
        val out = LinkedHashMap<String, ByteArray>()

        // 1. Diagonal bolts (225x225): shoot from bottom-right (225,225) = exact watch center toward top-left (36,36)
        for (f in 1..3) {
            val bmp = Bitmap.createBitmap(225, 225, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val col1 = if (pal.rainbow) rainbowArcColors[(f - 1) % rainbowArcColors.size] else pal.primaryArc
            val col2 = if (pal.rainbow) rainbowArcColors[(f + 2) % rainbowArcColors.size] else pal.secondaryArc
            drawCracklingBolt(c, 222f, 222f, 34f, 34f, col1, seed = f * 91 + 7, thickness = 6.2f, branches = 4, impactFlare = true)
            drawCracklingBolt(c, 222f, 222f, 54f, 26f, col2, seed = f * 53 + 19, thickness = 4.0f, branches = 2, impactFlare = false)
            out["bolt_d$f"] = toPng(bmp)
            bmp.recycle()
        }

        // 2. Cardinal bolts (200x200): shoot from bottom-center (100,200) = exact watch center straight UP to (100,22)
        for (f in 1..3) {
            val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val col1 = if (pal.rainbow) rainbowArcColors[(f + 1) % rainbowArcColors.size] else pal.primaryArc
            val col2 = if (pal.rainbow) rainbowArcColors[(f + 3) % rainbowArcColors.size] else pal.secondaryArc
            drawCracklingBolt(c, 100f, 198f, 100f, 22f, col1, seed = f * 131 + 11, thickness = 6.4f, branches = 4, impactFlare = true)
            drawCracklingBolt(c, 100f, 198f, 82f, 34f, col2, seed = f * 67 + 29, thickness = 3.8f, branches = 2, impactFlare = false)
            out["bolt_c$f"] = toPng(bmp)
            bmp.recycle()
        }

        // 3. Center Core Nova Burst (160x160): high-voltage starburst when tapping the center electrode!
        for (f in 1..3) {
            val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val flare = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    80f, 80f, 76f,
                    intArrayOf(Color.WHITE, pal.primaryArc, (pal.secondaryArc and 0x00FFFFFF) or 0x66000000, 0x00000000),
                    floatArrayOf(0f, 0.28f, 0.65f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(80f, 80f, 76f, flare)
            for (r in 0 until 8) {
                val a = (r * 45.0 + f * 15.0) * PI / 180.0
                val ex = (80.0 + cos(a) * 72.0).toFloat()
                val ey = (80.0 + sin(a) * 72.0).toFloat()
                val col = if (pal.rainbow) rainbowArcColors[(r + f) % rainbowArcColors.size] else if (r % 2 == 0) pal.primaryArc else pal.secondaryArc
                drawCracklingBolt(c, 80f, 80f, ex, ey, col, seed = f * 41 + r * 17, thickness = 4.4f, branches = 1, impactFlare = true)
            }
            out["bolt_o$f"] = toPng(bmp)
            bmp.recycle()
        }
        return out
    }

    /** Live interactive fingertip lightning drawn straight from center (225,225) to finger (tx,ty)! */
    fun drawLiveTouchLightning(
        c: Canvas,
        spec: KidsWatchFaceSpec,
        tx: Float,
        ty: Float,
        intensity: Float,
        timeMs: Long
    ) {
        if (intensity <= 0.02f) return
        val pal = plasmaPaletteFor(spec)
        val alphaInt = (intensity.coerceIn(0f, 1f) * 255f).toInt()
        val seedBase = ((timeMs / 45L) % 10000L).toInt() // crackles at ~22 Hz!
        val col1 = if (pal.rainbow) rainbowArcColors[seedBase % rainbowArcColors.size] else pal.primaryArc
        val col2 = if (pal.rainbow) rainbowArcColors[(seedBase + 2) % rainbowArcColors.size] else pal.secondaryArc

        c.saveLayerAlpha(0f, 0f, 450f, 450f, alphaInt)
        val dist = kotlin.math.hypot((tx - 225f).toDouble(), (ty - 225f).toDouble()).toFloat()
        if (dist < 38f) {
            // Tapped the center plasma core -> 8-way electric starburst!
            for (i in 0 until 8) {
                val a = (i * 45.0 + (seedBase % 30)) * PI / 180.0
                val ex = (225.0 + cos(a) * 145.0).toFloat()
                val ey = (225.0 + sin(a) * 145.0).toFloat()
                val col = if (pal.rainbow) rainbowArcColors[(i + seedBase) % rainbowArcColors.size] else if (i % 2 == 0) col1 else col2
                drawCracklingBolt(c, 225f, 225f, ex, ey, col, seed = seedBase * 19 + i * 31, thickness = 5.2f, branches = 2, impactFlare = true)
            }
        } else {
            // Twin high-voltage plasma bolts leaping from center electrode straight to your fingertip!
            drawCracklingBolt(c, 225f, 225f, tx, ty, col1, seed = seedBase * 23 + 3, thickness = 6.5f, branches = 4, impactFlare = true)
            drawCracklingBolt(c, 225f, 225f, tx, ty, col2, seed = seedBase * 37 + 17, thickness = 4.0f, branches = 2, impactFlare = false)
            // Secondary plasma arc leaping out from the opposite rim for dramatic Tesla feel
            val oppX = 225f - (tx - 225f) * 0.45f
            val oppY = 225f - (ty - 225f) * 0.45f
            drawCracklingBolt(c, 225f, 225f, oppX, oppY, col2, seed = seedBase * 13 + 7, thickness = 2.8f, branches = 1, impactFlare = false)
        }
        // Center electrode surge flash
        val coreSurge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(225f, 225f, 44f, intArrayOf(Color.WHITE, col1, 0x00000000), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawCircle(225f, 225f, 44f, coreSurge)
        c.restore()
    }

    /** Multi-pass glowing jagged lightning bolt renderer with branching forks & impact plasma flare. */
    private fun drawCracklingBolt(
        c: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        glowColor: Int,
        seed: Int,
        thickness: Float,
        branches: Int,
        impactFlare: Boolean
    ) {
        val rng = java.util.Random(seed.toLong())
        val dx = x2 - x1
        val dy = y2 - y1
        val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val nx = -dy / dist
        val ny = dx / dist
        val steps = 8
        val ptsX = FloatArray(steps + 1)
        val ptsY = FloatArray(steps + 1)
        ptsX[0] = x1; ptsY[0] = y1
        ptsX[steps] = x2; ptsY[steps] = y2

        val maxJitter = (dist * 0.14f).coerceIn(8f, 34f)
        for (i in 1 until steps) {
            val t = i.toFloat() / steps
            val env = sin(t * PI).toFloat()
            val offset = (rng.nextFloat() * 2f - 1f) * maxJitter * env
            ptsX[i] = x1 + dx * t + nx * offset
            ptsY[i] = y1 + dy * t + ny * offset
        }

        val mainPath = Path().apply {
            moveTo(ptsX[0], ptsY[0])
            for (i in 1..steps) lineTo(ptsX[i], ptsY[i])
        }

        // Triple-pass neon plasma glow: wide soft bloom -> bright colour bolt -> white-hot filament core
        c.drawPath(mainPath, stroke((glowColor and 0x00FFFFFF) or 0x55000000, thickness * 3.6f))
        c.drawPath(mainPath, stroke((glowColor and 0x00FFFFFF) or 0xCC000000.toInt(), thickness * 1.75f))
        c.drawPath(mainPath, stroke(Color.WHITE, (thickness * 0.65f).coerceAtLeast(1.6f)))

        // Forked lightning branches!
        for (b in 0 until branches) {
            val idx = 2 + rng.nextInt((steps - 3).coerceAtLeast(1))
            val bx0 = ptsX[idx]
            val by0 = ptsY[idx]
            val side = if (b % 2 == 0) 1f else -1f
            val bLen = dist * (0.20f + rng.nextFloat() * 0.18f)
            val bx1 = bx0 + (dx / dist) * bLen * 0.65f + nx * side * bLen * 0.65f
            val by1 = by0 + (dy / dist) * bLen * 0.65f + ny * side * bLen * 0.65f
            val midX = (bx0 + bx1) * 0.5f + nx * (rng.nextFloat() - 0.5f) * 14f
            val midY = (by0 + by1) * 0.5f + ny * (rng.nextFloat() - 0.5f) * 14f
            val fork = Path().apply { moveTo(bx0, by0); lineTo(midX, midY); lineTo(bx1, by1) }
            c.drawPath(fork, stroke((glowColor and 0x00FFFFFF) or 0x55000000, thickness * 2.1f))
            c.drawPath(fork, stroke(glowColor, thickness * 0.95f))
            c.drawPath(fork, stroke(Color.WHITE, (thickness * 0.35f).coerceAtLeast(1.1f)))
        }

        // Electrified plasma fingertip spark flare at impact point!
        if (impactFlare) {
            val flareR = (thickness * 4.5f).coerceIn(14f, 34f)
            val fl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    x2, y2, flareR,
                    intArrayOf(Color.WHITE, (glowColor and 0x00FFFFFF) or 0xDD000000.toInt(), 0x00000000),
                    floatArrayOf(0f, 0.40f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(x2, y2, flareR, fl)
        }
    }

    private fun drawVintageCream(c: Canvas) {
        // Warm vintage cream dial matching the iconic StickMan Cap watch!
        val dial = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(225f, 225f, 225f, 0xFFFAF4E4.toInt(), 0xFFEADEC0.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, dial)
        // Outer dark vintage bezel edge & crisp railway minute track
        c.drawCircle(225f, 225f, 221f, stroke(0xFF1F2937.toInt(), 8f))
        c.drawCircle(225f, 225f, 214f, stroke(0xFF111827.toInt(), 2.2f))
        c.drawCircle(225f, 225f, 206f, stroke(0xFF111827.toInt(), 1.8f))
        for (i in 0 until 60) {
            val rad = (i * 6.0 - 90.0) * PI / 180.0
            val major = i % 5 == 0
            val rIn = if (major) 202.0 else 206.0
            val rOut = 214.0
            c.drawLine(
                (225.0 + cos(rad) * rIn).toFloat(),
                (225.0 + sin(rad) * rIn).toFloat(),
                (225.0 + cos(rad) * rOut).toFloat(),
                (225.0 + sin(rad) * rOut).toFloat(),
                stroke(0xFF111827.toInt(), if (major) 3.4f else 1.5f)
            )
        }
        // Subtle inner vintage ring
        c.drawCircle(225f, 225f, 166f, stroke(0x28111827, 1.5f))
    }

    private fun drawClassicSlate(c: Canvas) {
        val dial = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(225f, 215f, 230f, 0xFF1E293B.toInt(), 0xFF090E1A.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, dial)
        c.drawCircle(225f, 225f, 216f, stroke(0xFFF59E0B.toInt(), 4f))
        c.drawCircle(225f, 225f, 206f, stroke(0x44F59E0B, 1.8f))
        for (i in 0 until 60) {
            val rad = (i * 6.0 - 90.0) * PI / 180.0
            val major = i % 5 == 0
            val rIn = if (major) 200.0 else 206.0
            val rOut = 214.0
            c.drawLine(
                (225.0 + cos(rad) * rIn).toFloat(),
                (225.0 + sin(rad) * rIn).toFloat(),
                (225.0 + cos(rad) * rOut).toFloat(),
                (225.0 + sin(rad) * rOut).toFloat(),
                stroke(if (major) 0xFFFDE047.toInt() else 0x8894A3B8.toInt(), if (major) 3.2f else 1.5f)
            )
        }
    }

    private fun drawRetroDigital(c: Canvas) {
        c.drawColor(0xFF061611.toInt())
        // Classic 80s/90s glowing emerald digital LCD frame & scanlines
        val scan = stroke(0x1822C55E, 1.5f)
        for (y in 12..440 step 12) {
            c.drawLine(0f, y.toFloat(), 450f, y.toFloat(), scan)
        }
        c.drawCircle(225f, 225f, 212f, stroke(0xFF16A34A.toInt(), 8f))
        c.drawCircle(225f, 225f, 198f, stroke(0xFF22C55E.toInt(), 2.5f))
        // Segmented LCD outer blocks
        for (i in 0 until 24) {
            val a = i * 15f
            c.drawArc(RectF(22f, 22f, 428f, 428f), a + 2f, 10f, false, stroke(if (i % 3 == 0) 0xFF4ADE80.toInt() else 0x5522C55E, 5f))
        }
        c.drawRoundRect(RectF(62f, 82f, 388f, 368f), 28f, 28f, stroke(0x444ADE80, 2.5f))
    }

    private fun drawNeonDigital(c: Canvas) {
        c.drawColor(0xFF030712.toInt())
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(225f, 225f, 210f, 0x2A22D3EE, 0x00000000, Shader.TileMode.CLAMP)
        }
        c.drawCircle(225f, 225f, 210f, glow)
        // Sci-fi neon HUD digital arcs
        c.drawArc(RectF(14f, 14f, 436f, 436f), -60f, 120f, false, stroke(0xFF22D3EE.toInt(), 8f))
        c.drawArc(RectF(14f, 14f, 436f, 436f), 120f, 120f, false, stroke(0xFFEC4899.toInt(), 8f))
        c.drawCircle(225f, 225f, 196f, stroke(0x4438BDF8, 2f))
        c.drawCircle(225f, 225f, 174f, stroke(0x33EC4899, 2f))
        for (i in 0 until 36) {
            val rad = (i * 10.0) * PI / 180.0
            c.drawLine(
                (225.0 + cos(rad) * 184.0).toFloat(),
                (225.0 + sin(rad) * 184.0).toFloat(),
                (225.0 + cos(rad) * 194.0).toFloat(),
                (225.0 + sin(rad) * 194.0).toFloat(),
                stroke(if (i % 3 == 0) 0xFF22D3EE.toInt() else 0x66A855F7, 2.5f)
            )
        }
    }

    private fun drawComicPop(c: Canvas) {
        c.drawColor(0xFFFEF08A.toInt())
        // Vibrant comic-book sunburst wedges radiating from center
        val rays = 16
        for (i in 0 until rays) {
            val start = i * (360f / rays)
            val col = if (i % 2 == 0) 0xFFFDE047.toInt() else 0xFF7DD3FC.toInt()
            c.drawArc(RectF(-60f, -60f, 510f, 510f), start, 360f / rays, true, fill(col))
        }
        // Subtle center radial burst glow
        val burst = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(225f, 225f, 155f, 0xCCFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        c.drawCircle(225f, 225f, 155f, burst)
        c.drawCircle(225f, 225f, 214f, stroke(0xFF0F172A.toInt(), 6f))
    }

    private fun drawSkatePark(c: Canvas) {
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 300f, 0xFF38BDF8.toInt(), 0xFFE0F2FE.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, sky)
        c.drawCircle(355f, 92f, 34f, fill(0xFFFDE047.toInt()))
        drawCloud(c, 108f, 96f, 28f)
        // Concrete skatepark half-pipe ramp curve!
        val ramp = Path().apply {
            moveTo(0f, 235f)
            quadTo(58f, 362f, 225f, 364f)
            quadTo(392f, 362f, 450f, 235f)
            lineTo(450f, 450f)
            lineTo(0f, 450f)
            close()
        }
        c.drawPath(ramp, fill(0xFFCBD5E1.toInt()))
        c.drawPath(ramp, stroke(0xFF475569.toInt(), 5f))
        // Steel coping rail & skatepark stripe
        val coping = Path().apply {
            moveTo(0f, 235f)
            quadTo(58f, 362f, 225f, 364f)
            quadTo(392f, 362f, 450f, 235f)
        }
        c.drawPath(coping, stroke(0xFF0EA5E9.toInt(), 8f))
        c.drawLine(0f, 398f, 450f, 398f, stroke(0xFFF97316.toInt(), 7f))
    }

    private fun drawNeonCyber(c: Canvas) {
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 270f, 0xFF09051F.toInt(), 0xFF4C1D95.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 270f, sky)
        // Retro synthwave striped neon sun
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(225f, 110f, 225f, 265f, 0xFFFDE047.toInt(), 0xFFEC4899.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawCircle(225f, 195f, 76f, sun)
        for (sy in 196..266 step 14) {
            c.drawRect(140f, sy.toFloat(), 310f, sy + 5f, fill(0xFF2E1065.toInt()))
        }
        // Dark city skyline silhouettes with neon windows
        val buildings = listOf(
            RectF(18f, 175f, 64f, 275f), RectF(66f, 140f, 108f, 275f), RectF(110f, 190f, 148f, 275f),
            RectF(302f, 185f, 344f, 275f), RectF(346f, 138f, 392f, 275f), RectF(394f, 172f, 434f, 275f)
        )
        buildings.forEach { b ->
            c.drawRect(b, fill(0xFF090D1A.toInt()))
            c.drawRect(b, stroke(0xFF38BDF8.toInt(), 2f))
        }
        // Neon perspective laser grid floor
        c.drawRect(0f, 268f, 450f, 450f, fill(0xFF070416.toInt()))
        c.drawLine(0f, 268f, 450f, 268f, stroke(0xFFEC4899.toInt(), 4f))
        for (y in listOf(286f, 308f, 336f, 372f, 416f)) {
            c.drawLine(0f, y, 450f, y, stroke(0xAA22D3EE.toInt(), 2f))
        }
        for (dx in -240..240 step 60) {
            c.drawLine(225f + dx * 0.25f, 268f, 225f + dx * 1.4f, 450f, stroke(0xAAEC4899.toInt(), 2f))
        }
    }

    private fun drawGamerRgb(c: Canvas) {
        c.drawColor(0xFF060812.toInt())
        // Dark tech hex / diamond grid
        val gridP = stroke(0xFF1E293B.toInt(), 2f)
        for (x in -450..900 step 36) {
            c.drawLine(x.toFloat(), 0f, x + 450f, 450f, gridP)
            c.drawLine(x.toFloat(), 450f, x + 450f, 0f, gridP)
        }
        // Glowing RGB outer rim (Cyan -> Purple -> Hot Pink -> Cyan)
        val rgb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            shader = LinearGradient(0f, 0f, 450f, 450f, intArrayOf(0xFF22D3EE.toInt(), 0xFFA855F7.toInt(), 0xFFEC4899.toInt(), 0xFF22C55E.toInt()), null, Shader.TileMode.CLAMP)
        }
        c.drawCircle(225f, 225f, 206f, rgb)
        c.drawCircle(225f, 225f, 188f, stroke(0x5522D3EE, 2.5f))
        // Subtle center spotlight
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(225f, 225f, 180f, 0x3322D3EE, 0x00000000, Shader.TileMode.CLAMP)
        }
        c.drawCircle(225f, 225f, 180f, glow)
    }

    private fun drawSkateGraffiti(c: Canvas) {
        c.drawColor(0xFF18181B.toInt())
        // Subtle dark brick texture lines
        val brick = stroke(0xFF27272A.toInt(), 2f)
        for (y in 20..440 step 28) {
            c.drawLine(0f, y.toFloat(), 450f, y.toFloat(), brick)
        }
        // Vibrant neon street-art spray bursts
        val bursts = listOf(
            Triple(95f, 130f, 0x88EC4899.toInt()),
            Triple(355f, 145f, 0x8822D3EE.toInt()),
            Triple(120f, 340f, 0x88FACC15.toInt()),
            Triple(340f, 330f, 0x88A855F7.toInt())
        )
        bursts.forEach { (bx, by, col) ->
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(bx, by, 95f, col, 0x00000000, Shader.TileMode.CLAMP)
            }
            c.drawCircle(bx, by, 95f, sp)
        }
        // Street zigzag slashes
        val zig = Path().apply { moveTo(30f, 290f); lineTo(95f, 260f); lineTo(125f, 295f); lineTo(190f, 265f) }
        c.drawPath(zig, stroke(0xFFFACC15.toInt(), 6f))
        val zig2 = Path().apply { moveTo(270f, 115f); lineTo(335f, 88f); lineTo(360f, 122f); lineTo(415f, 95f) }
        c.drawPath(zig2, stroke(0xFF22D3EE.toInt(), 6f))
    }

    private fun drawSunsetSurf(c: Canvas) {
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 285f, intArrayOf(0xFF312E81.toInt(), 0xFFDB2777.toInt(), 0xFFF97316.toInt(), 0xFFFDE047.toInt()), null, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 290f, sky)
        // Big glowing sunset sun dipping over ocean
        c.drawCircle(225f, 252f, 70f, fill(0xFFFEF08A.toInt()))
        // Deep violet/indigo ocean with golden reflection stripes
        val sea = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 275f, 0f, 450f, 0xFF4C1D95.toInt(), 0xFF0F172A.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 275f, 450f, 450f, sea)
        for (i in 0..5) {
            val w = 95f - i * 12f
            val y = 290f + i * 20f
            c.drawRoundRect(RectF(225f - w, y, 225f + w, y + 6f), 3f, 3f, fill(0xBBFDBA74.toInt()))
        }
        // Palm tree silhouettes on left & right edges
        c.drawLine(36f, 420f, 78f, 220f, stroke(0xFF090D1A.toInt(), 14f))
        c.drawLine(78f, 220f, 132f, 204f, stroke(0xFF090D1A.toInt(), 10f))
        c.drawLine(78f, 220f, 120f, 248f, stroke(0xFF090D1A.toInt(), 10f))
        c.drawLine(78f, 220f, 28f, 210f, stroke(0xFF090D1A.toInt(), 10f))
        c.drawLine(414f, 420f, 372f, 232f, stroke(0xFF090D1A.toInt(), 14f))
        c.drawLine(372f, 232f, 318f, 218f, stroke(0xFF090D1A.toInt(), 10f))
        c.drawLine(372f, 232f, 330f, 258f, stroke(0xFF090D1A.toInt(), 10f))
    }

    private fun drawAuroraPeaks(c: Canvas) {
        c.drawColor(0xFF020617.toInt())
        // Shimmering emerald & violet Aurora Australis ribbons
        val r1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 52f
            shader = LinearGradient(0f, 90f, 450f, 240f, intArrayOf(0x0010B981, 0xBB34D399.toInt(), 0xAA22D3EE.toInt(), 0x99A855F7.toInt(), 0x00A855F7), null, Shader.TileMode.CLAMP)
        }
        val path1 = Path().apply { moveTo(0f, 195f); cubicTo(120f, 95f, 310f, 235f, 450f, 110f) }
        c.drawPath(path1, r1)
        val path2 = Path().apply { moveTo(0f, 240f); cubicTo(150f, 150f, 280f, 280f, 450f, 165f) }
        c.drawPath(path2, r1)
        // Stars
        for ((sx, sy) in listOf(75f to 95f, 165f to 65f, 275f to 78f, 365f to 105f, 125f to 145f, 325f to 155f)) {
            c.drawCircle(sx, sy, 2.5f, fill(Color.WHITE))
        }
        // Sharp dark mountain peaks
        val m1 = Path().apply { moveTo(0f, 450f); lineTo(0f, 330f); lineTo(105f, 245f); lineTo(205f, 335f); lineTo(325f, 225f); lineTo(450f, 335f); lineTo(450f, 450f); close() }
        c.drawPath(m1, fill(0xFF090D1A.toInt()))
        c.drawPath(m1, stroke(0x5534D399, 2.5f))
    }

    private fun drawStadiumLights(c: Canvas) {
        c.drawColor(0xFF052E16.toInt())
        // Alternating mowed pitch stripes
        for (y in 0..450 step 46) {
            c.drawRect(0f, y.toFloat(), 450f, y + 23f, fill(0xFF14532D.toInt()))
        }
        // Crisp white stadium pitch markings
        c.drawLine(0f, 225f, 450f, 225f, stroke(0xAAFFFFFF.toInt(), 4f))
        c.drawCircle(225f, 225f, 68f, stroke(0xAAFFFFFF.toInt(), 4f))
        c.drawCircle(225f, 225f, 6f, fill(0xCCFFFFFF.toInt()))
        c.drawRect(130f, 20f, 320f, 92f, stroke(0x88FFFFFF.toInt(), 3.5f))
        c.drawRect(130f, 358f, 320f, 430f, stroke(0x88FFFFFF.toInt(), 3.5f))
        // Floodlight corner beams
        val beamL = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(50f, 50f, 240f, 0x55FEF08A, 0x00000000, Shader.TileMode.CLAMP)
        }
        val beamR = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(400f, 50f, 240f, 0x55FEF08A, 0x00000000, Shader.TileMode.CLAMP)
        }
        c.drawCircle(50f, 50f, 240f, beamL)
        c.drawCircle(400f, 50f, 240f, beamR)
    }

    private fun drawCarbonSpeed(c: Canvas) {
        c.drawColor(0xFF0A0C10.toInt())
        // Sleek woven carbon fiber pattern
        val cell = 16
        for (y in 0 until 450 step cell) {
            for (x in 0 until 450 step cell) {
                val odd = ((x / cell) + (y / cell)) % 2 == 0
                c.drawRect(x.toFloat(), y.toFloat(), (x + cell - 2).toFloat(), (y + cell - 2).toFloat(), fill(if (odd) 0xFF181C24.toInt() else 0xFF11141B.toInt()))
            }
        }
        // Motorsport tachometer arc (Cyan -> Yellow -> Redline!)
        c.drawArc(RectF(26f, 26f, 424f, 424f), 140f, 150f, false, stroke(0xFF22D3EE.toInt(), 10f))
        c.drawArc(RectF(26f, 26f, 424f, 424f), 290f, 55f, false, stroke(0xFFFACC15.toInt(), 10f))
        c.drawArc(RectF(26f, 26f, 424f, 424f), 345f, 55f, false, stroke(0xFFEF4444.toInt(), 12f))
        c.drawCircle(225f, 225f, 186f, stroke(0x44FFFFFF, 2f))
    }

    private fun drawSunnyPark(c: Canvas) {
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 340f, 0xFF38BDF8.toInt(), 0xFFBAE6FD.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, sky)
        // Fluffy clouds
        drawCloud(c, 95f, 125f, 30f)
        drawCloud(c, 345f, 105f, 34f)
        // Rolling green hills
        c.drawOval(RectF(-60f, 265f, 320f, 480f), fill(0xFF4ADE80.toInt()))
        c.drawOval(RectF(150f, 255f, 520f, 490f), fill(0xFF22C55E.toInt()))
        c.drawOval(RectF(-40f, 320f, 490f, 500f), fill(0xFF16A34A.toInt()))
        // Cute little daisies
        val flowerSpots = listOf(88f to 365f, 160f to 395f, 320f to 372f, 368f to 345f)
        flowerSpots.forEach { (fx, fy) ->
            c.drawCircle(fx, fy, 7f, fill(Color.WHITE))
            c.drawCircle(fx, fy, 3.5f, fill(0xFFFBBF24.toInt()))
        }
    }

    private fun drawRaceTrack(c: Canvas) {
        c.drawColor(0xFF1E293B.toInt())
        // Green infield
        c.drawCircle(225f, 225f, 148f, fill(0xFF15803D.toInt()))
        // Red & white kerbs
        c.drawCircle(225f, 225f, 198f, stroke(0xFFEF4444.toInt(), 12f))
        val kerbDash = stroke(Color.WHITE, 12f).apply {
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(22f, 22f), 0f)
        }
        c.drawCircle(225f, 225f, 198f, kerbDash)
        // Asphalt track
        c.drawCircle(225f, 225f, 174f, stroke(0xFF334155.toInt(), 38f))
        val centerLine = stroke(0xFFFBBF24.toInt(), 4f).apply {
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(18f, 16f), 0f)
        }
        c.drawCircle(225f, 225f, 174f, centerLine)
        // Checkered finish strip at bottom
        for (row in 0..1) {
            for (col in 0..5) {
                val colr = if ((row + col) % 2 == 0) Color.WHITE else Color.BLACK
                c.drawRect(195f + col * 10f, 378f + row * 10f, 205f + col * 10f, 388f + row * 10f, fill(colr))
            }
        }
    }

    private fun drawTrainValley(c: Canvas) {
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 300f, 0xFF60A5FA.toInt(), 0xFFFEF3C7.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, sky)
        // Blue mountains with snowy tips
        val m1 = Path().apply { moveTo(0f, 300f); lineTo(120f, 150f); lineTo(250f, 300f); close() }
        val m2 = Path().apply { moveTo(180f, 300f); lineTo(330f, 130f); lineTo(460f, 300f); close() }
        c.drawPath(m1, fill(0xFF64748B.toInt()))
        c.drawPath(m2, fill(0xFF475569.toInt()))
        val snow1 = Path().apply { moveTo(92f, 185f); lineTo(120f, 150f); lineTo(148f, 185f); close() }
        val snow2 = Path().apply { moveTo(298f, 168f); lineTo(330f, 130f); lineTo(362f, 168f); close() }
        c.drawPath(snow1, fill(Color.WHITE))
        c.drawPath(snow2, fill(Color.WHITE))
        // Valley grass
        c.drawRect(0f, 290f, 450f, 450f, fill(0xFF22C55E.toInt()))
        // Wooden railroad sleepers & steel rails
        c.drawRect(0f, 326f, 450f, 354f, fill(0xFF92400E.toInt()))
        for (tx in 10..440 step 22) {
            c.drawRect(tx.toFloat(), 322f, tx + 9f, 358f, fill(0xFF78350F.toInt()))
        }
        c.drawRect(0f, 328f, 450f, 334f, fill(0xFFCBD5E1.toInt()))
        c.drawRect(0f, 346f, 450f, 352f, fill(0xFFCBD5E1.toInt()))
    }

    private fun drawOuterSpace(c: Canvas) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(225f, 190f, 260f, 0xFF1E1B4B.toInt(), 0xFF020617.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, bg)
        // Nebula glow
        val neb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(320f, 310f, 150f, 0x55A855F7, 0x00000000, Shader.TileMode.CLAMP)
        }
        c.drawCircle(320f, 310f, 150f, neb)
        val neb2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(120f, 140f, 130f, 0x4438BDF8, 0x00000000, Shader.TileMode.CLAMP)
        }
        c.drawCircle(120f, 140f, 130f, neb2)
        // Stars
        val stars = listOf(
            68f to 130f to 3.5f, 110f to 75f to 2.5f, 175f to 55f to 3f, 290f to 70f to 3.5f,
            370f to 140f to 4f, 395f to 240f to 2.5f, 350f to 360f to 3.5f, 100f to 350f to 3f,
            60f to 260f to 2.5f, 225f to 395f to 3f, 150f to 210f to 2f, 310f to 195f to 2.5f
        )
        stars.forEach { (pt, r) ->
            c.drawCircle(pt.first, pt.second, r, fill(0xFFFEF08A.toInt()))
        }
        // Cute cratered moon corner
        c.drawCircle(340f, 365f, 52f, fill(0xFFCBD5E1.toInt()))
        c.drawCircle(326f, 355f, 11f, fill(0xFF94A3B8.toInt()))
        c.drawCircle(355f, 376f, 8f, fill(0xFF94A3B8.toInt()))
    }

    private fun drawOceanWaves(c: Canvas) {
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 240f, 0xFF38BDF8.toInt(), 0xFFE0F2FE.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, sky)
        drawCloud(c, 120f, 95f, 28f)
        drawCloud(c, 330f, 115f, 26f)
        // Layered turquoise waves
        val colors = listOf(0xFF0EA5E9.toInt(), 0xFF0284C7.toInt(), 0xFF0369A1.toInt())
        colors.forEachIndexed { idx, col ->
            val baseY = 235f + idx * 58f
            val p = Path().apply {
                moveTo(0f, 450f)
                lineTo(0f, baseY)
                var x = 0f
                while (x < 480f) {
                    quadTo(x + 30f, baseY - 22f, x + 60f, baseY)
                    quadTo(x + 90f, baseY + 22f, x + 120f, baseY)
                    x += 120f
                }
                lineTo(450f, 450f)
                close()
            }
            c.drawPath(p, fill(col))
        }
    }

    private fun drawDinoJungle(c: Canvas) {
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 300f, 0xFF065F46.toInt(), 0xFF34D399.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, sky)
        // Cute cartoon volcano
        val vol = Path().apply { moveTo(240f, 310f); lineTo(325f, 155f); lineTo(355f, 155f); lineTo(440f, 310f); close() }
        c.drawPath(vol, fill(0xFF57534E.toInt()))
        // Lava glow on top
        c.drawOval(RectF(318f, 146f, 362f, 166f), fill(0xFFFB923C.toInt()))
        c.drawCircle(340f, 128f, 18f, fill(0x99E2E8F0.toInt()))
        c.drawCircle(358f, 108f, 14f, fill(0x77E2E8F0.toInt()))
        // Jungle floor & palm silhouettes
        c.drawOval(RectF(-50f, 290f, 500f, 500f), fill(0xFF15803D.toInt()))
        c.drawOval(RectF(-20f, 340f, 470f, 510f), fill(0xFF166534.toInt()))
    }

    private fun drawRainbowSky(c: Canvas) {
        c.drawColor(0xFFE0F2FE.toInt())
        val bands = listOf(0xFFEF4444.toInt(), 0xFFF97316.toInt(), 0xFFFACC15.toInt(), 0xFF22C55E.toInt(), 0xFF3B82F6.toInt(), 0xFFA855F7.toInt())
        bands.forEachIndexed { idx, col ->
            val r = 210f - idx * 20f
            c.drawArc(RectF(225f - r, 250f - r, 225f + r, 250f + r), 180f, 180f, false, stroke(col, 21f))
        }
        drawCloud(c, 82f, 265f, 38f)
        drawCloud(c, 368f, 265f, 38f)
        drawCloud(c, 225f, 395f, 48f)
    }

    private fun drawNightStars(c: Canvas) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 450f, 0xFF0F172A.toInt(), 0xFF312E81.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, bg)
        // Golden crescent moon
        c.drawCircle(115f, 115f, 36f, fill(0xFFFDE047.toInt()))
        c.drawCircle(130f, 106f, 30f, fill(0xFF171E3E.toInt()))
        // Twinkling 4-point stars
        val pts = listOf(295f to 85f, 360f to 150f, 75f to 240f, 380f to 290f, 155f to 365f, 310f to 375f)
        pts.forEach { (sx, sy) ->
            c.drawLine(sx - 9f, sy, sx + 9f, sy, stroke(0xFFFEF08A.toInt(), 3f))
            c.drawLine(sx, sy - 9f, sx, sy + 9f, stroke(0xFFFEF08A.toInt(), 3f))
            c.drawCircle(sx, sy, 3.5f, fill(Color.WHITE))
        }
    }

    private fun drawConstruction(c: Canvas) {
        val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 290f, 0xFF7DD3FC.toInt(), 0xFFFEF9C3.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 450f, 450f, sky)
        // Dirt mounds
        c.drawOval(RectF(-40f, 270f, 300f, 490f), fill(0xFFD97706.toInt()))
        c.drawOval(RectF(170f, 285f, 510f, 495f), fill(0xFFB45309.toInt()))
        // Yellow/black safety stripe strip
        c.drawRect(0f, 396f, 450f, 424f, fill(0xFFFACC15.toInt()))
        for (x in -20..450 step 36) {
            val stripe = Path().apply {
                moveTo(x.toFloat(), 424f); lineTo(x + 16f, 396f); lineTo(x + 30f, 396f); lineTo(x + 14f, 424f); close()
            }
            c.drawPath(stripe, fill(0xFF0F172A.toInt()))
        }
    }

    private fun drawCloud(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = fill(0xEEFFFFFF.toInt())
        c.drawCircle(cx, cy, r, p)
        c.drawCircle(cx - r * 0.85f, cy + r * 0.2f, r * 0.72f, p)
        c.drawCircle(cx + r * 0.85f, cy + r * 0.2f, r * 0.72f, p)
    }

    // ==================== DIAL, CENTER HERO STICKMAN & CLOCK HANDS ====================

    private fun usesStickManHands(spec: KidsWatchFaceSpec): Boolean =
        spec.stickManHeroEnabled ||
            spec.clockStyle == KidsClockStyle.STICKMAN_ANALOG ||
            spec.clockStyle == KidsClockStyle.FUN_ARMS

    fun renderDialOverlayBitmap(spec: KidsWatchFaceSpec): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL && !spec.stickManHeroEnabled) return bmp
        val c = Canvas(bmp)
        val isLight = spec.backdrop.isLight
        val numColor = if (isLight) 0xFF111827.toInt() else Color.WHITE

        if (spec.clockStyle != KidsClockStyle.BIG_DIGITAL) {
            if (spec.clockStyle == KidsClockStyle.STICKMAN_ANALOG) {
                // Iconic StickMan Cap Analog + Telemetry Pill layout!
                val isVintage = spec.backdrop == KidsBackdrop.VINTAGE_CREAM || spec.backdrop == KidsBackdrop.CLASSIC_SLATE
                if (!isVintage) {
                    val ringBg = if (isLight) 0x55FFFFFF else 0x550F172A
                    c.drawCircle(225f, 225f, 194f, stroke(ringBg, 34f))
                }
                val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (spec.backdrop == KidsBackdrop.CLASSIC_SLATE) 0xFFFDE047.toInt() else numColor
                    textSize = 27f
                    typeface = Typeface.create(if (isVintage) Typeface.SERIF else Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val fm = numPaint.fontMetrics
                val textOffset = -(fm.ascent + fm.descent) / 2f
                for (h in 1..12) {
                    val rad = (h * 30.0 - 90.0) * PI / 180.0
                    val r = 186.0
                    val x = (225.0 + cos(rad) * r).toFloat()
                    val y = (225.0 + sin(rad) * r).toFloat() + textOffset
                    c.drawText(h.toString(), x, y, numPaint)
                }

                val pillFill = if (isLight) 0xF5FFFFFF.toInt() else 0xDD0F172A.toInt()
                val pillBorder = if (isLight) 0xFF334155.toInt() else 0xFF475569.toInt()

                // Top Date Pill
                if (spec.showDate) {
                    val rDate = RectF(148f, 52f, 302f, 78f)
                    c.drawRoundRect(rDate, 13f, 13f, fill(pillFill))
                    c.drawRoundRect(rDate, 13f, 13f, stroke(pillBorder, 2f))
                }

                // Left Steps Card with tiny red cartoon footprints icon
                if (spec.showSteps) {
                    val rSteps = RectF(54f, 196f, 138f, 254f)
                    c.drawRoundRect(rSteps, 12f, 12f, fill(pillFill))
                    c.drawRoundRect(rSteps, 12f, 12f, stroke(pillBorder, 2f))
                    // Cute red footprints icon
                    c.drawOval(RectF(86f, 203f, 94f, 214f), fill(0xFFDC2626.toInt()))
                    c.drawOval(RectF(97f, 206f, 105f, 217f), fill(0xFFDC2626.toInt()))
                    val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (isLight) 0xFF475569.toInt() else 0xFF94A3B8.toInt()
                        textSize = 9.5f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText("STEPS", 96f, 249f, lblP)
                }

                // Right Battery Card with green battery icon
                if (spec.showBattery) {
                    val rBat = RectF(312f, 196f, 396f, 254f)
                    c.drawRoundRect(rBat, 12f, 12f, fill(pillFill))
                    c.drawRoundRect(rBat, 12f, 12f, stroke(pillBorder, 2f))
                    // Tiny battery icon
                    c.drawRoundRect(RectF(341f, 204f, 365f, 215f), 2.5f, 2.5f, stroke(0xFF15803D.toInt(), 2f))
                    c.drawRect(343f, 206f, 360f, 213f, fill(0xFF22C55E.toInt()))
                    c.drawRect(365f, 207f, 368f, 212f, fill(0xFF15803D.toInt()))
                    val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (isLight) 0xFF475569.toInt() else 0xFF94A3B8.toInt()
                        textSize = 9.5f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText("BATT", 354f, 249f, lblP)
                }

                // Bottom Dark Digital Time Pill (matching photo!)
                val rTime = RectF(164f, 354f, 286f, 388f)
                c.drawRoundRect(rTime, 12f, 12f, fill(0xFF1E293B.toInt()))
                c.drawRoundRect(rTime, 12f, 12f, stroke(0xFFF59E0B.toInt(), 2.4f))
            } else {
                // Soft outer ring so 1–12 numbers pop cleanly over any scene
                val ringBg = if (isLight) 0x66FFFFFF else 0x550F172A
                c.drawCircle(225f, 225f, 200f, stroke(ringBg, 38f))
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = numColor
                    textSize = 27f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val fm = textPaint.fontMetrics
                val textOffset = -(fm.ascent + fm.descent) / 2f
                for (h in 1..12) {
                    val rad = (h * 30.0 - 90.0) * PI / 180.0
                    val x = (225.0 + cos(rad) * 196.0).toFloat()
                    val y = (225.0 + sin(rad) * 196.0).toFloat() + textOffset
                    c.drawText(h.toString(), x, y, textPaint)
                }
            }
        }

        // Draw Center Hero StickMan right at (225, 225) so moving gloved arms attach at his shoulders!
        if (spec.stickManHeroEnabled) {
            drawCenterHeroStickMan(c, spec)
        }
        return bmp
    }

    private fun drawCenterHeroStickMan(c: Canvas, spec: KidsWatchFaceSpec) {
        val darkBg = !spec.backdrop.isLight
        val cx = 225f
        val headCy = 166f
        val neckY = 198f
        val shoulderY = 225f
        val hipY = 264f
        val footY = when (spec.stickManRide) {
            StickManRide.SKATEBOARD, StickManRide.HOVERBOARD, StickManRide.SURFBOARD, StickManRide.SCOOTER -> 304f
            StickManRide.BMX_BIKE -> 298f
            else -> 312f
        }
        val leftFootX = 194f
        val rightFootX = 256f
        val outPaint = stroke(0xFF111827.toInt(), 3.8f)

        fun drawStickLine(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 8.5f) {
            if (darkBg) {
                c.drawLine(x1, y1, x2, y2, stroke(0xFFE2E8F0.toInt(), width + 5.5f))
            }
            c.drawLine(x1, y1, x2, y2, stroke(0xFF111827.toInt(), width))
        }

        // 1. Back layer: Superhero flowing cape OR BMX rear frame
        if (spec.stickManOutfit == StickManOutfit.SUPERHERO) {
            val cape = Path().apply {
                moveTo(cx - 18f, neckY + 8f)
                lineTo(cx + 18f, neckY + 8f)
                quadTo(cx + 46f, hipY + 12f, cx + 52f, footY - 10f)
                quadTo(cx, footY - 2f, cx - 52f, footY - 10f)
                quadTo(cx - 46f, hipY + 12f, cx - 18f, neckY + 8f)
                close()
            }
            c.drawPath(cape, fill(0xFFDC2626.toInt()))
            c.drawPath(cape, outPaint)
        }

        // 2. Ride underneath StickMan (Board / BMX / Scooter / Surfboard / Hoverboard)
        when (spec.stickManRide) {
            StickManRide.SKATEBOARD -> {
                c.save()
                c.rotate(-5f, cx, 324f)
                val deck = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(152f, 316f, 298f, 328f, intArrayOf(0xFFEC4899.toInt(), 0xFFA855F7.toInt(), 0xFF22D3EE.toInt()), null, Shader.TileMode.CLAMP)
                }
                c.drawRoundRect(RectF(152f, 313f, 298f, 327f), 9f, 9f, deck)
                c.drawRoundRect(RectF(152f, 313f, 298f, 327f), 9f, 9f, outPaint)
                c.drawRect(174f, 327f, 188f, 334f, fill(0xFF94A3B8.toInt()))
                c.drawRect(262f, 327f, 276f, 334f, fill(0xFF94A3B8.toInt()))
                drawWheel(c, 181f, 338f, 11f, 0xFFFACC15.toInt())
                drawWheel(c, 269f, 338f, 11f, 0xFF22D3EE.toInt())
                c.restore()
            }
            StickManRide.SCOOTER -> {
                // Scooter deck + wheels + chrome handlebar stem
                c.drawRoundRect(RectF(162f, 314f, 286f, 326f), 6f, 6f, fill(0xFF22C55E.toInt()))
                c.drawRoundRect(RectF(162f, 314f, 286f, 326f), 6f, 6f, outPaint)
                drawWheel(c, 174f, 334f, 11f, 0xFFFACC15.toInt())
                drawWheel(c, 278f, 334f, 11f, 0xFF38BDF8.toInt())
                // Vertical handlebar stem on right side
                c.drawLine(276f, 320f, 288f, 224f, stroke(0xFF111827.toInt(), 9f))
                c.drawLine(276f, 320f, 288f, 224f, stroke(0xFFE2E8F0.toInt(), 4.5f))
                c.drawLine(272f, 224f, 304f, 224f, stroke(0xFF22C55E.toInt(), 8f))
                c.drawLine(272f, 224f, 304f, 224f, stroke(0xFF111827.toInt(), 2.5f))
            }
            StickManRide.SURFBOARD -> {
                // Splash wave curl + striped surfboard
                c.drawOval(RectF(144f, 316f, 306f, 344f), fill(0xAA0EA5E9.toInt()))
                val board = Path().apply {
                    moveTo(140f, 324f)
                    quadTo(225f, 304f, 312f, 320f)
                    quadTo(225f, 342f, 140f, 324f)
                    close()
                }
                val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(140f, 320f, 312f, 320f, intArrayOf(0xFFFDE047.toInt(), 0xFFFB923C.toInt(), 0xFFEC4899.toInt()), null, Shader.TileMode.CLAMP)
                }
                c.drawPath(board, grad)
                c.drawPath(board, outPaint)
                c.drawLine(152f, 323f, 298f, 321f, stroke(Color.WHITE, 3.5f))
            }
            StickManRide.HOVERBOARD -> {
                // Glowing neon anti-gravity glow pads underneath
                c.drawOval(RectF(162f, 330f, 214f, 346f), fill(0x8822D3EE.toInt()))
                c.drawOval(RectF(236f, 330f, 288f, 346f), fill(0x88EC4899.toInt()))
                // Sleek futuristic hoverboard body
                c.drawRoundRect(RectF(158f, 312f, 292f, 330f), 11f, 11f, fill(0xFF0F172A.toInt()))
                c.drawRoundRect(RectF(158f, 312f, 292f, 330f), 11f, 11f, stroke(0xFF22D3EE.toInt(), 3.8f))
                c.drawLine(176f, 321f, 274f, 321f, stroke(0xFFEC4899.toInt(), 4.5f))
            }
            StickManRide.BMX_BIKE -> {
                // Stunt BMX wheels & frame right under StickMan
                c.drawCircle(174f, 324f, 22f, stroke(0xFF0F172A.toInt(), 8f))
                c.drawCircle(174f, 324f, 16f, stroke(0xFF22D3EE.toInt(), 3.5f))
                c.drawCircle(276f, 324f, 22f, stroke(0xFF0F172A.toInt(), 8f))
                c.drawCircle(276f, 324f, 16f, stroke(0xFF22D3EE.toInt(), 3.5f))
                val bmxFrame = stroke(0xFFEF4444.toInt(), 6f)
                c.drawLine(174f, 324f, 222f, 320f, bmxFrame)
                c.drawLine(174f, 324f, 206f, 286f, bmxFrame)
                c.drawLine(206f, 286f, 260f, 284f, bmxFrame)
                c.drawLine(222f, 320f, 260f, 284f, bmxFrame)
                c.drawLine(276f, 324f, 256f, 264f, bmxFrame)
                c.drawLine(244f, 262f, 272f, 262f, stroke(0xFF111827.toInt(), 6f))
            }
            else -> Unit
        }

        // 3. Legs (or Pants/Suit legs depending on outfit)
        when (spec.stickManOutfit) {
            StickManOutfit.HOODIE -> {
                c.drawLine(cx - 8f, hipY - 2f, leftFootX, footY, stroke(0xFF111827.toInt(), 15f))
                c.drawLine(cx - 8f, hipY - 2f, leftFootX, footY, stroke(0xFF1E3A8A.toInt(), 9.5f))
                c.drawLine(cx + 8f, hipY - 2f, rightFootX, footY, stroke(0xFF111827.toInt(), 15f))
                c.drawLine(cx + 8f, hipY - 2f, rightFootX, footY, stroke(0xFF1E3A8A.toInt(), 9.5f))
            }
            StickManOutfit.ASTRONAUT -> {
                c.drawLine(cx - 9f, hipY - 2f, leftFootX, footY, stroke(0xFF111827.toInt(), 17f))
                c.drawLine(cx - 9f, hipY - 2f, leftFootX, footY, stroke(Color.WHITE, 11.5f))
                c.drawLine(cx + 9f, hipY - 2f, rightFootX, footY, stroke(0xFF111827.toInt(), 17f))
                c.drawLine(cx + 9f, hipY - 2f, rightFootX, footY, stroke(Color.WHITE, 11.5f))
            }
            StickManOutfit.NINJA -> {
                c.drawLine(cx - 8f, hipY - 2f, leftFootX, footY, stroke(0xFF22D3EE.toInt(), 14f))
                c.drawLine(cx - 8f, hipY - 2f, leftFootX, footY, stroke(0xFF0F172A.toInt(), 10f))
                c.drawLine(cx + 8f, hipY - 2f, rightFootX, footY, stroke(0xFF22D3EE.toInt(), 14f))
                c.drawLine(cx + 8f, hipY - 2f, rightFootX, footY, stroke(0xFF0F172A.toInt(), 10f))
            }
            else -> {
                drawStickLine(cx, hipY, leftFootX, footY, 8.5f)
                drawStickLine(cx, hipY, rightFootX, footY, 8.5f)
            }
        }

        // 4. Torso + Outfit!
        drawStickLine(cx, neckY, cx, hipY, 9.5f)
        when (spec.stickManOutfit) {
            StickManOutfit.CLASSIC -> Unit // Iconic bare stick torso matching photo!
            StickManOutfit.HOODIE -> {
                val r = RectF(cx - 25f, neckY + 4f, cx + 25f, hipY + 8f)
                c.drawRoundRect(r, 14f, 14f, fill(0xFF2563EB.toInt()))
                c.drawRoundRect(r, 14f, 14f, outPaint)
                // Kangaroo pocket & white drawstrings
                c.drawRoundRect(RectF(cx - 15f, hipY - 12f, cx + 15f, hipY + 4f), 6f, 6f, fill(0xFF1D4ED8.toInt()))
                c.drawLine(cx - 6f, neckY + 10f, cx - 6f, neckY + 28f, stroke(Color.WHITE, 3f))
                c.drawLine(cx + 6f, neckY + 10f, cx + 6f, neckY + 28f, stroke(Color.WHITE, 3f))
            }
            StickManOutfit.JERSEY -> {
                val r = RectF(cx - 23f, neckY + 4f, cx + 23f, hipY + 6f)
                c.drawRoundRect(r, 10f, 10f, fill(0xFF16A34A.toInt()))
                c.drawRoundRect(r, 10f, 10f, outPaint)
                c.drawArc(RectF(cx - 12f, neckY - 2f, cx + 12f, neckY + 16f), 0f, 180f, false, stroke(0xFFFACC15.toInt(), 4f))
                val numP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFDE047.toInt(); textSize = 21f; textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                c.drawText("61", cx, neckY + 44f, numP)
            }
            StickManOutfit.SUPERHERO -> {
                val r = RectF(cx - 23f, neckY + 4f, cx + 23f, hipY + 6f)
                c.drawRoundRect(r, 12f, 12f, fill(0xFF1D4ED8.toInt()))
                c.drawRoundRect(r, 12f, 12f, outPaint)
                c.drawRect(cx - 22f, hipY - 5f, cx + 22f, hipY + 4f, fill(0xFFFACC15.toInt()))
                c.drawCircle(cx, neckY + 32f, 11f, fill(0xFFFACC15.toInt()))
                c.drawCircle(cx, neckY + 32f, 6f, fill(0xFFDC2626.toInt()))
            }
            StickManOutfit.ASTRONAUT -> {
                val r = RectF(cx - 26f, neckY + 2f, cx + 26f, hipY + 8f)
                c.drawRoundRect(r, 14f, 14f, fill(Color.WHITE))
                c.drawRoundRect(r, 14f, 14f, outPaint)
                c.drawRoundRect(RectF(cx - 14f, neckY + 20f, cx + 14f, neckY + 42f), 5f, 5f, fill(0xFF38BDF8.toInt()))
                c.drawRoundRect(RectF(cx - 14f, neckY + 20f, cx + 14f, neckY + 42f), 5f, 5f, stroke(0xFF0F172A.toInt(), 2.5f))
                c.drawCircle(cx - 6f, neckY + 31f, 3.5f, fill(0xFFEF4444.toInt()))
                c.drawCircle(cx + 6f, neckY + 31f, 3.5f, fill(0xFF22C55E.toInt()))
            }
            StickManOutfit.GAMER_JACKET -> {
                val r = RectF(cx - 24f, neckY + 4f, cx + 24f, hipY + 8f)
                c.drawRoundRect(r, 12f, 12f, fill(0xFF0F172A.toInt()))
                c.drawRoundRect(r, 12f, 12f, stroke(0xFF22D3EE.toInt(), 3.8f))
                c.drawLine(cx, neckY + 6f, cx, hipY + 6f, stroke(0xFFEC4899.toInt(), 3.5f))
                // Neon headphones resting on collar
                c.drawCircle(cx - 16f, neckY + 12f, 6.5f, fill(0xFFEC4899.toInt()))
                c.drawCircle(cx + 16f, neckY + 12f, 6.5f, fill(0xFF22D3EE.toInt()))
            }
            StickManOutfit.PIRATE -> {
                val r = RectF(cx - 23f, neckY + 4f, cx + 23f, hipY + 6f)
                c.drawRoundRect(r, 10f, 10f, fill(Color.WHITE))
                for (sy in (neckY + 14).toInt()..(hipY).toInt() step 13) {
                    c.drawRect(cx - 22f, sy.toFloat(), cx + 22f, sy + 6f, fill(0xFFDC2626.toInt()))
                }
                c.drawRoundRect(r, 10f, 10f, outPaint)
                c.drawRect(cx - 23f, hipY - 5f, cx + 23f, hipY + 5f, fill(0xFF1E293B.toInt()))
                c.drawRect(cx - 7f, hipY - 6f, cx + 7f, hipY + 6f, stroke(0xFFFACC15.toInt(), 3.5f))
            }
            StickManOutfit.NINJA -> {
                val r = RectF(cx - 23f, neckY + 4f, cx + 23f, hipY + 8f)
                c.drawRoundRect(r, 11f, 11f, fill(0xFF0F172A.toInt()))
                c.drawRoundRect(r, 11f, 11f, stroke(0xFF334155.toInt(), 3.5f))
                c.drawLine(cx - 18f, neckY + 12f, cx + 18f, hipY - 4f, stroke(0xFF22D3EE.toInt(), 5f))
                c.drawLine(cx + 18f, neckY + 12f, cx - 18f, hipY - 4f, stroke(0xFF22D3EE.toInt(), 5f))
                c.drawRect(cx - 23f, hipY - 6f, cx + 23f, hipY + 3f, fill(0xFFDC2626.toInt()))
            }
        }

        // 5. Footwear / Roller Blades / Jet Boots / Cartoon Shoes!
        fun drawHeroShoe(fx: Float, fy: Float, col: Int, flipRight: Boolean) {
            val l = if (flipRight) fx - 12f else fx - 34f
            val r = if (flipRight) fx + 34f else fx + 12f
            val rect = RectF(l, fy - 16f, r, fy + 10f)
            c.drawRoundRect(rect, 13f, 13f, fill(col))
            c.drawRoundRect(rect, 13f, 13f, outPaint)
            c.drawRoundRect(RectF(l + 3f, fy + 3f, r - 3f, fy + 10f), 4f, 4f, fill(Color.WHITE))
            val shineX = if (flipRight) r - 12f else l + 12f
            c.drawCircle(shineX, fy - 7f, 4.5f, fill(0xAAFFFFFF.toInt()))
        }

        when (spec.stickManRide) {
            StickManRide.CARTOON_SHOES -> {
                drawHeroShoe(leftFootX, footY, 0xFFFACC15.toInt(), flipRight = false)
                drawHeroShoe(rightFootX, footY, 0xFFFACC15.toInt(), flipRight = true)
            }
            StickManRide.ROLLER_BLADES -> {
                fun drawRollerBlade(fx: Float, fy: Float, flipRight: Boolean) {
                    val l = if (flipRight) fx - 12f else fx - 32f
                    val r = if (flipRight) fx + 32f else fx + 12f
                    c.drawRoundRect(RectF(l, fy - 18f, r, fy + 4f), 9f, 9f, fill(0xFF2563EB.toInt()))
                    c.drawRoundRect(RectF(l, fy - 18f, r, fy + 4f), 9f, 9f, outPaint)
                    // Blade rail + 3 glowing inline wheels!
                    c.drawRect(l + 2f, fy + 4f, r - 2f, fy + 10f, fill(0xFF94A3B8.toInt()))
                    val step = (r - l - 14f) / 2f
                    for (w in 0..2) {
                        val wx = l + 7f + w * step
                        c.drawCircle(wx, fy + 16f, 6.5f, fill(0xFF22D3EE.toInt()))
                        c.drawCircle(wx, fy + 16f, 6.5f, stroke(0xFF0F172A.toInt(), 2.2f))
                    }
                }
                drawRollerBlade(leftFootX, footY - 4f, flipRight = false)
                drawRollerBlade(rightFootX, footY - 4f, flipRight = true)
            }
            StickManRide.JET_BOOTS -> {
                // Blazing jet flames under silver/red rocket boots!
                for (fx in listOf(leftFootX, rightFootX)) {
                    val fl = Path().apply { moveTo(fx - 12f, footY + 6f); lineTo(fx, footY + 34f); lineTo(fx + 12f, footY + 6f); close() }
                    c.drawPath(fl, fill(0xFFF97316.toInt()))
                    val flIn = Path().apply { moveTo(fx - 6f, footY + 6f); lineTo(fx, footY + 24f); lineTo(fx + 6f, footY + 6f); close() }
                    c.drawPath(flIn, fill(0xFFFDE047.toInt()))
                }
                drawHeroShoe(leftFootX, footY, 0xFFDC2626.toInt(), flipRight = false)
                drawHeroShoe(rightFootX, footY, 0xFFDC2626.toInt(), flipRight = true)
            }
            else -> {
                drawHeroShoe(leftFootX, footY, 0xFFEF4444.toInt(), flipRight = false)
                drawHeroShoe(rightFootX, footY, 0xFFEF4444.toInt(), flipRight = true)
            }
        }

        // 6. If in Big Digital-only mode (no analog arms), draw cute waving gloved arms!
        if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL) {
            drawStickLine(cx, shoulderY, cx - 54f, shoulderY + 22f, 8f)
            drawStickLine(cx, shoulderY, cx + 56f, shoulderY - 26f, 8f)
            drawMiniMickeyGlove(c, cx - 58f, shoulderY + 24f)
            drawMiniMickeyGlove(c, cx + 60f, shoulderY - 28f)
        }

        // 7. Big Iconic Round Cartoon Head + Side Ears (exact match to photo!)
        c.drawCircle(cx - 34f, headCy + 2f, 7.5f, fill(Color.WHITE))
        c.drawCircle(cx - 34f, headCy + 2f, 7.5f, outPaint)
        c.drawCircle(cx + 34f, headCy + 2f, 7.5f, fill(Color.WHITE))
        c.drawCircle(cx + 34f, headCy + 2f, 7.5f, outPaint)
        c.drawCircle(cx, headCy, 32f, fill(Color.WHITE))
        c.drawCircle(cx, headCy, 32f, outPaint)

        // Face: Big oval eyes + rosy cheeks + wide happy grin (or neon shades!)
        if (spec.stickManCap.shades) {
            c.drawRoundRect(RectF(cx - 24f, headCy - 10f, cx - 2f, headCy + 5f), 4f, 4f, fill(0xFF0F172A.toInt()))
            c.drawRoundRect(RectF(cx + 2f, headCy - 10f, cx + 24f, headCy + 5f), 4f, 4f, fill(0xFF0F172A.toInt()))
            c.drawLine(cx - 24f, headCy - 5f, cx + 24f, headCy - 5f, stroke(0xFF22D3EE.toInt(), 3.2f))
            val grin = Path().apply { moveTo(cx - 13f, headCy + 13f); quadTo(cx, headCy + 23f, cx + 14f, headCy + 11f) }
            c.drawPath(grin, stroke(0xFF111827.toInt(), 3.4f))
        } else {
            // Classic vertical oval eyes with shiny highlights
            c.drawOval(RectF(cx - 15f, headCy - 11f, cx - 5f, headCy + 5f), fill(0xFF111827.toInt()))
            c.drawOval(RectF(cx + 5f, headCy - 11f, cx + 15f, headCy + 5f), fill(0xFF111827.toInt()))
            c.drawCircle(cx - 8.5f, headCy - 6f, 2.5f, fill(Color.WHITE))
            c.drawCircle(cx + 11.5f, headCy - 6f, 2.5f, fill(Color.WHITE))
            // Soft rosy cartoon cheeks
            c.drawCircle(cx - 20f, headCy + 8f, 5f, fill(0x55FB7185))
            c.drawCircle(cx + 20f, headCy + 8f, 5f, fill(0x55FB7185))
            // Big friendly cartoon grin
            val smile = Path().apply { moveTo(cx - 15f, headCy + 11f); quadTo(cx, headCy + 24f, cx + 15f, headCy + 11f) }
            c.drawPath(smile, stroke(0xFF111827.toInt(), 3.4f))
        }

        // 8. Baseball Cap (or spiky cartoon hair if NONE)
        if (spec.stickManCap == StickManCap.NONE) {
            val hair = Path().apply {
                moveTo(cx - 14f, headCy - 30f); lineTo(cx - 8f, headCy - 45f)
                lineTo(cx, headCy - 32f); lineTo(cx + 8f, headCy - 47f)
                lineTo(cx + 14f, headCy - 30f)
            }
            c.drawPath(hair, stroke(0xFF111827.toInt(), 4.5f))
        } else {
            val capCol = runCatching { Color.parseColor(spec.stickManCap.capHex) }.getOrDefault(0xFFDC2626.toInt())
            val capDome = RectF(cx - 34f, headCy - 44f, cx + 34f, headCy - 4f)
            c.drawArc(capDome, 180f, 180f, true, fill(capCol))
            c.drawArc(capDome, 180f, 180f, true, outPaint)
            // Top yellow button
            c.drawCircle(cx, headCy - 45f, 5f, fill(if (spec.stickManCap.shades) 0xFF22D3EE.toInt() else 0xFFFACC15.toInt()))
            c.drawCircle(cx, headCy - 45f, 5f, stroke(0xFF111827.toInt(), 2.8f))
            // White front circle emblem
            c.drawCircle(cx, headCy - 31f, 6f, fill(if (spec.stickManCap.shades) 0xFF22D3EE.toInt() else Color.WHITE))
            // Forward or backwards brim!
            val brimRect = if (spec.stickManCap.backwards) {
                RectF(cx - 54f, headCy - 29f, cx + 28f, headCy - 17f)
            } else {
                RectF(cx - 28f, headCy - 29f, cx + 54f, headCy - 17f)
            }
            c.drawRoundRect(brimRect, 6f, 6f, fill(capCol))
            c.drawRoundRect(brimRect, 6f, 6f, outPaint)
        }
    }

    private fun drawMiniMickeyGlove(c: Canvas, gx: Float, gy: Float) {
        c.drawCircle(gx, gy, 13f, fill(Color.WHITE))
        c.drawCircle(gx, gy, 13f, stroke(0xFF111827.toInt(), 3.4f))
        c.drawCircle(gx + 9f, gy - 7f, 5.5f, fill(Color.WHITE))
        c.drawCircle(gx + 9f, gy - 7f, 5.5f, stroke(0xFF111827.toInt(), 3f))
    }

    /** Draws an iconic vintage Mickey-style white pointing cartoon glove pointing straight UP at tipY! */
    private fun drawPointingMickeyGlove(c: Canvas, cx: Float, tipY: Float, cuffY: Float) {
        val outP = stroke(0xFF111827.toInt(), 3f)
        val palmTop = tipY + 18f
        // Pointing index finger extending toward the numbers!
        val finger = RectF(cx - 5.5f, tipY, cx + 5.5f, palmTop + 8f)
        c.drawRoundRect(finger, 5.5f, 5.5f, fill(Color.WHITE))
        c.drawRoundRect(finger, 5.5f, 5.5f, outP)
        // Side thumb
        val thumb = RectF(cx - 19f, palmTop + 4f, cx - 5f, palmTop + 17f)
        c.drawRoundRect(thumb, 6f, 6f, fill(Color.WHITE))
        c.drawRoundRect(thumb, 6f, 6f, outP)
        // Curled side fingers
        c.drawOval(RectF(cx + 4f, palmTop + 1f, cx + 17f, palmTop + 15f), fill(Color.WHITE))
        c.drawOval(RectF(cx + 4f, palmTop + 1f, cx + 17f, palmTop + 15f), outP)
        // Puffy glove palm
        val palm = RectF(cx - 14f, palmTop + 4f, cx + 14f, cuffY)
        c.drawRoundRect(palm, 11f, 11f, fill(Color.WHITE))
        c.drawRoundRect(palm, 11f, 11f, outP)
        // Glove wrist cuff
        val cuff = RectF(cx - 10f, cuffY - 6f, cx + 10f, cuffY + 4f)
        c.drawRoundRect(cuff, 4f, 4f, fill(Color.WHITE))
        c.drawRoundRect(cuff, 4f, 4f, outP)
        // Iconic 3 black stitch lines on the back of the glove!
        val stP = stroke(0xFF111827.toInt(), 2f)
        c.drawLine(cx - 5.5f, palmTop + 11f, cx - 4.5f, cuffY - 8f, stP)
        c.drawLine(cx, palmTop + 10f, cx, cuffY - 8f, stP)
        c.drawLine(cx + 5.5f, palmTop + 11f, cx + 4.5f, cuffY - 8f, stP)
    }

    fun renderHourHandBitmap(spec: KidsWatchFaceSpec): Bitmap {
        val bmp = Bitmap.createBitmap(50, 190, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (usesStickManHands(spec)) {
            // StickMan's Hour Arm with Mickey-style white pointing glove!
            if (!spec.backdrop.isLight) {
                c.drawLine(25f, 160f, 25f, 68f, stroke(0xFFE2E8F0.toInt(), 13f))
            }
            c.drawLine(25f, 160f, 25f, 68f, stroke(0xFF111827.toInt(), 8.5f))
            drawPointingMickeyGlove(c, cx = 25f, tipY = 20f, cuffY = 72f)
            c.drawCircle(25f, 160f, 7f, fill(0xFF111827.toInt()))
        } else {
            // Red learning Hour Hand (short & chunky!)
            val rect = RectF(17f, 24f, 33f, 168f)
            c.drawRoundRect(rect, 8f, 8f, fill(0xFFEF4444.toInt()))
            c.drawRoundRect(rect, 8f, 8f, stroke(Color.WHITE, 3f))
            c.drawCircle(25f, 160f, 11f, fill(0xFFEF4444.toInt()))
            c.drawCircle(25f, 160f, 11f, stroke(Color.WHITE, 3f))
        }
        return bmp
    }

    fun renderMinuteHandBitmap(spec: KidsWatchFaceSpec): Bitmap {
        val bmp = Bitmap.createBitmap(50, 225, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (usesStickManHands(spec)) {
            // StickMan's longer Minute Arm with Mickey-style white pointing glove!
            if (!spec.backdrop.isLight) {
                c.drawLine(25f, 195f, 25f, 60f, stroke(0xFFE2E8F0.toInt(), 12.5f))
            }
            c.drawLine(25f, 195f, 25f, 60f, stroke(0xFF111827.toInt(), 8f))
            drawPointingMickeyGlove(c, cx = 25f, tipY = 10f, cuffY = 64f)
            c.drawCircle(25f, 195f, 6.5f, fill(0xFF111827.toInt()))
        } else {
            // Blue learning Minute Hand (long & bright!)
            val rect = RectF(19f, 12f, 31f, 202f)
            c.drawRoundRect(rect, 6f, 6f, fill(0xFF2563EB.toInt()))
            c.drawRoundRect(rect, 6f, 6f, stroke(Color.WHITE, 2.8f))
            c.drawCircle(25f, 195f, 8f, fill(0xFF2563EB.toInt()))
        }
        return bmp
    }

    fun renderSecondHandBitmap(spec: KidsWatchFaceSpec = KidsWatchFaceSpec()): Bitmap {
        val bmp = Bitmap.createBitmap(30, 235, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (usesStickManHands(spec)) {
            // Vintage thin red second hand with yellow lollipop tip (exact match to photo!)
            c.drawLine(15f, 218f, 15f, 18f, stroke(0xFFDC2626.toInt(), 3.6f))
            c.drawCircle(15f, 18f, 5.5f, fill(0xFFFACC15.toInt()))
            c.drawCircle(15f, 18f, 5.5f, stroke(0xFFDC2626.toInt(), 2f))
            c.drawCircle(15f, 200f, 6.5f, fill(0xFFDC2626.toInt()))
            c.drawCircle(15f, 200f, 3f, fill(0xFFFACC15.toInt()))
        } else {
            c.drawLine(15f, 212f, 15f, 16f, stroke(0xFFFBBF24.toInt(), 4.5f))
            c.drawCircle(15f, 200f, 7f, fill(0xFFFBBF24.toInt()))
            c.drawCircle(15f, 200f, 3.5f, fill(0xFF0F172A.toInt()))
            c.drawCircle(15f, 16f, 5.5f, fill(0xFFEF4444.toInt()))
        }
        return bmp
    }

    // ==================== 77 ANIMATED CARTOON & TEEN STICKERS ====================

    private val stickerCache = HashMap<Pair<KidsStickerKind, Boolean>, Bitmap>()

    fun getStickerBitmap(kind: KidsStickerKind, flipped: Boolean = false): Bitmap {
        val key = kind to flipped
        stickerCache[key]?.let { if (!it.isRecycled) return it }
        val bmp = Bitmap.createBitmap(STICKER_RENDER_PX, STICKER_RENDER_PX, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (flipped) {
            c.scale(-1f, 1f, STICKER_RENDER_PX / 2f, STICKER_RENDER_PX / 2f)
        }
        drawSticker(c, kind)
        stickerCache[key] = bmp
        return bmp
    }

    fun renderStickerThumbnail(kind: KidsStickerKind, sizePx: Int): Bitmap {
        val full = getStickerBitmap(kind, false)
        return Bitmap.createScaledBitmap(full, sizePx, sizePx, true)
    }

    private fun drawSticker(c: Canvas, kind: KidsStickerKind) {
        when (kind) {
            KidsStickerKind.STICKMAN_RED_CAP -> drawStickman(c, capCol = 0xFFDC2626.toInt(), shoeCol = 0xFFFACC15.toInt(), backwardsCap = false, shades = false, prop = "wave")
            KidsStickerKind.STICKMAN_BLUE_CAP -> drawStickman(c, capCol = 0xFF2563EB.toInt(), shoeCol = 0xFF38BDF8.toInt(), backwardsCap = true, shades = false, prop = "peace")
            KidsStickerKind.STICKMAN_GOLD_CAP -> drawStickman(c, capCol = 0xFFF59E0B.toInt(), shoeCol = 0xFFEF4444.toInt(), backwardsCap = false, shades = false, prop = "cheer")
            KidsStickerKind.STICKMAN_NEON_CAP -> drawStickman(c, capCol = 0xFF0F172A.toInt(), shoeCol = 0xFF22D3EE.toInt(), backwardsCap = true, shades = true, prop = "cool")
            KidsStickerKind.STICKMAN_SKATER -> drawStickman(c, capCol = 0xFFEF4444.toInt(), shoeCol = 0xFFFACC15.toInt(), backwardsCap = true, shades = false, prop = "skate")
            KidsStickerKind.STICKMAN_ROLLER_BLADES -> drawStickman(c, capCol = 0xFF0EA5E9.toInt(), shoeCol = 0xFF2563EB.toInt(), backwardsCap = true, shades = false, prop = "roller")
            KidsStickerKind.STICKMAN_SCOOTER -> drawStickman(c, capCol = 0xFF16A34A.toInt(), shoeCol = 0xFFEF4444.toInt(), backwardsCap = false, shades = false, prop = "scooter")
            KidsStickerKind.STICKMAN_HOVERBOARD -> drawStickman(c, capCol = 0xFF0F172A.toInt(), shoeCol = 0xFFEC4899.toInt(), backwardsCap = true, shades = true, prop = "hover")
            KidsStickerKind.STICKMAN_SUPERHERO -> drawStickman(c, capCol = 0xFFDC2626.toInt(), shoeCol = 0xFFFACC15.toInt(), backwardsCap = false, shades = false, prop = "hero")
            KidsStickerKind.STICKMAN_HOODIE -> drawStickman(c, capCol = 0xFF2563EB.toInt(), shoeCol = 0xFFFACC15.toInt(), backwardsCap = true, shades = false, prop = "hoodie")
            KidsStickerKind.STICKMAN_SURF -> drawStickman(c, capCol = 0xFFF97316.toInt(), shoeCol = 0xFF38BDF8.toInt(), backwardsCap = true, shades = true, prop = "surf")
            KidsStickerKind.STICKMAN_SPORT -> drawStickman(c, capCol = 0xFF16A34A.toInt(), shoeCol = 0xFFF97316.toInt(), backwardsCap = false, shades = false, prop = "soccer")

            KidsStickerKind.STEAM_TRAIN -> drawTrain(c, 0xFFDC2626.toInt(), 0xFF2563EB.toInt(), 0xFFFBBF24.toInt(), steam = true)
            KidsStickerKind.BULLET_TRAIN -> drawBulletTrain(c)
            KidsStickerKind.RAINBOW_TRAIN -> drawTrain(c, 0xFFEC4899.toInt(), 0xFF38BDF8.toInt(), 0xFF22C55E.toInt(), steam = true)
            KidsStickerKind.CABOOSE -> drawCaboose(c)

            KidsStickerKind.MONSTER_CRUSHER -> drawMonsterTruck(c, 0xFF2563EB.toInt(), 0xFF38BDF8.toInt(), flames = false)
            KidsStickerKind.FLAME_MONSTER -> drawMonsterTruck(c, 0xFFDC2626.toInt(), 0xFFFACC15.toInt(), flames = true)
            KidsStickerKind.SWAMP_MONSTER -> drawMonsterTruck(c, 0xFF16A34A.toInt(), 0xFFA3E635.toInt(), flames = false)
            KidsStickerKind.DUMP_TRUCK -> drawDumpTruck(c)
            KidsStickerKind.DIGGER -> drawExcavator(c)

            KidsStickerKind.RACE_CAR -> drawRaceCar(c, 0xFFEF4444.toInt(), Color.WHITE)
            KidsStickerKind.POLICE_CAR -> drawPoliceCar(c)
            KidsStickerKind.FIRE_TRUCK -> drawFireTruck(c)
            KidsStickerKind.SCHOOL_BUS -> drawSchoolBus(c)
            KidsStickerKind.TAXI_CAB -> drawRaceCar(c, 0xFFFACC15.toInt(), 0xFF0F172A.toInt())

            KidsStickerKind.BIPLANE -> drawBiplane(c)
            KidsStickerKind.JET_FIGHTER -> drawJetFighter(c)
            KidsStickerKind.HELICOPTER -> drawHelicopter(c)
            KidsStickerKind.SPACE_ROCKET -> drawSpaceRocket(c)
            KidsStickerKind.HOT_AIR_BALLOON -> drawHotAirBalloon(c)

            KidsStickerKind.WAVING_ROBOT -> drawCartoonRobot(c, 0xFF38BDF8.toInt(), 0xFFFBBF24.toInt(), jetpack = false)
            KidsStickerKind.JETPACK_ROBOT -> drawCartoonRobot(c, 0xFFF97316.toInt(), 0xFF38BDF8.toInt(), jetpack = true)
            KidsStickerKind.RETRO_ROBOT -> drawCartoonRobot(c, 0xFF14B8A6.toInt(), 0xFFFB7185.toInt(), jetpack = false)
            KidsStickerKind.MINI_BOT -> drawCartoonRobot(c, 0xFFA855F7.toInt(), 0xFF34D399.toInt(), jetpack = true)

            KidsStickerKind.GAME_CONTROLLER -> drawGameController(c)
            KidsStickerKind.VR_HEADSET -> drawVrHeadset(c)
            KidsStickerKind.ENERGY_SWORD -> drawEnergySword(c)
            KidsStickerKind.HEADPHONES -> drawHeadphones(c)
            KidsStickerKind.CYBER_SKULL -> drawCyberSkull(c)
            KidsStickerKind.ESPORTS_TROPHY -> drawEsportsTrophy(c)

            KidsStickerKind.SKATEBOARD -> drawSkateboard(c)
            KidsStickerKind.BMX_BIKE -> drawBmxBike(c)
            KidsStickerKind.SURFBOARD -> drawSurfboard(c)
            KidsStickerKind.BASKETBALL -> drawBasketball(c)
            KidsStickerKind.FOOTY_BALL -> drawFootyBall(c)
            KidsStickerKind.SNEAKER -> drawSneaker(c)

            KidsStickerKind.SUPERCAR -> drawSupercar(c)
            KidsStickerKind.JDM_DRIFT -> drawJdmDrift(c)
            KidsStickerKind.DIRT_BIKE -> drawDirtBike(c)
            KidsStickerKind.CYBER_MOTO -> drawCyberMoto(c)
            KidsStickerKind.DRONE_FPV -> drawDroneFpv(c)
            KidsStickerKind.STEALTH_JET -> drawStealthJet(c)

            KidsStickerKind.CYBER_WOLF -> drawCyberWolf(c)
            KidsStickerKind.SAMURAI_MASK -> drawSamuraiMask(c)
            KidsStickerKind.MECHA_WING -> drawMechaWing(c)
            KidsStickerKind.LIGHTNING_BOLT -> drawLightningBolt(c)
            KidsStickerKind.MUSIC_EQ -> drawMusicEq(c)
            KidsStickerKind.GALAXY_PORTAL -> drawGalaxyPortal(c)

            KidsStickerKind.T_REX -> drawTRex(c)
            KidsStickerKind.BRONTOSAURUS -> drawBrontosaurus(c)
            KidsStickerKind.TRICERATOPS -> drawTriceratops(c)
            KidsStickerKind.PTERODACTYL -> drawPterodactyl(c)

            KidsStickerKind.PUPPY -> drawPuppy(c)
            KidsStickerKind.KITTY -> drawKitty(c)
            KidsStickerKind.BUTTERFLY -> drawButterfly(c)
            KidsStickerKind.SHARK -> drawShark(c)
            KidsStickerKind.DOLPHIN -> drawDolphin(c)
            KidsStickerKind.FROG -> drawFrog(c)

            KidsStickerKind.SMILING_SUN -> drawSmilingSun(c)
            KidsStickerKind.RINGED_PLANET -> drawRingedPlanet(c)
            KidsStickerKind.ASTRONAUT -> drawAstronaut(c)
            KidsStickerKind.RAINBOW -> drawRainbowSticker(c)
            KidsStickerKind.UNICORN -> drawUnicorn(c)
            KidsStickerKind.BABY_DRAGON -> drawBabyDragon(c)
            KidsStickerKind.PIRATE_SHIP -> drawPirateShip(c)
            KidsStickerKind.SOCCER_BALL -> drawSoccerBall(c)
        }
    }

    // ==================== 12 ANIMATED STICKMEN (CAPS, OUTFITS & RIDES!) ====================

    private fun drawStickman(
        c: Canvas,
        capCol: Int,
        shoeCol: Int,
        backwardsCap: Boolean,
        shades: Boolean,
        prop: String
    ) {
        val hasBoard = prop == "skate" || prop == "hover" || prop == "surf" || prop == "scooter" || prop == "roller"
        val bodyShiftY = if (hasBoard) -10f else 0f
        val headCx = 90f
        val headCy = 58f + bodyShiftY
        val neckY = 82f + bodyShiftY
        val hipY = 122f + bodyShiftY
        val footY = 152f + bodyShiftY

        // Crisp light halo + bold dark stick stroke so stickman pops on BOTH black & white screens!
        fun drawLimb(x1: Float, y1: Float, x2: Float, y2: Float) {
            c.drawLine(x1, y1, x2, y2, stroke(0xFFE2E8F0.toInt(), 12f))
            c.drawLine(x1, y1, x2, y2, stroke(0xFF0F172A.toInt(), 7f))
        }

        // Optional Superhero cape behind stickman
        if (prop == "hero") {
            val cape = Path().apply {
                moveTo(76f, neckY + 4f); lineTo(104f, neckY + 4f)
                lineTo(132f, footY - 8f); lineTo(48f, footY - 8f); close()
            }
            c.drawPath(cape, fill(0xFFDC2626.toInt()))
            c.drawPath(cape, strokePaint)
        }

        // Optional ride underneath!
        when (prop) {
            "skate" -> {
                c.drawRoundRect(RectF(36f, 148f, 144f, 159f), 6f, 6f, fill(0xFFEC4899.toInt()))
                c.drawRoundRect(RectF(36f, 148f, 144f, 159f), 6f, 6f, strokePaint)
                drawWheel(c, 58f, 165f, 8f, 0xFF22D3EE.toInt())
                drawWheel(c, 122f, 165f, 8f, 0xFF22D3EE.toInt())
            }
            "scooter" -> {
                c.drawRoundRect(RectF(42f, 149f, 134f, 158f), 5f, 5f, fill(0xFF22C55E.toInt()))
                c.drawRoundRect(RectF(42f, 149f, 134f, 158f), 5f, 5f, strokePaint)
                drawWheel(c, 54f, 164f, 8f, 0xFFFACC15.toInt())
                drawWheel(c, 126f, 164f, 8f, 0xFF38BDF8.toInt())
                c.drawLine(126f, 154f, 138f, 82f, stroke(0xFF0F172A.toInt(), 8f))
                c.drawLine(126f, 154f, 138f, 82f, stroke(0xFFE2E8F0.toInt(), 4f))
                c.drawLine(124f, 82f, 150f, 82f, stroke(0xFF22C55E.toInt(), 7f))
            }
            "hover" -> {
                c.drawOval(RectF(44f, 160f, 86f, 172f), fill(0x8822D3EE.toInt()))
                c.drawOval(RectF(94f, 160f, 136f, 172f), fill(0x88EC4899.toInt()))
                c.drawRoundRect(RectF(40f, 147f, 140f, 161f), 8f, 8f, fill(0xFF0F172A.toInt()))
                c.drawRoundRect(RectF(40f, 147f, 140f, 161f), 8f, 8f, stroke(0xFF22D3EE.toInt(), 3.5f))
                c.drawLine(52f, 154f, 128f, 154f, stroke(0xFFEC4899.toInt(), 4f))
            }
            "surf" -> {
                val sb = Path().apply {
                    moveTo(28f, 156f); quadTo(90f, 140f, 154f, 154f); quadTo(90f, 172f, 28f, 156f); close()
                }
                c.drawPath(sb, fill(0xFFFB923C.toInt()))
                c.drawPath(sb, strokePaint)
                c.drawLine(40f, 156f, 142f, 154f, stroke(Color.WHITE, 3.5f))
            }
        }

        // Legs
        val leftFootX = 68f
        val rightFootX = 112f
        drawLimb(90f, hipY, leftFootX, footY - 8f)
        drawLimb(90f, hipY, rightFootX, footY - 8f)

        // Torso + optional clothing!
        drawLimb(90f, neckY, 90f, hipY)
        when (prop) {
            "hoodie" -> {
                val r = RectF(68f, neckY + 2f, 112f, hipY + 4f)
                c.drawRoundRect(r, 12f, 12f, fill(0xFF2563EB.toInt()))
                c.drawRoundRect(r, 12f, 12f, strokePaint)
                c.drawLine(85f, neckY + 8f, 85f, neckY + 22f, stroke(Color.WHITE, 2.5f))
                c.drawLine(95f, neckY + 8f, 95f, neckY + 22f, stroke(Color.WHITE, 2.5f))
            }
            "hero" -> {
                val r = RectF(70f, neckY + 2f, 110f, hipY + 4f)
                c.drawRoundRect(r, 10f, 10f, fill(0xFF1D4ED8.toInt()))
                c.drawRoundRect(r, 10f, 10f, strokePaint)
                c.drawCircle(90f, neckY + 20f, 8f, fill(0xFFFACC15.toInt()))
            }
            "soccer" -> {
                val r = RectF(72f, neckY + 2f, 108f, hipY + 2f)
                c.drawRoundRect(r, 8f, 8f, fill(0xFF16A34A.toInt()))
                c.drawRoundRect(r, 8f, 8f, strokePaint)
            }
        }

        // Arms (expressive poses!)
        val leftHandX: Float
        val leftHandY: Float
        val rightHandX: Float
        val rightHandY: Float
        when (prop) {
            "cheer", "hero" -> {
                leftHandX = 42f; leftHandY = 58f + bodyShiftY
                rightHandX = 138f; rightHandY = 58f + bodyShiftY
            }
            "skate", "surf", "hover" -> {
                leftHandX = 36f; leftHandY = 82f + bodyShiftY
                rightHandX = 144f; rightHandY = 76f + bodyShiftY
            }
            "scooter" -> {
                leftHandX = 46f; leftHandY = 92f + bodyShiftY
                rightHandX = 136f; rightHandY = 84f
            }
            "wave" -> {
                leftHandX = 44f; leftHandY = 104f + bodyShiftY
                rightHandX = 138f; rightHandY = 64f + bodyShiftY
            }
            else -> {
                leftHandX = 40f; leftHandY = 92f + bodyShiftY
                rightHandX = 140f; rightHandY = 90f + bodyShiftY
            }
        }
        drawLimb(90f, neckY + 12f, leftHandX, leftHandY)
        drawLimb(90f, neckY + 12f, rightHandX, rightHandY)

        // Footwear: Roller Blades OR Big chunky glossy cartoon shoes!
        if (prop == "roller") {
            fun drawMiniBlade(cx: Float, cy: Float, flipRight: Boolean) {
                val l = if (flipRight) cx - 10f else cx - 26f
                val r = if (flipRight) cx + 26f else cx + 10f
                c.drawRoundRect(RectF(l, cy - 14f, r, cy + 5f), 8f, 8f, fill(shoeCol))
                c.drawRoundRect(RectF(l, cy - 14f, r, cy + 5f), 8f, 8f, strokePaint)
                for (w in 0..2) {
                    val wx = l + 6f + w * ((r - l - 12f) / 2f)
                    c.drawCircle(wx, cy + 12f, 5.5f, fill(0xFF22D3EE.toInt()))
                    c.drawCircle(wx, cy + 12f, 5.5f, stroke(0xFF0F172A.toInt(), 2f))
                }
            }
            drawMiniBlade(leftFootX, footY, flipRight = false)
            drawMiniBlade(rightFootX, footY, flipRight = true)
        } else {
            fun drawCartoonShoe(cx: Float, cy: Float, flipRight: Boolean) {
                val left = if (flipRight) cx - 10f else cx - 28f
                val right = if (flipRight) cx + 28f else cx + 10f
                val shoeRect = RectF(left, cy - 16f, right, cy + 7f)
                c.drawRoundRect(shoeRect, 12f, 12f, fill(shoeCol))
                c.drawRoundRect(shoeRect, 12f, 12f, strokePaint)
                c.drawRoundRect(RectF(left + 2f, cy + 1f, right - 2f, cy + 7f), 4f, 4f, fill(Color.WHITE))
                val shineX = if (flipRight) right - 11f else left + 11f
                c.drawCircle(shineX, cy - 8f, 4f, fill(0xAAFFFFFF.toInt()))
            }
            drawCartoonShoe(leftFootX, footY, flipRight = false)
            drawCartoonShoe(rightFootX, footY, flipRight = true)
        }

        // Optional mini soccer ball next to Sport Stickman!
        if (prop == "soccer") {
            c.drawCircle(148f, 144f, 15f, fill(Color.WHITE))
            c.drawCircle(148f, 144f, 15f, strokePaint)
            c.drawCircle(148f, 144f, 5f, fill(0xFF0F172A.toInt()))
        }

        // Mickey-style white cartoon gloves!
        fun drawGlove(gx: Float, gy: Float) {
            val gloveCol = if (shades) 0xFF22D3EE.toInt() else Color.WHITE
            c.drawCircle(gx, gy, 13f, fill(gloveCol))
            c.drawCircle(gx, gy, 13f, strokePaint)
            c.drawCircle(gx + 9f, gy - 7f, 5.5f, fill(gloveCol))
            c.drawCircle(gx + 9f, gy - 7f, 5.5f, strokePaint)
        }
        drawGlove(leftHandX, leftHandY)
        drawGlove(rightHandX, rightHandY)

        // Round cartoon head + side ears
        c.drawCircle(headCx - 28f, headCy + 2f, 6f, fill(Color.WHITE))
        c.drawCircle(headCx - 28f, headCy + 2f, 6f, strokePaint)
        c.drawCircle(headCx + 28f, headCy + 2f, 6f, fill(Color.WHITE))
        c.drawCircle(headCx + 28f, headCy + 2f, 6f, strokePaint)
        c.drawCircle(headCx, headCy, 27f, fill(Color.WHITE))
        c.drawCircle(headCx, headCy, 27f, strokePaint)

        // Face: expressive eyes + rosy cheeks + big smile (or cool shades!)
        if (shades) {
            c.drawRoundRect(RectF(headCx - 21f, headCy - 8f, headCx - 2f, headCy + 5f), 4f, 4f, fill(0xFF0F172A.toInt()))
            c.drawRoundRect(RectF(headCx + 2f, headCy - 8f, headCx + 21f, headCy + 5f), 4f, 4f, fill(0xFF0F172A.toInt()))
            c.drawLine(headCx - 21f, headCy - 4f, headCx + 21f, headCy - 4f, stroke(0xFF22D3EE.toInt(), 3f))
            val grin = Path().apply { moveTo(headCx - 10f, headCy + 11f); quadTo(headCx, headCy + 19f, headCx + 11f, headCy + 10f) }
            c.drawPath(grin, stroke(0xFF0F172A.toInt(), 3.2f))
        } else {
            c.drawOval(RectF(headCx - 13f, headCy - 10f, headCx - 3f, headCy + 3f), fill(0xFF0F172A.toInt()))
            c.drawOval(RectF(headCx + 3f, headCy - 10f, headCx + 13f, headCy + 3f), fill(0xFF0F172A.toInt()))
            c.drawCircle(headCx - 6.5f, headCy - 6f, 2.3f, fill(Color.WHITE))
            c.drawCircle(headCx + 9.5f, headCy - 6f, 2.3f, fill(Color.WHITE))
            c.drawCircle(headCx - 16f, headCy + 6f, 4f, fill(0x66FB7185))
            c.drawCircle(headCx + 16f, headCy + 6f, 4f, fill(0x66FB7185))
            val smile = Path().apply { moveTo(headCx - 12f, headCy + 8f); quadTo(headCx, headCy + 20f, headCx + 12f, headCy + 8f) }
            c.drawPath(smile, stroke(0xFF0F172A.toInt(), 3.4f))
        }

        // Baseball Cap! (Dome + top button + front or backwards brim)
        val capDome = RectF(headCx - 29f, headCy - 37f, headCx + 29f, headCy - 4f)
        c.drawArc(capDome, 180f, 180f, true, fill(capCol))
        c.drawArc(capDome, 180f, 180f, true, strokePaint)
        c.drawCircle(headCx, headCy - 37f, 4.5f, fill(if (shades) 0xFF22D3EE.toInt() else Color.WHITE))
        c.drawCircle(headCx, headCy - 37f, 4.5f, strokePaint)
        val brimRect = if (backwardsCap) {
            RectF(headCx - 46f, headCy - 25f, headCx + 24f, headCy - 15f)
        } else {
            RectF(headCx - 24f, headCy - 25f, headCx + 46f, headCy - 15f)
        }
        c.drawRoundRect(brimRect, 6f, 6f, fill(capCol))
        c.drawRoundRect(brimRect, 6f, 6f, strokePaint)
        c.drawCircle(headCx, headCy - 28f, 4.5f, fill(if (shades) 0xFF22D3EE.toInt() else 0xFFFDE047.toInt()))
    }

    // ==================== 24 TEEN ANIMATED COMPONENTS (14+) ====================

    private fun drawGameController(c: Canvas) {
        // Grips
        c.drawOval(RectF(20f, 68f, 68f, 142f), fill(0xFF1E293B.toInt())); c.drawOval(RectF(20f, 68f, 68f, 142f), stroke(0xFF22D3EE.toInt(), 4f))
        c.drawOval(RectF(112f, 68f, 160f, 142f), fill(0xFF1E293B.toInt())); c.drawOval(RectF(112f, 68f, 160f, 142f), stroke(0xFFEC4899.toInt(), 4f))
        // Center body
        c.drawRoundRect(RectF(36f, 54f, 144f, 114f), 22f, 22f, fill(0xFF0F172A.toInt()))
        c.drawRoundRect(RectF(36f, 54f, 144f, 114f), 22f, 22f, stroke(0xFF38BDF8.toInt(), 4f))
        // D-pad
        c.drawRect(52f, 76f, 74f, 86f, fill(0xFF38BDF8.toInt()))
        c.drawRect(58f, 70f, 68f, 92f, fill(0xFF38BDF8.toInt()))
        // RGB Face Buttons
        c.drawCircle(118f, 72f, 6f, fill(0xFF22C55E.toInt()))
        c.drawCircle(130f, 82f, 6f, fill(0xFFEF4444.toInt()))
        c.drawCircle(118f, 92f, 6f, fill(0xFF3B82F6.toInt()))
        c.drawCircle(106f, 82f, 6f, fill(0xFFEC4899.toInt()))
        // Analog sticks
        c.drawCircle(76f, 100f, 9f, fill(0xFF334155.toInt())); c.drawCircle(76f, 100f, 9f, stroke(0xFF22D3EE.toInt(), 2.5f))
        c.drawCircle(104f, 100f, 9f, fill(0xFF334155.toInt())); c.drawCircle(104f, 100f, 9f, stroke(0xFFEC4899.toInt(), 2.5f))
    }

    private fun drawVrHeadset(c: Canvas) {
        c.drawRoundRect(RectF(20f, 64f, 160f, 112f), 20f, 20f, fill(0xFF334155.toInt()))
        c.drawRoundRect(RectF(28f, 54f, 152f, 126f), 24f, 24f, fill(0xFF0F172A.toInt()))
        c.drawRoundRect(RectF(28f, 54f, 152f, 126f), 24f, 24f, stroke(0xFF22D3EE.toInt(), 4.5f))
        val visor = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(38f, 66f, 142f, 114f, 0xFF22D3EE.toInt(), 0xFFA855F7.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(RectF(40f, 68f, 140f, 112f), 16f, 16f, visor)
        val wave = Path().apply { moveTo(48f, 90f); lineTo(70f, 90f); lineTo(82f, 74f); lineTo(98f, 106f); lineTo(110f, 90f); lineTo(132f, 90f) }
        c.drawPath(wave, stroke(Color.WHITE, 4f))
    }

    private fun drawEnergySword(c: Canvas) {
        c.save()
        c.rotate(-35f, 90f, 90f)
        // Neon plasma blade glow
        c.drawRoundRect(RectF(80f, 14f, 100f, 116f), 10f, 10f, fill(0x6622D3EE))
        val blade = Path().apply { moveTo(90f, 14f); lineTo(98f, 34f); lineTo(96f, 116f); lineTo(84f, 116f); lineTo(82f, 34f); close() }
        c.drawPath(blade, fill(0xFF22D3EE.toInt())); c.drawPath(blade, stroke(Color.WHITE, 3f))
        // Guard & hilt
        c.drawRoundRect(RectF(66f, 112f, 114f, 124f), 5f, 5f, fill(0xFFEC4899.toInt())); c.drawRoundRect(RectF(66f, 112f, 114f, 124f), 5f, 5f, strokePaint)
        c.drawRoundRect(RectF(82f, 124f, 98f, 160f), 5f, 5f, fill(0xFF1E293B.toInt())); c.drawRoundRect(RectF(82f, 124f, 98f, 160f), 5f, 5f, strokePaint)
        c.restore()
    }

    private fun drawHeadphones(c: Canvas) {
        // Headband arc
        c.drawArc(RectF(32f, 26f, 148f, 142f), 180f, 180f, false, stroke(0xFF0F172A.toInt(), 18f))
        c.drawArc(RectF(32f, 26f, 148f, 142f), 180f, 180f, false, stroke(0xFF22D3EE.toInt(), 8f))
        // Left & right ear cups with neon RGB rings
        c.drawRoundRect(RectF(24f, 78f, 58f, 140f), 16f, 16f, fill(0xFF1E293B.toInt()))
        c.drawRoundRect(RectF(24f, 78f, 58f, 140f), 16f, 16f, stroke(0xFFEC4899.toInt(), 4.5f))
        c.drawRoundRect(RectF(122f, 78f, 156f, 140f), 16f, 16f, fill(0xFF1E293B.toInt()))
        c.drawRoundRect(RectF(122f, 78f, 156f, 140f), 16f, 16f, stroke(0xFF22D3EE.toInt(), 4.5f))
        // Sound wave bars in center
        c.drawLine(74f, 108f, 74f, 126f, stroke(0xFF22D3EE.toInt(), 6f))
        c.drawLine(90f, 94f, 90f, 134f, stroke(0xFFEC4899.toInt(), 6f))
        c.drawLine(106f, 104f, 106f, 128f, stroke(0xFFA855F7.toInt(), 6f))
    }

    private fun drawCyberSkull(c: Canvas) {
        // Glitch cyber helmet crest
        c.drawCircle(90f, 76f, 48f, fill(0xFF1E293B.toInt()))
        c.drawCircle(90f, 76f, 48f, stroke(0xFF22D3EE.toInt(), 4.5f))
        c.drawRoundRect(RectF(62f, 106f, 118f, 146f), 10f, 10f, fill(0xFF1E293B.toInt()))
        c.drawRoundRect(RectF(62f, 106f, 118f, 146f), 10f, 10f, stroke(0xFFEC4899.toInt(), 4f))
        // Glowing triangular cyber eyes
        val eL = Path().apply { moveTo(58f, 68f); lineTo(82f, 78f); lineTo(62f, 90f); close() }
        val eR = Path().apply { moveTo(122f, 68f); lineTo(98f, 78f); lineTo(118f, 90f); close() }
        c.drawPath(eL, fill(0xFF22D3EE.toInt()))
        c.drawPath(eR, fill(0xFFEC4899.toInt()))
        // Grille teeth
        for (gx in 72..108 step 12) {
            c.drawLine(gx.toFloat(), 116f, gx.toFloat(), 138f, stroke(0xFF38BDF8.toInt(), 4f))
        }
    }

    private fun drawEsportsTrophy(c: Canvas) {
        // Handles
        c.drawArc(RectF(28f, 38f, 68f, 92f), 90f, 180f, false, stroke(0xFFF59E0B.toInt(), 9f))
        c.drawArc(RectF(112f, 38f, 152f, 92f), -90f, 180f, false, stroke(0xFFF59E0B.toInt(), 9f))
        // Cup
        val cup = Path().apply { moveTo(48f, 32f); lineTo(132f, 32f); quadTo(128f, 106f, 90f, 114f); quadTo(52f, 106f, 48f, 32f); close() }
        c.drawPath(cup, fill(0xFFFACC15.toInt())); c.drawPath(cup, strokePaint)
        // Stem & base
        c.drawRect(82f, 112f, 98f, 136f, fill(0xFFF59E0B.toInt()))
        c.drawRoundRect(RectF(56f, 134f, 124f, 156f), 6f, 6f, fill(0xFF1E293B.toInt())); c.drawRoundRect(RectF(56f, 134f, 124f, 156f), 6f, 6f, stroke(0xFFFACC15.toInt(), 3.5f))
        // Star emblem
        c.drawCircle(90f, 66f, 14f, fill(Color.WHITE))
        c.drawCircle(90f, 66f, 8f, fill(0xFF38BDF8.toInt()))
    }

    private fun drawSkateboard(c: Canvas) {
        c.save()
        c.rotate(-14f, 90f, 90f)
        // Deck with neon gradient stripe
        val deck = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(18f, 80f, 162f, 104f, intArrayOf(0xFFEC4899.toInt(), 0xFFA855F7.toInt(), 0xFF22D3EE.toInt()), null, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(RectF(16f, 74f, 164f, 100f), 16f, 16f, deck)
        c.drawRoundRect(RectF(16f, 74f, 164f, 100f), 16f, 16f, strokePaint)
        // Trucks & bright urethane wheels
        c.drawRect(44f, 100f, 56f, 112f, fill(0xFFCBD5E1.toInt()))
        c.drawRect(124f, 100f, 136f, 112f, fill(0xFFCBD5E1.toInt()))
        drawWheel(c, 50f, 120f, 14f, 0xFFFACC15.toInt())
        drawWheel(c, 130f, 120f, 14f, 0xFF22D3EE.toInt())
        c.restore()
    }

    private fun drawBmxBike(c: Canvas) {
        // Wheels
        c.drawCircle(44f, 122f, 28f, stroke(0xFF0F172A.toInt(), 9f))
        c.drawCircle(44f, 122f, 22f, stroke(0xFF22D3EE.toInt(), 4f))
        c.drawCircle(136f, 122f, 28f, stroke(0xFF0F172A.toInt(), 9f))
        c.drawCircle(136f, 122f, 22f, stroke(0xFF22D3EE.toInt(), 4f))
        // Frame
        val frame = stroke(0xFFEF4444.toInt(), 7f)
        c.drawLine(44f, 122f, 84f, 122f, frame)
        c.drawLine(44f, 122f, 72f, 74f, frame)
        c.drawLine(72f, 74f, 120f, 74f, frame)
        c.drawLine(84f, 122f, 120f, 74f, frame)
        c.drawLine(136f, 122f, 114f, 48f, frame)
        // Handlebars & seat
        c.drawLine(98f, 46f, 130f, 46f, stroke(0xFF0F172A.toInt(), 7f))
        c.drawLine(58f, 68f, 84f, 68f, stroke(0xFF0F172A.toInt(), 9f))
    }

    private fun drawSurfboard(c: Canvas) {
        c.save()
        c.rotate(28f, 90f, 90f)
        val board = Path().apply {
            moveTo(90f, 14f); quadTo(132f, 68f, 114f, 162f); lineTo(66f, 162f); quadTo(48f, 68f, 90f, 14f); close()
        }
        val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(90f, 14f, 90f, 162f, intArrayOf(0xFFFDE047.toInt(), 0xFFFB923C.toInt(), 0xFFEC4899.toInt(), 0xFF0EA5E9.toInt()), null, Shader.TileMode.CLAMP)
        }
        c.drawPath(board, grad)
        c.drawPath(board, strokePaint)
        c.drawLine(90f, 20f, 90f, 160f, stroke(Color.WHITE, 4.5f))
        c.restore()
    }

    private fun drawBasketball(c: Canvas) {
        c.drawCircle(90f, 90f, 58f, fill(0xFFEA580C.toInt()))
        c.drawCircle(90f, 90f, 58f, strokePaint)
        c.drawLine(32f, 90f, 148f, 90f, stroke(0xFF0F172A.toInt(), 4.5f))
        c.drawLine(90f, 32f, 90f, 148f, stroke(0xFF0F172A.toInt(), 4.5f))
        c.drawArc(RectF(42f, 40f, 88f, 140f), -65f, 130f, false, stroke(0xFF0F172A.toInt(), 4f))
        c.drawArc(RectF(92f, 40f, 138f, 140f), 115f, 130f, false, stroke(0xFF0F172A.toInt(), 4f))
    }

    private fun drawFootyBall(c: Canvas) {
        c.save()
        c.rotate(-24f, 90f, 90f)
        // Aussie Sherrin red/leather oval footy ball!
        c.drawOval(RectF(26f, 50f, 154f, 130f), fill(0xFFDC2626.toInt()))
        c.drawOval(RectF(26f, 50f, 154f, 130f), strokePaint)
        c.drawLine(36f, 90f, 144f, 90f, stroke(0xFFFACC15.toInt(), 3.5f))
        // Crisp white laces
        c.drawLine(72f, 76f, 108f, 76f, stroke(Color.WHITE, 4f))
        for (lx in 76..104 step 9) {
            c.drawLine(lx.toFloat(), 70f, lx.toFloat(), 82f, stroke(Color.WHITE, 3f))
        }
        c.restore()
    }

    private fun drawSneaker(c: Canvas) {
        // Chunky white sole
        c.drawRoundRect(RectF(22f, 118f, 162f, 142f), 10f, 10f, fill(Color.WHITE))
        c.drawRoundRect(RectF(22f, 118f, 162f, 142f), 10f, 10f, strokePaint)
        // High-top upper
        val upper = Path().apply {
            moveTo(28f, 118f); lineTo(36f, 48f); lineTo(84f, 48f); lineTo(106f, 88f)
            quadTo(156f, 88f, 158f, 118f); close()
        }
        c.drawPath(upper, fill(0xFFEF4444.toInt())); c.drawPath(upper, strokePaint)
        // Lightning side swoosh
        val sw = Path().apply { moveTo(46f, 104f); lineTo(92f, 84f); lineTo(84f, 100f); lineTo(132f, 96f); lineTo(74f, 112f); close() }
        c.drawPath(sw, fill(0xFF22D3EE.toInt()))
        // Laces
        c.drawLine(82f, 64f, 98f, 64f, stroke(Color.WHITE, 4f))
        c.drawLine(88f, 76f, 104f, 76f, stroke(Color.WHITE, 4f))
    }

    private fun drawSupercar(c: Canvas) {
        // Matte black & neon cyan wedge hypercar
        c.drawRect(18f, 76f, 44f, 84f, fill(0xFF22D3EE.toInt()))
        val body = Path().apply {
            moveTo(20f, 120f); lineTo(24f, 92f); lineTo(68f, 72f); lineTo(116f, 72f)
            lineTo(166f, 98f); lineTo(166f, 120f); close()
        }
        c.drawPath(body, fill(0xFF0F172A.toInt())); c.drawPath(body, stroke(0xFF22D3EE.toInt(), 4f))
        val glass = Path().apply { moveTo(68f, 76f); lineTo(110f, 76f); lineTo(126f, 94f); lineTo(58f, 94f); close() }
        c.drawPath(glass, fill(0xFF38BDF8.toInt()))
        c.drawLine(30f, 108f, 158f, 108f, stroke(0xFF22D3EE.toInt(), 3.5f))
        drawWheel(c, 52f, 124f, 20f, 0xFF22D3EE.toInt())
        drawWheel(c, 134f, 124f, 20f, 0xFF22D3EE.toInt())
    }

    private fun drawJdmDrift(c: Canvas) {
        // Neon pink underglow!
        c.drawOval(RectF(26f, 128f, 154f, 148f), fill(0x88EC4899.toInt()))
        // Tall JDM wing
        c.drawLine(30f, 92f, 24f, 68f, stroke(0xFF0F172A.toInt(), 6f))
        c.drawRect(14f, 64f, 44f, 72f, fill(0xFFEC4899.toInt()))
        val body = Path().apply {
            moveTo(22f, 120f); lineTo(22f, 92f); lineTo(56f, 90f); lineTo(76f, 68f)
            lineTo(120f, 68f); lineTo(162f, 94f); lineTo(162f, 120f); close()
        }
        c.drawPath(body, fill(0xFF7E22CE.toInt())); c.drawPath(body, stroke(0xFFEC4899.toInt(), 4f))
        c.drawRect(74f, 74f, 118f, 90f, fill(0xFF38BDF8.toInt()))
        drawWheel(c, 52f, 124f, 19f, 0xFFEC4899.toInt())
        drawWheel(c, 132f, 124f, 19f, 0xFFEC4899.toInt())
    }

    private fun drawDirtBike(c: Canvas) {
        drawWheel(c, 44f, 126f, 24f, 0xFF22C55E.toInt())
        drawWheel(c, 138f, 126f, 24f, 0xFF22C55E.toInt())
        // High suspension & green motocross body
        c.drawLine(138f, 126f, 114f, 52f, stroke(0xFFE2E8F0.toInt(), 7f))
        c.drawLine(44f, 126f, 88f, 94f, stroke(0xFF94A3B8.toInt(), 7f))
        val body = Path().apply { moveTo(36f, 78f); lineTo(90f, 82f); lineTo(122f, 64f); lineTo(146f, 74f); lineTo(106f, 108f); lineTo(70f, 106f); close() }
        c.drawPath(body, fill(0xFF16A34A.toInt())); c.drawPath(body, strokePaint)
        c.drawLine(104f, 50f, 126f, 44f, stroke(0xFF0F172A.toInt(), 7f))
    }

    private fun drawCyberMoto(c: Canvas) {
        // Futuristic Tron lightcycle!
        c.drawCircle(46f, 120f, 26f, fill(0xFF0F172A.toInt()))
        c.drawCircle(46f, 120f, 26f, stroke(0xFF22D3EE.toInt(), 6f))
        c.drawCircle(136f, 120f, 26f, fill(0xFF0F172A.toInt()))
        c.drawCircle(136f, 120f, 26f, stroke(0xFF22D3EE.toInt(), 6f))
        val canopy = Path().apply { moveTo(30f, 104f); quadTo(88f, 46f, 154f, 98f); lineTo(142f, 120f); lineTo(38f, 120f); close() }
        c.drawPath(canopy, fill(0xFF0F172A.toInt())); c.drawPath(canopy, stroke(0xFF38BDF8.toInt(), 4.5f))
        val streak = Path().apply { moveTo(44f, 100f); quadTo(90f, 66f, 144f, 102f) }
        c.drawPath(streak, stroke(0xFF22D3EE.toInt(), 5f))
    }

    private fun drawDroneFpv(c: Canvas) {
        // X-frame arms
        c.drawLine(34f, 44f, 146f, 136f, stroke(0xFF1E293B.toInt(), 11f))
        c.drawLine(146f, 44f, 34f, 136f, stroke(0xFF1E293B.toInt(), 11f))
        // 4 glowing spinning rotor discs
        for ((rx, ry, col) in listOf(Triple(34f, 44f, 0xFF22D3EE.toInt()), Triple(146f, 44f, 0xFFEC4899.toInt()), Triple(34f, 136f, 0xFFEC4899.toInt()), Triple(146f, 136f, 0xFF22D3EE.toInt()))) {
            c.drawCircle(rx, ry, 24f, fill(0x4438BDF8))
            c.drawCircle(rx, ry, 24f, stroke(col, 4f))
            c.drawCircle(rx, ry, 6f, fill(Color.WHITE))
        }
        // Center FPV camera pod
        c.drawRoundRect(RectF(66f, 66f, 114f, 114f), 14f, 14f, fill(0xFF0F172A.toInt()))
        c.drawRoundRect(RectF(66f, 66f, 114f, 114f), 14f, 14f, stroke(0xFF38BDF8.toInt(), 3.5f))
        c.drawCircle(90f, 90f, 12f, fill(0xFF22D3EE.toInt()))
    }

    private fun drawStealthJet(c: Canvas) {
        // Angular matte-black B2 / F22 stealth jet
        val jet = Path().apply {
            moveTo(166f, 90f); lineTo(74f, 32f); lineTo(42f, 46f); lineTo(58f, 76f)
            lineTo(24f, 70f); lineTo(34f, 90f); lineTo(24f, 110f); lineTo(58f, 104f)
            lineTo(42f, 134f); lineTo(74f, 148f); close()
        }
        c.drawPath(jet, fill(0xFF1E293B.toInt()))
        c.drawPath(jet, stroke(0xFF94A3B8.toInt(), 4f))
        c.drawOval(RectF(96f, 80f, 134f, 100f), fill(0xFFF59E0B.toInt()))
    }

    private fun drawCyberWolf(c: Canvas) {
        // Sharp angular neon blue/purple cyber wolf head!
        val head = Path().apply {
            moveTo(46f, 30f); lineTo(70f, 60f); lineTo(110f, 60f); lineTo(134f, 30f)
            lineTo(144f, 94f); lineTo(118f, 136f); lineTo(90f, 154f); lineTo(62f, 136f); lineTo(36f, 94f); close()
        }
        c.drawPath(head, fill(0xFF0F172A.toInt()))
        c.drawPath(head, stroke(0xFF38BDF8.toInt(), 5f))
        // Glowing fierce eyes
        val eyeL = Path().apply { moveTo(56f, 84f); lineTo(80f, 94f); lineTo(60f, 98f); close() }
        val eyeR = Path().apply { moveTo(124f, 84f); lineTo(100f, 94f); lineTo(120f, 98f); close() }
        c.drawPath(eyeL, fill(0xFF22D3EE.toInt()))
        c.drawPath(eyeR, fill(0xFF22D3EE.toInt()))
        // Snout accent
        val snout = Path().apply { moveTo(78f, 122f); lineTo(102f, 122f); lineTo(90f, 136f); close() }
        c.drawPath(snout, fill(0xFFA855F7.toInt()))
    }

    private fun drawSamuraiMask(c: Canvas) {
        // Neo-Tokyo golden horns
        val hL = Path().apply { moveTo(66f, 52f); lineTo(34f, 18f); lineTo(54f, 62f); close() }
        val hR = Path().apply { moveTo(114f, 52f); lineTo(146f, 18f); lineTo(126f, 62f); close() }
        c.drawPath(hL, fill(0xFFFACC15.toInt())); c.drawPath(hL, strokePaint)
        c.drawPath(hR, fill(0xFFFACC15.toInt())); c.drawPath(hR, strokePaint)
        // Crimson Oni mask
        val face = Path().apply {
            moveTo(46f, 54f); lineTo(134f, 54f); lineTo(142f, 108f); lineTo(90f, 152f); lineTo(38f, 108f); close()
        }
        c.drawPath(face, fill(0xFFDC2626.toInt())); c.drawPath(face, stroke(0xFFFACC15.toInt(), 4.5f))
        // Fierce glowing yellow eyes
        c.drawLine(58f, 82f, 80f, 92f, stroke(0xFFFDE047.toInt(), 7f))
        c.drawLine(122f, 82f, 100f, 92f, stroke(0xFFFDE047.toInt(), 7f))
        // Fangs
        val fL = Path().apply { moveTo(64f, 124f); lineTo(72f, 104f); lineTo(78f, 124f); close() }
        val fR = Path().apply { moveTo(116f, 124f); lineTo(108f, 104f); lineTo(102f, 124f); close() }
        c.drawPath(fL, fill(Color.WHITE)); c.drawPath(fR, fill(Color.WHITE))
    }

    private fun drawMechaWing(c: Canvas) {
        // Glowing anime energy wings
        val wL = Path().apply { moveTo(68f, 86f); lineTo(14f, 34f); lineTo(24f, 92f); lineTo(58f, 112f); close() }
        val wR = Path().apply { moveTo(112f, 86f); lineTo(166f, 34f); lineTo(156f, 92f); lineTo(122f, 112f); close() }
        c.drawPath(wL, fill(0xFF22D3EE.toInt())); c.drawPath(wL, strokePaint)
        c.drawPath(wR, fill(0xFF22D3EE.toInt())); c.drawPath(wR, strokePaint)
        // Sleek white/crimson Gundam-style mech torso & V-fin head
        c.drawRoundRect(RectF(62f, 76f, 118f, 134f), 12f, 12f, fill(0xFFE2E8F0.toInt())); c.drawRoundRect(RectF(62f, 76f, 118f, 134f), 12f, 12f, strokePaint)
        c.drawRect(74f, 90f, 106f, 114f, fill(0xFF2563EB.toInt()))
        c.drawCircle(90f, 102f, 8f, fill(0xFFFACC15.toInt()))
        c.drawRoundRect(RectF(68f, 36f, 112f, 74f), 10f, 10f, fill(Color.WHITE)); c.drawRoundRect(RectF(68f, 36f, 112f, 74f), 10f, 10f, strokePaint)
        // Gold V-fin
        c.drawLine(90f, 44f, 58f, 24f, stroke(0xFFFACC15.toInt(), 6f))
        c.drawLine(90f, 44f, 122f, 24f, stroke(0xFFFACC15.toInt(), 6f))
        c.drawRect(76f, 52f, 104f, 60f, fill(0xFF22C55E.toInt()))
    }

    private fun drawLightningBolt(c: Canvas) {
        val bolt = Path().apply {
            moveTo(106f, 16f); lineTo(46f, 94f); lineTo(86f, 94f); lineTo(72f, 164f)
            lineTo(136f, 80f); lineTo(96f, 80f); close()
        }
        val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(90f, 16f, 90f, 164f, 0xFFFEF08A.toInt(), 0xFF22D3EE.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawPath(bolt, grad)
        c.drawPath(bolt, stroke(0xFF0F172A.toInt(), 5f))
    }

    private fun drawMusicEq(c: Canvas) {
        c.drawRoundRect(RectF(22f, 44f, 158f, 136f), 18f, 18f, fill(0xFF0F172A.toInt()))
        c.drawRoundRect(RectF(22f, 44f, 158f, 136f), 18f, 18f, stroke(0xFFA855F7.toInt(), 4.5f))
        val bars = listOf(42f to 62f, 62f to 36f, 82f to 72f, 102f to 44f, 122f to 66f, 138f to 52f)
        val cols = listOf(0xFF22D3EE.toInt(), 0xFF38BDF8.toInt(), 0xFFA855F7.toInt(), 0xFFEC4899.toInt(), 0xFFFACC15.toInt(), 0xFF22C55E.toInt())
        bars.forEachIndexed { idx, (bx, h) ->
            c.drawRoundRect(RectF(bx - 6f, 124f - h, bx + 6f, 124f), 4f, 4f, fill(cols[idx]))
        }
    }

    private fun drawGalaxyPortal(c: Canvas) {
        val cols = listOf(0xFFEC4899.toInt(), 0xFFA855F7.toInt(), 0xFF38BDF8.toInt(), 0xFF22D3EE.toInt())
        cols.forEachIndexed { idx, col ->
            val r = 64f - idx * 14f
            c.drawArc(RectF(90f - r, 90f - r, 90f + r, 90f + r), idx * 75f, 250f, false, stroke(col, 9f))
        }
        c.drawCircle(90f, 90f, 12f, fill(Color.WHITE))
    }

    private fun drawWheel(c: Canvas, cx: Float, cy: Float, r: Float, rimCol: Int = 0xFFFBBF24.toInt()) {
        c.drawCircle(cx, cy, r, fill(0xFF1E293B.toInt()))
        c.drawCircle(cx, cy, r, strokePaint)
        c.drawCircle(cx, cy, r * 0.52f, fill(rimCol))
        c.drawCircle(cx, cy, r * 0.22f, fill(0xFF0F172A.toInt()))
    }

    private fun drawCuteFace(c: Canvas, cx: Float, cy: Float, eyeSpacing: Float = 16f, eyeR: Float = 5f) {
        c.drawCircle(cx - eyeSpacing, cy, eyeR, fill(Color.WHITE))
        c.drawCircle(cx + eyeSpacing, cy, eyeR, fill(Color.WHITE))
        c.drawCircle(cx - eyeSpacing + 1f, cy, eyeR * 0.55f, fill(0xFF0F172A.toInt()))
        c.drawCircle(cx + eyeSpacing + 1f, cy, eyeR * 0.55f, fill(0xFF0F172A.toInt()))
        val smile = Path().apply {
            moveTo(cx - eyeSpacing * 0.7f, cy + eyeR * 1.6f)
            quadTo(cx, cy + eyeR * 3.1f, cx + eyeSpacing * 0.7f, cy + eyeR * 1.6f)
        }
        c.drawPath(smile, stroke(0xFF0F172A.toInt(), 3.2f))
    }

    private fun drawTrain(c: Canvas, bodyCol: Int, cabCol: Int, trimCol: Int, steam: Boolean) {
        if (steam) {
            c.drawCircle(128f, 34f, 15f, fill(0xEEFFFFFF.toInt()))
            c.drawCircle(148f, 24f, 12f, fill(0xCCFFFFFF.toInt()))
            c.drawCircle(116f, 48f, 10f, fill(Color.WHITE))
        }
        // Chimney
        c.drawRoundRect(RectF(112f, 52f, 136f, 90f), 5f, 5f, fill(0xFF1E293B.toInt()))
        c.drawRoundRect(RectF(112f, 52f, 136f, 90f), 5f, 5f, strokePaint)
        // Cab
        c.drawRoundRect(RectF(26f, 52f, 82f, 128f), 10f, 10f, fill(cabCol))
        c.drawRoundRect(RectF(26f, 52f, 82f, 128f), 10f, 10f, strokePaint)
        c.drawRoundRect(RectF(20f, 44f, 88f, 58f), 6f, 6f, fill(trimCol))
        c.drawRoundRect(RectF(20f, 44f, 88f, 58f), 6f, 6f, strokePaint)
        c.drawRoundRect(RectF(36f, 66f, 70f, 94f), 6f, 6f, fill(0xFFBAE6FD.toInt()))
        c.drawRoundRect(RectF(36f, 66f, 70f, 94f), 6f, 6f, strokePaint)
        // Boiler
        c.drawRoundRect(RectF(78f, 76f, 148f, 128f), 14f, 14f, fill(bodyCol))
        c.drawRoundRect(RectF(78f, 76f, 148f, 128f), 14f, 14f, strokePaint)
        // Gold stripe + dome
        c.drawRect(82f, 98f, 144f, 108f, fill(trimCol))
        c.drawCircle(98f, 76f, 11f, fill(trimCol))
        c.drawCircle(98f, 76f, 11f, strokePaint)
        // Cowcatcher
        val cow = Path().apply { moveTo(146f, 112f); lineTo(166f, 138f); lineTo(142f, 138f); close() }
        c.drawPath(cow, fill(trimCol))
        c.drawPath(cow, strokePaint)
        // Wheels
        drawWheel(c, 50f, 136f, 22f, trimCol)
        drawWheel(c, 98f, 138f, 18f, trimCol)
        drawWheel(c, 134f, 138f, 18f, trimCol)
        c.drawLine(50f, 136f, 134f, 138f, stroke(0xFFE2E8F0.toInt(), 5f))
    }

    private fun drawBulletTrain(c: Canvas) {
        val body = Path().apply {
            moveTo(20f, 74f); lineTo(116f, 74f); quadTo(166f, 82f, 166f, 118f)
            lineTo(20f, 118f); close()
        }
        c.drawPath(body, fill(Color.WHITE))
        c.drawPath(body, strokePaint)
        c.drawRect(22f, 102f, 158f, 112f, fill(0xFF2563EB.toInt()))
        // Sleek cockpit & windows
        c.drawRoundRect(RectF(32f, 82f, 58f, 96f), 4f, 4f, fill(0xFF38BDF8.toInt()))
        c.drawRoundRect(RectF(66f, 82f, 92f, 96f), 4f, 4f, fill(0xFF38BDF8.toInt()))
        c.drawRoundRect(RectF(100f, 82f, 134f, 96f), 6f, 6f, fill(0xFF0F172A.toInt()))
        drawWheel(c, 48f, 126f, 13f, 0xFF38BDF8.toInt())
        drawWheel(c, 126f, 126f, 13f, 0xFF38BDF8.toInt())
    }

    private fun drawCaboose(c: Canvas) {
        c.drawRoundRect(RectF(56f, 44f, 124f, 74f), 8f, 8f, fill(0xFFEF4444.toInt()))
        c.drawRoundRect(RectF(56f, 44f, 124f, 74f), 8f, 8f, strokePaint)
        c.drawRoundRect(RectF(30f, 70f, 150f, 128f), 10f, 10f, fill(0xFFDC2626.toInt()))
        c.drawRoundRect(RectF(30f, 70f, 150f, 128f), 10f, 10f, strokePaint)
        c.drawRect(34f, 112f, 146f, 122f, fill(0xFFFACC15.toInt()))
        c.drawRoundRect(RectF(44f, 82f, 72f, 104f), 4f, 4f, fill(0xFFFEF08A.toInt()))
        c.drawRoundRect(RectF(108f, 82f, 136f, 104f), 4f, 4f, fill(0xFFFEF08A.toInt()))
        drawWheel(c, 58f, 138f, 18f)
        drawWheel(c, 122f, 138f, 18f)
    }

    private fun drawMonsterTruck(c: Canvas, bodyCol: Int, accentCol: Int, flames: Boolean) {
        // Suspension struts
        c.drawLine(52f, 104f, 52f, 132f, stroke(0xFF94A3B8.toInt(), 9f))
        c.drawLine(128f, 104f, 128f, 132f, stroke(0xFF94A3B8.toInt(), 9f))
        // Truck cab & bed
        c.drawRoundRect(RectF(26f, 64f, 156f, 106f), 12f, 12f, fill(bodyCol))
        c.drawRoundRect(RectF(26f, 64f, 156f, 106f), 12f, 12f, strokePaint)
        val cab = Path().apply {
            moveTo(56f, 64f); lineTo(72f, 34f); lineTo(120f, 34f); lineTo(136f, 64f); close()
        }
        c.drawPath(cab, fill(bodyCol))
        c.drawPath(cab, strokePaint)
        // Windshield
        val win = Path().apply {
            moveTo(76f, 40f); lineTo(114f, 40f); lineTo(124f, 62f); lineTo(68f, 62f); close()
        }
        c.drawPath(win, fill(0xFFBAE6FD.toInt()))
        c.drawPath(win, strokePaint)
        if (flames) {
            val fl = Path().apply {
                moveTo(148f, 88f); lineTo(110f, 74f); lineTo(122f, 86f); lineTo(88f, 76f)
                lineTo(106f, 98f); lineTo(148f, 98f); close()
            }
            c.drawPath(fl, fill(accentCol))
        } else {
            c.drawRect(30f, 80f, 152f, 90f, fill(accentCol))
        }
        // Giant monster wheels!
        drawWheel(c, 50f, 132f, 32f, accentCol)
        drawWheel(c, 130f, 132f, 32f, accentCol)
    }

    private fun drawDumpTruck(c: Canvas) {
        // Dirt mound
        c.drawOval(RectF(26f, 44f, 108f, 88f), fill(0xFF92400E.toInt()))
        // Yellow tipper bed
        val bed = Path().apply { moveTo(20f, 64f); lineTo(112f, 64f); lineTo(104f, 114f); lineTo(28f, 114f); close() }
        c.drawPath(bed, fill(0xFFFACC15.toInt()))
        c.drawPath(bed, strokePaint)
        // Cab
        c.drawRoundRect(RectF(110f, 70f, 158f, 120f), 10f, 10f, fill(0xFFEAB308.toInt()))
        c.drawRoundRect(RectF(110f, 70f, 158f, 120f), 10f, 10f, strokePaint)
        c.drawRoundRect(RectF(122f, 78f, 150f, 98f), 4f, 4f, fill(0xFFBAE6FD.toInt()))
        c.drawRect(24f, 114f, 156f, 126f, fill(0xFF334155.toInt()))
        drawWheel(c, 52f, 134f, 22f, 0xFFFACC15.toInt())
        drawWheel(c, 132f, 134f, 22f, 0xFFFACC15.toInt())
    }

    private fun drawExcavator(c: Canvas) {
        // Boom arm & bucket
        c.drawLine(98f, 86f, 134f, 44f, stroke(0xFF0F172A.toInt(), 16f))
        c.drawLine(98f, 86f, 134f, 44f, stroke(0xFFFACC15.toInt(), 10f))
        c.drawLine(134f, 44f, 150f, 92f, stroke(0xFF0F172A.toInt(), 14f))
        c.drawLine(134f, 44f, 150f, 92f, stroke(0xFFFACC15.toInt(), 8f))
        val bucket = Path().apply { moveTo(142f, 88f); lineTo(166f, 96f); lineTo(158f, 122f); lineTo(134f, 114f); close() }
        c.drawPath(bucket, fill(0xFF475569.toInt()))
        c.drawPath(bucket, strokePaint)
        // Cab
        c.drawRoundRect(RectF(32f, 64f, 104f, 118f), 12f, 12f, fill(0xFFFACC15.toInt()))
        c.drawRoundRect(RectF(32f, 64f, 104f, 118f), 12f, 12f, strokePaint)
        c.drawRoundRect(RectF(62f, 74f, 96f, 100f), 6f, 6f, fill(0xFFBAE6FD.toInt()))
        // Treads
        c.drawRoundRect(RectF(26f, 118f, 114f, 148f), 15f, 15f, fill(0xFF1E293B.toInt()))
        c.drawRoundRect(RectF(26f, 118f, 114f, 148f), 15f, 15f, strokePaint)
        c.drawCircle(44f, 133f, 9f, fill(0xFFFACC15.toInt()))
        c.drawCircle(70f, 133f, 9f, fill(0xFFFACC15.toInt()))
        c.drawCircle(96f, 133f, 9f, fill(0xFFFACC15.toInt()))
    }

    private fun drawRaceCar(c: Canvas, bodyCol: Int, stripeCol: Int) {
        // Rear spoiler
        c.drawRect(22f, 74f, 40f, 96f, fill(bodyCol))
        c.drawRect(16f, 68f, 46f, 78f, fill(stripeCol))
        // Sleek body
        val body = Path().apply {
            moveTo(22f, 122f); lineTo(22f, 92f); lineTo(62f, 88f); lineTo(84f, 68f)
            lineTo(122f, 70f); lineTo(164f, 96f); lineTo(164f, 122f); close()
        }
        c.drawPath(body, fill(bodyCol))
        c.drawPath(body, strokePaint)
        c.drawRect(26f, 102f, 160f, 110f, fill(stripeCol))
        // Cockpit glass
        c.drawOval(RectF(72f, 72f, 120f, 94f), fill(0xFF38BDF8.toInt()))
        drawWheel(c, 52f, 126f, 20f, 0xFFE2E8F0.toInt())
        drawWheel(c, 132f, 126f, 20f, 0xFFE2E8F0.toInt())
    }

    private fun drawPoliceCar(c: Canvas) {
        // Flashing siren on roof
        c.drawRoundRect(RectF(74f, 54f, 90f, 66f), 4f, 4f, fill(0xFFEF4444.toInt()))
        c.drawRoundRect(RectF(90f, 54f, 106f, 66f), 4f, 4f, fill(0xFF3B82F6.toInt()))
        c.drawRoundRect(RectF(22f, 86f, 158f, 124f), 12f, 12f, fill(0xFF0F172A.toInt()))
        c.drawRoundRect(RectF(22f, 86f, 158f, 124f), 12f, 12f, strokePaint)
        c.drawRect(60f, 88f, 120f, 122f, fill(Color.WHITE))
        val roof = Path().apply { moveTo(48f, 86f); lineTo(66f, 64f); lineTo(114f, 64f); lineTo(134f, 86f); close() }
        c.drawPath(roof, fill(Color.WHITE))
        c.drawPath(roof, strokePaint)
        c.drawRect(68f, 70f, 112f, 84f, fill(0xFFBAE6FD.toInt()))
        // Star badge
        c.drawCircle(90f, 105f, 8f, fill(0xFFFBBF24.toInt()))
        drawWheel(c, 52f, 128f, 19f, 0xFFE2E8F0.toInt())
        drawWheel(c, 128f, 128f, 19f, 0xFFE2E8F0.toInt())
    }

    private fun drawFireTruck(c: Canvas) {
        // Beacon
        c.drawCircle(134f, 58f, 8f, fill(0xFF38BDF8.toInt()))
        // Main red body
        c.drawRoundRect(RectF(20f, 66f, 160f, 124f), 10f, 10f, fill(0xFFDC2626.toInt()))
        c.drawRoundRect(RectF(20f, 66f, 160f, 124f), 10f, 10f, strokePaint)
        c.drawRect(24f, 96f, 156f, 105f, fill(Color.WHITE))
        // Windshield
        c.drawRoundRect(RectF(122f, 74f, 152f, 94f), 4f, 4f, fill(0xFFBAE6FD.toInt()))
        // Silver ladder on top
        c.drawRect(24f, 52f, 118f, 64f, fill(0xFFE2E8F0.toInt()))
        c.drawRect(24f, 52f, 118f, 64f, strokePaint)
        for (lx in 34..110 step 14) {
            c.drawLine(lx.toFloat(), 52f, lx.toFloat(), 64f, stroke(0xFF475569.toInt(), 3f))
        }
        drawWheel(c, 50f, 130f, 20f, 0xFFE2E8F0.toInt())
        drawWheel(c, 130f, 130f, 20f, 0xFFE2E8F0.toInt())
    }

    private fun drawSchoolBus(c: Canvas) {
        c.drawRoundRect(RectF(18f, 62f, 162f, 124f), 12f, 12f, fill(0xFFFACC15.toInt()))
        c.drawRoundRect(RectF(18f, 62f, 162f, 124f), 12f, 12f, strokePaint)
        c.drawRect(22f, 98f, 158f, 106f, fill(0xFF0F172A.toInt()))
        for (wx in 28..134 step 26) {
            c.drawRoundRect(RectF(wx.toFloat(), 72f, wx + 20f, 92f), 4f, 4f, fill(0xFFBAE6FD.toInt()))
        }
        drawWheel(c, 50f, 130f, 19f, 0xFFFACC15.toInt())
        drawWheel(c, 130f, 130f, 19f, 0xFFFACC15.toInt())
    }

    private fun drawBiplane(c: Canvas) {
        // Tail & body
        c.drawOval(RectF(30f, 76f, 146f, 112f), fill(0xFFEF4444.toInt()))
        c.drawOval(RectF(30f, 76f, 146f, 112f), strokePaint)
        // Top & bottom wings
        c.drawRoundRect(RectF(56f, 52f, 126f, 68f), 8f, 8f, fill(0xFFFACC15.toInt()))
        c.drawRoundRect(RectF(56f, 52f, 126f, 68f), 8f, 8f, strokePaint)
        c.drawRoundRect(RectF(62f, 104f, 122f, 118f), 7f, 7f, fill(0xFFFACC15.toInt()))
        c.drawRoundRect(RectF(62f, 104f, 122f, 118f), 7f, 7f, strokePaint)
        c.drawLine(76f, 68f, 76f, 104f, stroke(0xFF0F172A.toInt(), 4f))
        c.drawLine(108f, 68f, 108f, 104f, stroke(0xFF0F172A.toInt(), 4f))
        // Propeller
        c.drawOval(RectF(144f, 62f, 158f, 126f), fill(0xCCBAE6FD.toInt()))
        c.drawCircle(148f, 94f, 8f, fill(0xFFFACC15.toInt()))
        drawWheel(c, 106f, 130f, 10f)
    }

    private fun drawJetFighter(c: Canvas) {
        // Orange flame exhaust
        val flame = Path().apply { moveTo(38f, 86f); lineTo(10f, 96f); lineTo(38f, 106f); close() }
        c.drawPath(flame, fill(0xFFF97316.toInt()))
        // Wings
        val wing = Path().apply { moveTo(66f, 94f); lineTo(42f, 44f); lineTo(86f, 44f); lineTo(116f, 94f); close() }
        val wing2 = Path().apply { moveTo(66f, 98f); lineTo(42f, 146f); lineTo(86f, 146f); lineTo(116f, 98f); close() }
        c.drawPath(wing, fill(0xFF2563EB.toInt()))
        c.drawPath(wing, strokePaint)
        c.drawPath(wing2, fill(0xFF2563EB.toInt()))
        c.drawPath(wing2, strokePaint)
        // Fuselage
        val body = Path().apply {
            moveTo(34f, 82f); lineTo(126f, 80f); lineTo(168f, 96f); lineTo(126f, 112f); lineTo(34f, 110f); close()
        }
        c.drawPath(body, fill(0xFFE2E8F0.toInt()))
        c.drawPath(body, strokePaint)
        c.drawOval(RectF(104f, 84f, 138f, 102f), fill(0xFF38BDF8.toInt()))
    }

    private fun drawHelicopter(c: Canvas) {
        // Top rotor blades
        c.drawLine(36f, 46f, 154f, 46f, stroke(0xFF0F172A.toInt(), 8f))
        c.drawLine(95f, 46f, 95f, 68f, stroke(0xFF475569.toInt(), 6f))
        // Tail boom
        c.drawLine(62f, 96f, 22f, 88f, stroke(0xFF0F172A.toInt(), 12f))
        c.drawLine(62f, 96f, 22f, 88f, stroke(0xFF14B8A6.toInt(), 7f))
        c.drawCircle(20f, 86f, 12f, stroke(0xFF0F172A.toInt(), 4f))
        // Bubble cabin
        c.drawOval(RectF(56f, 66f, 152f, 122f), fill(0xFF14B8A6.toInt()))
        c.drawOval(RectF(56f, 66f, 152f, 122f), strokePaint)
        c.drawArc(RectF(88f, 72f, 146f, 112f), -80f, 120f, true, fill(0xFFBAE6FD.toInt()))
        // Landing skids
        c.drawLine(66f, 138f, 144f, 138f, stroke(0xFF0F172A.toInt(), 7f))
        c.drawLine(82f, 122f, 82f, 138f, stroke(0xFF0F172A.toInt(), 5f))
        c.drawLine(126f, 122f, 126f, 138f, stroke(0xFF0F172A.toInt(), 5f))
    }

    private fun drawSpaceRocket(c: Canvas) {
        // Exhaust flame
        val fl = Path().apply { moveTo(72f, 134f); lineTo(90f, 172f); lineTo(108f, 134f); close() }
        c.drawPath(fl, fill(0xFFF97316.toInt()))
        val flIn = Path().apply { moveTo(80f, 134f); lineTo(90f, 158f); lineTo(100f, 134f); close() }
        c.drawPath(flIn, fill(0xFFFDE047.toInt()))
        // Red fins
        val finL = Path().apply { moveTo(62f, 100f); lineTo(38f, 136f); lineTo(66f, 132f); close() }
        val finR = Path().apply { moveTo(118f, 100f); lineTo(142f, 136f); lineTo(114f, 132f); close() }
        c.drawPath(finL, fill(0xFFEF4444.toInt())); c.drawPath(finL, strokePaint)
        c.drawPath(finR, fill(0xFFEF4444.toInt())); c.drawPath(finR, strokePaint)
        // White rocket body
        val body = Path().apply {
            moveTo(90f, 16f); quadTo(126f, 52f, 118f, 134f); lineTo(62f, 134f); quadTo(54f, 52f, 90f, 16f); close()
        }
        c.drawPath(body, fill(Color.WHITE))
        c.drawPath(body, strokePaint)
        // Red nose cone
        val nose = Path().apply { moveTo(90f, 16f); quadTo(108f, 34f, 112f, 52f); lineTo(68f, 52f); quadTo(72f, 34f, 90f, 16f); close() }
        c.drawPath(nose, fill(0xFFEF4444.toInt())); c.drawPath(nose, strokePaint)
        // Porthole
        c.drawCircle(90f, 82f, 17f, fill(0xFF38BDF8.toInt()))
        c.drawCircle(90f, 82f, 17f, strokePaint)
    }

    private fun drawHotAirBalloon(c: Canvas) {
        c.drawLine(72f, 118f, 76f, 142f, stroke(0xFF78350F.toInt(), 3f))
        c.drawLine(108f, 118f, 104f, 142f, stroke(0xFF78350F.toInt(), 3f))
        c.drawRoundRect(RectF(72f, 140f, 108f, 162f), 5f, 5f, fill(0xFFB45309.toInt()))
        c.drawRoundRect(RectF(72f, 140f, 108f, 162f), 5f, 5f, strokePaint)
        c.drawOval(RectF(42f, 18f, 138f, 122f), fill(0xFFEC4899.toInt()))
        c.drawOval(RectF(58f, 18f, 122f, 122f), fill(0xFFFACC15.toInt()))
        c.drawOval(RectF(74f, 18f, 106f, 122f), fill(0xFF38BDF8.toInt()))
        c.drawOval(RectF(42f, 18f, 138f, 122f), strokePaint)
    }

    private fun drawCartoonRobot(c: Canvas, mainCol: Int, glowCol: Int, jetpack: Boolean) {
        if (jetpack) {
            val flL = Path().apply { moveTo(54f, 140f); lineTo(62f, 168f); lineTo(72f, 140f); close() }
            val flR = Path().apply { moveTo(108f, 140f); lineTo(118f, 168f); lineTo(126f, 140f); close() }
            c.drawPath(flL, fill(0xFFF97316.toInt()))
            c.drawPath(flR, fill(0xFFF97316.toInt()))
        }
        // Antenna
        c.drawLine(90f, 20f, 90f, 38f, stroke(0xFF0F172A.toInt(), 5f))
        c.drawCircle(90f, 18f, 8f, fill(glowCol)); c.drawCircle(90f, 18f, 8f, strokePaint)
        // Waving arms
        c.drawLine(52f, 98f, 24f, 70f, stroke(0xFF0F172A.toInt(), 14f))
        c.drawLine(52f, 98f, 24f, 70f, stroke(mainCol, 8f))
        c.drawLine(128f, 98f, 156f, 70f, stroke(0xFF0F172A.toInt(), 14f))
        c.drawLine(128f, 98f, 156f, 70f, stroke(mainCol, 8f))
        // Legs
        c.drawRoundRect(RectF(62f, 132f, 82f, 160f), 6f, 6f, fill(mainCol)); c.drawRoundRect(RectF(62f, 132f, 82f, 160f), 6f, 6f, strokePaint)
        c.drawRoundRect(RectF(98f, 132f, 118f, 160f), 6f, 6f, fill(mainCol)); c.drawRoundRect(RectF(98f, 132f, 118f, 160f), 6f, 6f, strokePaint)
        // Torso
        c.drawRoundRect(RectF(50f, 84f, 130f, 138f), 14f, 14f, fill(mainCol))
        c.drawRoundRect(RectF(50f, 84f, 130f, 138f), 14f, 14f, strokePaint)
        c.drawCircle(90f, 110f, 14f, fill(glowCol)); c.drawCircle(90f, 110f, 14f, strokePaint)
        // Head
        c.drawRoundRect(RectF(52f, 34f, 128f, 82f), 16f, 16f, fill(mainCol))
        c.drawRoundRect(RectF(52f, 34f, 128f, 82f), 16f, 16f, strokePaint)
        c.drawRoundRect(RectF(62f, 44f, 118f, 70f), 10f, 10f, fill(0xFF0F172A.toInt()))
        c.drawCircle(76f, 57f, 7f, fill(glowCol))
        c.drawCircle(104f, 57f, 7f, fill(glowCol))
    }

    private fun drawTRex(c: Canvas) {
        val bodyCol = 0xFF22C55E.toInt()
        // Tail
        val tail = Path().apply { moveTo(66f, 124f); lineTo(18f, 110f); lineTo(58f, 140f); close() }
        c.drawPath(tail, fill(bodyCol)); c.drawPath(tail, strokePaint)
        // Body
        c.drawOval(RectF(50f, 78f, 122f, 148f), fill(bodyCol))
        c.drawOval(RectF(50f, 78f, 122f, 148f), strokePaint)
        c.drawOval(RectF(74f, 94f, 116f, 140f), fill(0xFFFEF08A.toInt()))
        // Big head
        c.drawRoundRect(RectF(72f, 28f, 154f, 84f), 18f, 18f, fill(bodyCol))
        c.drawRoundRect(RectF(72f, 28f, 154f, 84f), 18f, 18f, strokePaint)
        // Happy eye & teeth smile
        c.drawCircle(114f, 48f, 8f, fill(Color.WHITE))
        c.drawCircle(116f, 48f, 4.5f, fill(0xFF0F172A.toInt()))
        c.drawLine(108f, 70f, 150f, 68f, stroke(0xFF0F172A.toInt(), 4f))
        // Legs
        c.drawRoundRect(RectF(62f, 136f, 84f, 162f), 6f, 6f, fill(bodyCol)); c.drawRoundRect(RectF(62f, 136f, 84f, 162f), 6f, 6f, strokePaint)
        c.drawRoundRect(RectF(94f, 136f, 116f, 162f), 6f, 6f, fill(bodyCol)); c.drawRoundRect(RectF(94f, 136f, 116f, 162f), 6f, 6f, strokePaint)
    }

    private fun drawBrontosaurus(c: Canvas) {
        val col = 0xFF38BDF8.toInt()
        val neck = Path().apply {
            moveTo(96f, 108f); quadTo(116f, 42f, 134f, 34f); lineTo(154f, 44f)
            quadTo(126f, 72f, 118f, 118f); close()
        }
        c.drawPath(neck, fill(col)); c.drawPath(neck, strokePaint)
        c.drawOval(RectF(36f, 92f, 126f, 142f), fill(col)); c.drawOval(RectF(36f, 92f, 126f, 142f), strokePaint)
        c.drawOval(RectF(122f, 24f, 160f, 52f), fill(col)); c.drawOval(RectF(122f, 24f, 160f, 52f), strokePaint)
        c.drawCircle(142f, 36f, 4.5f, fill(0xFF0F172A.toInt()))
        c.drawRoundRect(RectF(48f, 132f, 68f, 160f), 6f, 6f, fill(col)); c.drawRoundRect(RectF(48f, 132f, 68f, 160f), 6f, 6f, strokePaint)
        c.drawRoundRect(RectF(94f, 132f, 114f, 160f), 6f, 6f, fill(col)); c.drawRoundRect(RectF(94f, 132f, 114f, 160f), 6f, 6f, strokePaint)
    }

    private fun drawTriceratops(c: Canvas) {
        val col = 0xFFF97316.toInt()
        c.drawOval(RectF(32f, 84f, 124f, 138f), fill(col)); c.drawOval(RectF(32f, 84f, 124f, 138f), strokePaint)
        c.drawCircle(116f, 82f, 32f, fill(0xFFFB923C.toInt())); c.drawCircle(116f, 82f, 32f, strokePaint)
        c.drawOval(RectF(108f, 70f, 160f, 112f), fill(col)); c.drawOval(RectF(108f, 70f, 160f, 112f), strokePaint)
        // Horns
        c.drawLine(128f, 72f, 152f, 48f, stroke(0xFFFEF08A.toInt(), 7f))
        c.drawLine(148f, 84f, 164f, 74f, stroke(0xFFFEF08A.toInt(), 6f))
        c.drawCircle(132f, 86f, 5f, fill(0xFF0F172A.toInt()))
        c.drawRoundRect(RectF(46f, 128f, 66f, 156f), 6f, 6f, fill(col)); c.drawRoundRect(RectF(46f, 128f, 66f, 156f), 6f, 6f, strokePaint)
        c.drawRoundRect(RectF(92f, 128f, 112f, 156f), 6f, 6f, fill(col)); c.drawRoundRect(RectF(92f, 128f, 112f, 156f), 6f, 6f, strokePaint)
    }

    private fun drawPterodactyl(c: Canvas) {
        val col = 0xFFA855F7.toInt()
        val wings = Path().apply {
            moveTo(90f, 84f); lineTo(18f, 50f); lineTo(42f, 102f); lineTo(90f, 106f)
            lineTo(138f, 102f); lineTo(162f, 50f); close()
        }
        c.drawPath(wings, fill(col)); c.drawPath(wings, strokePaint)
        c.drawOval(RectF(72f, 66f, 108f, 124f), fill(0xFFC084FC.toInt())); c.drawOval(RectF(72f, 66f, 108f, 124f), strokePaint)
        val beak = Path().apply { moveTo(82f, 66f); lineTo(90f, 34f); lineTo(98f, 66f); close() }
        c.drawPath(beak, fill(0xFFFACC15.toInt())); c.drawPath(beak, strokePaint)
        drawCuteFace(c, 90f, 84f, 8f, 4f)
    }

    private fun drawPuppy(c: Canvas) {
        val fur = 0xFFD97706.toInt()
        // Floppy ears
        c.drawOval(RectF(26f, 52f, 62f, 124f), fill(0xFF92400E.toInt())); c.drawOval(RectF(26f, 52f, 62f, 124f), strokePaint)
        c.drawOval(RectF(118f, 52f, 154f, 124f), fill(0xFF92400E.toInt())); c.drawOval(RectF(118f, 52f, 154f, 124f), strokePaint)
        // Head
        c.drawCircle(90f, 90f, 48f, fill(fur)); c.drawCircle(90f, 90f, 48f, strokePaint)
        c.drawOval(RectF(66f, 92f, 114f, 128f), fill(0xFFFEF3C7.toInt()))
        c.drawOval(RectF(80f, 92f, 100f, 106f), fill(0xFF0F172A.toInt()))
        // Cute pink tongue
        c.drawOval(RectF(82f, 114f, 98f, 134f), fill(0xFFFB7185.toInt()))
        drawCuteFace(c, 90f, 78f, 18f, 7f)
    }

    private fun drawKitty(c: Canvas) {
        val fur = 0xFFFB923C.toInt()
        val earL = Path().apply { moveTo(46f, 72f); lineTo(42f, 28f); lineTo(80f, 52f); close() }
        val earR = Path().apply { moveTo(134f, 72f); lineTo(138f, 28f); lineTo(100f, 52f); close() }
        c.drawPath(earL, fill(fur)); c.drawPath(earL, strokePaint)
        c.drawPath(earR, fill(fur)); c.drawPath(earR, strokePaint)
        c.drawCircle(90f, 96f, 46f, fill(fur)); c.drawCircle(90f, 96f, 46f, strokePaint)
        drawCuteFace(c, 90f, 88f, 18f, 6.5f)
        c.drawCircle(90f, 100f, 5f, fill(0xFFFB7185.toInt()))
        // Whiskers
        c.drawLine(30f, 94f, 58f, 98f, stroke(0xFF0F172A.toInt(), 3f))
        c.drawLine(32f, 108f, 58f, 104f, stroke(0xFF0F172A.toInt(), 3f))
        c.drawLine(150f, 94f, 122f, 98f, stroke(0xFF0F172A.toInt(), 3f))
        c.drawLine(148f, 108f, 122f, 104f, stroke(0xFF0F172A.toInt(), 3f))
    }

    private fun drawButterfly(c: Canvas) {
        c.drawOval(RectF(22f, 36f, 88f, 96f), fill(0xFFEC4899.toInt())); c.drawOval(RectF(22f, 36f, 88f, 96f), strokePaint)
        c.drawOval(RectF(92f, 36f, 158f, 96f), fill(0xFFEC4899.toInt())); c.drawOval(RectF(92f, 36f, 158f, 96f), strokePaint)
        c.drawOval(RectF(36f, 92f, 88f, 144f), fill(0xFFA855F7.toInt())); c.drawOval(RectF(36f, 92f, 88f, 144f), strokePaint)
        c.drawOval(RectF(92f, 92f, 144f, 144f), fill(0xFFA855F7.toInt())); c.drawOval(RectF(92f, 92f, 144f, 144f), strokePaint)
        c.drawCircle(54f, 66f, 11f, fill(0xFFFDE047.toInt()))
        c.drawCircle(126f, 66f, 11f, fill(0xFFFDE047.toInt()))
        c.drawRoundRect(RectF(82f, 44f, 98f, 136f), 8f, 8f, fill(0xFF1E293B.toInt()))
    }

    private fun drawShark(c: Canvas) {
        val fin = Path().apply { moveTo(74f, 68f); lineTo(92f, 26f); lineTo(110f, 68f); close() }
        c.drawPath(fin, fill(0xFF3B82F6.toInt())); c.drawPath(fin, strokePaint)
        val tail = Path().apply { moveTo(42f, 94f); lineTo(14f, 64f); lineTo(24f, 94f); lineTo(14f, 124f); close() }
        c.drawPath(tail, fill(0xFF3B82F6.toInt())); c.drawPath(tail, strokePaint)
        c.drawOval(RectF(34f, 62f, 162f, 126f), fill(0xFF3B82F6.toInt()))
        c.drawArc(RectF(42f, 82f, 158f, 124f), 0f, 180f, true, fill(Color.WHITE))
        c.drawOval(RectF(34f, 62f, 162f, 126f), strokePaint)
        c.drawCircle(130f, 82f, 6f, fill(0xFF0F172A.toInt()))
    }

    private fun drawDolphin(c: Canvas) {
        val col = 0xFF0EA5E9.toInt()
        c.drawOval(RectF(30f, 58f, 154f, 124f), fill(col)); c.drawOval(RectF(30f, 58f, 154f, 124f), strokePaint)
        c.drawOval(RectF(132f, 82f, 168f, 102f), fill(col)); c.drawOval(RectF(132f, 82f, 168f, 102f), strokePaint)
        val fin = Path().apply { moveTo(78f, 62f); lineTo(68f, 34f); lineTo(100f, 62f); close() }
        c.drawPath(fin, fill(col)); c.drawPath(fin, strokePaint)
        c.drawCircle(124f, 82f, 5.5f, fill(0xFF0F172A.toInt()))
    }

    private fun drawFrog(c: Canvas) {
        val g = 0xFF22C55E.toInt()
        c.drawCircle(60f, 52f, 22f, fill(g)); c.drawCircle(60f, 52f, 22f, strokePaint)
        c.drawCircle(120f, 52f, 22f, fill(g)); c.drawCircle(120f, 52f, 22f, strokePaint)
        c.drawOval(RectF(34f, 56f, 146f, 144f), fill(g)); c.drawOval(RectF(34f, 56f, 146f, 144f), strokePaint)
        c.drawOval(RectF(56f, 96f, 124f, 136f), fill(0xFFBBF7D0.toInt()))
        c.drawCircle(60f, 52f, 11f, fill(Color.WHITE)); c.drawCircle(62f, 52f, 6f, fill(0xFF0F172A.toInt()))
        c.drawCircle(120f, 52f, 11f, fill(Color.WHITE)); c.drawCircle(122f, 52f, 6f, fill(0xFF0F172A.toInt()))
        val smile = Path().apply { moveTo(60f, 88f); quadTo(90f, 114f, 120f, 88f) }
        c.drawPath(smile, stroke(0xFF0F172A.toInt(), 4f))
    }

    private fun drawSmilingSun(c: Canvas) {
        for (i in 0 until 12) {
            val a = i * 30.0 * PI / 180.0
            val x1 = (90 + cos(a) * 52).toFloat()
            val y1 = (90 + sin(a) * 52).toFloat()
            val x2 = (90 + cos(a) * 76).toFloat()
            val y2 = (90 + sin(a) * 76).toFloat()
            c.drawLine(x1, y1, x2, y2, stroke(0xFFF59E0B.toInt(), 10f))
        }
        c.drawCircle(90f, 90f, 46f, fill(0xFFFDE047.toInt()))
        c.drawCircle(90f, 90f, 46f, strokePaint)
        drawCuteFace(c, 90f, 84f, 15f, 6f)
    }

    private fun drawRingedPlanet(c: Canvas) {
        c.drawCircle(90f, 90f, 42f, fill(0xFFF59E0B.toInt()))
        c.drawCircle(90f, 90f, 42f, strokePaint)
        c.save()
        c.rotate(-22f, 90f, 90f)
        c.drawOval(RectF(16f, 70f, 164f, 110f), stroke(0xFF38BDF8.toInt(), 12f))
        c.drawOval(RectF(16f, 70f, 164f, 110f), stroke(0xFFFEF08A.toInt(), 5f))
        c.restore()
    }

    private fun drawAstronaut(c: Canvas) {
        // Legs & body
        c.drawRoundRect(RectF(62f, 126f, 84f, 158f), 8f, 8f, fill(Color.WHITE)); c.drawRoundRect(RectF(62f, 126f, 84f, 158f), 8f, 8f, strokePaint)
        c.drawRoundRect(RectF(96f, 126f, 118f, 158f), 8f, 8f, fill(Color.WHITE)); c.drawRoundRect(RectF(96f, 126f, 118f, 158f), 8f, 8f, strokePaint)
        c.drawRoundRect(RectF(54f, 82f, 126f, 132f), 14f, 14f, fill(Color.WHITE)); c.drawRoundRect(RectF(54f, 82f, 126f, 132f), 14f, 14f, strokePaint)
        c.drawRect(72f, 96f, 108f, 114f, fill(0xFF38BDF8.toInt()))
        // Helmet + gold visor
        c.drawCircle(90f, 56f, 32f, fill(Color.WHITE)); c.drawCircle(90f, 56f, 32f, strokePaint)
        c.drawOval(RectF(66f, 38f, 114f, 74f), fill(0xFFF59E0B.toInt()))
        c.drawOval(RectF(72f, 44f, 88f, 54f), fill(0xAAFFFFFF.toInt()))
    }

    private fun drawRainbowSticker(c: Canvas) {
        val cols = listOf(0xFFEF4444.toInt(), 0xFFF97316.toInt(), 0xFFFACC15.toInt(), 0xFF22C55E.toInt(), 0xFF3B82F6.toInt(), 0xFFA855F7.toInt())
        cols.forEachIndexed { idx, col ->
            val r = 68f - idx * 8f
            c.drawArc(RectF(90f - r, 118f - r, 90f + r, 118f + r), 180f, 180f, false, stroke(col, 9f))
        }
        drawCloud(c, 38f, 120f, 18f)
        drawCloud(c, 142f, 120f, 18f)
    }

    private fun drawUnicorn(c: Canvas) {
        // Golden horn
        val horn = Path().apply { moveTo(106f, 44f); lineTo(140f, 14f); lineTo(122f, 56f); close() }
        c.drawPath(horn, fill(0xFFFACC15.toInt())); c.drawPath(horn, strokePaint)
        // Pink mane
        c.drawCircle(64f, 58f, 22f, fill(0xFFEC4899.toInt()))
        c.drawCircle(54f, 86f, 20f, fill(0xFFA855F7.toInt()))
        // White unicorn head
        c.drawOval(RectF(56f, 44f, 144f, 124f), fill(Color.WHITE)); c.drawOval(RectF(56f, 44f, 144f, 124f), strokePaint)
        c.drawCircle(104f, 76f, 6.5f, fill(0xFF0F172A.toInt()))
        c.drawCircle(128f, 94f, 5f, fill(0xFFFB7185.toInt()))
    }

    private fun drawBabyDragon(c: Canvas) {
        val g = 0xFF10B981.toInt()
        val wing = Path().apply { moveTo(66f, 84f); lineTo(24f, 44f); lineTo(42f, 96f); close() }
        c.drawPath(wing, fill(0xFFFACC15.toInt())); c.drawPath(wing, strokePaint)
        c.drawOval(RectF(52f, 82f, 118f, 144f), fill(g)); c.drawOval(RectF(52f, 82f, 118f, 144f), strokePaint)
        c.drawCircle(104f, 62f, 28f, fill(g)); c.drawCircle(104f, 62f, 28f, strokePaint)
        // Cute fire puff!
        c.drawCircle(146f, 62f, 12f, fill(0xFFF97316.toInt()))
        c.drawCircle(156f, 62f, 7f, fill(0xFFFDE047.toInt()))
        c.drawCircle(112f, 56f, 5.5f, fill(0xFF0F172A.toInt()))
    }

    private fun drawPirateShip(c: Canvas) {
        // Mast & sail
        c.drawLine(90f, 24f, 90f, 110f, stroke(0xFF78350F.toInt(), 7f))
        val sail = Path().apply { moveTo(94f, 32f); quadTo(146f, 64f, 94f, 100f); close() }
        c.drawPath(sail, fill(Color.WHITE)); c.drawPath(sail, strokePaint)
        c.drawRect(98f, 58f, 122f, 68f, fill(0xFFEF4444.toInt()))
        // Flag
        val flag = Path().apply { moveTo(90f, 24f); lineTo(62f, 32f); lineTo(90f, 40f); close() }
        c.drawPath(flag, fill(0xFF0F172A.toInt()))
        // Wooden hull
        val hull = Path().apply { moveTo(24f, 106f); lineTo(156f, 106f); lineTo(136f, 146f); lineTo(44f, 146f); close() }
        c.drawPath(hull, fill(0xFF92400E.toInt())); c.drawPath(hull, strokePaint)
    }

    private fun drawSoccerBall(c: Canvas) {
        c.drawCircle(90f, 90f, 58f, fill(Color.WHITE))
        c.drawCircle(90f, 90f, 58f, strokePaint)
        c.drawCircle(90f, 90f, 17f, fill(0xFF0F172A.toInt()))
        for (i in 0 until 5) {
            val a = (i * 72.0 - 90.0) * PI / 180.0
            val px = (90 + cos(a) * 44).toFloat()
            val py = (90 + sin(a) * 44).toFloat()
            c.drawLine(90f, 90f, px, py, stroke(0xFF0F172A.toInt(), 3.5f))
            c.drawCircle(px, py, 11f, fill(0xFF0F172A.toInt()))
        }
    }

    // ==================== LIVE COMPOSITING & PNG ASSET EXPORT ====================

    fun drawLiveWatchFace(
        canvas: Canvas,
        spec: KidsWatchFaceSpec,
        backdropBmp: Bitmap?,
        dialBmp: Bitmap?,
        hour: Int,
        minute: Int,
        secondFloat: Float,
        selectedStickerUid: Long? = null,
        selectedName: Boolean = false,
        plasmaAmbientBmp: Bitmap? = null,
        touchBoltX: Float? = null,
        touchBoltY: Float? = null,
        touchBoltIntensity: Float = 0f,
        nowMs: Long = 0L
    ) {
        val clip = Path().apply { addCircle(225f, 225f, 225f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawColor(Color.BLACK)

        if (backdropBmp != null && !backdropBmp.isRecycled) {
            canvas.drawBitmap(backdropBmp, 0f, 0f, null)
        } else {
            drawBackdrop(canvas, spec, null)
        }

        val secMs = secondFloat * 1000f

        // Dual-rotating live electric plasma tendrils matching WFF v2 on Watch8!
        if (spec.backdrop.isPlasma && plasmaAmbientBmp != null && !plasmaAmbientBmp.isRecycled) {
            val sc = 0.96f + abs(sin((secMs * 0.00314f).toDouble())).toFloat() * 0.08f
            val p1 = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 235 }
            canvas.save()
            canvas.rotate(secMs * 0.012f, 225f, 225f)
            canvas.scale(sc, sc, 225f, 225f)
            canvas.drawBitmap(plasmaAmbientBmp, 0f, 0f, p1)
            canvas.restore()

            val p2 = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 185 }
            canvas.save()
            canvas.rotate(180f - secMs * 0.018f, 225f, 225f)
            canvas.drawBitmap(plasmaAmbientBmp, 0f, 0f, p2)
            canvas.restore()
        }

        if ((spec.clockStyle != KidsClockStyle.BIG_DIGITAL || spec.stickManHeroEnabled) && dialBmp != null && !dialBmp.isRecycled) {
            canvas.drawBitmap(dialBmp, 0f, 0f, null)
        }

        // Draw animated stickers!
        spec.stickers.take(KidsWatchFaceSpec.MAX_STICKERS).forEachIndexed { idx, st ->
            val bmp = getStickerBitmap(st.kind, st.flipped)
            val sz = st.size.px.toFloat()
            val cx = 450f * st.xRatio.coerceIn(0.12f, 0.88f)
            val cy = 450f * st.yRatio.coerceIn(0.12f, 0.88f)
            val baseX = (cx - sz / 2f).coerceIn(4f, 450f - sz - 4f)
            val baseY = (cy - sz / 2f).coerceIn(4f, 450f - sz - 4f)
            val phase = idx * 1.15f

            canvas.save()
            when (st.motion) {
                KidsStickerMotion.ORBIT_RIM -> {
                    val startAngle = ((idx * 60) % 360).toFloat()
                    canvas.rotate(startAngle + secMs * 0.006f, 225f, 225f)
                    val ox = (225f - sz / 2f).coerceIn(4f, 450f - sz - 4f)
                    val oy = 24f
                    canvas.drawBitmap(bmp, null, RectF(ox, oy, ox + sz, oy + sz), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    if (st.uid == selectedStickerUid) {
                        drawSelectionHalo(canvas, RectF(ox - 5f, oy - 5f, ox + sz + 5f, oy + sz + 5f))
                    }
                }
                KidsStickerMotion.BOUNCE -> {
                    val dy = -abs(sin((secMs * 0.006283f + phase).toDouble())).toFloat() * 16f
                    val r = RectF(baseX, baseY + dy, baseX + sz, baseY + dy + sz)
                    canvas.drawBitmap(bmp, null, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    if (st.uid == selectedStickerUid) drawSelectionHalo(canvas, r)
                }
                KidsStickerMotion.WIGGLE -> {
                    val ang = sin((secMs * 0.012566f + phase).toDouble()).toFloat() * 14f
                    val r = RectF(baseX, baseY, baseX + sz, baseY + sz)
                    canvas.rotate(ang, r.centerX(), r.centerY())
                    canvas.drawBitmap(bmp, null, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    if (st.uid == selectedStickerUid) drawSelectionHalo(canvas, r)
                }
                KidsStickerMotion.ZOOM_ACROSS -> {
                    val travel = minOf(baseX - 16f, 450f - (baseX + sz) - 16f).coerceIn(28f, 110f)
                    val dx = sin((secMs * 0.002094f + phase).toDouble()).toFloat() * travel
                    val dy = -abs(sin((secMs * 0.012566f + phase).toDouble())).toFloat() * 5f
                    val r = RectF(baseX + dx, baseY + dy, baseX + dx + sz, baseY + dy + sz)
                    canvas.drawBitmap(bmp, null, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    if (st.uid == selectedStickerUid) drawSelectionHalo(canvas, r)
                }
                KidsStickerMotion.SPIN -> {
                    val r = RectF(baseX, baseY, baseX + sz, baseY + sz)
                    canvas.rotate(secMs * 0.036f, r.centerX(), r.centerY())
                    canvas.drawBitmap(bmp, null, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    if (st.uid == selectedStickerUid) drawSelectionHalo(canvas, r)
                }
                KidsStickerMotion.PULSE -> {
                    val sc = 0.92f + abs(sin((secMs * 0.006283f + phase).toDouble())).toFloat() * 0.16f
                    val r = RectF(baseX, baseY, baseX + sz, baseY + sz)
                    canvas.scale(sc, sc, r.centerX(), r.centerY())
                    canvas.drawBitmap(bmp, null, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    if (st.uid == selectedStickerUid) drawSelectionHalo(canvas, r)
                }
                KidsStickerMotion.WRIST_TILT -> {
                    val dx = sin((secMs * 0.003f + phase).toDouble()).toFloat() * 14f
                    val r = RectF(baseX + dx, baseY, baseX + dx + sz, baseY + sz)
                    canvas.drawBitmap(bmp, null, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    if (st.uid == selectedStickerUid) drawSelectionHalo(canvas, r)
                }
                KidsStickerMotion.STILL -> {
                    val r = RectF(baseX, baseY, baseX + sz, baseY + sz)
                    canvas.drawBitmap(bmp, null, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    if (st.uid == selectedStickerUid) drawSelectionHalo(canvas, r)
                }
            }
            canvas.restore()
        }

        // Date, Clock & Telemetry
        val subColor = if (spec.backdrop.isLight) 0xFF1E293B.toInt() else 0xFFE2E8F0.toInt()
        val timeCol = runCatching { Color.parseColor(spec.timeColorHex) }.getOrDefault(Color.WHITE)
        val shadowCol = if (spec.backdrop.isLight) 0x55FFFFFF else 0x88000000.toInt()
        val hDisp = if (spec.use24Hour) hour else ((hour % 12).let { if (it == 0) 12 else it })
        val timeStr = String.format(java.util.Locale.US, "%02d:%02d", hDisp, minute)

        if (spec.clockStyle == KidsClockStyle.STICKMAN_ANALOG) {
            if (spec.showDate) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (spec.backdrop.isLight) 0xFFDC2626.toInt() else 0xFFFDE047.toInt()
                    textSize = 14f; textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("THU DEC 31", 225f, 70f, p)
            }
            if (spec.showSteps) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = subColor; textSize = 15f; textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("4250", 96f, 236f, p)
            }
            if (spec.showBattery) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (spec.backdrop.isLight) 0xFF15803D.toInt() else 0xFF4ADE80.toInt()
                    textSize = 15f; textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("92%", 354f, 236f, p)
            }
            // Bottom Digital Time inside dark pill!
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = timeCol; textSize = 23f; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(timeStr, 225f, 379f, tp)
        } else {
            if (spec.showDate) {
                val dateY = if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL) 70f else 106f
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = subColor; textSize = 18f; textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("THU 31 DEC", 225f, dateY, p)
            }
            if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL || spec.clockStyle == KidsClockStyle.HYBRID) {
                val sz = if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL) 72f else 46f
                val y = if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL) {
                    if (spec.stickManHeroEnabled) 118f else 146f
                } else 160f
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = sz; textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                p.color = shadowCol; canvas.drawText(timeStr, 227f, y + 2f, p)
                p.color = timeCol; canvas.drawText(timeStr, 225f, y, p)
            }
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 16f; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            if (spec.showSteps) {
                badgePaint.color = subColor
                canvas.drawText("4250 STEPS", if (spec.showBattery) 144f else 225f, 368f, badgePaint)
            }
            if (spec.showBattery) {
                badgePaint.color = runCatching { Color.parseColor(spec.backdrop.accentHex) }.getOrDefault(0xFF38BDF8.toInt())
                canvas.drawText("BAT 92%", if (spec.showSteps) 305f else 225f, 368f, badgePaint)
            }
        }

        // Analog Hands (drawn ON TOP so StickMan's working Mickey-glove arms swing smoothly over everything!)
        if (spec.clockStyle != KidsClockStyle.BIG_DIGITAL) {
            val hourAngle = ((hour % 12) + minute / 60f) * 30f
            val minAngle = (minute + secondFloat / 60f) * 6f
            val secAngle = secondFloat * 6f
            drawRotatedHand(canvas, renderHourHandBitmap(spec), 200f, 65f, 225f, 225f, hourAngle)
            drawRotatedHand(canvas, renderMinuteHandBitmap(spec), 200f, 30f, 225f, 225f, minAngle)
            drawRotatedHand(canvas, renderSecondHandBitmap(spec), 210f, 25f, 225f, 225f, secAngle)
        }

        // Borderless draggable Kid Name
        val cleanName = spec.customName.trim().take(KidsWatchFaceSpec.MAX_NAME_LENGTH)
        if (cleanName.isNotEmpty()) {
            val boxW = spec.nameSize.boxW.toFloat()
            val boxH = spec.nameSize.boxH.toFloat()
            val maxX = (450f - boxW - 12f).coerceAtLeast(12f)
            val maxY = (450f - boxH - 14f).coerceAtLeast(14f)
            val tx = ((450f * spec.nameXRatio.coerceIn(0.18f, 0.82f)) - boxW / 2f).coerceIn(12f, maxX)
            val ty = ((450f * spec.nameYRatio.coerceIn(0.10f, 0.90f)) - boxH / 2f).coerceIn(14f, maxY)
            val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = runCatching { Color.parseColor(spec.nameColorHex) }.getOrDefault(0xFF111827.toInt())
                textSize = spec.nameSize.fontSize.toFloat()
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val fm = namePaint.fontMetrics
            val baseline = ty + boxH / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(cleanName, tx + boxW / 2f, baseline, namePaint)
            if (selectedName) {
                drawSelectionHalo(canvas, RectF(tx, ty, tx + boxW, ty + boxH))
            }
        }

        // Live Interactive Touch-Anywhere Plasma Lightning Bolt!
        if ((spec.touchLightningEnabled || spec.backdrop.isPlasma) && touchBoltX != null && touchBoltY != null && touchBoltIntensity > 0.02f) {
            drawLiveTouchLightning(canvas, spec, touchBoltX, touchBoltY, touchBoltIntensity, nowMs)
        }

        canvas.restore()
    }

    private fun drawRotatedHand(c: Canvas, bmp: Bitmap, x: Float, y: Float, pivotX: Float, pivotY: Float, angle: Float) {
        c.save()
        c.rotate(angle, pivotX, pivotY)
        c.drawBitmap(bmp, x, y, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        c.restore()
        bmp.recycle()
    }

    private fun drawSelectionHalo(c: Canvas, rect: RectF) {
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            color = 0xFFFBBF24.toInt()
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 7f), 0f)
        }
        c.drawRoundRect(rect, 16f, 16f, halo)
    }

    fun renderAllAssets(spec: KidsWatchFaceSpec): KidsWatchFaceApkBuilder.RenderedKidsAssets {
        val photo = loadPhotoBitmap(spec.customPhotoPath)
        val bgBmp = renderBackdropBitmap(spec, photo)
        val dialBmp = renderDialOverlayBitmap(spec)
        val hourBmp = renderHourHandBitmap(spec)
        val minBmp = renderMinuteHandBitmap(spec)
        val secBmp = renderSecondHandBitmap(spec)
        val plasmaBmp = if (spec.backdrop.isPlasma) renderPlasmaAmbientBitmap(spec) else null

        val previewBmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        drawLiveWatchFace(
            Canvas(previewBmp),
            spec,
            bgBmp,
            dialBmp,
            hour = 10,
            minute = 10,
            secondFloat = 0f,
            plasmaAmbientBmp = plasmaBmp
        )

        val transparent1x1 = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).let {
            val out = toPng(it); it.recycle(); out
        }
        val stickerPngs = (0 until KidsWatchFaceSpec.MAX_STICKERS).map { idx ->
            val st = spec.stickers.getOrNull(idx)
            if (st != null) {
                toPng(getStickerBitmap(st.kind, st.flipped))
            } else {
                transparent1x1
            }
        }

        val plasmaAmbientPng = if (plasmaBmp != null) toPng(plasmaBmp) else transparent1x1
        val boltPngs = if (spec.touchLightningEnabled || spec.backdrop.isPlasma) {
            renderLightningBoltFrames(spec)
        } else {
            KidsWffXmlGenerator.LIGHTNING_BOLT_RESOURCES.associateWith { transparent1x1 }
        }

        val assets = KidsWatchFaceApkBuilder.RenderedKidsAssets(
            previewPng = toPng(previewBmp),
            backdropPng = toPng(bgBmp),
            dialOverlayPng = toPng(dialBmp),
            handHourPng = toPng(hourBmp),
            handMinutePng = toPng(minBmp),
            handSecondPng = toPng(secBmp),
            stickerSlotPngs = stickerPngs,
            plasmaAmbientPng = plasmaAmbientPng,
            lightningBoltPngs = boltPngs
        )
        photo?.recycle(); bgBmp.recycle(); dialBmp.recycle(); plasmaBmp?.recycle()
        hourBmp.recycle(); minBmp.recycle(); secBmp.recycle(); previewBmp.recycle()
        return assets
    }

    fun renderCircularToyboxThumb(spec: KidsWatchFaceSpec, sizePx: Int = 128): Bitmap {
        val photo = loadPhotoBitmap(spec.customPhotoPath)
        val bgBmp = renderBackdropBitmap(spec, photo)
        val dialBmp = renderDialOverlayBitmap(spec)
        val plasmaBmp = if (spec.backdrop.isPlasma) renderPlasmaAmbientBitmap(spec) else null
        val full = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        drawLiveWatchFace(Canvas(full), spec, bgBmp, dialBmp, hour = 10, minute = 10, secondFloat = 0f, plasmaAmbientBmp = plasmaBmp)
        val scaled = Bitmap.createScaledBitmap(full, sizePx, sizePx, true)
        photo?.recycle(); bgBmp.recycle(); dialBmp.recycle(); plasmaBmp?.recycle(); full.recycle()
        return scaled
    }

    private fun toPng(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }
}
