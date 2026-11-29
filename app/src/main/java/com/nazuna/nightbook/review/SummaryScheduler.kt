package com.nazuna.nightbook.review

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.PhasedReviewEntity
import com.nazuna.nightbook.data.SummaryWindowEntity
import com.nazuna.nightbook.service.NazunaNotifier
import com.nazuna.nightbook.service.NazunaStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object SummaryScheduler {
    const val ACTION_RUN_SUMMARY = "com.nazuna.nightbook.action.RUN_AUTO_SUMMARY"
    private const val TAG = "SummaryScheduler"
    private const val RETRY_MILLIS = 15 * 60 * 1000L
    private val mutex = Mutex()

    private fun due(plan: SummaryPlan, cursor: Long, now: Long, zone: ZoneId): List<SummaryWindow> {
        if (cursor >= now) return emptyList()
        val start = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate().minusDays(1)
        val end = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return plan.windows(start, end, zone).filter { it.end.toEpochMilli() in (cursor + 1)..now }
    }

    fun scheduleNext(context: Context, startFailed: Boolean = false) {
        try {
            val app = context.applicationContext
            val prefs = AppPrefs(app)
            val plan = prefs.summaryPlan
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val next = plan.next(Instant.ofEpochMilli(now), zone).firstOrNull()?.first()?.end?.toEpochMilli()
            val hasDue = due(plan, prefs.summaryCursor, now, zone).isNotEmpty()
            if (startFailed && (hasDue || prefs.summaryRetry > 0)) prefs.summaryRetry = now + RETRY_MILLIS
            val retry = prefs.summaryRetry.takeIf { (plan.stages || plan.daily) && it > 0 }
            val target = when {
                hasDue || retry != null -> maxOf(now + 2_000L, retry ?: 0)
                else -> next
            }
            val alarm = app.getSystemService(AlarmManager::class.java) ?: return
            val pending = PendingIntent.getBroadcast(
                app, 7502, Intent(app, SummaryAlarmReceiver::class.java).setAction(ACTION_RUN_SUMMARY),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            if (target == null) {
                alarm.cancel(pending)
                return
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarm.canScheduleExactAlarms()) {
                try {
                    alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pending)
                    return
                } catch (_: SecurityException) {
                    // The permission can change between the check and scheduling.
                }
            }
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pending)
        } catch (failure: Exception) {
            Log.w(TAG, "Unable to schedule summary", failure)
        }
    }

    suspend fun runDue(context: Context) = mutex.withLock {
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        val plan = prefs.summaryPlan
        val dao = NightbookDatabase.get(app).dao()
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val cutoff = Instant.ofEpochMilli(now).minus(7, ChronoUnit.DAYS)
        val outstanding = dao.unfinishedSummaryWindows(now)
            .filter { if (it.kind == "DAILY") plan.daily else plan.stages }
            .map { SummaryWindow(it.id, it.kind, java.time.LocalDate.parse(it.reportDate),
                Instant.ofEpochMilli(it.startMillis), Instant.ofEpochMilli(it.endMillis)) }
        val windows = (outstanding + due(plan, prefs.summaryCursor, now, zone)).distinctBy { it.id }
            .sortedWith(compareBy({ it.end }, { it.kind == "DAILY" }, { it.start }))
        var saved = 0
        var failed = false
        try {
            for ((end, group) in windows.groupBy { it.end }) {
                if (prefs.summaryPlan != plan || zone != ZoneId.systemDefault()) break
                var hasSaved = false
                for (window in group) {
                    val existing = dao.summaryWindow(window.id)
                    if (existing?.state == "SAVED") hasSaved = true
                    if (existing?.state in setOf("EMPTY", "SAVED", "EXPIRED", "NO_CAPTURE")) continue
                    val row = SummaryWindowEntity(window.id, window.reportDate.toString(), window.kind,
                        window.start.toEpochMilli(), window.end.toEpochMilli(), "PENDING")
                    if (window.end <= cutoff) {
                        dao.saveSummaryWindow(row.copy(state = "EXPIRED"))
                        continue
                    }
                    dao.saveSummaryWindow(row)
                    try {
                        if (window.kind == "DAILY") {
                            when (val result = LlmReviewClient.run(app, window = window, zone = zone)) {
                                is ReviewOutcome.Success -> prefs.markReviewSucceeded(result.windowEndMillis)
                                is ReviewOutcome.Failure -> error(result.reason)
                            }
                            hasSaved = true
                        } else {
                            val start = row.startMillis
                            val finish = row.endMillis
                            AiMessageFilter.screenPending(app, maxBatches = 3, start = start, end = finish)
                            val hasData = dao.countNotifLogsInRange(start, finish) > 0 ||
                                dao.transactionsInRange(start, finish).any { it.status == "CONFIRMED" }
                            if (!hasData && window.start >= cutoff) {
                                val state = if (prefs.listenerConnectedAt <= 0) "NO_CAPTURE" else "EMPTY"
                                dao.finishStage(row.copy(state = state), null)
                            } else {
                                val result = LlmReviewClient.runPhasedReview(app, start, finish, screen = false, zone = zone)
                                dao.finishStage(row.copy(state = "SAVED"), PhasedReviewEntity(
                                    startMillis = start, endMillis = finish, summary = result.summary,
                                    reasoningContent = result.reasoningContent,
                                    immediateTasks = JSONArray(result.immediateTasks).toString(),
                                    laterTasks = JSONArray(result.laterTasks).toString(),
                                    infoOnly = JSONArray(result.infoOnly).toString(),
                                    modelId = prefs.activeModelId, createdAt = now, sources = result.sources,
                                ), result.immediateDrafts + result.laterDrafts)
                                hasSaved = true
                            }
                        }
                        prefs.lastAutoSummaryMillis = row.endMillis
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.w(TAG, "Summary window failed", failure)
                        dao.saveSummaryWindow(row.copy(state = "RETRY"))
                        failed = true
                    }
                }
                if (failed || prefs.summaryPlan != plan) break
                prefs.summaryCursor = maxOf(prefs.summaryCursor, end.toEpochMilli())
                if (hasSaved) saved += group.count { dao.summaryWindow(it.id)?.state == "SAVED" }
            }
            if (saved > 0) {
                NazunaNotifier.refresh(app, NazunaStatus.AutoSummary("已保存 ${saved} 份总结，可在记录中查看。"))
            }
        } finally {
            prefs.summaryRetry = if (failed) System.currentTimeMillis() + RETRY_MILLIS else 0
            scheduleNext(app)
        }
    }
}
