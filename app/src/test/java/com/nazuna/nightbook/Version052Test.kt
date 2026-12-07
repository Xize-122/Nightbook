package com.nazuna.nightbook

import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.review.AiMessageFilter
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.NazunaPrompts
import com.nazuna.nightbook.review.SummaryPlan
import com.nazuna.nightbook.review.filterUncoveredNotifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class Version052Test {

    @Test
    fun defaultSummaryPlanUsesTwoStagesAnd2300Daily() {
        val date = LocalDate.of(2026, 12, 7)
        val zone = ZoneId.of("Asia/Shanghai")
        val windows = SummaryPlan().windows(date, date, zone)
        assertEquals(3, windows.size)
        assertEquals(listOf("FIXED", "FIXED", "DAILY"), windows.map { it.kind })
        assertEquals(listOf(12, 18, 23), windows.map { it.end.atZone(zone).hour })
        assertEquals(listOf(0, 12, 0), windows.map { it.start.atZone(zone).hour })
    }

    @Test
    fun extendedLocalNoiseFilterDropsPromoCasualAndSystemWithoutTouchingProtected() {
        val promo = NotifLogEntity(1, "com.shop", "商城", "双十二狂欢节", "签到领积分立减优惠券", 1000L)
        val casual = NotifLogEntity(2, "com.tencent.mm", "微信", "群聊", "张三：哈哈哈笑死", 2000L)
        val system = NotifLogEntity(3, "android", "系统", "后台运行", "正在同步 [图片]", 3000L)
        val work = NotifLogEntity(4, "com.ss.android.lark", "飞书", "项目群", "请明天下午3点前提交方案，顺便签到领券", 4000L)

        assertNotNull(AiMessageFilter.localNoiseReason(promo))
        assertNotNull(AiMessageFilter.localNoiseReason(casual))
        assertNotNull(AiMessageFilter.localNoiseReason(system))
        assertNull(AiMessageFilter.localNoiseReason(work))
        assertEquals(45, AiMessageFilter.BATCH_SIZE)
    }

    @Test
    fun filterUncoveredNotificationsSkipsAlreadySummarizedStageRanges() {
        val logs = listOf(
            NotifLogEntity(1, "pkg", "App", "上午", "上午事件", 100L),
            NotifLogEntity(2, "pkg", "App", "下午", "下午事件", 250L),
            NotifLogEntity(3, "pkg", "App", "晚间", "晚间新增", 450L),
        )
        val covered = listOf(0L to 200L, 200L to 400L)
        val uncovered = filterUncoveredNotifications(logs, covered)
        assertEquals(listOf(3L), uncovered.map { it.id })
    }

    @Test
    fun publicPromptsRestrictQuotesToChatAndNeverLeakPersonalPersona() {
        val quotes = "保持简洁干练的风格补充。"
        val reviewPrompt = NazunaPrompts.buildSystemPrompt(
            mode = NazunaPrompts.Mode.WINDOWED,
            outputContract = "contract",
            customQuotes = quotes,
            liveProfile = "【开场称谓】助手称谓：日迹助手；对用户称呼：你",
        )
        assertFalse(reviewPrompt.contains(quotes))
        assertFalse(reviewPrompt.contains("七草荠"))
        assertFalse(reviewPrompt.contains("西沢"))
        assertTrue(reviewPrompt.contains("书面"))
        assertTrue(reviewPrompt.contains("日迹助手"))

        val chatPrompt = NazunaPrompts.buildSystemPrompt(
            mode = NazunaPrompts.Mode.CHAT,
            outputContract = "contract",
            customQuotes = quotes,
            liveProfile = "【实时双档案】\n对用户的称呼：你",
        )
        assertTrue(chatPrompt.contains(quotes))
        assertTrue(chatPrompt.contains("日迹手帐"))
        assertFalse(chatPrompt.contains("七草荠"))
    }

    @Test
    fun effectiveMaxTokensRespectsStandardCapsAndScalesForReasoningModels() {
        assertEquals(800, LlmReviewClient.effectiveMaxTokens("deepseek-chat", 800))
        assertEquals(1600, LlmReviewClient.effectiveMaxTokens("gpt-4o-mini", 1600))
        assertTrue(LlmReviewClient.effectiveMaxTokens("deepseek-reasoner", 800) >= 4096)
        assertTrue(LlmReviewClient.effectiveMaxTokens("deepseek-r1", 1400) >= 4096)
        assertTrue(LlmReviewClient.effectiveMaxTokens("o3-mini", 1200) >= 4096)
    }
}
