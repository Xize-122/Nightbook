package com.nazuna.nightbook.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.review.NightPhase

// =============================================================================
// Scheme 5 · ACG Night Scrapbook Palette (二次元手帐贴纸 × 深夜剪贴痛本风)
// Clean graph-paper midnight canvas + high-contrast cream/ice paper boxes +
// sakura-pink / ice-cyan / moon-gold washi tape accents.
// =============================================================================
internal val BgObsidian = Color(0xFF0B0E1D)
internal val BgNightDeep = Color(0xFF10152B)
internal val SurfaceNight = Color(0xFF151B34)
internal val SurfaceElevated = Color(0xFF1D2546)
internal val SurfaceHighest = Color(0xFF28335E)
internal val BorderSubtle = Color(0xFF2E3B68)
internal val BorderHairline = Color(0xFF475A96)
internal val UserBubbleBg = Color(0xFF2D1E47)

// Signature High-Contrast Scrapbook Paper Surfaces
internal val PaperCream = Color(0xFFFFF6E6)
internal val PaperCreamElevated = Color(0xFFF5E7CF)
internal val PaperCreamBorder = Color(0xFFDCC8AA)
internal val PaperInkPrimary = Color(0xFF191628)
internal val PaperInkSecondary = Color(0xFF5D5472)
internal val PaperIce = Color(0xFFEAF6FF)
internal val PaperIceBorder = Color(0xFFB5DAF5)

// Vibrant ACG Washi-Tape & Sticker Accents (derived from Nazuna official art)
internal val NazunaViolet = Color(0xFFC8A2FF)
internal val NazunaVioletDim = Color(0xFF2E2252)
internal val NeonRose = Color(0xFFFF86C0)
internal val VendingCyan = Color(0xFF5CEEFF)
internal val BeerGold = Color(0xFFFFE17D)
internal val MintStatus = Color(0xFF62E6A8)
internal val DangerCrimson = Color(0xFFFF6B86)

internal val TextPrimary = Color(0xFFF6F7FF)
internal val TextSecondary = Color(0xFFA7B3D8)
internal val TextMuted = Color(0xFF707EA8)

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

private val ScrapbookColors = darkColorScheme(
    primary = NeonRose,
    onPrimary = BgObsidian,
    primaryContainer = NazunaVioletDim,
    onPrimaryContainer = TextPrimary,
    secondary = VendingCyan,
    onSecondary = BgObsidian,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = VendingCyan,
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
    surfaceTint = NeonRose,
    inverseSurface = PaperCream,
    inverseOnSurface = PaperInkPrimary,
    inversePrimary = NazunaVioletDim,
    outline = BorderHairline,
    outlineVariant = BorderSubtle,
    error = DangerCrimson,
    onError = BgObsidian,
    scrim = BgObsidian,
)

private val ScrapbookTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 58.sp,
        lineHeight = 64.sp,
        fontWeight = FontWeight.ExtraLight,
        letterSpacing = 2.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 17.5.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.1).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Bold,
    ),
    titleSmall = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.5.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 20.5.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Bold,
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelSmall = TextStyle(
        fontSize = 10.5.sp,
        lineHeight = 14.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.25.sp,
    ),
)

@Composable
fun NightbookTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ScrapbookColors,
        typography = ScrapbookTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(6.dp),
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(16.dp),
            extraLarge = RoundedCornerShape(22.dp),
        ),
        content = content,
    )
}

/**
 * Scheme 5 signature Midnight Graph-Paper Scrapbook backdrop:
 * subtle 18dp architectural notebook grid + circadian sakura/ice-cyan ambient glow
 * + crisp 4-point anime star sparkles. Keeps text contrast ultra-clean.
 */
@Composable
internal fun MidnightSkyBackdrop(
    modifier: Modifier = Modifier,
    phase: NightPhase = NightPhase.NIGHT_PRIME,
) {
    val intensity = phase.neonIntensity
    Canvas(modifier = modifier.fillMaxSize()) {
        val topWash = when (phase) {
            NightPhase.DAY_SLEEP -> Color(0xFF0A0D1A).copy(alpha = 0.88f)
            NightPhase.DUSK_WAKE -> Color(0xFF120E24).copy(alpha = 0.82f)
            NightPhase.NIGHT_PRIME -> BgObsidian.copy(alpha = 0.82f)
            NightPhase.DAWN_FADE -> Color(0xFF0C1224).copy(alpha = 0.84f)
        }
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(topWash, BgNightDeep.copy(alpha = 0.88f), BgObsidian.copy(alpha = 0.96f)),
            ),
        )

        // Crisp 18dp scrapbook graph-paper grid
        val step = 18.dp.toPx()
        val gridColor = Color(0xFF5E74C0).copy(alpha = 0.11f)
        var x = step
        while (x < size.width) {
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.75f * density)
            x += step
        }
        var y = step
        while (y < size.height) {
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.75f * density)
            y += step
        }

        // Soft upper-right sakura glow & lower-left ice-cyan glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    NeonRose.copy(alpha = 0.12f * intensity),
                    NazunaViolet.copy(alpha = 0.04f * intensity),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.88f, size.height * 0.08f),
                radius = size.width * 0.58f,
            ),
            radius = size.width * 0.58f,
            center = Offset(size.width * 0.88f, size.height * 0.08f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    VendingCyan.copy(alpha = 0.08f * intensity),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.10f, size.height * 0.84f),
                radius = size.width * 0.50f,
            ),
            radius = size.width * 0.50f,
            center = Offset(size.width * 0.10f, size.height * 0.84f),
        )

        // Delicate 4-point anime sparkles along top sky margin
        val sparkles = listOf(
            Triple(0.14f, 0.06f, 4.2f),
            Triple(0.36f, 0.09f, 3.0f),
            Triple(0.74f, 0.05f, 4.6f),
            Triple(0.90f, 0.14f, 3.2f),
        )
        sparkles.forEachIndexed { idx, (fx, fy, rDp) ->
            val cx = size.width * fx
            val cy = size.height * fy
            val r = rDp * density
            val ri = r * 0.28f
            val tint = when (idx % 3) {
                0 -> BeerGold.copy(alpha = 0.45f * intensity)
                1 -> VendingCyan.copy(alpha = 0.42f * intensity)
                else -> NeonRose.copy(alpha = 0.42f * intensity)
            }
            val star = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + ri, cy - ri)
                lineTo(cx + r, cy)
                lineTo(cx + ri, cy + ri)
                lineTo(cx, cy + r)
                lineTo(cx - ri, cy + ri)
                lineTo(cx - r, cy)
                lineTo(cx - ri, cy - ri)
                close()
            }
            drawPath(star, color = tint)
        }
    }
}

/**
 * Decorative Japanese Washi Tape strip with diagonal stripes, used cleanly on top of
 * featured scrapbook cards and Polaroids.
 */
@Composable
internal fun WashiTapeStrip(
    color: Color,
    modifier: Modifier = Modifier,
    width: Dp = 56.dp,
    height: Dp = 13.dp,
    rotation: Float = -2f,
) {
    Canvas(
        modifier = modifier
            .width(width)
            .height(height)
            .rotate(rotation),
    ) {
        drawRoundRect(
            color = color.copy(alpha = 0.86f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )
        val stripeW = 5.dp.toPx()
        var sx = -size.height
        while (sx < size.width + size.height) {
            drawLine(
                color = Color.White.copy(alpha = 0.28f),
                start = Offset(sx, size.height),
                end = Offset(sx + size.height, 0f),
                strokeWidth = stripeW * 0.48f,
            )
            sx += stripeW * 1.45f
        }
        drawRoundRect(
            color = Color.White.copy(alpha = 0.22f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = Stroke(width = 0.7.dp.toPx()),
        )
    }
}

/**
 * Scheme 5 Clean Scrapbook Box:
 * Crisp rectangular-rounded isolation frame (14dp) with clear border separation,
 * optional Washi Tape tab, optional dashed outline, or left accent bar so distinct
 * content sections never bleed into each other.
 */
@Composable
internal fun NightCard(
    modifier: Modifier = Modifier,
    color: Color = SurfaceNight.copy(alpha = 0.94f),
    borderColor: Color = BorderSubtle,
    accentStrip: Color? = null,
    washiTape: Color? = null,
    dashedBorder: Boolean = false,
    elevated: Boolean = false,
    shape: Shape = RoundedCornerShape(14.dp),
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedColor = if (elevated && color == SurfaceNight.copy(alpha = 0.94f)) {
        SurfaceElevated.copy(alpha = 0.96f)
    } else {
        color
    }

    Box(modifier = modifier) {
        val surfaceModifier = if (dashedBorder) {
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRoundRect(
                        color = borderColor.copy(alpha = 0.85f),
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                        style = Stroke(
                            width = 1.25.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                        ),
                    )
                }
        } else {
            Modifier.fillMaxWidth()
        }

        Surface(
            modifier = surfaceModifier,
            color = resolvedColor,
            shape = shape,
            border = if (dashedBorder) null else BorderStroke(1.1.dp, borderColor.copy(alpha = 0.85f)),
        ) {
            if (accentStrip != null) {
                Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                    Box(
                        modifier = Modifier
                            .width(3.5.dp)
                            .fillMaxHeight()
                            .background(accentStrip),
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

        if (washiTape != null) {
            WashiTapeStrip(
                color = washiTape,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-6).dp),
            )
        }
    }
}

/**
 * High-contrast Warm Cream / Ice Archival Paper Box (暖米纸 / 冰蓝纸手帐票根卡).
 * Provides tactile paper contrast against the midnight graph-paper canvas.
 */
@Composable
internal fun PaperStubCard(
    modifier: Modifier = Modifier,
    paperColor: Color = PaperCream,
    borderColor: Color = PaperCreamBorder,
    washiTape: Color? = NeonRose,
    perforatedTop: Boolean = false,
    shape: Shape = RoundedCornerShape(14.dp),
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier = modifier) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = paperColor,
            contentColor = PaperInkPrimary,
            shape = shape,
            shadowElevation = 6.dp,
            border = BorderStroke(1.2.dp, borderColor),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (perforatedTop) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(top = 10.dp)
                            .height(1.5.dp),
                    ) {
                        drawLine(
                            color = borderColor,
                            start = Offset(0f, 0f),
                            end = Offset(size.width, 0f),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f),
                        )
                    }
                }
                Column(modifier = Modifier.padding(contentPadding), content = content)
            }
        }
        if (washiTape != null) {
            WashiTapeStrip(
                color = washiTape,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-6).dp),
            )
        }
    }
}

/**
 * Crisp Polaroid photo frame displaying official Nazuna artwork with washi tape and caption.
 */
@Composable
internal fun PolaroidFrame(
    caption: String,
    modifier: Modifier = Modifier,
    tapeColor: Color = NeonRose,
    imageHeight: Dp = 172.dp,
    onClick: (() -> Unit)? = null,
    imageContent: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.padding(top = 6.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = PaperCream,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, PaperCreamBorder),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick) else Modifier),
        ) {
            Column(
                modifier = Modifier.padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(imageHeight)
                        .clip(RoundedCornerShape(6.dp))
                        .background(BgNightDeep),
                ) {
                    imageContent()
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    text = caption,
                    color = PaperInkPrimary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        WashiTapeStrip(
            color = tapeColor,
            width = 52.dp,
            height = 12.dp,
            rotation = 2.5f,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-5).dp),
        )
    }
}

@Composable
internal fun NightSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = NeonRose,
    kicker: String? = null,
    showDot: Boolean = true,
    darkPaper: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    @Suppress("UNUSED_VARIABLE")
    val ignoredKicker = kicker
    val titleColor = if (darkPaper) PaperInkPrimary else TextPrimary
    val subColor = if (darkPaper) PaperInkSecondary else TextSecondary
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (showDot) {
                    Text(
                        text = "✦",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = title,
                    color = titleColor,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = subColor,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(start = if (showDot) 16.dp else 0.dp),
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
    accent: Color = NeonRose,
    filled: Boolean = false,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (filled) accent else accent.copy(alpha = 0.15f),
        contentColor = if (filled) BgObsidian else accent,
        border = BorderStroke(0.9.dp, accent.copy(alpha = if (filled) 0.9f else 0.42f)),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun NightTabs(
    labels: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit,
    accent: Color = NeonRose,
) {
    val containerShape = RoundedCornerShape(13.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = containerShape,
        color = BgNightDeep.copy(alpha = 0.92f),
        border = BorderStroke(1.1.dp, BorderSubtle),
    ) {
        Row(
            modifier = Modifier
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                val pillShape = RoundedCornerShape(10.dp)
                val pillBg by animateColorAsState(
                    targetValue = if (active) accent else Color.Transparent,
                    animationSpec = tween(180),
                    label = "tab-bg",
                )
                val labelTint by animateColorAsState(
                    targetValue = if (active) BgObsidian else TextSecondary,
                    animationSpec = tween(180),
                    label = "tab-text",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .background(pillBg)
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelected(index) })
                        .padding(horizontal = 8.dp, vertical = 8.5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = labelTint,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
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
