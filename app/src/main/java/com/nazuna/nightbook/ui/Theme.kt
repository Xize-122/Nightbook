package com.nazuna.nightbook.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.review.NightPhase

// Refined Editorial Nocturnal Journal Palette (彻夜手帐 · 暗夜手帐风)
internal val BgObsidian = Color(0xFF070911)
internal val BgNightDeep = Color(0xFF0C101E)
internal val SurfaceNight = Color(0xFF111626)
internal val SurfaceElevated = Color(0xFF181F34)
internal val SurfaceHighest = Color(0xFF212A45)
internal val BorderSubtle = Color(0xFF232B45)
internal val BorderHairline = Color(0xFF2E395B)
internal val UserBubbleBg = Color(0xFF281B36)

internal val NazunaViolet = Color(0xFFC59BFF)
internal val NazunaVioletDim = Color(0xFF2B2049)
internal val NeonRose = Color(0xFFFF6B9E)
internal val VendingCyan = Color(0xFF60D9EC)
internal val BeerGold = Color(0xFFF5BE58)
internal val MintStatus = Color(0xFF4ADE80)
internal val DangerCrimson = Color(0xFFFB7185)

internal val TextPrimary = Color(0xFFF3F5FC)
internal val TextSecondary = Color(0xFFA2ACC9)
internal val TextMuted = Color(0xFF697599)

object NightInk {
    val midnight = BgObsidian
    val card = SurfaceNight
    val rose = NeonRose
    val cyan = VendingCyan
    val work = NazunaViolet
    val life = NeonRose
    val text = TextPrimary
    val muted = TextSecondary
    val subtle = TextMuted
    val warning = DangerCrimson
    val healthy = MintStatus
}

private val NightColors = darkColorScheme(
    primary = NazunaViolet,
    onPrimary = BgObsidian,
    primaryContainer = NazunaVioletDim,
    onPrimaryContainer = TextPrimary,
    secondary = NeonRose,
    onSecondary = BgObsidian,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = NeonRose,
    tertiary = BeerGold,
    onTertiary = BgObsidian,
    background = BgObsidian,
    onBackground = TextPrimary,
    surface = SurfaceNight,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = BgObsidian,
    surfaceContainerLow = BgNightDeep,
    surfaceContainer = SurfaceNight,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceHighest,
    surfaceTint = NazunaViolet,
    inverseSurface = TextPrimary,
    inverseOnSurface = BgObsidian,
    inversePrimary = NazunaVioletDim,
    outline = BorderHairline,
    outlineVariant = BorderSubtle,
    error = DangerCrimson,
    onError = BgObsidian,
    scrim = BgObsidian,
)

private val NightbookTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 54.sp,
        lineHeight = 60.sp,
        fontWeight = FontWeight.ExtraLight,
        letterSpacing = 1.5.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontSize = 25.sp,
        lineHeight = 31.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontSize = 21.sp,
        lineHeight = 27.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 15.5.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.5.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
    ),
)

@Composable
fun NightbookTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NightColors,
        typography = NightbookTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(20.dp),
            extraLarge = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}

/**
 * Calm editorial nocturnal atmosphere layer painted over the wallpaper:
 * preserves the circadian violet/rose moonlight and subtle starlight glints
 * while maintaining high foreground text contrast.
 */
@Composable
internal fun MidnightSkyBackdrop(
    modifier: Modifier = Modifier,
    phase: NightPhase = NightPhase.NIGHT_PRIME,
) {
    val intensity = phase.neonIntensity
    Canvas(modifier = modifier.fillMaxSize()) {
        val topTint = when (phase) {
            NightPhase.DAY_SLEEP -> Color(0xFF090B14).copy(alpha = 0.88f)
            NightPhase.DUSK_WAKE -> Color(0xFF110C1E).copy(alpha = 0.82f)
            NightPhase.NIGHT_PRIME -> BgObsidian.copy(alpha = 0.80f)
            NightPhase.DAWN_FADE -> Color(0xFF0B1020).copy(alpha = 0.84f)
        }
        val midTint = when (phase) {
            NightPhase.DAY_SLEEP -> Color(0xFF0E1220).copy(alpha = 0.82f)
            NightPhase.DUSK_WAKE -> Color(0xFF1A112C).copy(alpha = 0.70f)
            NightPhase.NIGHT_PRIME -> BgNightDeep.copy(alpha = 0.68f)
            NightPhase.DAWN_FADE -> Color(0xFF141A30).copy(alpha = 0.74f)
        }
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(topTint, midTint, BgObsidian.copy(alpha = 0.94f)),
            ),
        )
        // Soft upper-right moonlit bloom scaled gently by circadian phase
        val primaryGlow = if (phase == NightPhase.DUSK_WAKE) NeonRose else NazunaViolet
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryGlow.copy(alpha = 0.11f * intensity),
                    NeonRose.copy(alpha = 0.04f * intensity),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.86f, size.height * 0.08f),
                radius = size.width * 0.62f,
            ),
            radius = size.width * 0.62f,
            center = Offset(size.width * 0.86f, size.height * 0.08f),
        )
        // Subtle lower-left cool depth glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    VendingCyan.copy(alpha = 0.06f * intensity),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.12f, size.height * 0.82f),
                radius = size.width * 0.52f,
            ),
            radius = size.width * 0.52f,
            center = Offset(size.width * 0.12f, size.height * 0.82f),
        )
        // Whisper-quiet starlight glints in the upper sky
        val stars = listOf(
            Triple(0.12f, 0.07f, 1.5f),
            Triple(0.29f, 0.12f, 1.1f),
            Triple(0.56f, 0.08f, 1.3f),
            Triple(0.76f, 0.06f, 1.6f),
            Triple(0.89f, 0.16f, 1.2f),
            Triple(0.19f, 0.24f, 1.0f),
        )
        stars.forEachIndexed { idx, (fx, fy, r) ->
            val tint = when (idx % 3) {
                0 -> Color.White.copy(alpha = 0.28f * intensity)
                1 -> NazunaViolet.copy(alpha = 0.34f * intensity)
                else -> VendingCyan.copy(alpha = 0.26f * intensity)
            }
            drawCircle(
                color = tint,
                radius = r * density,
                center = Offset(size.width * fx, size.height * fy),
            )
        }
    }
}

@Composable
internal fun NightCard(
    modifier: Modifier = Modifier,
    color: Color = SurfaceNight.copy(alpha = 0.92f),
    borderColor: Color = BorderSubtle,
    accentStrip: Color? = null,
    elevated: Boolean = false,
    shape: Shape = RoundedCornerShape(20.dp),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedColor = if (elevated && color == SurfaceNight.copy(alpha = 0.92f)) {
        SurfaceElevated.copy(alpha = 0.94f)
    } else {
        color
    }
    val edgeBrush = remember(borderColor, elevated) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (elevated) 0.10f else 0.07f),
                borderColor.copy(alpha = 0.65f),
            ),
        )
    }
    Surface(
        modifier = modifier,
        color = resolvedColor,
        shape = shape,
        border = BorderStroke(0.85.dp, edgeBrush),
    ) {
        if (accentStrip != null) {
            Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                Box(
                    modifier = Modifier
                        .padding(start = 10.dp, top = 14.dp, bottom = 14.dp)
                        .width(2.5.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.verticalGradient(
                                listOf(accentStrip, accentStrip.copy(alpha = 0.32f)),
                            ),
                        ),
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
    showDot: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    // Editorial calm: decorative ALL-CAPS kickers are intentionally suppressed in favor of clean hierarchy.
    @Suppress("UNUSED_VARIABLE")
    val ignoredKicker = kicker
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                if (showDot) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                }
                Text(
                    text = title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = if (showDot) 13.dp else 0.dp),
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun NightBadge(
    label: String,
    modifier: Modifier = Modifier,
    accent: Color = NazunaViolet,
    shape: Shape = RoundedCornerShape(50),
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = accent.copy(alpha = 0.13f),
        contentColor = accent,
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.28f)),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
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
    val containerShape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = containerShape,
        color = BgObsidian.copy(alpha = 0.72f),
        border = BorderStroke(0.85.dp, BorderSubtle),
    ) {
        Row(
            modifier = Modifier
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                val pillShape = RoundedCornerShape(12.dp)
                val pillBg by animateColorAsState(
                    targetValue = if (active) SurfaceElevated else Color.Transparent,
                    animationSpec = tween(180),
                    label = "tab-bg",
                )
                val borderTint by animateColorAsState(
                    targetValue = if (active) accent.copy(alpha = 0.36f) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "tab-border",
                )
                val labelTint by animateColorAsState(
                    targetValue = if (active) accent else TextSecondary,
                    animationSpec = tween(180),
                    label = "tab-text",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .background(pillBg)
                        .border(0.85.dp, borderTint, pillShape)
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelected(index) })
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = labelTint,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * A local gallery replacement when present, otherwise the bundled artwork. The [revision]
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
