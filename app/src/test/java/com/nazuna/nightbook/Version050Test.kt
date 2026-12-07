package com.nazuna.nightbook

import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.ReviewTodoMatcher
import com.nazuna.nightbook.data.TodoEntity
import com.nazuna.nightbook.data.TransactionDeduplicator
import com.nazuna.nightbook.review.NazunaPrompts
import com.nazuna.nightbook.review.selectReviewNotifications
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Version050Test {

    @Test
    fun transactionDeduplicatorBlocksCrossChannelBurstAndAllowsLaterEvent() {
        val base = 1_000_000L
        assertTrue(TransactionDeduplicator.shouldAccept(38.50, "微信支付", base))
        // Same amount from bank SMS within 30s should be deduplicated
        assertFalse(TransactionDeduplicator.shouldAccept(38.50, "招商银行", base + 12_000L))
        // Same channel within 60s should be deduplicated
        assertFalse(TransactionDeduplicator.shouldAccept(38.50, "微信支付", base + 45_000L))
        // Different channel after 30s is accepted
        assertTrue(TransactionDeduplicator.shouldAccept(38.50, "支付宝", base + 35_000L))
        // Same channel after 60s is accepted
        assertTrue(TransactionDeduplicator.shouldAccept(38.50, "微信支付", base + 65_000L))
    }

    @Test
    fun reviewNotificationSelectionPreservesLongContentAndReportsDrops() {
        val longBody = "项目评审改期通知：" + "详细议程与需求调整内容".repeat(30)
        val assessment = JSONObject().put(
            "results",
            JSONArray().put(
                JSONObject()
                    .put("id", 1L)
                    .put("category", "WORK")
                    .put("delete", false)
                    .put("confidence", 0.95)
                    .put("reason", "工作安排")
                    .put("facts", JSONArray().put("周五15:00前提交方案"))
                    .put("actions", JSONArray().put("同步给客户")),
            ),
        ).toString()

        val logs = (1..30).map { index ->
            NotifLogEntity(
                id = index.toLong(),
                packageName = "com.tencent.mm",
                appName = "微信",
                title = if (index == 1) "项目群通知" else "朋友群 $index",
                content = if (index == 1) longBody else "日常闲聊消息第 $index 条哈哈",
                timestamp = 10_000L + index * 100L,
                assessment = if (index == 1) assessment else null,
            )
        }

        val selection = selectReviewNotifications(logs)
        assertEquals(15, selection.selected.size)
        assertEquals(15, selection.droppedCount)
        assertTrue(selection.truncatedCount >= 1)
        val first = selection.selected.first { it.id == 1L }
        assertTrue(first.content.length > 120)
        assertTrue(first.content.contains("周五15:00前提交方案"))
    }

    @Test
    fun reviewPromptKeepsCompactWrittenStyleWhileChatKeepsQuotes() {
        val reviewPrompt = NazunaPrompts.buildSystemPrompt(
            mode = NazunaPrompts.Mode.REVIEW,
            outputContract = "contract",
            customQuotes = "保持简洁干练。",
            liveProfile = "【开场称谓】助手称谓：日迹助手；对用户称呼：你",
        )
        assertTrue(reviewPrompt.contains("日迹手帐"))
        assertTrue(reviewPrompt.contains("开场招呼"))
        assertTrue(reviewPrompt.contains("书面"))
        assertFalse(reviewPrompt.contains("保持简洁干练。"))
        assertFalse(reviewPrompt.contains("七草荠"))
        assertFalse(reviewPrompt.contains("吸血鬼"))

        val chatPrompt = NazunaPrompts.buildSystemPrompt(
            mode = NazunaPrompts.Mode.CHAT,
            outputContract = "contract",
            customQuotes = "保持简洁干练。",
            liveProfile = "【实时双档案】\n对用户的称呼：你",
        )
        assertTrue(chatPrompt.contains("保持简洁干练。"))
        assertTrue(chatPrompt.contains("日迹手帐"))
        assertFalse(chatPrompt.contains("七草荠"))
    }

    @Test
    fun reviewTodoMatcherDetectsExactDuplicateAndSimilarTask() {
        val existing = listOf(
            TodoEntity(id = 1, title = "提交周五项目进度周报", domain = "WORK", status = "ACTIVE", date = "2026-12-04"),
        )
        val exact = ReviewTodoMatcher.find(
            TodoEntity(title = "提交周五项目进度周报", domain = "WORK", date = "2026-12-04"),
            existing,
        )
        assertNotNull(exact)
        assertTrue(exact!!.duplicate)

        val similar = ReviewTodoMatcher.find(
            TodoEntity(title = "周五前提交项目进度周报", domain = "WORK", date = "2026-12-05"),
            existing,
        )
        assertNotNull(similar)
        assertFalse(similar!!.duplicate)

        val unrelated = ReviewTodoMatcher.find(
            TodoEntity(title = "买便利店冰啤酒", domain = "LIFE", date = "2026-12-04"),
            existing,
        )
        assertNull(unrelated)
    }
}
