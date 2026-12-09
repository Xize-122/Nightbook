package com.nazuna.nightbook.review

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

import com.nazuna.nightbook.widget.NightbookWidgetProvider

/** Re-arms wall-clock summaries after restart, upgrade, or a clock or permission change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            "android.intent.action.QUICKBOOT_POWERON" -> {
                NightbookWidgetProvider.requestUpdate(context)
                val pending = goAsync()
                SummaryScheduler.scheduleNext(context).invokeOnCompletion { pending.finish() }
            }
        }
    }
}
