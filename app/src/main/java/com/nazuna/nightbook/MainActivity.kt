package com.nazuna.nightbook

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.BiweeklyManager
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.data.ImageUtils
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.NightPhase
import com.nazuna.nightbook.review.RecognizedBill
import com.nazuna.nightbook.review.ReviewRunResult
import com.nazuna.nightbook.review.ReviewScheduler
import com.nazuna.nightbook.review.SleepRoomHelper
import com.nazuna.nightbook.review.SummaryScheduler
import com.nazuna.nightbook.service.NightNotificationListener
import com.nazuna.nightbook.service.NightWatchService
import com.nazuna.nightbook.ui.BeerGold
import com.nazuna.nightbook.ui.BgObsidian
import com.nazuna.nightbook.ui.BillImageDialog
import com.nazuna.nightbook.ui.MidnightSkyBackdrop
import com.nazuna.nightbook.ui.NazunaViolet
import com.nazuna.nightbook.ui.NeonRose
import com.nazuna.nightbook.ui.NightbookSlotImage
import com.nazuna.nightbook.ui.NightbookTheme
import com.nazuna.nightbook.ui.QuickBillDialog
import com.nazuna.nightbook.ui.QuickCommandSheet
import com.nazuna.nightbook.ui.SleepRoomOverlay
import com.nazuna.nightbook.ui.components.ChoiceSheetAction
import com.nazuna.nightbook.ui.components.MainTab
import com.nazuna.nightbook.ui.components.NeonNotice
import com.nazuna.nightbook.ui.components.NightBottomDock
import com.nazuna.nightbook.ui.components.NightBusyDialog
import com.nazuna.nightbook.ui.components.NightChoiceSheet
import com.nazuna.nightbook.ui.components.NightTopBar
import com.nazuna.nightbook.ui.components.NightTopNotice
import com.nazuna.nightbook.ui.rememberLocalClock
import com.nazuna.nightbook.ui.screens.HomeScreen
import com.nazuna.nightbook.ui.screens.NazunaChatScreen
import com.nazuna.nightbook.ui.screens.NotesScreen
import com.nazuna.nightbook.ui.screens.PhasedReviewSheet
import com.nazuna.nightbook.ui.screens.RecordsScreen
import com.nazuna.nightbook.ui.screens.SettingsScreen
import com.nazuna.nightbook.ui.screens.TodoEditorDialog
import com.nazuna.nightbook.widget.NightbookWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private var quickExpenseRequested by mutableStateOf(false)
    private var quickBillSeed by mutableStateOf("")
    private var quickBillLaunchToken by mutableLongStateOf(0L)
    private var reviewFailureReason by mutableStateOf<String?>(null)
    private var reviewCatchUpRunning by mutableStateOf(false)
    private var permissionRefreshTick by mutableIntStateOf(0)
    private var neonNotice by mutableStateOf<NeonNotice?>(null)
    private var requestedTabOrdinal by mutableStateOf<Int?>(null)
    private var billImageUri by mutableStateOf<Uri?>(null)
    private var billImageChannel by mutableStateOf("")
    private var billCrop by mutableStateOf<ClosedFloatingPointRange<Float>>(0f..1f)
    private var billCandidates by mutableStateOf<List<RecognizedBill>>(emptyList())
    private var billImageError by mutableStateOf<String?>(null)
    private var stageReviewRequestToken by mutableIntStateOf(0)
    private var manualReviewRunning by mutableStateOf(false)
    private var recognizingImage by mutableStateOf(false)
    private var imageRecognitionJob: Job? = null
    private var phaseReview by mutableStateOf<PhaseReviewInput?>(null)
    private var chatAttachment by mutableStateOf<ChatAttachment?>(null)
    private var ledgerInboxRequest by mutableIntStateOf(0)
    private var quickBillPrefill by mutableStateOf<RecognizedBill?>(null)
    private var quickBillHint by mutableStateOf("")
    private var quickBillTitle by mutableStateOf<String?>(null)
    private var quickBillChannel by mutableStateOf("")
    private var newTodoOpen by mutableStateOf(false)
    private var imageChoiceUri by mutableStateOf<Uri?>(null)
    private var tableChoiceMd by mutableStateOf<String?>(null)
    private var tableChoiceName by mutableStateOf<String?>(null)
    private var tableParsing by mutableStateOf(false)
    private var sleepRoomOpen by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        requestMediaPermissionIfNeeded()
        startNightWatch()
    }

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    private val imagePicker = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) imageChoiceUri = uri
    }

    private val tablePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            tableParsing = true
            lifecycleScope.launch {
                val parsed = runCatching {
                    withContext(Dispatchers.IO) {
                        TableFileParser.parse(applicationContext, uri)
                    }
                }
                tableParsing = false
                parsed.onSuccess {
                    tableChoiceMd = it.markdown
                    tableChoiceName = it.sourceName
                    if (it.truncated) showNotice(it.importNotice(it.sourceName))
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    showNotice(listOfNotNull(getString(R.string.table_parse_failed), error.message).joinToString(" "))
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            quickExpenseRequested = savedInstanceState.getBoolean(STATE_QUICK_EXPENSE, false)
            quickBillSeed = savedInstanceState.getString(STATE_QUICK_BILL_SEED).orEmpty()
            quickBillLaunchToken = savedInstanceState.getLong(STATE_QUICK_BILL_TOKEN, 0L)
            savedInstanceState.getBundle("billImage")?.let { state ->
                billImageUri = state.getString("uri")?.let(Uri::parse)
                billImageChannel = state.getString("channel").orEmpty()
                billCrop = state.getFloat("cropStart", 0f)..state.getFloat("cropEnd", 1f)
                @Suppress("DEPRECATION")
                quickBillPrefill = state.getSerializable("prefill") as? RecognizedBill
                quickBillChannel = state.getString("draftChannel").orEmpty()
                quickBillTitle = state.getString("title")
            }
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        refreshReviewState()
        setContent {
            NightbookTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    NightbookApp()
                    phaseReview?.let { review ->
                        PhasedReviewSheet(
                            onClose = { phaseReview = null },
                            onNotify = ::showNotice,
                            initialTableMd = review.tableMd,
                            initialTableName = review.tableName,
                        )
                    }

                    if (quickExpenseRequested) {
                        key(quickBillLaunchToken) {
                            QuickBillDialog(
                                title = quickBillTitle ?: stringResource(R.string.quick_title),
                                initialSeed = quickBillSeed,
                                initialBill = quickBillPrefill,
                                initialHint = quickBillHint,
                                sourceChannel = quickBillChannel.ifBlank {
                                    stringResource(R.string.quick_channel)
                                },
                                screenshotUri = billImageUri?.toString(),
                                onRetryImage = billImageUri?.let { uri ->
                                    { quickExpenseRequested = false; prepareBillImage(uri, billImageChannel, reset = false) }
                                },
                                onDismiss = {
                                    billImageUri = null
                                    quickExpenseRequested = false
                                    quickBillSeed = ""
                                    quickBillPrefill = null
                                    quickBillHint = ""
                                    quickBillTitle = null
                                    quickBillChannel = ""
                                },
                                onNotify = ::showNotice,
                            )
                        }
                    }

                    if (billImageUri != null && !recognizingImage && !quickExpenseRequested) {
                        val uri = requireNotNull(billImageUri)
                        BillImageDialog(
                            uri = uri,
                            crop = billCrop,
                            candidates = billCandidates,
                            error = billImageError,
                            onCrop = { billCrop = it; billCandidates = emptyList() },
                            onDismiss = { billImageUri = null; billCandidates = emptyList() },
                            onRecognize = {
                                startImageRecognition(uri, getString(R.string.screenshot_confirm_title), billImageChannel)
                            },
                            onChoose = { candidate ->
                                openQuickBill(
                                    prefill = candidate,
                                    channel = billImageChannel,
                                    title = getString(R.string.screenshot_confirm_title),
                                )
                            },
                        )
                    }

                    if (recognizingImage) {
                        NightBusyDialog(
                            title = stringResource(R.string.screenshot_analyzing_title),
                            message = stringResource(R.string.screenshot_analyzing),
                            accent = NeonRose,
                            onCancel = ::cancelImageRecognition,
                        )
                    }

                    if (tableParsing) {
                        NightBusyDialog(
                            title = stringResource(R.string.table_parsing_title),
                            message = stringResource(R.string.table_parsing_message),
                            accent = NazunaViolet,
                        )
                    }

                    imageChoiceUri?.let { uri ->
                        NightChoiceSheet(
                            title = stringResource(R.string.image_choice_title),
                            subtitle = "选择把这张图片交给七草荠的方式",
                            actions = listOf(
                                ChoiceSheetAction(
                                    icon = Icons.Outlined.Forum,
                                    title = stringResource(R.string.image_send_to_chat),
                                    subtitle = "作为附件发送至彻夜对话",
                                    accent = NeonRose,
                                    onClick = {
                                        openChat(ChatAttachment(imageUri = uri))
                                        imageChoiceUri = null
                                    },
                                ),
                                ChoiceSheetAction(
                                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                    title = stringResource(R.string.image_recognize_bill),
                                    subtitle = "裁剪并识别金额、商户与支付状态",
                                    accent = BeerGold,
                                    onClick = {
                                        imageChoiceUri = null
                                        prepareBillImage(uri, getString(R.string.image_local_channel))
                                    },
                                ),
                            ),
                            onDismiss = { imageChoiceUri = null },
                        )
                    }

                    tableChoiceMd?.let { markdown ->
                        val name = tableChoiceName.orEmpty()
                        NightChoiceSheet(
                            title = stringResource(R.string.table_choice_title),
                            subtitle = stringResource(R.string.table_choice_name, name),
                            actions = listOf(
                                ChoiceSheetAction(
                                    icon = Icons.Outlined.Forum,
                                    title = stringResource(R.string.table_send_to_chat),
                                    subtitle = "带入对话窗口自由追问分析",
                                    accent = NeonRose,
                                    onClick = {
                                        openChat(ChatAttachment(tableMd = markdown, tableName = name))
                                        tableChoiceMd = null
                                        tableChoiceName = null
                                    },
                                ),
                                ChoiceSheetAction(
                                    icon = Icons.Outlined.AutoAwesome,
                                    title = stringResource(R.string.table_send_to_phase),
                                    subtitle = "直接生成结构化工作表复盘与待办",
                                    accent = NazunaViolet,
                                    onClick = {
                                        phaseReview = PhaseReviewInput(
                                            tableMd = markdown,
                                            tableName = name,
                                        )
                                        tableChoiceMd = null
                                        tableChoiceName = null
                                    },
                                ),
                            ),
                            onDismiss = {
                                tableChoiceMd = null
                                tableChoiceName = null
                            },
                        )
                    }

                    if (newTodoOpen) {
                        TodoEditorDialog(
                            existing = null,
                            date = LocalDate.now().toString(),
                            initialDomain = "WORK",
                            onDismiss = { newTodoOpen = false },
                            onNotify = ::showNotice,
                        )
                    }

                    if (phaseReview != null) {
                        NightTopNotice(
                            notice = neonNotice,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
        if (savedInstanceState == null) handleIncomingIntent(intent)
        requestStartupPermissions()
    }

    override fun onStart() {
        super.onStart()
        startNightWatch()
        NightNotificationListener.ensureConnected(applicationContext)
        SummaryScheduler.scheduleNext(applicationContext)
        refreshReviewState()
        lifecycleScope.launch {
            runCatching { BiweeklyManager.checkAndRunAutoCleanup(applicationContext) }
                .onFailure { Log.w(TAG, "Biweekly retention check failed", it) }
        }
    }

    override fun onResume() {
        super.onResume()
        permissionRefreshTick++
        SummaryScheduler.scheduleNext(applicationContext)
        NightbookWidgetProvider.requestUpdate(applicationContext)
        val prefs = AppPrefs(applicationContext)
        if (prefs.sleepRoomActive) {
            val now = System.currentTimeMillis()
            val elapsedMin = (now - prefs.sleepRoomStartedAt) / 60_000L
            val hour = java.time.LocalTime.now().hour
            if (elapsedMin >= 20L && hour in 5..13) {
                val snoozed = prefs.sleepSnoozedCount
                val mins = prefs.exitSleepRoom(now)
                sleepRoomOpen = false
                NightbookWidgetProvider.requestUpdate(applicationContext)
                if (mins >= 20) showNotice(SleepRoomHelper.formatSleepFeedback(mins, snoozed))
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_QUICK_EXPENSE, quickExpenseRequested)
        outState.putString(STATE_QUICK_BILL_SEED, quickBillSeed)
        outState.putLong(STATE_QUICK_BILL_TOKEN, quickBillLaunchToken)
        if (billImageUri != null) outState.putBundle("billImage", Bundle().apply {
            putString("uri", billImageUri.toString())
            putString("channel", billImageChannel)
            putFloat("cropStart", billCrop.start)
            putFloat("cropEnd", billCrop.endInclusive)
            putSerializable("prefill", quickBillPrefill)
            putString("draftChannel", quickBillChannel)
            putString("title", quickBillTitle)
        })
        super.onSaveInstanceState(outState)
    }

    @Composable
    private fun NightbookApp() {
        val context = LocalContext.current
        val focusManager = LocalFocusManager.current
        val prefs = remember(context) { AppPrefs(context.applicationContext) }
        val pageStates = rememberSaveableStateHolder()
        var selectedTabIndex by rememberSaveable { mutableIntStateOf(MainTab.HOME.ordinal) }
        var settingsOpen by rememberSaveable { mutableStateOf(false) }
        var quickMenuOpen by rememberSaveable { mutableStateOf(false) }
        var chatVisited by rememberSaveable { mutableStateOf(false) }
        var imageRevision by rememberSaveable { mutableIntStateOf(0) }
        val tabs = MainTab.entries
        val selected = tabs[selectedTabIndex.coerceIn(tabs.indices)]
        val chatVisible = !settingsOpen && selected == MainTab.CHAT

        fun selectTab(tab: MainTab) {
            if (selected != tab || settingsOpen) focusManager.clearFocus(force = true)
            settingsOpen = false
            selectedTabIndex = tab.ordinal
            if (tab == MainTab.CHAT) chatVisited = true
            if (tab == MainTab.HOME) refreshReviewState()
        }

        LaunchedEffect(requestedTabOrdinal) {
            val target = requestedTabOrdinal ?: return@LaunchedEffect
            selectTab(tabs[target.coerceIn(tabs.indices)])
            requestedTabOrdinal = null
        }
        BackHandler(enabled = settingsOpen || selected != MainTab.HOME) {
            if (settingsOpen) {
                focusManager.clearFocus(force = true)
                settingsOpen = false
            } else {
                selectTab(MainTab.HOME)
            }
        }

        val notice = neonNotice
        LaunchedEffect(notice?.id) {
            val current = notice ?: return@LaunchedEffect
            delay(2_600L)
            if (neonNotice?.id == current.id) neonNotice = null
        }

        val clock = rememberLocalClock()
        val nightPhase = remember(clock) { NightPhase.forHourMinute(clock.hour, clock.minute) }

        Box(Modifier.fillMaxSize().background(BgObsidian)) {
            NightbookSlotImage(
                slot = ImageSlot.BACKGROUND,
                prefs = prefs,
                contentDescription = null,
                modifier = Modifier.matchParentSize().alpha(nightPhase.backdropAlpha * 0.72f),
                contentScale = ContentScale.Crop,
                revision = imageRevision,
            )
            MidnightSkyBackdrop(Modifier.matchParentSize(), phase = nightPhase)
            if (settingsOpen) {
                SettingsScreen(
                    permissionRefreshTick = permissionRefreshTick,
                    onNotify = ::showNotice,
                    onArtChanged = { imageRevision++ },
                    onBack = {
                        focusManager.clearFocus(force = true)
                        settingsOpen = false
                    },
                    onOpenScreenshotInbox = {
                        ledgerInboxRequest++
                        selectTab(MainTab.BILLS)
                    },
                )
            } else {
                Column(Modifier.fillMaxSize()) {
                    NightTopBar(
                        tab = selected,
                        phase = nightPhase,
                        sleepBarrierActive = prefs.sleepRoomActive,
                        prefs = prefs,
                        imageRevision = imageRevision,
                        onOpenSleepRoom = { openSleepRoom() },
                        onOpenSettings = {
                            focusManager.clearFocus(force = true)
                            settingsOpen = true
                        },
                    )
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (chatVisited || chatVisible) {
                            val attachment = chatAttachment
                            // Keep an in-flight reply and its draft alive across tab changes.
                            Box(Modifier.matchParentSize().layout { measurable, constraints ->
                                val chat = measurable.measure(constraints)
                                layout(chat.width, chat.height) { if (chatVisible) chat.placeRelative(0, 0) }
                            }) {
                                NazunaChatScreen(
                                    onNotify = ::showNotice,
                                    visible = chatVisible,
                                    initialImageUri = attachment?.imageUri,
                                    initialTableMd = attachment?.tableMd,
                                    initialTableName = attachment?.tableName,
                                    onInitialAttachmentHandled = {
                                        if (chatAttachment === attachment) chatAttachment = null
                                    },
                                )
                            }
                        }
                        if (!chatVisible) pageStates.SaveableStateProvider(selected.name) {
                            when (selected) {
                                MainTab.HOME -> HomeScreen(
                                    reviewFailureReason = reviewFailureReason,
                                    reviewCatchUpRunning = reviewCatchUpRunning,
                                    onRetryReview = ::retryReview,
                                    onNotify = ::showNotice,
                                    onOpenChat = { openChat() },
                                    manualReviewRunning = manualReviewRunning,
                                    onOpenPhaseReview = { phaseReview = PhaseReviewInput() },
                                    onRunDailyReview = { runManualReview(null) },
                                    onOpenReviewHistory = ::openReviewHistory,
                                    onOpenSleepRoom = { openSleepRoom() },
                                )
                                MainTab.BILLS -> RecordsScreen(
                                    onNotify = ::showNotice,
                                    inboxRequest = ledgerInboxRequest,
                                    onInboxRequestHandled = { ledgerInboxRequest = 0 },
                                    onOpenScreenshot = { uri -> prepareBillImage(uri, getString(R.string.screenshot_channel)) },
                                )
                                MainTab.NOTES -> NotesScreen(
                                    manualReviewRunning = manualReviewRunning,
                                    onManualReview = ::runManualReview,
                                    onOpenPhaseReview = { phaseReview = PhaseReviewInput() },
                                    onNotify = ::showNotice,
                                    reviewRequest = stageReviewRequestToken,
                                    onReviewRequestHandled = { stageReviewRequestToken = 0 },
                                )
                                MainTab.CHAT -> Unit
                            }
                        }
                    }
                    NightBottomDock(
                        selected = selected,
                        onSelect = ::selectTab,
                        onQuickAdd = { quickMenuOpen = true },
                    )
                }
            }
            if (quickMenuOpen) {
                QuickCommandSheet(
                    onUploadImage = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onUploadTable = {
                        tablePicker.launch(arrayOf(
                            "text/csv", "text/tab-separated-values", "text/plain", "text/markdown",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream",
                        ))
                    },
                    onQuickBill = { openQuickBill() },
                    onNewTodo = { newTodoOpen = true },
                    onDismiss = { quickMenuOpen = false },
                )
            }
            if (sleepRoomOpen) {
                SleepRoomOverlay(
                    prefs = prefs,
                    onMinimize = { sleepRoomOpen = false },
                    onExitSleep = ::exitSleepRoom,
                )
            }
            NightTopNotice(
                notice = notice,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
    }

    private fun openChat(attachment: ChatAttachment? = null) {
        if (attachment != null) chatAttachment = attachment
        phaseReview = null
        requestedTabOrdinal = MainTab.CHAT.ordinal
    }

    private fun openReviewHistory() {
        stageReviewRequestToken++
        requestedTabOrdinal = MainTab.NOTES.ordinal
    }

    private fun showNotice(text: String) {
        neonNotice = NeonNotice(id = System.nanoTime(), text = text)
    }

    private fun refreshReviewState() {
        val prefs = AppPrefs(applicationContext)
        reviewFailureReason = if (prefs.reviewFailed) {
            prefs.reviewFailureReason.ifBlank {
                getString(R.string.review_retry_unknown_reason)
            }
        } else {
            null
        }
    }

    private fun runManualReview(table: TableFileParser.ParsedTable?) {
        if (manualReviewRunning) return
        manualReviewRunning = true
        lifecycleScope.launch {
            try {
                val result = ReviewScheduler.runManual(applicationContext, table)
                val message = when (result) {
                    ReviewRunResult.Success -> getString(R.string.records_review_success)
                    ReviewRunResult.Busy -> getString(R.string.review_retry_busy)
                    is ReviewRunResult.Failure -> getString(R.string.records_review_failed_prefix) + result.reason
                }
                showNotice(message)
                if (table == null) refreshReviewState()
            } finally {
                manualReviewRunning = false
            }
        }
    }

    private fun retryReview() {
        if (reviewCatchUpRunning) return
        reviewCatchUpRunning = true
        lifecycleScope.launch {
            val message = try {
                val catchUp = SummaryScheduler.runDueWithResult(applicationContext, manualCatchUp = true)
                when {
                    catchUp.actionableCount > 0 && catchUp.failures == 0 ->
                        getString(R.string.review_retry_success)
                    catchUp.actionableCount > 0 ->
                        getString(
                            R.string.review_retry_failed,
                            catchUp.lastFailureReason.ifBlank { getString(R.string.review_retry_unknown_reason) },
                        )
                    else -> when (val result = ReviewScheduler.runManual(applicationContext)) {
                        ReviewRunResult.Success -> getString(R.string.review_retry_success)
                        ReviewRunResult.Busy -> getString(R.string.review_retry_busy)
                        is ReviewRunResult.Failure -> getString(R.string.review_retry_failed, result.reason)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Manual review retry crashed", error)
                getString(R.string.review_retry_failed, getString(R.string.review_retry_unknown_reason))
            }
            reviewCatchUpRunning = false
            refreshReviewState()
            showNotice(message)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        consumeSharedImage(intent)?.let { uri ->
            prepareBillImage(uri, getString(R.string.share_image_channel))
            return
        }
        consumeBillLaunchIntent(intent)?.let { launch ->
            openQuickBill(seed = launch.seed)
            return
        }
        handleActionIntent(intent)
    }

    private fun consumeSharedImage(intent: Intent): Uri? {
        if (intent.action != Intent.ACTION_SEND) return null
        if (intent.type?.startsWith("image/") != true) return null
        val uri = intent.clipData
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.uri
            ?: @Suppress("DEPRECATION")
            (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
        intent.clipData = null
        intent.removeExtra(Intent.EXTRA_STREAM)
        return uri
    }

    private fun consumeBillLaunchIntent(intent: Intent?): InitialBillDraft? {
        if (intent == null) return null
        if (intent.getBooleanExtra(EXTRA_QUICK_EXPENSE, false)) {
            intent.removeExtra(EXTRA_QUICK_EXPENSE)
            return InitialBillDraft("")
        }
        if (intent.action != Intent.ACTION_SEND) return null
        if (intent.type?.startsWith("text/") != true) return null

        val directText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        val clipText = intent.clipData
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
        val shared = (directText ?: clipText)
            ?.trim()
            ?.take(MAX_SHARED_BILL_CHARS)
            .orEmpty()
        if (shared.isBlank()) return null
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.clipData = null
        return InitialBillDraft(shared)
    }

    private fun handleActionIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_STAGE_REVIEW -> {
                quickExpenseRequested = false
                openReviewHistory()
                phaseReview = PhaseReviewInput()
            }

            ACTION_CHAT -> {
                quickExpenseRequested = false
                sleepRoomOpen = false
                openChat()
            }

            ACTION_SLEEP_ROOM -> {
                quickExpenseRequested = false
                openSleepRoom()
            }

            ACTION_RECOGNIZE_SCREENSHOT -> {
                val raw = intent.getStringExtra(EXTRA_SCREENSHOT_URI)
                intent.removeExtra(EXTRA_SCREENSHOT_URI)
                if (raw.isNullOrBlank()) {
                    showNotice(getString(R.string.screenshot_uri_missing))
                    return
                }
                val uri = runCatching { Uri.parse(raw) }.getOrNull()
                if (uri == null) {
                    showNotice(getString(R.string.screenshot_uri_missing))
                    return
                }
                prepareBillImage(uri, getString(R.string.screenshot_channel))
            }
        }
    }

    private fun openQuickBill(
        seed: String = "",
        prefill: RecognizedBill? = null,
        hint: String = "",
        title: String? = null,
        channel: String = "",
    ) {
        if (prefill == null) billImageUri = null
        quickBillSeed = seed
        quickBillPrefill = prefill
        quickBillHint = hint
        quickBillTitle = title
        quickBillChannel = channel
        quickExpenseRequested = true
        quickBillLaunchToken++
        phaseReview = null
    }

    private fun prepareBillImage(uri: Uri, channel: String, reset: Boolean = true) {
        cancelImageRecognition()
        quickExpenseRequested = false
        billImageUri = uri
        billImageChannel = channel
        billImageError = null
        billCandidates = emptyList()
        if (reset) billCrop = 0f..1f
    }

    private fun startImageRecognition(
        uri: Uri,
        title: String,
        channel: String,
    ) {
        imageRecognitionJob?.cancel()
        phaseReview = null
        quickExpenseRequested = false
        imageChoiceUri = null
        recognizingImage = true
        imageRecognitionJob = lifecycleScope.launch {
            try {
                val dataUrl = withContext(Dispatchers.IO) {
                    ImageUtils.toDataUrl(applicationContext, uri, billCrop)
                }
                if (dataUrl.isNullOrBlank()) {
                    recognizingImage = false
                    billImageError = getString(R.string.screenshot_no_data)
                    return@launch
                }
                billCandidates = LlmReviewClient.recognizeBillFromImage(applicationContext, dataUrl)
                recognizingImage = false
                if (billCandidates.size == 1 && billCandidates.first().status == "PAID") {
                    openQuickBill(prefill = billCandidates.first(), title = title, channel = channel)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                recognizingImage = false
                billImageError = error.message?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.screenshot_recognize_failed)
            }
        }
    }

    private fun cancelImageRecognition() {
        imageRecognitionJob?.cancel()
        imageRecognitionJob = null
        recognizingImage = false
    }

    private fun requestStartupPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestMediaPermissionIfNeeded()
        }
    }

    private fun requestMediaPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val full = checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) ==
                PackageManager.PERMISSION_GRANTED
            val partial = checkSelfPermission(
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            ) == PackageManager.PERMISSION_GRANTED
            if (!full && !partial) {
                mediaPermissionLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES)
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                mediaPermissionLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES)
            }
        } else if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            mediaPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    private fun openSleepRoom() {
        val prefs = AppPrefs(applicationContext)
        val newlyEntered = !prefs.sleepRoomActive
        if (newlyEntered) prefs.enterSleepRoom()
        sleepRoomOpen = true
        lifecycleScope.launch(Dispatchers.IO) {
            val snoozed = if (newlyEntered) {
                NightNotificationListener.snoozeStandingWorkNotifications(applicationContext)
            } else 0
            NightbookWidgetProvider.requestUpdate(applicationContext)
            if (snoozed > 0) {
                withContext(Dispatchers.Main) {
                    showNotice("陪睡屋已开启，顺手按住了 $snoozed 条工作通知。")
                }
            }
        }
    }

    private fun exitSleepRoom() {
        val prefs = AppPrefs(applicationContext)
        val snoozed = prefs.sleepSnoozedCount
        val mins = prefs.exitSleepRoom()
        sleepRoomOpen = false
        NightbookWidgetProvider.requestUpdate(applicationContext)
        showNotice(
            if (mins >= 20) SleepRoomHelper.formatSleepFeedback(mins, snoozed)
            else "已退出陪睡屋，夜间结界已解除。",
        )
    }

    private fun startNightWatch() {
        try {
            NightWatchService.start(this)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to start the night watch foreground service", error)
        }
    }

    companion object {
        const val EXTRA_QUICK_EXPENSE = "com.nazuna.nightbook.extra.QUICK_EXPENSE"
        const val ACTION_STAGE_REVIEW = "com.nazuna.nightbook.action.STAGE_REVIEW"
        const val ACTION_CHAT = "com.nazuna.nightbook.action.CHAT"
        const val ACTION_SLEEP_ROOM = "com.nazuna.nightbook.action.SLEEP_ROOM"
        const val ACTION_RECOGNIZE_SCREENSHOT =
            "com.nazuna.nightbook.action.RECOGNIZE_SCREENSHOT"
        const val EXTRA_SCREENSHOT_URI = "com.nazuna.nightbook.extra.SCREENSHOT_URI"
        private const val STATE_QUICK_EXPENSE = "quickExpenseDialogOpen"
        private const val STATE_QUICK_BILL_SEED = "quickBillSeed"
        private const val STATE_QUICK_BILL_TOKEN = "quickBillLaunchToken"
        private const val MAX_SHARED_BILL_CHARS = 1_200
    }
}

private const val TAG = "MainActivity"

private data class InitialBillDraft(val seed: String)

private data class ChatAttachment(
    val imageUri: Uri? = null,
    val tableMd: String? = null,
    val tableName: String? = null,
)

private data class PhaseReviewInput(val tableMd: String? = null, val tableName: String? = null)
