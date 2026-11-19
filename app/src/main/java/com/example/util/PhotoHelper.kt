package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PhotoHelper {

    fun createTempPictureUri(context: Context): Pair<Uri, File> {
        val storageDir = File(context.filesDir, "ticket_photos").apply { mkdirs() }
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(storageDir, "IMG_${timeStamp}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Pair(uri, file)
    }

    fun saveUriToFile(context: Context, sourceUri: Uri): String? {
        return try {
            val storageDir = File(context.filesDir, "ticket_photos").apply { mkdirs() }
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val uniqueSuffix = java.util.UUID.randomUUID().toString().take(6)
            val targetFile = File(storageDir, "PHOTO_${timeStamp}_${uniqueSuffix}.jpg")

            var bytesCopied = 0L
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    bytesCopied = input.copyTo(output)
                }
            } ?: return null

            if (bytesCopied <= 0L || !targetFile.exists()) {
                targetFile.delete()
                return null
            }

            // Compress or optimize bitmap slightly to preserve space
            val bitmap = BitmapFactory.decodeFile(targetFile.absolutePath)
            if (bitmap != null) {
                val maxDim = 1280
                val ratio = Math.min(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
                if (ratio < 1.0f) {
                    val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
                    val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
                    FileOutputStream(targetFile).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    }
                    if (scaled != bitmap) scaled.recycle()
                }
                bitmap.recycle()
            }
            targetFile.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
