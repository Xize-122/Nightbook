package com.nazuna.nightbook.review

import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.TransactionEntity
import org.json.JSONObject

private const val WORKBOOK_CHAR_LIMIT = 14_000
private const val MAX_NOTIF_PER_APP = 15
private const val MAX_NOTIF_TOTAL = 60
private const val MAX_NOTIF_TITLE_CHARS = 90
private const val MAX_NOTIF_CONTENT_CHARS = 160
private val whitespace = Regex("\\s+")
private val notificationNoise = Regex(
    """正在运行|后台运行|电量|充电中|USB|已连接到|WLAN|蓝牙|正在下载|下载完成|更新可用|正在同步|备份中|""" +
        """已保存截图|截屏已保存|(?:Screenshot|IMG)_\d+|DCIM/|\[(?:图片|动画表情|语音|视频)]""",
    RegexOption.IGNORE_CASE,
)
private val imageMetadata = Regex(
    """(?:content|file)://|/(?:storage|sdcard)/|(?:DCIM|Screenshots?|Pictures)[/\\]|(?:Screenshot|IMG)[-_]\d+|""" +
        """\.(?:png|jpe?g|webp|heic)\b|\b(?:EXIF|OCR)\b|识图原文|识别原文""",
    RegexOption.IGNORE_CASE,
)
private val casualNoise = Regex(
    """^(?:[\p{P}\s]*(?:收到|好的?|嗯+|哈哈+|谢谢|OK|优惠券|促销广告)[\p{P}\s]*)+$""",
    RegexOption.IGNORE_CASE,
)
private val promotion = Regex(
    """优惠券|优惠活动|限时折扣|限时秒杀|满\s*\d+\s*(?:元)?\s*(?:减|返|送)|促销|抢购""",
)
private val actionableEvidence = Regex(
    """会议|改期|截止|提交|交付|面试|预约|验证码|安全提醒|登录异常|支付成功|已付款|交易成功|扣款(?:成功|通知)|实付|退款(?:成功|到账)|已退款|订单(?:已支付|已发货)|派送|签收""",
)

private data class ReviewNotification(
    val row: NotifLogEntity,
    val dedupKey: String,
    val highSignal: Boolean,
    val truncated: Boolean,
)

internal data class ReviewNotificationSelection(
    val selected: List<NotifLogEntity>,
    val droppedCount: Int,
    val truncatedCount: Int,
)

internal fun reviewNotifications(rows: List<NotifLogEntity>): List<NotifLogEntity> =
    selectReviewNotifications(rows).selected

/**
 * Excludes raw notifications already covered by saved stage review windows so daily review
 * never feeds and bills the same raw notifications twice.
 */
internal fun filterUncoveredNotifications(
    rows: List<NotifLogEntity>,
    coveredRanges: List<Pair<Long, Long>>,
): List<NotifLogEntity> {
    if (coveredRanges.isEmpty()) return rows
    return rows.filter { row ->
        coveredRanges.none { (start, end) -> row.timestamp >= start && row.timestamp < end }
    }
}

/**
 * Computes sorted, non-overlapping half-open sub-intervals within [windowStart, windowEnd)
 * not covered by any saved stage review range.
 */
internal fun uncoveredTimeRanges(
    windowStart: Long,
    windowEnd: Long,
    coveredRanges: List<Pair<Long, Long>>,
): List<Pair<Long, Long>> {
    if (windowEnd <= windowStart) return emptyList()
    val clamped = coveredRanges
        .mapNotNull { (s, e) ->
            val start = maxOf(s, windowStart)
            val end = minOf(e, windowEnd)
            if (end > start) start to end else null
        }
        .sortedBy { it.first }
    if (clamped.isEmpty()) return listOf(windowStart to windowEnd)
    val merged = ArrayList<Pair<Long, Long>>(clamped.size)
    for (range in clamped) {
        val last = merged.lastOrNull()
        if (last == null || range.first > last.second) {
            merged += range
        } else if (range.second > last.second) {
            merged[merged.lastIndex] = last.first to range.second
        }
    }
    val result = ArrayList<Pair<Long, Long>>()
    var cursor = windowStart
    for ((s, e) in merged) {
        if (s > cursor) result += cursor to s
        if (e > cursor) cursor = e
    }
    if (cursor < windowEnd) result += cursor to windowEnd
    return result
}

internal fun selectReviewNotifications(rows: List<NotifLogEntity>): ReviewNotificationSelection {
    val candidates = rows.mapNotNull { row ->
        val title = row.title.compact()
        val content = row.content.compact()
        val rawText = "$title $content".trim()
        val highSignal = AiMessageFilter.protected(row)
        val hasActionableEvidence = actionableEvidence.containsMatchIn(rawText)
        if (rawText.length < 3 && !highSignal) return@mapNotNull null
        if (casualNoise.matches(content.ifBlank { title }) && !AiMessageFilter.protected(row.copy(content = ""))) {
            return@mapNotNull null
        }
        if (promotion.containsMatchIn(rawText) && !hasActionableEvidence) return@mapNotNull null
        if (!hasActionableEvidence && notificationNoise.containsMatchIn(rawText) &&
            notificationNoise.replace(rawText, "").count(Char::isLetterOrDigit) < 24
        ) return@mapNotNull null
        val clippedTitle = title.take(MAX_NOTIF_TITLE_CHARS)
        val clippedContent = buildString {
            append(content.take(MAX_NOTIF_CONTENT_CHARS))
            if (content.length > MAX_NOTIF_CONTENT_CHARS) {
                val cues = extractAssessmentCues(row.assessment)
                if (cues.isNotBlank()) append(" [线索: ").append(cues).append(']')
            }
        }
        val wasTruncated = title.length > MAX_NOTIF_TITLE_CHARS || content.length > MAX_NOTIF_CONTENT_CHARS
        ReviewNotification(
            row = row.copy(title = clippedTitle, content = clippedContent),
            dedupKey = "${row.appName}|${rawText.take(64)}",
            highSignal = highSignal,
            truncated = wasTruncated,
        )
    }
    val deduped = candidates.sortedWith(
        compareByDescending<ReviewNotification> { it.highSignal }
            .thenByDescending { it.row.timestamp }.thenByDescending { it.row.id },
    ).distinctBy { it.dedupKey }

    val perAppCapped = deduped.groupBy { it.row.appName }.values.flatMap { group ->
        group.take(MAX_NOTIF_PER_APP)
    }
    val finalPicked = perAppCapped.sortedWith(
        compareByDescending<ReviewNotification> { it.highSignal }
            .thenByDescending { it.row.timestamp }.thenByDescending { it.row.id },
    ).take(MAX_NOTIF_TOTAL)

    val droppedCount = (deduped.size - finalPicked.size).coerceAtLeast(0)
    val truncatedCount = finalPicked.count { it.truncated }
    val ordered = finalPicked.map { it.row }.sortedWith(compareBy({ it.timestamp }, { it.id }))
    return ReviewNotificationSelection(
        selected = ordered,
        droppedCount = droppedCount,
        truncatedCount = truncatedCount,
    )
}

private fun extractAssessmentCues(assessmentJson: String?): String {
    if (assessmentJson.isNullOrBlank()) return ""
    return runCatching {
        val results = JSONObject(assessmentJson).optJSONArray("results") ?: return ""
        val cues = LinkedHashSet<String>()
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            for (key in listOf("facts", "actions")) {
                val arr = item.optJSONArray(key) ?: continue
                for (j in 0 until arr.length()) {
                    val text = arr.optString(j, "").compact()
                    if (text.isNotBlank()) cues += text
                }
            }
        }
        cues.joinToString("；").take(120)
    }.getOrDefault("")
}

internal fun reviewTransactions(rows: List<TransactionEntity>): List<TransactionEntity> = rows
    .filter { row ->
        row.amount.isFinite() && row.amount > 0 &&
            (row.status == "CONFIRMED" ||
                (row.status == "PENDING" &&
                    (row.itemTitle.isNotBlank() || (row.merchant.isNotBlank() && row.merchant != "未知商户"))))
    }
    .map { row ->
        row.copy(
            merchant = row.merchant.safeBillText(60).ifBlank { "未知商户" },
            itemTitle = row.itemTitle.safeBillText(80),
            category = row.category.safeBillText(24),
            channel = row.channel.safeBillText(24),
            note = row.note.safeBillText(24),
        )
    }

private fun String.safeBillText(limit: Int) =
    if (imageMetadata.containsMatchIn(this)) "" else compact().take(limit)

internal fun buildWorkbookReviewPrompt(tableName: String, markdown: String): String = buildString {
    appendLine("工作表文件名：${tableName.compact().take(200)}")
    appendLine("当前为独立工作表复盘，严禁虚构或引用任何不在表格中的过去 24 小时手机通知、日常聊天或消费记录。")
    appendLine("根据工作表解读列结构、汇总关键指标，标出时间节点、异常或遗漏，并提出有据可查的待办。")
    appendLine("【工作表内容】")
    append(limitedWorkbookMarkdown(markdown))
}

private fun limitedWorkbookMarkdown(markdown: String): String {
    val body = markdown.trim()
    if (body.length <= WORKBOOK_CHAR_LIMIT) return body
    val (notices, rows) = body.lines().partition {
        it.startsWith("> ") || it.startsWith("_（全文")
    }
    val footer = buildString {
        append("\n\n> 复盘模型输入已截断。")
        if (notices.isNotEmpty()) append("\n").append(notices.distinct().joinToString("\n").take(3_000))
    }
    return rows.joinToString("\n").take(WORKBOOK_CHAR_LIMIT - footer.length).trimEnd() + footer
}

private val reviewHeader = Regex("""^(TITLE|NOTE)\s*[:：]\s*(.*)$""", RegexOption.IGNORE_CASE)
private val generatedPrefix = Regex("""^(?:\[(?:工作表|阶段[^\]]*|全天[^\]]*)]|第\s*\d+\s*夜)\s*[·:：\-—]?\s*""")
private val datePrefix = Regex("""^(?:\d{4}[-/年])?\d{1,2}[-/月]\d{1,2}日?[\s:：\-·、]*""")
private val sentenceEnd = Regex("""[。！？!?]|(?<!\d)\.(?=\s|$)|\n""")

internal data class ReviewReply(val body: String, val title: String, val note: String) {
    fun titleWithPrefix(prefix: String, fallback: String): String {
        val stripped = title.compact().replaceFirst(generatedPrefix, "").replaceFirst(datePrefix, "")
            .trim { it.isWhitespace() || it in "「」【】[]<>《》:：。！？，、.!?-—\"'" }
        val subject = stripped.take(18).takeIf { it.length >= 8 } ?: fallback
        return "$prefix $subject"
    }

    fun noteOrFirstSentence(firstSection: String): String =
        note.compact().take(28).ifBlank {
            val text = firstSection.trim().trimStart('-', ' ', '•')
            val end = sentenceEnd.find(text)?.range?.last?.plus(1) ?: text.length
            text.take(end).compact().take(32)
        }
}

private fun normalizeHeaderCandidate(line: String): String = line
    .trim()
    .replace("**", "")
    .replace("__", "")
    .trimStart('#', '-', '*', '•', ' ', '\t')
    .trim()

internal fun splitReviewReply(content: String): ReviewReply {
    val strippedMood = ExpressionTagParser.parse(content.trim().removePrefix("\uFEFF"), streaming = false)
        .visibleText.ifBlank { content.trim().removePrefix("\uFEFF") }
    val allLines = strippedMood.lines()
    var title = ""
    var note = ""
    val bodyLines = ArrayList<String>(allLines.size)
    var reachedJson = false
    for (line in allLines) {
        val rawTrim = line.trim()
        if (!reachedJson) {
            if (rawTrim.isBlank() && bodyLines.isEmpty()) continue
            if (rawTrim == "```" || rawTrim.equals("```json", true)) {
                if (bodyLines.isEmpty()) continue
            }
            if (rawTrim.contains('{')) {
                reachedJson = true
                val cleanedLine = rawTrim.replaceFirst(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
                bodyLines += cleanedLine
                continue
            }
            val headerMatch = reviewHeader.matchEntire(normalizeHeaderCandidate(line))
            if (headerMatch != null) {
                val value = headerMatch.groupValues[2].replace("**", "").trim()
                if (headerMatch.groupValues[1].equals("TITLE", true)) {
                    if (title.isBlank()) title = value
                } else {
                    if (note.isBlank()) note = value
                }
                continue
            }
        }
        bodyLines += line
    }
    var body = bodyLines.joinToString("\n").trim()
    body = body.replaceFirst(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
    if (body.endsWith("```")) body = body.removeSuffix("```").trimEnd()
    return ReviewReply(body.trim(), title, note)
}

private fun String.compact(): String = replace(whitespace, " ").trim()

private val parenthesizedSourceMarkers = Regex(
    """[（(]\s*(?:[\[【]?\s*[NTD]\d+\s*[]】]?(?:\s*[,，、/·\-–—]\s*|\s*))+[）)]?""",
    RegexOption.IGNORE_CASE,
)
private val bracketedSourceMarker = Regex(
    """(?:[\[【(（]\s*[NTD]\d+(?:\s*[,，、/·\-–—]\s*[NTD]?\d+)*\s*[]】)）]|[\[【(（]\s*[NTD]\d+\s*$)(?:[ \t]*[:：])?""",
    RegexOption.IGNORE_CASE,
)
private val bareSourceMarker = Regex(
    """(?:(?<![A-Za-z0-9])[NT]\d+(?![A-Za-z0-9])|(?<![A-Za-z0-9])D\d{2,}(?![A-Za-z0-9]))(?:[ \t]*[:：])?""",
    RegexOption.IGNORE_CASE,
)
private val emptyParens = Regex("""[（(]\s*[）)]""")
private val spaceBeforeCjkPunct = Regex("""[ \t]+([，。！？；：、）\]】])""")
private val multiInlineSpaces = Regex("""[ \t]{2,}""")
private val bulletPrefix = Regex("""^\s*(?:[-*+•]\s+|\d+[.、)]\s*)""")
private val sourceListHeading = Regex(
    """^(?:(?:以下是|以下为|已(?:用到|使用)的|本次(?:使用|参考|用到)的|有效|原始|提取的|窗口内的?)\s*)?""" +
        """(?:通知|账单|交易)(?:(?:与|和|及|、|/)(?:通知|账单|交易))*\s*(?:清单|列表|明细|逐条记录)?$""",
)

internal fun cleanReviewBody(body: String): String {
    var inSourceList = false
    return body.lineSequence().mapNotNull { line ->
        val heading = line.trim { it.isWhitespace() || it in "#*【】[]:：。" }
        val bullet = bulletPrefix.find(line)
        val firstMarker = bracketedSourceMarker.find(line) ?: bareSourceMarker.find(line)
        val sourceBullet = bullet != null && firstMarker?.range?.first == bullet.range.last + 1
        when {
            sourceListHeading.matches(heading) -> {
                inSourceList = true
                null
            }
            sourceBullet || (inSourceList && (bullet != null || line.trimStart().startsWith('|'))) -> null
            else -> {
                if (line.isNotBlank()) inSourceList = false
                var cleaned = parenthesizedSourceMarkers.replace(line, "")
                cleaned = bracketedSourceMarker.replace(cleaned, "")
                cleaned = bareSourceMarker.replace(cleaned, "")
                cleaned = emptyParens.replace(cleaned, "")
                cleaned = spaceBeforeCjkPunct.replace(cleaned, "$1")
                cleaned = multiInlineSpaces.replace(cleaned, " ").trimEnd()
                if (firstMarker?.range?.first == line.indexOfFirst { !it.isWhitespace() }) cleaned.trimStart() else cleaned
            }
        }
    }.joinToString("\n").trim()
}

internal fun clipAtSentenceBoundary(text: String, maxChars: Int): String {
    val compact = text.compact()
    if (compact.length <= maxChars) return compact
    val slice = compact.take(maxChars)
    val sentenceCut = slice.lastIndexOfAny(charArrayOf('。', '！', '？', '!', '?', '；', ';'))
    if (sentenceCut >= maxChars / 2) {
        return slice.substring(0, sentenceCut + 1).trimEnd()
    }
    val clauseCut = slice.lastIndexOfAny(charArrayOf('，', '、', ','))
    if (clauseCut >= (maxChars * 2) / 3) {
        return slice.substring(0, clauseCut).trimEnd() + "…"
    }
    return compact.take((maxChars - 1).coerceAtLeast(1)).trimEnd() + "…"
}
