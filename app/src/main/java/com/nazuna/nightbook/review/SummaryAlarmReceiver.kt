package com.nazuna.nightbook.review

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.nazuna.nightbook.service.NightWatchService

/**
 * Receives the wall-clock checkpoint and starts the existing dataSync foreground service, which
 * owns the long-running AI call. The next checkpoint is armed before the service starts so a
 * temporary start failure cannot silently stop the schedule.
 */
class SummaryAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SummaryScheduler.ACTION_RUN_SUMMARY) return
        val app = context.applicationContext
        SummaryScheduler.scheduleNext(app)
        runCatching { NightWatchService.startAutoSummary(app) }
            .onFailure { Log.w(TAG, "Unable to start auto summary service", it) }
    }

    private companion object {
        const val TAG = "SummaryAlarmReceiver"
    }
}
