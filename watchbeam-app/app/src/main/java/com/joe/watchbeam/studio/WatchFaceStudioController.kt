package com.joe.watchbeam.studio

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.provider.OpenableColumns
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.LifecycleCoroutineScope
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.joe.watchbeam.R
import com.joe.watchbeam.crypto.AdbKeyManager
import com.joe.watchbeam.databinding.ActivityMainBinding
import com.joe.watchbeam.preview.WffValidator
import com.joe.watchbeam.util.WatchMediaSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Controls the Robot & Watch Face Builder (`Build` tab):
 *  - Pinned live circular Galaxy Watch8 preview (30 FPS animated Robot + Interactive & AOD)
 *  - Visual Watch Face Gallery for 1-tap loading of saved/loaded/built watch face APKs
 *  - Draggable 12-character custom text stamp + Small/Medium/Large sizing
 *  - Visual thumbnail picker for every individual Robot component (Left Arm, Right Arm,
 *    Head, Eyes, Head Top, Body, Chest Core, Back Gear, Legs, Armor Finish, Glow & Animation)
 *  - 60 FPS Preview & WFF v2 validation before exporting/beaming to Watch8
 *  - Classic Watch Face Builder + Load & Edit ANY existing Watch Face APK
 */
class WatchFaceStudioController(
    private val context: Context,
    private val b: ActivityMainBinding,
    private val scope: LifecycleCoroutineScope,
    private val onPickPhotoRequested: () -> Unit,
    private val onPickApkToEditRequested: () -> Unit,
    private val onPickReplacementDrawableRequested: () -> Unit,
    private val onPreviewLiveApk: (apkFile: File, displayName: String, xmlOverrideFile: File?, drawableOverrideDir: File?) -> Unit,
    private val onBeamBuiltApk: (apkFile: File, displayName: String, packageName: String, versionName: String, isWatchFace: Boolean) -> Unit
) {

    private enum class BuildMode(val label: String) {
        LOAD_APK("Edit APK"),
        ROBOTS("Robots"),
        CUSTOM("Custom")
    }

    private enum class BuilderCategory(val label: String, val heading: String) {
        LEFT_ARM("L-Arm", "Left Arm · Tap any arm to equip"),
        RIGHT_ARM("R-Arm", "Right Arm · Pick independently from Left Arm"),
        HEAD("Head", "Head Helmet · Tap any shape to equip"),
        EYES("Eyes", "Eyes & Visor · Tap any face to equip"),
        HEAD_TOP("Top", "Head Top · Antennas, V-Fins, Horns & Crests"),
        BODY("Body", "Torso Chassis · Tap any body armor"),
        CHEST_CORE("Core", "Chest Core & Emblem · Tap to equip"),
        BACK_GEAR("Back", "Back & Shoulder Gear · Wings, Guns & Halo"),
        LEGS("Legs", "Legs & Mobility · Bipedal, Jets, Treads & More"),
        STYLE("Style", "Armor Finish, Glow Color & 60 FPS Animation")
    }

    private data class GalleryFaceItem(
        val file: File?,
        val displayName: String,
        val packageName: String,
        val thumb: Bitmap?,
        val isBundledSolar: Boolean
    )

    private val draftStore = WatchFaceDraftStore(context)
    private val signingKeyManager = AdbKeyManager(File(context.filesDir, "watchface_signing_key"))
    private val watchFaceLibraryDir: File get() = File(context.filesDir, "watchface_library").apply { mkdirs() }
    private var currentSpec = WatchFaceSpec.ROBOT_PRESETS.first().second.copy(versionCode = 1)
    private var activeBuildMode = BuildMode.LOAD_APK
    private var activeCategory = BuilderCategory.LEFT_ARM
    private var suppressUiSync = false
    private var suppressModeTabSync = false
    private var isBuilding = false

    // Direct Loaded APK Editor state
    private var loadedProject: WffApkEditor.LoadedApkProject? = null
    private var selectedDrawableEntry: String? = null
    private val replacedDrawables = LinkedHashMap<String, ByteArray>()
    private var editCustomTextStamp = WffApkEditor.CustomTextStamp(text = "")
    private var suppressEditTextSync = false
    private var suppressInstallCopySync = false

    fun setup() {
        setupBuildModeTabs()
        populateBuilderCategoryBar()
        populateRobotChips()
        populateTemplateChips()
        populateClockFontChips()
        populateHandStyleChips()
        populateBackdropChips()
        populateDialChips()
        populateOuterRingChips()
        populateAccentChips()
        populateTimeColorChips()
        populateDateFormatChips()
        populateComplicationChips()
        populateEditCustomTextChips()
        bindControls()
        renderSavedDrafts()
        applySpecToUi(currentSpec)
        selectBuildMode(BuildMode.LOAD_APK)
        refreshWatchFaceGallery()
    }

    fun onPhotoPicked(uri: Uri) {
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val photosDir = File(context.filesDir, "studio_photos").apply { mkdirs() }
                    val out = File(photosDir, "photo_${System.currentTimeMillis()}.img")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(out).use { output -> input.copyTo(output) }
                    } ?: error("Could not read selected photo.")
                    out.absolutePath
                }
            }.onSuccess { path ->
                currentSpec = currentSpec.copy(
                    backdropStyle = BackdropStyle.CUSTOM_PHOTO,
                    customPhotoPath = path
                )
                syncBackdropSelection()
                refreshPreview()
                showStatus("Photo loaded! Adjust Darken slider so time stays crisp.", isError = false)
            }.onFailure { err ->
                showStatus("Could not load photo: ${err.message}", isError = true)
            }
        }
    }

    fun onApkToEditPicked(uri: Uri) {
        scope.launch {
            showStatus("Loading APK into Watch Face Editor...", isError = false)
            runCatching {
                withContext(Dispatchers.IO) {
                    val fileName = queryFileName(uri) ?: "loaded_face.apk"
                    val editDir = File(context.cacheDir, "studio_edit_src").apply { mkdirs() }
                    val copy = File(editDir, "loaded_source.apk")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(copy).use { output -> input.copyTo(output) }
                    } ?: error("Could not read selected APK.")
                    val proj = WffApkEditor.loadApk(context, copy, fileName.removeSuffix(".apk"))
                    if (proj.isWatchFaceFormat) {
                        val savedCopy = saveApkToLibrary(copy, proj.originalDisplayName)
                        if (savedCopy != null) {
                            proj.copy(sourceApkFile = savedCopy)
                        } else {
                            proj
                        }
                    } else {
                        proj
                    }
                }
            }.onSuccess { project ->
                openLoadedApkProject(project)
                refreshWatchFaceGallery()
            }.onFailure { err ->
                showStatus("Could not load APK: ${err.message}", isError = true)
                Toast.makeText(context, "Could not load APK: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun loadApkFileIntoEditor(apkFile: File, fallbackName: String) {
        scope.launch {
            showStatus("Loading '$fallbackName'...", isError = false)
            runCatching {
                withContext(Dispatchers.IO) {
                    WffApkEditor.loadApk(context, apkFile, fallbackName)
                }
            }.onSuccess { project ->
                openLoadedApkProject(project)
                refreshWatchFaceGallery()
            }.onFailure { err ->
                showStatus("Could not load APK: ${err.message}", isError = true)
                Toast.makeText(context, "Could not load APK: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun saveApkToLibrary(sourceApk: File, displayName: String): File? {
        return runCatching {
            val safeBase = WatchFaceSpec.sanitizeId(displayName).ifBlank { "watchface" }
            val dest = File(watchFaceLibraryDir, "${safeBase}.apk")
            if (sourceApk.canonicalPath != dest.canonicalPath) {
                sourceApk.copyTo(dest, overwrite = true)
            }
            dest
        }.getOrNull()
    }

    private fun extractCircularThumb(apkFile: File, drawableEntries: List<String>, sizePx: Int = 128): Bitmap? {
        val bestEntry = drawableEntries.firstOrNull {
            val leaf = it.substringAfterLast('/').lowercase()
            leaf == "preview.png" || leaf == "preview.webp" || leaf == "preview.jpg"
        } ?: drawableEntries.firstOrNull {
            it.substringAfterLast('/').contains("preview", ignoreCase = true)
        } ?: drawableEntries.firstOrNull {
            val leaf = it.substringAfterLast('/').lowercase()
            leaf.contains("bg") || leaf.contains("dial") || leaf.contains("background")
        } ?: drawableEntries.firstOrNull()

        val bytes = bestEntry?.let { WffApkEditor.readEntryBytes(apkFile, it) } ?: return null
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val scaled = centerCropAndScale(decoded, sizePx, sizePx)
        decoded.recycle()

        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = sizePx / 2f
        canvas.drawCircle(radius, radius, radius - 2f, maskPaint)
        maskPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, 0f, 0f, maskPaint)
        scaled.recycle()

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = 0xFF334155.toInt()
        }
        canvas.drawCircle(radius, radius, radius - 2f, ringPaint)
        return out
    }

    private fun refreshWatchFaceGallery() {
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                val results = mutableListOf<GalleryFaceItem>()
                val seenKeys = mutableSetOf<String>()

                val candidateFiles = buildList {
                    watchFaceLibraryDir.listFiles()
                        ?.filter { it.isFile && it.name.endsWith(".apk", ignoreCase = true) }
                        ?.sortedByDescending { it.lastModified() }
                        ?.let { addAll(it) }
                    File(context.cacheDir, "studio_builds").listFiles()
                        ?.filter {
                            it.isFile && it.name.endsWith(".apk", ignoreCase = true) &&
                                !it.name.equals("preview_test.apk", ignoreCase = true)
                        }
                        ?.sortedByDescending { it.lastModified() }
                        ?.let { addAll(it) }
                }

                for (file in candidateFiles) {
                    val proj = runCatching {
                        WffApkEditor.loadApk(context, file, file.nameWithoutExtension)
                    }.getOrNull() ?: continue
                    if (!proj.isWatchFaceFormat) continue
                    val dedupKey = "${proj.originalPackageName.lowercase()}|${proj.originalDisplayName.lowercase()}"
                    if (!seenKeys.add(dedupKey)) continue
                    val thumb = extractCircularThumb(file, proj.drawableEntries)
                    results.add(
                        GalleryFaceItem(
                            file = file,
                            displayName = proj.originalDisplayName,
                            packageName = proj.originalPackageName,
                            thumb = thumb,
                            isBundledSolar = false
                        )
                    )
                    if (results.size >= 16) break
                }

                // Always include bundled Solar Digital as a 1-tap starter card if not already in library
                val solarKey = "com.joe.watchface.solardigital|solar digital"
                if (seenKeys.none { it.startsWith("com.joe.watchface.solardigital|") } && solarKey !in seenKeys) {
                    val solarThumb = runCatching {
                        val tmpDir = File(context.cacheDir, "studio_edit_src").apply { mkdirs() }
                        val tmpSolar = File(tmpDir, "SolarDigital-Watch8-v1.0.1.apk")
                        if (!tmpSolar.exists()) {
                            context.assets.open("SolarDigital-Watch8-v1.0.1.apk").use { input ->
                                FileOutputStream(tmpSolar).use { output -> input.copyTo(output) }
                            }
                        }
                        val proj = WffApkEditor.loadApk(context, tmpSolar, "Solar Digital")
                        extractCircularThumb(tmpSolar, proj.drawableEntries)
                    }.getOrNull()
                    results.add(
                        GalleryFaceItem(
                            file = null,
                            displayName = "Solar Digital",
                            packageName = "com.joe.watchface.solardigital",
                            thumb = solarThumb,
                            isBundledSolar = true
                        )
                    )
                }
                results
            }

            renderWatchFaceGallery(items)
        }
    }

    private fun renderWatchFaceGallery(items: List<GalleryFaceItem>) {
        val container = b.layoutWatchFaceGallery
        container.removeAllViews()
        b.layoutWatchFaceGallerySection.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        if (items.isEmpty()) return

        val dp = context.resources.displayMetrics.density
        val activeFile = loadedProject?.sourceApkFile?.absolutePath
        val activePkg = loadedProject?.originalPackageName

        items.forEach { item ->
            val isSelected = if (item.file != null) {
                item.file.absolutePath == activeFile
            } else {
                item.isBundledSolar && activePkg == "com.joe.watchface.solardigital" &&
                    loadedProject?.sourceApkFile?.name == "SolarDigital-Watch8-v1.0.1.apk"
            }

            val card = MaterialCardView(context).apply {
                radius = 14f * dp
                strokeWidth = ((if (isSelected) 2.5f else 1f) * dp).toInt()
                strokeColor = ContextCompat.getColor(
                    context,
                    if (isSelected) R.color.accent_primary else R.color.border_subtle
                )
                setCardBackgroundColor(
                    ContextCompat.getColor(
                        context,
                        if (isSelected) R.color.bg_surface else R.color.log_bg
                    )
                )
                layoutParams = LinearLayout.LayoutParams(
                    (82 * dp).toInt(),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (8 * dp).toInt()
                }
                setOnClickListener {
                    if (item.isBundledSolar || item.file == null) {
                        loadBundledSolarDigitalToEdit()
                    } else {
                        loadApkFileIntoEditor(item.file, item.displayName)
                    }
                }
                if (!item.isBundledSolar && item.file != null) {
                    setOnLongClickListener {
                        AlertDialog.Builder(context)
                            .setTitle("Remove from Gallery?")
                            .setMessage("Remove '${item.displayName}' from WatchBeam's gallery? (Your Downloads folder copy will NOT be deleted.)")
                            .setPositiveButton("Remove") { _, _ ->
                                item.file.delete()
                                if (loadedProject?.sourceApkFile?.absolutePath == item.file.absolutePath) {
                                    loadedProject = null
                                    b.watchFacePreview.clearLoadedApkPreview()
                                    b.watchFacePreview.setBlankCanvas(true)
                                    b.tvBuilderSummary.text = "No Watch Face Loaded"
                                    b.layoutLoadedApkEditor.visibility = View.GONE
                                    b.layoutBuildQuickShortcuts.visibility = View.VISIBLE
                                    setBuildButtonsEnabled(true)
                                }
                                refreshWatchFaceGallery()
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                        true
                    }
                }
            }

            val inner = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                val p = (6 * dp).toInt()
                setPadding(p, p, p, p)
            }

            val iv = ImageView(context).apply {
                if (item.thumb != null) {
                    setImageBitmap(item.thumb)
                } else {
                    setImageResource(android.R.drawable.ic_menu_recent_history)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams((60 * dp).toInt(), (60 * dp).toInt())
                contentDescription = item.displayName
            }

            val tv = TextView(context).apply {
                text = item.displayName
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                textSize = 10.5f
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (isSelected) R.color.accent_primary else R.color.text_primary
                    )
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (4 * dp).toInt() }
            }

            inner.addView(iv)
            inner.addView(tv)
            card.addView(inner)
            container.addView(card)
        }
    }

    fun onReplacementDrawablePicked(uri: Uri) {
        val project = loadedProject ?: return
        val entryPath = selectedDrawableEntry ?: return
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    // Determine target dimensions from original drawable so WFF coordinates stay exact
                    val origBytes = replacedDrawables[entryPath]
                        ?: WffApkEditor.readEntryBytes(project.sourceApkFile, entryPath)
                    val origOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    if (origBytes != null) {
                        BitmapFactory.decodeByteArray(origBytes, 0, origBytes.size, origOpts)
                    }
                    val targetW = origOpts.outWidth.takeIf { it > 0 } ?: 450
                    val targetH = origOpts.outHeight.takeIf { it > 0 } ?: 450

                    val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Could not read selected image.")
                    val srcBmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                        ?: error("Selected file is not a supported image.")

                    // Center-crop to match original aspect ratio, then scale to targetW x targetH
                    val outBmp = centerCropAndScale(srcBmp, targetW, targetH)
                    srcBmp.recycle()
                    val pngOut = ByteArrayOutputStream()
                    outBmp.compress(Bitmap.CompressFormat.PNG, 100, pngOut)
                    val pngBytes = pngOut.toByteArray()
                    pngBytes to outBmp
                }
            }.onSuccess { (pngBytes, previewBmp) ->
                replacedDrawables[entryPath] = pngBytes
                b.ivEditDrawablePreview.setImageBitmap(previewBmp)
                val leaf = entryPath.substringAfterLast('/')
                b.tvEditDrawableInfo.text = "$leaf · REPLACED (${previewBmp.width}×${previewBmp.height}, ${pngBytes.size / 1024} KB)"
                refreshLoadedApkPinnedPreview(project)
                showStatus("Replaced $leaf — tap 'Rebuild & Beam Edited APK' to apply!", isError = false)
            }.onFailure { err ->
                showStatus("Could not replace image: ${err.message}", isError = true)
            }
        }
    }

    private fun openLoadedApkProject(project: WffApkEditor.LoadedApkProject) {
        loadedProject = project
        selectedDrawableEntry = null
        replacedDrawables.clear()

        b.layoutLoadedApkEditor.visibility = View.VISIBLE
        val kindTag = if (project.isWatchFaceFormat) "WFF Watch Face" else "Wear OS App (NOT a Watch Face)"
        b.tvLoadedApkSummary.text =
            "Loaded: ${project.originalDisplayName} ($kindTag · ${project.drawableEntries.size} images · v${project.originalVersionCode})"
        b.etEditApkName.setText(project.originalDisplayName)
        b.etEditApkPackage.setText(project.originalPackageName)
        suppressInstallCopySync = true
        try {
            b.switchEditInstallAsCopy.isChecked = false
        } finally {
            suppressInstallCopySync = false
        }
        updateInstallCopyHint(project, installAsCopy = false)

        b.etEditWatchFaceXml.setText(
            project.watchFaceXml ?: "<!-- Not a Watch Face Format APK. Install regular Wear OS apps directly from the Install tab! -->"
        )
        b.etEditWatchFaceXml.isEnabled = project.watchFaceXml != null
        b.layoutAdvancedApkOptions.visibility = View.GONE
        b.btnToggleAdvancedXml.visibility = View.VISIBLE
        b.btnToggleAdvancedXml.text = "Show Advanced XML & Package ID ▾"
        b.layoutEditCustomText.visibility = if (project.watchFaceXml != null) View.VISIBLE else View.GONE
        b.layoutBuildQuickShortcuts.visibility = View.GONE
        editCustomTextStamp = project.watchFaceXml?.let { WffApkEditor.extractCustomTextOverlay(it) }
            ?: WffApkEditor.CustomTextStamp(text = "")
        syncEditCustomTextUi()
        b.btnImportIntoVisualStudio.isEnabled = project.isWatchFaceFormat
        b.btnImportIntoVisualStudio.alpha = if (project.isWatchFaceFormat) 1.0f else 0.45f

        b.layoutEditDrawablePreview.visibility = View.GONE
        b.chipGroupEditDrawables.removeAllViews()
        project.drawableEntries.forEach { entryPath ->
            val leaf = entryPath.substringAfterLast('/')
            val chip = Chip(context).apply {
                text = leaf
                isCheckable = true
                setOnClickListener { showDrawableForEditing(project, entryPath) }
            }
            b.chipGroupEditDrawables.addView(chip)
        }

        if (!project.isWatchFaceFormat) {
            b.watchFacePreview.clearLoadedApkPreview()
            b.watchFacePreview.setBlankCanvas(true)
            b.tvBuilderSummary.text = "Not a Watch Face APK"
            setBuildButtonsEnabled(true)
            showStatus(
                "'${project.originalDisplayName}' is a regular Wear OS app (not a Watch Face). Install it directly from the Install tab instead!",
                isError = true
            )
            Toast.makeText(
                context,
                "This APK is an app, not a Watch Face — install it from the Install tab.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            // Ensure we're on the Edit APK tab and show the loaded watch face + live 12-char text!
            selectBuildMode(BuildMode.LOAD_APK)
            b.tvBuilderSummary.text = project.originalDisplayName
            b.watchFacePreview.setBlankCanvas(false)
            refreshLoadedApkPinnedPreview(project)
            setBuildButtonsEnabled(true)
            if (project.embeddedStudioSpec != null) {
                importLoadedProjectIntoVisualStudio(project, silent = true, keepLoadedPreview = true)
            }
            showStatus("Loaded '${project.originalDisplayName}' — type up to 12 chars & drag on preview!", isError = false)
            b.scrollBuilderWorkbench.post {
                val target = if (b.layoutEditCustomText.visibility == View.VISIBLE) b.layoutEditCustomText else b.layoutLoadedApkEditor
                b.scrollBuilderWorkbench.smoothScrollTo(0, target.top.coerceAtLeast(0))
            }
        }
    }

    private fun updateInstallCopyHint(project: WffApkEditor.LoadedApkProject, installAsCopy: Boolean) {
        if (installAsCopy) {
            val hint = editCustomTextStamp.text.ifBlank { b.etEditApkName.text?.toString().orEmpty() }
            val copyPkg = WffApkEditor.makeCopyPackageName(project.originalPackageName, hint)
            b.etEditApkPackage.setText(copyPkg)
            b.tvEditInstallModeHint.text = "On: installs alongside original as $copyPkg"
        } else {
            b.etEditApkPackage.setText(project.originalPackageName)
            b.tvEditInstallModeHint.text = "Off: updates this watch face in-place (${project.originalPackageName})"
        }
    }

    private fun refreshLoadedApkPinnedPreview(project: WffApkEditor.LoadedApkProject) {
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                val bestEntry = project.drawableEntries.firstOrNull {
                    val leaf = it.substringAfterLast('/').lowercase()
                    leaf == "preview.png" || leaf == "preview.webp" || leaf == "preview.jpg"
                } ?: project.drawableEntries.firstOrNull {
                    it.substringAfterLast('/').contains("preview", ignoreCase = true)
                } ?: project.drawableEntries.firstOrNull {
                    val leaf = it.substringAfterLast('/').lowercase()
                    leaf.contains("bg") || leaf.contains("dial") || leaf.contains("background")
                } ?: project.drawableEntries.maxByOrNull { entry ->
                    replacedDrawables[entry]?.size
                        ?: WffApkEditor.readEntryBytes(project.sourceApkFile, entry)?.size
                        ?: 0
                }
                val bytes = bestEntry?.let { entry ->
                    replacedDrawables[entry] ?: WffApkEditor.readEntryBytes(project.sourceApkFile, entry)
                }
                bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
            if (loadedProject?.sourceApkFile == project.sourceApkFile && bmp != null) {
                b.watchFacePreview.setLoadedApkPreview(bmp, editCustomTextStamp)
            }
        }
    }

    private fun showDrawableForEditing(project: WffApkEditor.LoadedApkProject, entryPath: String) {
        selectedDrawableEntry = entryPath
        scope.launch {
            val pair = withContext(Dispatchers.IO) {
                val bytes = replacedDrawables[entryPath]
                    ?: WffApkEditor.readEntryBytes(project.sourceApkFile, entryPath)
                val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                bytes to bmp
            }
            val (bytes, bmp) = pair
            b.layoutEditDrawablePreview.visibility = View.VISIBLE
            val leaf = entryPath.substringAfterLast('/')
            if (bmp != null) {
                b.ivEditDrawablePreview.setImageBitmap(bmp)
                val tag = if (replacedDrawables.containsKey(entryPath)) "REPLACED" else "Original"
                b.tvEditDrawableInfo.text = "$leaf · $tag (${bmp.width}×${bmp.height}, ${(bytes?.size ?: 0) / 1024} KB)"
            } else {
                b.tvEditDrawableInfo.text = "$leaf (${(bytes?.size ?: 0) / 1024} KB)"
            }
        }
    }

    private fun importLoadedProjectIntoVisualStudio(
        project: WffApkEditor.LoadedApkProject,
        silent: Boolean = false,
        keepLoadedPreview: Boolean = false
    ) {
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                val photosDir = File(context.filesDir, "studio_photos")
                WffApkEditor.inferStudioSpec(project, photosDir)
            }
            if (!keepLoadedPreview) {
                b.watchFacePreview.clearLoadedApkPreview()
            }
            currentSpec = imported
            applySpecToUi(imported)
            if (keepLoadedPreview) {
                b.tvBuilderSummary.text = "${project.originalDisplayName} (Loaded APK)"
            }
            if (!silent) {
                showStatus("Imported '${project.originalDisplayName}' into Visual Studio preview above!", isError = false)
                Toast.makeText(context, "Loaded into Visual Studio preview above!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun loadBundledSolarDigitalToEdit() {
        scope.launch {
            showStatus("Loading Solar Digital into editor...", isError = false)
            runCatching {
                withContext(Dispatchers.IO) {
                    val editDir = File(context.cacheDir, "studio_edit_src").apply { mkdirs() }
                    val copy = File(editDir, "SolarDigital-Watch8-v1.0.1.apk")
                    context.assets.open("SolarDigital-Watch8-v1.0.1.apk").use { input ->
                        FileOutputStream(copy).use { output -> input.copyTo(output) }
                    }
                    WffApkEditor.loadApk(context, copy, "Solar Digital")
                }
            }.onSuccess { project ->
                openLoadedApkProject(project)
                refreshWatchFaceGallery()
            }.onFailure { err ->
                showStatus("Could not load Solar Digital: ${err.message}", isError = true)
            }
        }
    }

    private fun rebuildEditedApk(beamToWatch: Boolean) {
        val project = loadedProject ?: return
        if (isBuilding) return
        isBuilding = true
        setBuildButtonsEnabled(false)

        val newName = b.etEditApkName.text?.toString()?.trim().orEmpty().ifBlank { project.originalDisplayName }
        val newPkg = b.etEditApkPackage.text?.toString()?.trim().orEmpty().ifBlank { project.originalPackageName }
        val newVersion = project.originalVersionCode + 1
        val editedXml = if (project.watchFaceXml != null) {
            b.etEditWatchFaceXml.text?.toString()
        } else {
            null
        }

        showStatus("Validating XML, repacking APK & signing v2+v3...", isError = false)

        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val identity = signingKeyManager.getOrCreateIdentity("WatchBeamStudio")
                    val outDir = File(context.cacheDir, "studio_builds").apply { mkdirs() }
                    val safeName = "${WatchFaceSpec.sanitizeId(newName)}_edit_v$newVersion.apk"
                    val outApk = File(outDir, safeName)
                    val built = WffApkEditor.rebuildAndSign(
                        project = project,
                        newPackageName = newPkg,
                        newDisplayName = newName,
                        newVersionCode = newVersion,
                        editedWatchFaceXml = editedXml,
                        replacedDrawables = replacedDrawables,
                        signingIdentity = identity,
                        workDir = File(outDir, "edit_work"),
                        outputSignedApk = outApk
                    )
                    if (project.isWatchFaceFormat) {
                        saveApkToLibrary(built, newName)
                    }
                    built
                }
            }

            isBuilding = false
            setBuildButtonsEnabled(true)

            result.onSuccess { signedApk ->
                refreshWatchFaceGallery()
                val kb = (signedApk.length() / 1024L).coerceAtLeast(1L)
                if (beamToWatch) {
                    showStatus("Rebuilt & signed edited APK ($kb KB) — beaming to Watch8...", isError = false)
                    onBeamBuiltApk(signedApk, newName, newPkg, "1.0.$newVersion", project.isWatchFaceFormat)
                } else {
                    val saved = withContext(Dispatchers.IO) {
                        WatchMediaSaver.saveBackupApkToDownloads(context, signedApk, signedApk.name)
                    }
                    saved.onSuccess { dest ->
                        showStatus("Saved edited APK ($kb KB) → $dest", isError = false)
                        Toast.makeText(context, "Saved edited APK to $dest", Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        showStatus("Rebuilt APK, but could not save to Downloads: ${err.message}", isError = true)
                    }
                }
            }.onFailure { err ->
                showStatus("Rebuild failed: ${err.message}", isError = true)
                Toast.makeText(context, "Rebuild failed: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun launchLivePreviewForLoadedApk() {
        val project = loadedProject ?: return
        val editedXml = if (project.watchFaceXml != null) {
            b.etEditWatchFaceXml.text?.toString()
        } else {
            null
        }
        val displayName = b.etEditApkName.text?.toString()?.trim().orEmpty().ifBlank { project.originalDisplayName }
        scope.launch {
            val (xmlFile, drawDir) = withContext(Dispatchers.IO) {
                val previewDir = File(context.cacheDir, "studio_live_preview").apply {
                    if (exists()) deleteRecursively()
                    mkdirs()
                }
                val xmlOut = if (!editedXml.isNullOrBlank()) {
                    File(previewDir, "watchface_override.xml").apply { writeText(editedXml, Charsets.UTF_8) }
                } else {
                    null
                }
                val drOut = if (replacedDrawables.isNotEmpty()) {
                    File(previewDir, "drawables").apply {
                        mkdirs()
                        replacedDrawables.forEach { (entryPath, bytes) ->
                            val leaf = entryPath.substringAfterLast('/')
                            if (leaf.endsWith(".png", ignoreCase = true)) {
                                File(this, leaf).writeBytes(bytes)
                            }
                        }
                    }
                } else {
                    null
                }
                xmlOut to drOut
            }
            onPreviewLiveApk(project.sourceApkFile, displayName, xmlFile, drawDir)
        }
    }

    private fun bindControls() {
        b.btnStudioLoadApk.setOnClickListener { onPickApkToEditRequested() }
        b.btnStudioEditSolar.setOnClickListener { loadBundledSolarDigitalToEdit() }
        b.btnQuickOpenRobots.setOnClickListener { selectBuildMode(BuildMode.ROBOTS) }
        b.btnQuickOpenCustom.setOnClickListener { selectBuildMode(BuildMode.CUSTOM) }
        b.btnToggleAdvancedXml.setOnClickListener {
            val showing = b.layoutAdvancedApkOptions.visibility == View.VISIBLE
            b.layoutAdvancedApkOptions.visibility = if (showing) View.GONE else View.VISIBLE
            b.btnToggleAdvancedXml.text = if (showing) {
                "Show Advanced XML & Package ID ▾"
            } else {
                "Hide Advanced XML & Package ID ▴"
            }
        }
        b.switchEditInstallAsCopy.setOnCheckedChangeListener { _, checked ->
            if (suppressInstallCopySync) return@setOnCheckedChangeListener
            val proj = loadedProject ?: return@setOnCheckedChangeListener
            updateInstallCopyHint(proj, installAsCopy = checked)
        }
        b.watchFacePreview.onTextDragged = { xRatio, yRatio ->
            editCustomTextStamp = editCustomTextStamp.copy(xRatio = xRatio, yRatio = yRatio)
            syncCustomTextIntoEditedXml()
            showStatus("Positioned text at (${(xRatio * 100).toInt()}%, ${(yRatio * 100).toInt()}%) — ready to beam!", isError = false)
        }
        b.btnStudioPreviewLive.setOnClickListener { launchLivePreviewForLoadedApk() }
        b.btnImportIntoVisualStudio.setOnClickListener {
            loadedProject?.let {
                importLoadedProjectIntoVisualStudio(it, silent = false, keepLoadedPreview = false)
                selectBuildMode(if (it.embeddedStudioSpec?.robotEnabled == true) BuildMode.ROBOTS else BuildMode.CUSTOM)
            }
        }
        b.btnReplaceDrawableImage.setOnClickListener { onPickReplacementDrawableRequested() }
        b.btnRebuildAndBeamEdited.setOnClickListener { rebuildEditedApk(beamToWatch = true) }
        b.btnSaveEditedApk.setOnClickListener { rebuildEditedApk(beamToWatch = false) }
        b.btnCloseLoadedApkEditor.setOnClickListener {
            loadedProject = null
            selectedDrawableEntry = null
            replacedDrawables.clear()
            b.watchFacePreview.clearLoadedApkPreview()
            b.watchFacePreview.setBlankCanvas(true)
            b.tvBuilderSummary.text = "No Watch Face Loaded"
            b.layoutLoadedApkEditor.visibility = View.GONE
            b.layoutBuildQuickShortcuts.visibility = View.VISIBLE
            setBuildButtonsEnabled(true)
            refreshWatchFaceGallery()
            showStatus("Cleared watch face — tap a face in your gallery or open Robots.", isError = false)
        }

        b.switchStudioAodPreview.setOnCheckedChangeListener { _, isChecked ->
            b.watchFacePreview.setAmbientPreview(isChecked)
        }

        b.switchStudioRobotEnabled.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(robotEnabled = checked)
            b.gridRobotParts.alpha = if (checked) 1.0f else 0.45f
            refreshPreview()
        }

        b.btnRobotMirrorArms.setOnClickListener {
            currentSpec = if (activeCategory == BuilderCategory.LEFT_ARM) {
                currentSpec.copy(robotEnabled = true, robotRightArm = currentSpec.robotArms)
            } else {
                currentSpec.copy(robotEnabled = true, robotArms = currentSpec.robotRightArm)
            }
            ensureRobotSwitchOn()
            refreshPreview()
            renderVisualPartGrid()
            showStatus("Matched both arms to ${currentSpec.robotArms.label}!", isError = false)
        }

        b.btnStudioRandomRobot.setOnClickListener {
            loadedProject = null
            b.watchFacePreview.clearLoadedApkPreview()
            b.layoutLoadedApkEditor.visibility = View.GONE
            val rnd = java.util.Random()
            val head = RobotHeadStyle.entries[rnd.nextInt(RobotHeadStyle.entries.size)]
            val eyes = RobotEyeStyle.entries[rnd.nextInt(RobotEyeStyle.entries.size)]
            val top = RobotHeadTopStyle.entries[rnd.nextInt(RobotHeadTopStyle.entries.size)]
            val body = RobotBodyStyle.entries[rnd.nextInt(RobotBodyStyle.entries.size)]
            val core = RobotChestCoreStyle.entries[rnd.nextInt(RobotChestCoreStyle.entries.size)]
            val back = RobotBackGearStyle.entries[rnd.nextInt(RobotBackGearStyle.entries.size)]
            val leftArm = RobotArmStyle.entries[rnd.nextInt(RobotArmStyle.entries.size)]
            val rightArm = RobotArmStyle.entries[rnd.nextInt(RobotArmStyle.entries.size)]
            val leg = RobotLegStyle.entries[rnd.nextInt(RobotLegStyle.entries.size)]
            val armor = RobotArmorFinish.entries[rnd.nextInt(RobotArmorFinish.entries.size)]
            val anim = RobotAnimMode.entries[rnd.nextInt(RobotAnimMode.entries.size)]
            val pickedAccent = WatchFaceSpec.ACCENT_PALETTE[rnd.nextInt(WatchFaceSpec.ACCENT_PALETTE.size)].second
            val newName = "Custom Bot ${10 + rnd.nextInt(89)}"
            currentSpec = currentSpec.copy(
                id = WatchFaceSpec.idFromName(newName),
                name = newName,
                robotEnabled = true,
                robotHead = head,
                robotEyes = eyes,
                robotHeadTop = top,
                robotBody = body,
                robotChestCore = core,
                robotBackGear = back,
                robotArms = leftArm,
                robotRightArm = rightArm,
                robotLegs = leg,
                robotArmor = armor,
                robotAnim = anim,
                accentColorHex = pickedAccent
            )
            applySpecToUi(currentSpec)
            showStatus(
                "Randomized: L=${leftArm.label}, R=${rightArm.label}, ${head.label} + ${back.label}!",
                isError = false
            )
        }

        b.etStudioFaceName.doAfterTextChanged { text ->
            if (suppressUiSync) return@doAfterTextChanged
            val name = text?.toString()?.trim().orEmpty().ifBlank { "My Watch8 Face" }
            currentSpec = currentSpec.copy(
                name = name,
                id = WatchFaceSpec.idFromName(name)
            )
            if (loadedProject == null) {
                b.tvBuilderSummary.text = name
            }
            b.tvStudioPackageId.text = "Package: ${currentSpec.packageName} · v1.0.${currentSpec.versionCode}"
        }

        b.etEditCustomText.doAfterTextChanged { text ->
            if (suppressEditTextSync) return@doAfterTextChanged
            val value = text?.toString()?.trim().orEmpty().take(WffApkEditor.MAX_CUSTOM_TEXT_LENGTH)
            editCustomTextStamp = editCustomTextStamp.copy(text = value)
            syncCustomTextIntoEditedXml()
            loadedProject?.let { proj ->
                if (b.switchEditInstallAsCopy.isChecked) {
                    updateInstallCopyHint(proj, installAsCopy = true)
                }
            }
        }

        b.switchEditCustomTextPill.setOnCheckedChangeListener { _, checked ->
            if (suppressEditTextSync) return@setOnCheckedChangeListener
            editCustomTextStamp = editCustomTextStamp.copy(showPill = checked)
            syncCustomTextIntoEditedXml()
        }

        b.etStudioSignature.doAfterTextChanged { text ->
            if (suppressUiSync) return@doAfterTextChanged
            val sig = text?.toString()?.trim().orEmpty().take(WffApkEditor.MAX_CUSTOM_TEXT_LENGTH)
            currentSpec = currentSpec.copy(customSignature = sig)
            if (loadedProject?.watchFaceXml != null) {
                editCustomTextStamp = editCustomTextStamp.copy(text = sig)
                suppressEditTextSync = true
                try {
                    if (b.etEditCustomText.text?.toString() != sig) {
                        b.etEditCustomText.setText(sig)
                    }
                } finally {
                    suppressEditTextSync = false
                }
                syncCustomTextIntoEditedXml()
            } else {
                refreshPreview()
            }
        }

        b.chipGroupClockStyle.setOnCheckedStateChangeListener { _, checkedIds ->
            if (suppressUiSync) return@setOnCheckedStateChangeListener
            val style = when (checkedIds.firstOrNull()) {
                R.id.chipClockAnalog -> ClockStyle.ANALOG
                R.id.chipClockHybrid -> ClockStyle.HYBRID
                else -> ClockStyle.DIGITAL
            }
            currentSpec = currentSpec.copy(clockStyle = style)
            refreshPreview()
        }

        b.switchStudio24Hour.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(use24Hour = checked)
            refreshPreview()
        }

        b.switchStudioSeconds.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showSeconds = checked)
            refreshPreview()
        }

        b.switchStudioSweepSeconds.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(sweepSeconds = checked)
            refreshPreview()
        }

        b.btnStudioPickPhoto.setOnClickListener { onPickPhotoRequested() }

        b.seekStudioDim.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                b.tvStudioDimLabel.text = "Background Darken (for crisp text): $progress%"
                if (!suppressUiSync && fromUser) {
                    currentSpec = currentSpec.copy(bgDimPercent = progress)
                    refreshPreview()
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        b.switchStudioDate.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showDate = checked)
            b.chipGroupDateFormat.alpha = if (checked) 1.0f else 0.45f
            refreshPreview()
        }

        b.switchStudioWeather.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showWeather = checked)
            refreshPreview()
        }

        b.switchStudioSteps.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showSteps = checked)
            refreshPreview()
        }

        b.switchStudioDistanceKm.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showDistanceKm = checked)
            refreshPreview()
        }

        b.switchStudioHeartRate.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showHeartRate = checked)
            refreshPreview()
        }

        b.switchStudioBatteryText.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showBatteryText = checked)
            refreshPreview()
        }

        b.switchStudioComplications.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showComplications = checked)
            val compAlpha = if (checked) 1.0f else 0.45f
            b.chipGroupLeftComplication.alpha = compAlpha
            b.chipGroupRightComplication.alpha = compAlpha
            refreshPreview()
        }

        b.btnStudioSaveDraft.setOnClickListener {
            draftStore.saveOrUpdate(currentSpec)
            renderSavedDrafts()
            Toast.makeText(context, "Saved draft '${currentSpec.name}'", Toast.LENGTH_SHORT).show()
        }

        b.btnStudioTestInPreview.setOnClickListener {
            if (activeBuildMode == BuildMode.LOAD_APK) {
                if (loadedProject?.watchFaceXml != null) launchLivePreviewForLoadedApk()
            } else {
                testCurrentDesignInPreview()
            }
        }

        b.btnStudioBuildAndBeam.setOnClickListener {
            if (activeBuildMode == BuildMode.LOAD_APK) {
                if (loadedProject != null) rebuildEditedApk(beamToWatch = true)
            } else {
                compileCustomWatchFace(beamToWatch = true)
            }
        }

        b.btnStudioSaveApk.setOnClickListener {
            if (activeBuildMode == BuildMode.LOAD_APK) {
                if (loadedProject != null) rebuildEditedApk(beamToWatch = false)
            } else {
                compileCustomWatchFace(beamToWatch = false)
            }
        }
    }

    private fun testCurrentDesignInPreview() {
        if (isBuilding) return
        isBuilding = true
        setBuildButtonsEnabled(false)
        val previewSpec = currentSpec
        showStatus("Compiling '${previewSpec.name}' for 60 FPS Preview & WFF v2 check...", isError = false)

        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val identity = signingKeyManager.getOrCreateIdentity("WatchBeamStudio")
                    val assets = WatchFaceArtworkRenderer.renderAllAssets(previewSpec)
                    val outDir = File(context.cacheDir, "studio_builds").apply { mkdirs() }
                    val outApk = File(outDir, "preview_test.apk")
                    context.assets.open(WatchFaceApkBuilder.TEMPLATE_ASSET_NAME).use { tplStream ->
                        WatchFaceApkBuilder.buildAndSign(
                            templateStream = tplStream,
                            spec = previewSpec,
                            assets = assets,
                            signingIdentity = identity,
                            workDir = File(outDir, "work_preview"),
                            outputSignedApk = outApk
                        )
                    }
                    val report = WffValidator.validateApk(outApk)
                    outApk to report
                }
            }

            isBuilding = false
            setBuildButtonsEnabled(true)

            result.onSuccess { (apkFile, report) ->
                if (report.errorCount > 0) {
                    showStatus("WFF v2 check flagged ${report.errorCount} issue(s) — inspect in Preview tab.", isError = true)
                } else {
                    showStatus("WFF v2 valid (${report.drawableCount} drawables) — opening 60 FPS Preview...", isError = false)
                }
                onPreviewLiveApk(apkFile, previewSpec.name, null, null)
            }.onFailure { err ->
                showStatus("Preview build failed: ${err.message}", isError = true)
            }
        }
    }

    private fun compileCustomWatchFace(beamToWatch: Boolean) {
        if (isBuilding) return
        isBuilding = true
        setBuildButtonsEnabled(false)

        val existingDraft = draftStore.loadAll().firstOrNull { it.id == currentSpec.id }
        val buildVersion = if (existingDraft != null) existingDraft.versionCode + 1 else currentSpec.versionCode
        val buildSpec = currentSpec.copy(versionCode = buildVersion)
        currentSpec = buildSpec
        draftStore.saveOrUpdate(buildSpec)
        renderSavedDrafts()
        b.tvStudioPackageId.text = "Package: ${buildSpec.packageName} · v1.0.${buildSpec.versionCode}"

        showStatus("Compiling WFF v2 XML, rendering 450×450 PNGs & signing APK...", isError = false)

        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val identity = signingKeyManager.getOrCreateIdentity("WatchBeamStudio")
                    val assets = WatchFaceArtworkRenderer.renderAllAssets(buildSpec)
                    val outDir = File(context.cacheDir, "studio_builds").apply { mkdirs() }
                    val safeFileName = "${WatchFaceSpec.sanitizeId(buildSpec.name)}_v${buildSpec.versionCode}.apk"
                    val signedApk = File(outDir, safeFileName)
                    context.assets.open(WatchFaceApkBuilder.TEMPLATE_ASSET_NAME).use { tplStream ->
                        WatchFaceApkBuilder.buildAndSign(
                            templateStream = tplStream,
                            spec = buildSpec,
                            assets = assets,
                            signingIdentity = identity,
                            workDir = File(outDir, "work"),
                            outputSignedApk = signedApk
                        )
                    }
                    val report = WffValidator.validateApk(signedApk)
                    if (!report.isCleanWff) {
                        val firstErr = report.issues.firstOrNull { it.severity == WffValidator.Severity.ERROR }?.message
                            ?: "WFF v2 validation failed."
                        error("WFF v2 validation failed: $firstErr")
                    }
                    saveApkToLibrary(signedApk, buildSpec.name)
                    signedApk
                }
            }

            isBuilding = false
            setBuildButtonsEnabled(true)

            result.onSuccess { apkFile ->
                refreshWatchFaceGallery()
                val kb = (apkFile.length() / 1024L).coerceAtLeast(1L)
                if (beamToWatch) {
                    showStatus("Built verified WFF v2 APK ($kb KB) — beaming to Watch8...", isError = false)
                    onBeamBuiltApk(apkFile, buildSpec.name, buildSpec.packageName, "1.0.${buildSpec.versionCode}", true)
                } else {
                    val saved = withContext(Dispatchers.IO) {
                        WatchMediaSaver.saveBackupApkToDownloads(context, apkFile, apkFile.name)
                    }
                    saved.onSuccess { dest ->
                        showStatus("Saved signed watch face APK ($kb KB) → $dest", isError = false)
                        Toast.makeText(context, "Saved APK to $dest", Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        showStatus("Built APK, but could not save to Downloads: ${err.message}", isError = true)
                    }
                }
            }.onFailure { err ->
                showStatus("Build failed: ${err.message}", isError = true)
            }
        }
    }

    private fun centerCropAndScale(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val targetRatio = targetW.toFloat() / targetH.toFloat()
        val srcRatio = src.width.toFloat() / src.height.toFloat()
        val cropRect = if (srcRatio > targetRatio) {
            val newW = (src.height * targetRatio).toInt().coerceIn(1, src.width)
            val left = (src.width - newW) / 2
            Rect(left, 0, left + newW, src.height)
        } else {
            val newH = (src.width / targetRatio).toInt().coerceIn(1, src.height)
            val top = (src.height - newH) / 2
            Rect(0, top, src.width, top + newH)
        }
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, cropRect, RectF(0f, 0f, targetW.toFloat(), targetH.toFloat()), null)
        return out
    }

    private fun queryFileName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun setupBuildModeTabs() {
        b.tabBuildMode.removeAllTabs()
        BuildMode.entries.forEach { mode ->
            b.tabBuildMode.addTab(b.tabBuildMode.newTab().setText(mode.label).setTag(mode))
        }
        b.tabBuildMode.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab?) {
                if (suppressModeTabSync) return
                val mode = tab?.tag as? BuildMode ?: return
                selectBuildMode(mode)
            }
            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab?) = Unit
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab?) = Unit
        })
    }

    private fun selectBuildMode(mode: BuildMode) {
        activeBuildMode = mode
        suppressModeTabSync = true
        try {
            val targetIdx = BuildMode.entries.indexOf(mode)
            if (targetIdx >= 0 && b.tabBuildMode.selectedTabPosition != targetIdx) {
                b.tabBuildMode.getTabAt(targetIdx)?.select()
            }
        } finally {
            suppressModeTabSync = false
        }

        when (mode) {
            BuildMode.LOAD_APK -> {
                b.scrollRobotCategoryBar.visibility = View.GONE
                b.btnStudioRandomRobot.visibility = View.GONE
                b.panelRobotVisualPicker.visibility = View.GONE
                b.panelRobotStyle.visibility = View.GONE
                b.panelWatchFaceSettings.visibility = View.GONE
                b.panelLoadApkWorkspace.visibility = View.VISIBLE

                val proj = loadedProject
                if (proj != null && proj.isWatchFaceFormat) {
                    b.layoutLoadedApkEditor.visibility = View.VISIBLE
                    b.layoutBuildQuickShortcuts.visibility = View.GONE
                    b.tvBuilderSummary.text = proj.originalDisplayName
                    b.watchFacePreview.setBlankCanvas(false)
                    refreshLoadedApkPinnedPreview(proj)
                } else {
                    b.layoutLoadedApkEditor.visibility = View.GONE
                    b.layoutBuildQuickShortcuts.visibility = View.VISIBLE
                    b.watchFacePreview.clearLoadedApkPreview()
                    b.watchFacePreview.setBlankCanvas(true)
                    b.tvBuilderSummary.text = "No Watch Face Loaded"
                }
            }
            BuildMode.ROBOTS -> {
                b.scrollRobotCategoryBar.visibility = View.VISIBLE
                b.btnStudioRandomRobot.visibility = View.VISIBLE
                b.panelLoadApkWorkspace.visibility = View.GONE
                b.panelWatchFaceSettings.visibility = View.GONE
                b.watchFacePreview.clearLoadedApkPreview()
                b.watchFacePreview.setBlankCanvas(false)
                if (!currentSpec.robotEnabled) {
                    currentSpec = currentSpec.copy(robotEnabled = true)
                    ensureRobotSwitchOn()
                }
                b.tvBuilderSummary.text = currentSpec.name
                refreshPreview()
                selectCategory(activeCategory)
            }
            BuildMode.CUSTOM -> {
                b.scrollRobotCategoryBar.visibility = View.GONE
                b.btnStudioRandomRobot.visibility = View.GONE
                b.panelLoadApkWorkspace.visibility = View.GONE
                b.panelRobotVisualPicker.visibility = View.GONE
                b.panelRobotStyle.visibility = View.GONE
                b.panelWatchFaceSettings.visibility = View.VISIBLE
                b.watchFacePreview.clearLoadedApkPreview()
                b.watchFacePreview.setBlankCanvas(false)
                if (currentSpec.robotEnabled) {
                    currentSpec = currentSpec.copy(robotEnabled = false)
                    suppressUiSync = true
                    try {
                        b.switchStudioRobotEnabled.isChecked = false
                    } finally {
                        suppressUiSync = false
                    }
                }
                b.tvBuilderSummary.text = currentSpec.name
                refreshPreview()
            }
        }
        setBuildButtonsEnabled(!isBuilding)
        b.scrollBuilderWorkbench.scrollTo(0, 0)
    }

    private fun populateBuilderCategoryBar() {
        b.chipGroupBuilderCategory.removeAllViews()
        BuilderCategory.entries.forEach { cat ->
            val chip = Chip(context).apply {
                text = cat.label
                isCheckable = true
                tag = cat
                isChecked = cat == activeCategory
                setOnClickListener { selectCategory(cat) }
            }
            b.chipGroupBuilderCategory.addView(chip)
        }
    }

    private fun selectCategory(cat: BuilderCategory) {
        activeCategory = cat
        selectChipByTag(b.chipGroupBuilderCategory, cat)
        if (activeBuildMode != BuildMode.ROBOTS) return
        when (cat) {
            BuilderCategory.STYLE -> {
                b.panelRobotVisualPicker.visibility = View.GONE
                b.panelRobotStyle.visibility = View.VISIBLE
            }
            else -> {
                b.panelRobotVisualPicker.visibility = View.VISIBLE
                b.panelRobotStyle.visibility = View.GONE
                b.tvRobotCategoryTitle.text = cat.heading
                when (cat) {
                    BuilderCategory.LEFT_ARM -> {
                        b.btnRobotMirrorArms.visibility = View.VISIBLE
                        b.btnRobotMirrorArms.text = "Copy L → R"
                    }
                    BuilderCategory.RIGHT_ARM -> {
                        b.btnRobotMirrorArms.visibility = View.VISIBLE
                        b.btnRobotMirrorArms.text = "Copy R → L"
                    }
                    else -> b.btnRobotMirrorArms.visibility = View.GONE
                }
                renderVisualPartGrid()
            }
        }
        b.scrollBuilderWorkbench.scrollTo(0, 0)
    }

    private fun renderVisualPartGrid() {
        val grid = b.gridRobotParts
        grid.removeAllViews()
        val dp = context.resources.displayMetrics.density
        val thumbPx = (64 * dp).toInt().coerceIn(72, 160)

        fun addTile(label: String, thumb: Bitmap, selected: Boolean, onSelect: () -> Unit) {
            val card = MaterialCardView(context).apply {
                radius = 12f * dp
                strokeWidth = ((if (selected) 2.5f else 1f) * dp).toInt()
                strokeColor = ContextCompat.getColor(
                    context,
                    if (selected) R.color.accent_primary else R.color.border_subtle
                )
                setCardBackgroundColor(
                    ContextCompat.getColor(
                        context,
                        if (selected) R.color.bg_surface_alt else R.color.bg_surface
                    )
                )
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    val m = (4 * dp).toInt()
                    setMargins(m, m, m, m)
                }
                setOnClickListener {
                    ensureRobotSwitchOn()
                    onSelect()
                    refreshPreview()
                    renderVisualPartGrid()
                }
            }

            val inner = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                val p = (6 * dp).toInt()
                setPadding(p, p, p, p)
            }

            val iv = ImageView(context).apply {
                setImageBitmap(thumb)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams((58 * dp).toInt(), (58 * dp).toInt())
                contentDescription = label
            }
            val tv = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                maxLines = 1
                textSize = 11f
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (selected) R.color.accent_primary else R.color.text_primary
                    )
                )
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

        when (activeCategory) {
            BuilderCategory.LEFT_ARM -> RobotArmStyle.entries.forEach { arm ->
                addTile(arm.label, RobotArtworkRenderer.renderArmThumbnail(currentSpec, arm, isRight = false, thumbPx), currentSpec.robotArms == arm) {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotArms = arm)
                }
            }
            BuilderCategory.RIGHT_ARM -> RobotArmStyle.entries.forEach { arm ->
                addTile(arm.label, RobotArtworkRenderer.renderArmThumbnail(currentSpec, arm, isRight = true, thumbPx), currentSpec.robotRightArm == arm) {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotRightArm = arm)
                }
            }
            BuilderCategory.HEAD -> RobotHeadStyle.entries.forEach { head ->
                addTile(head.label, RobotArtworkRenderer.renderHeadThumbnail(currentSpec, head, thumbPx), currentSpec.robotHead == head) {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotHead = head)
                }
            }
            BuilderCategory.EYES -> RobotEyeStyle.entries.forEach { eyes ->
                addTile(eyes.label, RobotArtworkRenderer.renderEyesThumbnail(currentSpec, eyes, thumbPx), currentSpec.robotEyes == eyes) {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotEyes = eyes)
                }
            }
            BuilderCategory.HEAD_TOP -> RobotHeadTopStyle.entries.forEach { top ->
                addTile(top.label, RobotArtworkRenderer.renderHeadTopThumbnail(currentSpec, top, thumbPx), currentSpec.robotHeadTop == top) {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotHeadTop = top)
                }
            }
            BuilderCategory.BODY -> RobotBodyStyle.entries.forEach { body ->
                addTile(body.label, RobotArtworkRenderer.renderBodyThumbnail(currentSpec, body, thumbPx), currentSpec.robotBody == body) {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotBody = body)
                }
            }
            BuilderCategory.CHEST_CORE -> RobotChestCoreStyle.entries.forEach { core ->
                addTile(core.label, RobotArtworkRenderer.renderCoreThumbnail(currentSpec, core, thumbPx), currentSpec.robotChestCore == core) {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotChestCore = core)
                }
            }
            BuilderCategory.BACK_GEAR -> RobotBackGearStyle.entries.forEach { gear ->
                addTile(gear.label, RobotArtworkRenderer.renderBackGearThumbnail(currentSpec, gear, thumbPx), currentSpec.robotBackGear == gear) {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotBackGear = gear)
                }
            }
            BuilderCategory.LEGS -> RobotLegStyle.entries.forEach { legs ->
                addTile(legs.label, RobotArtworkRenderer.renderLegsThumbnail(currentSpec, legs, thumbPx), currentSpec.robotLegs == legs) {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotLegs = legs)
                }
            }
            BuilderCategory.STYLE -> Unit
        }
    }

    private fun populateRobotChips() {
        b.chipGroupRobotPresets.removeAllViews()
        WatchFaceSpec.ROBOT_PRESETS.forEach { (label, presetSpec) ->
            val chip = Chip(context).apply {
                text = label
                isCheckable = false
                chipStrokeWidth = 2f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(presetSpec.accentColorHex))
                setOnClickListener {
                    currentSpec = presetSpec.copy(versionCode = 1)
                    applySpecToUi(currentSpec)
                    showStatus("Loaded '$label' — tap L-Arm, R-Arm, Head, Eyes, Top, Body, Core, Back or Legs!", isError = false)
                }
            }
            b.chipGroupRobotPresets.addView(chip)
        }

        b.chipGroupRobotArmor.removeAllViews()
        RobotArmorFinish.entries.forEach { armor ->
            val chip = Chip(context).apply {
                text = armor.label
                isCheckable = true
                tag = armor
                chipStrokeWidth = 2f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(armor.primaryHex))
                setOnClickListener {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotArmor = armor)
                    ensureRobotSwitchOn()
                    refreshPreview()
                }
            }
            b.chipGroupRobotArmor.addView(chip)
        }

        b.chipGroupRobotGlow.removeAllViews()
        WatchFaceSpec.ACCENT_PALETTE.forEach { (label, hex) ->
            val chip = Chip(context).apply {
                text = label
                isCheckable = true
                tag = hex
                chipStrokeWidth = 2f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(hex))
                setOnClickListener {
                    currentSpec = currentSpec.copy(accentColorHex = hex)
                    syncAccentChips(hex)
                    refreshPreview()
                }
            }
            b.chipGroupRobotGlow.addView(chip)
        }

        b.chipGroupRobotAnim.removeAllViews()
        RobotAnimMode.entries.forEach { anim ->
            val chip = Chip(context).apply {
                text = anim.label
                isCheckable = true
                tag = anim
                setOnClickListener {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotAnim = anim)
                    ensureRobotSwitchOn()
                    refreshPreview()
                }
            }
            b.chipGroupRobotAnim.addView(chip)
        }
    }

    private fun syncAccentChips(hex: String) {
        for (i in 0 until b.chipGroupAccentColor.childCount) {
            val c = b.chipGroupAccentColor.getChildAt(i) as? Chip ?: continue
            c.isChecked = (c.tag as? String).equals(hex, ignoreCase = true)
        }
        for (i in 0 until b.chipGroupRobotGlow.childCount) {
            val c = b.chipGroupRobotGlow.getChildAt(i) as? Chip ?: continue
            c.isChecked = (c.tag as? String).equals(hex, ignoreCase = true)
        }
    }

    private fun ensureRobotSwitchOn() {
        if (!b.switchStudioRobotEnabled.isChecked) {
            suppressUiSync = true
            b.switchStudioRobotEnabled.isChecked = true
            b.gridRobotParts.alpha = 1.0f
            suppressUiSync = false
        }
    }

    private fun populateTemplateChips() {
        b.chipGroupTemplates.removeAllViews()
        WatchFaceSpec.STARTER_TEMPLATES.forEach { (label, templateSpec) ->
            val chip = Chip(context).apply {
                text = label
                isCheckable = false
                chipStrokeWidth = 2f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(templateSpec.accentColorHex))
                setOnClickListener {
                    currentSpec = templateSpec.copy(versionCode = 1)
                    applySpecToUi(currentSpec)
                    showStatus("Loaded '$label' template — customize any component below!", isError = false)
                }
            }
            b.chipGroupTemplates.addView(chip)
        }
    }

    private fun populateClockFontChips() {
        b.chipGroupClockFont.removeAllViews()
        ClockFontStyle.entries.forEach { font ->
            val chip = Chip(context).apply {
                text = font.label
                isCheckable = true
                tag = font
                setOnClickListener {
                    currentSpec = currentSpec.copy(clockFontStyle = font)
                    refreshPreview()
                }
            }
            b.chipGroupClockFont.addView(chip)
        }
    }

    private fun populateHandStyleChips() {
        b.chipGroupHandStyle.removeAllViews()
        HandStyle.entries.forEach { style ->
            val chip = Chip(context).apply {
                text = style.label
                isCheckable = true
                tag = style
                setOnClickListener {
                    currentSpec = currentSpec.copy(handStyle = style)
                    refreshPreview()
                }
            }
            b.chipGroupHandStyle.addView(chip)
        }
    }

    private fun populateBackdropChips() {
        b.chipGroupBackdrop.removeAllViews()
        BackdropStyle.entries.forEach { style ->
            val chip = Chip(context).apply {
                text = style.label
                isCheckable = true
                tag = style
                setOnClickListener {
                    if (style == BackdropStyle.CUSTOM_PHOTO && currentSpec.customPhotoPath == null) {
                        onPickPhotoRequested()
                    } else {
                        currentSpec = currentSpec.copy(backdropStyle = style)
                        refreshPreview()
                    }
                }
            }
            b.chipGroupBackdrop.addView(chip)
        }
    }

    private fun populateDialChips() {
        b.chipGroupDial.removeAllViews()
        DialStyle.entries.forEach { dial ->
            val chip = Chip(context).apply {
                text = dial.label
                isCheckable = true
                tag = dial
                setOnClickListener {
                    currentSpec = currentSpec.copy(dialStyle = dial)
                    refreshPreview()
                }
            }
            b.chipGroupDial.addView(chip)
        }
    }

    private fun populateOuterRingChips() {
        b.chipGroupOuterRing.removeAllViews()
        OuterRingMode.entries.forEach { ring ->
            val chip = Chip(context).apply {
                text = ring.label
                isCheckable = true
                tag = ring
                setOnClickListener {
                    currentSpec = currentSpec.copy(
                        outerRingMode = ring,
                        showBatteryArc = ring != OuterRingMode.NONE
                    )
                    refreshPreview()
                }
            }
            b.chipGroupOuterRing.addView(chip)
        }
    }

    private fun populateAccentChips() {
        b.chipGroupAccentColor.removeAllViews()
        WatchFaceSpec.ACCENT_PALETTE.forEach { (label, hex) ->
            val chip = Chip(context).apply {
                text = label
                isCheckable = true
                tag = hex
                chipStrokeWidth = 2f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(hex))
                setOnClickListener {
                    currentSpec = currentSpec.copy(accentColorHex = hex)
                    refreshPreview()
                }
            }
            b.chipGroupAccentColor.addView(chip)
        }
    }

    private fun populateTimeColorChips() {
        b.chipGroupTimeColor.removeAllViews()
        WatchFaceSpec.TIME_COLOR_PALETTE.forEach { (label, hex) ->
            val chip = Chip(context).apply {
                text = label
                isCheckable = true
                tag = hex
                chipStrokeWidth = 2f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(hex))
                setOnClickListener {
                    currentSpec = currentSpec.copy(timeColorHex = hex)
                    refreshPreview()
                }
            }
            b.chipGroupTimeColor.addView(chip)
        }
    }

    private fun populateDateFormatChips() {
        b.chipGroupDateFormat.removeAllViews()
        DateFormatStyle.entries.forEach { fmt ->
            val chip = Chip(context).apply {
                text = fmt.label
                isCheckable = true
                tag = fmt
                setOnClickListener {
                    currentSpec = currentSpec.copy(dateFormatStyle = fmt, showDate = true)
                    if (!b.switchStudioDate.isChecked) {
                        suppressUiSync = true
                        b.switchStudioDate.isChecked = true
                        b.chipGroupDateFormat.alpha = 1.0f
                        suppressUiSync = false
                    }
                    refreshPreview()
                }
            }
            b.chipGroupDateFormat.addView(chip)
        }
    }

    private fun populateComplicationChips() {
        b.chipGroupLeftComplication.removeAllViews()
        b.chipGroupRightComplication.removeAllViews()
        ComplicationPreset.entries.forEach { preset ->
            val leftChip = Chip(context).apply {
                text = preset.label
                isCheckable = true
                tag = preset
                setOnClickListener {
                    currentSpec = currentSpec.copy(leftComplication = preset, showComplications = true)
                    ensureComplicationsSwitchOn()
                    refreshPreview()
                }
            }
            b.chipGroupLeftComplication.addView(leftChip)

            val rightChip = Chip(context).apply {
                text = preset.label
                isCheckable = true
                tag = preset
                setOnClickListener {
                    currentSpec = currentSpec.copy(rightComplication = preset, showComplications = true)
                    ensureComplicationsSwitchOn()
                    refreshPreview()
                }
            }
            b.chipGroupRightComplication.addView(rightChip)
        }
    }

    private fun ensureComplicationsSwitchOn() {
        if (!b.switchStudioComplications.isChecked) {
            suppressUiSync = true
            b.switchStudioComplications.isChecked = true
            b.chipGroupLeftComplication.alpha = 1.0f
            b.chipGroupRightComplication.alpha = 1.0f
            suppressUiSync = false
        }
    }

    private fun renderSavedDrafts() {
        val drafts = draftStore.loadAll()
        b.chipGroupSavedDrafts.removeAllViews()
        b.tvStudioDraftsEmpty.visibility = if (drafts.isEmpty()) View.VISIBLE else View.GONE
        drafts.forEach { draft ->
            val chip = Chip(context).apply {
                text = "${draft.name} (v${draft.versionCode})"
                isCloseIconVisible = true
                setOnClickListener {
                    currentSpec = draft
                    applySpecToUi(draft)
                    showStatus("Loaded saved design '${draft.name}'.", isError = false)
                }
                setOnCloseIconClickListener {
                    draftStore.delete(draft.id)
                    renderSavedDrafts()
                }
            }
            b.chipGroupSavedDrafts.addView(chip)
        }
    }

    private fun applySpecToUi(spec: WatchFaceSpec) {
        suppressUiSync = true
        try {
            b.etStudioFaceName.setText(spec.name)
            b.tvBuilderSummary.text = spec.name
            b.tvStudioPackageId.text = "Package: ${spec.packageName} · v1.0.${spec.versionCode}"
            b.etStudioSignature.setText(spec.customSignature)
            when (spec.clockStyle) {
                ClockStyle.DIGITAL -> b.chipClockDigital.isChecked = true
                ClockStyle.ANALOG -> b.chipClockAnalog.isChecked = true
                ClockStyle.HYBRID -> b.chipClockHybrid.isChecked = true
            }
            b.switchStudio24Hour.isChecked = spec.use24Hour
            b.switchStudioSeconds.isChecked = spec.showSeconds
            b.switchStudioSweepSeconds.isChecked = spec.sweepSeconds
            b.seekStudioDim.progress = spec.bgDimPercent
            b.tvStudioDimLabel.text = "Background Darken (for crisp text): ${spec.bgDimPercent}%"
            b.switchStudioDate.isChecked = spec.showDate
            b.chipGroupDateFormat.alpha = if (spec.showDate) 1.0f else 0.45f
            b.switchStudioWeather.isChecked = spec.showWeather
            b.switchStudioSteps.isChecked = spec.showSteps
            b.switchStudioDistanceKm.isChecked = spec.showDistanceKm
            b.switchStudioHeartRate.isChecked = spec.showHeartRate
            b.switchStudioBatteryText.isChecked = spec.showBatteryText
            b.switchStudioComplications.isChecked = spec.showComplications
            val compAlpha = if (spec.showComplications) 1.0f else 0.45f
            b.chipGroupLeftComplication.alpha = compAlpha
            b.chipGroupRightComplication.alpha = compAlpha

            b.switchStudioRobotEnabled.isChecked = spec.robotEnabled
            b.gridRobotParts.alpha = if (spec.robotEnabled) 1.0f else 0.45f
            selectChipByTag(b.chipGroupRobotArmor, spec.robotArmor)
            selectChipByTag(b.chipGroupRobotAnim, spec.robotAnim)

            selectChipByTag(b.chipGroupClockFont, spec.clockFontStyle)
            selectChipByTag(b.chipGroupHandStyle, spec.handStyle)
            syncBackdropSelection()
            selectChipByTag(b.chipGroupDial, spec.dialStyle)
            selectChipByTag(b.chipGroupOuterRing, spec.effectiveOuterRing)
            selectChipByTag(b.chipGroupDateFormat, spec.dateFormatStyle)
            selectChipByTag(b.chipGroupLeftComplication, spec.leftComplication)
            selectChipByTag(b.chipGroupRightComplication, spec.rightComplication)

            syncAccentChips(spec.accentColorHex)
            for (i in 0 until b.chipGroupTimeColor.childCount) {
                val c = b.chipGroupTimeColor.getChildAt(i) as? Chip ?: continue
                c.isChecked = (c.tag as? String).equals(spec.timeColorHex, ignoreCase = true)
            }
        } finally {
            suppressUiSync = false
        }
        if (activeBuildMode == BuildMode.ROBOTS && activeCategory != BuilderCategory.STYLE) {
            renderVisualPartGrid()
        }
        if (activeBuildMode != BuildMode.LOAD_APK) {
            refreshPreview()
        }
    }

    private fun selectChipByTag(group: com.google.android.material.chip.ChipGroup, target: Any) {
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i) as? Chip ?: continue
            c.isChecked = c.tag == target
        }
    }

    private fun syncBackdropSelection() {
        selectChipByTag(b.chipGroupBackdrop, currentSpec.backdropStyle)
    }

    private fun refreshPreview() {
        b.watchFacePreview.updateSpec(currentSpec)
    }

    private fun setBuildButtonsEnabled(enabled: Boolean) {
        val hasTarget = activeBuildMode != BuildMode.LOAD_APK || (loadedProject != null && loadedProject?.isWatchFaceFormat == true)
        val topEnabled = enabled && hasTarget
        b.btnStudioBuildAndBeam.isEnabled = topEnabled
        b.btnStudioSaveApk.isEnabled = topEnabled
        b.btnStudioTestInPreview.isEnabled = topEnabled
        b.btnRebuildAndBeamEdited.isEnabled = enabled
        b.btnSaveEditedApk.isEnabled = enabled
    }

    private fun showStatus(msg: String, isError: Boolean) {
        b.tvStudioStatus.visibility = View.VISIBLE
        b.tvStudioStatus.text = msg
        b.tvStudioStatus.setTextColor(
            ContextCompat.getColor(context, if (isError) R.color.status_err else R.color.status_ok)
        )
    }

    private fun populateEditCustomTextChips() {
        b.chipGroupEditTextSize.removeAllViews()
        WffApkEditor.TextStampSize.entries.forEach { sz ->
            val chip = Chip(context).apply {
                text = sz.label
                tag = sz
                isCheckable = true
                setOnClickListener {
                    if (suppressEditTextSync) return@setOnClickListener
                    editCustomTextStamp = editCustomTextStamp.copy(size = sz)
                    syncCustomTextIntoEditedXml()
                }
            }
            b.chipGroupEditTextSize.addView(chip)
        }

        b.chipGroupEditTextPos.removeAllViews()
        WffApkEditor.TextStampPosition.entries.forEach { pos ->
            val chip = Chip(context).apply {
                text = pos.label
                tag = pos
                isCheckable = true
                setOnClickListener {
                    if (suppressEditTextSync) return@setOnClickListener
                    editCustomTextStamp = editCustomTextStamp.copy(
                        position = pos,
                        xRatio = 0.50f,
                        yRatio = pos.yRatio
                    )
                    syncCustomTextIntoEditedXml()
                }
            }
            b.chipGroupEditTextPos.addView(chip)
        }

        val textColors = listOf(
            "Black" to "#111827",
            "White" to "#FFFFFF",
            "Red" to "#DC2626",
            "Blue" to "#1D4ED8",
            "Gold" to "#F59E0B",
            "Cyan" to "#38BDF8",
            "Green" to "#16A34A",
            "Orange" to "#EA580C",
            "Purple" to "#9333EA",
            "Pink" to "#EC4899"
        )
        b.chipGroupEditTextColor.removeAllViews()
        textColors.forEach { (label, hex) ->
            val chip = Chip(context).apply {
                text = label
                tag = hex
                isCheckable = true
                chipStrokeWidth = 3f
                chipStrokeColor = ColorStateList.valueOf(Color.parseColor(hex))
                setOnClickListener {
                    if (suppressEditTextSync) return@setOnClickListener
                    editCustomTextStamp = editCustomTextStamp.copy(colorHex = hex)
                    syncCustomTextIntoEditedXml()
                }
            }
            b.chipGroupEditTextColor.addView(chip)
        }
        syncEditCustomTextUi()
    }

    private fun syncEditCustomTextUi() {
        suppressEditTextSync = true
        try {
            b.etEditCustomText.setText(editCustomTextStamp.text)
            selectChipByTag(b.chipGroupEditTextSize, editCustomTextStamp.size)
            selectChipByTag(b.chipGroupEditTextPos, editCustomTextStamp.position)
            selectChipByTag(b.chipGroupEditTextColor, editCustomTextStamp.colorHex.uppercase())
            b.switchEditCustomTextPill.isChecked = editCustomTextStamp.showPill
        } finally {
            suppressEditTextSync = false
        }
    }

    private fun syncCustomTextIntoEditedXml() {
        val project = loadedProject ?: return
        if (project.watchFaceXml == null) return
        b.watchFacePreview.updateLoadedApkTextStamp(editCustomTextStamp)
        val currentXml = b.etEditWatchFaceXml.text?.toString().orEmpty()
        if (currentXml.isBlank()) return
        val updated = WffApkEditor.upsertCustomTextOverlay(currentXml, editCustomTextStamp)
        if (updated != currentXml) {
            b.etEditWatchFaceXml.setText(updated)
        }
    }
}
