package com.nazuna.nightbook.review

import com.nazuna.nightbook.data.NightbookDao
import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.TodoEntity
import org.json.JSONArray
import org.json.JSONObject

private const val WORKBOOK_CHAR_LIMIT = 18_000
private const val REVIEW_NOTIFICATION_LIMIT = 100

internal data class ReviewWindowInputs(
    val notifications: List<NotifLogEntity>,
    val transactions: List<TransactionEntity>,
) {
    val isEmpty get() = notifications.isEmpty() && transactions.isEmpty()
}

internal suspend fun reviewWindowInputs(dao: NightbookDao, start: Long, end: Long) = ReviewWindowInputs(
    reviewNotifications(dao.notifLogsInRange(start, end)),
    reviewTransactions(dao.transactionsInRange(start, end)),
)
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

private val protection = Regex(
    "工作|会议|任务|提交|截止|改期|调整|deadline|项目|客户|合同|发票|报销|工资|转账|退款|订单|物流|快递|" +
        "验证码|密码|登录|安全|审批|报告|文件|打卡|面试|预约|地点|地址|需要|确认|麻烦|请|取消|推迟|" +
        "¥|￥|[0-9]元|[0-9]点|[0-9]月|[0-9]日|[0-9]:[0-9]|明天|后天|上午|下午|地址|支付|收款|@",
    RegexOption.IGNORE_CASE,
)
private val casualNoise = Regex(
    """^(?:[\p{P}\s]*(?:收到|好的?|嗯+|哈哈+|谢谢|OK|优惠券|促销广告)[\p{P}\s]*)+$""",
    RegexOption.IGNORE_CASE,
)

private data class ReviewNotification(val row: NotifLogEntity, val dedupKey: String, val highSignal: Boolean)

internal fun reviewNotifications(rows: List<NotifLogEntity>): List<NotifLogEntity> {
    val candidates = rows.mapNotNull { row ->
        val title = row.title.compact()
        val content = row.content.compact()
        val rawText = "$title $content".trim()
        if (rawText.length < 3 || casualNoise.matches(content.ifBlank { title })) return@mapNotNull null
        if (notificationNoise.containsMatchIn(rawText) &&
            notificationNoise.replace(rawText, "").count(Char::isLetterOrDigit) < 24
        ) return@mapNotNull null
        val highSignal = protection.containsMatchIn(rawText)
        val excerpt = if (content.length > 90 && highSignal) content.take(44) + "…" + content.takeLast(45)
            else content.take(90)
        ReviewNotification(
            row = row.copy(title = title.take(90), content = excerpt),
            dedupKey = "${row.packageName}|$rawText",
            highSignal = highSignal,
        )
    }
    return candidates.sortedWith(
        compareByDescending<ReviewNotification> { it.highSignal }
            .thenByDescending { it.row.timestamp }.thenByDescending { it.row.id },
    ).distinctBy { it.dedupKey }
        .groupBy { it.row.packageName }.values.flatMap { it.take(8) }
        .sortedWith(compareByDescending<ReviewNotification> { it.highSignal }.thenByDescending { it.row.timestamp })
        .take(REVIEW_NOTIFICATION_LIMIT).map { it.row }
        .sortedWith(compareBy({ it.timestamp }, { it.id }))
}

internal fun reviewTransactions(rows: List<TransactionEntity>): List<TransactionEntity> = rows
    .filter { row ->
        row.amount.isFinite() && row.amount > 0 &&
            (row.status == "CONFIRMED" || row.status == "PENDING" &&
                (row.itemTitle.isNotBlank() || row.merchant.isNotBlank() && row.merchant != "未知商户"))
    }
    .distinctBy { it.sourceKey?.takeIf(String::isNotBlank) ?: it.id }
    .map { row ->
        row.copy(
            itemTitle = row.itemTitle.safeBillText(80),
            merchant = row.merchant.safeBillText(60).ifBlank { "未知商户" },
            category = row.category.safeBillText(24),
            channel = row.channel.safeBillText(24),
            note = row.note.safeBillText(24),
        )
    }

private fun String.safeBillText(limit: Int) =
    if (imageMetadata.containsMatchIn(this)) "" else compact().take(limit)

internal fun buildWorkbookReviewPrompt(tableName: String, markdown: String): String = buildString {
    appendLine("工作表文件名：${tableName.compact().take(200)}")
    appendLine("本次分析的事实只来自以下工作表。")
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
private val generatedPrefix = Regex("""^\[(?:工作表|阶段[^\]]*|全天[^\]]*)]\s*""")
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

internal fun splitReviewReply(content: String): ReviewReply {
    val lines = content.trim().lineSequence().iterator()
    var title = ""
    var note = ""
    var hasBody = false
    val body = buildString {
        while (lines.hasNext()) {
            val line = lines.next()
            if (!hasBody) {
                val trimmed = line.trim().removePrefix("**").removeSuffix("**")
                if (trimmed.isBlank() || trimmed == "```" || trimmed.equals("```json", true)) continue
                val match = reviewHeader.matchEntire(trimmed)
                if (match != null) {
                    val text = match.groupValues[2].removePrefix("**").trim()
                    if (match.groupValues[1].equals("TITLE", true)) title = text else note = text
                    continue
                }
                hasBody = true
            }
            appendLine(line)
        }
    }
    return ReviewReply(body.trimEnd().removeSuffix("```").trimEnd(), title, note)
}

private fun String.compact(): String = replace(whitespace, " ").trim()

internal val workbookReviewContract = """
    根据工作表的真实主题、列结构、数据规模和特征，自行选择分析框架、标题层级和重点。
    有证据时可讨论指标、趋势、异常、风险或行动建议。事实仅来自本次工作表。
    首行写 TITLE: <简短标题>，换行后直接写正文。
""".trimIndent()

internal fun splitWorkbookReply(content: String): ReviewReply {
    val firstLine = content.substringBefore('\n').trimEnd('\r')
    val title = reviewHeader.matchEntire(firstLine)
        ?.takeIf { it.groupValues[1].equals("TITLE", ignoreCase = true) }
        ?.groupValues?.get(2)?.trim()
    return ReviewReply(if (title == null) content else content.substringAfter('\n', ""), title.orEmpty(), "")
}

private val sourceMarker = Regex(
    """[\[【(（]\s*[NT]\d+\s*[]】)）]|(?<![A-Za-z0-9])[NT]\d+(?![A-Za-z0-9])\s*[:：]?""",
    RegexOption.IGNORE_CASE,
)
private val sourceListRow = Regex(
    """^\s*(?:[-*•]\s*|\d+[.、]\s*)?[\[【(（]?[NT]\d+(?![A-Za-z0-9])(?:[]】)）:：.]|\s)""",
    RegexOption.IGNORE_CASE,
)
private val sourceListHeading = Regex("""^[#\s【\[*]*(?:(?:有效|原始|提取的)?通知|账单|交易)(?:清单|列表|明细|逐条记录)[\s】\]*:：]*$""")
private val bulletRow = Regex("""^\s*(?:[-*•]|\d+[.、])\s*\S""")

internal fun cleanReviewBody(body: String): String {
    var inSourceList = false
    return body.lineSequence().mapNotNull { line ->
        if (sourceListHeading.matches(line)) {
            inSourceList = true
            null
        } else if (sourceListRow.containsMatchIn(line) || inSourceList && bulletRow.containsMatchIn(line)) {
            null
        } else {
            if (line.isNotBlank()) inSourceList = false
            sourceMarker.replace(line, "").trimEnd()
        }
    }.joinToString("\n").trim()
}

internal fun reviewSources(
    notifications: List<NotifLogEntity>, transactions: List<TransactionEntity>, todos: List<TodoEntity>,
): String = JSONObject()
    .put("notifications", JSONArray(notifications.map { it.id }))
    .put("transactions", JSONArray(transactions.map { it.id }))
    .put("todos", JSONArray(todos.map { it.id })).toString()
