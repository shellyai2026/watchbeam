package com.joe.watchbeam.preview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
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
 * Controls the dedicated `Preview` tab hosting the built-in Live 60 FPS Watch Face Format (WFF v2)
 * WebView Runner & Validator.
 *
 * Extracts `res/raw/watchface.xml` and PNG drawables under `res/drawable*` into memory and serves
 * them to the embedded WebView via [WebViewClient.shouldInterceptRequest] with zero external CDN.
 */
class LivePreviewTabController(
    private val context: Context,
    private val webView: WebView,
    private val onPickApkRequested: () -> Unit,
    private val onBeamLoadedApk: (apkFile: File, displayName: String) -> Unit
) {

    companion object {
        private const val VIRTUAL_HOST = "watchface.local"
    }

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

    @Volatile
    private var destroyed: Boolean = false

    @SuppressLint("SetJavaScriptEnabled")
    fun setup() {
        webView.setBackgroundColor(Color.parseColor("#0B101B"))
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        webView.addJavascriptInterface(RunnerBridge(), "AndroidBridge")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val uri = request?.url ?: return super.shouldInterceptRequest(view, request)
                if (VIRTUAL_HOST == uri.host) {
                    val path = uri.path
                    if (path.isNullOrEmpty() || path == "/" || path == "/index.html") {
                        return runCatching {
                            WebResourceResponse("text/html", "UTF-8", context.assets.open("wff_runner.html"))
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
        webView.loadUrl("https://$VIRTUAL_HOST/index.html")
    }

    fun loadApkFromUri(uri: Uri) {
        runWhenReady {
            evalJs("window.onNativeLoading && window.onNativeLoading()")
            ioPool.execute {
                try {
                    val displayName = queryDisplayName(uri)
                    val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
                        if (it.lowercase(Locale.US).endsWith(".apk")) it else "$it.apk"
                    }
                    val cacheFolder = File(context.cacheDir, "runner_apks").apply { mkdirs() }
                    cacheFolder.listFiles()?.forEach { it.delete() }
                    val cached = File(cacheFolder, safeName)
                    context.contentResolver.openInputStream(uri)?.use { input ->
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
    }

    fun loadApkFromFile(
        apkFile: File,
        displayName: String,
        xmlOverrideFile: File? = null,
        drawableOverrideDir: File? = null
    ) {
        runWhenReady {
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
    }

    private fun runWhenReady(action: () -> Unit) {
        if (runnerReady) {
            action()
        } else {
            pendingLoadRunnable = Runnable { action() }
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
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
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
        if (!destroyed) {
            webView.evaluateJavascript(script, null)
        }
    }

    fun destroy() {
        destroyed = true
        ioPool.shutdownNow()
        webView.destroy()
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
        fun isEmbeddedTab(): Boolean = true

        @JavascriptInterface
        fun closeRunner() {
            // No-op when embedded in the dedicated Preview tab
        }

        @JavascriptInterface
        fun pickApk() {
            mainHandler.post { onPickApkRequested() }
        }

        @JavascriptInterface
        fun beamLoadedApk() {
            mainHandler.post {
                val f = currentApkFile
                if (f == null || !f.exists()) {
                    Toast.makeText(context, "Load a watch face APK first.", Toast.LENGTH_SHORT).show()
                    return@post
                }
                onBeamLoadedApk(f, currentDisplayName)
            }
        }
    }
}
