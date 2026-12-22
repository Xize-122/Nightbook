package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.review.NightCounter
import com.nazuna.nightbook.review.NightPhase
import com.nazuna.nightbook.ui.BgNightDeep
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightbookSlotImage
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.VendingCyan

@Composable
internal fun CharacterHero(
    prefs: AppPrefs,
    phase: NightPhase,
    nightNumber: Int,
    bubbleText: String,
    onClick: () -> Unit,
    onOpenSleepRoom: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val hasCustomAvatar = remember(prefs) { prefs.hasCustomImage(ImageSlot.AVATAR) }
    val episodeText = remember(nightNumber) { NightCounter.formatEpisode(nightNumber) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(226.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = BgNightDeep.copy(alpha = 0.96f),
        border = BorderStroke(
            0.9.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.14f),
                    BorderHairline.copy(alpha = 0.72f),
                ),
            ),
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Cinematic nocturnal moon halo canvas behind Nazuna
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            BgObsidian.copy(alpha = 0.96f),
                            Color(0xFF14122D).copy(alpha = 0.90f),
                            Color(0xFF1F1435).copy(alpha = 0.84f),
                        ),
                    ),
                )
                val moonCenter = Offset(size.width * 0.80f, size.height * 0.40f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            NazunaViolet.copy(alpha = 0.34f),
                            NeonRose.copy(alpha = 0.12f),
                            Color.Transparent,
                        ),
                        center = moonCenter,
                        radius = size.height * 0.74f,
                    ),
                    radius = size.height * 0.74f,
                    center = moonCenter,
                )
                drawCircle(
                    color = Color(0xFFF2E9FF).copy(alpha = 0.12f),
                    radius = size.height * 0.28f,
                    center = moonCenter,
                )
                listOf(
                    Offset(size.width * 0.56f, size.height * 0.17f),
                    Offset(size.width * 0.66f, size.height * 0.12f),
                    Offset(size.width * 0.92f, size.height * 0.20f),
                ).forEachIndexed { idx, pt ->
                    drawCircle(
                        color = if (idx == 0) VendingCyan.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.45f),
                        radius = (if (idx == 0) 2.2f else 1.4f) * density,
                        center = pt,
                    )
                }
            }

            if (!hasCustomAvatar) {
                Image(
                    painter = painterResource(R.drawable.nazuna_stand),
                    contentDescription = stringResource(R.string.avatar_description),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .width(154.dp)
                        .fillMaxHeight()
                        .padding(top = 8.dp, end = 2.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 16.dp)
                        .size(110.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, NazunaViolet.copy(alpha = 0.45f), RoundedCornerShape(20.dp)),
                ) {
                    NightbookSlotImage(
                        slot = ImageSlot.AVATAR,
                        prefs = prefs,
                        contentDescription = stringResource(R.string.avatar_description),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }

            // Soft left-side legibility vignette
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to BgObsidian.copy(alpha = 0.55f),
                            0.60f to BgObsidian.copy(alpha = 0.25f),
                            1.0f to Color.Transparent,
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(if (hasCustomAvatar) 0.65f else 0.64f)
                    .fillMaxHeight()
                    .padding(start = 16.dp, top = 15.dp, bottom = 14.dp, end = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NightBadge(label = episodeText, accent = NazunaViolet)
                        if (prefs.sleepRoomActive) {
                            NightBadge(label = "结界中", accent = VendingCyan)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(NeonRose),
                        )
                        Text(
                            text = prefs.characterPersona.name,
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "· ${phase.badge.removePrefix("☽ ").removePrefix("☾ ").trim()}",
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Editorial quote box
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgObsidian.copy(alpha = 0.72f),
                    border = BorderStroke(0.75.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = bubbleText,
                        color = TextPrimary.copy(alpha = 0.94f),
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HeroActionPill(
                        icon = Icons.Outlined.Forum,
                        label = "去天台聊",
                        accent = NeonRose,
                        onClick = onClick,
                    )
                    HeroActionPill(
                        icon = Icons.Outlined.Bedtime,
                        label = "陪睡屋",
                        accent = NazunaViolet,
                        onClick = onOpenSleepRoom,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.34f)),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                color = accent,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
