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
    internal const val BATCH_SIZE = 25
    private const val DB_FETCH_SIZE = 60
    private const val RECOVERY_MILLIS = 48 * 60 * 60 * 1000L
    private const val RULE_VERSION = 3
    private val mutex = Mutex()
    private val protection = Regex(
        "工作|会议|任务|提交|截止|改期|调整|deadline|项目|客户|合同|发票|报销|工资|转账|退款|订单|物流|快递|" +
            "验证码|密码|登录|安全|审批|报告|文件|打卡|面试|预约|地点|地址|需要|确认|麻烦|请|取消|推迟|" +
            "¥|￥|[0-9]元|[0-9]点|[0-9]月|[0-9]日|[0-9]:[0-9]|明天|后天|上午|下午|地址|支付|收款|@",
        RegexOption.IGNORE_CASE,
    )
    private val acknowledgement = Regex("^(好[的呀吧]?|收到|可以|没问题|嗯+|OK)[。！!，,\\s]*$", RegexOption.IGNORE_CASE)
    private val localSystemOrMediaNoise = Regex(
        """正在运行|后台运行|电量|充电中|USB|已连接到|WLAN|蓝牙|正在下载|下载完成|更新可用|正在同步|备份中|""" +
            """已保存截图|截屏已保存|(?:Screenshot|IMG)_\d+|DCIM/|\[(?:图片|动画表情|语音|视频|表情|拍一拍)]""",
        RegexOption.IGNORE_CASE,
    )
    private val localCasualNoise = Regex(
        """^(?:[\p{P}\s]*(?:哈哈+|呵呵+|嘻嘻+|呜呜+|谢谢|感谢|辛苦了?|晚安|早安|加油|666+|牛逼|卧槽|笑死|确实|懂了|行吧|拜拜)[\p{P}\s]*)+$""",
        RegexOption.IGNORE_CASE,
    )
    private val localPromoNoise = Regex(
        """优惠券|优惠活动|限时折扣|限时秒杀|满\s*\d+\s*(?:元)?\s*(?:减|返|送)|促销|抢购|大促|狂欢节|红包雨|""" +
            """签到领|积分即将过期|直播中|正在直播|点击领取|立减|立省|折起|包邮|会员专享|广告推广|热搜推荐|猜你喜欢""",
        RegexOption.IGNORE_CASE,
    )
    private val whitespace = Regex("\\s+")

    internal fun protected(log: NotifLogEntity): Boolean =
        protection.containsMatchIn("${log.title}\n${log.content}") ||
            acknowledgement.matches(log.content.trim().substringAfterLast('：').trim())

    /**
     * Extended local pre-filter that removes obvious system/media/casual/promo noise without
     * spending a single LLM token. Never drops anything matched by [protected].
     */
    internal fun localNoiseReason(log: NotifLogEntity): String? {
        if (protected(log)) return null
        val title = log.title.replace(whitespace, " ").trim()
        val content = log.content.replace(whitespace, " ").trim()
        val combined = "$title $content".trim()
        if (combined.length < 3) return "本地过滤：过短无有效信息"
        val bodyOnly = content.substringAfterLast('：').trim().ifBlank { content.ifBlank { title } }
        if (localCasualNoise.matches(bodyOnly)) return "本地过滤：纯寒暄闲聊"
        if (localPromoNoise.containsMatchIn(combined)) return "本地过滤：营销推广通知"
        if (localSystemOrMediaNoise.containsMatchIn(combined) &&
            localSystemOrMediaNoise.replace(combined, "").count(Char::isLetterOrDigit) < 20
        ) {
            return "本地过滤：系统状态或媒体占位"
        }
        return null
    }

    suspend fun screenPending(
        context: Context,
        maxBatches: Int = 2,
        start: Long = Long.MIN_VALUE,
        end: Long = Long.MIN_VALUE,
        enforceAutoGuard: Boolean = false,
        usageSource: ApiUsageSource = ApiUsageSource.AUTO_REVIEW,
    ): MessageFilterResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            val prefs = AppPrefs(app)
            if (!prefs.aiMessageFilterEnabled) return@withLock MessageFilterResult(0, 0, 0, 0, disabled = true)
            if (prefs.apiKey.isBlank()) return@withLock MessageFilterResult(0, 0, 0, 0, error = "请先填写 API Key。")
            if (enforceAutoGuard) {
                SummaryScheduler.autoPauseReason(app, prefs)?.let { reason ->
                    return@withLock MessageFilterResult(0, 0, 0, 0, error = reason)
                }
            }
            val now = System.currentTimeMillis()
            evaluatePending(NightbookDatabase.get(app), prefs.activeModelId, maxBatches, start, end, now) {
                LlmReviewClient.assessNotifications(app, it, usageSource = usageSource)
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
        val callLimit = maxOf(0, maxBatches)
        val maxIterations = maxOf(maxBatches * 8, 16)
        var failureText: String? = null
        for (iteration in 0 until maxIterations) {
            val logs = dao.unscreenedNotifLogs(DB_FETCH_SIZE, now, start, end)
            if (logs.isEmpty()) break

            val localProtectedIds = logs.filter(::protected).mapTo(hashSetOf()) { it.id }
            val localNoiseReasons = logs.mapNotNull { row ->
                localNoiseReason(row)?.let { row.id to it }
            }.toMap()

            val needAiLogs = logs.filter { it.id !in localProtectedIds && it.id !in localNoiseReasons }
            // Deduplicate identical app+title+content within the same batch to avoid double-billing LLM
            val dedupKeyToRepId = LinkedHashMap<String, Long>()
            val rowToRepId = HashMap<Long, Long>()
            val uniqueAiLogs = ArrayList<NotifLogEntity>()
            for (row in needAiLogs) {
                val key = "${row.appName}|${row.title.replace(whitespace, " ").trim()}|${row.content.replace(whitespace, " ").trim().take(120)}"
                val repId = dedupKeyToRepId[key]
                if (repId == null) {
                    dedupKeyToRepId[key] = row.id
                    rowToRepId[row.id] = row.id
                    uniqueAiLogs += row
                } else {
                    rowToRepId[row.id] = repId
                }
            }

            val parts = uniqueAiLogs.associate { row ->
                row.id to row.content.chunked(700).ifEmpty { listOf("") }.mapIndexed { index, body ->
                    NotificationSegment(row.id * 1_000_000L + index, row.appName, row.title, body)
                }
            }
            val verdicts = mutableMapOf<Long, NotificationAssessment>()
            for (row in uniqueAiLogs) {
                val cached = row.assessment?.let { runCatching { JSONObject(it) }.getOrNull() } ?: continue
                if (cached.optString("model") != model || cached.optInt("rules") != RULE_VERSION) continue
                val results = cached.optJSONArray("results") ?: continue
                val ids = parts[row.id].orEmpty().mapTo(mutableSetOf()) { it.id }
                verdicts.putAll(parseNotificationAssessments(JSONObject().put("assessments", results), ids))
            }
            val attemptedSegmentIds = HashSet<Long>()
            var hitCallLimit = false
            for (segments in parts.values.flatten().filterNot { it.id in verdicts }.chunked(BATCH_SIZE)) {
                if (calls >= callLimit) {
                    hitCallLimit = true
                    break
                }
                calls++
                segments.forEach { attemptedSegmentIds += it.id }
                try {
                    verdicts.putAll(assess(segments))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    failureText = "有通知等待重新筛选。"
                    Log.w("AiMessageFilter", "Notification assessment failed", failure)
                }
            }
            var updatedInPass = 0
            db.withTransaction {
                for (row in logs) {
                    val isProtected = row.id in localProtectedIds
                    val noiseReason = localNoiseReasons[row.id]
                    val repId = rowToRepId[row.id] ?: row.id
                    val expected = if (isProtected || noiseReason != null) emptyList() else parts[repId].orEmpty()
                    if (!isProtected && noiseReason == null &&
                        expected.none { it.id in attemptedSegmentIds || it.id in verdicts }
                    ) {
                        continue
                    }
                    val results = expected.mapNotNull { segment -> verdicts[segment.id]?.let { segment.id to it } }
                    val complete = isProtected || noiseReason != null || results.size == expected.size
                    val deferredByCap = !complete && expected.any { it.id !in verdicts && it.id !in attemptedSegmentIds }
                    val drop = noiseReason != null || (!isProtected && complete && results.isNotEmpty() && results.all { it.second.canExclude })
                    val previousAttempts = row.assessment?.let { runCatching { JSONObject(it).optInt("attempts") }.getOrDefault(0) } ?: 0
                    val modelLabel = when {
                        isProtected -> "local"
                        noiseReason != null -> "local-noise"
                        else -> model
                    }
                    val reasonText = when {
                        isProtected -> "本地保护规则"
                        noiseReason != null -> noiseReason
                        else -> results.joinToString("；") { it.second.reason }
                    }
                    val assessment = JSONObject()
                        .put("rules", RULE_VERSION)
                        .put("model", modelLabel)
                        .put("state", if (!complete) "RETRY" else if (drop) "EXCLUDED" else "KEPT")
                        .put("attempts", when {
                            complete -> 0
                            deferredByCap -> previousAttempts
                            else -> previousAttempts + 1
                        })
                        .put("reason", reasonText)
                        .put("results", JSONArray(results.map { (id, result) ->
                            JSONObject().put("id", id).put("category", result.category).put("delete", result.exclude)
                                .put("confidence", result.confidence).put("reason", result.reason)
                                .put("facts", JSONArray(result.facts)).put("actions", JSONArray(result.actions))
                        })).toString()
                    val retry = when {
                        complete || deferredByCap -> null
                        else -> now + (60_000L shl previousAttempts.coerceIn(0, 8))
                    }
                    if (dao.updateNotifLog(row.copy(aiScreened = complete, assessment = assessment,
                            retryAt = retry, excludedUntil = if (drop) now + RECOVERY_MILLIS else null)) == 1
                    ) {
                        updatedInPass++
                        if (drop) excluded++ else if (complete) kept++ else if (!deferredByCap) skipped++
                    }
                }
            }
            if (hitCallLimit || updatedInPass == 0 || logs.size < DB_FETCH_SIZE) break
        }
        dao.cleanupOldNotifLogs(now)
        return MessageFilterResult(kept + excluded, excluded, kept, skipped, error = failureText, modelCalls = calls)
    }
}
