package com.joe.watchbeam.preview

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/**
 * Full-screen built-in Live 60 FPS Watch Face Format (WFF v2) Runner & Validator.
 *
 * Extracts `res/raw/watchface.xml` and PNG drawables under `res/drawable*` from any selected
 * watch face APK into memory and serves them to the local WebView via
 * [WebViewClient.shouldInterceptRequest] (instant RAM loading, zero external CDN dependencies).
 */
class WatchFaceRunnerActivity : AppCompatActivity() {

    companion object {
        private const val VIRTUAL_HOST = "watchface.local"

        const val EXTRA_APK_PATH = "extra_apk_path"
        const val EXTRA_DISPLAY_NAME = "extra_display_name"
        const val EXTRA_XML_OVERRIDE_PATH = "extra_xml_override_path"
        const val EXTRA_DRAWABLE_OVERRIDE_DIR = "extra_drawable_override_dir"

        const val RESULT_BEAM_APK_PATH = "result_beam_apk_path"
        const val RESULT_BEAM_DISPLAY_NAME = "result_beam_display_name"
    }

    private lateinit var webView: WebView
    private val loadedAssets = ConcurrentHashMap<String, ByteArray>()
    private val ioPool = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var currentApkFile: File? = null

    @Volatile
    private var currentDisplayName: String = "watchface.apk"

    @Volatile
    private var loadGeneration: Int = 0

    @Volatile
    private var runnerReady: Boolean = false

    @Volatile
    private var pendingLoadRunnable: Runnable? = null

    private val apkPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val uri = res.data?.data ?: res.data?.clipData?.let { if (it.itemCount > 0) it.getItemAt(0)?.uri else null }
            if (uri != null) {
                loadApkFromUri(uri)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#0B101B")
        window.navigationBarColor = Color.parseColor("#0B101B")

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0B101B"))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0B101B"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            addJavascriptInterface(RunnerBridge(), "AndroidBridge")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val uri = request?.url ?: return super.shouldInterceptRequest(view, request)
                    if (VIRTUAL_HOST == uri.host) {
                        val path = uri.path
                        if (path.isNullOrEmpty() || path == "/" || path == "/index.html") {
                            return runCatching {
                                WebResourceResponse("text/html", "UTF-8", assets.open("wff_runner.html"))
                            }.getOrNull()
                        }
                        val key = path.removePrefix("/")
                        val data = loadedAssets[key]
                        if (data != null) {
                            val mime = when {
                                key.endsWith(".xml") -> "application/xml"
                                key.endsWith(".png") -> "image/png"
                                else -> "application/octet-stream"
                            }
                            return WebResourceResponse(
                                mime,
                                if (key.endsWith(".xml")) "UTF-8" else null,
                                ByteArrayInputStream(data)
                            )
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }
            }
        }

        root.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(root)

        val apkPath = intent?.getStringExtra(EXTRA_APK_PATH)
        val displayName = intent?.getStringExtra(EXTRA_DISPLAY_NAME)
        val xmlOverridePath = intent?.getStringExtra(EXTRA_XML_OVERRIDE_PATH)
        val drawableOverrideDirPath = intent?.getStringExtra(EXTRA_DRAWABLE_OVERRIDE_DIR)

        if (!apkPath.isNullOrBlank()) {
            val file = File(apkPath)
            val xmlOverrideFile = xmlOverridePath?.let { File(it) }?.takeIf { it.isFile }
            val drawableOverrideDir = drawableOverrideDirPath?.let { File(it) }?.takeIf { it.isDirectory }
            pendingLoadRunnable = Runnable {
                loadApkFromFile(
                    apkFile = file,
                    displayName = displayName?.ifBlank { file.name } ?: file.name,
                    xmlOverrideFile = xmlOverrideFile,
                    drawableOverrideDir = drawableOverrideDir
                )
            }
        }

        webView.loadUrl("https://$VIRTUAL_HOST/index.html")
    }

    private fun loadApkFromUri(uri: Uri) {
        evalJs("window.onNativeLoading && window.onNativeLoading()")
        ioPool.execute {
            try {
                val displayName = queryDisplayName(uri)
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
                    if (it.lowercase(Locale.US).endsWith(".apk")) it else "$it.apk"
                }
                val cacheFolder = File(cacheDir, "runner_apks").apply { mkdirs() }
                cacheFolder.listFiles()?.forEach { it.delete() }
                val cached = File(cacheFolder, safeName)
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(cached).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Unable to open selected APK file.")

                loadApkFromFileInternal(
                    apkFile = cached,
                    displayName = displayName,
                    xmlOverrideFile = null,
                    drawableOverrideDir = null
                )
            } catch (e: Exception) {
                val msg = e.message ?: e.toString()
                mainHandler.post { evalJs("window.onNativeError(${JSONObject.quote(msg)})") }
            }
        }
    }

    private fun loadApkFromFile(
        apkFile: File,
        displayName: String,
        xmlOverrideFile: File?,
        drawableOverrideDir: File?
    ) {
        evalJs("window.onNativeLoading && window.onNativeLoading()")
        ioPool.execute {
            try {
                loadApkFromFileInternal(apkFile, displayName, xmlOverrideFile, drawableOverrideDir)
            } catch (e: Exception) {
                val msg = e.message ?: e.toString()
                mainHandler.post { evalJs("window.onNativeError(${JSONObject.quote(msg)})") }
            }
        }
    }

    private fun loadApkFromFileInternal(
        apkFile: File,
        displayName: String,
        xmlOverrideFile: File?,
        drawableOverrideDir: File?
    ) {
        if (!apkFile.exists() || !apkFile.isFile) {
            throw IllegalStateException("APK file not found: ${apkFile.name}")
        }
        currentApkFile = apkFile
        currentDisplayName = displayName

        val nextAssets = ConcurrentHashMap<String, ByteArray>()
        val drawables = LinkedHashSet<String>()
        var hasWatchFaceXml = false
        var hasDex = false

        ZipInputStream(FileInputStream(apkFile)).use { zis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val ze = zis.nextEntry ?: break
                val name = ze.name
                when {
                    name == "res/raw/watchface.xml" -> {
                        nextAssets["watchface.xml"] = readAll(zis, buf)
                        hasWatchFaceXml = true
                    }
                    name == "classes.dex" -> {
                        hasDex = true
                    }
                    name.startsWith("res/drawable") && name.lowercase(Locale.US).endsWith(".png") -> {
                        val base = name.substringAfterLast('/')
                        val key = base.substring(0, base.length - 4)
                        if (key.isNotEmpty()) {
                            nextAssets["drawable/$key.png"] = readAll(zis, buf)
                            drawables.add(key)
                        }
                    }
                }
                zis.closeEntry()
            }
        }

        // Apply optional live unsaved edits from Watch Face Studio Direct Editor
        if (xmlOverrideFile != null && xmlOverrideFile.isFile) {
            nextAssets["watchface.xml"] = xmlOverrideFile.readBytes()
            hasWatchFaceXml = true
        }
        if (drawableOverrideDir != null && drawableOverrideDir.isDirectory) {
            drawableOverrideDir.listFiles { f -> f.isFile && f.name.lowercase(Locale.US).endsWith(".png") }
                ?.forEach { overridePng ->
                    val key = overridePng.name.substring(0, overridePng.name.length - 4)
                    if (key.isNotEmpty()) {
                        nextAssets["drawable/$key.png"] = overridePng.readBytes()
                        drawables.add(key)
                    }
                }
        }

        val sortedDrawables = drawables.sorted()
        loadedAssets.clear()
        loadedAssets.putAll(nextAssets)
        val gen = ++loadGeneration

        val payload = JSONObject().apply {
            put("fileName", displayName)
            put("fileSize", apkFile.length())
            put("hasWatchFaceXml", hasWatchFaceXml)
            put("hasDex", hasDex)
            put("gen", gen)
            put("drawables", JSONArray(sortedDrawables))
        }

        val js = "window.onNativeApkLoaded($payload)"
        mainHandler.post { evalJs(js) }
    }

    private fun queryDisplayName(uri: Uri): String {
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)?.trim()
                    if (!name.isNullOrEmpty()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "watchface.apk" } ?: "watchface.apk"
    }

    private fun readAll(input: InputStream, buf: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            baos.write(buf, 0, n)
        }
        return baos.toByteArray()
    }

    private fun evalJs(script: String) {
        if (!isFinishing && !isDestroyed) {
            webView.evaluateJavascript(script, null)
        }
    }

    inner class RunnerBridge {
        @JavascriptInterface
        fun onRunnerReady() {
            mainHandler.post {
                runnerReady = true
                val pending = pendingLoadRunnable
                pendingLoadRunnable = null
                pending?.run()
            }
        }

        @JavascriptInterface
        fun closeRunner() {
            mainHandler.post { finish() }
        }

        @JavascriptInterface
        fun pickApk() {
            mainHandler.post {
                val pick = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                apkPicker.launch(Intent.createChooser(pick, "Choose Watch Face APK (Samsung My Files recommended)"))
            }
        }

        @JavascriptInterface
        fun beamLoadedApk() {
            mainHandler.post {
                val f = currentApkFile
                if (f == null || !f.exists()) {
                    Toast.makeText(this@WatchFaceRunnerActivity, "Load a watch face APK first.", Toast.LENGTH_SHORT).show()
                    return@post
                }
                val result = Intent().apply {
                    putExtra(RESULT_BEAM_APK_PATH, f.absolutePath)
                    putExtra(RESULT_BEAM_DISPLAY_NAME, currentDisplayName)
                }
                setResult(RESULT_OK, result)
                finish()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ioPool.shutdownNow()
        webView.destroy()
    }
}
