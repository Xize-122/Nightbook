package com.nazuna.nightbook.review

import android.content.Context
import android.util.Log
import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.NightbookDatabase
import com.nazuna.nightbook.data.NotifLogEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class MessageFilterResult(
    val evaluated: Int,
    val deleted: Int,
    val kept: Int,
    val skipped: Int,
    val error: String? = null,
    val disabled: Boolean = false,
)

/**
 * Batched two-step filter:
 * 1. the model assesses every notification;
 * 2. only high-confidence CASUAL/AD/SPAM results pass conservative delete gates.
 *
 * Work, money, security, life information and uncertain messages are always kept. Transactions,
 * todos and reviews are never touched. Deletion is limited to notif_logs rows.
 */
object AiMessageFilter {
    private const val TAG = "AiMessageFilter"
    private const val BATCH_SIZE = 30
    private const val DEFAULT_MAX_BATCHES = 3

    /** Extra local safety net: never delete a row containing a strong work/money/action cue. */
    private val PROTECTED_CONTENT = Regex(
        "会议|开会|截止|deadline|项目|客户|合同|发票|报销|工资|转账|退款|订单|物流|快递|" +
            "验证码|密码|登录|审批|报告|文件|打卡|面试|预约|地点|地址|需要|请确认|@",
        RegexOption.IGNORE_CASE,
    )

    private val mutex = Mutex()

    /**
     * Screen up to [maxBatches] × 30 unscreened rows. A batch that fails is left unscreened so
     * the next notification or review can retry; no partial model output is trusted.
     */
    suspend fun screenPending(
        context: Context,
        maxBatches: Int = DEFAULT_MAX_BATCHES,
    ): MessageFilterResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            val prefs = AppPrefs(app)
            if (!prefs.aiMessageFilterEnabled) {
                return@withLock MessageFilterResult(0, 0, 0, 0, disabled = true)
            }
            if (prefs.apiKey.isBlank()) {
                return@withLock MessageFilterResult(
                    evaluated = 0,
                    deleted = 0,
                    kept = 0,
                    skipped = 0,
                    error = "没有填写 API Key，无法进行 AI 消息筛选。",
                )
            }

            val dao = NightbookDatabase.get(app).dao()
            var evaluated = 0
            var deleted = 0
            var kept = 0
            var skipped = 0
            var error: String? = null

            try {
                var batches = 0
                while (batches < maxBatches.coerceAtLeast(0)) {
                    val logs = dao.unscreenedNotifLogs(BATCH_SIZE)
                    if (logs.isEmpty()) break
                    val assessment = LlmReviewClient.assessNotifications(app, logs)
                    if (assessment.assessedIds.isEmpty()) {
                        skipped += logs.size
                        error = "AI 没有返回有效评估，本次不删除。"
                        break
                    }
                    val protectedIds = logs
                        .asSequence()
                        .filter { isProtected(it) }
                        .map { it.id }
                        .toSet()
                    val deleteIds = assessment.deleteIds - protectedIds
                    val keepIds = assessment.assessedIds - deleteIds
                    val deletedNow = if (deleteIds.isEmpty()) {
                        0
                    } else {
                        dao.deleteNotifLogsByIds(deleteIds.toList())
                    }
                    if (keepIds.isNotEmpty()) {
                        dao.markNotifLogsScreened(keepIds.toList())
                    }
                    evaluated += assessment.assessedIds.size
                    deleted += deletedNow
                    kept += keepIds.size
                    skipped += logs.size - assessment.assessedIds.size
                    batches++
                    if (logs.size < BATCH_SIZE) break
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "AI 消息筛选失败。"
                Log.w(TAG, "Notification filter batch failed", failure)
            }

            if (evaluated > 0) {
                prefs.lastMessageFilterAt = System.currentTimeMillis()
                prefs.lastMessageFilterDeleted = deleted
                prefs.lastMessageFilterKept = kept
            }
            MessageFilterResult(
                evaluated = evaluated,
                deleted = deleted,
                kept = kept,
                skipped = skipped,
                error = error,
            )
        }
    }

    /** A model false-positive must not erase a task, money, security or scheduling cue. */
    private fun isProtected(log: NotifLogEntity): Boolean =
        PROTECTED_CONTENT.containsMatchIn("${log.title}\n${log.content}")
}
