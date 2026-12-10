package com.nazuna.nightbook.review

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.nazuna.nightbook.MainActivity
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.SummaryWindowEntity
import com.nazuna.nightbook.service.NazunaNotifier
import com.nazuna.nightbook.service.NazunaStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class SummaryScheduleHealth(val exactAlarmsAllowed: Boolean, val batteryOptimizationIgnored: Boolean) {
    val healthy: Boolean get() = exactAlarmsAllowed && batteryOptimizationIgnored
}

object SummaryScheduler {
    const val ACTION_RUN_SUMMARY = "com.nazuna.nightbook.action.RUN_AUTO_SUMMARY"
    internal const val EARLY_TRIGGER_TOLERANCE_MS = 30_000L
    internal const val MAX_WINDOW_RETRIES = 2
    internal const val EXTRA_SCHEDULED_AT = "scheduled_at"
    private const val TAG = "SummaryScheduler"
    private const val RETRY_MILLIS = 15 * 60 * 1000L
    private val terminalStates = setOf("EMPTY", "SAVED", "EXPIRED", "NO_CAPTURE", "FAILED_STOPPED", "SKIPPED_LOW_SIGNAL")
    private val runMutex = Mutex()
    private val alarmMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal fun autoPauseReason(context: Context, prefs: AppPrefs): String? {
        if (prefs.autoAiBudgetGuardEnabled && prefs.monthlyBudgetYuan > 0.0 &&
            prefs.monthStartBalance > 0.0 && prefs.lastKnownBalance > 0.0
        ) {
            val spent = (prefs.monthStartBalance - prefs.lastKnownBalance).coerceAtLeast(0.0)
            if (spent >= prefs.monthlyBudgetYuan) {
                return "BUDGET_GUARD_PAUSED"
            }
        }
        val limit = prefs.dailyAutoCallLimit
        if (limit > 0 && ApiUsageTracker(context).todayAutoCalls() >= limit) {
            return "DAILY_LIMIT_PAUSED"
        }
        return null
    }

    internal fun pausedNextAlarmMillis(reason: String, now: Long, zone: ZoneId): Long = when (reason) {
        "DAILY_LIMIT_PAUSED" -> Instant.ofEpochMilli(now)
            .atZone(zone)
            .toLocalDate()
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli() + 60_000L
        else -> now + 6L * 3_600_000L
    }

    internal fun failedWindow(row: SummaryWindowEntity): SummaryWindowEntity {
        val count = row.retryCount + 1
        return row.copy(
            retryCount = count,
            state = if (count >= MAX_WINDOW_RETRIES) "FAILED_STOPPED" else "RETRY",
        )
    }

    internal fun due(plan: SummaryPlan, cursor: Long, now: Long, zone: ZoneId): List<SummaryWindow> {
        val effectiveNow = now + EARLY_TRIGGER_TOLERANCE_MS
        if (cursor >= effectiveNow) return emptyList()
        val start = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate().minusDays(1)
        val end = Instant.ofEpochMilli(effectiveNow).atZone(zone).toLocalDate()
        return plan.windows(start, end, zone).filter { it.end.toEpochMilli() in (cursor + 1)..effectiveNow }
    }

    private val SummaryWindowEntity.coverage: SummaryCoverage
        get() = SummaryCoverage(reportDate, kind == "DAILY", startMillis, endMillis)

    private data class DueWindow(val window: SummaryWindow, val savedRow: SummaryWindowEntity?)

    private suspend fun dueWindows(
        dao: NightbookDao, plan: SummaryPlan, cursor: Long, now: Long, zone: ZoneId,
    ): List<DueWindow> {
        val effectiveNow = now + EARLY_TRIGGER_TOLERANCE_MS
        val cutoff = now - 7 * 86_400_000L
        val rows = dao.summaryWindowsForScheduling(cutoff, effectiveNow)
        val byId = rows.associateBy { it.id }
        val byCoverage = rows.groupBy { it.coverage }
        val unfinished = rows
            .filter { it.state in setOf("PENDING", "RETRY", "RUNNING") }
            .groupBy { LocalDate.parse(it.reportDate) }
            .flatMap { (date, pending) ->
                val ids = pending.mapTo(hashSetOf()) { it.id }
                val coverages = pending.mapTo(hashSetOf()) { it.coverage }
                plan.windows(date, date, zone).filter {
                    it.end.toEpochMilli() <= effectiveNow && (it.id in ids || it.coverage in coverages)
                }
            }
        return (unfinished + due(plan, maxOf(cursor, cutoff), now, zone))
            .distinctBy { it.coverage }
            .sortedWith(compareBy({ it.end }, { it.kind == "DAILY" }, { it.start }))
            .map { window ->
                val candidates = byCoverage[window.coverage].orEmpty() + listOfNotNull(byId[window.id])
                val saved = candidates.maxWithOrNull(
                    compareBy<SummaryWindowEntity>(
                        { it.state == "SAVED" },
                        { it.state in terminalStates },
                        { it.retryCount },
                        { it.id == window.id },
                    ),
                )
                DueWindow(if (saved == null) window else window.copy(id = saved.id), saved)
            }
    }

    fun diagnoseScheduleHealth(context: Context): SummaryScheduleHealth {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarm?.canScheduleExactAlarms() == true
        return SummaryScheduleHealth(exact, power?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }

    fun scheduleNext(
        context: Context,
        startFailed: Boolean = false,
        jobQueued: Boolean = false,
        traceId: Long? = null,
    ): Job = scope.launch {
        scheduleAlarm(context.applicationContext, watchdog = startFailed || jobQueued, traceId = traceId)
    }

    private suspend fun scheduleAlarm(app: Context, watchdog: Boolean = false, traceId: Long? = null): Unit =
        alarmMutex.withLock {
            val trace = ScheduleTraceLog(app)
            try {
                val prefs = AppPrefs(app)
                val plan = prefs.summaryPlan
                val now = System.currentTimeMillis()
                val zone = ZoneId.systemDefault()
                val cursor = prefs.summaryCursor
                val dao = NightbookDatabase.get(app).dao()
                val pending = dueWindows(dao, plan, cursor, now, zone).filter { it.savedRow?.state !in terminalStates }
                val pauseReason = if (pending.isNotEmpty()) autoPauseReason(app, prefs) else null
                val floor = now + if (watchdog) RETRY_MILLIS else 2_000L
                val dueTarget = if (pauseReason != null) {
                    pausedNextAlarmMillis(pauseReason, now, zone)
                } else {
                    pending.minOfOrNull {
                        maxOf(floor, it.window.end.toEpochMilli(), prefs.summaryWindowRetryAt(it.window.id))
                    }
                }
                val next = plan.next(Instant.ofEpochMilli(maxOf(now, cursor)), zone)
                    .firstOrNull()?.first()?.end?.toEpochMilli()
                    ?.let { if (pauseReason != null) maxOf(it, pausedNextAlarmMillis(pauseReason, now, zone)) else it }
                val target = listOfNotNull(dueTarget, next).minOrNull()
                val alarm = app.getSystemService(AlarmManager::class.java) ?: return@withLock
                val pendingIntent = PendingIntent.getBroadcast(
                    app,
                    7502,
                    Intent(app, SummaryAlarmReceiver::class.java)
                        .setAction(ACTION_RUN_SUMMARY)
                        .putExtra(EXTRA_SCHEDULED_AT, target ?: 0L),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                if (target == null) {
                    alarm.cancel(pendingIntent)
                    trace.registered(traceId, 0)
                    return@withLock
                }
                val show = PendingIntent.getActivity(
                    app,
                    7504,
                    Intent(app, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                try {
                    alarm.setAlarmClock(AlarmManager.AlarmClockInfo(target, show), pendingIntent)
                } catch (alarmFailure: RuntimeException) {
                    Log.w(TAG, "Alarm clock unavailable; falling back to wakeup alarm", alarmFailure)
                    try {
                        alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pendingIntent)
                    } catch (_: SecurityException) {
                        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pendingIntent)
                        trace.outcome(traceId, "INEXACT_ALARM")
                    }
                }
                trace.registered(traceId, target)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "Unable to schedule summary", failure)
                trace.outcome(traceId, "ALARM_REGISTRATION_FAILED")
            }
        }

    suspend fun runDue(context: Context, traceId: Long? = null): Unit = runMutex.withLock {
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        val plan = prefs.summaryPlan
        val trace = ScheduleTraceLog(app)
        val dao = NightbookDatabase.get(app).dao()
        val now = System.currentTimeMillis()
        val cursor = prefs.summaryCursor
        val zone = ZoneId.systemDefault()
        val cutoff = Instant.ofEpochMilli(now).minus(7, ChronoUnit.DAYS)
        var saved = 0
        var contiguous = true
        try {
            val due = dueWindows(dao, plan, cursor, now, zone)
            if (due.isEmpty()) {
                trace.outcome(traceId, "NO_DUE_WINDOWS")
            } else {
                autoPauseReason(app, prefs)?.let { pauseReason ->
                    trace.outcome(traceId, pauseReason)
                    return@withLock
                }
            }
            for ((end, group) in due.groupBy { it.window.end }) {
                if (prefs.summaryPlan != plan || zone != ZoneId.systemDefault()) break
                val untilEnd = end.toEpochMilli() - System.currentTimeMillis()
                if (untilEnd in 1..EARLY_TRIGGER_TOLERANCE_MS) delay(untilEnd)
                if (end.toEpochMilli() > System.currentTimeMillis() ||
                    prefs.summaryPlan != plan || zone != ZoneId.systemDefault()
                ) break
                var groupTerminal = true
                for ((window, stored) in group) {
                    val savedRow = stored ?: dao.summaryWindow(window.id)
                    var row = savedRow?.copy(
                        startMillis = window.start.toEpochMilli(),
                        endMillis = window.end.toEpochMilli(),
                    ) ?: SummaryWindowEntity(
                        id = window.id,
                        reportDate = window.reportDate.toString(),
                        kind = window.kind,
                        startMillis = window.start.toEpochMilli(),
                        endMillis = window.end.toEpochMilli(),
                        state = "PENDING",
                    )
                    if (row.state in terminalStates) {
                        prefs.setSummaryWindowRetryAt(window.id, 0)
                        continue
                    }
                    if (row.state == "RUNNING") {
                        row = failedWindow(row)
                        dao.saveSummaryWindow(row)
                        trace.outcome(traceId, "${window.id} · ${row.state} · INTERRUPTED")
                        if (row.state in terminalStates) continue
                    }
                    val expired = window.end <= cutoff
                    if (!expired && prefs.summaryWindowRetryAt(window.id) > System.currentTimeMillis()) {
                        groupTerminal = false
                        trace.outcome(traceId, "${window.id} · RETRY_WAIT")
                        continue
                    }
                    try {
                        if (expired) {
                            dao.saveSummaryWindow(row.copy(state = "EXPIRED"))
                            trace.outcome(traceId, "${window.id} · EXPIRED")
                        } else {
                            dao.saveSummaryWindow(row.copy(state = "RUNNING"))
                            val state = saveWindow(app, prefs, dao, window, row, cutoff, zone)
                            if (state == "SAVED") saved++
                            trace.outcome(traceId, "${window.id} · $state")
                            prefs.lastAutoSummaryMillis = maxOf(prefs.lastAutoSummaryMillis, row.endMillis)
                        }
                        prefs.setSummaryWindowRetryAt(window.id, 0)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.w(TAG, "Summary window failed", failure)
                        val failed = failedWindow(row)
                        try {
                            dao.saveSummaryWindow(failed)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (writeFailure: Exception) {
                            groupTerminal = false
                            prefs.setSummaryWindowRetryAt(window.id, System.currentTimeMillis() + RETRY_MILLIS)
                            trace.outcome(traceId, "${window.id} · RETRY_STATE_WRITE_FAILED")
                            Log.w(TAG, "Unable to save summary retry state", writeFailure)
                            continue
                        }
                        val retrying = failed.state == "RETRY"
                        if (retrying) groupTerminal = false
                        prefs.setSummaryWindowRetryAt(
                            window.id,
                            if (retrying) System.currentTimeMillis() + RETRY_MILLIS else 0,
                        )
                        trace.outcome(traceId, "${window.id} · ${failed.state} (${failed.retryCount}/$MAX_WINDOW_RETRIES)")
                    }
                }
                if (!groupTerminal && end.toEpochMilli() > cursor) contiguous = false
                if (contiguous && zone == ZoneId.systemDefault()) prefs.advanceSummaryCursor(plan, end.toEpochMilli())
            }
            if (saved > 0) {
                NazunaNotifier.refresh(app, NazunaStatus.AutoSummary("已保存 ${saved} 份总结，可在漫游笔记查看。"))
            }
        } finally {
            withContext(NonCancellable) { scheduleAlarm(app, traceId = traceId) }
        }
    }

    private suspend fun saveWindow(
        app: Context,
        prefs: AppPrefs,
        dao: NightbookDao,
        window: SummaryWindow,
        row: SummaryWindowEntity,
        cutoff: Instant,
        zone: ZoneId,
    ): String {
        if (window.kind == "DAILY") {
            when (val result = LlmReviewClient.run(app, window = window, zone = zone, usageSource = ApiUsageSource.AUTO_REVIEW)) {
                is ReviewOutcome.Success -> prefs.markReviewSucceeded(result.windowEndMillis)
                is ReviewOutcome.Failure -> throw AiException(result.reason)
            }
            return "SAVED"
        }
        val start = row.startMillis
        val end = row.endMillis
        AiMessageFilter.screenPending(app, maxBatches = 2, start = start, end = end, enforceAutoGuard = true)
        val selection = selectReviewNotifications(dao.notifLogsInRange(start, end))
        val stageTransactions = reviewTransactions(dao.transactionsInRange(start, end))
        val hasData = selection.selected.isNotEmpty() || stageTransactions.isNotEmpty()
        if (!hasData && window.start >= cutoff) {
            val state = if (prefs.listenerConnectedAt <= 0) "NO_CAPTURE" else "EMPTY"
            dao.finishStage(row.copy(state = state), null)
            return state
        }
        val lowSignal = stageTransactions.isEmpty() &&
            selection.selected.none { AiMessageFilter.protected(it) } &&
            selection.selected.size < 3
        if (lowSignal && window.start >= cutoff) {
            dao.finishStage(row.copy(state = "SKIPPED_LOW_SIGNAL"), null)
            return "SKIPPED_LOW_SIGNAL"
        }
        val result = LlmReviewClient.runPhasedReview(
            context = app,
            startTime = start,
            endTime = end,
            screen = false,
            zone = zone,
            usageSource = ApiUsageSource.AUTO_REVIEW,
        )
        dao.finishStage(
            row.copy(state = "SAVED"),
            result.toEntity(start, end, prefs.activeModelId, System.currentTimeMillis()),
            result.immediateDrafts + result.laterDrafts,
        )
        return "SAVED"
    }
}
