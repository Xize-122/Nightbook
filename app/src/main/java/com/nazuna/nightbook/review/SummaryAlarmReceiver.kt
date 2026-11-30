package com.nazuna.nightbook.review

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Queues the checkpoint and keeps a watchdog alarm for any unfinished window. */
class SummaryAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SummaryScheduler.ACTION_RUN_SUMMARY) return
        val app = context.applicationContext
        val queued = runCatching { check(SummaryJobService.enqueue(app)) }
            .onFailure { Log.w(TAG, "Unable to enqueue summary job", it) }
            .isSuccess
        val pending = goAsync()
        SummaryScheduler.scheduleNext(app, startFailed = !queued, jobQueued = queued)
            .invokeOnCompletion { pending.finish() }
    }

    private companion object {
        const val TAG = "SummaryAlarmReceiver"
    }
}
