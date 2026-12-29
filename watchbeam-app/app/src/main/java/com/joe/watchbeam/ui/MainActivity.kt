package com.joe.watchbeam.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.tabs.TabLayout
import com.joe.watchbeam.BuildConfig
import com.joe.watchbeam.R
import com.joe.watchbeam.WatchBeamApp
import com.joe.watchbeam.adb.InstallHistoryEntry
import com.joe.watchbeam.adb.InstallHistoryStore
import com.joe.watchbeam.adb.PmInstallParser
import com.joe.watchbeam.adb.SplitApkExtractor
import com.joe.watchbeam.adb.WatchAdbManager
import com.joe.watchbeam.adb.WatchDeviceInfo
import com.joe.watchbeam.adb.WatchPackageInfo
import com.joe.watchbeam.databinding.ActivityMainBinding
import com.joe.watchbeam.discovery.AdbServiceKind
import com.joe.watchbeam.discovery.AutoReconnectMatcher
import com.joe.watchbeam.discovery.DiscoveredWatchService
import com.joe.watchbeam.discovery.WatchDiscoveryManager
import com.joe.watchbeam.preview.LivePreviewTabController
import com.joe.watchbeam.preview.WffValidator
import com.joe.watchbeam.service.TransferForegroundService
import com.joe.watchbeam.studio.WatchFaceSpec
import com.joe.watchbeam.studio.WatchFaceStudioController
import com.joe.watchbeam.util.WatchMediaSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        private const val PREFS_NAME = "watchbeam_prefs"
        private const val KEY_LAST_IP = "last_watch_ip"
        private const val KEY_LAST_PORT = "last_connect_port"
        private const val KEY_LAST_WATCH_NAME = "last_watch_name"
        private const val KEY_HAS_PAIRED = "has_paired_before"
        private const val KEY_AUTO_CONNECT = "auto_connect_enabled"
        private const val BUNDLED_FACE_ASSET = "SolarDigital-Watch8-v1.0.1.apk"
        private const val HEARTBEAT_INTERVAL_MS = 25_000L

        private const val TAB_CONNECT = 0
        private const val TAB_PREVIEW = 1
        private const val TAB_STUDIO = 2
        private const val TAB_INSTALL = 3
        private const val TAB_TOOLS = 4

        private const val TOOLS_SUB_TOOLS = 0
        private const val TOOLS_SUB_APPS = 1
    }

    private lateinit var b: ActivityMainBinding
    private lateinit var adb: WatchAdbManager
    private lateinit var discovery: WatchDiscoveryManager
    private lateinit var historyStore: InstallHistoryStore
    private lateinit var packageAdapter: PackageAdapter
    private lateinit var studioController: WatchFaceStudioController
    private lateinit var previewController: LivePreviewTabController

    private var activeTabIndex: Int = TAB_CONNECT
    private var activeToolsSubTab: Int = TOOLS_SUB_TOOLS
    private var stagedQueue: List<SplitApkExtractor.StagedPackage> = emptyList()
    private var lastFailedPackage: SplitApkExtractor.StagedPackage? = null
    private var allPackages: List<WatchPackageInfo> = emptyList()
    private var currentDeviceInfo: WatchDeviceInfo? = null
    private val installLogs = StringBuilder()

    private var isConnecting = false
    private var isTransferActive = false
    private var userManuallyDisconnected = false
    private var quickConnectCandidate: DiscoveredWatchService? = null
    private val autoConnectAttemptedKeys = mutableSetOf<String>()
    private var heartbeatJob: Job? = null

    private val apkPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val data = res.data
            val uris = mutableListOf<Uri>()
            val clip = data?.clipData
            if (clip != null && clip.itemCount > 0) {
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i)?.uri?.let { uris.add(it) }
                }
            } else {
                data?.data?.let { uris.add(it) }
            }
            if (uris.isNotEmpty()) {
                b.tvSharedApkNotice.visibility = View.GONE
                stagePickedUris(uris, fromShare = false)
            }
        }
    }

    private val filePushPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val uri = res.data?.data ?: res.data?.clipData?.let { if (it.itemCount > 0) it.getItemAt(0)?.uri else null }
            if (uri != null) {
                pushPickedFileToWatch(uri)
            }
        }
    }

    private val studioPhotoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            studioController.onPhotoPicked(uri)
        }
    }

    private val studioApkPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val uri = res.data?.data ?: res.data?.clipData?.let { if (it.itemCount > 0) it.getItemAt(0)?.uri else null }
            if (uri != null) {
                studioController.onApkToEditPicked(uri)
            }
        }
    }

    private val studioDrawablePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            studioController.onReplacementDrawablePicked(uri)
        }
    }

    private val previewApkPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val uri = res.data?.data ?: res.data?.clipData?.let { if (it.itemCount > 0) it.getItemAt(0)?.uri else null }
            if (uri != null) {
                previewController.loadApkFromUri(uri)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.tvAppVersion.text = "v${BuildConfig.VERSION_NAME}"

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(b.rootContainer) { v, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        adb = (application as WatchBeamApp).adbManager
        discovery = WatchDiscoveryManager(this)
        historyStore = InstallHistoryStore(this)

        restoreSavedEndpoints()
        setupNavigation()
        setupConnectTab()
        setupInstallTab()
        setupAppsTab()
        setupToolsTab()
        previewController = LivePreviewTabController(
            context = this,
            webView = b.webPreviewRunner,
            onPickApkRequested = {
                val pick = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                previewApkPicker.launch(Intent.createChooser(pick, "Choose Watch Face APK (Samsung My Files recommended)"))
            },
            onBeamLoadedApk = { apkFile, displayName ->
                stageFromPreviewTab(apkFile, displayName)
            }
        )
        previewController.setup()
        studioController = WatchFaceStudioController(
            context = this,
            b = b,
            scope = lifecycleScope,
            onPickPhotoRequested = { studioPhotoPicker.launch(arrayOf("image/*")) },
            onPickApkToEditRequested = {
                val pick = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                studioApkPicker.launch(Intent.createChooser(pick, "Choose Watch Face APK to Edit"))
            },
            onPickReplacementDrawableRequested = { studioDrawablePicker.launch(arrayOf("image/*")) },
            onPreviewLiveApk = { apkFile, displayName, xmlOverrideFile, drawableOverrideDir ->
                launchLiveRunner(apkFile, displayName, xmlOverrideFile, drawableOverrideDir)
            },
            onBeamBuiltApk = { apkFile, displayName, packageName, versionName, isWatchFace ->
                beamStudioWatchFace(apkFile, displayName, packageName, versionName, isWatchFace)
            }
        )
        studioController.setup()
        observeDiscovery()
        updateQuickReconnectCard(emptyList())
        renderInstallHistory()

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        if (!adb.isConnected()) {
            if (currentDeviceInfo != null) {
                handleConnectionDropped()
            } else {
                updateConnectionBanner(null, dropped = false)
                discovery.start()
            }
        } else {
            startHeartbeat(immediateProbe = true)
        }
    }

    override fun onStop() {
        super.onStop()
        discovery.stop()
        if (!isTransferActive) {
            stopHeartbeat()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopHeartbeat()
        discovery.shutdown()
        previewController.destroy()
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        val uris = IncomingApkIntentParser.extractUris(incoming)
        if (uris.isEmpty()) return
        incoming?.action = null

        selectTab(TAB_INSTALL)
        b.tvSharedApkNotice.visibility = View.VISIBLE
        b.tvSharedApkNotice.text = if (uris.size == 1) {
            "Received package via Share / Open With"
        } else {
            "Received ${uris.size} files via Share for batch install"
        }
        stagePickedUris(uris, fromShare = true)

        if (!adb.isConnected()) {
            userManuallyDisconnected = false
            discovery.start()
        }
    }

    private fun prefs() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun hasPairedBefore(): Boolean {
        val p = prefs()
        return p.getBoolean(KEY_HAS_PAIRED, false) || !p.getString(KEY_LAST_IP, "").isNullOrBlank()
    }

    private fun isAutoConnectEnabled(): Boolean = prefs().getBoolean(KEY_AUTO_CONNECT, true)

    private fun restoreSavedEndpoints() {
        val p = prefs()
        b.etWatchIp.setText(p.getString(KEY_LAST_IP, ""))
        b.etConnectPort.setText(p.getString(KEY_LAST_PORT, ""))
        b.switchAutoConnect.isChecked = isAutoConnectEnabled()
    }

    private fun saveEndpoints(
        ip: String,
        connectPort: Int? = null,
        watchName: String? = null,
        markPaired: Boolean = false
    ) {
        prefs().edit().apply {
            if (ip.isNotBlank()) putString(KEY_LAST_IP, ip)
            if (connectPort != null) putString(KEY_LAST_PORT, connectPort.toString())
            if (!watchName.isNullOrBlank()) putString(KEY_LAST_WATCH_NAME, watchName)
            if (markPaired) putBoolean(KEY_HAS_PAIRED, true)
            apply()
        }
    }

    private fun setupNavigation() {
        val tabDefs = listOf(
            R.string.tab_connect to android.R.drawable.stat_sys_data_bluetooth,
            R.string.tab_preview to android.R.drawable.ic_menu_view,
            R.string.tab_studio to android.R.drawable.ic_menu_edit,
            R.string.tab_install to android.R.drawable.stat_sys_upload,
            R.string.tab_tools to android.R.drawable.ic_menu_preferences
        )
        b.bottomTabBar.removeAllTabs()
        tabDefs.forEach { (titleRes, iconRes) ->
            b.bottomTabBar.addTab(
                b.bottomTabBar.newTab()
                    .setText(titleRes)
                    .setIcon(iconRes)
            )
        }
        b.bottomTabBar.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                showTabContent(tab.position)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) {
                showTabContent(tab.position)
            }
        })

        // Inner 2-tab switcher inside the unified Tools tab (Watch Tools | Watch Apps)
        b.tabToolsSubMode.removeAllTabs()
        b.tabToolsSubMode.addTab(b.tabToolsSubMode.newTab().setText("Watch Tools"))
        b.tabToolsSubMode.addTab(b.tabToolsSubMode.newTab().setText("Watch Apps"))
        b.tabToolsSubMode.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                showToolsSubTab(tab.position)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) {
                showToolsSubTab(tab.position)
            }
        })
        showToolsSubTab(TOOLS_SUB_TOOLS)
        showTabContent(TAB_CONNECT)
    }

    private fun showToolsSubTab(subTab: Int) {
        activeToolsSubTab = subTab
        b.tabTools.visibility = if (subTab == TOOLS_SUB_TOOLS) View.VISIBLE else View.GONE
        b.tabApps.visibility = if (subTab == TOOLS_SUB_APPS) View.VISIBLE else View.GONE
        if (activeTabIndex == TAB_TOOLS && subTab == TOOLS_SUB_APPS && adb.isConnected() && allPackages.isEmpty()) {
            refreshWatchPackages()
        }
        if (activeTabIndex == TAB_TOOLS && subTab == TOOLS_SUB_TOOLS) {
            renderWatchHealthCard(currentDeviceInfo)
            renderInstallHistory()
        }
    }

    private fun selectTab(tabIndex: Int) {
        val tab = b.bottomTabBar.getTabAt(tabIndex)
        if (tab != null && !tab.isSelected) {
            tab.select()
        } else {
            showTabContent(tabIndex)
        }
    }

    private fun showTabContent(tabIndex: Int) {
        activeTabIndex = tabIndex
        b.tabConnect.visibility = if (tabIndex == TAB_CONNECT) View.VISIBLE else View.GONE
        b.tabPreview.visibility = if (tabIndex == TAB_PREVIEW) View.VISIBLE else View.GONE
        b.tabStudio.visibility = if (tabIndex == TAB_STUDIO) View.VISIBLE else View.GONE
        b.tabInstall.visibility = if (tabIndex == TAB_INSTALL) View.VISIBLE else View.GONE
        b.tabToolsHub.visibility = if (tabIndex == TAB_TOOLS) View.VISIBLE else View.GONE

        if (tabIndex == TAB_INSTALL) {
            refreshLocalStudioApks()
        }
        if (tabIndex == TAB_TOOLS) {
            showToolsSubTab(activeToolsSubTab)
        }
    }

    private fun stageFromPreviewTab(apkFile: File, displayName: String) {
        lifecycleScope.launch {
            val pkg = withContext(Dispatchers.IO) {
                SplitApkExtractor.inspectAndStage(
                    context = this@MainActivity,
                    sourceFile = apkFile,
                    displayName = displayName.ifBlank { apkFile.name },
                    stagingDir = File(cacheDir, "runner_stage")
                )
            }
            selectTab(TAB_INSTALL)
            b.tvSharedApkNotice.visibility = View.VISIBLE
            b.tvSharedApkNotice.text = "Loaded from Live 60 FPS Preview: ${pkg.displayName}"
            displayStagedQueue(listOf(pkg))
            appendLog("Staged from Preview tab: ${pkg.displayName} (${formatBytes(pkg.totalBytes)})")
        }
    }

    private fun beamStudioWatchFace(
        apkFile: File,
        displayName: String,
        packageName: String,
        versionName: String,
        isWatchFace: Boolean
    ) {
        val staged = SplitApkExtractor.inspectAndStage(
            context = this,
            sourceFile = apkFile,
            displayName = displayName,
            stagingDir = File(cacheDir, "studio_stage")
        ).copy(
            displayName = displayName,
            packageName = packageName,
            versionName = versionName,
            isWatchFaceFormat = isWatchFace
        )
        b.tvSharedApkNotice.visibility = View.VISIBLE
        b.tvSharedApkNotice.text = "Ready from Watch Face Studio: $displayName ($packageName)"
        displayStagedQueue(listOf(staged))
        selectTab(TAB_INSTALL)

        if (adb.isConnected()) {
            runBatchInstall(listOf(staged))
        } else {
            Toast.makeText(
                this,
                "Watch face APK built & staged! Connect to your Watch8 to install it.",
                Toast.LENGTH_LONG
            ).show()
            val candidate = quickConnectCandidate
            if (candidate != null) {
                userManuallyDisconnected = false
                connectToWatch(candidate.host, candidate.port, switchToInstallOnSuccess = false)
            }
        }
    }

    private fun setupConnectTab() {
        b.btnToggleScan.setOnClickListener {
            if (discovery.isScanning.value) {
                discovery.stop()
            } else {
                userManuallyDisconnected = false
                autoConnectAttemptedKeys.clear()
                discovery.start()
            }
        }

        b.switchAutoConnect.setOnCheckedChangeListener { _, isChecked ->
            prefs().edit().putBoolean(KEY_AUTO_CONNECT, isChecked).apply()
            if (isChecked && !adb.isConnected()) {
                userManuallyDisconnected = false
                autoConnectAttemptedKeys.clear()
                quickConnectCandidate?.let { maybeAutoConnect(it) }
            }
        }

        b.btnQuickReconnect.setOnClickListener {
            val discovered = quickConnectCandidate
            if (discovered != null) {
                userManuallyDisconnected = false
                connectToWatch(discovered.host, discovered.port, switchToInstallOnSuccess = true)
            } else {
                val lastIp = prefs().getString(KEY_LAST_IP, "").orEmpty().trim()
                val lastPort = prefs().getString(KEY_LAST_PORT, "").orEmpty().trim().toIntOrNull()
                if (lastIp.isNotEmpty() && lastPort != null) {
                    userManuallyDisconnected = false
                    connectToWatch(lastIp, lastPort, switchToInstallOnSuccess = true)
                } else {
                    discovery.start()
                    showConnectFeedback("Scanning Wi-Fi for your Watch8...", isError = false)
                }
            }
        }

        b.layoutConnectionBanner.setOnClickListener {
            if (adb.isConnected()) {
                selectTab(TAB_TOOLS)
                b.tabToolsSubMode.getTabAt(TOOLS_SUB_TOOLS)?.select()
            } else {
                selectTab(TAB_CONNECT)
                val discovered = quickConnectCandidate
                if (discovered != null && !isConnecting) {
                    userManuallyDisconnected = false
                    connectToWatch(discovered.host, discovered.port, switchToInstallOnSuccess = false)
                } else if (!discovery.isScanning.value && !isConnecting) {
                    userManuallyDisconnected = false
                    autoConnectAttemptedKeys.clear()
                    discovery.start()
                    showConnectFeedback("Scanning Wi-Fi for your Watch8...", isError = false)
                }
            }
        }

        b.btnDisconnectTop.setOnClickListener {
            userManuallyDisconnected = true
            stopHeartbeat()
            lifecycleScope.launch {
                adb.disconnect()
                currentDeviceInfo = null
                updateConnectionBanner(null)
                renderWatchHealthCard(null)
                showConnectFeedback("Disconnected from watch.", isError = false)
                updateQuickReconnectCard(discovery.services.value)
            }
        }

        b.btnPair.setOnClickListener {
            val (host, parsedPort) = PmInstallParser.parseHostPort(
                b.etWatchIp.text?.toString().orEmpty(),
                b.etPairPort.text?.toString()?.trim()?.toIntOrNull()
            )
            val code = b.etPairCode.text?.toString().orEmpty().trim()
            if (host.isEmpty() || parsedPort == null) {
                showConnectFeedback("Enter the watch IP and Pairing Port first.", isError = true)
                return@setOnClickListener
            }
            if (code.length != 6) {
                showConnectFeedback("Enter the exact 6-digit pairing code shown on your watch.", isError = true)
                return@setOnClickListener
            }

            b.etWatchIp.setText(host)
            b.etPairPort.setText(parsedPort.toString())
            saveEndpoints(host)

            setConnectButtonsEnabled(false)
            showConnectFeedback("Pairing with $host:$parsedPort (SPAKE2 + TLS 1.3)...", isError = false)

            lifecycleScope.launch {
                val res = adb.pair(host, parsedPort, code)
                setConnectButtonsEnabled(true)
                res.onSuccess { msg ->
                    b.etPairCode.setText("")
                    saveEndpoints(host, markPaired = true)
                    userManuallyDisconnected = false
                    autoConnectAttemptedKeys.clear()
                    showConnectFeedback(msg, isError = false)
                    updateQuickReconnectCard(discovery.services.value)
                    quickConnectCandidate?.let { maybeAutoConnect(it) }
                }.onFailure { err ->
                    showConnectFeedback("Pairing failed: ${err.message}", isError = true)
                }
            }
        }

        b.btnConnect.setOnClickListener {
            val (host, parsedPort) = PmInstallParser.parseHostPort(
                b.etWatchIp.text?.toString().orEmpty(),
                b.etConnectPort.text?.toString()?.trim()?.toIntOrNull()
            )
            if (host.isEmpty() || parsedPort == null) {
                showConnectFeedback("Enter the watch IP and Wireless debugging Connect Port.", isError = true)
                return@setOnClickListener
            }
            userManuallyDisconnected = false
            connectToWatch(host, parsedPort, switchToInstallOnSuccess = true)
        }

        b.btnResetKey.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset Pairing Key?")
                .setMessage("This generates a brand-new RSA-2048 identity. You will need to pair with your Watch8 again.")
                .setPositiveButton("Reset") { _, _ ->
                    stopHeartbeat()
                    lifecycleScope.launch {
                        adb.resetIdentity()
                        currentDeviceInfo = null
                        prefs().edit().putBoolean(KEY_HAS_PAIRED, false).apply()
                        autoConnectAttemptedKeys.clear()
                        updateConnectionBanner(null)
                        renderWatchHealthCard(null)
                        updateQuickReconnectCard(discovery.services.value)
                        showConnectFeedback("Generated fresh ADB RSA-2048 keypair. Please pair again.", isError = false)
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun connectToWatch(
        host: String,
        port: Int,
        switchToInstallOnSuccess: Boolean,
        isAutoAttempt: Boolean = false
    ) {
        if (isConnecting) return
        isConnecting = true

        b.etWatchIp.setText(host)
        b.etConnectPort.setText(port.toString())
        saveEndpoints(host, port)

        setConnectButtonsEnabled(false)
        val statusMsg = if (isAutoAttempt) {
            "Auto-connecting to $host:$port over TLS 1.3..."
        } else {
            "Connecting to $host:$port over TLS 1.3..."
        }
        showConnectFeedback(statusMsg, isError = false)

        lifecycleScope.launch {
            val res = adb.connect(host, port)
            isConnecting = false
            setConnectButtonsEnabled(true)
            res.onSuccess { info ->
                discovery.stop()
                currentDeviceInfo = info
                saveEndpoints(host, port, watchName = info.displayTitle, markPaired = true)
                updateConnectionBanner(info)
                renderWatchHealthCard(info)
                updateQuickReconnectCard(emptyList())
                startHeartbeat()
                showConnectFeedback(
                    "Connected to ${info.displayTitle} (Android ${info.androidRelease}, API ${info.sdkInt}).",
                    isError = false
                )
                if (isAutoAttempt) {
                    Toast.makeText(
                        this@MainActivity,
                        "Auto-connected to ${info.displayTitle}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                if (switchToInstallOnSuccess) {
                    selectTab(TAB_INSTALL)
                }
            }.onFailure { err ->
                currentDeviceInfo = null
                updateConnectionBanner(null)
                renderWatchHealthCard(null)
                showConnectFeedback("Connection failed: ${err.message}", isError = true)
            }
        }
    }

    /**
     * Option 4: Periodic keep-alive heartbeat that detects Wi-Fi drops immediately and restarts
     * mDNS discovery so Auto-Reconnect recovers cleanly.
     */
    private fun handleConnectionDropped() {
        stopHeartbeat()
        lifecycleScope.launch { adb.disconnect() }
        currentDeviceInfo = null
        allPackages = emptyList()
        updateConnectionBanner(null, dropped = true)
        renderWatchHealthCard(null)
        autoConnectAttemptedKeys.clear()
        if (!userManuallyDisconnected) {
            discovery.start()
        }
        updateQuickReconnectCard(discovery.services.value)
    }

    private fun startHeartbeat(immediateProbe: Boolean = false) {
        heartbeatJob?.cancel()
        heartbeatJob = lifecycleScope.launch {
            var firstPass = true
            while (isActive) {
                if (!firstPass || !immediateProbe) {
                    delay(HEARTBEAT_INTERVAL_MS)
                }
                firstPass = false
                if (isTransferActive || isConnecting) continue
                val alive = adb.isConnected() && adb.ping()
                if (!alive && !isTransferActive) {
                    handleConnectionDropped()
                    break
                }
            }
        }
    }

    private fun stopHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    private fun observeDiscovery() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    discovery.isScanning.collect { scanning ->
                        b.btnToggleScan.text = if (scanning) "Stop" else "Scan"
                        b.tvDiscoveryHint.text = if (scanning) {
                            "Scanning local Wi-Fi for Galaxy Watch8 Wireless Debugging..."
                        } else {
                            "Tap Scan while Wireless debugging is open on your Watch8 to fill IP & ports automatically."
                        }
                    }
                }
                launch {
                    discovery.services.collect { list ->
                        renderDiscoveredChips(list)
                        updateQuickReconnectCard(list)
                        val candidate = quickConnectCandidate
                        if (candidate != null) {
                            maybeAutoConnect(candidate)
                        }
                    }
                }
            }
        }
    }

    private fun maybeAutoConnect(candidate: DiscoveredWatchService) {
        if (adb.isConnected() || isConnecting || userManuallyDisconnected) return
        if (!hasPairedBefore() || !isAutoConnectEnabled()) return
        if (!autoConnectAttemptedKeys.add(candidate.key)) return

        connectToWatch(
            host = candidate.host,
            port = candidate.port,
            switchToInstallOnSuccess = (activeTabIndex == TAB_CONNECT),
            isAutoAttempt = true
        )
    }

    private fun updateQuickReconnectCard(services: List<DiscoveredWatchService>) {
        if (adb.isConnected()) {
            quickConnectCandidate = null
            b.cardQuickReconnect.visibility = View.GONE
            updateInstallButtonState()
            return
        }

        val lastIp = prefs().getString(KEY_LAST_IP, "").orEmpty().trim()
        val lastPort = prefs().getString(KEY_LAST_PORT, "").orEmpty().trim()
        val watchName = prefs().getString(KEY_LAST_WATCH_NAME, "").orEmpty().ifBlank { "Paired Galaxy Watch" }
        val paired = hasPairedBefore()

        val candidate = AutoReconnectMatcher.pickConnectCandidate(services, lastIp, paired)
        quickConnectCandidate = candidate

        if (candidate != null) {
            b.cardQuickReconnect.visibility = View.VISIBLE
            b.tvQuickWatchTitle.text = "$watchName Detected"
            b.tvQuickWatchEndpoint.text = "Wireless Debugging · ${candidate.host}:${candidate.port}"
            b.btnQuickReconnect.text = "Reconnect Watch Now"
            b.btnQuickReconnect.isEnabled = !isConnecting

            b.etWatchIp.setText(candidate.host)
            b.etConnectPort.setText(candidate.port.toString())
        } else if (paired && lastIp.isNotEmpty()) {
            b.cardQuickReconnect.visibility = View.VISIBLE
            b.tvQuickWatchTitle.text = watchName
            b.tvQuickWatchEndpoint.text = if (discovery.isScanning.value) {
                "Waiting for Wireless debugging on Wi-Fi (last: $lastIp)..."
            } else {
                "Last address: $lastIp${if (lastPort.isNotEmpty()) ":$lastPort" else ""}"
            }
            b.btnQuickReconnect.text = if (lastPort.isNotEmpty()) {
                "Retry $lastIp:$lastPort"
            } else {
                "Scan for Watch"
            }
            b.btnQuickReconnect.isEnabled = !isConnecting
        } else {
            b.cardQuickReconnect.visibility = View.GONE
        }
        updateInstallButtonState()
    }

    private fun renderDiscoveredChips(services: List<DiscoveredWatchService>) {
        b.chipGroupDiscovered.removeAllViews()
        services.forEach { svc ->
            val chip = Chip(this).apply {
                val prefix = if (svc.kind == AdbServiceKind.PAIRING) "Pair" else "Connect"
                text = "$prefix · ${svc.host}:${svc.port}"
                isClickable = true
                setOnClickListener {
                    b.etWatchIp.setText(svc.host)
                    if (svc.kind == AdbServiceKind.PAIRING) {
                        b.etPairPort.setText(svc.port.toString())
                        b.etPairCode.requestFocus()
                        showConnectFeedback("Filled Pairing address ${svc.host}:${svc.port}. Enter the 6-digit code.", isError = false)
                    } else {
                        b.etConnectPort.setText(svc.port.toString())
                        if (hasPairedBefore()) {
                            userManuallyDisconnected = false
                            connectToWatch(svc.host, svc.port, switchToInstallOnSuccess = true)
                        } else {
                            showConnectFeedback("Filled Connect address ${svc.host}:${svc.port}. Tap Connect Watch.", isError = false)
                        }
                    }
                }
            }
            b.chipGroupDiscovered.addView(chip)
        }
    }

    private fun launchLiveRunner(
        apkFile: File,
        displayName: String,
        xmlOverrideFile: File? = null,
        drawableOverrideDir: File? = null
    ) {
        selectTab(TAB_PREVIEW)
        previewController.loadApkFromFile(
            apkFile = apkFile,
            displayName = displayName,
            xmlOverrideFile = xmlOverrideFile,
            drawableOverrideDir = drawableOverrideDir
        )
    }

    private fun setupInstallTab() {
        b.btnLoadBundledFace.setOnClickListener {
            b.tvSharedApkNotice.visibility = View.GONE
            stageBundledSolarDigital()
        }

        b.btnPickApk.setOnClickListener {
            val pickIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            apkPicker.launch(Intent.createChooser(pickIntent, "Choose APK (Samsung My Files recommended)"))
        }

        b.btnClearStudioCache.setOnClickListener {
            val buildsDir = File(cacheDir, "studio_builds")
            val apks = buildsDir.listFiles { f -> f.isFile && f.name.endsWith(".apk", ignoreCase = true) }.orEmpty()
            if (apks.isEmpty()) {
                refreshLocalStudioApks()
                return@setOnClickListener
            }
            AlertDialog.Builder(this)
                .setTitle("Clear Studio Cache?")
                .setMessage("Delete all ${apks.size} cached Studio build APK(s) from WatchBeam's cache?")
                .setPositiveButton("Clear All") { _, _ ->
                    var deleted = 0
                    apks.forEach { if (it.delete()) deleted++ }
                    refreshLocalStudioApks()
                    Toast.makeText(this, "Cleared $deleted cached Studio APK(s).", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        b.btnPreviewLiveApk.setOnClickListener {
            val target = stagedQueue.firstOrNull { it.isValid && it.isWatchFaceFormat }
                ?: stagedQueue.firstOrNull { it.isValid }
                ?: return@setOnClickListener
            val apk = target.apkFiles.firstOrNull() ?: return@setOnClickListener
            launchLiveRunner(apk, target.displayName)
        }

        refreshLocalStudioApks()

        b.btnInstallToWatch.setOnClickListener {
            val validItems = stagedQueue.filter { it.isValid }
            if (validItems.isEmpty()) {
                val err = stagedQueue.firstOrNull()?.validationError ?: "Select a valid APK or split bundle first."
                Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (!adb.isConnected()) {
                val candidate = quickConnectCandidate
                if (candidate != null) {
                    userManuallyDisconnected = false
                    connectToWatch(candidate.host, candidate.port, switchToInstallOnSuccess = false)
                } else {
                    Toast.makeText(this, "Connect to your watch first.", Toast.LENGTH_SHORT).show()
                    selectTab(TAB_CONNECT)
                }
                return@setOnClickListener
            }

            // Pre-beam WFF v2 validation guard: catch blank-screen XML errors before beaming!
            val brokenWff = validItems.firstOrNull { item ->
                val rep = item.wffReport
                rep != null && rep.hasWatchFaceXml && rep.errorCount > 0
            }
            if (brokenWff != null) {
                val rep = brokenWff.wffReport!!
                val details = rep.issues
                    .filter { it.severity == WffValidator.Severity.ERROR }
                    .joinToString("\n\n") { "• ${it.message}" }
                AlertDialog.Builder(this)
                    .setTitle("WFF v2 Schema Error Detected")
                    .setMessage(
                        "${brokenWff.displayName} has ${rep.errorCount} WFF v2 error(s) that can cause a blank watch face on Wear OS 6:\n\n$details"
                    )
                    .setPositiveButton("Preview Live") { _, _ ->
                        val apk = brokenWff.apkFiles.firstOrNull()
                        if (apk != null) launchLiveRunner(apk, brokenWff.displayName)
                    }
                    .setNeutralButton("Beam Anyway") { _, _ ->
                        runBatchInstall(validItems)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
                return@setOnClickListener
            }

            runBatchInstall(validItems)
        }

        b.btnUninstallAndRetry.setOnClickListener {
            val pkgItem = lastFailedPackage ?: stagedQueue.firstOrNull { it.isValid } ?: return@setOnClickListener
            val pkg = pkgItem.packageName
            if (pkg.isNullOrBlank()) {
                Toast.makeText(this, "Cannot determine package ID to uninstall.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!adb.isConnected()) {
                Toast.makeText(this, "Connect to your watch first.", Toast.LENGTH_SHORT).show()
                selectTab(TAB_CONNECT)
                return@setOnClickListener
            }
            runUninstallAndRetry(pkgItem, pkg)
        }

        b.btnApplyWatchFace.setOnClickListener {
            val pkg = stagedQueue.lastOrNull { it.isValid && it.isWatchFaceFormat }?.packageName
                ?: stagedQueue.firstOrNull()?.packageName
                ?: return@setOnClickListener
            lifecycleScope.launch {
                appendLog("Requesting Watch8 to activate watch face: $pkg")
                val res = adb.activateWatchFace(pkg)
                res.onSuccess { out ->
                    appendLog("Watch response: ${out.ifBlank { "Broadcast sent" }}")
                    Toast.makeText(
                        this@MainActivity,
                        "Sent! If it doesn't switch immediately, long-press watch face → + Add → Downloaded.",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { err ->
                    appendLog("Activate failed: ${err.message}")
                }
            }
        }
    }

    private fun deleteCachedStudioApk(file: File) {
        val name = file.name
        val deleted = runCatching { file.delete() }.getOrDefault(false)
        refreshLocalStudioApks()
        if (deleted) {
            Toast.makeText(this, "Deleted cached Studio APK: $name", Toast.LENGTH_SHORT).show()
            appendLog("Removed cached Studio APK: $name")
        }
    }

    private fun refreshLocalStudioApks() {
        val buildsDir = File(cacheDir, "studio_builds")
        val apks = buildsDir.listFiles { f -> f.isFile && f.name.endsWith(".apk", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.take(12)
            .orEmpty()
        b.chipGroupLocalApks.removeAllViews()
        if (apks.isEmpty()) {
            b.layoutLocalStudioApks.visibility = View.GONE
            return
        }
        b.layoutLocalStudioApks.visibility = View.VISIBLE
        apks.forEach { file ->
            val chip = Chip(this).apply {
                text = "Studio · ${file.name}"
                isClickable = true
                isCloseIconVisible = true
                closeIconContentDescription = "Delete ${file.name}"
                setOnClickListener {
                    lifecycleScope.launch {
                        val pkg = withContext(Dispatchers.IO) {
                            SplitApkExtractor.inspectAndStage(
                                context = this@MainActivity,
                                sourceFile = file,
                                displayName = file.name,
                                stagingDir = File(cacheDir, "studio_local_stage")
                            )
                        }
                        b.tvSharedApkNotice.visibility = View.GONE
                        displayStagedQueue(listOf(pkg))
                        appendLog("Loaded Studio APK: ${file.name} (${formatBytes(file.length())})")
                    }
                }
                setOnCloseIconClickListener {
                    deleteCachedStudioApk(file)
                }
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Delete Cached Studio APK?")
                        .setMessage("Remove ${file.name} (${formatBytes(file.length())}) from WatchBeam's Studio cache?")
                        .setPositiveButton("Delete") { _, _ -> deleteCachedStudioApk(file) }
                        .setNegativeButton("Cancel", null)
                        .show()
                    true
                }
            }
            b.chipGroupLocalApks.addView(chip)
        }
    }

    private fun stageBundledSolarDigital() {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val staged = File(cacheDir, BUNDLED_FACE_ASSET)
                    assets.open(BUNDLED_FACE_ASSET).use { input ->
                        FileOutputStream(staged).use { output -> input.copyTo(output) }
                    }
                    SplitApkExtractor.inspectAndStage(
                        context = this@MainActivity,
                        sourceFile = staged,
                        displayName = "Solar Digital",
                        stagingDir = File(cacheDir, "bundle_bundled")
                    )
                }
            }.onSuccess { pkg ->
                displayStagedQueue(listOf(pkg))
                appendLog("Loaded bundled watch face: ${pkg.displayName} (${pkg.packageName ?: BUNDLED_FACE_ASSET})")
            }.onFailure { err ->
                appendLog("Failed loading bundled watch face: ${err.message}")
                Toast.makeText(this@MainActivity, "Failed to load bundled APK: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun stagePickedUris(uris: List<Uri>, fromShare: Boolean) {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val queueRoot = File(cacheDir, "staged_queue")
                    if (queueRoot.exists()) queueRoot.deleteRecursively()
                    queueRoot.mkdirs()

                    uris.mapIndexed { idx, uri ->
                        val fileName = queryFileName(uri) ?: "package_${idx + 1}.apk"
                        // Keep .apk (or bundle) extension so Android 15/16 PackageManager parses metadata reliably
                        val ext = when {
                            fileName.endsWith(".apks", ignoreCase = true) -> "apks"
                            fileName.endsWith(".xapk", ignoreCase = true) -> "xapk"
                            fileName.endsWith(".apkm", ignoreCase = true) -> "apkm"
                            fileName.endsWith(".zip", ignoreCase = true) -> "zip"
                            else -> "apk"
                        }
                        val rawCopy = File(queueRoot, "staged_$idx.$ext")
                        contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(rawCopy).use { output -> input.copyTo(output) }
                        } ?: throw IllegalStateException("Unable to read $fileName")
                        SplitApkExtractor.inspectAndStage(
                            context = this@MainActivity,
                            sourceFile = rawCopy,
                            displayName = fileName,
                            stagingDir = File(queueRoot, "splits_$idx")
                        )
                    }
                }
            }.onSuccess { staged ->
                displayStagedQueue(staged)
                val prefix = if (fromShare) "Shared" else "Selected"
                val validCount = staged.count { it.isValid }
                if (staged.size == 1) {
                    val only = staged.first()
                    if (only.isValid) {
                        val kind = if (only.isSplitBundle) "split bundle (${only.splitCount} APKs)" else "APK"
                        appendLog("$prefix $kind: ${only.displayName} (${only.packageName ?: "unknown"}, ${formatBytes(only.totalBytes)})")
                        if (fromShare) b.tvSharedApkNotice.text = "Shared to WatchBeam: ${only.displayName}"
                    } else {
                        appendLog("Invalid package: ${only.validationError}")
                        if (fromShare) b.tvSharedApkNotice.text = "Shared file is not a valid APK or bundle"
                    }
                } else {
                    appendLog("$prefix batch queue: $validCount/${staged.size} valid packages ready.")
                    if (fromShare) b.tvSharedApkNotice.text = "Shared $validCount/${staged.size} packages for batch install"
                }
            }.onFailure { err ->
                appendLog("Could not read selected file(s): ${err.message}")
                Toast.makeText(this@MainActivity, "Could not open file: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun displayStagedQueue(queue: List<SplitApkExtractor.StagedPackage>) {
        stagedQueue = queue
        lastFailedPackage = null
        b.layoutSelectedApk.visibility = View.VISIBLE
        b.btnApplyWatchFace.visibility = View.GONE
        b.btnUninstallAndRetry.visibility = View.GONE
        b.tvApkWffIssues.visibility = View.GONE
        b.btnPreviewLiveApk.visibility = View.GONE

        if (queue.size == 1) {
            val pkg = queue.first()
            b.tvApkName.text = pkg.displayName
            if (pkg.isValid) {
                b.tvApkDetails.text = buildString {
                    append(pkg.packageName ?: "Wear OS Package")
                    if (!pkg.versionName.isNullOrBlank()) append(" · v${pkg.versionName}")
                    if (pkg.isSplitBundle) append(" · ${pkg.splitCount} split APKs")
                    append(" · ${formatBytes(pkg.totalBytes)} · sha256:${pkg.sha256Short}")
                }
                val rep = pkg.wffReport
                when {
                    rep != null && rep.hasWatchFaceXml && rep.errorCount > 0 -> {
                        b.tvApkBadge.text = "WFF v2 Schema Error (${rep.errorCount} error${if (rep.errorCount > 1) "s" else ""})"
                        b.tvApkBadge.setTextColor(ContextCompat.getColor(this, R.color.status_err))
                        b.tvApkWffIssues.visibility = View.VISIBLE
                        b.tvApkWffIssues.setTextColor(ContextCompat.getColor(this, R.color.status_err))
                        b.tvApkWffIssues.text = rep.issues.joinToString("\n") { issue ->
                            val icon = if (issue.severity == WffValidator.Severity.ERROR) "✖" else "⚠"
                            "$icon ${issue.message}"
                        }
                    }
                    rep != null && rep.isCleanWff -> {
                        b.tvApkBadge.text = "WFF v2 Validated (0 errors · ${rep.drawableCount} drawables)"
                        b.tvApkBadge.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
                        if (rep.warningCount > 0) {
                            b.tvApkWffIssues.visibility = View.VISIBLE
                            b.tvApkWffIssues.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
                            b.tvApkWffIssues.text = rep.issues.joinToString("\n") { "⚠ ${it.message}" }
                        }
                    }
                    pkg.isSplitBundle -> {
                        b.tvApkBadge.text = "Split APK Bundle (${pkg.splitCount} splits) Verified"
                        b.tvApkBadge.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
                    }
                    else -> {
                        b.tvApkBadge.text = "Wear OS Companion App (non-WFF APK)"
                        b.tvApkBadge.setTextColor(ContextCompat.getColor(this, R.color.accent_primary))
                    }
                }
                if (pkg.apkFiles.isNotEmpty()) {
                    b.btnPreviewLiveApk.visibility = View.VISIBLE
                    b.btnPreviewLiveApk.text = if (rep?.hasWatchFaceXml == true || pkg.isWatchFaceFormat) {
                        "Preview Live (60 FPS) & Validate"
                    } else {
                        "Inspect in Live Runner"
                    }
                }
            } else {
                b.tvApkDetails.text = pkg.validationError ?: "Invalid APK or split bundle."
                b.tvApkBadge.text = "Cannot Install"
                b.tvApkBadge.setTextColor(ContextCompat.getColor(this, R.color.status_err))
            }
        } else {
            val valid = queue.filter { it.isValid }
            val totalBytes = valid.sumOf { it.totalBytes }
            val wffErrorItems = valid.filter { (it.wffReport?.errorCount ?: 0) > 0 }
            b.tvApkName.text = "Batch Queue · ${valid.size} of ${queue.size} packages ready"
            b.tvApkDetails.text = queue.joinToString("\n") { item ->
                val mark = when {
                    !item.isValid -> "✗"
                    (item.wffReport?.errorCount ?: 0) > 0 -> "⚠"
                    else -> "✓"
                }
                val extra = if (item.isSplitBundle) " (${item.splitCount} splits)" else ""
                "$mark ${item.displayName}$extra · ${formatBytes(item.totalBytes)}"
            }
            if (wffErrorItems.isNotEmpty()) {
                b.tvApkBadge.text = "Batch Queue · ${wffErrorItems.size} Watch Face WFF Schema Warning(s)"
                b.tvApkBadge.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
            } else if (valid.isNotEmpty()) {
                b.tvApkBadge.text = "Batch Queue Ready · ${formatBytes(totalBytes)} total"
                b.tvApkBadge.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            } else {
                b.tvApkBadge.text = "No Valid APKs in Selection"
                b.tvApkBadge.setTextColor(ContextCompat.getColor(this, R.color.status_err))
            }
            val firstFace = valid.firstOrNull { it.isWatchFaceFormat || it.wffReport?.hasWatchFaceXml == true }
            if (firstFace != null && firstFace.apkFiles.isNotEmpty()) {
                b.btnPreviewLiveApk.visibility = View.VISIBLE
                b.btnPreviewLiveApk.text = "Preview Live: ${firstFace.displayName}"
            }
        }
        updateInstallButtonState()
    }

    private fun runUninstallAndRetry(pkgItem: SplitApkExtractor.StagedPackage, packageName: String) {
        setInstallControlsBusy(true)
        b.btnUninstallAndRetry.visibility = View.GONE
        b.btnApplyWatchFace.visibility = View.GONE
        b.progressInstall.visibility = View.VISIBLE
        b.progressInstall.progress = 10
        b.tvInstallStatus.visibility = View.VISIBLE
        b.tvInstallStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
        b.tvInstallStatus.text = "Uninstalling existing $packageName..."
        appendLog("$ pm uninstall $packageName")

        lifecycleScope.launch {
            val uninstallRes = adb.uninstallPackage(packageName)
            uninstallRes.onSuccess { out ->
                appendLog(out.ifBlank { "Uninstall finished." })
                appendLog("Retrying installation of ${pkgItem.displayName}...")
                runBatchInstall(listOf(pkgItem))
            }.onFailure { err ->
                appendLog("Uninstall failed: ${err.message}")
                setInstallControlsBusy(false)
                b.tvInstallStatus.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_err))
                b.tvInstallStatus.text = "Could not uninstall existing version: ${err.message}"
                updateInstallButtonState()
            }
        }
    }

    private fun runBatchInstall(items: List<SplitApkExtractor.StagedPackage>) {
        setInstallControlsBusy(true)
        isTransferActive = true
        lastFailedPackage = null
        b.btnApplyWatchFace.visibility = View.GONE
        b.btnUninstallAndRetry.visibility = View.GONE
        b.progressInstall.visibility = View.VISIBLE
        b.progressInstall.progress = 0
        b.tvInstallStatus.visibility = View.VISIBLE
        b.tvInstallStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        b.tvInstallStatus.text = "Preparing transfer..."

        // Check low watch storage proactively
        val freeMb = currentDeviceInfo?.freeStorageMb
        val neededMb = (items.sumOf { it.totalBytes } / (1024L * 1024L)) * 2 + 20
        if (freeMb != null && freeMb < neededMb) {
            appendLog("Warning: Watch has only $freeMb MB free (recommended ~$neededMb MB).")
        }

        lifecycleScope.launch {
            var successCount = 0
            var lastFailure: PmInstallParser.InstallResult.Failure? = null
            var installedWatchFace = false

            try {
                for ((idx, item) in items.withIndex()) {
                    val prefix = if (items.size > 1) "[${idx + 1}/${items.size}] " else ""
                    val notifTitle = "WatchBeam · ${prefix}${item.displayName}"
                    TransferForegroundService.startOrUpdate(
                        this@MainActivity,
                        notifTitle,
                        "Uploading to Galaxy Watch...",
                        2
                    )

                    val result = adb.installPackageFiles(
                        apkFiles = item.apkFiles,
                        onProgress = { pct, status ->
                            val overallPct = ((idx * 100) + pct) / items.size
                            TransferForegroundService.startOrUpdate(
                                this@MainActivity,
                                notifTitle,
                                status,
                                overallPct
                            )
                            runOnUiThread {
                                b.progressInstall.progress = overallPct
                                b.tvInstallStatus.text = "$prefix$status"
                            }
                        },
                        onLog = { line ->
                            runOnUiThread { appendLog("$prefix$line") }
                        }
                    )

                    when (result) {
                        is PmInstallParser.InstallResult.Success -> {
                            successCount++
                            if (item.isWatchFaceFormat) installedWatchFace = true
                            historyStore.record(
                                InstallHistoryEntry(
                                    displayName = item.displayName,
                                    packageName = item.packageName.orEmpty(),
                                    versionName = item.versionName.orEmpty(),
                                    isSplitBundle = item.isSplitBundle,
                                    success = true,
                                    summary = "Installed",
                                    timestampMs = System.currentTimeMillis()
                                )
                            )
                        }
                        is PmInstallParser.InstallResult.Failure -> {
                            lastFailure = result
                            lastFailedPackage = item
                            historyStore.record(
                                InstallHistoryEntry(
                                    displayName = item.displayName,
                                    packageName = item.packageName.orEmpty(),
                                    versionName = item.versionName.orEmpty(),
                                    isSplitBundle = item.isSplitBundle,
                                    success = false,
                                    summary = result.errorCode,
                                    timestampMs = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
            } finally {
                TransferForegroundService.stop(this@MainActivity)
                isTransferActive = false
                setInstallControlsBusy(false)
                renderInstallHistory()
                updateInstallButtonState()
            }

            if (lastFailure == null) {
                b.progressInstall.progress = 100
                b.tvInstallStatus.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_ok))
                b.tvInstallStatus.text = when {
                    items.size > 1 -> "Batch complete: Installed all $successCount packages on your Watch8!"
                    installedWatchFace -> "Installed on Watch8! Long-press watch face → + Add → Downloaded (or tap Apply below)."
                    else -> "Installed successfully on your watch!"
                }
                if (installedWatchFace) {
                    b.btnApplyWatchFace.visibility = View.VISIBLE
                }
                allPackages = emptyList()
                refreshWatchStatusSilently()
            } else {
                b.tvInstallStatus.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_err))
                b.tvInstallStatus.text = if (items.size > 1) {
                    "Installed $successCount/${items.size}. Last error: ${lastFailure.friendlyMessage}"
                } else {
                    lastFailure.friendlyMessage
                }
                val failedPkg = lastFailedPackage
                if (lastFailure.canUninstallAndRetry && failedPkg != null && !failedPkg.packageName.isNullOrBlank()) {
                    b.btnUninstallAndRetry.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun setInstallControlsBusy(busy: Boolean) {
        b.btnInstallToWatch.isEnabled = !busy
        b.btnPickApk.isEnabled = !busy
        b.btnLoadBundledFace.isEnabled = !busy
    }

    private fun setupAppsTab() {
        packageAdapter = PackageAdapter(
            onApplyWatchFace = { pkg ->
                lifecycleScope.launch {
                    val res = adb.activateWatchFace(pkg.packageName)
                    res.onSuccess {
                        Toast.makeText(this@MainActivity, "Sent activate request for ${pkg.packageName}", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(this@MainActivity, "Failed: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onBackupApk = { pkg ->
                backupPackageApk(pkg)
            },
            onUninstall = { pkg ->
                AlertDialog.Builder(this)
                    .setTitle("Remove from Watch?")
                    .setMessage("Uninstall ${pkg.displayLabel} (${pkg.packageName}) from your Galaxy Watch8?")
                    .setPositiveButton("Remove") { _, _ ->
                        lifecycleScope.launch {
                            val res = adb.uninstallPackage(pkg.packageName)
                            res.onSuccess { out ->
                                Toast.makeText(this@MainActivity, "${pkg.displayLabel}: $out", Toast.LENGTH_SHORT).show()
                                refreshWatchPackages()
                            }.onFailure { err ->
                                Toast.makeText(this@MainActivity, "Uninstall failed: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        )

        b.rvWatchPackages.layoutManager = LinearLayoutManager(this)
        b.rvWatchPackages.adapter = packageAdapter

        b.btnRefreshApps.setOnClickListener { refreshWatchPackages() }
        b.etFilterPackages.doAfterTextChanged { applyPackageFilter() }
        b.chipGroupAppFilter.setOnCheckedStateChangeListener { _, _ -> applyPackageFilter() }
    }

    private fun backupPackageApk(pkg: WatchPackageInfo) {
        val remoteApkPath = pkg.apkPath
        if (remoteApkPath.isNullOrBlank()) {
            Toast.makeText(this, "No APK path available for ${pkg.packageName}", Toast.LENGTH_SHORT).show()
            return
        }
        if (!adb.isConnected()) {
            Toast.makeText(this, "Connect to your watch first.", Toast.LENGTH_SHORT).show()
            return
        }

        isTransferActive = true
        Toast.makeText(this, "Pulling ${pkg.displayLabel} APK from watch...", Toast.LENGTH_SHORT).show()
        TransferForegroundService.startOrUpdate(this, "WatchBeam · Backing up APK", pkg.packageName, 0)

        lifecycleScope.launch {
            try {
                val tmpFile = File(cacheDir, "${pkg.packageName}.apk")
                val pullRes = adb.pullRemoteFile(remoteApkPath, tmpFile) { received ->
                    TransferForegroundService.startOrUpdate(
                        this@MainActivity,
                        "WatchBeam · Backing up ${pkg.displayLabel}",
                        "Downloaded ${formatBytes(received)}...",
                        50
                    )
                }
                pullRes.onSuccess { bytes ->
                    val saved = withContext(Dispatchers.IO) {
                        WatchMediaSaver.saveBackupApkToDownloads(this@MainActivity, tmpFile, "${pkg.packageName}.apk")
                    }
                    saved.onSuccess { loc ->
                        Toast.makeText(
                            this@MainActivity,
                            "Backed up (${formatBytes(bytes)}) -> $loc",
                            Toast.LENGTH_LONG
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(this@MainActivity, "Could not save backup: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }.onFailure { err ->
                    Toast.makeText(this@MainActivity, "Backup failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            } finally {
                TransferForegroundService.stop(this@MainActivity)
                isTransferActive = false
            }
        }
    }

    private fun refreshWatchPackages() {
        if (!adb.isConnected()) {
            if (currentDeviceInfo != null) handleConnectionDropped()
            b.tvAppsEmpty.visibility = View.VISIBLE
            b.tvAppsEmpty.text = "Watch8 disconnected — reconnect on the Connect tab, then tap Refresh."
            packageAdapter.submitList(emptyList())
            return
        }
        b.btnRefreshApps.isEnabled = false
        b.tvAppsEmpty.visibility = View.VISIBLE
        b.tvAppsEmpty.text = "Loading installed packages from Watch8..."
        lifecycleScope.launch {
            val res = adb.listThirdPartyPackages()
            b.btnRefreshApps.isEnabled = true
            res.onSuccess { list ->
                allPackages = list
                applyPackageFilter()
            }.onFailure { err ->
                if (!adb.isConnected()) handleConnectionDropped()
                b.tvAppsEmpty.visibility = View.VISIBLE
                b.tvAppsEmpty.text = "Failed to list watch packages: ${err.message}"
            }
        }
    }

    private fun applyPackageFilter() {
        val query = b.etFilterPackages.text?.toString().orEmpty().trim()
        val filterFacesOnly = b.chipFilterFaces.isChecked
        val filterAppsOnly = b.chipFilterApps.isChecked

        val filtered = allPackages.filter { pkg ->
            val matchesCategory = when {
                filterFacesOnly -> pkg.isWatchFaceCandidate
                filterAppsOnly -> !pkg.isWatchFaceCandidate
                else -> true
            }
            val matchesQuery = query.isEmpty() ||
                pkg.packageName.contains(query, ignoreCase = true) ||
                pkg.displayLabel.contains(query, ignoreCase = true)
            matchesCategory && matchesQuery
        }
        packageAdapter.submitList(filtered)
        b.tvAppsEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        if (filtered.isEmpty()) {
            b.tvAppsEmpty.text = if (allPackages.isEmpty()) {
                "No third-party packages found on the watch."
            } else {
                "No packages match the current filter."
            }
        }
    }

    private fun setupToolsTab() {
        b.btnRefreshWatchStatus.setOnClickListener {
            if (!adb.isConnected()) {
                Toast.makeText(this, "Connect to your watch first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            b.btnRefreshWatchStatus.isEnabled = false
            lifecycleScope.launch {
                val res = adb.fetchDeviceInfo()
                b.btnRefreshWatchStatus.isEnabled = true
                res.onSuccess { info ->
                    currentDeviceInfo = info
                    updateConnectionBanner(info)
                    renderWatchHealthCard(info)
                }.onFailure { err ->
                    Toast.makeText(this@MainActivity, "Refresh failed: ${err.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        b.btnTakeScreenshot.setOnClickListener {
            if (!adb.isConnected()) {
                Toast.makeText(this, "Connect to your watch first.", Toast.LENGTH_SHORT).show()
                selectTab(TAB_CONNECT)
                return@setOnClickListener
            }
            captureWatchScreenshot()
        }

        b.btnPushFileToWatch.setOnClickListener {
            if (!adb.isConnected()) {
                Toast.makeText(this, "Connect to your watch first.", Toast.LENGTH_SHORT).show()
                selectTab(TAB_CONNECT)
                return@setOnClickListener
            }
            val pushIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            filePushPicker.launch(Intent.createChooser(pushIntent, "Choose File to Push to Watch"))
        }

        b.chipPresetBattery.setOnClickListener { runShellPreset("dumpsys battery | grep -E 'level|status|temperature'") }
        b.chipPresetStorage.setOnClickListener { runShellPreset("df -h /data /sdcard") }
        b.chipPresetScreen.setOnClickListener { runShellPreset("wm size && wm density") }
        b.chipPresetVersion.setOnClickListener { runShellPreset("getprop ro.product.model && getprop ro.build.version.release && getprop ro.build.display.id") }

        b.btnRunShell.setOnClickListener {
            val cmd = b.etShellCommand.text?.toString().orEmpty().trim()
            if (cmd.isEmpty()) {
                Toast.makeText(this, "Enter an ADB shell command first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            runShellPreset(cmd)
        }

        b.btnClearHistory.setOnClickListener {
            historyStore.clear()
            renderInstallHistory()
        }
    }

    private fun captureWatchScreenshot() {
        b.btnTakeScreenshot.isEnabled = false
        b.tvScreenshotStatus.visibility = View.VISIBLE
        b.tvScreenshotStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        b.tvScreenshotStatus.text = "Waking Watch8 & capturing native screen..."
        isTransferActive = true

        lifecycleScope.launch {
            try {
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "Watch8_$ts.png"
                val tmpPng = File(cacheDir, fileName)
                val res = adb.captureScreenshot(tmpPng)
                res.onSuccess { png ->
                    val saved = withContext(Dispatchers.IO) {
                        WatchMediaSaver.saveScreenshotToGallery(this@MainActivity, png, fileName)
                    }
                    val bitmap = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(png.absolutePath) }
                    if (bitmap != null) {
                        b.ivScreenshotPreview.setImageBitmap(bitmap)
                        b.ivScreenshotPreview.visibility = View.VISIBLE
                    }
                    saved.onSuccess { path ->
                        b.tvScreenshotStatus.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_ok))
                        b.tvScreenshotStatus.text = "Saved to Gallery: $path (${formatBytes(png.length())})"
                    }.onFailure { err ->
                        b.tvScreenshotStatus.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_warn))
                        b.tvScreenshotStatus.text = "Captured preview, but Gallery save failed: ${err.message}"
                    }
                }.onFailure { err ->
                    b.tvScreenshotStatus.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_err))
                    b.tvScreenshotStatus.text = "Screenshot failed: ${err.message}"
                }
            } finally {
                isTransferActive = false
                b.btnTakeScreenshot.isEnabled = true
            }
        }
    }

    private fun pushPickedFileToWatch(uri: Uri) {
        b.btnPushFileToWatch.isEnabled = false
        b.progressFilePush.visibility = View.VISIBLE
        b.progressFilePush.progress = 0
        b.tvFilePushStatus.visibility = View.VISIBLE
        b.tvFilePushStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        b.tvFilePushStatus.text = "Preparing file..."
        isTransferActive = true

        lifecycleScope.launch {
            try {
                val (fileName, localCopy) = withContext(Dispatchers.IO) {
                    val name = queryFileName(uri) ?: "file_${System.currentTimeMillis()}"
                    val staged = File(cacheDir, "push_tmp.bin")
                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(staged).use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Could not open selected file.")
                    name to staged
                }

                TransferForegroundService.startOrUpdate(this@MainActivity, "WatchBeam · Pushing $fileName", "Sending over Wi-Fi...", 5)

                val res = adb.pushFileToWatchDownloads(localCopy, fileName) { sent, total ->
                    val pct = if (total > 0) ((sent * 100L) / total).toInt().coerceIn(1, 100) else 50
                    TransferForegroundService.startOrUpdate(
                        this@MainActivity,
                        "WatchBeam · Pushing $fileName",
                        "${formatBytes(sent)} / ${formatBytes(total)}",
                        pct
                    )
                    runOnUiThread {
                        b.progressFilePush.progress = pct
                        b.tvFilePushStatus.text = "Sending $fileName (${formatBytes(sent)} / ${formatBytes(total)})..."
                    }
                }
                res.onSuccess { remotePath ->
                    b.progressFilePush.progress = 100
                    b.tvFilePushStatus.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_ok))
                    b.tvFilePushStatus.text = "Sent to watch: $remotePath"
                }.onFailure { err ->
                    b.tvFilePushStatus.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_err))
                    b.tvFilePushStatus.text = "Push failed: ${err.message}"
                }
            } catch (e: Exception) {
                b.tvFilePushStatus.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.status_err))
                b.tvFilePushStatus.text = "Could not push file: ${e.message}"
            } finally {
                TransferForegroundService.stop(this@MainActivity)
                isTransferActive = false
                b.btnPushFileToWatch.isEnabled = true
            }
        }
    }

    private fun runShellPreset(command: String) {
        b.etShellCommand.setText(command)
        if (!adb.isConnected()) {
            if (currentDeviceInfo != null) handleConnectionDropped()
            Toast.makeText(this, "Watch8 connection dropped — reconnecting on Connect tab.", Toast.LENGTH_SHORT).show()
            selectTab(TAB_CONNECT)
            return
        }
        b.btnRunShell.isEnabled = false
        b.tvShellOutput.text = "$ $command\nRunning..."
        lifecycleScope.launch {
            val res = adb.runShell(command)
            b.btnRunShell.isEnabled = true
            res.onSuccess { out ->
                b.tvShellOutput.text = "$ $command\n${out.trim().ifEmpty { "(no output)" }}"
            }.onFailure { err ->
                if (!adb.isConnected()) handleConnectionDropped()
                b.tvShellOutput.text = "$ $command\nError: ${err.message}"
            }
        }
    }

    private fun refreshWatchStatusSilently() {
        if (!adb.isConnected()) return
        lifecycleScope.launch {
            adb.fetchDeviceInfo().onSuccess { info ->
                currentDeviceInfo = info
                updateConnectionBanner(info)
                renderWatchHealthCard(info)
            }
        }
    }

    private fun renderWatchHealthCard(info: WatchDeviceInfo?) {
        if (info == null || !adb.isConnected()) {
            b.tvWatchHealthSummary.text = "Connect your Watch8 to check battery & free storage."
            b.progressWatchStorage.progress = 0
            return
        }
        val bat = info.batteryPercent?.let { "Battery: $it%" } ?: "Battery: --"
        b.tvWatchHealthSummary.text = "${info.displayTitle} · $bat · ${info.storageSummary}"
        val free = info.freeStorageMb
        val total = info.totalStorageMb
        if (free != null && total != null && total > 0) {
            val usedPct = (((total - free).coerceAtLeast(0L) * 100L) / total).toInt().coerceIn(0, 100)
            b.progressWatchStorage.progress = usedPct
        } else {
            b.progressWatchStorage.progress = 0
        }
    }

    private fun renderInstallHistory() {
        val entries = historyStore.load()
        if (entries.isEmpty()) {
            b.tvInstallHistory.text = "No installs recorded yet."
            return
        }
        b.tvInstallHistory.text = entries.joinToString("\n") { e ->
            val icon = if (e.success) "✓" else "✗"
            val tag = if (e.isSplitBundle) " [Split]" else ""
            val ver = if (e.versionName.isNotBlank()) " v${e.versionName}" else ""
            "$icon ${e.formattedTime()} · ${e.displayName}$ver$tag (${e.summary})"
        }
    }

    private fun updateConnectionBanner(info: WatchDeviceInfo?, dropped: Boolean = false) {
        if (info != null && adb.isConnected()) {
            b.statusDot.setBackgroundColor(ContextCompat.getColor(this, R.color.status_ok))
            val bat = info.batteryPercent?.let { " · $it%" } ?: ""
            val storage = info.freeStorageMb?.let {
                if (it >= 1024) String.format(Locale.US, " · %.1f GB free", it / 1024.0) else " · $it MB free"
            } ?: ""
            b.tvConnectionStatus.text = "Connected · ${info.displayTitle}$bat$storage"
            b.tvConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            b.btnDisconnectTop.visibility = View.VISIBLE
            b.tvConnectionBannerAction.visibility = View.GONE
        } else {
            b.statusDot.setBackgroundColor(
                ContextCompat.getColor(this, if (dropped) R.color.status_err else R.color.status_warn)
            )
            b.tvConnectionStatus.text = if (dropped) {
                "Connection lost — tap to reconnect"
            } else {
                "Not connected — tap here to connect Watch8"
            }
            b.tvConnectionStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            b.btnDisconnectTop.visibility = View.GONE
            b.tvConnectionBannerAction.visibility = View.VISIBLE
        }
        updateInstallButtonState()
    }

    private fun updateInstallButtonState() {
        val validCount = stagedQueue.count { it.isValid }
        val connected = adb.isConnected()
        val candidate = quickConnectCandidate
        b.tvConnectionBannerAction.visibility = if (connected) View.GONE else View.VISIBLE
        b.tvConnectionBannerAction.text = when {
            isConnecting -> "Connecting..."
            candidate != null -> "Reconnect ›"
            else -> "Connect ›"
        }
        b.btnInstallToWatch.isEnabled = validCount > 0 && !isConnecting && !isTransferActive
        b.btnInstallToWatch.text = when {
            validCount == 0 -> "Select an APK or Bundle Above"
            isTransferActive -> "Installing..."
            connected && validCount > 1 -> "Install All $validCount Packages to Watch"
            connected && stagedQueue.firstOrNull()?.isSplitBundle == true ->
                "Install Split Bundle (${stagedQueue.first().splitCount} APKs)"
            connected -> "Install APK to Watch"
            isConnecting -> "Connecting to Watch..."
            candidate != null -> "Reconnect Watch (${candidate.host}:${candidate.port})"
            else -> "Connect Watch First to Install"
        }
    }

    private fun setConnectButtonsEnabled(enabled: Boolean) {
        b.btnPair.isEnabled = enabled
        b.btnConnect.isEnabled = enabled
        b.btnQuickReconnect.isEnabled = enabled
        updateInstallButtonState()
    }

    private fun showConnectFeedback(message: String, isError: Boolean) {
        b.tvConnectFeedback.visibility = View.VISIBLE
        b.tvConnectFeedback.text = message
        b.tvConnectFeedback.setTextColor(
            ContextCompat.getColor(this, if (isError) R.color.status_err else R.color.accent_primary)
        )
    }

    private fun appendLog(line: String) {
        if (installLogs.isNotEmpty()) installLogs.append('\n')
        installLogs.append(line)
        b.tvInstallLog.text = installLogs.toString()
    }

    private fun queryFileName(uri: Uri): String? {
        return contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun formatBytes(bytes: Long): String {
        return if (bytes >= 1024 * 1024) {
            String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        } else {
            "${(bytes / 1024L).coerceAtLeast(1)} KB"
        }
    }
}
