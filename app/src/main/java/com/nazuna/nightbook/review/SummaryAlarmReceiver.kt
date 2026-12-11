package com.nazuna.nightbook.review

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.nazuna.nightbook.service.NightWatchService
import java.util.concurrent.ConcurrentHashMap

class SummaryAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SummaryScheduler.ACTION_RUN_SUMMARY) return
        val app = context.applicationContext
        val trace = ScheduleTraceLog(app)
        val traceId = trace.broadcast(
            intent.getLongExtra(SummaryScheduler.EXTRA_SCHEDULED_AT, 0L),
            System.currentTimeMillis(),
        )
        try {
            acquireWakeLock(app, traceId)
            NightWatchService.startAutoSummary(app, traceId)
        } catch (failure: RuntimeException) {
            releaseWakeLock(traceId)
            Log.w(TAG, "Unable to start the summary foreground service", failure)
            val queued = runCatching { SummaryJobService.enqueue(app, traceId) }.getOrDefault(false)
            trace.outcome(traceId, if (queued) "JOB_FALLBACK" else "SERVICE_START_FAILED")
        }
        val pending = goAsync()
        SummaryScheduler.scheduleNext(app, startFailed = true, traceId = traceId)
            .invokeOnCompletion { pending.finish() }
    }

    companion object {
        private const val TAG = "SummaryAlarmReceiver"
        private const val WAKE_TIMEOUT_MS = 300_000L
        private val wakeLocks = ConcurrentHashMap<Long, PowerManager.WakeLock>()

        private fun acquireWakeLock(context: Context, id: Long) {
            val power = context.getSystemService(PowerManager::class.java) ?: return
            val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Nightbook:summary")
            lock.setReferenceCounted(false)
            lock.acquire(WAKE_TIMEOUT_MS)
            wakeLocks[id] = lock
            Handler(Looper.getMainLooper()).postDelayed({ releaseWakeLock(id) }, WAKE_TIMEOUT_MS)
        }

        internal fun releaseWakeLock(id: Long?) {
            if (id != null) wakeLocks.remove(id)?.let { if (it.isHeld) it.release() }
        }
    }
}
