package com.nazuna.nightbook.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * A redacted notification event. [title] and [content] must already be desensitised before
 * insertion; the database never stores a full raw notification body. [aiScreened] marks logs
 * that have already been evaluated by the optional AI message filter.
 */
@Entity(tableName = "notif_logs", indices = [Index(value = ["timestamp"]), Index(value = ["sourceKey"], unique = true)])
data class NotifLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appName: String,
    @ColumnInfo(defaultValue = "''") val title: String = "",
    val content: String,
    val timestamp: Long,
    @ColumnInfo(defaultValue = "0") val aiScreened: Boolean = false,
    val sourceKey: String? = null,
    val excludedUntil: Long? = null,
    val assessment: String? = null,
    val retryAt: Long? = null,
)

/** Money event. [type] is EXPENSE or INCOME; [status] is PENDING, CONFIRMED or IGNORED. */
@Entity(tableName = "transactions", indices = [Index(value = ["timestamp"]), Index(value = ["sourceKey"], unique = true), Index(value = ["settlesId"])])
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    val type: String,
    val merchant: String,
    val category: String,
    val channel: String,
    val status: String = "PENDING",
    val timestamp: Long,
    @ColumnInfo(defaultValue = "''") val note: String = "",
    @ColumnInfo(defaultValue = "'PERSONAL'") val purpose: String = "PERSONAL",
    val personalCents: Long? = null,
    val settlesId: Long? = null,
    val sourceKey: String? = null,
    @ColumnInfo(defaultValue = "''") val itemTitle: String = "",
)

fun TransactionEntity.displayTitle(): String = itemTitle.ifBlank { note.ifBlank { merchant } }

/** A single day's task. [date] is a local-date key in yyyy-MM-dd form. */
@Entity(tableName = "todos", indices = [Index(value = ["date"]), Index(value = ["parentId"]), Index(value = ["transactionId"])])
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val domain: String,
    val status: String = "PENDING",
    val date: String,
    @ColumnInfo(defaultValue = "'MEDIUM'")
    val priority: String = "MEDIUM",
    @ColumnInfo(defaultValue = "''")
    val firstStepHint: String = "",
    val completedAt: Long? = null,
    val parentId: Long? = null,
    val transactionId: Long? = null,
    val similarityNote: String? = null,
    @ColumnInfo(defaultValue = "0") val deferCount: Int = 0,
)

internal const val BIWEEKLY_REVIEW_SEPARATOR = "\n\n【双周复盘】\n"

/** One nightly review per local day. [date] is both the key and the human-readable day. */
@Entity(tableName = "daily_reviews")
data class DailyReviewEntity(
    @PrimaryKey val date: String,
    val screenMinutes: Int,
    val unlockCount: Int,
    val firstWakeTime: String,
    val lateNightMinutes: Int,
    val totalExpense: Double,
    val summary: String,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "''")
    val reasoningContent: String = "",
    @ColumnInfo(defaultValue = "'DAILY'")
    val reviewType: String = "DAILY",
    val coverageStart: Long? = null,
    val coverageEnd: Long? = null,
    val sources: String? = null,
    @ColumnInfo(defaultValue = "''") val title: String = "",
    @ColumnInfo(defaultValue = "''") val userNote: String = "",
    val confirmedAt: Long? = null,
    val nightNumber: Int? = null,
    @ColumnInfo(defaultValue = "''") val nextPreview: String = "",
    @ColumnInfo(defaultValue = "''") val bloodFlavor: String = "",
)

/** One persisted conversation turn in the future review/insight chat. */
@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val role: String,
    val content: String,
    val reasoningContent: String,
    val attachmentLabel: String,
    val timestamp: Long,
)

/** A permanent monthly aggregate. This table has no cleanup path. */
@Entity(tableName = "monthly_stats")
data class MonthlyStatsEntity(
    @PrimaryKey val month: String,
    val totalExpense: Double,
    val avgScreenMinutes: Int,
    val lateNightDays: Int,
    val todoCompletionRate: Float,
    val updatedAt: Long,
)


enum class ReviewMode { WORKBOOK, PHASED, DAILY }

/** A persisted phased or standalone workbook review. Task columns are compact JSON arrays. */
@Entity(tableName = "phased_reviews", indices = [Index(value = ["createdAt"])])
data class PhasedReviewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startMillis: Long,
    val endMillis: Long,
    val summary: String,
    val reasoningContent: String,
    val immediateTasks: String,
    val laterTasks: String,
    val infoOnly: String,
    val modelId: String,
    val createdAt: Long,
    val sources: String? = null,
    val tableName: String? = null,
    @ColumnInfo(defaultValue = "''") val title: String = "",
    @ColumnInfo(defaultValue = "''") val userNote: String = "",
    @ColumnInfo(defaultValue = "'PHASED'") val reviewMode: String = "PHASED",
    val confirmedAt: Long? = null,
)

@Entity(tableName = "summary_windows", indices = [Index(value = ["endMillis"])])
data class SummaryWindowEntity(
    @PrimaryKey val id: String,
    val reportDate: String,
    val kind: String,
    val startMillis: Long,
    val endMillis: Long,
    val state: String,
    val reviewId: Long? = null,
    @ColumnInfo(defaultValue = "0") val retryCount: Int = 0,
)

@Entity(tableName = "screenshot_inbox")
data class ScreenshotEntity(
    @PrimaryKey val uri: String,
    val capturedAt: Long,
    @ColumnInfo(defaultValue = "'PENDING'") val state: String = "PENDING",
)

enum class ProfileSide { USER, CHARACTER }

@Entity(
    tableName = "dual_profile_entries",
    indices = [Index(value = ["profileSide", "enabled"]), Index(value = ["updatedAt"])],
)
data class DualProfileEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileSide: String,
    val category: String,
    val content: String,
    @ColumnInfo(defaultValue = "1") val enabled: Boolean = true,
    @ColumnInfo(defaultValue = "0") val weight: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Automatically captured local music playback anchor (never sent to AI screening). */
@Entity(
    tableName = "night_bgm_logs",
    indices = [Index(value = ["date"]), Index(value = ["timestamp"])],
)
data class NightBgmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val trackTitle: String,
    val artist: String,
    val appName: String,
    val packageName: String,
    val timestamp: Long,
)

/** Complete export payload. Empty lists mean "empty table", never "field missing". */
data class NightbookSnapshot(
    val notifLogs: List<NotifLogEntity>,
    val transactions: List<TransactionEntity>,
    val todos: List<TodoEntity>,
    val dailyReviews: List<DailyReviewEntity>,
)

/**
 * SAF-friendly, plain-JSON backup for all four tables. Table names and column names stay stable
 * so a backup can be restored after reinstalling or upgrading the app.
 */
object NightbookBackup {
    private const val FORMAT = "nightbook-backup"
    private const val VERSION = 1

    fun encode(snapshot: NightbookSnapshot): String {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAt", System.currentTimeMillis())
            .put(
                "notif_logs",
                JSONArray().apply {
                    snapshot.notifLogs.forEach { row ->
                        put(
                            JSONObject()
                                .put("id", row.id)
                                .put("packageName", row.packageName)
                                .put("appName", row.appName)
                                .put("title", row.title)
                                .put("content", row.content)
                                .put("timestamp", row.timestamp)
                                .put("aiScreened", row.aiScreened),
                        )
                    }
                },
            )
            .put(
                "transactions",
                JSONArray().apply {
                    snapshot.transactions.forEach { row ->
                        put(
                            JSONObject()
                                .put("id", row.id)
                                .put("amount", row.amount)
                                .put("type", row.type)
                                .put("merchant", row.merchant)
                                .put("itemTitle", row.itemTitle)
                                .put("category", row.category)
                                .put("channel", row.channel)
                                .put("status", row.status)
                                .put("timestamp", row.timestamp),
                        )
                    }
                },
            )
            .put(
                "todos",
                JSONArray().apply {
                    snapshot.todos.forEach { row ->
                        put(
                            JSONObject()
                                .put("id", row.id)
                                .put("title", row.title)
                                .put("domain", row.domain)
                                .put("status", row.status)
                                .put("date", row.date)
                                .put("priority", row.priority)
                                .put("firstStepHint", row.firstStepHint),
                        )
                    }
                },
            )
            .put(
                "daily_reviews",
                JSONArray().apply {
                    snapshot.dailyReviews.forEach { row ->
                        put(
                            JSONObject()
                                .put("date", row.date)
                                .put("screenMinutes", row.screenMinutes)
                                .put("unlockCount", row.unlockCount)
                                .put("firstWakeTime", row.firstWakeTime)
                                .put("lateNightMinutes", row.lateNightMinutes)
                                .put("totalExpense", row.totalExpense)
                                .put("summary", row.summary)
                                .put("createdAt", row.createdAt)
                                .put("reasoningContent", row.reasoningContent)
                                .put("reviewType", row.reviewType),
                        )
                    }
                },
            )
        return root.toString(2)
    }

    @Throws(IllegalArgumentException::class)
    fun decode(text: String): NightbookSnapshot {
        val root = try {
            JSONObject(text)
        } catch (error: Exception) {
            throw IllegalArgumentException("Backup is not valid JSON", error)
        }
        if (root.optString("format") != FORMAT) {
            throw IllegalArgumentException("Unknown backup format")
        }
        if (root.optInt("version", -1) != VERSION) {
            throw IllegalArgumentException("Unsupported backup version")
        }

        val notifLogs = mutableListOf<NotifLogEntity>()
        val notifArray = root.array("notif_logs")
        for (index in 0 until notifArray.length()) {
            val row = notifArray.obj(index)
            notifLogs += NotifLogEntity(
                id = row.getLong("id"),
                packageName = row.getString("packageName"),
                appName = row.getString("appName"),
                title = row.optString("title", ""),
                content = row.getString("content"),
                timestamp = row.getLong("timestamp"),
                aiScreened = row.optBoolean("aiScreened", false),
            )
        }

        val transactions = mutableListOf<TransactionEntity>()
        val transactionArray = root.array("transactions")
        for (index in 0 until transactionArray.length()) {
            val row = transactionArray.obj(index)
            transactions += TransactionEntity(
                id = row.getLong("id"),
                amount = row.getDouble("amount"),
                type = row.getString("type"),
                merchant = row.getString("merchant"),
                itemTitle = row.optString("itemTitle", ""),
                category = row.getString("category"),
                channel = row.getString("channel"),
                status = row.getString("status"),
                timestamp = row.getLong("timestamp"),
            )
        }

        val todos = mutableListOf<TodoEntity>()
        val todoArray = root.array("todos")
        for (index in 0 until todoArray.length()) {
            val row = todoArray.obj(index)
            todos += TodoEntity(
                id = row.getLong("id"),
                title = row.getString("title"),
                domain = row.getString("domain"),
                status = row.getString("status"),
                date = row.getString("date"),
                priority = row.optString("priority", "MEDIUM").ifBlank { "MEDIUM" },
                firstStepHint = row.optString("firstStepHint", ""),
            )
        }

        val reviews = mutableListOf<DailyReviewEntity>()
        val reviewArray = root.array("daily_reviews")
        for (index in 0 until reviewArray.length()) {
            val row = reviewArray.obj(index)
            reviews += DailyReviewEntity(
                date = row.getString("date"),
                screenMinutes = row.getInt("screenMinutes"),
                unlockCount = row.getInt("unlockCount"),
                firstWakeTime = row.getString("firstWakeTime"),
                lateNightMinutes = row.getInt("lateNightMinutes"),
                totalExpense = row.getDouble("totalExpense"),
                summary = row.getString("summary"),
                createdAt = row.getLong("createdAt"),
                reasoningContent = row.optString("reasoningContent", ""),
                reviewType = row.optString("reviewType", "DAILY").ifBlank { "DAILY" },
            )
        }

        return NightbookSnapshot(notifLogs, transactions, todos, reviews)
    }

    private fun JSONObject.array(name: String): JSONArray =
        optJSONArray(name) ?: throw IllegalArgumentException("Missing table: $name")

    private fun JSONArray.obj(index: Int): JSONObject =
        optJSONObject(index) ?: throw IllegalArgumentException("Invalid row at $index")
}
