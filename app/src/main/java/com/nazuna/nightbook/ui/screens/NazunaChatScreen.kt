package com.nazuna.nightbook.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nazuna.nightbook.R
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.ChatMessageEntity
import com.nazuna.nightbook.data.ImageUtils
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.review.ChatTurn
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.NazunaMood
import com.nazuna.nightbook.review.NightPhase
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.TextSecondary
import com.nazuna.nightbook.ui.rememberLocalClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Deep chat surface. Messages persist in Room by local date, legacy dates are browsable,
 * and each assistant turn exposes native reasoning without injecting a second model call.
 */
@Composable
internal fun NazunaChatScreen(
    onNotify: (String) -> Unit,
    visible: Boolean,
    initialImageUri: Uri? = null,
    initialTableMd: String? = null,
    initialTableName: String? = null,
    onInitialAttachmentHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefs = remember(appContext) { AppPrefs(appContext) }
    val dao = remember(appContext) { NightbookDatabase.get(appContext).dao() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val clock = rememberLocalClock()
    val today = clock.toLocalDate()
    val nightPhase = remember(clock) { NightPhase.forHourMinute(clock.hour, clock.minute) }
    var lastToday by rememberSaveable { mutableStateOf(today.toString()) }
    var selectedDate by rememberSaveable { mutableStateOf(today.toString()) }
    var messages by remember { mutableStateOf<List<ChatMessageEntity>>(emptyList()) }
    var loadingMessages by remember { mutableStateOf(true) }
    var input by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var pendingImagePath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTableMd by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTableName by rememberSaveable { mutableStateOf<String?>(null) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var historyOpen by remember { mutableStateOf(false) }
    var historyDates by remember { mutableStateOf<List<String>>(emptyList()) }
    var extractingId by remember { mutableStateOf<Long?>(null) }
    val extractedIds = remember { mutableSetOf<Long>() }
    var failedTurn by remember { mutableStateOf<FailedChatTurn?>(null) }
    var streamingContent by remember { mutableStateOf("") }
    var streamingReasoning by remember { mutableStateOf("") }
    var liveMood by remember { mutableStateOf(NazunaMood.NORMAL) }
    var activeStreamJob by remember { mutableStateOf<Job?>(null) }
    val isToday = selectedDate == today.toString()

    suspend fun loadMessages(date: String) {
        loadingMessages = true
        messages = withContext(Dispatchers.IO) { dao.chatMessagesForDate(date) }
        loadingMessages = false
    }

    LaunchedEffect(selectedDate) { loadMessages(selectedDate) }
    LaunchedEffect(today) {
        if (selectedDate == lastToday) selectedDate = today.toString()
        lastToday = today.toString()
    }
    LaunchedEffect(initialImageUri, initialTableMd, initialTableName, sending) {
        if (sending || (initialImageUri == null && initialTableMd == null)) return@LaunchedEffect
        selectedDate = today.toString()
        if (initialImageUri != null) {
            val cached = withContext(Dispatchers.IO) { ImageUtils.cacheImage(appContext, initialImageUri) }
            if (cached != null) {
                pendingImagePath?.let { File(it).delete() }
                pendingImagePath = cached.absolutePath
                pendingTableMd = null
                pendingTableName = null
            } else {
                onNotify(context.getString(R.string.chat_image_failed))
            }
        } else {
            pendingImagePath?.let { File(it).delete() }
            pendingImagePath = null
            pendingTableMd = initialTableMd
            pendingTableName = initialTableName
        }
        onInitialAttachmentHandled()
    }
    LaunchedEffect(messages.size, sending, streamingContent.length / 40) {
        val count = messages.size + if (sending) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val cached = withContext(Dispatchers.IO) { ImageUtils.cacheImage(appContext, uri) }
                if (cached != null) {
                    pendingImagePath?.let { oldPath -> runCatching { File(oldPath).delete() } }
                    pendingImagePath = cached.absolutePath
                    pendingTableMd = null
                    pendingTableName = null
                } else {
                    onNotify(context.getString(R.string.chat_image_failed))
                }
            }
        }
    }
    val tablePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { TableFileParser.parse(appContext, uri) }
                }.onSuccess {
                    pendingTableMd = it.markdown
                    pendingTableName = it.sourceName
                    pendingImagePath?.let { oldPath -> runCatching { File(oldPath).delete() } }
                    pendingImagePath = null
                    onNotify(context.getString(R.string.chat_table_attached, it.sourceName))
                }.onFailure {
                    onNotify(context.getString(R.string.chat_table_failed))
                }
            }
        }
    }

    fun requestAssistantReply(
        requestDate: String,
        historySnapshot: List<ChatTurn>,
        displayText: String,
        tableMd: String?,
        imageData: String?,
    ) {
        sending = true
        failedTurn = null
        streamingContent = ""
        streamingReasoning = ""
        activeStreamJob?.cancel()
        activeStreamJob = scope.launch {
            try {
                val reply = LlmReviewClient.streamChatWithNazuna(
                    context = appContext,
                    history = historySnapshot,
                    userText = displayText,
                    attachedTableMd = tableMd,
                    attachedImageBase64 = imageData,
                    onMood = { mood ->
                        scope.launch(Dispatchers.Main.immediate) {
                            if (activeStreamJob?.isActive == true) liveMood = mood
                        }
                    },
                    onDelta = { content, reasoning ->
                        scope.launch(Dispatchers.Main.immediate) {
                            if (activeStreamJob?.isActive == true) {
                                streamingContent = content
                                streamingReasoning = reasoning
                            }
                        }
                    },
                )
                reply.mood?.let { liveMood = it }
                sending = false
                streamingContent = ""
                streamingReasoning = ""
                activeStreamJob = null
                val assistant = ChatMessageEntity(
                    date = requestDate,
                    role = "assistant",
                    content = reply.content,
                    reasoningContent = reply.reasoningContent,
                    attachmentLabel = "",
                    timestamp = System.currentTimeMillis(),
                )
                val assistantId = runCatching {
                    withContext(Dispatchers.IO) { dao.insertChatMessage(assistant) }
                }.getOrNull()
                if (selectedDate == requestDate) messages = messages + assistant.copy(id = assistantId ?: 0L)
                if (assistantId == null) onNotify("回复尚未保存，点击回复下方的重试。")
            } catch (cancelled: CancellationException) {
                val partialText = streamingContent.trim()
                val partialReason = streamingReasoning.trim()
                sending = false
                streamingContent = ""
                streamingReasoning = ""
                activeStreamJob = null
                if (partialText.isNotBlank()) {
                    val partial = ChatMessageEntity(
                        date = requestDate,
                        role = "assistant",
                        content = "$partialText\n\n（已手动停止生成）",
                        reasoningContent = partialReason,
                        attachmentLabel = "",
                        timestamp = System.currentTimeMillis(),
                    )
                    val savedId = runCatching {
                        withContext(NonCancellable + Dispatchers.IO) { dao.insertChatMessage(partial) }
                    }.getOrNull()
                    if (selectedDate == requestDate) messages = messages + partial.copy(id = savedId ?: 0L)
                }
                onNotify("已停止本次回复。")
                throw cancelled
            } catch (error: Exception) {
                sending = false
                streamingContent = ""
                streamingReasoning = ""
                activeStreamJob = null
                failedTurn = FailedChatTurn(
                    date = requestDate,
                    history = historySnapshot,
                    userText = displayText,
                    tableMd = tableMd,
                    imageData = imageData,
                )
                onNotify(
                    error.message?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.ai_request_failed),
                )
            }
        }
    }

    fun send() {
        if (!isToday || sending) return
        val imageFile = pendingImagePath?.let(::File)
        if (input.isBlank() && imageFile == null && pendingTableMd == null) return
        sending = true
        failedTurn = null
        val requestDate = selectedDate
        val text = input.trim()
        val tableMd = pendingTableMd
        val tableName = pendingTableName
        val historySnapshot = messages.map { ChatTurn(it.role, it.content) }
        val displayText = text.ifBlank {
            if (imageFile != null) context.getString(R.string.chat_image_only)
            else context.getString(R.string.chat_table_only)
        }
        val label = when {
            imageFile != null && !tableName.isNullOrBlank() -> "图片 · 工作表：$tableName"
            imageFile != null -> "图片"
            !tableName.isNullOrBlank() -> "工作表：$tableName"
            else -> ""
        }

        scope.launch {
            val imageData = imageFile?.let {
                withContext(Dispatchers.IO) { ImageUtils.toDataUrl(it) }
            }
            if (imageFile != null && imageData.isNullOrBlank()) {
                sending = false
                onNotify(context.getString(R.string.chat_image_failed))
                return@launch
            }
            input = ""
            pendingImagePath = null
            pendingTableMd = null
            pendingTableName = null
            imageFile?.delete()

            val userRow = ChatMessageEntity(
                date = requestDate,
                role = "user",
                content = displayText,
                reasoningContent = "",
                attachmentLabel = label,
                timestamp = System.currentTimeMillis(),
            )
            val userId = runCatching {
                withContext(Dispatchers.IO) { dao.insertChatMessage(userRow) }
            }.getOrElse {
                sending = false
                onNotify(context.getString(R.string.common_operation_failed))
                return@launch
            }
            if (selectedDate == requestDate) messages = messages + userRow.copy(id = userId)
            requestAssistantReply(requestDate, historySnapshot, displayText, tableMd, imageData)
        }
    }

    fun extractTodos(message: ChatMessageEntity) {
        if (extractingId != null || message.id in extractedIds) return
        extractingId = message.id
        scope.launch {
            val result = runCatching {
                LlmReviewClient.extractTodosFromChat(appContext, message.content)
            }
            extractingId = null
            result.onSuccess { extracted ->
                val date = today.plusDays(1).toString()
                val todos = buildList {
                    extracted.workTodos.forEach {
                        add(
                            TodoEntity(
                                title = it,
                                domain = "WORK",
                                status = "ACTIVE",
                                date = date,
                                priority = "MEDIUM",
                                firstStepHint = "从聊天里拎出来的",
                            ),
                        )
                    }
                    extracted.lifeTodos.forEach {
                        add(
                            TodoEntity(
                                title = it,
                                domain = "LIFE",
                                status = "ACTIVE",
                                date = date,
                                priority = "MEDIUM",
                                firstStepHint = "从聊天里拎出来的",
                            ),
                        )
                    }
                }
                if (todos.isEmpty()) {
                    onNotify(context.getString(R.string.chat_extract_empty))
                } else {
                    val addedCount = withContext(Dispatchers.IO) {
                        runCatching { todos.count { dao.addConfirmedReviewTodo(it) } }.getOrNull()
                    }
                    when {
                        addedCount == null -> onNotify(context.getString(R.string.common_operation_failed))
                        addedCount == 0 -> {
                            extractedIds += message.id
                            onNotify("提取到的事项都已在待办清单里，没有重复添加。")
                        }
                        else -> {
                            extractedIds += message.id
                            onNotify(context.getString(R.string.chat_extract_success, addedCount))
                        }
                    }
                }
            }.onFailure { error ->
                onNotify(
                    error.message?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.ai_request_failed),
                )
            }
        }
    }

    val persona = prefs.characterPersona
    val headerPortrait = when {
        liveMood == NazunaMood.BLUSH -> R.drawable.nazuna_face_blush
        liveMood == NazunaMood.SMUG || liveMood == NazunaMood.DISDAIN -> R.drawable.nazuna_face_smug
        sending -> R.drawable.nazuna_face_smug
        else -> R.drawable.avatar_nazuna
    }
    val headerSubtitle = if (isToday) {
        when {
            sending -> "正在屋顶组织措辞…"
            liveMood == NazunaMood.QUIET -> "天台安静陪着你"
            liveMood == NazunaMood.BLUSH -> "别盯着看，转移话题了啊"
            else -> nightPhase.chatSubtitle
        }
    } else {
        stringResource(R.string.chat_history_subtitle, formatChatDate(selectedDate))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian.copy(alpha = 0.68f))
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            ChatHeaderStrip(
                portraitRes = headerPortrait,
                speakerName = persona.name,
                subtitle = headerSubtitle,
                isToday = isToday,
                liveMood = liveMood,
                prefs = prefs,
                visible = visible,
                onOpenHistory = {
                    scope.launch {
                        historyDates = withContext(Dispatchers.IO) { dao.chatDates() }
                        historyOpen = true
                    }
                },
                onBackToday = {
                    selectedDate = today.toString()
                    onNotify(context.getString(R.string.chat_back_today_done))
                },
            )
            Spacer(Modifier.height(8.dp))

            if (loadingMessages) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = NeonRose)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    if (messages.isEmpty()) {
                        item(key = "chat-greeting") {
                            ChatGreetingCard(persona.userAddress)
                        }
                    }
                    items(messages, key = { "chat-${it.timestamp}-${it.role}-${it.id}" }) { message ->
                        if (message.id == 0L && message.role == "assistant") {
                            TextButton(onClick = {
                                scope.launch {
                                    runCatching { dao.insertChatMessage(message) }.onSuccess { id ->
                                        messages = messages.map { if (it === message) message.copy(id = id) else it }
                                        onNotify("回复已保存")
                                    }.onFailure { onNotify("保存失败，请重试。") }
                                }
                            }) { Text("回复尚未保存 · 重试", color = NeonRose) }
                        }
                        ChatBubble(
                            message = message,
                            speakerName = persona.name,
                            extracting = extractingId == message.id,
                            extracted = message.id in extractedIds,
                            onExtractTodo = { extractTodos(message) },
                        )
                    }
                    if (sending) {
                        item(key = "chat-sending") {
                            if (streamingContent.isNotBlank() || streamingReasoning.isNotBlank()) {
                                ChatBubble(
                                    message = ChatMessageEntity(
                                        id = -1L,
                                        date = selectedDate,
                                        role = "assistant",
                                        content = if (streamingContent.isBlank()) "正在思考中… ▍" else "$streamingContent ▍",
                                        reasoningContent = streamingReasoning,
                                        attachmentLabel = "",
                                        timestamp = System.currentTimeMillis(),
                                    ),
                                    speakerName = persona.name,
                                    extracting = false,
                                    extracted = true,
                                    onExtractTodo = {},
                                    showExtractAction = false,
                                )
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 1.8.dp,
                                        color = NeonRose,
                                    )
                                    Text(
                                        text = stringResource(R.string.ai_chat_thinking),
                                        color = NazunaViolet,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                    failedTurn?.takeIf { !sending && it.date == selectedDate }?.let { retry ->
                        item(key = "chat-retry") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Start,
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        requestAssistantReply(
                                            retry.date,
                                            retry.history,
                                            retry.userText,
                                            retry.tableMd,
                                            retry.imageData,
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(0.85.dp, NeonRose.copy(alpha = 0.5f)),
                                ) {
                                    Text("上一条未接上话 · 点我重试发送", color = NeonRose)
                                }
                            }
                        }
                    }
                }
            }

            val previewImage = pendingImagePath?.let(::File)
            if (previewImage != null || pendingTableMd != null) {
                ChatAttachmentPreview(
                    previewImage = previewImage,
                    pendingTableName = pendingTableName,
                    onClear = {
                        previewImage?.delete()
                        pendingImagePath = null
                        pendingTableMd = null
                        pendingTableName = null
                    },
                )
            }

            ChatComposerBar(
                input = input,
                onInputChange = { input = it },
                isToday = isToday,
                sending = sending,
                canSend = isToday && (input.isNotBlank() || pendingImagePath != null || pendingTableMd != null),
                attachMenuOpen = attachMenuOpen,
                onAttachMenuChange = { attachMenuOpen = it },
                onPickImage = {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onPickTable = {
                    tablePicker.launch(
                        arrayOf(
                            "text/csv",
                            "text/tab-separated-values",
                            "text/plain",
                            "text/markdown",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/octet-stream",
                        ),
                    )
                },
                onSend = ::send,
                onStop = { activeStreamJob?.cancel() },
            )

            if (!isToday) {
                Text(
                    text = stringResource(R.string.chat_history_readonly),
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                )
            }
        }
    }

    if (historyOpen) {
        ChatHistorySheet(
            historyDates = historyDates,
            selectedDate = selectedDate,
            onSelectDate = { date ->
                selectedDate = date
                historyOpen = false
            },
            onDismiss = { historyOpen = false },
        )
    }
}

private data class FailedChatTurn(
    val date: String,
    val history: List<ChatTurn>,
    val userText: String,
    val tableMd: String?,
    val imageData: String?,
)
