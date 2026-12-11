package com.nazuna.nightbook

import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.SummaryScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Version062Test {

    @Test
    fun autoPauseReasonCountsSuccessfulCallsAndGuardsNonDeepSeekAndMonthRollover() {
        // 6 successful + 6 failed calls should NOT trigger a limit of 8 or 24 prematurely
        assertNull(
            SummaryScheduler.evaluateAutoPauseReason(
                budgetGuardEnabled = true,
                isDeepSeek = true,
                monthlyBudgetYuan = 50.0,
                monthStartBalance = 100.0,
                lastKnownBalance = 80.0,
                dailyLimit = 24,
                todayAutoCalls = 12,
                todayAutoFailures = 6,
            ),
        )

        // Reaching effective successful limit trips DAILY_LIMIT_PAUSED
        assertEquals(
            "DAILY_LIMIT_PAUSED",
            SummaryScheduler.evaluateAutoPauseReason(
                budgetGuardEnabled = false,
                isDeepSeek = true,
                monthlyBudgetYuan = 50.0,
                monthStartBalance = 100.0,
                lastKnownBalance = 100.0,
                dailyLimit = 24,
                todayAutoCalls = 26,
                todayAutoFailures = 2,
            ),
        )

        // Runaway failure ceiling still protects against infinite retry storms
        assertEquals(
            "DAILY_LIMIT_PAUSED",
            SummaryScheduler.evaluateAutoPauseReason(
                budgetGuardEnabled = false,
                isDeepSeek = true,
                monthlyBudgetYuan = 50.0,
                monthStartBalance = 100.0,
                lastKnownBalance = 100.0,
                dailyLimit = 12,
                todayAutoCalls = 24,
                todayAutoFailures = 24,
            ),
        )

        // dailyLimit = 0 disables daily limit completely
        assertNull(
            SummaryScheduler.evaluateAutoPauseReason(
                budgetGuardEnabled = false,
                isDeepSeek = true,
                monthlyBudgetYuan = 50.0,
                monthStartBalance = 100.0,
                lastKnownBalance = 100.0,
                dailyLimit = 0,
                todayAutoCalls = 99,
                todayAutoFailures = 0,
            ),
        )

        // Stale DeepSeek balance does NOT trigger BUDGET_GUARD_PAUSED on non-DeepSeek endpoints
        assertNull(
            SummaryScheduler.evaluateAutoPauseReason(
                budgetGuardEnabled = true,
                isDeepSeek = false,
                monthlyBudgetYuan = 20.0,
                monthStartBalance = 100.0,
                lastKnownBalance = 50.0,
                dailyLimit = 24,
                todayAutoCalls = 0,
                todayAutoFailures = 0,
            ),
        )

        // Cleared balance after month rollover does NOT trigger BUDGET_GUARD_PAUSED
        assertNull(
            SummaryScheduler.evaluateAutoPauseReason(
                budgetGuardEnabled = true,
                isDeepSeek = true,
                monthlyBudgetYuan = 20.0,
                monthStartBalance = 0.0,
                lastKnownBalance = 0.0,
                dailyLimit = 24,
                todayAutoCalls = 0,
                todayAutoFailures = 0,
            ),
        )

        // Exceeded budget on DeepSeek official endpoint DOES trigger BUDGET_GUARD_PAUSED
        assertEquals(
            "BUDGET_GUARD_PAUSED",
            SummaryScheduler.evaluateAutoPauseReason(
                budgetGuardEnabled = true,
                isDeepSeek = true,
                monthlyBudgetYuan = 20.0,
                monthStartBalance = 100.0,
                lastKnownBalance = 79.0,
                dailyLimit = 24,
                todayAutoCalls = 0,
                todayAutoFailures = 0,
            ),
        )
    }

    @Test
    fun effectiveMaxTokensHandlesDeepSeekFlashAndDeepSeekV4Pro() {
        assertEquals(2_400, LlmReviewClient.effectiveMaxTokens("deepseek-flash", 2_400))
        assertEquals(3_200, LlmReviewClient.effectiveMaxTokens("deepseek-flash", 3_200))
        val v4Phased = LlmReviewClient.effectiveMaxTokens("deepseek-v4-pro", 2_400)
        val v4Daily = LlmReviewClient.effectiveMaxTokens("deepseek-v4-pro", 3_200)
        assertTrue(v4Phased in 8_192..16_384)
        assertTrue(v4Daily in 12_800..16_384)
    }

    @Test
    fun splitThinkTagsStripsUnclosedTruncatedThinkBlock() {
        val (clean, reason) = LlmReviewClient.splitThinkTags(
            "<think>先梳理今天全部通知和账单，发现有 3 笔消费……",
        )
        assertEquals("", clean)
        assertTrue(reason.contains("先梳理今天全部通知和账单"))

        val (clean2, reason2) = LlmReviewClient.splitThinkTags(
            "<think>思考结束</think>\nTITLE: 今日复盘\n{\"review\":{\"core_conclusion\":\"ok\"}}",
        )
        assertTrue(clean2.startsWith("TITLE: 今日复盘"))
        assertEquals("思考结束", reason2)
    }

    @Test
    fun parseReviewResponseHandlesTrailingCommasProsePrefixedAndArrayTruncatedJson() {
        val trailingCommaJson = """
            TITLE: 深宵联调与账目梳理
            NOTE: 主线完成，无超支异常。
            {
              "review": {
                "greeting": "喂，西沢，今晚搞定了。",
                "core_conclusion": "定时复盘与模型兼容补丁全部通过。",
                "progress_and_anomalies": "排除了 60 秒唤醒锁与限流拦截问题。",
                "spending_and_tasks": "今日确认支出 ¥25.00，明早升级测试。",
              },
              "next_preview": "明早观察 12:00 与 18:00 定时唤醒。",
              "work_todos": [],
            }
        """.trimIndent()
        val parsed1 = LlmReviewClient.parseReviewResponse(trailingCommaJson, "第 12 夜 ·", "全天进展与待办回顾")
        assertEquals("第 12 夜 · 深宵联调与账目梳理", parsed1.title)
        assertTrue(parsed1.summary.contains("定时复盘与模型兼容补丁全部通过。"))
        assertEquals("明早观察 12:00 与 18:00 定时唤醒。", parsed1.nextPreview)

        val prosePrefixedTruncatedArray = """
            TITLE: 晚间复盘摘要记录
            NOTE: 截断后依然保留完整板块。
            好的，这是今晚的复盘结果：
            {
              "review": {
                "greeting": "西沢，今天节奏挺稳。",
                "core_conclusion": ["完成核心模块上线", "确认 DeepSeek 接口稳定"],
                "progress_and_anomalies": ["下午评审顺利通过", "晚间无紧急告警"],
                "spending_and_tasks": "今日支出 ¥42.00，明日跟进回归。"
              },
              "work_todos": [{"title": "回归测试", "prio
        """.trimIndent()
        val parsed2 = LlmReviewClient.parseReviewResponse(
            content = prosePrefixedTruncatedArray,
            prefix = "第 13 夜 ·",
            fallbackTitle = "全天进展与待办回顾",
            truncated = true,
        )
        assertTrue(parsed2.summary.contains("完成核心模块上线；确认 DeepSeek 接口稳定"))
        assertTrue(parsed2.summary.contains("下午评审顺利通过；晚间无紧急告警"))
        assertTrue(parsed2.summary.contains("今日支出 ¥42.00，明日跟进回归。"))
        assertFalse(parsed2.summary.contains("\"work_todos\""))
    }
}
