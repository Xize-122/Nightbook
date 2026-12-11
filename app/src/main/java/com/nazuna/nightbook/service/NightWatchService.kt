package com.nazuna.nightbook.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.nazuna.nightbook.MainActivity
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.ScreenshotEntity
import com.nazuna.nightbook.review.ScheduleTraceLog
import com.nazuna.nightbook.review.SummaryAlarmReceiver
import com.nazuna.nightbook.review.SummaryScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * A deliberately small dataSync foreground service. Its only persistent UI is the silent
 * watch notification; the notification listener keeps doing the actual capture work.
 */
class NightWatchService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var screenshotObserver: ScreenshotObserver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NightNotificationListener.ensureConnected(applicationContext)
        screenshotObserver = ScreenshotObserver(
            context = applicationContext,
            scope = serviceScope,
            onScreenshot = { uri ->
                serviceScope.launch {
                    val app = applicationContext
                    val mode = AppPrefs(app).screenshotMode
                    if (mode != "OFF") {
                        val dao = NightbookDatabase.get(app).dao()
                        val added = dao.enqueueScreenshot(ScreenshotEntity(uri.toString(), System.currentTimeMillis()))
                        if (added != -1L && mode == "PROMPT") NazunaNotifier.showScreenshot(app, uri, dao.pendingScreenshots())
                    }
                }
            },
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
            ACTION_IGNORE_SCREENSHOT -> {
                NazunaNotifier.dismissScreenshot(this)
                intent.getStringExtra(MainActivity.EXTRA_SCREENSHOT_URI)?.let { uri ->
                    serviceScope.launch {
                        NightbookDatabase.get(applicationContext).dao().setScreenshotState(uri, "IGNORED")
                    }
                }
            }
            ACTION_AUTO_SUMMARY -> {
                val traceId = intent.getLongExtra(EXTRA_TRACE_ID, -1L).takeIf { it > 0L }
                val manualCatchUp = intent.getBooleanExtra(EXTRA_MANUAL_CATCH_UP, false)
                serviceScope.launch {
                    val localLock = if (traceId == null) acquireLocalWakeLock(applicationContext) else null
                    try {
                        SummaryScheduler.runDue(
                            context = applicationContext,
                            traceId = traceId,
                            manualCatchUp = manualCatchUp,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.w(TAG, "Unable to run summaries", failure)
                        ScheduleTraceLog(applicationContext).outcome(
                            traceId,
                            "SERVICE_FAILED · ${failure.message.orEmpty().take(80)}".trimEnd(' ', '·'),
                        )
                        SummaryScheduler.scheduleNext(applicationContext, startFailed = true, traceId = traceId)
                    } finally {
                        if (localLock?.isHeld == true) runCatching { localLock.release() }
                        SummaryAlarmReceiver.releaseWakeLock(traceId)
                    }
                }
            }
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

    companion object {
        private const val TAG = "NightWatchService"
        const val ACTION_IGNORE_SCREENSHOT = "com.nazuna.nightbook.action.IGNORE_SCREENSHOT"
        const val ACTION_AUTO_SUMMARY = "com.nazuna.nightbook.action.AUTO_SUMMARY"
        private const val EXTRA_TRACE_ID = "com.nazuna.nightbook.extra.TRACE_ID"
        private const val EXTRA_MANUAL_CATCH_UP = "com.nazuna.nightbook.extra.MANUAL_CATCH_UP"
        private const val LOCAL_WAKE_TIMEOUT_MS = 300_000L

        private fun acquireLocalWakeLock(context: Context): PowerManager.WakeLock? = runCatching {
            val power = context.getSystemService(PowerManager::class.java) ?: return null
            power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Nightbook:summary_service").apply {
                setReferenceCounted(false)
                acquire(LOCAL_WAKE_TIMEOUT_MS)
            }
        }.getOrNull()

        fun start(context: Context) {
            context.startForegroundService(Intent(context, NightWatchService::class.java))
        }

        fun startAutoSummary(context: Context, traceId: Long? = null, manualCatchUp: Boolean = false) {
            val intent = Intent(context, NightWatchService::class.java)
                .setAction(ACTION_AUTO_SUMMARY)
                .putExtra(EXTRA_MANUAL_CATCH_UP, manualCatchUp)
            if (traceId != null) intent.putExtra(EXTRA_TRACE_ID, traceId)
            context.startForegroundService(intent)
        }
    }
}
