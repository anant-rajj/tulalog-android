package com.hisaabkitaab.ledger.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Stores customer profile pictures / logos strictly inside app-private storage
 * (filesDir/customer_photos/<id>.jpg) so photos remain 100% offline, never lose
 * URI read permissions after reboot, and are cleanly removed on customer deletion.
 */
object CustomerPhotoHelper {
    private const val DIR_NAME = "customer_photos"
    private const val MAX_DIM_PX = 512

    private fun photoDir(context: Context): File {
        return File(context.filesDir, DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    private fun sanitizeId(customerId: String): String {
        return customerId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
    }

    fun getPhotoFile(context: Context, customerId: String): File? {
        val f = File(photoDir(context), "${sanitizeId(customerId)}.jpg")
        return if (f.exists() && f.length() > 0L) f else null
    }

    fun loadBitmap(context: Context, customerId: String): Bitmap? {
        val file = getPhotoFile(context, customerId) ?: return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    fun savePhotoFromUri(context: Context, customerId: String, uri: Uri): Boolean {
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > MAX_DIM_PX * 2 ||
                bounds.outHeight / sampleSize > MAX_DIM_PX * 2
            ) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return false

            val maxSide = maxOf(decoded.width, decoded.height)
            val scaled = if (maxSide > MAX_DIM_PX) {
                val ratio = MAX_DIM_PX.toFloat() / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * ratio).toInt().coerceAtLeast(1),
                    (decoded.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }

            val dir = photoDir(context)
            val safeId = sanitizeId(customerId)
            val tmpFile = File(dir, "$safeId.jpg.tmp")
            val finalFile = File(dir, "$safeId.jpg")
            FileOutputStream(tmpFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                out.flush()
            }
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()

            if (finalFile.exists()) finalFile.delete()
            tmpFile.renameTo(finalFile)
        } catch (_: Exception) {
            false
        }
    }

    fun deletePhoto(context: Context, customerId: String) {
        val safeId = sanitizeId(customerId)
        val dir = photoDir(context)
        File(dir, "$safeId.jpg").delete()
        File(dir, "$safeId.jpg.tmp").delete()
    }
}
