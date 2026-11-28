package com.nazuna.nightbook.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.AutoSummaryMode
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.PhasedReviewEntity
import com.nazuna.nightbook.review.AiMessageFilter
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.SummaryScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

/**
 * A deliberately small dataSync foreground service. Its only persistent UI is the silent
 * watch notification; the notification listener keeps doing the actual capture work.
 */
class NightWatchService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val summaryMutex = Mutex()
    private var screenshotObserver: ScreenshotObserver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NightNotificationListener.ensureConnected(applicationContext)
        SummaryScheduler.scheduleNext(applicationContext)
        screenshotObserver = ScreenshotObserver(
            context = applicationContext,
            scope = serviceScope,
            onScreenshot = { uri -> NazunaNotifier.showScreenshot(applicationContext, uri) },
        ).also { it.register() }
        serviceScope.launch {
            runCatching {
                NightbookDatabase.get(applicationContext).dao().cleanupOldNotifLogs()
            }.onFailure {
                Log.w(TAG, "Unable to clean expired notification logs", it)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NazunaNotifier.startForeground(this)
        when (intent?.action) {
            ACTION_IGNORE_SCREENSHOT -> NazunaNotifier.dismissScreenshot(this)
            ACTION_AUTO_SUMMARY -> serviceScope.launch { runAutoSummaryIfDue() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        screenshotObserver?.unregister()
        screenshotObserver = null
        NazunaNotifier.onForegroundServiceDestroyed(this)
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Runs a windowed summary over the last checkpoint and persists it as a phased review.
     * The window starts at the previous successful auto summary, clamped to 24 hours.
     */
    private suspend fun runAutoSummaryIfDue() = summaryMutex.withLock {
        val app = applicationContext
        val prefs = AppPrefs(app)
        val mode = prefs.autoSummaryMode
        if (mode == AutoSummaryMode.OFF) {
            SummaryScheduler.cancel(app)
            return@withLock
        }
        val now = System.currentTimeMillis()
        if (now - prefs.lastAutoSummaryMillis in 1..AUTO_SUMMARY_MIN_GAP_MILLIS) {
            SummaryScheduler.scheduleNext(app)
            return@withLock
        }
        val defaultWindow = when (mode) {
            AutoSummaryMode.FIXED_TIMES -> 6L * 60L * 60L * 1000L
            AutoSummaryMode.EVERY_2H -> 2L * 60L * 60L * 1000L
            AutoSummaryMode.OFF -> return@withLock
        }
        var start = prefs.lastAutoSummaryMillis.takeIf { it > 0L } ?: (now - defaultWindow)
        start = maxOf(start, now - AUTO_SUMMARY_MAX_WINDOW_MILLIS)
        if (now - start < 60_000L) {
            SummaryScheduler.scheduleNext(app)
            return@withLock
        }

        val dao = NightbookDatabase.get(app).dao()
        // Evaluate/delete unscreened casual messages before deciding whether this checkpoint
        // has any reviewable notification evidence.
        try {
            AiMessageFilter.screenPending(app, maxBatches = 3)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Auto summary pre-filter failed", error)
        }
        val notifCount = runCatching { dao.countNotifLogsInRange(start, now) }.getOrDefault(0L)
        val transactions = runCatching { dao.transactionsInRange(start, now) }.getOrDefault(emptyList())
        if (notifCount <= 0L && transactions.isEmpty()) {
            prefs.lastAutoSummaryMillis = now
            SummaryScheduler.scheduleNext(app)
            return@withLock
        }

        try {
            val review = LlmReviewClient.runPhasedReview(
                context = app,
                startTime = start,
                endTime = now,
            )
            runCatching {
                dao.insertPhasedReview(
                    PhasedReviewEntity(
                        startMillis = start,
                        endMillis = now,
                        summary = review.summary,
                        reasoningContent = review.reasoningContent,
                        immediateTasks = encodeTasks(review.immediateTasks),
                        laterTasks = encodeTasks(review.laterTasks),
                        infoOnly = encodeTasks(review.infoOnly),
                        modelId = prefs.activeModelId,
                        createdAt = now,
                    ),
                )
            }
            prefs.lastAutoSummaryMillis = now
            NazunaNotifier.refresh(
                app,
                NazunaStatus.AutoSummary(review.summary),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Auto summary failed", error)
        } finally {
            SummaryScheduler.scheduleNext(app)
        }
    }

    private fun encodeTasks(items: List<String>): String =
        JSONArray().apply { items.forEach { put(it) } }.toString()

    companion object {
        private const val TAG = "NightWatchService"
        const val ACTION_IGNORE_SCREENSHOT = "com.nazuna.nightbook.action.IGNORE_SCREENSHOT"
        const val ACTION_AUTO_SUMMARY = "com.nazuna.nightbook.action.AUTO_SUMMARY"
        private const val AUTO_SUMMARY_MIN_GAP_MILLIS = 5L * 60L * 1000L
        private const val AUTO_SUMMARY_MAX_WINDOW_MILLIS = 24L * 60L * 60L * 1000L

        fun start(context: Context) {
            context.startForegroundService(Intent(context, NightWatchService::class.java))
        }

        fun startAutoSummary(context: Context) {
            val intent = Intent(context, NightWatchService::class.java)
                .setAction(ACTION_AUTO_SUMMARY)
            context.startForegroundService(intent)
        }
    }
}
