package com.nazuna.nightbook.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * All millisecond ranges are half-open: [start, endExclusive).
 * All date ranges use zero-padded yyyy-MM-dd keys and are also half-open.
 */
@Dao
abstract class NightbookDao {
    // ----- Notifications -----

    @Insert
    abstract suspend fun insertNotifLog(row: NotifLogEntity): Long

    @Update
    abstract suspend fun updateNotifLog(row: NotifLogEntity): Int

    @Query("DELETE FROM notif_logs WHERE id = :id")
    abstract suspend fun deleteNotifLog(id: Long): Int

    @Query(
        "SELECT * FROM notif_logs " +
            "WHERE timestamp >= :start AND timestamp < :endExclusive " +
            "ORDER BY timestamp DESC, id DESC"
    )
    abstract fun observeNotifLogs(start: Long, endExclusive: Long): Flow<List<NotifLogEntity>>

    @Query(
        "SELECT * FROM notif_logs " +
            "WHERE timestamp >= :start AND timestamp < :endExclusive AND excludedUntil IS NULL " +
            "ORDER BY timestamp DESC, id DESC"
    )
    abstract suspend fun notifLogsInRange(start: Long, endExclusive: Long): List<NotifLogEntity>

    @Query(
        "SELECT COUNT(*) FROM notif_logs WHERE timestamp >= :start AND timestamp < :endExclusive AND excludedUntil IS NULL",
    )
    abstract suspend fun countNotifLogsInRange(start: Long, endExclusive: Long): Long

    @Query("DELETE FROM notif_logs WHERE timestamp >= :start AND timestamp < :endExclusive AND (excludedUntil IS NULL OR excludedUntil <= :now)")
    abstract suspend fun deleteRetainedNotifLogsInRange(start: Long, endExclusive: Long, now: Long): Int

    @Query("DELETE FROM notif_logs WHERE timestamp >= :start AND timestamp < :endExclusive")
    abstract suspend fun deleteNotifLogsInRange(start: Long, endExclusive: Long): Int

    @Query("DELETE FROM notif_logs WHERE excludedUntil <= :now OR (excludedUntil IS NULL AND timestamp < :cutoffExclusive AND (retryAt IS NULL OR aiScreened = 1 OR retryAt <= :now))")
    abstract suspend fun deleteExpiredNotifLogs(cutoffExclusive: Long, now: Long): Int

    @Query(
        "SELECT COUNT(*) FROM notif_logs WHERE timestamp >= :start AND timestamp < :endExclusive",
    )
    abstract suspend fun countAllNotifLogsInRange(start: Long, endExclusive: Long): Long

    @Query(
        "SELECT * FROM notif_logs WHERE aiScreened = 0 AND (retryAt IS NULL OR retryAt <= :now) " +
            "AND (:start = -9223372036854775808 OR :end = -9223372036854775808 OR (timestamp >= :start AND timestamp < :end)) " +
            "ORDER BY timestamp DESC, id DESC LIMIT :limit",
    )
    abstract suspend fun unscreenedNotifLogs(limit: Int, now: Long, start: Long, end: Long): List<NotifLogEntity>

    @Query("SELECT * FROM notif_logs WHERE excludedUntil > :now ORDER BY excludedUntil DESC")
    abstract suspend fun excludedNotifLogs(now: Long): List<NotifLogEntity>

    @Query("UPDATE notif_logs SET excludedUntil = NULL, aiScreened = 1, assessment = NULL, retryAt = NULL WHERE id = :id AND excludedUntil > :now")
    abstract suspend fun restoreNotifLog(id: Long, now: Long): Int

    @Query("SELECT * FROM notif_logs WHERE id = :id")
    abstract suspend fun notifLog(id: Long): NotifLogEntity?

    @Query("SELECT COUNT(*) FROM notif_logs WHERE aiScreened = 0")
    abstract suspend fun countUnscreenedNotifLogs(): Int

    @Query("UPDATE notif_logs SET aiScreened = 1 WHERE id IN (:ids)")
    abstract suspend fun markNotifLogsScreened(ids: List<Long>): Int

    @Query("DELETE FROM notif_logs WHERE id IN (:ids)")
    abstract suspend fun deleteNotifLogsByIds(ids: List<Long>): Int

    /** Keep the notification log intentionally tiny: anything older than seven days is discarded. */
    suspend fun cleanupOldNotifLogs(now: Long = System.currentTimeMillis()): Int =
        deleteExpiredNotifLogs(now - SEVEN_DAYS_MILLIS, now)

    // ----- Money -----

    @Insert
    abstract suspend fun insertTransaction(row: TransactionEntity): Long

    @Query(
        """
        SELECT TRIM(itemTitle) AS title FROM (
            SELECT itemTitle, timestamp FROM transactions
            WHERE status = 'CONFIRMED' AND TRIM(itemTitle) != ''
            ORDER BY timestamp DESC, id DESC LIMIT 200
        )
        GROUP BY TRIM(itemTitle)
        ORDER BY COUNT(*) DESC, MAX(timestamp) DESC, title
        LIMIT :limit
        """,
    )
    abstract suspend fun recentFrequentItemTitles(limit: Int = 8): List<String>

    @Query(
        """
        SELECT TRIM(itemTitle) FROM transactions
        WHERE status = 'CONFIRMED' AND TRIM(itemTitle) != ''
            AND TRIM(merchant) = TRIM(:merchant) COLLATE NOCASE
        ORDER BY timestamp DESC, id DESC LIMIT 1
        """,
    )
    abstract suspend fun latestItemTitleForMerchant(merchant: String): String?

    @Query("SELECT * FROM transactions WHERE sourceKey = :key")
    abstract fun observeReceipt(key: String): Flow<TransactionEntity?>

    @Query("SELECT * FROM transactions WHERE sourceKey = :sourceKey")
    abstract suspend fun transactionBySource(sourceKey: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE id = :id")
    abstract suspend fun transaction(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE status = 'CONFIRMED' AND type = 'EXPENSE' AND purpose != 'PERSONAL' ORDER BY timestamp DESC")
    abstract fun observeReceivables(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE settlesId = :id AND status = 'CONFIRMED'")
    abstract suspend fun settlements(id: Long): List<TransactionEntity>

    @Query("SELECT * FROM todos WHERE transactionId = :id ORDER BY id")
    abstract suspend fun todosForTransaction(id: Long): List<TodoEntity>

    @Query("SELECT * FROM notif_logs WHERE sourceKey = :sourceKey")
    abstract suspend fun notificationBySource(sourceKey: String): NotifLogEntity?

    @Transaction
    open suspend fun captureNotification(log: NotifLogEntity, payment: TransactionEntity?): Boolean {
        val source = requireNotNull(log.sourceKey)
        if (notificationBySource(source) != null || transactionBySource(source) != null) return false
        insertNotifLog(log)
        if (payment != null && payment.sourceKey?.let { transactionBySource(it) } == null) insertTransaction(payment)
        return true
    }

    @Transaction
    open suspend fun saveBillWithTodo(
        row: TransactionEntity, todo: TodoEntity?, mergeId: Long? = null, screenshotUri: String? = null,
    ): Long {
        screenshotUri?.let { uri ->
            screenshot(uri)?.state?.removePrefix("SAVED:")?.toLongOrNull()?.let { return it }
        }
        if (mergeId == null) {
            row.sourceKey?.let { key ->
                transactionBySource(key)?.let { found ->
                    if (screenshotUri != null) setScreenshotState(screenshotUri, "SAVED:${found.id}")
                    return found.id
                }
            }
        }
        row.settlesId?.let { id ->
            val original = requireNotNull(transaction(id))
            require(original.type == "EXPENSE" && original.status == "CONFIRMED" && row.type == "INCOME")
            val available = Ledger.receivable(original) - settlements(id).filter { it.id != row.id }.sumOf { Ledger.cents(it.amount) }
            require(Ledger.cents(row.amount) in 1..available) { "核销金额超出未结余额" }
        }
        val id = if (mergeId == null) insertTransaction(row) else {
            val found = requireNotNull(transaction(mergeId))
            require(found.status != "IGNORED" || found.sourceKey == row.sourceKey)
            correctTransaction(
                row.copy(
                    id = mergeId,
                    sourceKey = found.sourceKey ?: row.sourceKey,
                    itemTitle = row.itemTitle.ifBlank { found.itemTitle },
                ),
            )
            mergeId
        }
        if (todo != null) insertTodo(todo.copy(transactionId = id))
        if (screenshotUri != null) setScreenshotState(screenshotUri, "SAVED:$id")
        return id
    }

    @Update
    abstract suspend fun updateTransaction(row: TransactionEntity): Int

    @Query("DELETE FROM transactions WHERE id = :id")
    protected abstract suspend fun removeTransaction(id: Long): Int

    @Query("UPDATE todos SET transactionId = NULL WHERE transactionId = :id")
    protected abstract suspend fun unlinkBillTodos(id: Long)

    @Query("SELECT COUNT(*) FROM transactions WHERE settlesId = :id")
    protected abstract suspend fun settlementCount(id: Long): Int

    @Transaction
    open suspend fun deleteTransaction(id: Long): Int {
        require(settlementCount(id) == 0) { "请先处理已关联的核销" }
        unlinkBillTodos(id)
        return removeTransaction(id)
    }

    @Transaction
    open suspend fun correctTransaction(row: TransactionEntity) {
        val original = requireNotNull(transaction(row.id))
        require(row.personalCents == null || row.personalCents in 0..Ledger.cents(row.amount))
        val recovered = settlements(row.id).sumOf { Ledger.cents(it.amount) }
        require(Ledger.receivable(row) >= recovered) { "修改后的应收低于已核销金额" }
        if (original.settlesId != null) {
            val source = requireNotNull(transaction(original.settlesId))
            val available = Ledger.receivable(source) -
                settlements(source.id).filter { it.id != row.id }.sumOf { Ledger.cents(it.amount) }
            require(row.type == "INCOME" && Ledger.cents(row.amount) in 1..available)
        }
        check(updateTransaction(row) == 1)
    }

    @Transaction
    open suspend fun setTransactionStatus(id: Long, status: String): Int {
        val row = transaction(id) ?: return 0
        if (status != "CONFIRMED") require(settlementCount(id) == 0) { "请先处理已关联的核销" }
        correctTransaction(row.copy(status = status))
        return 1
    }

    @Query(
        "SELECT * FROM transactions " +
            "WHERE timestamp >= :start AND timestamp < :endExclusive " +
            "ORDER BY timestamp DESC, id DESC"
    )
    abstract fun observeTransactions(start: Long, endExclusive: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE status = 'PENDING' ORDER BY timestamp DESC, id DESC")
    abstract fun observePendingTransactions(): Flow<List<TransactionEntity>>

    @Query(
        "SELECT * FROM transactions " +
            "WHERE timestamp >= :start AND timestamp < :endExclusive " +
            "ORDER BY timestamp DESC, id DESC"
    )
    abstract suspend fun transactionsInRange(start: Long, endExclusive: Long): List<TransactionEntity>

    @Query(
        "SELECT COALESCE(SUM(amount), 0.0) FROM transactions " +
            "WHERE type = 'EXPENSE' AND status = 'CONFIRMED' " +
            "AND timestamp >= :start AND timestamp < :endExclusive"
    )
    abstract suspend fun confirmedExpense(start: Long, endExclusive: Long): Double

    // ----- Todos -----

    @Insert
    abstract suspend fun insertTodo(row: TodoEntity): Long

    @Update
    abstract suspend fun updateTodo(row: TodoEntity): Int

    @Query("DELETE FROM todos WHERE id = :id")
    protected abstract suspend fun removeTodo(id: Long): Int

    @Query("UPDATE todos SET parentId = NULL WHERE parentId = :id")
    protected abstract suspend fun unlinkChildTasks(id: Long)

    @Transaction
    open suspend fun deleteTodo(id: Long): Int {
        unlinkChildTasks(id)
        return removeTodo(id)
    }

    @Query(
        """
        DELETE FROM todos WHERE id != :parentId AND id IN (
            WITH RECURSIVE successors(id) AS (
                SELECT id FROM todos WHERE parentId = :parentId
                UNION
                SELECT todos.id FROM todos JOIN successors ON todos.parentId = successors.id
            )
            SELECT id FROM successors
        )
        """,
    )
    abstract suspend fun deleteChildTodos(parentId: Long): Int

    @Transaction
    open suspend fun deleteTodoWithChildren(id: Long): Int {
        deleteChildTodos(id)
        return removeTodo(id)
    }

    @Query("UPDATE todos SET date = :newDate, deferCount = CASE WHEN date != '' AND :newDate > date THEN deferCount + 1 ELSE deferCount END WHERE id = :id")
    abstract suspend fun rescheduleTodo(id: Long, newDate: String): Int

    @Query("UPDATE todos SET status = :status, completedAt = CASE WHEN :status = 'DONE' THEN COALESCE(completedAt, :now) ELSE NULL END WHERE id = :id")
    abstract suspend fun setTodoStatus(id: Long, status: String, now: Long = System.currentTimeMillis()): Int

    @Query("SELECT * FROM todos WHERE id = :id")
    abstract suspend fun todo(id: Long): TodoEntity?

    @Query("SELECT * FROM todos WHERE parentId = :id ORDER BY id")
    abstract fun observeChildren(id: Long): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos WHERE completedAt >= :start AND completedAt < :end ORDER BY completedAt")
    abstract fun observeCompletedTodos(start: Long, end: Long): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos WHERE parentId = :id ORDER BY id")
    abstract suspend fun children(id: Long): List<TodoEntity>

    @Transaction
    open suspend fun saveTaskSteps(parentId: Long, steps: List<TodoEntity>) {
        requireNotNull(todo(parentId))
        val titles = children(parentId).mapTo(mutableSetOf()) { it.title }
        insertTodos(steps.filter { titles.add(it.title) }.map { it.copy(parentId = parentId) })
    }

    @Query("SELECT * FROM todos WHERE date = :date ORDER BY id")
    abstract fun observeTodos(date: String): Flow<List<TodoEntity>>

    fun observeTodosByDate(date: String): Flow<List<TodoEntity>> = observeTodos(date)

    @Query("SELECT * FROM todos WHERE status = 'PENDING' ORDER BY date, id")
    abstract fun observePendingTodos(): Flow<List<TodoEntity>>

    @Query(
        "SELECT * FROM todos WHERE (date = :date OR date = '') AND status IN ('ACTIVE', 'DONE') ORDER BY id"
    )
    abstract fun observeOpenAndDoneTodos(date: String): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos WHERE date >= :start AND date < :endExclusive ORDER BY date, id")
    abstract suspend fun todosInRange(start: String, endExclusive: String): List<TodoEntity>

    @Query(
        "SELECT * FROM todos " +
            "WHERE status IN ('PENDING', 'ACTIVE') AND date < :tomorrow " +
            "ORDER BY date DESC, id DESC LIMIT 60"
    )
    abstract suspend fun unfinishedTodosBefore(tomorrow: String): List<TodoEntity>

    @Query("SELECT * FROM todos WHERE status IN ('PENDING', 'ACTIVE') OR date >= :recentDate ORDER BY date DESC, id DESC")
    abstract suspend fun reviewTodoCandidates(recentDate: String): List<TodoEntity>

    internal suspend fun findReviewTodoMatch(draft: TodoEntity): ReviewTodoMatcher.Match? =
        ReviewTodoMatcher.find(draft, reviewTodoCandidates(recentTodoCutoffDate()))

    /**
     * The todo schema has no CONFIRMED status: AI drafts become ACTIVE on confirmation and DONE
     * on completion. Both, plus IGNORED, form the positive/negative feedback sample.
     */
    @Query(
        "SELECT * FROM todos WHERE status IN ('ACTIVE', 'DONE', 'IGNORED') " +
            "ORDER BY date DESC, id DESC LIMIT :limit",
    )
    abstract suspend fun recentTodoFeedbackSamples(limit: Int = 10): List<TodoEntity>

    /** Exact CONFIRMED/IGNORED sample set for the money feedback side of the prompt. */
    @Query(
        "SELECT * FROM transactions WHERE status IN ('CONFIRMED', 'IGNORED') " +
            "ORDER BY timestamp DESC, id DESC LIMIT :limit",
    )
    abstract suspend fun recentTransactionFeedbackSamples(limit: Int = 10): List<TransactionEntity>

    // ----- Nightly review -----

    @Upsert
    abstract suspend fun upsertDailyReview(row: DailyReviewEntity)

    /** Keeps the review and its newly drafted todos all-or-nothing, preserving biweekly sections. */
    @Transaction
    open suspend fun saveNightlyReview(
        review: DailyReviewEntity,
        newTodos: List<TodoEntity>,
        forceReplace: Boolean = false,
    ) {
        val current = dailyReview(review.date)
        if (current == null) {
            upsertDailyReview(review)
        } else {
            val useIncoming = forceReplace ||
                (current.coverageEnd ?: current.createdAt) <= (review.coverageEnd ?: review.createdAt)
            val latest = if (useIncoming) review else current
            val other = if (useIncoming) current else review
            val merged = if (latest.reviewType != "BIWEEKLY" && other.reviewType == "BIWEEKLY") {
                val comparison = other.summary.substringAfter(BIWEEKLY_REVIEW_SEPARATOR, other.summary)
                latest.copy(
                    summary = latest.summary.trimEnd() + BIWEEKLY_REVIEW_SEPARATOR + comparison,
                    reviewType = "BIWEEKLY",
                )
            } else {
                latest
            }
            if (merged != current) upsertDailyReview(merged)
        }
        saveReviewTodos(newTodos)
    }

    private suspend fun saveReviewTodos(drafts: List<TodoEntity>) {
        if (drafts.isEmpty()) return
        val existing = reviewTodoCandidates(recentTodoCutoffDate()).toMutableList()
        for (draft in drafts) {
            val match = ReviewTodoMatcher.find(draft, existing)
            if (match?.duplicate == true) continue
            val row = draft.copy(similarityNote = match?.let { ReviewTodoMatcher.note(it.existing) })
            existing += row.copy(id = insertTodo(row))
        }
    }

    private fun recentTodoCutoffDate(): String = LocalDate.now().minusDays(14).toString()

    @Transaction
    open suspend fun saveManualStage(review: PhasedReviewEntity, todos: List<TodoEntity>) {
        insertPhasedReview(review)
        saveReviewTodos(todos)
    }

    @Query("UPDATE todos SET status = 'ACTIVE', date = :date, similarityNote = :note WHERE id = :id AND status = 'PENDING'")
    protected abstract suspend fun activateReviewTodo(id: Long, date: String, note: String?): Int

    @Transaction
    open suspend fun confirmReviewTodo(id: Long, date: String): Int {
        require(date.isNotBlank())
        val draft = todo(id)?.takeIf { it.status == "PENDING" } ?: return 0
        val match = findReviewTodoMatch(draft.copy(date = date))
        if (match?.duplicate == true) return -1
        return activateReviewTodo(id, date, match?.let { ReviewTodoMatcher.note(it.existing) })
    }

    @Transaction
    open suspend fun addConfirmedReviewTodo(todo: TodoEntity): Boolean {
        val match = findReviewTodoMatch(todo)
        if (match?.duplicate == true) return false
        insertTodo(todo.copy(status = "ACTIVE", similarityNote = match?.let { ReviewTodoMatcher.note(it.existing) }))
        return true
    }

    @Query(
        "SELECT * FROM summary_windows WHERE endMillis <= :until " +
            "AND (endMillis > :cursor OR state IN ('PENDING', 'RETRY', 'RUNNING'))",
    )
    internal abstract suspend fun summaryWindowsForScheduling(cursor: Long, until: Long): List<SummaryWindowEntity>

    @Query("SELECT * FROM summary_windows WHERE id = :id")
    abstract suspend fun summaryWindow(id: String): SummaryWindowEntity?

    @Query("SELECT * FROM summary_windows WHERE reportDate = :date ORDER BY endMillis, startMillis")
    abstract fun observeSummaryWindows(date: String): Flow<List<SummaryWindowEntity>>

    @Query("SELECT * FROM summary_windows WHERE reportDate = :date ORDER BY endMillis, startMillis")
    abstract suspend fun summaryWindows(date: String): List<SummaryWindowEntity>

    @Query("SELECT * FROM phased_reviews WHERE id = :id")
    abstract suspend fun phasedReview(id: Long): PhasedReviewEntity?

    @Upsert
    abstract suspend fun saveSummaryWindow(window: SummaryWindowEntity)

    @Transaction
    open suspend fun finishStage(
        window: SummaryWindowEntity,
        review: PhasedReviewEntity?,
        todos: List<TodoEntity> = emptyList(),
    ) {
        if (summaryWindow(window.id)?.state in setOf(
                "SAVED", "EMPTY", "EXPIRED", "NO_CAPTURE", "FAILED_STOPPED", "SKIPPED_LOW_SIGNAL",
            )
        ) return
        val reviewId = review?.let { insertPhasedReview(it) }
        saveReviewTodos(todos)
        saveSummaryWindow(window.copy(reviewId = reviewId))
    }

    @Transaction
    open suspend fun finishDaily(window: SummaryWindowEntity, review: DailyReviewEntity, todos: List<TodoEntity>) {
        if (summaryWindow(window.id)?.state == "SAVED") return
        saveNightlyReview(review, todos)
        saveSummaryWindow(window)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun enqueueScreenshot(row: ScreenshotEntity): Long

    @Query("UPDATE screenshot_inbox SET state = :state WHERE uri = :uri")
    abstract suspend fun setScreenshotState(uri: String, state: String): Int

    @Query("SELECT * FROM screenshot_inbox WHERE state = 'PENDING' ORDER BY capturedAt DESC")
    abstract fun observeScreenshots(): Flow<List<ScreenshotEntity>>

    @Query("SELECT * FROM screenshot_inbox WHERE uri = :uri")
    abstract suspend fun screenshot(uri: String): ScreenshotEntity?

    @Query("SELECT COUNT(*) FROM screenshot_inbox WHERE state = 'PENDING'")
    abstract suspend fun pendingScreenshots(): Int

    @Query("DELETE FROM screenshot_inbox WHERE state != 'PENDING' AND capturedAt >= :start AND capturedAt < :endExclusive")
    abstract suspend fun deleteProcessedScreenshotsInRange(start: Long, endExclusive: Long): Int

    @Query("UPDATE daily_reviews SET confirmedAt = :confirmedAt WHERE date = :date")
    abstract suspend fun markDailyReviewConfirmed(date: String, confirmedAt: Long): Int

    @Query("UPDATE phased_reviews SET confirmedAt = :confirmedAt WHERE id = :id")
    abstract suspend fun markPhasedReviewConfirmed(id: Long, confirmedAt: Long): Int

    @Transaction
    open suspend fun deleteReviewAssociatedDataInRange(start: Long, endExclusive: Long): Int {
        if (endExclusive <= start) return 0
        val deletedLogs = deleteNotifLogsInRange(start, endExclusive)
        deleteProcessedScreenshotsInRange(start, endExclusive)
        return deletedLogs
    }

    @Transaction
    open suspend fun confirmDailyReviewAndClean(
        date: String,
        start: Long?,
        endExclusive: Long?,
        deleteAssociated: Boolean,
        now: Long = System.currentTimeMillis(),
    ): Int {
        markDailyReviewConfirmed(date, now)
        return if (deleteAssociated && start != null && endExclusive != null && endExclusive > start) {
            deleteReviewAssociatedDataInRange(start, endExclusive)
        } else 0
    }

    @Transaction
    open suspend fun confirmPhasedReviewAndClean(
        id: Long,
        start: Long?,
        endExclusive: Long?,
        deleteAssociated: Boolean,
        now: Long = System.currentTimeMillis(),
    ): Int {
        markPhasedReviewConfirmed(id, now)
        return if (deleteAssociated && start != null && endExclusive != null && endExclusive > start) {
            deleteReviewAssociatedDataInRange(start, endExclusive)
        } else 0
    }

    @Query("DELETE FROM daily_reviews WHERE date = :date")
    abstract suspend fun deleteDailyReview(date: String): Int

    @Query("UPDATE daily_reviews SET title = :title, userNote = :userNote WHERE date = :date")
    abstract suspend fun updateDailyReviewMeta(date: String, title: String, userNote: String): Int

    @Query(
        "SELECT * FROM daily_reviews " +
            "WHERE instr(lower(title || ' ' || userNote || ' ' || summary), lower(trim(:keyword))) > 0 " +
            "ORDER BY createdAt DESC, date DESC LIMIT :limit",
    )
    abstract fun observeFilteredDailyReviews(keyword: String, limit: Int): Flow<List<DailyReviewEntity>>

    @Query("SELECT * FROM daily_reviews WHERE date = :date")
    abstract suspend fun dailyReview(date: String): DailyReviewEntity?

    @Query("SELECT * FROM daily_reviews WHERE date = :date")
    abstract fun observeDailyReview(date: String): Flow<DailyReviewEntity?>

    @Query("SELECT * FROM daily_reviews ORDER BY date DESC LIMIT 1")
    abstract fun observeLatestDailyReview(): Flow<DailyReviewEntity?>

    @Query("SELECT * FROM daily_reviews ORDER BY date DESC")
    abstract fun observeReviewHistory(): Flow<List<DailyReviewEntity>>

    @Query("SELECT * FROM daily_reviews ORDER BY date DESC LIMIT :limit")
    abstract fun observeRecentDailyReviews(limit: Int = 30): Flow<List<DailyReviewEntity>>

    @Query("SELECT MIN(date) FROM daily_reviews")
    abstract suspend fun earliestDailyReviewDate(): String?

    @Query("SELECT MIN(timestamp) FROM transactions")
    abstract suspend fun earliestTransactionTimestamp(): Long?

    @Query("SELECT * FROM transactions WHERE status = 'CONFIRMED' AND timestamp >= :start ORDER BY timestamp DESC")
    abstract suspend fun confirmedTransactionsSince(start: Long): List<TransactionEntity>

    @Query("SELECT * FROM notif_logs WHERE timestamp >= :start ORDER BY timestamp ASC")
    abstract suspend fun notifLogsSince(start: Long): List<NotifLogEntity>

    // ----- Night BGM logs (local only, never sent to AI screening) -----

    @Insert
    abstract suspend fun insertNightBgm(row: NightBgmEntity): Long

    @Query("SELECT * FROM night_bgm_logs ORDER BY timestamp DESC, id DESC LIMIT 1")
    abstract suspend fun latestNightBgm(): NightBgmEntity?

    @Query("SELECT * FROM night_bgm_logs WHERE date = :date ORDER BY timestamp DESC, id DESC")
    abstract suspend fun nightBgmsForDate(date: String): List<NightBgmEntity>

    @Query("SELECT * FROM night_bgm_logs WHERE date = :date ORDER BY timestamp DESC, id DESC")
    abstract fun observeNightBgmsForDate(date: String): Flow<List<NightBgmEntity>>

    @Query("SELECT * FROM night_bgm_logs WHERE timestamp >= :start AND timestamp < :endExclusive ORDER BY timestamp DESC, id DESC")
    abstract suspend fun nightBgmsInRange(start: Long, endExclusive: Long): List<NightBgmEntity>

    @Query("SELECT * FROM night_bgm_logs ORDER BY timestamp DESC, id DESC LIMIT :limit")
    abstract fun observeRecentNightBgms(limit: Int = 40): Flow<List<NightBgmEntity>>

    @Query("SELECT * FROM daily_reviews WHERE date >= :start AND date < :endExclusive ORDER BY date DESC")
    abstract fun observeDailyReviews(start: String, endExclusive: String): Flow<List<DailyReviewEntity>>

    @Query("SELECT * FROM daily_reviews WHERE date >= :start AND date < :endExclusive ORDER BY date DESC")
    abstract suspend fun dailyReviewsInRange(start: String, endExclusive: String): List<DailyReviewEntity>

    @Query(
        "SELECT * FROM daily_reviews WHERE date >= :startDate AND date < :endDate " +
            "ORDER BY date DESC LIMIT :limit",
    )
    abstract suspend fun recentReviewSummaries(
        startDate: String,
        endDate: String,
        limit: Int = 14,
    ): List<DailyReviewEntity>

    @Query(
        "SELECT * FROM daily_reviews WHERE createdAt >= :start AND createdAt < :endExclusive " +
            "ORDER BY createdAt DESC, date DESC",
    )
    abstract suspend fun dailyReviewsInTimestampRange(
        start: Long,
        endExclusive: Long,
    ): List<DailyReviewEntity>

    @Query(
        "SELECT COUNT(*) FROM daily_reviews " +
            "WHERE createdAt >= :start AND createdAt < :endExclusive",
    )
    abstract suspend fun countDailyReviewsInRange(start: Long, endExclusive: Long): Long

    @Query("DELETE FROM daily_reviews WHERE createdAt >= :start AND createdAt < :endExclusive")
    abstract suspend fun deleteDailyReviewsInRange(start: Long, endExclusive: Long): Int

    // ----- Chat history -----

    @Insert
    abstract suspend fun insertChatMessage(row: ChatMessageEntity): Long

    @Query(
        "SELECT * FROM chat_messages WHERE timestamp >= :start AND timestamp < :endExclusive " +
            "ORDER BY timestamp ASC, id ASC",
    )
    abstract suspend fun chatMessagesInRange(
        start: Long,
        endExclusive: Long,
    ): List<ChatMessageEntity>

    @Query(
        "SELECT COUNT(*) FROM chat_messages " +
            "WHERE timestamp >= :start AND timestamp < :endExclusive",
    )
    abstract suspend fun countChatMessagesInRange(start: Long, endExclusive: Long): Long

    @Query("DELETE FROM chat_messages WHERE timestamp >= :start AND timestamp < :endExclusive")
    abstract suspend fun deleteChatMessagesInRange(start: Long, endExclusive: Long): Int

    @Query("SELECT DISTINCT date FROM chat_messages ORDER BY date DESC LIMIT :limit")
    abstract suspend fun chatDates(limit: Int = 60): List<String>

    @Query(
        "SELECT * FROM chat_messages WHERE date = :date " +
            "ORDER BY timestamp ASC, id ASC",
    )
    abstract suspend fun chatMessagesForDate(date: String): List<ChatMessageEntity>

    @Query("SELECT date FROM chat_messages ORDER BY timestamp DESC, id DESC LIMIT 1")
    abstract suspend fun latestChatDate(): String?

    // ----- Phased reviews -----

    @Insert
    protected abstract suspend fun insertPhasedReviewRow(row: PhasedReviewEntity): Long

    suspend fun insertPhasedReview(row: PhasedReviewEntity): Long {
        require(ReviewMode.entries.any { it.name == row.reviewMode })
        val review = if (row.reviewMode == "PHASED" && !row.tableName.isNullOrBlank()) {
            row.copy(reviewMode = "WORKBOOK")
        } else row
        return insertPhasedReviewRow(review)
    }

    @Query("DELETE FROM phased_reviews WHERE id = :id")
    abstract suspend fun deletePhasedReview(id: Long): Int

    @Query("UPDATE summary_windows SET reviewId = NULL WHERE reviewId = :reviewId")
    abstract suspend fun detachSummaryWindowReview(reviewId: Long): Int

    @Transaction
    open suspend fun deletePhasedReviewCleanly(id: Long): Int {
        detachSummaryWindowReview(id)
        return deletePhasedReview(id)
    }

    @Query(
        "SELECT * FROM phased_reviews WHERE reviewMode = 'PHASED' " +
            "AND endMillis > :start AND startMillis < :endExclusive ORDER BY startMillis ASC, id ASC",
    )
    abstract suspend fun phasedReviewsIntersecting(start: Long, endExclusive: Long): List<PhasedReviewEntity>

    @Query("UPDATE phased_reviews SET title = :title, userNote = :userNote WHERE id = :id")
    abstract suspend fun updatePhasedReviewMeta(id: Long, title: String, userNote: String): Int

    @Query(
        "SELECT * FROM phased_reviews WHERE (:mode IN ('', 'ALL') OR reviewMode = :mode) " +
            "AND instr(lower(title || ' ' || userNote || ' ' || coalesce(tableName, '') || ' ' || summary), " +
            "lower(trim(:keyword))) > 0 ORDER BY createdAt DESC, id DESC LIMIT :limit",
    )
    abstract fun observeFilteredPhasedReviews(mode: String, keyword: String, limit: Int): Flow<List<PhasedReviewEntity>>

    @Query("SELECT * FROM phased_reviews ORDER BY createdAt DESC LIMIT :limit")
    abstract fun observePhasedReviews(limit: Int = 30): Flow<List<PhasedReviewEntity>>

    @Query("SELECT * FROM phased_reviews ORDER BY endMillis DESC, id DESC")
    abstract fun observePhaseHistory(): Flow<List<PhasedReviewEntity>>

    @Query(
        "SELECT COUNT(*) FROM phased_reviews " +
            "WHERE createdAt >= :start AND createdAt < :endExclusive",
    )
    abstract suspend fun countPhasedReviewsInRange(start: Long, endExclusive: Long): Long

    @Query(
        "UPDATE summary_windows SET reviewId = NULL WHERE reviewId IN (" +
            "SELECT id FROM phased_reviews WHERE createdAt >= :start AND createdAt < :endExclusive)",
    )
    protected abstract suspend fun detachSummaryWindowReviewsInRange(start: Long, endExclusive: Long)

    @Query("DELETE FROM phased_reviews WHERE createdAt >= :start AND createdAt < :endExclusive")
    protected abstract suspend fun removePhasedReviewsInRange(start: Long, endExclusive: Long): Int

    @Transaction
    open suspend fun deletePhasedReviewsInRange(start: Long, endExclusive: Long): Int {
        detachSummaryWindowReviewsInRange(start, endExclusive)
        return removePhasedReviewsInRange(start, endExclusive)
    }

    // ----- Profiles -----

    @Query("SELECT * FROM dual_profile_entries WHERE profileSide = :side ORDER BY weight DESC, updatedAt DESC")
    abstract fun observeDualProfileEntries(side: String): Flow<List<DualProfileEntryEntity>>

    @Query("SELECT * FROM dual_profile_entries WHERE enabled = 1 ORDER BY profileSide ASC, weight DESC, updatedAt DESC")
    abstract suspend fun getActiveDualProfileEntries(): List<DualProfileEntryEntity>

    @Upsert
    protected abstract suspend fun upsertDualProfileRow(entry: DualProfileEntryEntity): Long

    suspend fun upsertDualProfileEntry(entry: DualProfileEntryEntity): Long {
        require(ProfileSide.entries.any { it.name == entry.profileSide })
        val inserted = upsertDualProfileRow(entry)
        return if (inserted == -1L) entry.id else inserted
    }

    @Query("UPDATE dual_profile_entries SET enabled = :enabled, updatedAt = :now WHERE id = :id")
    abstract suspend fun setDualProfileEntryEnabled(id: Long, enabled: Boolean, now: Long): Int

    @Query("DELETE FROM dual_profile_entries WHERE id = :id")
    abstract suspend fun deleteDualProfileEntry(id: Long): Int

    // ----- Permanent monthly aggregates -----

    @Upsert
    abstract suspend fun upsertMonthlyStats(row: MonthlyStatsEntity)

    @Query("SELECT * FROM monthly_stats WHERE month = :month")
    abstract suspend fun monthlyStats(month: String): MonthlyStatsEntity?

    @Query("SELECT * FROM monthly_stats ORDER BY month DESC")
    abstract suspend fun allMonthlyStats(): List<MonthlyStatsEntity>

    // ----- Backup and restore -----

    @Query("SELECT * FROM notif_logs ORDER BY id")
    abstract suspend fun allNotifLogs(): List<NotifLogEntity>

    @Query("SELECT * FROM transactions ORDER BY id")
    abstract suspend fun allTransactions(): List<TransactionEntity>

    @Query("SELECT * FROM todos ORDER BY id")
    abstract suspend fun allTodos(): List<TodoEntity>

    @Query("SELECT * FROM daily_reviews ORDER BY date")
    abstract suspend fun allDailyReviews(): List<DailyReviewEntity>

    @Transaction
    open suspend fun exportSnapshot(): NightbookSnapshot = NightbookSnapshot(
        notifLogs = allNotifLogs(),
        transactions = allTransactions(),
        todos = allTodos(),
        dailyReviews = allDailyReviews(),
    )

    @Query("DELETE FROM screenshot_inbox WHERE state LIKE 'SAVED:%'")
    abstract suspend fun clearScreenshotLinks()

    @Query("DELETE FROM notif_logs")
    abstract suspend fun clearNotifLogs()

    @Query("DELETE FROM transactions")
    abstract suspend fun clearTransactions()

    @Query("DELETE FROM todos")
    abstract suspend fun clearTodos()

    @Query("DELETE FROM daily_reviews")
    abstract suspend fun clearDailyReviews()

    @Insert
    abstract suspend fun insertNotifLogs(rows: List<NotifLogEntity>)

    @Insert
    abstract suspend fun insertTransactions(rows: List<TransactionEntity>)

    @Insert
    abstract suspend fun insertTodos(rows: List<TodoEntity>)

    @Insert
    abstract suspend fun insertDailyReviews(rows: List<DailyReviewEntity>)

    /**
     * The legacy format contains only four tables. New IDs keep preserved historical source links
     * from pointing at unrelated imported rows. Duplicate keys abort the entire restore.
     */
    @Transaction
    open suspend fun replaceSnapshot(snapshot: NightbookSnapshot) {
        require(snapshot.notifLogs.all { it.id > 0L }) { "Notification IDs must be preserved" }
        require(snapshot.transactions.all { it.id > 0L && it.amount.isFinite() && it.amount in 0.0..1_000_000_000.0 })
        require(snapshot.todos.all { it.id > 0L }) { "Todo IDs must be preserved" }
        require(snapshot.dailyReviews.distinctBy { it.date }.size == snapshot.dailyReviews.size) {
            "Daily review dates must be unique"
        }

        require(snapshot.notifLogs.distinctBy { it.id }.size == snapshot.notifLogs.size)
        require(snapshot.transactions.distinctBy { it.id }.size == snapshot.transactions.size)
        require(snapshot.todos.distinctBy { it.id }.size == snapshot.todos.size)
        clearNotifLogs()
        clearScreenshotLinks()
        clearTransactions()
        clearTodos()
        clearDailyReviews()
        insertNotifLogs(snapshot.notifLogs.map { it.copy(id = 0) })
        insertTransactions(snapshot.transactions.map { it.copy(id = 0) })
        insertTodos(snapshot.todos.map { it.copy(id = 0) })
        insertDailyReviews(snapshot.dailyReviews)
    }

    private companion object {
        const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L
    }
}
