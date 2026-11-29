package com.nazuna.nightbook.review

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Receives the wall-clock checkpoint and queues background work. The retry alarm is armed
 * first so stopping the job cannot lose an unprocessed checkpoint.
 */
class SummaryAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SummaryScheduler.ACTION_RUN_SUMMARY) return
        val app = context.applicationContext
        SummaryScheduler.scheduleNext(app, startFailed = true)
        runCatching { check(SummaryJobService.enqueue(app)) }
            .onFailure { Log.w(TAG, "Unable to enqueue summary job", it) }
    }

    private companion object {
        const val TAG = "SummaryAlarmReceiver"
    }
}
