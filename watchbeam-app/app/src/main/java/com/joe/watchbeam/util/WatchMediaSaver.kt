package com.joe.watchbeam.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Saves watch screenshots to `Pictures/WatchBeam` and APK backups to `Downloads/WatchBeam`
 * using scoped MediaStore APIs (zero storage permissions needed on Android 10–15).
 */
object WatchMediaSaver {

    fun saveScreenshotToGallery(context: Context, pngFile: File, fileName: String): Result<String> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/WatchBeam")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Could not create Gallery entry.")
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(pngFile).use { input -> input.copyTo(out) }
            } ?: throw IOException("Could not open Gallery output stream.")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Pictures/WatchBeam/$fileName"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "WatchBeam")
            dir.mkdirs()
            val out = File(dir, fileName)
            FileInputStream(pngFile).use { input -> FileOutputStream(out).use { input.copyTo(it) } }
            out.absolutePath
        }
    }

    fun saveBackupApkToDownloads(context: Context, apkFile: File, fileName: String): Result<String> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/WatchBeam")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Could not create Downloads entry.")
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(apkFile).use { input -> input.copyTo(out) }
            } ?: throw IOException("Could not open Downloads output stream.")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/WatchBeam/$fileName"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "WatchBeam")
            dir.mkdirs()
            val out = File(dir, fileName)
            FileInputStream(apkFile).use { input -> FileOutputStream(out).use { input.copyTo(it) } }
            out.absolutePath
        }
    }
}
