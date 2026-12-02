package com.nazuna.nightbook

import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.SmartBillParser
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.review.NazunaPrompts
import com.nazuna.nightbook.review.buildWorkbookReviewPrompt
import com.nazuna.nightbook.review.cleanReviewBody
import com.nazuna.nightbook.review.reviewNotifications
import com.nazuna.nightbook.review.reviewSources
import com.nazuna.nightbook.review.splitWorkbookReply
import com.nazuna.nightbook.review.workbookReviewContract
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Release046Test {
    @Test fun filtersNotificationNoiseAndDuplicatesLocally() {
        val a = notification(1, "项目交付改期到周五")
        val b = notification(2, a.content)
        val long = notification(3, "随便聊聊".repeat(100) + "请在明天 14:00 前发送合同")
        val rows = reviewNotifications(listOf(a, b, long, notification(4, "充电中"), notification(5, "好的！")))
        assertEquals(listOf(2L, 3L), rows.map { it.id })
        assertTrue(rows.last().content.contains("发送合同"))
    }

    @Test fun cleansSourceListsAndMarkersWhileKeepingIndependentSourceIds() {
        val notification = notification(12, "项目已确认")
        val tx = TransactionEntity(id = 3, amount = 10.0, type = "EXPENSE", merchant = "某商户",
            category = "餐饮", channel = "现金", timestamp = 1)
        val body = """项目已确认[N12]，预算充足(T3)。
            |
            |【通知清单】
            |- [N12] 原通知内容
            |- N23: 另一条通知
            |
            |## 账单列表
            |1. 午餐 ¥10
            |- (T3) 原账单内容
            |
            |下一步是确认交付时间。""".trimMargin()
        val cleaned = cleanReviewBody(body)
        assertTrue(cleaned.startsWith("项目已确认，预算充足。"))
        assertTrue(cleaned.endsWith("下一步是确认交付时间。"))
        assertFalse(Regex("[NT]\\d+|原通知|午餐|原账单|清单|列表").containsMatchIn(cleaned))
        val sources = JSONObject(reviewSources(listOf(notification), listOf(tx), emptyList()))
        assertEquals(12L, sources.getJSONArray("notifications").getLong(0))
        assertEquals(3L, sources.getJSONArray("transactions").getLong(0))
    }

    @Test fun workbookUsesOnlySpreadsheetAndKeepsBodyVerbatim() {
        val system = NazunaPrompts.buildSystemPrompt(NazunaPrompts.Mode.WORKBOOK, workbookReviewContract,
            customQuotes = "PRIVATE_QUOTE", liveProfile = "PRIVATE_PHONE_DATA")
        val user = buildWorkbookReviewPrompt("排期.xlsx", "| 任务 | 进度 |\n| 审核 | 待提交 |")
        assertTrue(user.contains("排期.xlsx") && user.contains("待提交"))
        assertTrue(system.contains("TITLE:"))
        assertFalse(Regex("PRIVATE_|350|650|三段|核心结论|关键进展与异常|收支与待办").containsMatchIn(system + user))
        val body = "\r\n# 风险\r\n  - 审核待提交\r\n\r\n    缩进保留  \r\n"
        val parsed = splitWorkbookReply("TITLE: 排期风险\r\n" + body)
        assertEquals("排期风险", parsed.title)
        assertEquals(body, parsed.body)
    }

    @Test fun localBillParserSeparatesTitleFromPayeeAndKeepsLegacyFallback() {
        val parsed = SmartBillParser.parse("商户：某咖啡店，物品：冰美式，实付 ¥21.50")
        assertEquals(21.50, parsed.amount!!, 0.0)
        assertEquals("某咖啡店", parsed.merchant)
        assertEquals("冰美式", parsed.itemTitle)
        val unlabelled = SmartBillParser.parse("地铁通勤 4 元")
        assertEquals("", unlabelled.merchant)
        assertEquals("地铁通勤", unlabelled.itemTitle)
        val row = TransactionEntity(amount = requireNotNull(parsed.amount), type = parsed.type, merchant = parsed.merchant,
            category = parsed.category, channel = "手动", timestamp = 1, note = "旧备注")
        assertEquals("旧备注", row.displayTitle())
        assertEquals("冰美式", row.copy(itemTitle = parsed.itemTitle).displayTitle())
    }

    private fun notification(id: Long, content: String) =
        NotifLogEntity(id = id, packageName = "fixture.test", appName = "测试", content = content, timestamp = id)
}
