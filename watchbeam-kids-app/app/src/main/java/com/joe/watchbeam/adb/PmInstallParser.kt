package com.joe.watchbeam.adb

/**
 * Parses `pm install` and `pm uninstall` shell outputs into structured results with
 * user-friendly explanations for common Wear OS / Galaxy Watch8 install errors.
 */
object PmInstallParser {

    sealed class InstallResult {
        data class Success(val rawOutput: String) : InstallResult()
        data class Failure(
            val errorCode: String,
            val friendlyMessage: String,
            val rawOutput: String,
            val canUninstallAndRetry: Boolean = false
        ) : InstallResult()
    }

    private val failureRegex = Regex("""Failure\s*\[([^\]\r\n]+)]""")

    fun parseInstallOutput(output: String): InstallResult {
        val trimmed = output.trim()
        if (trimmed.lines().any { it.trim().equals("Success", ignoreCase = true) }) {
            return InstallResult.Success(trimmed)
        }
        val match = failureRegex.find(trimmed)
        val rawCode = match?.groupValues?.getOrNull(1)?.trim() ?: "UNKNOWN_ERROR"
        val codeKey = rawCode.substringBefore(':').trim()
        return InstallResult.Failure(
            errorCode = rawCode,
            friendlyMessage = explainError(codeKey, rawCode, trimmed),
            rawOutput = trimmed.ifEmpty { "(no output from watch package manager)" },
            canUninstallAndRetry = isUninstallRetryable(codeKey)
        )
    }

    fun isUninstallRetryable(codeKey: String): Boolean {
        return codeKey.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE") ||
            codeKey.contains("INSTALL_FAILED_VERSION_DOWNGRADE") ||
            codeKey.contains("INSTALL_FAILED_CONFLICTING_PROVIDER") ||
            codeKey.contains("INSTALL_FAILED_DUPLICATE_PERMISSION")
    }

    fun parseHostPort(input: String, fallbackPort: Int? = null): Pair<String, Int?> {
        val cleaned = input.trim()
        if (cleaned.isEmpty()) return "" to fallbackPort
        val lastColon = cleaned.lastIndexOf(':')
        if (lastColon > 0 && cleaned.indexOf(':') == lastColon) {
            val host = cleaned.substring(0, lastColon).trim()
            val port = cleaned.substring(lastColon + 1).trim().toIntOrNull()
            if (port != null && port in 1..65535) {
                return host to port
            }
        }
        return cleaned to fallbackPort
    }

    private fun explainError(codeKey: String, rawCode: String, rawOutput: String): String {
        return when {
            codeKey.contains("INSTALL_FAILED_OLDER_SDK") ->
                "This APK requires a newer Wear OS version than your watch is running."
            codeKey.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE") ->
                "An app with the same package ID is already installed with a different signature. Tap 'Uninstall Old & Reinstall' below to replace it cleanly."
            codeKey.contains("INSTALL_FAILED_VERSION_DOWNGRADE") ->
                "A newer version of this app is already installed on your watch. Tap 'Uninstall Old & Reinstall' below to replace it."
            codeKey.contains("INSTALL_FAILED_CONFLICTING_PROVIDER") ||
                codeKey.contains("INSTALL_FAILED_DUPLICATE_PERMISSION") ->
                "A conflicting version of this app is already installed. Tap 'Uninstall Old & Reinstall' below to replace it."
            codeKey.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE") ->
                "Your watch doesn't have enough free storage space to install this APK."
            codeKey.contains("INSTALL_PARSE_FAILED_NO_CERTIFICATES") ->
                "This APK is unsigned. Only signed APKs can be installed on Wear OS."
            codeKey.contains("INSTALL_PARSE_FAILED_NOT_APK") ->
                "The selected file is not a valid Android APK (it may be corrupted or truncated)."
            codeKey.contains("INSTALL_FAILED_NO_MATCHING_ABIS") ->
                "This APK contains native libraries built for a different CPU architecture than your watch."
            codeKey.contains("INSTALL_FAILED_USER_RESTRICTED") ->
                "Installation was blocked by watch security settings. Make sure ADB debugging is enabled."
            codeKey.contains("INSTALL_FAILED_REJECTED_BY_BUILDTYPE") ->
                "Samsung's watch firmware blocked this OEM-exclusive package."
            rawOutput.isBlank() ->
                "No response from the watch package manager. Check your Wi-Fi connection and try again."
            else ->
                "Install failed ($rawCode)."
        }
    }
}
