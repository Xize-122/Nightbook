package com.nazuna.nightbook.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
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
                serviceScope.launch {
                    try {
                        SummaryScheduler.runDue(applicationContext, traceId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.w(TAG, "Unable to run summaries", failure)
                        ScheduleTraceLog(applicationContext).outcome(traceId, "SERVICE_FAILED")
                        SummaryScheduler.scheduleNext(applicationContext, startFailed = true, traceId = traceId)
                    } finally {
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

        fun start(context: Context) {
            context.startForegroundService(Intent(context, NightWatchService::class.java))
        }

        fun startAutoSummary(context: Context, traceId: Long? = null) {
            val intent = Intent(context, NightWatchService::class.java)
                .setAction(ACTION_AUTO_SUMMARY)
            if (traceId != null) intent.putExtra(EXTRA_TRACE_ID, traceId)
            context.startForegroundService(intent)
        }
    }
}
