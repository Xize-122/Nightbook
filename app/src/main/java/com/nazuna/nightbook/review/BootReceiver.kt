package com.nazuna.nightbook.review

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Re-arms both wall-clock jobs after a device reboot. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        val app = context.applicationContext
        runCatching { ReviewScheduler.scheduleNext(app) }
            .onFailure { Log.w(TAG, "Unable to schedule review after boot", it) }
        runCatching { SummaryScheduler.scheduleNext(app) }
            .onFailure { Log.w(TAG, "Unable to schedule summary after boot", it) }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
