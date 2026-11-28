package com.nazuna.nightbook.review

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.service.NazunaNotifier
import com.nazuna.nightbook.service.NazunaStatus
import com.nazuna.nightbook.service.NightWatchService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import java.time.ZonedDateTime

sealed interface ReviewRunResult {
    data object Success : ReviewRunResult
    data object Busy : ReviewRunResult
    data class Failure(val reason: String) : ReviewRunResult
}

object ReviewScheduler {
    const val ACTION_RUN_REVIEW = "com.nazuna.nightbook.action.RUN_NIGHTLY_REVIEW"

    private const val TAG = "ReviewScheduler"
    private const val ALARM_REQUEST_CODE = 7501
    private val runMutex = Mutex()

    /**
     * Schedules the next local wall-clock run. Exact alarms are used when Android allows them;
     * otherwise an inexact allow-while-idle alarm is still armed so the review is not lost.
     */
    fun scheduleNext(context: Context) {
        try {
            val app = context.applicationContext
            val prefs = AppPrefs(app)
            val parts = prefs.reviewTime.split(':')
            val hour = parts.getOrNull(0)?.toIntOrNull() ?: 22
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: 30
            val now = ZonedDateTime.now()
            var target = now.toLocalDate().atTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
                .atZone(now.zone)
            if (!target.isAfter(now)) target = target.plusDays(1)
            val triggerAt = target.toInstant().toEpochMilli()

            val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
            val pendingIntent = PendingIntent.getBroadcast(
                app,
                ALARM_REQUEST_CODE,
                Intent(app, ReviewAlarmReceiver::class.java).setAction(ACTION_RUN_REVIEW),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarmManager.canScheduleExactAlarms()
            ) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                return
            }
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent,
                )
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to schedule nightly review", error)
        }
    }

    suspend fun runScheduled(context: Context): ReviewRunResult = execute(context, "alarm")

    suspend fun runManual(
        context: Context,
        attachedTableMd: String? = null,
    ): ReviewRunResult = execute(context, "manual", attachedTableMd)

    /**
     * One review at a time. Failure leaves lastReviewCutoffMillis untouched; success advances it.
     * Every exit path arms the next daily alarm.
     */
    private suspend fun execute(
        context: Context,
        source: String,
        attachedTableMd: String? = null,
    ): ReviewRunResult {
        if (!runMutex.tryLock()) {
            scheduleNext(context)
            return ReviewRunResult.Busy
        }
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        try {
            runCatching { NightWatchService.start(app) }
                .onFailure { Log.w(TAG, "Unable to ensure watch service for review", it) }
            runCatching { NazunaNotifier.refresh(app, NazunaStatus.Reviewing) }
                .onFailure { Log.w(TAG, "Unable to show reviewing notification", it) }

            val outcome = try {
                LlmReviewClient.run(app, attachedTableMd)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Unexpected review run error ($source)", error)
                ReviewOutcome.Failure("复盘执行失败，请稍后补跑。")
            }

            return when (outcome) {
                is ReviewOutcome.Success -> {
                    prefs.markReviewSucceeded(outcome.windowEndMillis)
                    runCatching {
                        NazunaNotifier.refresh(
                            app,
                            NazunaStatus.ReviewComplete(outcome.totalExpense),
                        )
                    }.onFailure {
                        Log.w(TAG, "Unable to show review-complete notification", it)
                    }
                    ReviewRunResult.Success
                }

                is ReviewOutcome.Failure -> {
                    val reason = outcome.reason.trim().ifBlank { "复盘失败，请稍后补跑。" }
                    prefs.markReviewFailed(reason)
                    restoreStandbyNotification(app, prefs)
                    ReviewRunResult.Failure(reason)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "Review scheduler failed ($source)", error)
            val reason = "复盘执行失败，请稍后补跑。"
            prefs.markReviewFailed(reason)
            restoreStandbyNotification(app, prefs)
            return ReviewRunResult.Failure(reason)
        } finally {
            scheduleNext(app)
            runMutex.unlock()
        }
    }

    private fun restoreStandbyNotification(app: Context, prefs: AppPrefs) {
        runCatching {
            NazunaNotifier.refresh(
                app,
                NazunaStatus.Standby(prefs.todayCounters().watched),
            )
        }.onFailure {
            Log.w(TAG, "Unable to restore standby notification after review failure", it)
        }
    }
}
