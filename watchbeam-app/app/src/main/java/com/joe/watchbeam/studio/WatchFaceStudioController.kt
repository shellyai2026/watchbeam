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
import com.joe.watchbeam.preview.WffValidator
import com.joe.watchbeam.util.WatchMediaSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Controls the Watch Face Builder (`Build` tab):
 *  - Live circular Galaxy Watch8 preview (Interactive & AOD) + full component-by-component Visual Builder
 *  - 1-tap Starter Templates, 60 FPS Preview & WFF v2 validation, and on-phone APK compiler/signer
 *  - Load & Edit ANY existing Watch Face APK (Visual Builder Remix OR Direct APK Editor:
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
    private var currentSpec = WatchFaceSpec.ROBOT_PRESETS.first().second.copy(versionCode = 1)
    private var suppressUiSync = false
    private var isBuilding = false

    // Direct Loaded APK Editor state
    private var loadedProject: WffApkEditor.LoadedApkProject? = null
    private var selectedDrawableEntry: String? = null
    private val replacedDrawables = LinkedHashMap<String, ByteArray>()

    fun setup() {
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

        b.switchStudioRobotEnabled.setOnCheckedChangeListener { _, checked ->
            if (suppressUiSync) return@setOnCheckedChangeListener
            currentSpec = currentSpec.copy(robotEnabled = checked)
            b.layoutRobotPartPickers.alpha = if (checked) 1.0f else 0.45f
            refreshPreview()
        }

        b.btnStudioRandomRobot.setOnClickListener {
            val rnd = java.util.Random()
            val heads = RobotHeadStyle.entries
            val bodies = RobotBodyStyle.entries
            val arms = RobotArmStyle.entries
            val legs = RobotLegStyle.entries
            val armors = RobotArmorFinish.entries
            val anims = RobotAnimMode.entries
            val accents = WatchFaceSpec.ACCENT_PALETTE
            val pickedAccent = accents[rnd.nextInt(accents.size)].second
            val head = heads[rnd.nextInt(heads.size)]
            val body = bodies[rnd.nextInt(bodies.size)]
            val arm = arms[rnd.nextInt(arms.size)]
            val leg = legs[rnd.nextInt(legs.size)]
            val armor = armors[rnd.nextInt(armors.size)]
            val anim = anims[rnd.nextInt(anims.size)]
            val newName = if (!currentSpec.robotEnabled || currentSpec.name == "My Watch8 Face") {
                "Custom Bot ${10 + rnd.nextInt(89)}"
            } else {
                currentSpec.name
            }
            currentSpec = currentSpec.copy(
                id = WatchFaceSpec.idFromName(newName),
                name = newName,
                robotEnabled = true,
                robotHead = head,
                robotBody = body,
                robotArms = arm,
                robotLegs = leg,
                robotArmor = armor,
                robotAnim = anim,
                accentColorHex = pickedAccent
            )
            applySpecToUi(currentSpec)
            showStatus(
                "Built ${armor.label} Robot (${head.label} · ${body.label} · ${arm.label} · ${leg.label})!",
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
            b.tvStudioPackageId.text = "Package: ${currentSpec.packageName} · v1.0.${currentSpec.versionCode}"
        }

        b.etStudioSignature.doAfterTextChanged { text ->
            if (suppressUiSync) return@doAfterTextChanged
            val sig = text?.toString()?.trim().orEmpty().take(18)
            currentSpec = currentSpec.copy(customSignature = sig)
            refreshPreview()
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
            testCurrentDesignInPreview()
        }

        b.btnStudioBuildAndBeam.setOnClickListener {
            compileCustomWatchFace(beamToWatch = true)
        }

        b.btnStudioSaveApk.setOnClickListener {
            compileCustomWatchFace(beamToWatch = false)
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
                    signedApk
                }
            }

            isBuilding = false
            setBuildButtonsEnabled(true)

            result.onSuccess { apkFile ->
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
                    showStatus("Loaded '$label' robot — swap Head, Body, Arms, Legs or tap 'Test in 60 FPS Preview'!", isError = false)
                }
            }
            b.chipGroupRobotPresets.addView(chip)
        }

        b.chipGroupRobotHead.removeAllViews()
        RobotHeadStyle.entries.forEach { head ->
            val chip = Chip(context).apply {
                text = head.label
                isCheckable = true
                tag = head
                setOnClickListener {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotHead = head)
                    ensureRobotSwitchOn()
                    refreshPreview()
                }
            }
            b.chipGroupRobotHead.addView(chip)
        }

        b.chipGroupRobotBody.removeAllViews()
        RobotBodyStyle.entries.forEach { body ->
            val chip = Chip(context).apply {
                text = body.label
                isCheckable = true
                tag = body
                setOnClickListener {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotBody = body)
                    ensureRobotSwitchOn()
                    refreshPreview()
                }
            }
            b.chipGroupRobotBody.addView(chip)
        }

        b.chipGroupRobotArms.removeAllViews()
        RobotArmStyle.entries.forEach { arms ->
            val chip = Chip(context).apply {
                text = arms.label
                isCheckable = true
                tag = arms
                setOnClickListener {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotArms = arms)
                    ensureRobotSwitchOn()
                    refreshPreview()
                }
            }
            b.chipGroupRobotArms.addView(chip)
        }

        b.chipGroupRobotLegs.removeAllViews()
        RobotLegStyle.entries.forEach { legs ->
            val chip = Chip(context).apply {
                text = legs.label
                isCheckable = true
                tag = legs
                setOnClickListener {
                    currentSpec = currentSpec.copy(robotEnabled = true, robotLegs = legs)
                    ensureRobotSwitchOn()
                    refreshPreview()
                }
            }
            b.chipGroupRobotLegs.addView(chip)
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

    private fun ensureRobotSwitchOn() {
        if (!b.switchStudioRobotEnabled.isChecked) {
            suppressUiSync = true
            b.switchStudioRobotEnabled.isChecked = true
            b.layoutRobotPartPickers.alpha = 1.0f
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
            b.layoutRobotPartPickers.alpha = if (spec.robotEnabled) 1.0f else 0.45f
            selectChipByTag(b.chipGroupRobotHead, spec.robotHead)
            selectChipByTag(b.chipGroupRobotBody, spec.robotBody)
            selectChipByTag(b.chipGroupRobotArms, spec.robotArms)
            selectChipByTag(b.chipGroupRobotLegs, spec.robotLegs)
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
        b.btnStudioBuildAndBeam.isEnabled = enabled
        b.btnStudioSaveApk.isEnabled = enabled
        b.btnStudioTestInPreview.isEnabled = enabled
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
