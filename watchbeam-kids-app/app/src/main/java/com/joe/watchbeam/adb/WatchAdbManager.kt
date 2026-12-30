package com.joe.watchbeam.adb

import android.content.Context
import android.os.Build
import com.joe.watchbeam.crypto.AdbKeyManager
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbAuthenticationFailedException
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.Locale
import java.util.concurrent.TimeUnit

data class WatchDeviceInfo(
    val model: String,
    val manufacturer: String,
    val androidRelease: String,
    val sdkInt: String,
    val batteryPercent: Int?,
    val freeStorageMb: Long? = null,
    val totalStorageMb: Long? = null
) {
    val displayTitle: String
        get() = listOf(manufacturer, model)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Wear OS Watch" }

    val storageSummary: String
        get() = when {
            freeStorageMb != null && totalStorageMb != null && totalStorageMb > 0 ->
                "${formatMb(freeStorageMb)} free / ${formatMb(totalStorageMb)}"
            freeStorageMb != null -> "${formatMb(freeStorageMb)} free"
            else -> "Storage unknown"
        }

    private fun formatMb(mb: Long): String {
        return if (mb >= 1024) {
            String.format(Locale.US, "%.1f GB", mb / 1024.0)
        } else {
            "$mb MB"
        }
    }
}

data class WatchPackageInfo(
    val packageName: String,
    val isWatchFaceCandidate: Boolean,
    val apkPath: String? = null,
    val displayLabel: String = deriveFriendlyLabel(packageName)
) {
    companion object {
        fun deriveFriendlyLabel(packageName: String): String {
            val parts = packageName.split('.').filter { it.isNotBlank() }
            val meaningful = parts.lastOrNull {
                it.lowercase(Locale.US) !in setOf("app", "android", "wear", "wearos", "watch", "com", "org", "net", "io")
            } ?: parts.lastOrNull() ?: packageName
            return meaningful
                .replace(Regex("([a-z])([A-Z])"), "$1 $2")
                .replace('_', ' ')
                .replace('-', ' ')
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase(Locale.US) } }
        }
    }
}

/**
 * Pure parser helpers for ADB shell outputs (`df -k /data` and `pm list packages -3 -f`).
 */
object WatchShellParsers {

    /**
     * Parses `df -k /data` output into `(freeMb, totalMb)`.
     * Handles both standard Toybox/Busybox (`Filesystem 1K-blocks Used Available Use% Mounted on`)
     * and wrapped 2-line outputs.
     */
    fun parseDfKilobytes(output: String): Pair<Long?, Long?> {
        val tokens = output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("Filesystem", ignoreCase = true) }
            .flatMap { it.split(Regex("\\s+")).asSequence() }
            .toList()
        // Look for three consecutive positive integers: totalKb, usedKb, availKb
        for (i in 0..tokens.size - 3) {
            val totalKb = tokens[i].toLongOrNull()
            val usedKb = tokens[i + 1].toLongOrNull()
            val availKb = tokens[i + 2].toLongOrNull()
            if (totalKb != null && usedKb != null && availKb != null && totalKb > 0) {
                return (availKb / 1024L) to (totalKb / 1024L)
            }
        }
        return null to null
    }

    /**
     * Parses `pm list packages -3 -f` lines like:
     * `package:/data/app/~~abc/com.joe.watchface.solardigital-xyz/base.apk=com.joe.watchface.solardigital`
     * Also accepts plain `package:com.example.app` lines.
     */
    fun parsePackageList(output: String): List<WatchPackageInfo> {
        return output.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .mapNotNull { line ->
                val body = line.removePrefix("package:").trim()
                val eqIdx = body.lastIndexOf('=')
                val (apkPath, pkg) = if (eqIdx > 0) {
                    body.substring(0, eqIdx).trim() to body.substring(eqIdx + 1).trim()
                } else {
                    null to body
                }
                if (pkg.isEmpty()) return@mapNotNull null
                val looksLikeFace = pkg.contains("watchface", ignoreCase = true) ||
                    pkg.contains("watch.face", ignoreCase = true) ||
                    pkg.contains("face", ignoreCase = true) ||
                    pkg.contains("wff", ignoreCase = true)
                WatchPackageInfo(
                    packageName = pkg,
                    isWatchFaceCandidate = looksLikeFace,
                    apkPath = apkPath
                )
            }
            .sortedWith(compareByDescending<WatchPackageInfo> { it.isWatchFaceCandidate }.thenBy { it.packageName })
            .toList()
    }
}

/**
 * Manages Wireless ADB pairing (SPAKE2 + TLS 1.3), TLS connection, single & split-bundle APK
 * installation, `sync:` push/pull, watch screenshots, storage diagnostics, and Wear OS package management.
 */
class WatchAdbManager(context: Context) {

    private val appContext = context.applicationContext
    private val keyManager = AdbKeyManager(File(appContext.filesDir, "adb_identity"))
    private var identity = keyManager.getOrCreateIdentity("WatchBeam")

    private val connectionManager = object : AbsAdbConnectionManager() {
        init {
            // Ensure TLS 1.3 (STLS) Wireless Debugging is always enabled for Wear OS 5/6 targets
            setApi(maxOf(Build.VERSION.SDK_INT, 34))
            setTimeout(30, TimeUnit.SECONDS)
            // Keep false so legacy TCP ADB (port 5555) can display the "Allow debugging" prompt on watch,
            // while Wear OS 5/6 TLS 1.3 still throws AdbPairingRequiredException immediately if unpaired.
            setThrowOnUnauthorised(false)
        }

        override fun getPrivateKey(): PrivateKey = identity.privateKey
        override fun getCertificate(): Certificate = identity.certificate
        override fun getDeviceName(): String = "WatchBeam"
    }

    @Volatile
    var connectedEndpoint: String? = null
        private set

    fun isConnected(): Boolean = runCatching { connectionManager.isConnected }.getOrDefault(false)

    suspend fun resetIdentity(): Unit = withContext(Dispatchers.IO) {
        disconnect()
        identity = keyManager.regenerateIdentity("WatchBeam")
    }

    /**
     * Lightweight keep-alive check used by the heartbeat monitor to detect dropped Wi-Fi sessions.
     */
    suspend fun ping(): Boolean = withContext(Dispatchers.IO) {
        if (!isConnected()) return@withContext false
        runCatching {
            val out = runShellInternal("echo ok")
            out.contains("ok")
        }.getOrDefault(false)
    }

    /**
     * Pairs WatchBeam's persistent RSA-2048 certificate with the watch's Wireless Debugging
     * pairing port using Android's SPAKE2 + TLS 1.3 protocol.
     */
    suspend fun pair(host: String, port: Int, pairingCode: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanHost = host.trim()
                val cleanCode = pairingCode.filter { it.isDigit() }
                require(cleanHost.isNotEmpty()) { "Enter the watch's IP address." }
                require(port in 1..65535) { "Pairing port must be between 1 and 65535." }
                require(cleanCode.length == 6) { "Pairing code must be 6 digits." }

                val ok = connectionManager.pair(cleanHost, port, cleanCode)
                if (!ok) {
                    throw IOException("Watch rejected the pairing handshake. Check the 6-digit code and port.")
                }
                "Paired with $cleanHost:$port. Now connect using the main Wireless debugging port."
            }
        }

    /**
     * Connects to the watch's Wireless Debugging main port over TLS 1.3.
     */
    suspend fun connect(host: String, port: Int): Result<WatchDeviceInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanHost = host.trim()
                require(cleanHost.isNotEmpty()) { "Enter the watch's IP address." }
                require(port in 1..65535) { "Connect port must be between 1 and 65535." }

                runCatching { connectionManager.disconnect() }
                connectedEndpoint = null

                val connected = try {
                    connectionManager.connect(cleanHost, port)
                } catch (e: AdbPairingRequiredException) {
                    throw IOException("Watch requires pairing first. Tap 'Pair new device' on your watch and complete Step 1.", e)
                } catch (e: AdbAuthenticationFailedException) {
                    throw IOException("Watch rejected ADB key authorization. Pair again in Step 1 or accept the prompt on your watch.", e)
                }

                if (!connected || !connectionManager.isConnected) {
                    throw IOException("Could not establish ADB session with $cleanHost:$port. Ensure Wireless debugging is ON and both devices share the same Wi-Fi/hotspot.")
                }

                connectedEndpoint = "$cleanHost:$port"
                fetchDeviceInfoInternal()
            }
        }

    suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        connectedEndpoint = null
        runCatching { connectionManager.disconnect() }
    }

    suspend fun runShell(command: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching { runShellInternal(command) }
    }

    suspend fun fetchDeviceInfo(): Result<WatchDeviceInfo> = withContext(Dispatchers.IO) {
        runCatching { fetchDeviceInfoInternal() }
    }

    /**
     * Installs either a single `.apk` OR a multi-APK split bundle (`.apks` / `.xapk`) onto the watch.
     */
    suspend fun installPackageFiles(
        apkFiles: List<File>,
        onProgress: (percent: Int, statusText: String) -> Unit,
        onLog: (String) -> Unit
    ): PmInstallParser.InstallResult {
        return when {
            apkFiles.isEmpty() -> PmInstallParser.InstallResult.Failure(
                errorCode = "NO_FILES",
                friendlyMessage = "No valid APK files found to install.",
                rawOutput = "No APK files."
            )
            apkFiles.size == 1 -> installApk(apkFiles.first(), onProgress, onLog)
            else -> installSplitBundle(apkFiles, onProgress, onLog)
        }
    }

    /**
     * Pushes [apkFile] to `/data/local/tmp/` via ADB `sync:` protocol (bit-exact binary transfer),
     * runs `pm install -r`, cleans up the remote temp file, and returns parsed result.
     */
    suspend fun installApk(
        apkFile: File,
        onProgress: (percent: Int, statusText: String) -> Unit,
        onLog: (String) -> Unit
    ): PmInstallParser.InstallResult = withContext(Dispatchers.IO) {
        if (!isConnected()) {
            return@withContext PmInstallParser.InstallResult.Failure(
                errorCode = "NOT_CONNECTED",
                friendlyMessage = "Connect to your watch on the Connect tab first.",
                rawOutput = "Not connected to watch."
            )
        }

        val remotePath = "/data/local/tmp/watchbeam_${System.currentTimeMillis()}.apk"
        val totalBytes = apkFile.length()

        try {
            onLog("Opening ADB sync: channel...")
            onProgress(2, "Uploading APK to watch...")

            val syncResult = pushFileInternal(apkFile, remotePath) { sent, total ->
                val pct = if (total > 0) ((sent * 80L) / total).toInt().coerceIn(2, 80) else 50
                onProgress(pct, "Uploading ${formatKb(sent)} / ${formatKb(total)}...")
            }

            when (syncResult) {
                is AdbSyncProtocol.SyncResult.Fail -> {
                    onLog("Sync upload failed: ${syncResult.message}")
                    return@withContext PmInstallParser.InstallResult.Failure(
                        errorCode = "SYNC_FAILED",
                        friendlyMessage = "Failed transferring APK to watch: ${syncResult.message}",
                        rawOutput = syncResult.message
                    )
                }
                AdbSyncProtocol.SyncResult.Ok -> {
                    onLog("Upload complete (${formatKb(totalBytes)}) -> $remotePath")
                }
            }

            onProgress(85, "Installing on watch (pm install)...")
            onLog("$ pm install -r \"$remotePath\"")
            val pmOutput = runShellInternal("pm install -r \"$remotePath\"")
            onLog(pmOutput.ifBlank { "(empty pm output)" })

            onProgress(100, "Finished")
            PmInstallParser.parseInstallOutput(pmOutput)
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            onLog("Error: $msg")
            PmInstallParser.InstallResult.Failure(
                errorCode = "EXCEPTION",
                friendlyMessage = "Install interrupted: $msg",
                rawOutput = msg
            )
        } finally {
            runCatching {
                runShellInternal("rm -f \"$remotePath\" && echo cleaned")
                onLog("Cleaned up temporary file on watch.")
            }
        }
    }

    /**
     * Installs a multi-APK split bundle (`.apks` / `.xapk`) via an atomic Android PackageInstaller
     * session (`pm install-create -r` -> `sync: SEND` + `pm install-write` for each split -> `pm install-commit`).
     */
    suspend fun installSplitBundle(
        splitApks: List<File>,
        onProgress: (percent: Int, statusText: String) -> Unit,
        onLog: (String) -> Unit
    ): PmInstallParser.InstallResult = withContext(Dispatchers.IO) {
        if (!isConnected()) {
            return@withContext PmInstallParser.InstallResult.Failure(
                errorCode = "NOT_CONNECTED",
                friendlyMessage = "Connect to your watch on the Connect tab first.",
                rawOutput = "Not connected to watch."
            )
        }

        val totalBytes = splitApks.sumOf { it.length() }.coerceAtLeast(1L)
        val ts = System.currentTimeMillis()
        val remotePaths = mutableListOf<String>()
        var sessionId: String? = null
        var committed = false

        try {
            onProgress(2, "Creating watch install session (${splitApks.size} splits)...")
            onLog("$ pm install-create -r -S $totalBytes")
            val createOut = runShellInternal("pm install-create -r -S $totalBytes")
            onLog(createOut.trim())

            sessionId = SplitApkExtractor.parseInstallSessionId(createOut)
            if (sessionId == null) {
                return@withContext PmInstallParser.InstallResult.Failure(
                    errorCode = "SESSION_CREATE_FAILED",
                    friendlyMessage = "Could not create install session on watch: ${createOut.trim()}",
                    rawOutput = createOut
                )
            }

            var uploadedSoFar = 0L
            for ((index, splitFile) in splitApks.withIndex()) {
                val remotePath = "/data/local/tmp/watchbeam_split_${ts}_$index.apk"
                remotePaths.add(remotePath)

                val fileLen = splitFile.length()
                onLog("Uploading split ${index + 1}/${splitApks.size}: ${splitFile.name} (${formatKb(fileLen)})")

                val pushRes = pushFileInternal(splitFile, remotePath) { sent, _ ->
                    val overall = uploadedSoFar + sent
                    val pct = ((overall * 75L) / totalBytes).toInt().coerceIn(5, 78)
                    onProgress(pct, "Uploading split ${index + 1}/${splitApks.size} (${formatKb(overall)} / ${formatKb(totalBytes)})...")
                }

                if (pushRes is AdbSyncProtocol.SyncResult.Fail) {
                    onLog("Split upload failed: ${pushRes.message}")
                    return@withContext PmInstallParser.InstallResult.Failure(
                        errorCode = "SYNC_FAILED",
                        friendlyMessage = "Failed transferring split ${splitFile.name}: ${pushRes.message}",
                        rawOutput = pushRes.message
                    )
                }
                uploadedSoFar += fileLen

                val splitName = "split_$index.apk"
                onProgress(
                    78 + ((index + 1) * 10 / splitApks.size),
                    "Staging split ${index + 1}/${splitApks.size} into session..."
                )
                onLog("$ pm install-write -S $fileLen $sessionId $splitName \"$remotePath\"")
                val writeOut = runShellInternal("pm install-write -S $fileLen $sessionId $splitName \"$remotePath\"")
                onLog(writeOut.trim())
                if (!writeOut.contains("Success", ignoreCase = true)) {
                    return@withContext PmInstallParser.parseInstallOutput(writeOut)
                }
            }

            onProgress(92, "Committing split APK bundle on watch...")
            onLog("$ pm install-commit $sessionId")
            val commitOut = runShellInternal("pm install-commit $sessionId")
            committed = true
            onLog(commitOut.ifBlank { "(empty commit output)" })
            onProgress(100, "Finished")
            PmInstallParser.parseInstallOutput(commitOut)
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            onLog("Split install error: $msg")
            PmInstallParser.InstallResult.Failure(
                errorCode = "EXCEPTION",
                friendlyMessage = "Split APK install interrupted: $msg",
                rawOutput = msg
            )
        } finally {
            if (sessionId != null && !committed) {
                runCatching { runShellInternal("pm install-abandon $sessionId") }
            }
            if (remotePaths.isNotEmpty()) {
                val joined = remotePaths.joinToString(" ") { "\"$it\"" }
                runCatching {
                    runShellInternal("rm -f $joined && echo cleaned")
                    onLog("Cleaned up ${remotePaths.size} temporary split files on watch.")
                }
            }
        }
    }

    /**
     * Wakes the watch display (`KEYCODE_WAKEUP` + 350ms settle pause), captures a native PNG
     * screenshot via `screencap -p`, and pulls it bit-exact over ADB `sync: RECV` into [destFile].
     */
    suspend fun captureScreenshot(destFile: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConnected()) throw IOException("Connect to your watch first.")
            val remotePath = "/data/local/tmp/watchbeam_shot_${System.currentTimeMillis()}.png"
            try {
                runCatching { runShellInternal("input keyevent KEYCODE_WAKEUP") }
                delay(350L)
                runShellInternal("screencap -p \"$remotePath\" && echo shot_ok")
                val pullRes = pullFileInternal(remotePath, destFile) {}
                when (pullRes) {
                    is AdbSyncProtocol.PullResult.Fail ->
                        throw IOException("Watch screenshot transfer failed: ${pullRes.message}")
                    is AdbSyncProtocol.PullResult.Ok -> {
                        if (!destFile.exists() || destFile.length() < 16) {
                            throw IOException("Captured screenshot was empty.")
                        }
                        val header = ByteArray(4)
                        FileInputStream(destFile).use { it.read(header) }
                        val isPng = header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
                            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
                        if (!isPng) {
                            throw IOException("Captured file is not a valid PNG image.")
                        }
                        destFile
                    }
                }
            } finally {
                runCatching { runShellInternal("rm -f \"$remotePath\" && echo cleaned") }
            }
        }
    }

    /**
     * Pulls an arbitrary file (such as an installed watch app's `base.apk`) from the watch
     * into [destFile] using ADB `sync: RECV`.
     */
    suspend fun pullRemoteFile(
        remotePath: String,
        destFile: File,
        onProgress: (receivedBytes: Long) -> Unit = {}
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConnected()) throw IOException("Connect to your watch first.")
            when (val res = pullFileInternal(remotePath, destFile, onProgress)) {
                is AdbSyncProtocol.PullResult.Ok -> res.bytesReceived
                is AdbSyncProtocol.PullResult.Fail ->
                    throw IOException("Could not pull $remotePath: ${res.message}")
            }
        }
    }

    /**
     * Pushes any file from the phone straight to `/sdcard/Download/<sanitizedName>` on the watch
     * over Wi-Fi via ADB `sync: SEND`.
     */
    suspend fun pushFileToWatchDownloads(
        localFile: File,
        displayFileName: String,
        onProgress: (sentBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isConnected()) throw IOException("Connect to your watch first.")
            val safeName = displayFileName
                .substringAfterLast('/')
                .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
                .trim()
                .ifBlank { "watchbeam_file_${System.currentTimeMillis()}" }
            val remotePath = "/sdcard/Download/$safeName"
            when (val res = pushFileInternal(localFile, remotePath, onProgress)) {
                AdbSyncProtocol.SyncResult.Ok -> remotePath
                is AdbSyncProtocol.SyncResult.Fail ->
                    throw IOException("Failed pushing file to watch: ${res.message}")
            }
        }
    }

    suspend fun listThirdPartyPackages(): Result<List<WatchPackageInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val primary = runShellInternal("pm list packages -3 -f")
            val parsedPrimary = WatchShellParsers.parsePackageList(primary)
            if (parsedPrimary.isNotEmpty()) return@runCatching parsedPrimary

            val fallbackCmd = runShellInternal("cmd package list packages -3 -f")
            val parsedCmd = WatchShellParsers.parsePackageList(fallbackCmd)
            if (parsedCmd.isNotEmpty()) return@runCatching parsedCmd

            val simple = runShellInternal("pm list packages -3")
            val parsedSimple = WatchShellParsers.parsePackageList(simple)
            if (parsedSimple.isNotEmpty()) return@runCatching parsedSimple

            val diag = primary.trim().ifEmpty { fallbackCmd.trim() }.ifEmpty { simple.trim() }
            if (diag.isNotEmpty() && !diag.startsWith("package:")) {
                throw IOException("Watch returned: ${diag.take(180)}")
            }
            emptyList()
        }
    }

    suspend fun uninstallPackage(packageName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(packageName.matches(Regex("^[a-zA-Z0-9._]+$"))) { "Invalid package name." }
            runShellInternal("pm uninstall $packageName").trim()
        }
    }

    suspend fun activateWatchFace(packageName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(packageName.matches(Regex("^[a-zA-Z0-9._]+$"))) { "Invalid package name." }
            runShellInternal(
                "am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE " +
                    "--es operation set-watchface --es watchFaceId $packageName"
            ).trim()
        }
    }

    private fun pushFileInternal(
        localFile: File,
        remotePath: String,
        onProgress: (sent: Long, total: Long) -> Unit
    ): AdbSyncProtocol.SyncResult {
        return connectionManager.openStream("sync:").use { stream ->
            FileInputStream(localFile).use { fis ->
                AdbSyncProtocol.pushStream(
                    source = fis,
                    totalBytes = localFile.length(),
                    remotePath = remotePath,
                    syncOut = stream.openOutputStream(),
                    syncIn = stream.openInputStream(),
                    onProgress = onProgress
                )
            }
        }
    }

    private fun pullFileInternal(
        remotePath: String,
        destFile: File,
        onProgress: (receivedBytes: Long) -> Unit
    ): AdbSyncProtocol.PullResult {
        return connectionManager.openStream("sync:").use { stream ->
            FileOutputStream(destFile).use { fos ->
                AdbSyncProtocol.pullStream(
                    remotePath = remotePath,
                    destination = fos,
                    syncOut = stream.openOutputStream(),
                    syncIn = stream.openInputStream(),
                    onProgress = onProgress
                )
            }
        }
    }

    private fun fetchDeviceInfoInternal(): WatchDeviceInfo {
        val raw = runShellInternal(
            "echo MODEL=\$(getprop ro.product.model);" +
                "echo MFG=\$(getprop ro.product.manufacturer);" +
                "echo REL=\$(getprop ro.build.version.release);" +
                "echo SDK=\$(getprop ro.build.version.sdk);" +
                "dumpsys battery | grep -m 1 level;" +
                "echo DF_START; df -k /data | tail -n 1"
        )
        var model = ""
        var mfg = ""
        var rel = ""
        var sdk = ""
        var battery: Int? = null
        val dfLines = StringBuilder()
        var inDf = false
        raw.lineSequence().forEach { line ->
            val t = line.trim()
            if (inDf) {
                dfLines.appendLine(t)
                return@forEach
            }
            when {
                t == "DF_START" -> inDf = true
                t.startsWith("MODEL=") -> model = t.removePrefix("MODEL=").trim()
                t.startsWith("MFG=") -> mfg = t.removePrefix("MFG=").trim()
                t.startsWith("REL=") -> rel = t.removePrefix("REL=").trim()
                t.startsWith("SDK=") -> sdk = t.removePrefix("SDK=").trim()
                t.startsWith("level:", ignoreCase = true) -> {
                    battery = t.substringAfter(':').trim().toIntOrNull()
                }
            }
        }
        val (freeMb, totalMb) = WatchShellParsers.parseDfKilobytes(dfLines.toString())
        return WatchDeviceInfo(model, mfg, rel, sdk, battery, freeMb, totalMb)
    }

    private fun runShellInternal(command: String): String {
        if (!isConnected()) throw IOException("Not connected to watch.")
        return connectionManager.openStream("shell:$command").use { stream ->
            readStreamToString(stream)
        }
    }

    private fun readStreamToString(stream: AdbStream): String {
        return AdbStreamReader.readAllText(stream)
    }

    private fun formatKb(bytes: Long): String {
        return if (bytes >= 1024 * 1024) {
            String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        } else {
            "${(bytes / 1024L).coerceAtLeast(1)} KB"
        }
    }
}
