package com.nazuna.nightbook.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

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
            "WHERE timestamp >= :start AND timestamp < :endExclusive " +
            "ORDER BY timestamp DESC, id DESC"
    )
    abstract suspend fun notifLogsInRange(start: Long, endExclusive: Long): List<NotifLogEntity>

    @Query(
        "SELECT COUNT(*) FROM notif_logs WHERE timestamp >= :start AND timestamp < :endExclusive",
    )
    abstract suspend fun countNotifLogsInRange(start: Long, endExclusive: Long): Long

    @Query("DELETE FROM notif_logs WHERE timestamp >= :start AND timestamp < :endExclusive")
    abstract suspend fun deleteNotifLogsInRange(start: Long, endExclusive: Long): Int

    @Query("DELETE FROM notif_logs WHERE timestamp < :cutoffExclusive")
    abstract suspend fun deleteNotifLogsBefore(cutoffExclusive: Long): Int

    @Query(
        "SELECT * FROM notif_logs WHERE aiScreened = 0 " +
            "ORDER BY timestamp ASC, id ASC LIMIT :limit",
    )
    abstract suspend fun unscreenedNotifLogs(limit: Int): List<NotifLogEntity>

    @Query("SELECT COUNT(*) FROM notif_logs WHERE aiScreened = 0")
    abstract suspend fun countUnscreenedNotifLogs(): Int

    @Query("UPDATE notif_logs SET aiScreened = 1 WHERE id IN (:ids)")
    abstract suspend fun markNotifLogsScreened(ids: List<Long>): Int

    @Query("DELETE FROM notif_logs WHERE id IN (:ids)")
    abstract suspend fun deleteNotifLogsByIds(ids: List<Long>): Int

    /** Keep the notification log intentionally tiny: anything older than seven days is discarded. */
    suspend fun cleanupOldNotifLogs(now: Long = System.currentTimeMillis()): Int =
        deleteNotifLogsBefore(now - SEVEN_DAYS_MILLIS)

    // ----- Money -----

    @Insert
    abstract suspend fun insertTransaction(row: TransactionEntity): Long

    @Update
    abstract suspend fun updateTransaction(row: TransactionEntity): Int

    @Query("DELETE FROM transactions WHERE id = :id")
    abstract suspend fun deleteTransaction(id: Long): Int

    @Query("UPDATE transactions SET status = :status WHERE id = :id")
    abstract suspend fun setTransactionStatus(id: Long, status: String): Int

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
    abstract suspend fun deleteTodo(id: Long): Int

    @Query("UPDATE todos SET status = :status WHERE id = :id")
    abstract suspend fun setTodoStatus(id: Long, status: String): Int

    @Query("SELECT * FROM todos WHERE date = :date ORDER BY id")
    abstract fun observeTodos(date: String): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos WHERE status = 'PENDING' ORDER BY date, id")
    abstract fun observePendingTodos(): Flow<List<TodoEntity>>

    @Query(
        "SELECT * FROM todos WHERE date = :date AND status IN ('ACTIVE', 'DONE') ORDER BY id"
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

    /** Keeps the review and its newly drafted todos all-or-nothing. */
    @Transaction
    open suspend fun saveNightlyReview(review: DailyReviewEntity, newTodos: List<TodoEntity>) {
        upsertDailyReview(review)
        if (newTodos.isNotEmpty()) insertTodos(newTodos)
    }

    @Query("DELETE FROM daily_reviews WHERE date = :date")
    abstract suspend fun deleteDailyReview(date: String): Int

    @Query("SELECT * FROM daily_reviews WHERE date = :date")
    abstract fun observeDailyReview(date: String): Flow<DailyReviewEntity?>

    @Query("SELECT * FROM daily_reviews ORDER BY date DESC LIMIT 1")
    abstract fun observeLatestDailyReview(): Flow<DailyReviewEntity?>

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
    abstract suspend fun insertPhasedReview(row: PhasedReviewEntity): Long

    @Query("SELECT * FROM phased_reviews ORDER BY createdAt DESC LIMIT :limit")
    abstract fun observePhasedReviews(limit: Int = 30): Flow<List<PhasedReviewEntity>>

    @Query(
        "SELECT COUNT(*) FROM phased_reviews " +
            "WHERE createdAt >= :start AND createdAt < :endExclusive",
    )
    abstract suspend fun countPhasedReviewsInRange(start: Long, endExclusive: Long): Long

    @Query("DELETE FROM phased_reviews WHERE createdAt >= :start AND createdAt < :endExclusive")
    abstract suspend fun deletePhasedReviewsInRange(start: Long, endExclusive: Long): Int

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
     * Full replace inside one transaction. IDs from a previous export are preserved so a backup
     * round-trip is lossless. Any duplicate or constraint violation aborts the whole restore.
     */
    @Transaction
    open suspend fun replaceSnapshot(snapshot: NightbookSnapshot) {
        require(snapshot.notifLogs.all { it.id > 0L }) { "Notification IDs must be preserved" }
        require(snapshot.transactions.all { it.id > 0L }) { "Transaction IDs must be preserved" }
        require(snapshot.todos.all { it.id > 0L }) { "Todo IDs must be preserved" }
        require(snapshot.dailyReviews.distinctBy { it.date }.size == snapshot.dailyReviews.size) {
            "Daily review dates must be unique"
        }

        clearNotifLogs()
        clearTransactions()
        clearTodos()
        clearDailyReviews()
        insertNotifLogs(snapshot.notifLogs)
        insertTransactions(snapshot.transactions)
        insertTodos(snapshot.todos)
        insertDailyReviews(snapshot.dailyReviews)
    }

    private companion object {
        const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L
    }
}
