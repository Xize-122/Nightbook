package com.nazuna.nightbook.review

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.NotifLogEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class MessageFilterResult(
    val evaluated: Int,
    val deleted: Int,
    val kept: Int,
    val skipped: Int,
    val disabled: Boolean = false,
    val error: String? = null,
    val modelCalls: Int = 0,
)

object AiMessageFilter {
    private const val BATCH_SIZE = 20
    private const val RECOVERY_MILLIS = 48 * 60 * 60 * 1000L
    private const val RULE_VERSION = 2
    private val mutex = Mutex()
    private val protection = Regex(
        "工作|会议|任务|提交|截止|改期|调整|deadline|项目|客户|合同|发票|报销|工资|转账|退款|订单|物流|快递|" +
            "验证码|密码|登录|安全|审批|报告|文件|打卡|面试|预约|地点|地址|需要|确认|麻烦|请|取消|推迟|" +
            "¥|￥|[0-9]元|[0-9]点|[0-9]月|[0-9]日|[0-9]:[0-9]|明天|后天|上午|下午|地址|支付|收款|@",
        RegexOption.IGNORE_CASE,
    )
    private val acknowledgement = Regex("^(好[的呀吧]?|收到|可以|没问题|嗯+|OK)[。！!，,\\s]*$", RegexOption.IGNORE_CASE)

    internal fun protected(log: NotifLogEntity): Boolean =
        protection.containsMatchIn("${log.title}\n${log.content}") ||
            acknowledgement.matches(log.content.trim().substringAfterLast('：').trim())

    suspend fun screenPending(
        context: Context,
        maxBatches: Int = 3,
        start: Long = Long.MIN_VALUE,
        end: Long = Long.MIN_VALUE,
    ): MessageFilterResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            val prefs = AppPrefs(app)
            if (!prefs.aiMessageFilterEnabled) return@withLock MessageFilterResult(0, 0, 0, 0, disabled = true)
            if (prefs.apiKey.isBlank()) return@withLock MessageFilterResult(0, 0, 0, 0, error = "请先填写 API Key。")
            val now = System.currentTimeMillis()
            evaluatePending(NightbookDatabase.get(app), prefs.activeModelId, maxBatches, start, end, now) {
                LlmReviewClient.assessNotifications(app, it)
            }.also { result ->
                if (result.evaluated > 0) {
                    prefs.lastMessageFilterAt = now
                    prefs.lastMessageFilterDeleted = result.deleted
                    prefs.lastMessageFilterKept = result.kept
                }
            }
        }
    }

    internal suspend fun evaluatePending(
        db: NightbookDatabase, model: String, maxBatches: Int, start: Long, end: Long, now: Long,
        assess: suspend (List<NotificationSegment>) -> Map<Long, NotificationAssessment>,
    ): MessageFilterResult {
        val dao = db.dao()
        var kept = 0
        var excluded = 0
        var skipped = 0
        var calls = 0
        val callLimit = maxBatches * 2
        var failureText: String? = null
        for (batch in 0 until maxBatches) {
            val logs = dao.unscreenedNotifLogs(BATCH_SIZE, now, start, end)
            if (logs.isEmpty()) break
            val parts = logs.filterNot(::protected).associate { row ->
                row.id to row.content.chunked(700).ifEmpty { listOf("") }.mapIndexed { index, body ->
                    NotificationSegment(row.id * 1_000_000L + index, row.appName, row.title, body)
                }
            }
            val verdicts = mutableMapOf<Long, NotificationAssessment>()
            for (row in logs) {
                val cached = row.assessment?.let { runCatching { JSONObject(it) }.getOrNull() } ?: continue
                if (cached.optString("model") != model || cached.optInt("rules") != RULE_VERSION) continue
                val results = cached.optJSONArray("results") ?: continue
                val ids = parts[row.id].orEmpty().mapTo(mutableSetOf()) { it.id }
                verdicts.putAll(parseNotificationAssessments(JSONObject().put("assessments", results), ids))
            }
            for (segments in parts.values.flatten().filterNot { it.id in verdicts }.chunked(BATCH_SIZE)) {
                if (calls >= callLimit) break
                calls++
                try {
                    verdicts.putAll(assess(segments))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    failureText = "有通知等待重新筛选。"
                    Log.w("AiMessageFilter", "Notification assessment failed", failure)
                }
            }
            db.withTransaction {
                for (row in logs) {
                    val local = protected(row)
                    val expected = parts[row.id].orEmpty()
                    val results = expected.mapNotNull { segment -> verdicts[segment.id]?.let { segment.id to it } }
                    val complete = local || results.size == expected.size
                    val drop = !local && complete && results.isNotEmpty() && results.all { it.second.canExclude }
                    val previousAttempts = row.assessment?.let { runCatching { JSONObject(it).optInt("attempts") }.getOrDefault(0) } ?: 0
                    val assessment = JSONObject()
                        .put("rules", RULE_VERSION)
                        .put("model", if (local) "local" else model)
                        .put("state", if (!complete) "RETRY" else if (drop) "EXCLUDED" else "KEPT")
                        .put("attempts", if (complete) 0 else previousAttempts + 1)
                        .put("reason", if (local) "本地保护规则" else results.joinToString("；") { it.second.reason })
                        .put("results", JSONArray(results.map { (id, result) ->
                            JSONObject().put("id", id).put("category", result.category).put("delete", result.exclude)
                                .put("confidence", result.confidence).put("reason", result.reason)
                                .put("facts", JSONArray(result.facts)).put("actions", JSONArray(result.actions))
                        })).toString()
                    val retry = if (complete) null else now + (60_000L shl previousAttempts.coerceIn(0, 8))
                    if (dao.updateNotifLog(row.copy(aiScreened = complete, assessment = assessment,
                            retryAt = retry, excludedUntil = if (drop) now + RECOVERY_MILLIS else null)) == 1
                    ) {
                        if (drop) excluded++ else if (complete) kept++ else skipped++
                    }
                }
            }
        }
        dao.cleanupOldNotifLogs(now)
        return MessageFilterResult(kept + excluded, excluded, kept, skipped, error = failureText, modelCalls = calls)
    }
}
