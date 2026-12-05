package com.nazuna.nightbook.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot

internal data class NightbookPalette(
    val isDark: Boolean,
    val bgCanvas: Color,
    val bgDeep: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val borderHairline: Color,
    val primary: Color,
    val primaryContainer: Color,
    val secondary: Color,
    val info: Color,
    val amber: Color,
    val success: Color,
    val danger: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val onAccent: Color,
)

private val LightMinimalPalette = NightbookPalette(
    isDark = false,
    bgCanvas = Color(0xFFF6F7FA),
    bgDeep = Color(0xFFEEF1F6),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF1F4F9),
    borderHairline = Color(0xFFE2E8F0),
    primary = Color(0xFF4F46E5),
    primaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFFE11D48),
    info = Color(0xFF0284C7),
    amber = Color(0xFFD97706),
    success = Color(0xFF059669),
    danger = Color(0xFFDC2626),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    onAccent = Color(0xFFFFFFFF),
)

private val DarkMinimalPalette = NightbookPalette(
    isDark = true,
    bgCanvas = Color(0xFF0F1219),
    bgDeep = Color(0xFF151923),
    surfaceCard = Color(0xFF191F2C),
    surfaceElevated = Color(0xFF222938),
    borderHairline = Color(0xFF2E374A),
    primary = Color(0xFF818CF8),
    primaryContainer = Color(0xFF262D52),
    secondary = Color(0xFFFB7185),
    info = Color(0xFF38BDF8),
    amber = Color(0xFFFBBF24),
    success = Color(0xFF34D399),
    danger = Color(0xFFF87171),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B),
    onAccent = Color(0xFF0F172A),
)

internal var activeNightbookPalette by mutableStateOf(LightMinimalPalette)
internal val LocalNightbookDarkTheme = compositionLocalOf { false }

// Reactive design tokens backed by the active Light/Dark palette
internal val BgObsidian: Color get() = activeNightbookPalette.bgCanvas
internal val BgNightDeep: Color get() = activeNightbookPalette.bgDeep
internal val SurfaceNight: Color get() = activeNightbookPalette.surfaceCard
internal val SurfaceElevated: Color get() = activeNightbookPalette.surfaceElevated
internal val BorderHairline: Color get() = activeNightbookPalette.borderHairline
internal val NazunaViolet: Color get() = activeNightbookPalette.primary
internal val NazunaVioletDim: Color get() = activeNightbookPalette.primaryContainer
internal val NeonRose: Color get() = activeNightbookPalette.secondary
internal val VendingCyan: Color get() = activeNightbookPalette.info
internal val BeerGold: Color get() = activeNightbookPalette.amber
internal val MintStatus: Color get() = activeNightbookPalette.success
internal val DangerCrimson: Color get() = activeNightbookPalette.danger
internal val TextPrimary: Color get() = activeNightbookPalette.textPrimary
internal val TextSecondary: Color get() = activeNightbookPalette.textSecondary
internal val TextMuted: Color get() = activeNightbookPalette.textMuted
internal val OnAccent: Color get() = activeNightbookPalette.onAccent

object NightInk {
    val midnight: Color get() = BgObsidian
    val card: Color get() = SurfaceNight
    val rose: Color get() = NeonRose
    val cyan: Color get() = VendingCyan
    val work: Color get() = NazunaViolet
    val life: Color get() = NeonRose
    val text: Color get() = TextPrimary
    val muted: Color get() = TextSecondary
    val warning: Color get() = DangerCrimson
    val healthy: Color get() = MintStatus
}

private val LightColors = lightColorScheme(
    primary = LightMinimalPalette.primary, onPrimary = Color.White,
    primaryContainer = LightMinimalPalette.primaryContainer, onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = LightMinimalPalette.info, onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE), onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = LightMinimalPalette.amber, onTertiary = Color.White,
    background = LightMinimalPalette.bgCanvas, onBackground = LightMinimalPalette.textPrimary,
    surface = LightMinimalPalette.surfaceCard, onSurface = LightMinimalPalette.textPrimary,
    surfaceVariant = LightMinimalPalette.surfaceElevated, onSurfaceVariant = LightMinimalPalette.textSecondary,
    surfaceTint = LightMinimalPalette.primary,
    inverseSurface = Color(0xFF0F172A), inverseOnSurface = Color(0xFFF8FAFC), inversePrimary = Color(0xFFA5B4FC),
    outline = LightMinimalPalette.textMuted, outlineVariant = LightMinimalPalette.borderHairline,
    error = LightMinimalPalette.danger, onError = Color.White,
    scrim = Color(0xFF0F172A),
)

private val DarkColors = darkColorScheme(
    primary = DarkMinimalPalette.primary, onPrimary = Color(0xFF0F172A),
    primaryContainer = DarkMinimalPalette.primaryContainer, onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = DarkMinimalPalette.info, onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1E293B), onSecondaryContainer = DarkMinimalPalette.info,
    tertiary = DarkMinimalPalette.amber, onTertiary = Color(0xFF0F172A),
    background = DarkMinimalPalette.bgCanvas, onBackground = DarkMinimalPalette.textPrimary,
    surface = DarkMinimalPalette.surfaceCard, onSurface = DarkMinimalPalette.textPrimary,
    surfaceVariant = DarkMinimalPalette.surfaceElevated, onSurfaceVariant = DarkMinimalPalette.textSecondary,
    surfaceTint = DarkMinimalPalette.primary,
    inverseSurface = DarkMinimalPalette.textPrimary, inverseOnSurface = DarkMinimalPalette.bgCanvas,
    inversePrimary = DarkMinimalPalette.primaryContainer,
    outline = DarkMinimalPalette.textMuted, outlineVariant = DarkMinimalPalette.borderHairline,
    error = DarkMinimalPalette.danger, onError = Color(0xFF0F172A),
    scrim = Color(0xFF000000),
)

@Composable
fun NightbookTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val target = if (darkTheme) DarkMinimalPalette else LightMinimalPalette
    if (activeNightbookPalette != target) {
        activeNightbookPalette = target
    }
    CompositionLocalProvider(LocalNightbookDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(10.dp),
                small = RoundedCornerShape(14.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(20.dp),
                extraLarge = RoundedCornerShape(24.dp),
            ),
            content = content,
        )
    }
}

/**
 * Clean minimalist ambient canvas layer. Adds a very subtle top wash while preserving
 * effortless readability in both Light and Dark themes.
 */
@Composable
internal fun MidnightSkyBackdrop(
    modifier: Modifier = Modifier,
    hasCustomWallpaper: Boolean = false,
) {
    val dark = LocalNightbookDarkTheme.current
    val canvasColor = BgObsidian
    val accentColor = NazunaViolet
    val infoColor = VendingCyan
    Canvas(modifier = modifier.fillMaxSize()) {
        if (hasCustomWallpaper) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (dark) {
                        listOf(
                            canvasColor.copy(alpha = 0.78f),
                            canvasColor.copy(alpha = 0.68f),
                            canvasColor.copy(alpha = 0.88f),
                        )
                    } else {
                        listOf(
                            canvasColor.copy(alpha = 0.86f),
                            canvasColor.copy(alpha = 0.78f),
                            canvasColor.copy(alpha = 0.90f),
                        )
                    },
                ),
            )
        } else {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (dark) 0.08f else 0.06f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.85f, size.height * 0.06f),
                    radius = size.width * 0.65f,
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.85f, size.height * 0.06f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        infoColor.copy(alpha = if (dark) 0.05f else 0.04f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.12f, size.height * 0.82f),
                    radius = size.width * 0.55f,
                ),
                radius = size.width * 0.55f,
                center = Offset(size.width * 0.12f, size.height * 0.82f),
            )
        }
    }
}

@Composable
internal fun NightCard(
    modifier: Modifier = Modifier,
    color: Color = SurfaceNight,
    borderColor: Color = BorderHairline,
    accentStrip: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = LocalNightbookDarkTheme.current
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = modifier,
        color = color,
        shape = shape,
        shadowElevation = if (dark) 0.dp else 1.5.dp,
        border = BorderStroke(1.dp, borderColor),
    ) {
        if (accentStrip != null) {
            Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .fillMaxHeight()
                        .background(accentStrip.copy(alpha = if (dark) 0.85f else 0.9f)),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(contentPadding),
                    content = content,
                )
            }
        } else {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
internal fun NightSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = NazunaViolet,
    kicker: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(if (!subtitle.isNullOrBlank() || !kicker.isNullOrBlank()) 22.dp else 16.dp)
                .clip(RoundedCornerShape(50))
                .background(accent),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!kicker.isNullOrBlank()) {
                Text(
                    text = kicker,
                    color = accent,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
            Text(
                text = title,
                color = TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun NightBadge(label: String, modifier: Modifier = Modifier, accent: Color = NazunaViolet) {
    val dark = LocalNightbookDarkTheme.current
    val shape = RoundedCornerShape(50)
    Surface(
        modifier = modifier.border(0.8.dp, accent.copy(alpha = if (dark) 0.36f else 0.24f), shape),
        shape = shape,
        color = accent.copy(alpha = if (dark) 0.16f else 0.10f),
        contentColor = accent,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun NightTabs(
    labels: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit,
    accent: Color = NazunaViolet,
) {
    val dark = LocalNightbookDarkTheme.current
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = if (dark) SurfaceElevated else BgNightDeep,
        border = BorderStroke(1.dp, BorderHairline),
    ) {
        Row(
            modifier = Modifier
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                val pillShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .background(
                            if (active) {
                                if (dark) SurfaceNight else Color.White
                            } else {
                                Color.Transparent
                            },
                        )
                        .then(
                            if (active) Modifier.border(0.8.dp, BorderHairline, pillShape)
                            else Modifier,
                        )
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelected(index) })
                        .padding(horizontal = 6.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (active) accent else TextSecondary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * A local gallery replacement when present, otherwise the bundled minimalist vector artwork.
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
