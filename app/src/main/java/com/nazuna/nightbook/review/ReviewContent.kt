package com.nazuna.nightbook.review

import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.TransactionEntity

private const val WORKBOOK_CHAR_LIMIT = 18_000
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

private data class ReviewNotification(val row: NotifLogEntity, val dedupKey: String, val highSignal: Boolean)

internal fun reviewNotifications(rows: List<NotifLogEntity>): List<NotifLogEntity> {
    val candidates = rows.mapNotNull { row ->
        val title = row.title.compact()
        val content = row.content.compact()
        val rawText = "$title $content".trim()
        if (rawText.length < 3) return@mapNotNull null
        if (notificationNoise.containsMatchIn(rawText) &&
            notificationNoise.replace(rawText, "").count(Char::isLetterOrDigit) < 24
        ) return@mapNotNull null
        ReviewNotification(
            row = row.copy(title = title.take(90), content = content.take(90)),
            dedupKey = "${row.appName}|${rawText.take(48)}",
            highSignal = AiMessageFilter.protected(row),
        )
    }
    return candidates.sortedWith(
        compareByDescending<ReviewNotification> { it.highSignal }
            .thenByDescending { it.row.timestamp }.thenByDescending { it.row.id },
    ).distinctBy { it.dedupKey }
        .groupBy { it.row.appName }.values.flatMap { group -> group.take(8).map { it.row } }
        .sortedWith(compareBy({ it.timestamp }, { it.id }))
}

internal fun reviewTransactions(rows: List<TransactionEntity>): List<TransactionEntity> = rows
    .filter { row ->
        row.status == "CONFIRMED" ||
            (row.status == "PENDING" && row.amount.isFinite() && row.amount > 0 &&
                row.merchant.isNotBlank() && row.merchant != "未知商户")
    }
    .map { row ->
        row.copy(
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
