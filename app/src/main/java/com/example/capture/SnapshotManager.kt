package com.example.capture

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves live studio snapshots directly into Pictures/Capture Studio via MediaStore
 * (zero broad storage permissions required on Android 10+).
 */
object SnapshotManager {
    data class SaveResult(
        val success: Boolean,
        val displayName: String? = null,
        val error: String? = null
    )

    fun saveBitmap(context: Context, bitmap: Bitmap): SaveResult {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "CaptureStudio_$stamp.jpg"

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Capture Studio")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return SaveResult(false, error = "MediaStore insert failed")

                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                } ?: return SaveResult(false, error = "Unable to open output stream")

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                SaveResult(true, displayName = fileName)
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
                val outDir = File(dir, "Capture Studio").apply { mkdirs() }
                val outFile = File(outDir, fileName)
                FileOutputStream(outFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                }
                SaveResult(true, displayName = fileName)
            }
        } catch (t: Throwable) {
            SaveResult(false, error = t.message ?: "Failed to save snapshot")
        }
    }
}
