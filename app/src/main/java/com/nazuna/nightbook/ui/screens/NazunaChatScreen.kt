package com.nazuna.nightbook.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.nazuna.nightbook.data.ImageUtils
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.review.ChatTurn
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.NazunaMood
import com.nazuna.nightbook.review.NightPhase
import com.nazuna.nightbook.ui.DangerCrimson
import com.nazuna.nightbook.ui.ModelSelectorBar
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightBadge
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightCard
import com.nazuna.nightbook.ui.NightSectionHeader
import com.nazuna.nightbook.ui.ThoughtDisclosure
import com.nazuna.nightbook.ui.SurfaceElevated
import com.nazuna.nightbook.ui.VendingCyan
import com.nazuna.nightbook.ui.rememberLocalClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Deep chat surface. Messages persist in Room by local date, legacy dates are browsable, and each
 * assistant turn exposes its native reasoning without injecting a second model call.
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

    val today = rememberLocalClock().toLocalDate()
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
    val clock = rememberLocalClock()
    val nightPhase = remember(clock) { NightPhase.forHourMinute(clock.hour, clock.minute) }
    val isToday = selectedDate == today.toString()

    suspend fun loadMessages(date: String) {
        loadingMessages = true
        messages = withContext(Dispatchers.IO) { dao.chatMessagesForDate(date) }
        loadingMessages = false
    }

    LaunchedEffect(selectedDate) {
        loadMessages(selectedDate)
    }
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
                val cached = withContext(Dispatchers.IO) {
                    ImageUtils.cacheImage(appContext, uri)
                }
                if (cached != null) {
                    pendingImagePath?.let { oldPath ->
                        runCatching { File(oldPath).delete() }
                    }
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
                    pendingImagePath?.let { oldPath ->
                        runCatching { File(oldPath).delete() }
                    }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NightInk.midnight.copy(alpha = 0.72f))
            .imePadding(),
    ) {
        val persona = prefs.characterPersona
        val headerPortrait = when {
            liveMood == NazunaMood.BLUSH -> R.drawable.nazuna_face_blush
            liveMood == NazunaMood.SMUG || liveMood == NazunaMood.DISDAIN -> R.drawable.nazuna_face_smug
            sending -> R.drawable.nazuna_face_smug
            else -> R.drawable.avatar_nazuna
        }
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Image(
                    painter = painterResource(headerPortrait),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .border(
                            1.5.dp,
                            if (liveMood == NazunaMood.BLUSH) NeonRose else NazunaViolet.copy(alpha = 0.75f),
                            CircleShape,
                        ),
                )
                NightSectionHeader(
                    title = persona.name,
                    subtitle = if (isToday) {
                        when {
                            sending -> "正在屋顶组织措辞…"
                            liveMood == NazunaMood.QUIET -> "天台安静陪着你"
                            liveMood == NazunaMood.BLUSH -> "别盯着看，转移话题了啊"
                            else -> nightPhase.chatSubtitle
                        }
                    } else stringResource(R.string.chat_history_subtitle, formatChatDate(selectedDate)),
                    accent = NeonRose,
                    modifier = Modifier.weight(1f),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (isToday && liveMood != NazunaMood.NORMAL) {
                                NightBadge(liveMood.label, accent = if (liveMood == NazunaMood.BLUSH) NeonRose else VendingCyan)
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    historyDates = withContext(Dispatchers.IO) { dao.chatDates() }
                                    historyOpen = true
                                }
                            }) { Text(stringResource(R.string.chat_history), color = VendingCyan) }
                        }
                    },
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                key(visible) { ModelSelectorBar(prefs = prefs, modifier = Modifier.weight(1f)) }
                if (!isToday) {
                    TextButton(onClick = {
                        selectedDate = today.toString()
                        onNotify(context.getString(R.string.chat_back_today_done))
                    }) {
                        Text(stringResource(R.string.chat_back_today), color = NightInk.rose)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))

            if (loadingMessages) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = NightInk.rose)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    if (messages.isEmpty()) {
                        item(key = "chat-greeting") {
                            NightCard(accentStrip = NeonRose) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.nazuna_face_blush),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(CircleShape)
                                            .border(1.2.dp, NeonRose.copy(alpha = 0.65f), CircleShape),
                                    )
                                    Text(
                                        text = stringResource(R.string.ai_chat_greeting, persona.userAddress),
                                        color = NightInk.text,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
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
                            }) { Text("回复尚未保存 · 重试") }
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
                                    modifier = Modifier.padding(start = 6.dp, top = 2.dp),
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceElevated)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (previewImage != null) {
                        AsyncImage(
                            model = previewImage,
                            contentDescription = null,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = pendingTableName?.let {
                            stringResource(R.string.chat_table_preview, it)
                        } ?: stringResource(R.string.chat_image_preview),
                        color = NightInk.text,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = {
                        previewImage?.delete()
                        pendingImagePath = null
                        pendingTableMd = null
                        pendingTableName = null
                    }) {
                        Text(stringResource(R.string.quick_cancel), color = NightInk.muted)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box {
                    Surface(
                        shape = CircleShape,
                        color = NightInk.card.copy(alpha = 0.94f),
                        modifier = Modifier
                            .size(46.dp)
                            .border(1.dp, NightInk.rose.copy(alpha = 0.45f), CircleShape)
                            .clickable(enabled = isToday) { attachMenuOpen = true },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("+", color = NightInk.rose, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    DropdownMenu(
                        expanded = attachMenuOpen,
                        onDismissRequest = { attachMenuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_attach_image)) },
                            onClick = {
                                attachMenuOpen = false
                                imagePicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_attach_table)) },
                            onClick = {
                                attachMenuOpen = false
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
                        )
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(2_000) },
                    enabled = isToday && !sending,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.chat_input_hint)) },
                    minLines = 1,
                    maxLines = 4,
                    shape = RoundedCornerShape(18.dp),
                )
                if (sending) {
                    OutlinedButton(
                        onClick = { activeStreamJob?.cancel() },
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, DangerCrimson.copy(alpha = 0.7f)),
                    ) {
                        Text("停止", color = DangerCrimson)
                    }
                } else {
                    Button(
                        onClick = ::send,
                        enabled = isToday &&
                            (input.isNotBlank() || pendingImagePath != null || pendingTableMd != null),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Text(stringResource(R.string.chat_send))
                    }
                }
            }
            if (!isToday) {
                Text(
                    text = stringResource(R.string.chat_history_readonly),
                    color = NightInk.muted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
        }
    }

    if (historyOpen) {
        AlertDialog(
            onDismissRequest = { historyOpen = false },
            containerColor = NightInk.card.copy(alpha = 1f),
            title = { Text(stringResource(R.string.chat_history_title), color = NightInk.text) },
            text = {
                if (historyDates.isEmpty()) {
                    Text(stringResource(R.string.chat_history_empty), color = NightInk.muted)
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        historyDates.take(30).forEach { date ->
                            Text(
                                text = formatChatDate(date),
                                color = if (date == selectedDate) NightInk.rose else NightInk.text,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedDate = date
                                        historyOpen = false
                                    }
                                    .padding(vertical = 11.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { historyOpen = false }) {
                    Text(stringResource(R.string.quick_cancel), color = NightInk.muted)
                }
            },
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

@Composable
private fun ChatBubble(
    message: ChatMessageEntity,
    speakerName: String,
    extracting: Boolean,
    extracted: Boolean,
    onExtractTodo: () -> Unit,
    showExtractAction: Boolean = true,
) {
    val fromUser = message.role == "user"
    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (fromUser) 18.dp else 5.dp,
        bottomEnd = if (fromUser) 5.dp else 18.dp,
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
                    .padding(end = 7.dp, bottom = 2.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .border(1.dp, NazunaViolet.copy(alpha = 0.65f), CircleShape),
            )
        }
        Surface(
            modifier = Modifier.widthIn(max = 310.dp),
            shape = bubbleShape,
            color = if (fromUser) {
                NeonRose.copy(alpha = 0.22f)
            } else {
                NightInk.card.copy(alpha = 0.92f)
            },
            border = BorderStroke(
                0.9.dp,
                if (fromUser) {
                    Brush.horizontalGradient(listOf(NeonRose.copy(alpha = 0.55f), NazunaViolet.copy(alpha = 0.4f)))
                } else {
                    Brush.horizontalGradient(listOf(NazunaViolet.copy(alpha = 0.55f), VendingCyan.copy(alpha = 0.28f)))
                },
            ),
        ) {
            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                if (!fromUser) {
                    Text(
                        text = speakerName,
                        color = NeonRose,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                        ),
                    )
                    Spacer(Modifier.height(3.dp))
                }
                if (message.attachmentLabel.isNotBlank()) {
                    Text(
                        text = message.attachmentLabel,
                        color = VendingCyan,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    text = message.content,
                    color = NightInk.text,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                )
                if (!fromUser) {
                    ThoughtDisclosure(text = message.reasoningContent)
                    if (showExtractAction) {
                        TextButton(
                            onClick = onExtractTodo,
                            enabled = !extracting && !extracted,
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Text(
                                text = when {
                                    extracted -> stringResource(R.string.chat_extracted)
                                    extracting -> stringResource(R.string.chat_extracting)
                                    else -> stringResource(R.string.chat_extract_todo)
                                },
                                color = if (extracted) NightInk.muted else NightInk.healthy,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatChatDate(date: String): String = runCatching {
    LocalDate.parse(date).format(
        DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE),
    )
}.getOrDefault(date)
