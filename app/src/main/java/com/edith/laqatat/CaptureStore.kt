package com.edith.laqatat

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Photos live in the app's private internal storage: other apps cannot read that
 * folder, and nothing here is ever uploaded anywhere.
 */
object CaptureStore {

    private const val TAG = "LaqatatStore"

    fun dir(context: Context): File {
        val d = File(context.filesDir, "captures")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun save(context: Context, bitmap: Bitmap): File? {
        return try {
            val name = "LAQ_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".jpg"
            val file = File(dir(context), name)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            file
        } catch (t: Throwable) {
            Log.e(TAG, "save failed", t)
            null
        }
    }

    fun list(context: Context): List<File> {
        val files = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".jpg") } ?: return emptyList()
        return files.sortedByDescending { it.lastModified() }
    }

    fun delete(file: File): Boolean = try {
        file.delete()
    } catch (t: Throwable) {
        false
    }
}
