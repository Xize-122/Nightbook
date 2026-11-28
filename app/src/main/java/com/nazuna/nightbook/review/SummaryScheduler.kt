package com.nazuna.nightbook.review

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.AutoSummaryMode
import java.time.Instant
import java.time.ZoneId

/**
 * Wall-clock scheduling for staged auto summaries:
 * - FIXED_TIMES: 12:00 and 18:00 local time.
 * - EVERY_2H: next even clock hour (00:00, 02:00 ... 22:00).
 */
object SummaryScheduler {
    const val ACTION_RUN_SUMMARY = "com.nazuna.nightbook.action.RUN_AUTO_SUMMARY"
    private const val TAG = "SummaryScheduler"
    private const val ALARM_REQUEST_CODE = 7502

    fun scheduleNext(context: Context) {
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        val mode = prefs.autoSummaryMode
        if (mode == AutoSummaryMode.OFF) {
            cancel(app)
            return
        }
        val target = nextTriggerAt(mode) ?: return
        try {
            val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
            val pendingIntent = PendingIntent.getBroadcast(
                app,
                ALARM_REQUEST_CODE,
                Intent(app, SummaryAlarmReceiver::class.java).setAction(ACTION_RUN_SUMMARY),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarmManager.canScheduleExactAlarms()
            ) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    target,
                    pendingIntent,
                )
                return
            }
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    target,
                    pendingIntent,
                )
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    target,
                    pendingIntent,
                )
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to schedule auto summary", error)
        }
    }

    fun cancel(context: Context) {
        runCatching {
            val app = context.applicationContext
            val pendingIntent = PendingIntent.getBroadcast(
                app,
                ALARM_REQUEST_CODE,
                Intent(app, SummaryAlarmReceiver::class.java).setAction(ACTION_RUN_SUMMARY),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            app.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent)
        }
    }

    /** Next trigger in epoch millis, strictly after now. */
    fun nextTriggerAt(
        mode: AutoSummaryMode,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long? {
        if (mode == AutoSummaryMode.OFF) return null
        val zone = ZoneId.systemDefault()
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val target = when (mode) {
            AutoSummaryMode.FIXED_TIMES -> {
                var candidate = now.toLocalDate().atTime(12, 0).atZone(zone)
                if (!candidate.isAfter(now)) {
                    candidate = now.toLocalDate().atTime(18, 0).atZone(zone)
                }
                if (!candidate.isAfter(now)) {
                    candidate = now.toLocalDate().plusDays(1).atTime(12, 0).atZone(zone)
                }
                candidate
            }

            AutoSummaryMode.EVERY_2H -> {
                val nextHour = ((now.hour / 2) + 1) * 2
                var candidate = now.toLocalDate()
                    .atStartOfDay(zone)
                    .plusHours(nextHour.toLong())
                if (!candidate.isAfter(now)) candidate = candidate.plusHours(2)
                candidate
            }

            AutoSummaryMode.OFF -> return null
        }
        return target.toInstant().toEpochMilli()
    }
}
