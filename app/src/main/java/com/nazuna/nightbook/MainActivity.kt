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
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.BiweeklyManager
import com.nazuna.nightbook.data.ImageSlot
import com.nazuna.nightbook.data.ImageUtils
import com.nazuna.nightbook.data.TableFileParser
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.RecognizedBill
import com.nazuna.nightbook.review.ReviewRunResult
import com.nazuna.nightbook.review.ReviewScheduler
import com.nazuna.nightbook.review.SummaryScheduler
import com.nazuna.nightbook.service.NightNotificationListener
import com.nazuna.nightbook.service.NightWatchService
import com.nazuna.nightbook.ui.ExpandableActionMenu
import com.nazuna.nightbook.ui.NightInk
import com.nazuna.nightbook.ui.NightbookSlotImage
import com.nazuna.nightbook.ui.NightbookTheme
import com.nazuna.nightbook.ui.QuickBillDialog
import com.nazuna.nightbook.ui.screens.HomeScreen
import com.nazuna.nightbook.ui.screens.NazunaChatScreen
import com.nazuna.nightbook.ui.screens.PhasedReviewSheet
import com.nazuna.nightbook.ui.screens.RecordsScreen
import com.nazuna.nightbook.ui.screens.SettingsScreen
import com.nazuna.nightbook.ui.screens.TodoEditorDialog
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
    private var stageReviewRequestToken by mutableIntStateOf(0)
    private var recognizingImage by mutableStateOf(false)
    private var imageRecognitionJob: Job? = null
    private var aiSurface by mutableStateOf<AiSurface?>(null)
    private var quickBillPrefill by mutableStateOf<RecognizedBill?>(null)
    private var quickBillHint by mutableStateOf("")
    private var quickBillTitle by mutableStateOf<String?>(null)
    private var quickBillChannel by mutableStateOf("")
    private var newTodoOpen by mutableStateOf(false)
    private var imageChoiceUri by mutableStateOf<Uri?>(null)
    private var tableChoiceMd by mutableStateOf<String?>(null)
    private var tableChoiceName by mutableStateOf<String?>(null)
    private var tableParsing by mutableStateOf(false)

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
                }.onFailure {
                    showNotice(getString(R.string.table_parse_failed))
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
                    val hidesPlusMenu = aiSurface != null || quickExpenseRequested ||
                        recognizingImage || newTodoOpen || imageChoiceUri != null ||
                        tableChoiceMd != null || tableParsing
                    ExpandableActionMenu(
                        visible = !hidesPlusMenu,
                        onUploadImage = {
                            imagePicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly,
                                ),
                            )
                        },
                        onUploadTable = {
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
                        onQuickBill = { openQuickBill() },
                        onNewTodo = { newTodoOpen = true },
                    )

                    when (val surface = aiSurface) {
                        is AiSurface.Chat -> NazunaChatScreen(
                            onClose = { aiSurface = null },
                            onNotify = ::showNotice,
                            initialImageUri = surface.imageUri,
                            initialTableMd = surface.tableMd,
                            initialTableName = surface.tableName,
                        )

                        is AiSurface.Phase -> PhasedReviewSheet(
                            onClose = { aiSurface = null },
                            onNotify = ::showNotice,
                            initialTableMd = surface.tableMd,
                            initialTableName = surface.tableName,
                        )

                        null -> Unit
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
                                onDismiss = {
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

                    if (recognizingImage) {
                        AlertDialog(
                            onDismissRequest = ::cancelImageRecognition,
                            containerColor = NightInk.card.copy(alpha = 1f),
                            title = {
                                Text(
                                    text = stringResource(R.string.screenshot_analyzing_title),
                                    color = NightInk.text,
                                )
                            },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        color = NightInk.rose,
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = stringResource(R.string.screenshot_analyzing),
                                        color = NightInk.muted,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = ::cancelImageRecognition) {
                                    Text(stringResource(R.string.quick_cancel))
                                }
                            },
                        )
                    }

                    if (tableParsing) {
                        AlertDialog(
                            onDismissRequest = {},
                            containerColor = NightInk.card.copy(alpha = 1f),
                            title = { Text(stringResource(R.string.table_parsing_title), color = NightInk.text) },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        color = NightInk.work,
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = stringResource(R.string.table_parsing_message),
                                        color = NightInk.muted,
                                    )
                                }
                            },
                            confirmButton = {},
                        )
                    }

                    imageChoiceUri?.let { uri ->
                        AlertDialog(
                            onDismissRequest = { imageChoiceUri = null },
                            containerColor = NightInk.card.copy(alpha = 1f),
                            title = { Text(stringResource(R.string.image_choice_title), color = NightInk.text) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            aiSurface = AiSurface.Chat(imageUri = uri)
                                            imageChoiceUri = null
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(stringResource(R.string.image_send_to_chat))
                                    }
                                    Button(
                                        onClick = {
                                            imageChoiceUri = null
                                            startImageRecognition(
                                                uri = uri,
                                                title = getString(R.string.screenshot_confirm_title),
                                                channel = getString(R.string.image_local_channel),
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(stringResource(R.string.image_recognize_bill))
                                    }
                                }
                            },
                            confirmButton = {},
                            dismissButton = {
                                TextButton(onClick = { imageChoiceUri = null }) {
                                    Text(stringResource(R.string.quick_cancel))
                                }
                            },
                        )
                    }

                    tableChoiceMd?.let { markdown ->
                        val name = tableChoiceName.orEmpty()
                        AlertDialog(
                            onDismissRequest = {
                                tableChoiceMd = null
                                tableChoiceName = null
                            },
                            containerColor = NightInk.card.copy(alpha = 1f),
                            title = { Text(stringResource(R.string.table_choice_title), color = NightInk.text) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(R.string.table_choice_name, name),
                                        color = NightInk.muted,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Button(
                                        onClick = {
                                            aiSurface = AiSurface.Chat(
                                                tableMd = markdown,
                                                tableName = name,
                                            )
                                            tableChoiceMd = null
                                            tableChoiceName = null
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(stringResource(R.string.table_send_to_chat))
                                    }
                                    Button(
                                        onClick = {
                                            aiSurface = AiSurface.Phase(
                                                tableMd = markdown,
                                                tableName = name,
                                            )
                                            tableChoiceMd = null
                                            tableChoiceName = null
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(stringResource(R.string.table_send_to_phase))
                                    }
                                }
                            },
                            confirmButton = {},
                            dismissButton = {
                                TextButton(onClick = {
                                    tableChoiceMd = null
                                    tableChoiceName = null
                                }) {
                                    Text(stringResource(R.string.quick_cancel))
                                }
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

                    if (aiSurface != null) {
                        TopNotice(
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
        ReviewScheduler.scheduleNext(this)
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
        super.onSaveInstanceState(outState)
    }

    @Composable
    private fun NightbookApp() {
        val context = LocalContext.current
        val prefs = remember(context) { AppPrefs(context.applicationContext) }
        var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
        var imageRevision by rememberSaveable { mutableIntStateOf(0) }
        val tabs = MainTab.entries
        val selectedTab = tabs[selectedTabIndex.coerceIn(tabs.indices)]

        LaunchedEffect(requestedTabOrdinal) {
            val target = requestedTabOrdinal ?: return@LaunchedEffect
            selectedTabIndex = target.coerceIn(tabs.indices)
            requestedTabOrdinal = null
        }

        BackHandler(enabled = selectedTab != MainTab.HOME) {
            selectedTabIndex = MainTab.HOME.ordinal
            refreshReviewState()
        }

        val notice = neonNotice
        LaunchedEffect(notice?.id) {
            val current = notice ?: return@LaunchedEffect
            delay(2_600L)
            if (neonNotice?.id == current.id) neonNotice = null
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NightInk.midnight),
        ) {
            NightbookSlotImage(
                slot = ImageSlot.BACKGROUND,
                prefs = prefs,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                revision = imageRevision,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to NightInk.midnight.copy(alpha = 0.44f),
                            0.42f to NightInk.midnight.copy(alpha = 0.60f),
                            0.78f to NightInk.midnight.copy(alpha = 0.78f),
                            1f to NightInk.midnight.copy(alpha = 0.90f),
                        ),
                    ),
            )

            when (selectedTab) {
                MainTab.HOME -> HomeScreen(
                    reviewFailureReason = reviewFailureReason,
                    reviewCatchUpRunning = reviewCatchUpRunning,
                    onRetryReview = ::retryReview,
                    onNotify = ::showNotice,
                    onOpenChat = { aiSurface = AiSurface.Chat() },
                )

                MainTab.RECORDS -> RecordsScreen(
                    onNotify = ::showNotice,
                    reviewTabRequestToken = stageReviewRequestToken,
                    onReviewTabRequestHandled = { stageReviewRequestToken = 0 },
                    onOpenPhaseReview = { aiSurface = AiSurface.Phase() },
                )

                MainTab.SETTINGS -> SettingsScreen(
                    permissionRefreshTick = permissionRefreshTick,
                    onNotify = ::showNotice,
                    onArtChanged = { imageRevision++ },
                )
            }

            TopNotice(
                notice = notice,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )

            BottomNav(
                selected = selectedTab,
                onSelect = { tab ->
                    selectedTabIndex = tab.ordinal
                    if (tab == MainTab.HOME) refreshReviewState()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }

    @Composable
    private fun TopNotice(notice: NeonNotice?, modifier: Modifier = Modifier) {
        var displayedText by remember { mutableStateOf("") }
        LaunchedEffect(notice) {
            if (notice != null) displayedText = notice.text
        }
        AnimatedVisibility(
            visible = notice != null,
            modifier = modifier,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -it / 2 }),
        ) {
            val shape = RoundedCornerShape(50)
            Surface(
                color = NightInk.card.copy(alpha = 0.97f),
                shape = shape,
                shadowElevation = 12.dp,
                modifier = Modifier.border(1.dp, NightInk.rose.copy(alpha = 0.5f), shape),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(NightInk.rose, CircleShape),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.brand_character),
                        color = NightInk.rose,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.sp,
                        ),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = displayedText,
                        color = NightInk.text,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }

    @Composable
    private fun BottomNav(
        selected: MainTab,
        onSelect: (MainTab) -> Unit,
        modifier: Modifier = Modifier,
    ) {
        val shape = RoundedCornerShape(28.dp)
        Surface(
            color = NightInk.card.copy(alpha = 0.96f),
            shape = shape,
            shadowElevation = 16.dp,
            modifier = modifier
                .fillMaxWidth()
                .border(1.dp, Color.White.copy(alpha = 0.09f), shape),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                MainTab.entries.forEach { tab ->
                    val isSelected = tab == selected
                    val itemShape = RoundedCornerShape(22.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelect(tab) }
                            .background(
                                if (isSelected) NightInk.rose.copy(alpha = 0.14f) else Color.Transparent,
                                itemShape,
                            )
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isSelected) 5.dp else 3.dp)
                                .background(
                                    if (isSelected) NightInk.rose else NightInk.muted.copy(alpha = 0.4f),
                                    CircleShape,
                                ),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            text = stringResource(tab.labelRes),
                            color = if (isSelected) NightInk.rose else NightInk.muted,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                letterSpacing = 0.4.sp,
                            ),
                        )
                    }
                }
            }
        }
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

    private fun retryReview() {
        if (reviewCatchUpRunning) return
        reviewCatchUpRunning = true
        lifecycleScope.launch {
            val result = try {
                ReviewScheduler.runManual(applicationContext)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Manual review retry crashed", error)
                ReviewRunResult.Failure(getString(R.string.review_retry_unknown_reason))
            }
            reviewCatchUpRunning = false
            refreshReviewState()
            val message = when (result) {
                ReviewRunResult.Success -> getString(R.string.review_retry_success)
                ReviewRunResult.Busy -> getString(R.string.review_retry_busy)
                is ReviewRunResult.Failure -> getString(R.string.review_retry_failed, result.reason)
            }
            showNotice(message)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        consumeSharedImage(intent)?.let { uri ->
            startImageRecognition(
                uri = uri,
                title = getString(R.string.screenshot_confirm_title),
                channel = getString(R.string.share_image_channel),
            )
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
                stageReviewRequestToken++
                requestedTabOrdinal = MainTab.RECORDS.ordinal
                aiSurface = AiSurface.Phase()
            }

            ACTION_CHAT -> {
                quickExpenseRequested = false
                requestedTabOrdinal = MainTab.HOME.ordinal
                aiSurface = AiSurface.Chat()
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
                startImageRecognition(
                    uri = uri,
                    title = getString(R.string.screenshot_confirm_title),
                    channel = getString(R.string.screenshot_channel),
                )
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
        quickBillSeed = seed
        quickBillPrefill = prefill
        quickBillHint = hint
        quickBillTitle = title
        quickBillChannel = channel
        quickExpenseRequested = true
        quickBillLaunchToken++
        aiSurface = null
    }

    private fun startImageRecognition(
        uri: Uri,
        title: String,
        channel: String,
    ) {
        imageRecognitionJob?.cancel()
        aiSurface = null
        quickExpenseRequested = false
        imageChoiceUri = null
        recognizingImage = true
        imageRecognitionJob = lifecycleScope.launch {
            try {
                val dataUrl = withContext(Dispatchers.IO) {
                    ImageUtils.toDataUrl(applicationContext, uri)
                }
                if (dataUrl.isNullOrBlank()) {
                    recognizingImage = false
                    showNotice(getString(R.string.screenshot_no_data))
                    return@launch
                }
                val bill = LlmReviewClient.recognizeBillFromImage(applicationContext, dataUrl)
                recognizingImage = false
                openQuickBill(
                    prefill = bill,
                    title = title,
                    channel = channel,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                recognizingImage = false
                showNotice(
                    error.message?.takeIf { it.isNotBlank() }
                        ?: getString(R.string.screenshot_recognize_failed),
                )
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

private enum class MainTab(@StringRes val labelRes: Int) {
    HOME(R.string.tab_home),
    RECORDS(R.string.tab_records),
    SETTINGS(R.string.tab_settings),
}

private data class NeonNotice(val id: Long, val text: String)

private sealed interface AiSurface {
    data class Chat(
        val imageUri: Uri? = null,
        val tableMd: String? = null,
        val tableName: String? = null,
    ) : AiSurface

    data class Phase(
        val tableMd: String? = null,
        val tableName: String? = null,
    ) : AiSurface
}
