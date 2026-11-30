package com.nazuna.nightbook.review

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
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
    private const val TAG = "SummaryScheduler"
    private const val RETRY_MILLIS = 15 * 60 * 1000L
    private val terminalStates = setOf("EMPTY", "SAVED", "EXPIRED", "NO_CAPTURE")
    private val runMutex = Mutex()
    private val alarmMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal fun due(plan: SummaryPlan, cursor: Long, now: Long, zone: ZoneId): List<SummaryWindow> {
        val effectiveNow = now + EARLY_TRIGGER_TOLERANCE_MS
        if (cursor >= effectiveNow) return emptyList()
        val start = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate().minusDays(1)
        val end = Instant.ofEpochMilli(effectiveNow).atZone(zone).toLocalDate()
        return plan.windows(start, end, zone).filter { it.end.toEpochMilli() in (cursor + 1)..effectiveNow }
    }

    private data class DueWindow(val window: SummaryWindow, val savedRow: SummaryWindowEntity?)

    private suspend fun dueWindows(
        dao: NightbookDao, plan: SummaryPlan, cursor: Long, now: Long, zone: ZoneId,
    ): List<DueWindow> {
        val effectiveNow = now + EARLY_TRIGGER_TOLERANCE_MS
        val rows = dao.summaryWindowsForScheduling(cursor, effectiveNow).associateBy { it.id }
        val unfinished = rows.values.filter {
            val enabled = if (it.kind == "DAILY") plan.daily else plan.stages
            enabled && (it.state == "PENDING" || it.state == "RETRY")
        }.map {
            SummaryWindow(it.id, it.kind, LocalDate.parse(it.reportDate),
                Instant.ofEpochMilli(it.startMillis), Instant.ofEpochMilli(it.endMillis))
        }
        return (unfinished + due(plan, cursor, now, zone)).distinctBy { it.id }
            .sortedWith(compareBy({ it.end }, { it.kind == "DAILY" }, { it.start }))
            .map { DueWindow(it, rows[it.id]) }
    }

    fun diagnoseScheduleHealth(context: Context): SummaryScheduleHealth {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarm?.canScheduleExactAlarms() == true
        return SummaryScheduleHealth(exact, power?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }

    fun scheduleNext(context: Context, startFailed: Boolean = false, jobQueued: Boolean = false): Job =
        scope.launch { scheduleAlarm(context.applicationContext, watchdog = startFailed || jobQueued) }

    private suspend fun scheduleAlarm(app: Context, watchdog: Boolean = false): Unit = alarmMutex.withLock {
        try {
            val prefs = AppPrefs(app)
            val plan = prefs.summaryPlan
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val cursor = prefs.summaryCursor
            val effectiveNow = now + EARLY_TRIGGER_TOLERANCE_MS
            val dao = NightbookDatabase.get(app).dao()
            val pending = dueWindows(dao, plan, cursor, now, zone).filter { it.savedRow?.state !in terminalStates }
            val floor = now + if (watchdog) RETRY_MILLIS else 2_000L
            val dueTarget = pending.minOfOrNull {
                maxOf(floor, it.window.end.toEpochMilli(), prefs.summaryWindowRetryAt(it.window.id))
            }
            val next = plan.next(Instant.ofEpochMilli(maxOf(effectiveNow, cursor)), zone)
                .firstOrNull()?.first()?.end?.toEpochMilli()
            val target = listOfNotNull(dueTarget, next).minOrNull()
            val alarm = app.getSystemService(AlarmManager::class.java) ?: return@withLock
            val pendingIntent = PendingIntent.getBroadcast(
                app, 7502, Intent(app, SummaryAlarmReceiver::class.java).setAction(ACTION_RUN_SUMMARY),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            if (target == null) {
                alarm.cancel(pendingIntent)
                return@withLock
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarm.canScheduleExactAlarms()) {
                try {
                    alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pendingIntent)
                    return@withLock
                } catch (_: SecurityException) {
                    // The permission can change between the check and scheduling.
                }
            }
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pendingIntent)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "Unable to schedule summary", failure)
        }
    }

    suspend fun runDue(context: Context): Unit = runMutex.withLock {
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        val plan = prefs.summaryPlan
        val dao = NightbookDatabase.get(app).dao()
        val now = System.currentTimeMillis()
        val cursor = prefs.summaryCursor
        val zone = ZoneId.systemDefault()
        val cutoff = Instant.ofEpochMilli(now).minus(7, ChronoUnit.DAYS)
        var saved = 0
        var contiguous = true
        try {
            for ((end, group) in dueWindows(dao, plan, cursor, now, zone).groupBy { it.window.end }) {
                if (prefs.summaryPlan != plan || zone != ZoneId.systemDefault()) break
                // Start the job on an early alarm, then read the full window once it closes.
                val untilEnd = end.toEpochMilli() - System.currentTimeMillis()
                if (untilEnd in 1..EARLY_TRIGGER_TOLERANCE_MS) delay(untilEnd)
                if (end.toEpochMilli() > System.currentTimeMillis() ||
                    prefs.summaryPlan != plan || zone != ZoneId.systemDefault()
                ) break
                var groupTerminal = true
                for ((window, stored) in group) {
                    val row = stored ?: dao.summaryWindow(window.id) ?: SummaryWindowEntity(
                        id = window.id, reportDate = window.reportDate.toString(), kind = window.kind,
                        startMillis = window.start.toEpochMilli(), endMillis = window.end.toEpochMilli(),
                        state = "PENDING",
                    )
                    if (row.state in terminalStates) {
                        prefs.setSummaryWindowRetryAt(window.id, 0)
                        continue
                    }
                    val expired = window.end <= cutoff
                    if (!expired && prefs.summaryWindowRetryAt(window.id) > System.currentTimeMillis()) {
                        groupTerminal = false
                        continue
                    }
                    try {
                        if (expired) {
                            dao.saveSummaryWindow(row.copy(state = "EXPIRED"))
                        } else {
                            dao.saveSummaryWindow(row.copy(state = "PENDING"))
                            if (saveWindow(app, prefs, dao, window, row, cutoff, zone)) saved++
                            prefs.lastAutoSummaryMillis = maxOf(prefs.lastAutoSummaryMillis, row.endMillis)
                        }
                        prefs.setSummaryWindowRetryAt(window.id, 0)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        groupTerminal = false
                        Log.w(TAG, "Summary window failed", failure)
                        prefs.setSummaryWindowRetryAt(window.id, System.currentTimeMillis() + RETRY_MILLIS)
                        try {
                            dao.saveSummaryWindow(row.copy(state = "RETRY"))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (writeFailure: Exception) {
                            Log.w(TAG, "Unable to save summary retry state", writeFailure)
                        }
                    }
                }
                if (!groupTerminal && end.toEpochMilli() > cursor) contiguous = false
                if (contiguous && zone == ZoneId.systemDefault()) prefs.advanceSummaryCursor(plan, end.toEpochMilli())
            }
            if (saved > 0) {
                NazunaNotifier.refresh(app, NazunaStatus.AutoSummary("已保存 ${saved} 份总结，可在漫游笔记查看。"))
            }
        } finally {
            withContext(NonCancellable) { scheduleAlarm(app) }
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
    ): Boolean {
        if (window.kind == "DAILY") {
            when (val result = LlmReviewClient.run(app, window = window, zone = zone)) {
                is ReviewOutcome.Success -> prefs.markReviewSucceeded(result.windowEndMillis)
                is ReviewOutcome.Failure -> throw AiException(result.reason)
            }
            return true
        }
        val start = row.startMillis
        val end = row.endMillis
        AiMessageFilter.screenPending(app, maxBatches = 3, start = start, end = end)
        val hasData = dao.countNotifLogsInRange(start, end) > 0 ||
            reviewTransactions(dao.transactionsInRange(start, end)).isNotEmpty()
        if (!hasData && window.start >= cutoff) {
            val state = if (prefs.listenerConnectedAt <= 0) "NO_CAPTURE" else "EMPTY"
            dao.finishStage(row.copy(state = state), null)
            return false
        }
        val result = LlmReviewClient.runPhasedReview(app, start, end, screen = false, zone = zone)
        dao.finishStage(
            row.copy(state = "SAVED"),
            result.toEntity(start, end, prefs.activeModelId, System.currentTimeMillis()),
            result.immediateDrafts + result.laterDrafts,
        )
        return true
    }
}
