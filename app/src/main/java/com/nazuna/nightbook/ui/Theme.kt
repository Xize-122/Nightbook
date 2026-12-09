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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.nazuna.nightbook.review.NightPhase

// Call of the Night (よふかしのうた) Nocturnal Neon Palette
internal val BgObsidian = Color(0xFF060812)
internal val BgNightDeep = Color(0xFF0D1124)
internal val SurfaceNight = Color(0xFF12172B)
internal val SurfaceElevated = Color(0xFF1A223D)
internal val BorderHairline = Color(0xFF2E3860)
internal val NazunaViolet = Color(0xFFC490FF)
internal val NazunaVioletDim = Color(0xFF332559)
internal val NeonRose = Color(0xFFFF5E9C)
internal val VendingCyan = Color(0xFF56E3F6)
internal val BeerGold = Color(0xFFFBBF49)
internal val MintStatus = Color(0xFF4ADE80)
internal val DangerCrimson = Color(0xFFFB7185)
internal val TextPrimary = Color(0xFFF5F6FC)
internal val TextSecondary = Color(0xFFAAB4D4)
internal val TextMuted = Color(0xFF6E7AA0)

object NightInk {
    val midnight = BgObsidian
    val card = SurfaceNight
    val rose = NeonRose
    val cyan = VendingCyan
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
            extraSmall = RoundedCornerShape(10.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(20.dp),
            extraLarge = RoundedCornerShape(26.dp),
        ),
        content = content,
    )
}

/**
 * Call of the Night atmospheric layer painted over the vending-machine wallpaper:
 * adds a dark nocturnal scrim, subtle moonlight halo, violet/cyan city neon bloom,
 * and scattered anime starlight glints while keeping text contrast crisp.
 */
@Composable
internal fun MidnightSkyBackdrop(
    modifier: Modifier = Modifier,
    phase: NightPhase = NightPhase.NIGHT_PRIME,
) {
    val intensity = phase.neonIntensity
    Canvas(modifier = modifier.fillMaxSize()) {
        val topTint = when (phase) {
            NightPhase.DAY_SLEEP -> Color(0xFF0A0D18).copy(alpha = 0.84f)
            NightPhase.DUSK_WAKE -> Color(0xFF140C24).copy(alpha = 0.74f)
            NightPhase.NIGHT_PRIME -> BgObsidian.copy(alpha = 0.72f)
            NightPhase.DAWN_FADE -> Color(0xFF0E1428).copy(alpha = 0.78f)
        }
        val midTint = when (phase) {
            NightPhase.DAY_SLEEP -> Color(0xFF101526).copy(alpha = 0.74f)
            NightPhase.DUSK_WAKE -> Color(0xFF211338).copy(alpha = 0.58f)
            NightPhase.NIGHT_PRIME -> BgNightDeep.copy(alpha = 0.56f)
            NightPhase.DAWN_FADE -> Color(0xFF1A1F3C).copy(alpha = 0.64f)
        }
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(topTint, midTint, BgObsidian.copy(alpha = 0.88f)),
            ),
        )
        // Upper-right neon moonlight bloom scaled by circadian phase
        val primaryGlow = if (phase == NightPhase.DUSK_WAKE) NeonRose else NazunaViolet
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryGlow.copy(alpha = 0.17f * intensity),
                    NeonRose.copy(alpha = 0.07f * intensity),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.86f, size.height * 0.10f),
                radius = size.width * 0.65f,
            ),
            radius = size.width * 0.65f,
            center = Offset(size.width * 0.86f, size.height * 0.10f),
        )
        // Lower-left cold vending machine cyan ambient glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    VendingCyan.copy(alpha = 0.11f * intensity),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.12f, size.height * 0.78f),
                radius = size.width * 0.58f,
            ),
            radius = size.width * 0.58f,
            center = Offset(size.width * 0.12f, size.height * 0.78f),
        )
        // Delicate anime starlight points (muted during daytime sleep)
        val stars = listOf(
            Triple(0.11f, 0.08f, 2.2f),
            Triple(0.24f, 0.14f, 1.5f),
            Triple(0.39f, 0.06f, 2.0f),
            Triple(0.58f, 0.11f, 1.4f),
            Triple(0.73f, 0.07f, 2.4f),
            Triple(0.91f, 0.19f, 1.8f),
            Triple(0.16f, 0.27f, 1.3f),
            Triple(0.84f, 0.31f, 1.5f),
            Triple(0.08f, 0.45f, 1.6f),
            Triple(0.93f, 0.52f, 1.8f),
        )
        stars.forEachIndexed { idx, (fx, fy, r) ->
            val tint = when (idx % 3) {
                0 -> Color.White.copy(alpha = 0.42f * intensity)
                1 -> NazunaViolet.copy(alpha = 0.48f * intensity)
                else -> VendingCyan.copy(alpha = 0.40f * intensity)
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
    color: Color = SurfaceNight.copy(alpha = 0.88f),
    borderColor: Color = BorderHairline,
    accentStrip: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val luminousBorder = remember(borderColor, accentStrip) {
        val topAccent = accentStrip ?: borderColor
        Brush.linearGradient(
            colors = listOf(
                topAccent.copy(alpha = if (accentStrip != null) 0.58f else 0.78f),
                borderColor.copy(alpha = 0.42f),
                NazunaViolet.copy(alpha = 0.22f),
            ),
        )
    }
    Surface(
        modifier = modifier,
        color = color,
        shape = shape,
        border = BorderStroke(1.dp, luminousBorder),
    ) {
        if (accentStrip != null) {
            Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .fillMaxHeight()
                        .background(
                            Brush.verticalGradient(
                                listOf(accentStrip, accentStrip.copy(alpha = 0.25f)),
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
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.5.dp)
                .height(if (!subtitle.isNullOrBlank() || !kicker.isNullOrBlank()) 24.dp else 17.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.verticalGradient(
                        listOf(accent, accent.copy(alpha = 0.35f)),
                    ),
                ),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!kicker.isNullOrBlank()) {
                Text(
                    text = kicker,
                    color = accent.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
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
    val shape = RoundedCornerShape(50)
    Surface(
        modifier = modifier.border(0.8.dp, accent.copy(alpha = 0.42f), shape),
        shape = shape,
        color = accent.copy(alpha = 0.14f),
        contentColor = accent,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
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
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = SurfaceNight.copy(alpha = 0.86f),
        border = BorderStroke(
            1.dp,
            Brush.horizontalGradient(
                listOf(accent.copy(alpha = 0.42f), BorderHairline, NazunaViolet.copy(alpha = 0.35f)),
            ),
        ),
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
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .background(
                            if (active) {
                                Brush.horizontalGradient(
                                    listOf(accent.copy(alpha = 0.24f), accent.copy(alpha = 0.12f)),
                                )
                            } else {
                                Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            },
                        )
                        .then(
                            if (active) Modifier.border(0.8.dp, accent.copy(alpha = 0.5f), pillShape)
                            else Modifier,
                        )
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelected(index) })
                        .padding(horizontal = 6.dp, vertical = 10.dp),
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
