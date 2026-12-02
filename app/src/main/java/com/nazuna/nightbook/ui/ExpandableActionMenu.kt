package com.nazuna.nightbook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R

/**
 * Call of the Night neon command menu. Floats above the bottom capsule dock and opens upward
 * with glowing frosted command cards.
 */
@Composable
internal fun ExpandableActionMenu(
    onUploadImage: () -> Unit,
    onUploadTable: () -> Unit,
    onQuickBill: () -> Unit,
    onNewTodo: () -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    if (!visible) return
    var expanded by remember { mutableStateOf(false) }
    BackHandler(enabled = expanded) { expanded = false }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        label = "plus-rotation",
    )

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NightInk.midnight.copy(alpha = 0.74f))
                    .clickable { expanded = false },
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 88.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
            ) {
                val menuShape = RoundedCornerShape(24.dp)
                Column(
                    modifier = Modifier
                        .width(264.dp)
                        .clip(menuShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    SurfaceElevated.copy(alpha = 0.96f),
                                    SurfaceNight.copy(alpha = 0.96f),
                                ),
                            ),
                        )
                        .border(
                            1.dp,
                            Brush.linearGradient(
                                listOf(
                                    NeonRose.copy(alpha = 0.65f),
                                    NazunaViolet.copy(alpha = 0.55f),
                                    VendingCyan.copy(alpha = 0.45f),
                                ),
                            ),
                            menuShape,
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "NIGHT COMMANDS · 快捷指令",
                        color = NazunaViolet.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    ActionRow(
                        label = stringResource(R.string.action_upload_image),
                        hint = stringResource(R.string.action_upload_image_hint),
                        accent = VendingCyan,
                        onClick = {
                            expanded = false
                            onUploadImage()
                        },
                    )
                    ActionRow(
                        label = stringResource(R.string.action_upload_table),
                        hint = stringResource(R.string.action_upload_table_hint),
                        accent = NazunaViolet,
                        onClick = {
                            expanded = false
                            onUploadTable()
                        },
                    )
                    ActionRow(
                        label = stringResource(R.string.action_quick_bill),
                        hint = stringResource(R.string.action_quick_bill_hint),
                        accent = BeerGold,
                        onClick = {
                            expanded = false
                            onQuickBill()
                        },
                    )
                    ActionRow(
                        label = stringResource(R.string.action_new_todo),
                        hint = stringResource(R.string.action_new_todo_hint),
                        accent = NeonRose,
                        onClick = {
                            expanded = false
                            onNewTodo()
                        },
                    )
                }
            }

            Box(contentAlignment = Alignment.Center) {
                // Soft outer neon halo
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    NeonRose.copy(alpha = 0.38f),
                                    NazunaViolet.copy(alpha = 0.14f),
                                    Color.Transparent,
                                ),
                            ),
                            CircleShape,
                        ),
                )
                Surface(
                    onClick = { expanded = !expanded },
                    shape = CircleShape,
                    color = Color.Transparent,
                    shadowElevation = 14.dp,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(NeonRose, NazunaViolet),
                            ),
                        )
                        .border(1.2.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "+",
                            textAlign = TextAlign.Center,
                            color = BgObsidian,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 30.sp,
                            ),
                            modifier = Modifier.rotate(rotation),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionRow(
    label: String,
    hint: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(BgObsidian.copy(alpha = 0.34f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(50))
                .background(accent),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = NightInk.text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = hint,
                color = NightInk.muted,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.width(4.dp))
        Text("›", color = accent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}
