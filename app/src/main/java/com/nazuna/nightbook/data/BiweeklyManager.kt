package com.nazuna.nightbook.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Natural, non-overlapping 14-day periods. The anchor is a Monday; app-local midnight is the
 * boundary. This is intentionally independent from ISO week numbering so 53-week years do not
 * shift the cycle.
 */
internal val BIWEEKLY_ANCHOR: LocalDate = LocalDate.of(2024, 1, 1)

internal fun biweeklyPeriodStart(date: LocalDate): LocalDate {
    val days = ChronoUnit.DAYS.between(BIWEEKLY_ANCHOR, date)
    val periodIndex = Math.floorDiv(days, BIWEEKLY_PERIOD_DAYS)
    return BIWEEKLY_ANCHOR.plusDays(periodIndex * BIWEEKLY_PERIOD_DAYS)
}

internal fun biweeklyPeriodEndExclusive(date: LocalDate): LocalDate =
    biweeklyPeriodStart(date).plusDays(BIWEEKLY_PERIOD_DAYS)

private const val BIWEEKLY_PERIOD_DAYS = 14L

data class CleanupCounts(
    val notificationLogs: Int = 0,
    val dailyReviews: Int = 0,
    val phasedReviews: Int = 0,
    val chatMessages: Int = 0,
) {
    val reviewRecords: Int get() = dailyReviews + phasedReviews
    val total: Int get() = notificationLogs + reviewRecords + chatMessages
}

data class AutoCleanupResult(
    val ran: Boolean,
    val cutoffMillis: Long? = null,
    val deleted: CleanupCounts = CleanupCounts(),
)

/**
 * Data retention for the three disposable tables only.
 *
 * The permanent red line is enforced by what this object can call: notification logs, daily
 * reviews and chat history. AppPrefs, monthly_stats, transactions and todos are never deleted.
 */
object BiweeklyManager {
    fun currentPeriodStart(date: LocalDate = LocalDate.now()): LocalDate =
        biweeklyPeriodStart(date)

    fun currentPeriodEndExclusive(date: LocalDate = LocalDate.now()): LocalDate =
        biweeklyPeriodEndExclusive(date)

    /**
     * On the first launch after a period rollover, keep the immediately previous 14-day period
     * and delete only data older than its start. On first installation (or an unaligned old
     * preference) it merely stores the current start and performs no deletion.
     */
    suspend fun checkAndRunAutoCleanup(context: Context): AutoCleanupResult =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val prefs = AppPrefs(app)
            val today = LocalDate.now()
            val currentStart = biweeklyPeriodStart(today)
            val stored = runCatching {
                LocalDate.parse(prefs.currentBiweeklyStartDate)
            }.getOrNull()

            if (stored == null || !isAlignedToPeriod(stored)) {
                prefs.currentBiweeklyStartDate = currentStart.toString()
                return@withContext AutoCleanupResult(ran = false)
            }
            if (!currentStart.isAfter(stored)) {
                return@withContext AutoCleanupResult(ran = false)
            }

            val cutoff = currentStart
                .minusDays(BIWEEKLY_PERIOD_DAYS)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            val deleted = deleteDataInRange(
                context = app,
                startMillis = 0L,
                endMillisExclusive = cutoff,
                preserveRecoverableNotifications = true,
                includeNotifLogs = true,
                includeDailyReviews = true,
                includeChatMessages = true,
            )
            prefs.currentBiweeklyStartDate = currentStart.toString()
            AutoCleanupResult(ran = true, cutoffMillis = cutoff, deleted = deleted)
        }

    /** Preview counts for a manual range deletion; never changes data. */
    suspend fun countDataInRange(
        context: Context,
        startMillis: Long,
        endMillisExclusive: Long,
        includeNotifLogs: Boolean = true,
        includeDailyReviews: Boolean = true,
        includeChatMessages: Boolean = true,
    ): CleanupCounts = withContext(Dispatchers.IO) {
        if (endMillisExclusive <= startMillis) return@withContext CleanupCounts()
        val dao = NightbookDatabase.get(context.applicationContext).dao()
        CleanupCounts(
            notificationLogs = if (includeNotifLogs) {
                dao.countNotifLogsInRange(startMillis, endMillisExclusive).toDisplayCount()
            } else {
                0
            },
            dailyReviews = if (includeDailyReviews) {
                dao.countDailyReviewsInRange(startMillis, endMillisExclusive).toDisplayCount()
            } else {
                0
            },
            phasedReviews = if (includeDailyReviews) {
                dao.countPhasedReviewsInRange(startMillis, endMillisExclusive).toDisplayCount()
            } else {
                0
            },
            chatMessages = if (includeChatMessages) {
                dao.countChatMessagesInRange(startMillis, endMillisExclusive).toDisplayCount()
            } else {
                0
            },
        )
    }

    /**
     * Deletes only the explicitly selected disposable tables. Confirmed transactions, todos,
     * AppPrefs and monthly_stats are not reachable from this method.
     */
    suspend fun deleteDataInRange(
        context: Context,
        startMillis: Long,
        endMillisExclusive: Long,
        includeNotifLogs: Boolean = true,
        includeDailyReviews: Boolean = true,
        includeChatMessages: Boolean = true,
        preserveRecoverableNotifications: Boolean = false,
    ): CleanupCounts = withContext(Dispatchers.IO) {
        if (endMillisExclusive <= startMillis) return@withContext CleanupCounts()
        val dao = NightbookDatabase.get(context.applicationContext).dao()
        CleanupCounts(
            notificationLogs = if (includeNotifLogs) {
                if (preserveRecoverableNotifications) {
                    dao.deleteRetainedNotifLogsInRange(startMillis, endMillisExclusive, System.currentTimeMillis())
                } else dao.deleteNotifLogsInRange(startMillis, endMillisExclusive)
            } else {
                0
            },
            dailyReviews = if (includeDailyReviews) {
                dao.deleteDailyReviewsInRange(startMillis, endMillisExclusive)
            } else {
                0
            },
            phasedReviews = if (includeDailyReviews) {
                dao.deletePhasedReviewsInRange(startMillis, endMillisExclusive)
            } else {
                0
            },
            chatMessages = if (includeChatMessages) {
                dao.deleteChatMessagesInRange(startMillis, endMillisExclusive)
            } else {
                0
            },
        )
    }

    private fun isAlignedToPeriod(value: LocalDate): Boolean =
        ChronoUnit.DAYS.between(BIWEEKLY_ANCHOR, value) % BIWEEKLY_PERIOD_DAYS == 0L

    private fun Long.toDisplayCount(): Int =
        coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}
