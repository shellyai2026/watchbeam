package com.joe.watchbeam.ui

import android.content.Intent
import android.net.Uri
import android.os.Build

/**
 * Extracts one or more shared/viewed APK or split-bundle [Uri]s from incoming
 * `ACTION_VIEW`, `ACTION_SEND`, or `ACTION_SEND_MULTIPLE` Android intents.
 */
object IncomingApkIntentParser {

    fun extractUri(intent: Intent?): Uri? = extractUris(intent).firstOrNull()

    fun extractUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_VIEW -> {
                val u = intent.data ?: clipUris(intent).firstOrNull()
                if (u != null) listOf(u) else emptyList()
            }
            Intent.ACTION_SEND -> {
                val u = getStreamUri(intent) ?: intent.data ?: clipUris(intent).firstOrNull()
                if (u != null) listOf(u) else emptyList()
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = getMultipleStreamUris(intent)
                list.ifEmpty { clipUris(intent) }
            }
            else -> emptyList()
        }
    }

    private fun getStreamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }

    private fun getMultipleStreamUris(intent: Intent): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
    }

    private fun clipUris(intent: Intent): List<Uri> {
        val clip = intent.clipData ?: return emptyList()
        return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it)?.uri }
    }
}
