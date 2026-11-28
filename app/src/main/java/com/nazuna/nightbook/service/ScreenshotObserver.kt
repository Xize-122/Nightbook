package com.nazuna.nightbook.service

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Watches the public image collection for a just-created screenshot. It is intentionally
 * silent when the app has no photo access; the observer never requests permissions itself.
 *
 * A 5-second age check plus a per-Uri in-memory marker handles the several change callbacks
 * MediaStore can emit for one insertion.
 */
class ScreenshotObserver(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onScreenshot: (Uri) -> Unit,
) : ContentObserver(Handler(Looper.getMainLooper())) {
    private val recentUris = LinkedHashMap<String, Long>()
    private var registered = false

    fun register() {
        if (registered) return
        runCatching {
            context.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                this,
            )
            registered = true
        }
    }

    fun unregister() {
        if (!registered) return
        registered = false
        runCatching { context.contentResolver.unregisterContentObserver(this) }
    }

    override fun onChange(selfChange: Boolean, uri: Uri?) {
        super.onChange(selfChange, uri)
        if (!hasImageReadPermission()) return
        scope.launch {
            val screenshot = runCatching { findRecentScreenshot() }.getOrNull() ?: return@launch
            if (!markAndCheck(screenshot)) return@launch
            onScreenshot(screenshot)
        }
    }

    private fun findRecentScreenshot(): Uri? {
        val now = System.currentTimeMillis()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.DATA
        }
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_TAKEN,
            pathColumn,
        )
        val selection = "${MediaStore.Images.Media.DATE_ADDED} >= ?"
        val selectionArgs = arrayOf(((now / 1_000L) - 15L).toString())
        val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"

        context.contentResolver.query(
            collection,
            projection,
            selection,
            selectionArgs,
            sort,
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(MediaStore.Images.Media._ID)
            val nameIndex = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
            val addedIndex = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
            val takenIndex = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
            val pathIndex = cursor.getColumnIndex(pathColumn)
            if (idIndex < 0) return null

            while (cursor.moveToNext()) {
                val name = if (nameIndex >= 0) cursor.getString(nameIndex).orEmpty() else ""
                val path = if (pathIndex >= 0) cursor.getString(pathIndex).orEmpty() else ""
                if (!looksLikeScreenshot(name, path)) continue
                val addedMillis = if (addedIndex >= 0) cursor.getLong(addedIndex) * 1_000L else 0L
                val takenMillis = if (takenIndex >= 0) cursor.getLong(takenIndex) else 0L
                val created = maxOf(addedMillis, takenMillis)
                if (created <= 0L) continue
                val age = now - created
                if (age < 0L || age > MAX_AGE_MILLIS) continue
                val id = cursor.getLong(idIndex)
                if (id <= 0L) continue
                return ContentUris.withAppendedId(collection, id)
            }
        }
        return null
    }

    private fun looksLikeScreenshot(name: String, path: String): Boolean {
        val haystack = "$name\n$path".lowercase(Locale.ROOT)
        return haystack.contains("screenshot") || haystack.contains("截屏")
    }

    private fun markAndCheck(uri: Uri): Boolean = synchronized(recentUris) {
        val now = System.currentTimeMillis()
        recentUris.entries.removeAll { now - it.value > DEDUPE_RETENTION_MILLIS }
        val key = uri.toString()
        if (recentUris.containsKey(key)) return false
        recentUris[key] = now
        true
    }

    private fun hasImageReadPermission(): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_IMAGES,
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                ) == PackageManager.PERMISSION_GRANTED
        }

        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_IMAGES,
            ) == PackageManager.PERMISSION_GRANTED
        }

        else -> {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private companion object {
        const val MAX_AGE_MILLIS = 5_000L
        const val DEDUPE_RETENTION_MILLIS = 60_000L
    }
}
