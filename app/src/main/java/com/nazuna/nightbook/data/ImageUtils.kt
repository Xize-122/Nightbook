package com.nazuna.nightbook.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale

/**
 * Native image normalization for multimodal input.
 *
 * The picked URI is copied to the app cache exactly once, immediately while the picker/MediaStore
 * grant is fresh, then decoded from that local file. This avoids provider-specific double-open,
 * permission and cloud-photo failures. ImageDecoder handles HEIF/HEIC/AVIF and EXIF rotation.
 */
object ImageUtils {
    const val MAX_EDGE = 1_280
    const val JPEG_QUALITY = 80
    private const val MAX_INPUT_BYTES = 96L * 1024L * 1024L
    private const val CACHE_DIR = "nightbook-images"
    private const val CACHE_MAX_AGE_MILLIS = 24L * 60L * 60L * 1000L

    /** Copies a selected URI into app-private cache; safe to call from IO. */
    fun cacheImage(context: Context, uri: Uri): File? {
        val app = context.applicationContext
        val resolver = app.contentResolver
        val dir = File(app.cacheDir, CACHE_DIR).apply { mkdirs() }
        pruneCache(dir)
        val extension = when (resolver.getType(uri)?.lowercase(Locale.ROOT)) {
            "image/png" -> ".png"
            "image/jpeg", "image/jpg" -> ".jpg"
            "image/webp" -> ".webp"
            "image/gif" -> ".gif"
            "image/heic", "image/heif" -> ".heic"
            "image/avif" -> ".avif"
            else -> ".img"
        }
        val output = runCatching { File.createTempFile("picked-", extension, dir) }.getOrNull()
            ?: return null
        return try {
            val copied = try {
                resolver.openInputStream(uri)?.use { copyToFile(it, output) } ?: false
            } catch (_: Exception) {
                false
            } || try {
                resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    FileInputStream(pfd.fileDescriptor).use { copyToFile(it, output) }
                } ?: false
            } catch (_: Exception) {
                false
            } || try {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.createInputStream().use { copyToFile(it, output) }
                } ?: false
            } catch (_: Exception) {
                false
            }

            if (!copied || output.length() <= 0L) {
                output.delete()
                null
            } else {
                output
            }
        } catch (_: Exception) {
            output.delete()
            null
        }
    }

    private fun copyToFile(source: InputStream, output: File): Boolean {
        FileOutputStream(output).use { target ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = source.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_INPUT_BYTES) return false
                target.write(buffer, 0, read)
            }
        }
        return true
    }

    /** Copies once, normalizes, and deletes the temporary file. */
    fun toDataUrl(context: Context, uri: Uri, crop: ClosedFloatingPointRange<Float> = 0f..1f): String? {
        val file = cacheImage(context, uri) ?: return null
        return try {
            toDataUrl(file, crop)
        } finally {
            file.delete()
        }
    }

    /** Normalizes an already-cached image file. */
    fun toDataUrl(file: File, crop: ClosedFloatingPointRange<Float> = 0f..1f): String? {
        if (!file.isFile || file.length() <= 0L) return null
        val original = decode(file, crop) ?: return null
        val cropped = if (crop.start > 0f || crop.endInclusive < 1f) {
            val top = (original.height * crop.start).toInt().coerceIn(0, original.height - 1)
            val end = (original.height * crop.endInclusive).toInt().coerceIn(top + 1, original.height)
            Bitmap.createBitmap(original, 0, top, original.width, end - top)
        } else original
        val target = scaled(cropped)
        return try {
            val bytes = ByteArrayOutputStream()
            if (!target.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, bytes)) {
                null
            } else {
                "data:image/jpeg;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
            }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } finally {
            if (target !== cropped) target.recycle()
            if (cropped !== original) cropped.recycle()
            original.recycle()
        }
    }

    private fun decode(file: File, crop: ClosedFloatingPointRange<Float>): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.setTargetSampleSize(sampleSize(info.size.width, info.size.height, crop))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
            if (decoded != null) return decoded
        }
        return decodeWithBitmapFactory(file, crop)
    }

    private fun decodeWithBitmapFactory(file: File, crop: ClosedFloatingPointRange<Float>): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, crop)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.path, options)
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun sampleSize(width: Int, height: Int, crop: ClosedFloatingPointRange<Float>): Int {
        var sample = 1
        val longEdge = maxOf(width, (height * (crop.endInclusive - crop.start)).toInt(), height / 8)
        while (longEdge / sample > MAX_EDGE * 2) sample *= 2
        return sample
    }

    private fun scaled(source: Bitmap): Bitmap {
        val longEdge = maxOf(source.width, source.height)
        if (longEdge <= MAX_EDGE) return source
        val scale = MAX_EDGE.toFloat() / longEdge
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private fun pruneCache(dir: File) {
        val cutoff = System.currentTimeMillis() - CACHE_MAX_AGE_MILLIS
        runCatching {
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) file.delete()
            }
        }
    }
}
