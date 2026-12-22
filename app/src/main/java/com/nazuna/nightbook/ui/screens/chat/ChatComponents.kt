package com.nazuna.nightbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ChatMessageEntity
import com.nazuna.nightbook.review.NazunaMood
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BorderHairline
import com.nazuna.nightbook.ui.BorderSubtle
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.MintStatus
import com.nazuna.nightbook.ui.ModelSelectorBar
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.SurfaceNight
import com.nazuna.nightbook.ui.TextMuted
import com.nazuna.nightbook.ui.TextPrimary
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.ThoughtDisclosure
import com.nazuna.nightbook.ui.UserBubbleBg
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.components.NightEmptyState
import com.nazuna.nightbook.ui.components.NightModalSheet
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun ChatHeaderStrip(
    portraitRes: Int,
    speakerName: String,
    subtitle: String,
    isToday: Boolean,
    liveMood: NazunaMood,
    prefs: AppPrefs,
    visible: Boolean,
    onOpenHistory: () -> Unit,
    onBackToday: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SurfaceNight.copy(alpha = 0.90f),
        border = BorderStroke(0.85.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Image(
                    painter = painterResource(portraitRes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .border(
                            1.2.dp,
                            if (liveMood == NazunaMood.BLUSH) NeonRose else NazunaViolet.copy(alpha = 0.6f),
                            CircleShape,
                        ),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = speakerName,
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isToday && liveMood != NazunaMood.NORMAL) {
                            NightBadge(
                                label = liveMood.label,
                                accent = if (liveMood == NazunaMood.BLUSH) NeonRose else VendingCyan,
                            )
                        }
                    }
                    Text(
                        text = subtitle,
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onOpenHistory, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = stringResource(R.string.chat_history),
                        tint = VendingCyan,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                key(visible) {
                    ModelSelectorBar(prefs = prefs, compact = true)
                }
                if (!isToday) {
                    TextButton(
                        onClick = onBackToday,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(stringResource(R.string.chat_back_today), color = NeonRose)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatGreetingCard(userAddress: String) {
    NightCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.nazuna_face_blush),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .border(1.dp, NeonRose.copy(alpha = 0.55f), CircleShape),
            )
            Text(
                text = stringResource(R.string.ai_chat_greeting, userAddress),
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun ChatBubble(
    message: ChatMessageEntity,
    speakerName: String,
    extracting: Boolean,
    extracted: Boolean,
    onExtractTodo: () -> Unit,
    showExtractAction: Boolean = true,
) {
    val fromUser = message.role == "user"
    val bubbleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = if (fromUser) 20.dp else 6.dp,
        bottomEnd = if (fromUser) 6.dp else 20.dp,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!fromUser) {
            Image(
                painter = painterResource(R.drawable.avatar_nazuna),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .padding(end = 8.dp, bottom = 2.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .border(1.dp, BorderHairline, CircleShape),
            )
        }
        Surface(
            modifier = Modifier.widthIn(max = 312.dp),
            shape = bubbleShape,
            color = if (fromUser) UserBubbleBg else SurfaceNight.copy(alpha = 0.94f),
            border = BorderStroke(
                0.85.dp,
                if (fromUser) NeonRose.copy(alpha = 0.28f) else BorderSubtle,
            ),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                if (!fromUser) {
                    Text(
                        text = speakerName,
                        color = NeonRose,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                }
                if (message.attachmentLabel.isNotBlank()) {
                    NightBadge(
                        label = message.attachmentLabel,
                        accent = VendingCyan,
                        shape = RoundedCornerShape(8.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    text = message.content,
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp),
                )
                if (!fromUser) {
                    ThoughtDisclosure(text = message.reasoningContent)
                    if (showExtractAction) {
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = onExtractTodo,
                            enabled = !extracting && !extracted,
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddTask,
                                contentDescription = null,
                                tint = if (extracted) TextMuted else MintStatus,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = when {
                                    extracted -> stringResource(R.string.chat_extracted)
                                    extracting -> stringResource(R.string.chat_extracting)
                                    else -> stringResource(R.string.chat_extract_todo)
                                },
                                color = if (extracted) TextMuted else MintStatus,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatAttachmentPreview(
    previewImage: File?,
    pendingTableName: String?,
    onClear: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceElevated.copy(alpha = 0.94f),
        border = BorderStroke(0.75.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (previewImage != null) {
                AsyncImage(
                    model = previewImage,
                    contentDescription = null,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = pendingTableName?.let {
                    stringResource(R.string.chat_table_preview, it)
                } ?: stringResource(R.string.chat_image_preview),
                color = TextPrimary,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onClear, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "移除附件", tint = TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun ChatComposerBar(
    input: String,
    onInputChange: (String) -> Unit,
    isToday: Boolean,
    sending: Boolean,
    canSend: Boolean,
    attachMenuOpen: Boolean,
    onAttachMenuChange: (Boolean) -> Unit,
    onPickImage: () -> Unit,
    onPickTable: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = SurfaceNight.copy(alpha = 0.96f),
        border = BorderStroke(0.9.dp, BorderHairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(modifier = Modifier.padding(bottom = 4.dp)) {
                IconButton(
                    onClick = { onAttachMenuChange(true) },
                    enabled = isToday,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(SurfaceElevated),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "添加附件",
                        tint = if (isToday) NeonRose else TextMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = attachMenuOpen,
                    onDismissRequest = { onAttachMenuChange(false) },
                    modifier = Modifier.background(SurfaceElevated),
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null, tint = VendingCyan, modifier = Modifier.size(18.dp)) },
                        text = { Text(stringResource(R.string.chat_attach_image), color = TextPrimary) },
                        onClick = {
                            onAttachMenuChange(false)
                            onPickImage()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.TableChart, contentDescription = null, tint = NazunaViolet, modifier = Modifier.size(18.dp)) },
                        text = { Text(stringResource(R.string.chat_attach_table), color = TextPrimary) },
                        onClick = {
                            onAttachMenuChange(false)
                            onPickTable()
                        },
                    )
                }
            }

            TextField(
                value = input,
                onValueChange = { onInputChange(it.take(2_000)) },
                enabled = isToday && !sending,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        stringResource(R.string.chat_input_hint),
                        color = TextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                minLines = 1,
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    cursorColor = NeonRose,
                ),
            )

            Box(modifier = Modifier.padding(bottom = 4.dp)) {
                if (sending) {
                    Surface(
                        onClick = onStop,
                        shape = CircleShape,
                        color = DangerCrimson.copy(alpha = 0.16f),
                        border = BorderStroke(0.85.dp, DangerCrimson.copy(alpha = 0.6f)),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "停止生成",
                                tint = DangerCrimson,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    Surface(
                        onClick = onSend,
                        enabled = canSend,
                        shape = CircleShape,
                        color = if (canSend) NeonRose else SurfaceElevated,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.chat_send),
                                tint = if (canSend) BgObsidian else TextMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatHistorySheet(
    historyDates: List<String>,
    selectedDate: String,
    onSelectDate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    NightModalSheet(
        title = stringResource(R.string.chat_history_title),
        subtitle = "点选日期回看当晚对话记录",
        onDismiss = onDismiss,
    ) {
        if (historyDates.isEmpty()) {
            NightEmptyState(
                title = stringResource(R.string.chat_history_empty),
                subtitle = "和七草荠聊过的每个夜晚都会按日期存放在这里",
                icon = Icons.Outlined.History,
                accent = NeonRose,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                historyDates.take(30).forEach { date ->
                    val current = date == selectedDate
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (current) NeonRose.copy(alpha = 0.14f) else SurfaceElevated.copy(alpha = 0.78f),
                        border = BorderStroke(0.8.dp, if (current) NeonRose.copy(alpha = 0.4f) else BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectDate(date) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = formatChatDate(date),
                                    color = if (current) NeonRose else TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                Text(date, color = TextMuted, style = MaterialTheme.typography.labelSmall)
                            }
                            if (current) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = NeonRose, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun formatChatDate(date: String): String = runCatching {
    LocalDate.parse(date).format(
        DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE),
    )
}.getOrDefault(date)
