package com.joe.watchbeam.studio

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.provider.OpenableColumns
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.LifecycleCoroutineScope
import com.google.android.material.chip.Chip
import com.joe.watchbeam.R
import com.joe.watchbeam.crypto.AdbKeyManager
import com.joe.watchbeam.databinding.ActivityMainBinding
import com.joe.watchbeam.util.WatchMediaSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Controls the Watch Face Studio (`Studio` tab):
 *  - Live circular Galaxy Watch8 preview (Interactive & AOD) + Visual Builder
 *  - Load & Edit ANY existing Watch Face APK (Visual Studio Remix OR Direct APK Editor:
 *    rename, change package ID, preview & replace any PNG drawable, edit `res/raw/watchface.xml`,
 *    and rebuild/re-sign v2+v3 directly on the phone!)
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

    private val draftStore = WatchFaceDraftStore(context)
    private val signingKeyManager = AdbKeyManager(File(context.filesDir, "watchface_signing_key"))
    private var currentSpec = WatchFaceSpec(
        id = WatchFaceSpec.idFromName("My Watch8 Face"),
        name = "My Watch8 Face"
    )
    private var suppressUiSync = false
    private var isBuilding = false

    // Direct Loaded APK Editor state
    private var loadedProject: WffApkEditor.LoadedApkProject? = null
    private var selectedDrawableEntry: String? = null
    private val replacedDrawables = LinkedHashMap<String, ByteArray>()

    fun setup() {
        populateBackdropChips()
        populateDialChips()
        populateAccentChips()
        populateTimeColorChips()
        bindControls()
        renderSavedDrafts()
        applySpecToUi(currentSpec)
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
                    WffApkEditor.loadApk(context, copy, fileName.removeSuffix(".apk"))
                }
            }.onSuccess { project ->
                openLoadedApkProject(project)
            }.onFailure { err ->
                showStatus("Could not load APK: ${err.message}", isError = true)
                Toast.makeText(context, "Could not load APK: ${err.message}", Toast.LENGTH_LONG).show()
            }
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
        b.etEditWatchFaceXml.setText(
            project.watchFaceXml ?: "<!-- Not a Watch Face Format APK. Install regular Wear OS apps directly from the Install tab! -->"
        )
        b.etEditWatchFaceXml.isEnabled = project.watchFaceXml != null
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

        // If this APK was created in WatchBeam Studio, automatically restore all visual controls too!
        if (!project.isWatchFaceFormat) {
            showStatus(
                "'${project.originalDisplayName}' is a regular Wear OS app (not a Watch Face). Install it directly from the Install tab instead of remixing!",
                isError = true
            )
            Toast.makeText(
                context,
                "This APK is an app, not a Watch Face — install it from the Install tab.",
                Toast.LENGTH_LONG
            ).show()
        } else if (project.embeddedStudioSpec != null) {
            importLoadedProjectIntoVisualStudio(project, silent = true)
            showStatus("Restored WatchBeam Studio design '${project.originalDisplayName}' + opened Direct Editor.", isError = false)
        } else {
            showStatus("Loaded '${project.originalDisplayName}'. Edit below or tap 'Remix in Visual Studio'.", isError = false)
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

    private fun importLoadedProjectIntoVisualStudio(project: WffApkEditor.LoadedApkProject, silent: Boolean = false) {
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                val photosDir = File(context.filesDir, "studio_photos")
                WffApkEditor.inferStudioSpec(project, photosDir)
            }
            currentSpec = imported
            applySpecToUi(imported)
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
                    WffApkEditor.rebuildAndSign(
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
                }
            }

            isBuilding = false
            setBuildButtonsEnabled(true)

            result.onSuccess { signedApk ->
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
        b.btnStudioPreviewLive.setOnClickListener { launchLivePreviewForLoadedApk() }
        b.btnImportIntoVisualStudio.setOnClickListener {
            loadedProject?.let { importLoadedProjectIntoVisualStudio(it, silent = false) }
        }
        b.btnReplaceDrawableImage.setOnClickListener { onPickReplacementDrawableRequested() }
        b.btnRebuildAndBeamEdited.setOnClickListener { rebuildEditedApk(beamToWatch = true) }
        b.btnSaveEditedApk.setOnClickListener { rebuildEditedApk(beamToWatch = false) }
        b.btnCloseLoadedApkEditor.setOnClickListener {
            loadedProject = null
            selectedDrawableEntry = null
            replacedDrawables.clear()
            b.layoutLoadedApkEditor.visibility = View.GONE
            showStatus("Closed loaded APK editor.", isError = false)
        }

        b.switchStudioAodPreview.setOnCheckedChangeListener { _, isChecked ->
            b.watchFacePreview.setAmbientPreview(isChecked)
        }

        b.etStudioFaceName.doAfterTextChanged { text ->
            if (suppressUiSync) return@doAfterTextChanged
            val name = text?.toString()?.trim().orEmpty().ifBlank { "My Watch8 Face" }
            currentSpec = currentSpec.copy(
                name = name,
                id = WatchFaceSpec.idFromName(name)
            )
            b.tvStudioPackageId.text = "Package: ${currentSpec.packageName} · v1.0.${currentSpec.versionCode}"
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
            currentSpec = currentSpec.copy(showSeconds = checked, sweepSeconds = checked)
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
            refreshPreview()
        }

        b.switchStudioBatteryArc.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showBatteryArc = checked)
            refreshPreview()
        }

        b.switchStudioSteps.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showSteps = checked)
            refreshPreview()
        }

        b.switchStudioHeartRate.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showHeartRate = checked)
            refreshPreview()
        }

        b.switchStudioComplications.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(showComplications = checked)
            refreshPreview()
        }

        b.btnStudioSaveDraft.setOnClickListener {
            draftStore.saveOrUpdate(currentSpec)
            renderSavedDrafts()
            Toast.makeText(context, "Saved draft '${currentSpec.name}'", Toast.LENGTH_SHORT).show()
        }

        b.btnStudioBuildAndBeam.setOnClickListener {
            compileCustomWatchFace(beamToWatch = true)
        }

        b.btnStudioSaveApk.setOnClickListener {
            compileCustomWatchFace(beamToWatch = false)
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
                    signedApk
                }
            }

            isBuilding = false
            setBuildButtonsEnabled(true)

            result.onSuccess { apkFile ->
                val kb = (apkFile.length() / 1024L).coerceAtLeast(1L)
                if (beamToWatch) {
                    showStatus("Built signed WFF v2 APK ($kb KB) — beaming to Watch8...", isError = false)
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
            b.tvStudioPackageId.text = "Package: ${spec.packageName} · v1.0.${spec.versionCode}"
            when (spec.clockStyle) {
                ClockStyle.DIGITAL -> b.chipClockDigital.isChecked = true
                ClockStyle.ANALOG -> b.chipClockAnalog.isChecked = true
                ClockStyle.HYBRID -> b.chipClockHybrid.isChecked = true
            }
            b.switchStudio24Hour.isChecked = spec.use24Hour
            b.switchStudioSeconds.isChecked = spec.showSeconds
            b.seekStudioDim.progress = spec.bgDimPercent
            b.tvStudioDimLabel.text = "Background Darken (for crisp text): ${spec.bgDimPercent}%"
            b.switchStudioDate.isChecked = spec.showDate
            b.switchStudioBatteryArc.isChecked = spec.showBatteryArc
            b.switchStudioSteps.isChecked = spec.showSteps
            b.switchStudioHeartRate.isChecked = spec.showHeartRate
            b.switchStudioComplications.isChecked = spec.showComplications
            syncBackdropSelection()
            for (i in 0 until b.chipGroupDial.childCount) {
                val c = b.chipGroupDial.getChildAt(i) as? Chip ?: continue
                c.isChecked = c.tag == spec.dialStyle
            }
            for (i in 0 until b.chipGroupAccentColor.childCount) {
                val c = b.chipGroupAccentColor.getChildAt(i) as? Chip ?: continue
                c.isChecked = (c.tag as? String).equals(spec.accentColorHex, ignoreCase = true)
            }
            for (i in 0 until b.chipGroupTimeColor.childCount) {
                val c = b.chipGroupTimeColor.getChildAt(i) as? Chip ?: continue
                c.isChecked = (c.tag as? String).equals(spec.timeColorHex, ignoreCase = true)
            }
        } finally {
            suppressUiSync = false
        }
        refreshPreview()
    }

    private fun syncBackdropSelection() {
        for (i in 0 until b.chipGroupBackdrop.childCount) {
            val c = b.chipGroupBackdrop.getChildAt(i) as? Chip ?: continue
            c.isChecked = c.tag == currentSpec.backdropStyle
        }
    }

    private fun refreshPreview() {
        b.watchFacePreview.updateSpec(currentSpec)
    }

    private fun setBuildButtonsEnabled(enabled: Boolean) {
        b.btnStudioBuildAndBeam.isEnabled = enabled
        b.btnStudioSaveApk.isEnabled = enabled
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
}
