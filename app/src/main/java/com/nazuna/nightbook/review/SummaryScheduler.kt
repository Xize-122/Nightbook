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

data class CatchUpOutcome(
    val actionableCount: Int,
    val saved: Int,
    val failures: Int,
    val lastFailureReason: String = "",
)

object SummaryScheduler {
    const val ACTION_RUN_SUMMARY = "com.nazuna.nightbook.action.RUN_AUTO_SUMMARY"
    internal const val EARLY_TRIGGER_TOLERANCE_MS = 30_000L
    internal const val MAX_WINDOW_RETRIES = 2
    internal const val EXTRA_SCHEDULED_AT = "scheduled_at"
    private const val TAG = "SummaryScheduler"
    private const val RETRY_MILLIS = 15 * 60 * 1000L
    private const val MANUAL_RETRY_FAILED_LOOKBACK_MS = 48L * 3_600_000L
    private val terminalStates = setOf("EMPTY", "SAVED", "EXPIRED", "NO_CAPTURE", "FAILED_STOPPED", "SKIPPED_LOW_SIGNAL")
    private val runMutex = Mutex()
    private val alarmMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal fun evaluateAutoPauseReason(
        budgetGuardEnabled: Boolean,
        isDeepSeek: Boolean,
        monthlyBudgetYuan: Double,
        monthStartBalance: Double,
        lastKnownBalance: Double,
        dailyLimit: Int,
        todayAutoCalls: Int,
        todayAutoFailures: Int,
    ): String? {
        if (budgetGuardEnabled && isDeepSeek && monthlyBudgetYuan > 0.0 &&
            monthStartBalance > 0.0 && lastKnownBalance >= 0.0
        ) {
            val spent = (monthStartBalance - lastKnownBalance).coerceAtLeast(0.0)
            if (spent >= monthlyBudgetYuan) {
                return "BUDGET_GUARD_PAUSED"
            }
        }
        if (dailyLimit > 0) {
            val successful = (todayAutoCalls - todayAutoFailures).coerceAtLeast(0)
            val hardAttemptCeiling = maxOf(dailyLimit * 2, dailyLimit + 10)
            if (successful >= dailyLimit || todayAutoCalls >= hardAttemptCeiling) {
                return "DAILY_LIMIT_PAUSED"
            }
        }
        return null
    }

    internal fun autoPauseReason(context: Context, prefs: AppPrefs): String? {
        prefs.ensureBillingMonth()
        val tracker = ApiUsageTracker(context)
        return evaluateAutoPauseReason(
            budgetGuardEnabled = prefs.autoAiBudgetGuardEnabled,
            isDeepSeek = isDeepSeekEndpoint(prefs.apiBaseUrl),
            monthlyBudgetYuan = prefs.monthlyBudgetYuan,
            monthStartBalance = prefs.monthStartBalance,
            lastKnownBalance = prefs.lastKnownBalance,
            dailyLimit = prefs.dailyAutoCallLimit,
            todayAutoCalls = tracker.todayAutoCalls(),
            todayAutoFailures = tracker.todayAutoFailures(),
        )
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
        dao: NightbookDao,
        plan: SummaryPlan,
        cursor: Long,
        now: Long,
        zone: ZoneId,
        includeFailedStopped: Boolean = false,
    ): List<DueWindow> {
        val effectiveNow = now + EARLY_TRIGGER_TOLERANCE_MS
        val cutoff = now - 7 * 86_400_000L
        val failedLookback = now - MANUAL_RETRY_FAILED_LOOKBACK_MS
        val rows = dao.summaryWindowsForScheduling(cutoff, effectiveNow)
        val byId = rows.associateBy { it.id }
        val byCoverage = rows.groupBy { it.coverage }
        val unfinished = rows
            .filter {
                it.state in setOf("PENDING", "RETRY", "RUNNING") ||
                    (includeFailedStopped && it.state == "FAILED_STOPPED" && it.endMillis >= failedLookback)
            }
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

    suspend fun runDue(
        context: Context,
        traceId: Long? = null,
        manualCatchUp: Boolean = false,
    ) {
        runDueWithResult(context, traceId, manualCatchUp)
    }

    suspend fun runDueWithResult(
        context: Context,
        traceId: Long? = null,
        manualCatchUp: Boolean = false,
    ): CatchUpOutcome = runMutex.withLock {
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        val plan = prefs.summaryPlan
        val trace = ScheduleTraceLog(app)
        val dao = NightbookDatabase.get(app).dao()
        val now = System.currentTimeMillis()
        val effectiveTraceId = traceId ?: if (manualCatchUp) trace.manualCatchUp(now) else null
        val cursor = prefs.summaryCursor
        val zone = ZoneId.systemDefault()
        val cutoff = Instant.ofEpochMilli(now).minus(7, ChronoUnit.DAYS)
        var saved = 0
        var failures = 0
        var lastFailureReason = ""
        var contiguous = true
        try {
            val due = dueWindows(dao, plan, cursor, now, zone, includeFailedStopped = manualCatchUp)
            val actionable = due.filter { item ->
                val state = item.savedRow?.state
                state !in terminalStates || (manualCatchUp && state == "FAILED_STOPPED")
            }
            val actionableCount = actionable.size
            if (due.isEmpty()) {
                trace.outcome(effectiveTraceId, "NO_DUE_WINDOWS")
                if (manualCatchUp) {
                    NazunaNotifier.refresh(app, NazunaStatus.AutoSummary("当前没有到期或失败的总结窗口需要补跑。"))
                }
            } else if (actionable.isEmpty()) {
                trace.outcome(effectiveTraceId, "ALL_WINDOWS_TERMINAL")
                if (manualCatchUp) {
                    NazunaNotifier.refresh(app, NazunaStatus.AutoSummary("近期到期窗口已处理完毕，无需补跑。"))
                }
            } else if (!manualCatchUp) {
                autoPauseReason(app, prefs)?.let { pauseReason ->
                    trace.outcome(effectiveTraceId, pauseReason)
                    return@withLock CatchUpOutcome(actionableCount, 0, 0, pauseReason)
                }
            }
            var pausedMidRun = false
            for ((end, group) in due.groupBy { it.window.end }) {
                if (pausedMidRun || prefs.summaryPlan != plan || zone != ZoneId.systemDefault()) break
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
                    if (manualCatchUp && row.state == "FAILED_STOPPED") {
                        row = row.copy(state = "PENDING", retryCount = 0)
                        prefs.setSummaryWindowRetryAt(window.id, 0)
                    }
                    if (row.state in terminalStates) {
                        prefs.setSummaryWindowRetryAt(window.id, 0)
                        continue
                    }
                    if (row.state == "RUNNING") {
                        row = failedWindow(row)
                        dao.saveSummaryWindow(row)
                        trace.outcome(effectiveTraceId, "${window.id} · ${row.state} · INTERRUPTED")
                        if (row.state in terminalStates) continue
                    }
                    val expired = window.end <= cutoff
                    if (!manualCatchUp && !expired && prefs.summaryWindowRetryAt(window.id) > System.currentTimeMillis()) {
                        groupTerminal = false
                        trace.outcome(effectiveTraceId, "${window.id} · RETRY_WAIT")
                        continue
                    }
                    if (!manualCatchUp && !expired) {
                        val pauseReason = autoPauseReason(app, prefs)
                        if (pauseReason != null) {
                            groupTerminal = false
                            pausedMidRun = true
                            trace.outcome(effectiveTraceId, "${window.id} · $pauseReason")
                            break
                        }
                    }
                    try {
                        if (expired) {
                            dao.saveSummaryWindow(row.copy(state = "EXPIRED"))
                            trace.outcome(effectiveTraceId, "${window.id} · EXPIRED")
                        } else {
                            dao.saveSummaryWindow(row.copy(state = "RUNNING"))
                            val state = saveWindow(
                                app = app,
                                prefs = prefs,
                                dao = dao,
                                window = window,
                                row = row,
                                cutoff = cutoff,
                                zone = zone,
                                manualCatchUp = manualCatchUp,
                            )
                            if (state == "SAVED") saved++
                            trace.outcome(effectiveTraceId, "${window.id} · $state")
                            prefs.lastAutoSummaryMillis = maxOf(prefs.lastAutoSummaryMillis, row.endMillis)
                        }
                        prefs.setSummaryWindowRetryAt(window.id, 0)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.w(TAG, "Summary window failed", failure)
                        val shortReason = failure.message
                            ?.replace(Regex("\\s+"), " ")
                            ?.trim()
                            ?.take(120)
                            .orEmpty()
                        failures++
                        if (shortReason.isNotBlank()) lastFailureReason = shortReason
                        val failed = failedWindow(row)
                        try {
                            dao.saveSummaryWindow(failed)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (writeFailure: Exception) {
                            groupTerminal = false
                            prefs.setSummaryWindowRetryAt(window.id, System.currentTimeMillis() + RETRY_MILLIS)
                            trace.outcome(effectiveTraceId, "${window.id} · RETRY_STATE_WRITE_FAILED")
                            Log.w(TAG, "Unable to save summary retry state", writeFailure)
                            continue
                        }
                        val retrying = failed.state == "RETRY"
                        if (retrying) groupTerminal = false
                        prefs.setSummaryWindowRetryAt(
                            window.id,
                            if (retrying) System.currentTimeMillis() + RETRY_MILLIS else 0,
                        )
                        val suffix = if (shortReason.isNotBlank()) " · $shortReason" else ""
                        trace.outcome(effectiveTraceId, "${window.id} · ${failed.state} (${failed.retryCount}/$MAX_WINDOW_RETRIES)$suffix")
                        if (window.kind == "DAILY" || failed.state == "FAILED_STOPPED" || manualCatchUp) {
                            prefs.markReviewFailed(shortReason.ifBlank { "定时复盘失败（${window.id}），请点此补跑或检查调度日志。" })
                        }
                    }
                }
                if (!groupTerminal && end.toEpochMilli() > cursor) contiguous = false
                if (contiguous && zone == ZoneId.systemDefault()) prefs.advanceSummaryCursor(plan, end.toEpochMilli())
            }
            if (manualCatchUp && actionableCount > 0 && failures == 0) {
                prefs.markReviewSucceeded(maxOf(prefs.lastAutoSummaryMillis, System.currentTimeMillis()))
            }
            if (saved > 0) {
                NazunaNotifier.refresh(app, NazunaStatus.AutoSummary("已保存 ${saved} 份总结，可在漫游笔记查看。"))
            } else if (manualCatchUp && failures > 0) {
                val hint = lastFailureReason.ifBlank { "请打开夜行契约 → 复盘与调度查看详情。" }
                NazunaNotifier.refresh(app, NazunaStatus.AutoSummary("补跑失败：$hint"))
            }
            CatchUpOutcome(actionableCount, saved, failures, lastFailureReason)
        } finally {
            withContext(NonCancellable) { scheduleAlarm(app, traceId = effectiveTraceId) }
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
        manualCatchUp: Boolean = false,
    ): String {
        val usageSource = if (manualCatchUp) ApiUsageSource.MANUAL_REVIEW else ApiUsageSource.AUTO_REVIEW
        if (window.kind == "DAILY") {
            when (val result = LlmReviewClient.run(app, window = window, zone = zone, usageSource = usageSource)) {
                is ReviewOutcome.Success -> prefs.markReviewSucceeded(result.windowEndMillis)
                is ReviewOutcome.Failure -> throw AiException(result.reason)
            }
            return "SAVED"
        }
        val start = row.startMillis
        val end = row.endMillis
        AiMessageFilter.screenPending(
            context = app,
            maxBatches = if (manualCatchUp) 3 else 2,
            start = start,
            end = end,
            enforceAutoGuard = !manualCatchUp,
            usageSource = usageSource,
        )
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
            usageSource = usageSource,
        )
        dao.finishStage(
            row.copy(state = "SAVED"),
            result.toEntity(start, end, prefs.activeModelId, System.currentTimeMillis()),
            result.immediateDrafts + result.laterDrafts,
        )
        return "SAVED"
    }
}
