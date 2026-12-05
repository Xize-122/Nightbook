package com.nazuna.nightbook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nazuna.nightbook.R

/**
 * Clean floating quick-action command menu above the bottom navigation dock.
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
    val dark = LocalNightbookDarkTheme.current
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
                    .background(Color.Black.copy(alpha = if (dark) 0.56f else 0.28f))
                    .clickable { expanded = false },
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 84.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
            ) {
                val menuShape = RoundedCornerShape(20.dp)
                Surface(
                    modifier = Modifier.width(264.dp),
                    shape = menuShape,
                    color = SurfaceNight,
                    shadowElevation = if (dark) 10.dp else 12.dp,
                    border = BorderStroke(1.dp, BorderHairline),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "快捷操作",
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                letterSpacing = 0.6.sp,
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
                            accent = MintStatus,
                            onClick = {
                                expanded = false
                                onNewTodo()
                            },
                        )
                    }
                }
            }

            Surface(
                onClick = { expanded = !expanded },
                shape = CircleShape,
                color = NazunaViolet,
                shadowElevation = if (dark) 8.dp else 6.dp,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "+",
                        textAlign = TextAlign.Center,
                        color = Color.White,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 28.sp,
                        ),
                        modifier = Modifier.rotate(rotation),
                    )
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
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated.copy(alpha = 0.7f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(24.dp)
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
        Text("›", color = TextMuted, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
    }
}
