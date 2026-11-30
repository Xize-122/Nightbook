package com.nazuna.nightbook.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot

internal val BgObsidian = Color(0xFF0B0D14)
internal val SurfaceNight = Color(0xFF141826)
internal val SurfaceElevated = Color(0xFF1C2236)
internal val BorderHairline = Color(0xFF2A314D)
internal val NazunaViolet = Color(0xFFB78BFF)
internal val NazunaVioletDim = Color(0xFF3A2D5C)
internal val NeonRose = Color(0xFFFF6B9D)
internal val BeerGold = Color(0xFFF5B959)
internal val MintStatus = Color(0xFF4ADE80)
internal val DangerCrimson = Color(0xFFF87171)
internal val TextPrimary = Color(0xFFF3F4FA)
internal val TextSecondary = Color(0xFFA7B0CC)
internal val TextMuted = Color(0xFF6E7899)

object NightInk {
    val midnight = BgObsidian
    val card = SurfaceNight
    val rose = NeonRose
    val work = NazunaViolet
    val life = NeonRose
    val text = TextPrimary
    val muted = TextSecondary
    val warning = DangerCrimson
    val healthy = MintStatus
}

private val NightColors = darkColorScheme(
    primary = NazunaViolet, onPrimary = BgObsidian,
    primaryContainer = NazunaVioletDim, onPrimaryContainer = TextPrimary,
    secondary = NeonRose, onSecondary = BgObsidian,
    secondaryContainer = SurfaceElevated, onSecondaryContainer = NeonRose,
    tertiary = BeerGold, onTertiary = BgObsidian,
    background = BgObsidian, onBackground = TextPrimary,
    surface = SurfaceNight, onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated, onSurfaceVariant = TextSecondary,
    surfaceTint = NazunaViolet,
    inverseSurface = TextPrimary, inverseOnSurface = BgObsidian, inversePrimary = NazunaVioletDim,
    outline = TextMuted, outlineVariant = BorderHairline,
    error = DangerCrimson, onError = BgObsidian,
    scrim = BgObsidian,
)

@Composable
fun NightbookTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NightColors,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(16.dp),
            extraLarge = RoundedCornerShape(20.dp),
        ),
        content = content,
    )
}

@Composable
internal fun NightCard(
    modifier: Modifier = Modifier,
    color: Color = SurfaceNight,
    borderColor: Color = BorderHairline,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        color = color,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
internal fun NightSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = TextSecondary,
                style = MaterialTheme.typography.bodySmall)
        }
        trailing?.invoke()
    }
}

@Composable
internal fun NightBadge(label: String, modifier: Modifier = Modifier, accent: Color = NazunaViolet) {
    Surface(modifier, shape = RoundedCornerShape(50), color = accent.copy(alpha = 0.13f),
        contentColor = accent) {
        Text(label, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun NightTabs(
    labels: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit,
    accent: Color = NazunaViolet,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(modifier = Modifier.fillMaxWidth(), shape = shape, color = SurfaceNight,
        border = BorderStroke(1.dp, BorderHairline)) {
        Row(Modifier.selectableGroup().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                        .background(if (active) accent.copy(alpha = 0.14f) else Color.Transparent)
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelected(index) })
                        .padding(horizontal = 4.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (active) accent else TextSecondary,
                        style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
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
