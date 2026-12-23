package com.nazuna.nightbook.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.review.NightCounter
import com.nazuna.nightbook.review.NightLedgerInsights
import com.nazuna.nightbook.review.NightPhase
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgNightDeep
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightbookSlotImage
import com.nazuna.nightbook.ui.PaperCream
import com.nazuna.nightbook.ui.PaperCreamBorder
import com.nazuna.nightbook.ui.PaperInkPrimary
import com.nazuna.nightbook.ui.PaperInkSecondary
import com.nazuna.nightbook.ui.PaperStubCard
import com.nazuna.nightbook.ui.PolaroidFrame
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan

private data class PolaroidArtItem(
    @DrawableRes val res: Int,
    val label: String,
    val contentScale: ContentScale = ContentScale.Crop,
)

private val curatedPolaroids = listOf(
    PolaroidArtItem(R.drawable.art_u03_kuji_star, "星空比耶"),
    PolaroidArtItem(R.drawable.art_u01_vending, "售货机之夜"),
    PolaroidArtItem(R.drawable.art_u08_anime_smile, "深夜卖萌"),
    PolaroidArtItem(R.drawable.art_u02_sketch_claw, "线稿 · 黑甲"),
    PolaroidArtItem(R.drawable.art_u06_sketch_shirt, "线稿 · 衬衫"),
    PolaroidArtItem(R.drawable.art_u07_sketch_breeze, "线稿 · 晚风"),
)

/**
 * Scheme 5 Asymmetric Scrapbook Cover Spread:
 * Left: Interactive tap-to-flip Polaroid frame cycling through the user's 6 curated official
 * Nazuna artworks (U03/U01/U08/U02/U06/U07).
 * Right: Strictly isolated Warm Cream Paper Spend Receipt Stub (top) + Midnight Screen &
 * Quick Chat/Sleep Box (bottom).
 */
@Composable
internal fun HomeScrapbookHero(
    prefs: AppPrefs,
    phase: NightPhase,
    nightNumber: Int,
    spendYuan: Double,
    spendValue: String,
    screenValue: String,
    onOpenChat: () -> Unit,
    onOpenSleepRoom: () -> Unit,
) {
    val hasCustomAvatar = remember(prefs) { prefs.hasCustomImage(ImageSlot.AVATAR) }
    val episodeText = remember(nightNumber) { NightCounter.formatEpisode(nightNumber) }
    var photoIndex by rememberSaveable { mutableIntStateOf(0) }
    val currentArt = curatedPolaroids[photoIndex % curatedPolaroids.size]
    val beerCans = remember(spendYuan, prefs.beerCanPriceYuan) {
        NightLedgerInsights.formatBeerCans(spendYuan, prefs.beerCanPriceYuan)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // Left: Interactive Cream Polaroid Frame
        PolaroidFrame(
            caption = if (hasCustomAvatar) {
                "✦ ${prefs.characterPersona.name} · $episodeText"
            } else {
                "✦ ${currentArt.label} (${photoIndex % curatedPolaroids.size + 1}/${curatedPolaroids.size})"
            },
            tapeColor = NeonRose,
            imageHeight = 192.dp,
            onClick = if (hasCustomAvatar) onOpenChat else {
                { photoIndex = (photoIndex + 1) % curatedPolaroids.size }
            },
            modifier = Modifier.weight(0.47f),
        ) {
            if (hasCustomAvatar) {
                NightbookSlotImage(
                    slot = ImageSlot.AVATAR,
                    prefs = prefs,
                    contentDescription = stringResource(R.string.avatar_description),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Image(
                    painter = painterResource(currentArt.res),
                    contentDescription = currentArt.label,
                    contentScale = currentArt.contentScale,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(BgObsidian.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "点我换图",
                        color = BeerGold,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }

        // Right: Two cleanly isolated stacked boxes
        Column(
            modifier = Modifier
                .weight(0.53f)
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top Box: Warm Cream Paper Spend Receipt Stub
            PaperStubCard(
                paperColor = PaperCream,
                borderColor = PaperCreamBorder,
                washiTape = VendingCyan,
                perforatedTop = true,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "★ 今夜消费小票",
                    color = Color(0xFFC4387A),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = spendValue,
                    color = PaperInkPrimary,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Black,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "≈ $beerCans · $episodeText",
                    color = PaperInkSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Bottom Box: Screen Time & Roof/Sleep Quick Entry
            NightCard(
                borderColor = VendingCyan.copy(alpha = 0.45f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "☽ 今日屏幕",
                        color = VendingCyan,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = phase.badge.removePrefix("☽ ").removePrefix("☾ ").trim(),
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = screenValue,
                    color = TextPrimary,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(9.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HeroActionPill(
                        icon = Icons.Outlined.Forum,
                        label = "天台聊",
                        accent = NeonRose,
                        filled = true,
                        onClick = onOpenChat,
                        modifier = Modifier.weight(1f),
                    )
                    HeroActionPill(
                        icon = Icons.Outlined.Bedtime,
                        label = "陪睡屋",
                        accent = VendingCyan,
                        filled = false,
                        onClick = onOpenSleepRoom,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroActionPill(
    icon: ImageVector,
    label: String,
    accent: Color,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (filled) accent else BgNightDeep.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, accent.copy(alpha = if (filled) 0.95f else 0.5f)),
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (filled) BgObsidian else accent,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.size(3.dp))
            Text(
                text = label,
                color = if (filled) BgObsidian else accent,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
        }
    }
}
