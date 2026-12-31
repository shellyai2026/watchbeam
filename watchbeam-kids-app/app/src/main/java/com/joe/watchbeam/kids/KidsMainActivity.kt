package com.joe.watchbeam.kids

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.tabs.TabLayout
import com.joe.watchbeam.WatchBeamApp
import com.joe.watchbeam.adb.PmInstallParser
import com.joe.watchbeam.adb.WatchAdbManager
import com.joe.watchbeam.adb.WatchDeviceInfo
import com.joe.watchbeam.crypto.AdbKeyManager
import com.joe.watchbeam.discovery.AdbServiceKind
import com.joe.watchbeam.discovery.DiscoveredWatchService
import com.joe.watchbeam.discovery.WatchDiscoveryManager
import com.joe.watchbeam.kids.databinding.ActivityKidsMainBinding
import com.joe.watchbeam.kids.databinding.DialogParentCornerBinding
import com.joe.watchbeam.preview.WatchFaceRunnerActivity
import com.joe.watchbeam.preview.WffValidator
import com.joe.watchbeam.util.WatchMediaSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * WatchBeam Kids — Standalone kid-friendly Wear OS Watch Face Builder:
 *  - Pick from 41 animated cartoon stickers across 8 packs (Trains, Monster Trucks, Cars,
 *    Planes, Robots, Dinosaurs, Animals, Space & Fun) and drag them anywhere on the watch!
 *  - Real WFF v2 animated motion per sticker (Bounce, Orbit Edge, Wiggle, Zoom, Spin, Wrist Tilt)
 *  - Illustrated scenes + Photo background + Learning Clocks + Borderless draggable Name Stamp
 *  - My Toybox visual gallery + Magic Wand ("Surprise Me!") + Parent Corner (Hold 2s) for Watch8!
 */
class KidsMainActivity : AppCompatActivity() {

    companion object {
        private const val PREFS_NAME = "watchbeam_kids_prefs"
        private const val KEY_LAST_IP = "last_ip"
        private const val KEY_LAST_PORT = "last_port"
        private const val MAX_UNDO = 25
        private const val PARENT_HOLD_MS = 1800L
    }

    private lateinit var b: ActivityKidsMainBinding
    private lateinit var adb: WatchAdbManager
    private lateinit var discovery: WatchDiscoveryManager
    private lateinit var toyboxStore: KidsToyboxStore
    private lateinit var signingKeyManager: AdbKeyManager

    private var spec: KidsWatchFaceSpec = KidsWatchFaceSpec.starterScene()
    private var selectedStickerUid: Long? = null
    private var activeCategory: KidsStickerCategory = KidsStickerCategory.STICKMEN
    private val undoStack = ArrayDeque<KidsWatchFaceSpec>()
    private var suppressUi = false
    private var isBusy = false
    private var connectedDevice: WatchDeviceInfo? = null

    private var activeParentDialog: AlertDialog? = null
    private var activeParentBinding: DialogParentCornerBinding? = null
    private val holdHandler = Handler(Looper.getMainLooper())
    private var parentHoldRunnable: Runnable? = null

    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) onPhotoPicked(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityKidsMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.tvKidsVersion.text = "v${BuildConfig.VERSION_NAME}"

        ViewCompat.setOnApplyWindowInsetsListener(b.rootKidsContainer) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        adb = (application as WatchBeamApp).adbManager
        discovery = WatchDiscoveryManager(this)
        toyboxStore = KidsToyboxStore(this)
        signingKeyManager = AdbKeyManager(File(filesDir, "kids_watchface_key"))

        setupMainTabs()
        setupStickManControls()
        setupPlasmaControls()
        setupStickerCategoryChips()
        setupSelectedStickerBar()
        setupClockAndNameControls()
        setupCanvasAndButtons()
        setupParentCornerButton()
        observeDiscovery()

        applySpecToUi(pushUndo = false)
        renderStickerGrid()
        renderScenesGrid()
        renderToyboxGrid()
        updateWatchDot()
    }

    override fun onStart() {
        super.onStart()
        discovery.start()
        updateWatchDot()
    }

    override fun onStop() {
        super.onStop()
        discovery.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        activeParentDialog?.dismiss()
        discovery.shutdown()
    }

    private fun prefs() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun pushUndoSnapshot() {
        if (undoStack.size >= MAX_UNDO) undoStack.removeFirst()
        undoStack.addLast(spec)
        b.btnKidsUndo.isEnabled = undoStack.isNotEmpty()
    }

    private fun updateSpec(newSpec: KidsWatchFaceSpec, pushUndo: Boolean = true, selectedUid: Long? = selectedStickerUid) {
        if (pushUndo && newSpec != spec) {
            pushUndoSnapshot()
        }
        spec = newSpec
        selectedStickerUid = selectedUid?.takeIf { uid -> spec.stickers.any { it.uid == uid } }
        applySpecToUi(pushUndo = false)
    }

    private fun applySpecToUi(pushUndo: Boolean) {
        suppressUi = true
        try {
            b.kidsWatchCanvas.setSpec(spec, selectedStickerUid)
            b.tvKidsFaceTitle.text = spec.name
            val lightningHint = if (spec.touchLightningEnabled || spec.backdrop.isPlasma) " · Touch watch = Lightning!" else " · Drag on watch!"
            b.tvKidsStickerCount.text = "${spec.stickers.size} / ${KidsWatchFaceSpec.MAX_STICKERS} stickers$lightningHint"
            if (b.etKidsFaceTitle.text?.toString() != spec.name) {
                b.etKidsFaceTitle.setText(spec.name)
            }
            if (b.etKidsCustomName.text?.toString() != spec.customName) {
                b.etKidsCustomName.setText(spec.customName)
            }
            b.switchStickManHero.isChecked = spec.stickManHeroEnabled
            selectChipByTag(b.chipGroupStickManOutfit, spec.stickManOutfit)
            selectChipByTag(b.chipGroupStickManRide, spec.stickManRide)
            selectChipByTag(b.chipGroupStickManCap, spec.stickManCap)
            b.btnStickManAnalogDigital.text = if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL) "Switch to Analog" else "Switch to Digital"

            if (spec.backdrop.isPlasma) {
                selectChipByTag(b.chipGroupPlasmaColors, spec.backdrop)
            } else {
                b.chipGroupPlasmaColors.clearCheck()
            }
            b.switchTouchLightning.isChecked = spec.touchLightningEnabled || spec.backdrop.isPlasma

            selectChipByTag(b.chipGroupKidsNameSize, spec.nameSize)
            selectChipByTag(b.chipGroupKidsNameColor, spec.nameColorHex.uppercase())
            selectChipByTag(b.chipGroupKidsClockStyle, spec.clockStyle)
            selectChipByTag(b.chipGroupKidsTimeColor, spec.timeColorHex.uppercase())
            b.switchKids24Hour.isChecked = spec.use24Hour
            b.switchKidsDate.isChecked = spec.showDate
            b.switchKidsSteps.isChecked = spec.showSteps
            b.switchKidsBattery.isChecked = spec.showBattery
            b.btnKidsUndo.isEnabled = undoStack.isNotEmpty()
            syncSelectedStickerBar()
        } finally {
            suppressUi = false
        }
    }

    private fun setupMainTabs() {
        val labels = listOf("StickMan", "Stickers", "Scenes", "Clock", "Toybox")
        b.tabKidsMode.removeAllTabs()
        labels.forEach { b.tabKidsMode.addTab(b.tabKidsMode.newTab().setText(it)) }
        b.tabKidsMode.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = showTrayPanel(tab.position)
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = showTrayPanel(tab.position)
        })
        showTrayPanel(0)
    }

    private fun showTrayPanel(index: Int) {
        b.panelKidsStickMan.visibility = if (index == 0) View.VISIBLE else View.GONE
        b.panelKidsStickers.visibility = if (index == 1) View.VISIBLE else View.GONE
        b.panelKidsScenes.visibility = if (index == 2) View.VISIBLE else View.GONE
        b.panelKidsClockName.visibility = if (index == 3) View.VISIBLE else View.GONE
        b.panelKidsToybox.visibility = if (index == 4) View.VISIBLE else View.GONE
        if (index == 4) renderToyboxGrid()
        b.scrollKidsTray.scrollTo(0, 0)
    }

    private fun setupStickManControls() {
        b.switchStickManHero.setOnCheckedChangeListener { _, checked ->
            if (suppressUi) return@setOnCheckedChangeListener
            updateSpec(spec.copy(stickManHeroEnabled = checked), pushUndo = true)
            showStatus(
                if (checked) "Center StickMan is ON! His gloved arms show the real time!"
                else "Center StickMan hidden — great for full-screen sticker scenes!",
                isError = false
            )
        }

        b.btnResetStickManClassic.setOnClickListener {
            val classic = KidsWatchFaceSpec.stickManClassic(existingName = spec.customName)
            updateSpec(classic, pushUndo = true, selectedUid = null)
            renderScenesGrid()
            showStatus("Loaded Classic StickMan Cap look — pick any outfit, ride, or scene!", isError = false)
        }

        b.btnStickManAnalogDigital.setOnClickListener {
            val nextStyle = if (spec.clockStyle == KidsClockStyle.BIG_DIGITAL) {
                KidsClockStyle.STICKMAN_ANALOG
            } else {
                KidsClockStyle.BIG_DIGITAL
            }
            val nextTimeColor = if (nextStyle == KidsClockStyle.STICKMAN_ANALOG) {
                "#FDE047"
            } else if (spec.backdrop.isLight) {
                "#111827"
            } else {
                "#FFFFFF"
            }
            updateSpec(spec.copy(clockStyle = nextStyle, timeColorHex = nextTimeColor), pushUndo = true)
            showStatus("Switched clock style to ${nextStyle.label}!", isError = false)
        }

        b.chipGroupStickManOutfit.removeAllViews()
        StickManOutfit.entries.forEach { outfit ->
            val chip = Chip(this).apply {
                text = outfit.label
                tag = outfit
                isCheckable = true
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    updateSpec(spec.copy(stickManHeroEnabled = true, stickManOutfit = outfit), pushUndo = true)
                    showStatus("StickMan outfit: ${outfit.label}!", isError = false)
                }
            }
            b.chipGroupStickManOutfit.addView(chip)
        }

        b.chipGroupStickManRide.removeAllViews()
        StickManRide.entries.forEach { ride ->
            val chip = Chip(this).apply {
                text = ride.label
                tag = ride
                isCheckable = true
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    updateSpec(spec.copy(stickManHeroEnabled = true, stickManRide = ride), pushUndo = true)
                    showStatus("StickMan ride: ${ride.label}!", isError = false)
                }
            }
            b.chipGroupStickManRide.addView(chip)
        }

        b.chipGroupStickManCap.removeAllViews()
        StickManCap.entries.forEach { cap ->
            val chip = Chip(this).apply {
                text = cap.label
                tag = cap
                isCheckable = true
                if (cap != StickManCap.NONE) {
                    chipStrokeWidth = 3f
                    chipStrokeColor = ColorStateList.valueOf(Color.parseColor(cap.capHex))
                }
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    updateSpec(spec.copy(stickManHeroEnabled = true, stickManCap = cap), pushUndo = true)
                    showStatus("StickMan cap: ${cap.label}!", isError = false)
                }
            }
            b.chipGroupStickManCap.addView(chip)
        }
    }

    private fun setupStickerCategoryChips() {
        b.chipGroupStickerCategory.removeAllViews()
        KidsStickerCategory.entries.forEach { cat ->
            val chip = Chip(this).apply {
                text = cat.label
                tag = cat
                isCheckable = true
                isChecked = cat == activeCategory
                setOnClickListener {
                    activeCategory = cat
                    renderStickerGrid()
                }
            }
            b.chipGroupStickerCategory.addView(chip)
        }
    }

    private fun renderStickerGrid() {
        val grid = b.gridKidsStickers
        grid.removeAllViews()
        val dp = resources.displayMetrics.density
        val thumbPx = (66 * dp).toInt().coerceIn(72, 160)
        val stickersInCat = KidsStickerKind.entries.filter { it.category == activeCategory }

        lifecycleScope.launch {
            val thumbs = withContext(Dispatchers.Default) {
                stickersInCat.map { kind -> kind to KidsArtworkRenderer.renderStickerThumbnail(kind, thumbPx) }
            }
            if (activeCategory != stickersInCat.firstOrNull()?.category) return@launch
            grid.removeAllViews()

            thumbs.forEach { (kind, bmp) ->
                val card = MaterialCardView(this@KidsMainActivity).apply {
                    radius = 14f * dp
                    strokeWidth = (1.2f * dp).toInt()
                    strokeColor = ContextCompat.getColor(context, R.color.kids_border)
                    setCardBackgroundColor(ContextCompat.getColor(context, R.color.kids_bg_card))
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                        val m = (4 * dp).toInt()
                        setMargins(m, m, m, m)
                    }
                    setOnClickListener { addStickerToWatch(kind) }
                }
                val inner = LinearLayout(this@KidsMainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    val p = (6 * dp).toInt()
                    setPadding(p, p, p, p)
                }
                val iv = ImageView(this@KidsMainActivity).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = LinearLayout.LayoutParams((62 * dp).toInt(), (62 * dp).toInt())
                    contentDescription = kind.label
                }
                val tv = TextView(this@KidsMainActivity).apply {
                    text = kind.label
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(context, R.color.kids_text_primary))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (3 * dp).toInt() }
                }
                inner.addView(iv)
                inner.addView(tv)
                card.addView(inner)
                grid.addView(card)
            }
        }
    }

    private fun addStickerToWatch(kind: KidsStickerKind) {
        if (spec.stickers.size >= KidsWatchFaceSpec.MAX_STICKERS) {
            showStatus("Max ${KidsWatchFaceSpec.MAX_STICKERS} stickers reached! Tap a sticker on the watch to Delete one first.", isError = true)
            Toast.makeText(this, "Tap a sticker on the watch and tap Delete to make room!", Toast.LENGTH_SHORT).show()
            return
        }
        val spots = listOf(
            0.50f to 0.65f,
            0.27f to 0.36f,
            0.74f to 0.36f,
            0.28f to 0.66f,
            0.73f to 0.66f,
            0.50f to 0.32f
        )
        val (xr, yr) = spots[spec.stickers.size % spots.size]
        val newSticker = KidsPlacedSticker(
            uid = System.currentTimeMillis() + spec.stickers.size,
            kind = kind,
            xRatio = xr,
            yRatio = yr,
            size = KidsStickerSize.MEDIUM,
            motion = kind.defaultMotion
        )
        updateSpec(spec.copy(stickers = spec.stickers + newSticker), pushUndo = true, selectedUid = newSticker.uid)
        showStatus("Added ${kind.label}! Drag it anywhere on the watch or change its Move!", isError = false)
    }

    private fun setupSelectedStickerBar() {
        b.chipGroupStickerSize.removeAllViews()
        KidsStickerSize.entries.forEach { sz ->
            val chip = Chip(this).apply {
                text = sz.label
                tag = sz
                isCheckable = true
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    mutateSelectedSticker { it.copy(size = sz) }
                }
            }
            b.chipGroupStickerSize.addView(chip)
        }

        b.chipGroupStickerMotion.removeAllViews()
        KidsStickerMotion.entries.forEach { m ->
            val chip = Chip(this).apply {
                text = m.label
                tag = m
                isCheckable = true
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    mutateSelectedSticker { it.copy(motion = m) }
                }
            }
            b.chipGroupStickerMotion.addView(chip)
        }

        b.btnStickerFlip.setOnClickListener {
            mutateSelectedSticker { it.copy(flipped = !it.flipped) }
        }
        b.btnStickerDuplicate.setOnClickListener {
            val st = spec.stickers.firstOrNull { it.uid == selectedStickerUid } ?: return@setOnClickListener
            if (spec.stickers.size >= KidsWatchFaceSpec.MAX_STICKERS) {
                showStatus("Max ${KidsWatchFaceSpec.MAX_STICKERS} stickers on one watch!", isError = true)
                return@setOnClickListener
            }
            val copy = st.copy(
                uid = System.currentTimeMillis(),
                xRatio = (st.xRatio + 0.14f).coerceAtMost(0.82f),
                yRatio = (st.yRatio + 0.08f).coerceAtMost(0.82f)
            )
            updateSpec(spec.copy(stickers = spec.stickers + copy), pushUndo = true, selectedUid = copy.uid)
        }
        b.btnStickerDelete.setOnClickListener {
            val uid = selectedStickerUid ?: return@setOnClickListener
            updateSpec(spec.copy(stickers = spec.stickers.filterNot { it.uid == uid }), pushUndo = true, selectedUid = null)
            showStatus("Removed sticker! Tap Undo if you want it back.", isError = false)
        }
    }

    private fun mutateSelectedSticker(transform: (KidsPlacedSticker) -> KidsPlacedSticker) {
        val uid = selectedStickerUid ?: return
        val updated = spec.stickers.map { if (it.uid == uid) transform(it) else it }
        updateSpec(spec.copy(stickers = updated), pushUndo = true, selectedUid = uid)
    }

    private fun syncSelectedStickerBar() {
        val st = spec.stickers.firstOrNull { it.uid == selectedStickerUid }
        if (st == null) {
            b.cardSelectedSticker.visibility = View.GONE
            return
        }
        b.cardSelectedSticker.visibility = View.VISIBLE
        b.tvSelectedStickerName.text = "${st.kind.label} · Drag on watch!"
        selectChipByTag(b.chipGroupStickerSize, st.size)
        selectChipByTag(b.chipGroupStickerMotion, st.motion)
    }

    private fun renderScenesGrid() {
        val grid = b.gridKidsScenes
        grid.removeAllViews()
        val dp = resources.displayMetrics.density
        val scenes = KidsBackdrop.entries.filter { it != KidsBackdrop.CUSTOM_PHOTO }

        lifecycleScope.launch {
            val previews = withContext(Dispatchers.Default) {
                scenes.map { bg ->
                    val miniSpec = KidsWatchFaceSpec(backdrop = bg)
                    val mini = KidsArtworkRenderer.renderBackdropBitmap(miniSpec)
                    if (bg.isPlasma) {
                        val tendrils = KidsArtworkRenderer.renderPlasmaAmbientBitmap(miniSpec)
                        android.graphics.Canvas(mini).drawBitmap(tendrils, 0f, 0f, null)
                        tendrils.recycle()
                    }
                    val thumb = android.graphics.Bitmap.createScaledBitmap(mini, 120, 120, true)
                    mini.recycle()
                    bg to thumb
                }
            }
            grid.removeAllViews()
            previews.forEach { (bg, bmp) ->
                val isSelected = spec.backdrop == bg
                val card = MaterialCardView(this@KidsMainActivity).apply {
                    radius = 14f * dp
                    strokeWidth = ((if (isSelected) 2.5f else 1f) * dp).toInt()
                    strokeColor = ContextCompat.getColor(context, if (isSelected) R.color.kids_accent_gold else R.color.kids_border)
                    setCardBackgroundColor(ContextCompat.getColor(context, R.color.kids_bg_card))
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                        val m = (4 * dp).toInt()
                        setMargins(m, m, m, m)
                    }
                    setOnClickListener {
                        val smartTimeColor = when {
                            spec.clockStyle == KidsClockStyle.STICKMAN_ANALOG -> "#FDE047"
                            bg == KidsBackdrop.RETRO_DIGITAL -> "#4ADE80"
                            bg == KidsBackdrop.NEON_DIGITAL -> "#22D3EE"
                            bg.isLight -> "#111827"
                            else -> "#FFFFFF"
                        }
                        val nextLightning = if (bg.isPlasma) true else spec.touchLightningEnabled
                        val nextBoltCol = if (bg.isPlasma) bg.accentHex else spec.lightningColorHex
                        updateSpec(
                            spec.copy(
                                backdrop = bg,
                                timeColorHex = smartTimeColor,
                                touchLightningEnabled = nextLightning,
                                lightningColorHex = nextBoltCol
                            ),
                            pushUndo = true
                        )
                        renderScenesGrid()
                        showStatus(
                            if (bg.isPlasma) "${bg.label} active! Touch or drag ANYWHERE on the watch for lightning!"
                            else "Scene changed to ${bg.label}!",
                            isError = false
                        )
                    }
                }
                val inner = LinearLayout(this@KidsMainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    val p = (5 * dp).toInt()
                    setPadding(p, p, p, p)
                }
                val iv = ImageView(this@KidsMainActivity).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = LinearLayout.LayoutParams((72 * dp).toInt(), (56 * dp).toInt())
                    contentDescription = bg.label
                }
                val tv = TextView(this@KidsMainActivity).apply {
                    text = bg.label
                    gravity = Gravity.CENTER
                    maxLines = 1
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(context, if (isSelected) R.color.kids_accent_gold else R.color.kids_text_primary))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = (3 * dp).toInt() }
                }
                inner.addView(iv)
                inner.addView(tv)
                card.addView(inner)
                grid.addView(card)
            }
        }
    }

    private fun setupPlasmaControls() {
        val plasmaBackdrops = KidsBackdrop.entries.filter { it.isPlasma }
        b.chipGroupPlasmaColors.removeAllViews()
        plasmaBackdrops.forEach { bg ->
            val chip = Chip(this).apply {
                text = bg.label
                tag = bg
                isCheckable = true
                chipStrokeWidth = 3.5f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(bg.accentHex))
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    val next = KidsWatchFaceSpec.plasmaPreset(bg, existingName = spec.customName).copy(
                        clockStyle = if (spec.clockStyle == KidsClockStyle.STICKMAN_ANALOG) KidsClockStyle.BIG_DIGITAL else spec.clockStyle,
                        stickers = spec.stickers,
                        stickManHeroEnabled = spec.stickManHeroEnabled,
                        stickManOutfit = spec.stickManOutfit,
                        stickManRide = spec.stickManRide,
                        stickManCap = spec.stickManCap
                    )
                    updateSpec(next, pushUndo = true)
                    renderScenesGrid()
                    showStatus("${bg.label} ready! Touch or drag ANYWHERE on the watch to shoot lightning!", isError = false)
                }
            }
            b.chipGroupPlasmaColors.addView(chip)
        }

        b.switchTouchLightning.setOnCheckedChangeListener { _, checked ->
            if (suppressUi) return@setOnCheckedChangeListener
            updateSpec(
                spec.copy(
                    touchLightningEnabled = checked,
                    lightningColorHex = spec.backdrop.accentHex
                ),
                pushUndo = true
            )
            showStatus(
                if (checked) "Touch Lightning ON! Tap or drag anywhere on the watch screen (works on Watch8 too!)"
                else "Touch Lightning turned off.",
                isError = false
            )
        }
    }

    private fun setupClockAndNameControls() {
        b.etKidsCustomName.doAfterTextChanged { text ->
            if (suppressUi) return@doAfterTextChanged
            val v = text?.toString()?.trim().orEmpty().take(KidsWatchFaceSpec.MAX_NAME_LENGTH)
            updateSpec(spec.copy(customName = v), pushUndo = false)
        }
        b.etKidsFaceTitle.doAfterTextChanged { text ->
            if (suppressUi) return@doAfterTextChanged
            val title = text?.toString()?.trim().orEmpty().ifBlank { "My Fun Watch" }
            updateSpec(spec.copy(name = title, id = KidsWatchFaceSpec.idFromName(title)), pushUndo = false)
        }

        b.chipGroupKidsNameSize.removeAllViews()
        KidsTextSize.entries.forEach { sz ->
            val chip = Chip(this).apply {
                text = sz.label; tag = sz; isCheckable = true
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    updateSpec(spec.copy(nameSize = sz), pushUndo = true)
                }
            }
            b.chipGroupKidsNameSize.addView(chip)
        }

        b.chipGroupKidsNameColor.removeAllViews()
        b.chipGroupKidsTimeColor.removeAllViews()
        KidsWatchFaceSpec.TEXT_COLORS.forEach { (label, hex) ->
            val nameChip = Chip(this).apply {
                text = label; tag = hex; isCheckable = true
                chipStrokeWidth = 3f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(hex))
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    updateSpec(spec.copy(nameColorHex = hex), pushUndo = true)
                }
            }
            b.chipGroupKidsNameColor.addView(nameChip)

            val timeChip = Chip(this).apply {
                text = label; tag = hex; isCheckable = true
                chipStrokeWidth = 3f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(hex))
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    updateSpec(spec.copy(timeColorHex = hex), pushUndo = true)
                }
            }
            b.chipGroupKidsTimeColor.addView(timeChip)
        }

        b.chipGroupKidsClockStyle.removeAllViews()
        KidsClockStyle.entries.forEach { style ->
            val chip = Chip(this).apply {
                text = style.label; tag = style; isCheckable = true
                setOnClickListener {
                    if (suppressUi) return@setOnClickListener
                    val nextTimeColor = when {
                        style == KidsClockStyle.STICKMAN_ANALOG && spec.timeColorHex.equals("#111827", ignoreCase = true) -> "#FDE047"
                        style != KidsClockStyle.STICKMAN_ANALOG && spec.backdrop.isLight && spec.timeColorHex.equals("#FDE047", ignoreCase = true) -> "#111827"
                        else -> spec.timeColorHex
                    }
                    updateSpec(spec.copy(clockStyle = style, timeColorHex = nextTimeColor), pushUndo = true)
                }
            }
            b.chipGroupKidsClockStyle.addView(chip)
        }

        b.switchKids24Hour.setOnCheckedChangeListener { _, checked ->
            if (!suppressUi) updateSpec(spec.copy(use24Hour = checked), pushUndo = true)
        }
        b.switchKidsDate.setOnCheckedChangeListener { _, checked ->
            if (!suppressUi) updateSpec(spec.copy(showDate = checked), pushUndo = true)
        }
        b.switchKidsSteps.setOnCheckedChangeListener { _, checked ->
            if (!suppressUi) updateSpec(spec.copy(showSteps = checked), pushUndo = true)
        }
        b.switchKidsBattery.setOnCheckedChangeListener { _, checked ->
            if (!suppressUi) updateSpec(spec.copy(showBattery = checked), pushUndo = true)
        }
    }

    private fun setupCanvasAndButtons() {
        b.kidsWatchCanvas.onStickerSelected = { uid ->
            selectedStickerUid = uid
            syncSelectedStickerBar()
        }
        b.kidsWatchCanvas.onStickerMoved = { uid, xr, yr ->
            val updated = spec.stickers.map { st ->
                if (st.uid == uid) {
                    val nextMotion = if (st.motion == KidsStickerMotion.ORBIT_RIM) KidsStickerMotion.BOUNCE else st.motion
                    st.copy(xRatio = xr, yRatio = yr, motion = nextMotion)
                } else st
            }
            updateSpec(spec.copy(stickers = updated), pushUndo = true, selectedUid = uid)
        }
        b.kidsWatchCanvas.onNameMoved = { xr, yr ->
            updateSpec(spec.copy(nameXRatio = xr, nameYRatio = yr), pushUndo = true)
        }

        b.btnKidsSurprise.setOnClickListener {
            val fresh = KidsWatchFaceSpec.randomSurprise(existingName = spec.customName)
            updateSpec(fresh, pushUndo = true, selectedUid = null)
            renderScenesGrid()
            showStatus("Ta-da! Created '${fresh.name}' — tap any sticker to move it!", isError = false)
        }

        b.btnKidsNewBlank.setOnClickListener {
            val blank = KidsWatchFaceSpec.blankCanvas(light = false)
            updateSpec(blank, pushUndo = true, selectedUid = null)
            renderScenesGrid()
            showStatus("Started a new blank canvas! Drop stickers below or pick Blank White in Scenes (Undo anytime).", isError = false)
        }

        b.btnKidsPlasma.setOnClickListener {
            val plasmas = KidsBackdrop.entries.filter { it.isPlasma }
            val nextIdx = if (spec.backdrop.isPlasma) (plasmas.indexOf(spec.backdrop) + 1) % plasmas.size else 0
            val nextBg = plasmas[nextIdx]
            val plasmaSpec = KidsWatchFaceSpec.plasmaPreset(nextBg, existingName = spec.customName)
            updateSpec(plasmaSpec, pushUndo = true, selectedUid = null)
            renderScenesGrid()
            b.tabKidsMode.getTabAt(2)?.select()
            showStatus("${nextBg.label}! Touch or drag ANYWHERE on the watch to shoot lightning! Tap Plasma again for next colour.", isError = false)
        }

        b.btnKidsUndo.setOnClickListener {
            if (undoStack.isNotEmpty()) {
                spec = undoStack.removeLast()
                selectedStickerUid = null
                applySpecToUi(pushUndo = false)
                showStatus("Undid last change!", isError = false)
            }
        }

        b.btnClearStickers.setOnClickListener {
            if (spec.stickers.isNotEmpty()) {
                updateSpec(spec.copy(stickers = emptyList()), pushUndo = true, selectedUid = null)
                showStatus("Cleared all stickers — tap any sticker below to add new ones!", isError = false)
            }
        }

        b.btnKidsPickPhoto.setOnClickListener { photoPicker.launch("image/*") }

        b.btnSaveToToybox.setOnClickListener {
            toyboxStore.saveOrUpdate(spec)
            renderToyboxGrid()
            showStatus("Saved '${spec.name}' to My Toybox!", isError = false)
            Toast.makeText(this, "Saved '${spec.name}' to Toybox!", Toast.LENGTH_SHORT).show()
        }

        b.btnKidsPreview60.setOnClickListener { buildAndOpen60FpsPreview() }
        b.btnSaveKidsApkDownloads.setOnClickListener { buildAndSaveApkToDownloads() }
        b.btnKidsBeamWatch.setOnClickListener {
            if (!adb.isConnected()) {
                showStatus("Ask a parent to hold 'Parent (Hold 2s)' at the top to connect the Watch8!", isError = true)
                Toast.makeText(this, "Connect your Watch8 in Parent Corner first!", Toast.LENGTH_LONG).show()
            } else {
                buildAndBeamToWatch()
            }
        }
    }

    private fun onPhotoPicked(uri: Uri) {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val dir = File(filesDir, "kids_photos").apply { mkdirs() }
                    val out = File(dir, "photo_${System.currentTimeMillis()}.img")
                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(out).use { output -> input.copyTo(output) }
                    } ?: error("Could not read photo.")
                    out.absolutePath
                }
            }.onSuccess { path ->
                updateSpec(spec.copy(backdrop = KidsBackdrop.CUSTOM_PHOTO, customPhotoPath = path, timeColorHex = "#FFFFFF"), pushUndo = true)
                renderScenesGrid()
                showStatus("Loaded your photo! Now drop animated stickers on top!", isError = false)
            }.onFailure { err ->
                showStatus("Couldn't load photo: ${err.message}", isError = true)
            }
        }
    }

    private fun renderToyboxGrid() {
        val saved = toyboxStore.loadAll()
        val grid = b.gridKidsToybox
        grid.removeAllViews()
        b.tvToyboxEmpty.visibility = if (saved.isEmpty()) View.VISIBLE else View.GONE
        if (saved.isEmpty()) return

        val dp = resources.displayMetrics.density
        lifecycleScope.launch {
            val thumbs = withContext(Dispatchers.Default) {
                saved.map { item -> item to KidsArtworkRenderer.renderCircularToyboxThumb(item, 130) }
            }
            grid.removeAllViews()
            thumbs.forEach { (item, bmp) ->
                val card = MaterialCardView(this@KidsMainActivity).apply {
                    radius = 14f * dp
                    strokeWidth = (1.2f * dp).toInt()
                    strokeColor = ContextCompat.getColor(context, R.color.kids_border)
                    setCardBackgroundColor(ContextCompat.getColor(context, R.color.kids_bg_card))
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                        val m = (4 * dp).toInt()
                        setMargins(m, m, m, m)
                    }
                    setOnClickListener {
                        updateSpec(item, pushUndo = true, selectedUid = null)
                        renderScenesGrid()
                        showStatus("Loaded '${item.name}' from My Toybox!", isError = false)
                    }
                    setOnLongClickListener {
                        AlertDialog.Builder(this@KidsMainActivity)
                            .setTitle("Delete '${item.name}'?")
                            .setMessage("Remove this watch face from My Toybox?")
                            .setPositiveButton("Delete") { _, _ ->
                                toyboxStore.delete(item.id)
                                renderToyboxGrid()
                            }
                            .setNegativeButton("Keep", null)
                            .show()
                        true
                    }
                }
                val inner = LinearLayout(this@KidsMainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    val p = (6 * dp).toInt()
                    setPadding(p, p, p, p)
                }
                val iv = ImageView(this@KidsMainActivity).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = LinearLayout.LayoutParams((68 * dp).toInt(), (68 * dp).toInt())
                }
                val tv = TextView(this@KidsMainActivity).apply {
                    text = item.name
                    gravity = Gravity.CENTER
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(context, R.color.kids_text_primary))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = (4 * dp).toInt() }
                }
                inner.addView(iv)
                inner.addView(tv)
                card.addView(inner)
                grid.addView(card)
            }
        }
    }

    // ==================== BUILD, 60 FPS PREVIEW, SAVE & BEAM ====================

    private suspend fun compileCurrentKidsApk(bumpVersion: Boolean): File = withContext(Dispatchers.IO) {
        val buildSpec = if (bumpVersion) {
            val nextV = (toyboxStore.loadAll().firstOrNull { it.id == spec.id }?.versionCode ?: spec.versionCode) + 1
            spec.copy(versionCode = nextV).also {
                spec = it
                toyboxStore.saveOrUpdate(it)
            }
        } else {
            spec
        }
        val identity = signingKeyManager.getOrCreateIdentity("WatchBeamKids")
        val assets = KidsArtworkRenderer.renderAllAssets(buildSpec)
        val outDir = File(cacheDir, "kids_builds").apply { mkdirs() }
        val fileName = "${KidsWatchFaceSpec.sanitizeId(buildSpec.name)}_v${buildSpec.versionCode}.apk"
        val outApk = File(outDir, fileName)
        this@KidsMainActivity.assets.open(KidsWatchFaceApkBuilder.TEMPLATE_ASSET_NAME).use { tpl ->
            KidsWatchFaceApkBuilder.buildAndSign(
                templateStream = tpl,
                spec = buildSpec,
                assets = assets,
                signingIdentity = identity,
                workDir = File(outDir, "work"),
                outputSignedApk = outApk
            )
        }
        val report = WffValidator.validateApk(outApk)
        if (!report.isCleanWff) {
            val firstErr = report.issues.firstOrNull { it.severity == WffValidator.Severity.ERROR }?.message
                ?: "WFF v2 check failed."
            error(firstErr)
        }
        outApk
    }

    private fun buildAndOpen60FpsPreview() {
        if (isBusy) return
        setBusy(true, "Building 60 FPS Live Watch Preview...")
        lifecycleScope.launch {
            runCatching { compileCurrentKidsApk(bumpVersion = false) }
                .onSuccess { apk ->
                    setBusy(false, "Opening 60 FPS Live Preview!")
                    val intent = Intent(this@KidsMainActivity, WatchFaceRunnerActivity::class.java).apply {
                        putExtra(WatchFaceRunnerActivity.EXTRA_APK_PATH, apk.absolutePath)
                        putExtra(WatchFaceRunnerActivity.EXTRA_DISPLAY_NAME, spec.name)
                    }
                    startActivity(intent)
                }
                .onFailure { err ->
                    setBusy(false, "Preview failed: ${err.message}", isError = true)
                }
        }
    }

    private fun buildAndSaveApkToDownloads() {
        if (isBusy) return
        setBusy(true, "Building signed Watch8 APK...")
        lifecycleScope.launch {
            runCatching {
                val apk = compileCurrentKidsApk(bumpVersion = true)
                WatchMediaSaver.saveBackupApkToDownloads(this@KidsMainActivity, apk, apk.name).getOrThrow()
            }.onSuccess { dest ->
                renderToyboxGrid()
                setBusy(false, "Saved Watch8 APK → $dest")
                Toast.makeText(this@KidsMainActivity, "Saved APK to $dest", Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                setBusy(false, "Save failed: ${err.message}", isError = true)
            }
        }
    }

    private fun buildAndBeamToWatch() {
        if (isBusy) return
        setBusy(true, "Building '${spec.name}' for Galaxy Watch8...")
        lifecycleScope.launch {
            runCatching {
                val apk = compileCurrentKidsApk(bumpVersion = true)
                adb.installApk(
                    apkFile = apk,
                    onProgress = { pct, statusText ->
                        runOnUiThread { showStatus("$pct% · $statusText", isError = false) }
                    },
                    onLog = {}
                )
            }.onSuccess { res ->
                renderToyboxGrid()
                when (res) {
                    is PmInstallParser.InstallResult.Success -> {
                        setBusy(false, "Yay! '${spec.name}' is now on your Galaxy Watch8!")
                        Toast.makeText(this@KidsMainActivity, "Installed '${spec.name}' on Watch8!", Toast.LENGTH_LONG).show()
                    }
                    is PmInstallParser.InstallResult.Failure -> {
                        setBusy(false, "Watch install failed: ${res.friendlyMessage}", isError = true)
                    }
                }
            }.onFailure { err ->
                setBusy(false, "Beam failed: ${err.message}", isError = true)
            }
        }
    }

    private fun setBusy(busy: Boolean, msg: String, isError: Boolean = false) {
        isBusy = busy
        b.btnKidsSurprise.isEnabled = !busy
        b.btnKidsBeamWatch.isEnabled = !busy
        b.btnKidsPreview60.isEnabled = !busy
        b.btnSaveKidsApkDownloads.isEnabled = !busy
        showStatus(msg, isError)
    }

    // ==================== PARENT CORNER (HOLD 2 SECONDS) ====================

    @SuppressLint("ClickableViewAccessibility")
    private fun setupParentCornerButton() {
        b.btnParentCorner.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    b.btnParentCorner.text = "Hold..."
                    val r = Runnable {
                        b.btnParentCorner.text = if (adb.isConnected()) "Watch Ready" else "Parent (Hold 2s)"
                        openParentCornerDialog()
                    }
                    parentHoldRunnable = r
                    holdHandler.postDelayed(r, PARENT_HOLD_MS)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parentHoldRunnable?.let { holdHandler.removeCallbacks(it) }
                    parentHoldRunnable = null
                    updateWatchDot()
                    if (event.eventTime - event.downTime < PARENT_HOLD_MS) {
                        Toast.makeText(this, "Parents: press & hold for 2 seconds to open Watch setup", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun openParentCornerDialog() {
        activeParentDialog?.dismiss()
        val db = DialogParentCornerBinding.inflate(layoutInflater)
        activeParentBinding = db

        db.etParentIp.setText(prefs().getString(KEY_LAST_IP, "").orEmpty())
        db.etParentConnectPort.setText(prefs().getString(KEY_LAST_PORT, "").orEmpty())
        updateParentDialogUi(db, discovery.services.value)

        val dialog = AlertDialog.Builder(this)
            .setView(db.root)
            .create()
        activeParentDialog = dialog

        db.btnParentClose.setOnClickListener { dialog.dismiss() }
        db.btnParentDisconnect.setOnClickListener {
            lifecycleScope.launch {
                adb.disconnect()
                connectedDevice = null
                updateWatchDot()
                updateParentDialogUi(db, discovery.services.value)
            }
        }
        db.btnParentPair.setOnClickListener {
            val ip = db.etParentIp.text?.toString()?.trim().orEmpty()
            val port = db.etParentPairPort.text?.toString()?.trim()?.toIntOrNull()
            val code = db.etParentPairCode.text?.toString()?.trim().orEmpty()
            if (ip.isEmpty() || port == null || code.length < 6) {
                db.tvParentStatus.text = "Enter Watch IP, Pairing Port, and 6-digit code."
                return@setOnClickListener
            }
            db.tvParentStatus.text = "Pairing with $ip:$port..."
            lifecycleScope.launch {
                adb.pair(ip, port, code)
                    .onSuccess {
                        prefs().edit().putString(KEY_LAST_IP, ip).apply()
                        db.tvParentStatus.text = "Paired! Now enter Connect Port and tap Connect."
                    }
                    .onFailure { err ->
                        db.tvParentStatus.text = "Pair failed: ${err.message}"
                    }
            }
        }
        db.btnParentConnect.setOnClickListener {
            val ip = db.etParentIp.text?.toString()?.trim().orEmpty()
            val port = db.etParentConnectPort.text?.toString()?.trim()?.toIntOrNull()
            if (ip.isEmpty() || port == null) {
                db.tvParentStatus.text = "Enter Watch IP and Connect Port."
                return@setOnClickListener
            }
            db.tvParentStatus.text = "Connecting to $ip:$port..."
            lifecycleScope.launch {
                adb.connect(ip, port)
                    .onSuccess { info ->
                        connectedDevice = info
                        prefs().edit().putString(KEY_LAST_IP, ip).putString(KEY_LAST_PORT, port.toString()).apply()
                        updateWatchDot()
                        updateParentDialogUi(db, discovery.services.value)
                        showStatus("Connected to ${info.displayTitle}! Tap 'Send to Watch' anytime!", isError = false)
                    }
                    .onFailure { err ->
                        db.tvParentStatus.text = "Connect failed: ${err.message}"
                    }
            }
        }

        dialog.setOnDismissListener {
            activeParentBinding = null
            activeParentDialog = null
        }
        dialog.show()
    }

    private fun observeDiscovery() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                discovery.services.collect { list ->
                    activeParentBinding?.let { updateParentDialogUi(it, list) }
                }
            }
        }
    }

    private fun updateParentDialogUi(db: DialogParentCornerBinding, services: List<DiscoveredWatchService>) {
        if (adb.isConnected()) {
            val info = connectedDevice
            db.tvParentStatus.text = "Connected ✓ ${info?.displayTitle ?: "Galaxy Watch8"}"
            db.tvParentStatus.setTextColor(ContextCompat.getColor(this, R.color.kids_status_ok))
            db.btnParentDisconnect.visibility = View.VISIBLE
        } else {
            db.tvParentStatus.text = "Not connected — tap a detected watch below or enter IP & Port."
            db.tvParentStatus.setTextColor(ContextCompat.getColor(this, R.color.kids_text_secondary))
            db.btnParentDisconnect.visibility = View.GONE
        }

        db.chipGroupParentDiscovered.removeAllViews()
        db.tvParentNoWatches.visibility = if (services.isEmpty()) View.VISIBLE else View.GONE
        services.forEach { svc ->
            val chip = Chip(this).apply {
                val tagStr = if (svc.kind == AdbServiceKind.PAIRING) "Pair" else "Connect"
                text = "$tagStr · ${svc.host}:${svc.port}"
                setOnClickListener {
                    db.etParentIp.setText(svc.host)
                    if (svc.kind == AdbServiceKind.PAIRING) {
                        db.etParentPairPort.setText(svc.port.toString())
                        db.etParentPairCode.requestFocus()
                    } else {
                        db.etParentConnectPort.setText(svc.port.toString())
                    }
                }
            }
            db.chipGroupParentDiscovered.addView(chip)
        }
    }

    private fun updateWatchDot() {
        val ok = adb.isConnected()
        b.kidsWatchDot.setBackgroundColor(ContextCompat.getColor(this, if (ok) R.color.kids_status_ok else R.color.kids_status_warn))
        b.btnParentCorner.text = if (ok) "Watch Ready ✓" else "Parent (Hold 2s)"
    }

    private fun showStatus(msg: String, isError: Boolean) {
        b.tvKidsStatus.text = msg
        b.tvKidsStatus.setTextColor(
            ContextCompat.getColor(this, if (isError) R.color.kids_status_err else R.color.kids_accent_sky)
        )
    }

    private fun selectChipByTag(group: com.google.android.material.chip.ChipGroup, target: Any) {
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i) as? Chip ?: continue
            c.isChecked = c.tag == target || (c.tag as? String)?.equals(target.toString(), ignoreCase = true) == true
        }
    }
}
