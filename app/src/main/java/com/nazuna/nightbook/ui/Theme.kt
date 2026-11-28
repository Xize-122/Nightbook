package com.nazuna.nightbook.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot

/** Fixed "all-night neon" palette. No dynamic colour: the app always stays in the night. */
object NightInk {
    val midnight = Color(0xFF0D0A1A)
    val card = Color(0xBF1B1530) // 75% alpha so the city lights can bleed through.
    val rose = Color(0xFFFF2E93)
    val work = Color(0xFF00E5FF)
    val life = Color(0xFF9D4EDD)
    val text = Color(0xFFF2EEFF)
    val muted = Color(0xFF9E95B8)
    val warning = Color(0xFFFF3B5C)
    val healthy = Color(0xFF39E7A4)
}

private val NightColors = darkColorScheme(
    primary = NightInk.rose,
    onPrimary = NightInk.midnight,
    primaryContainer = NightInk.rose.copy(alpha = 0.16f),
    onPrimaryContainer = NightInk.text,
    secondary = NightInk.work,
    onSecondary = NightInk.midnight,
    secondaryContainer = NightInk.work.copy(alpha = 0.14f),
    onSecondaryContainer = NightInk.work,
    tertiary = NightInk.life,
    onTertiary = NightInk.midnight,
    tertiaryContainer = NightInk.life.copy(alpha = 0.18f),
    onTertiaryContainer = NightInk.text,
    background = NightInk.midnight,
    onBackground = NightInk.text,
    surface = NightInk.midnight,
    onSurface = NightInk.text,
    surfaceVariant = NightInk.card,
    onSurfaceVariant = NightInk.muted,
    surfaceTint = NightInk.rose,
    inverseSurface = NightInk.text,
    inverseOnSurface = NightInk.midnight,
    inversePrimary = NightInk.life,
    outline = NightInk.muted,
    outlineVariant = NightInk.life.copy(alpha = 0.35f),
    error = NightInk.warning,
    onError = NightInk.midnight,
    scrim = NightInk.midnight,
)

@Composable
fun NightbookTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NightColors,
        content = content,
    )
}

/** Shared frosted card used by all three screens. */
@Composable
internal fun NightbookCard(
    modifier: Modifier = Modifier,
    color: Color = NightInk.card,
    borderColor: Color = Color.White.copy(alpha = 0.07f),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Surface(
        color = color,
        shape = shape,
        modifier = modifier.border(1.dp, borderColor, shape),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/**
 * A local gallery replacement when present, otherwise the bundled vector. The [revision]
 * argument is intentionally part of the cache key so a just-picked image renders immediately.
 */
@Composable
internal fun NightbookSlotImage(
    slot: ImageSlot,
    prefs: AppPrefs,
    contentDescription: String?,
    modifier: Modifier,
    contentScale: ContentScale,
    revision: Int = 0,
) {
    val context = LocalContext.current
    val customFile = remember(prefs, slot, revision) { prefs.imageFile(slot) }
    if (customFile == null) {
        Image(
            painter = painterResource(slot.fallbackRes),
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
        )
        return
    }

    val cacheStamp = remember(customFile, revision) {
        "${customFile.absolutePath}:${customFile.lastModified()}:${customFile.length()}:$revision"
    }
    val request = remember(context, customFile, cacheStamp) {
        ImageRequest.Builder(context)
            .data(customFile)
            .memoryCacheKey(cacheStamp)
            .diskCacheKey(cacheStamp)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        error = painterResource(slot.fallbackRes),
    )
}
