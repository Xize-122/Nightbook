package com.nazuna.nightbook.review

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ReviewAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReviewScheduler.ACTION_RUN_REVIEW) return

        val app = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                ReviewScheduler.runScheduled(app)
            } catch (error: Exception) {
                Log.e(TAG, "Scheduled review receiver failed", error)
            } finally {
                // The scheduler normally arms this itself; do it again here if it could not.
                ReviewScheduler.scheduleNext(app)
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ReviewAlarmReceiver"
    }
}
