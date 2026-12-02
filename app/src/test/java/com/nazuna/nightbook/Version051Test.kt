package com.nazuna.nightbook

import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.SecretCipher
import com.nazuna.nightbook.data.SummaryWindowEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.data.displayTitle
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.SummaryPlan
import com.nazuna.nightbook.review.SummaryScheduler
import com.nazuna.nightbook.review.modelCompletionBody
import com.nazuna.nightbook.review.selectReviewNotifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class Version051Test {

    @Test
    fun modelCompletionBodyIsOneShotToPrevent503AutoRetry() {
        val body = modelCompletionBody("""{"model":"deepseek-chat"}""")
        assertTrue(body.isOneShot())
        assertTrue(body.contentLength() > 0)
    }

    @Test
    fun summaryPlanDeduplicatesIdenticalFixedAndIntervalCoverage() {
        val date = LocalDate.of(2026, 12, 3)
        val zone = ZoneId.of("Asia/Shanghai")
        // Fixed at 06:00, 12:00, 18:00 produces 00-06, 06-12, 12-18, 18-24;
        // intervalHours = 6 produces the exact same 4 spans!
        val plan = SummaryPlan(
            stages = true,
            daily = false,
            fixed = setOf(LocalTime.of(6, 0), LocalTime.NOON, LocalTime.of(18, 0)),
            intervalHours = 6,
        )
        val windows = plan.windows(date, date, zone)
        assertEquals(4, windows.size)
    }

    @Test
    fun summaryWindowStopsRetryingAfterMaxRetries() {
        val initial = SummaryWindowEntity(
            id = "FIXED/2026-12-03/06:00-12:00",
            reportDate = "2026-12-03",
            kind = "FIXED",
            startMillis = 1000L,
            endMillis = 2000L,
            state = "RUNNING",
            retryCount = 0,
        )
        val firstFail = SummaryScheduler.failedWindow(initial)
        assertEquals("RETRY", firstFail.state)
        assertEquals(1, firstFail.retryCount)

        val secondFail = SummaryScheduler.failedWindow(firstFail)
        assertEquals("FAILED_STOPPED", secondFail.state)
        assertEquals(2, secondFail.retryCount)
    }

    @Test
    fun promotionFilterDropsPureCouponsAndKeepsActionableAlerts() {
        val logs = listOf(
            NotifLogEntity(
                id = 1,
                packageName = "com.example.shop",
                appName = "商城",
                title = "双十二大促",
                content = "限时秒杀满200减30优惠券快来抢购",
                timestamp = 10_000L,
            ),
            NotifLogEntity(
                id = 2,
                packageName = "com.example.shop",
                appName = "商城",
                title = "订单已发货",
                content = "您的订单已发货，预计明天派送，附赠限时折扣券",
                timestamp = 11_000L,
            ),
        )
        val selection = selectReviewNotifications(logs)
        assertEquals(listOf(2L), selection.selected.map { it.id })
    }

    @Test
    fun streamingThinkTagSplitterHandlesOpenAndClosedTags() {
        val (cleanOpen, reasonOpen) = LlmReviewClient.splitStreamingThink("<think>先算一下账单")
        assertEquals("", cleanOpen)
        assertEquals("先算一下账单", reasonOpen)

        val (cleanClosed, reasonClosed) = LlmReviewClient.splitStreamingThink("<think>分析完成</think>\n喂，今晚别熬夜了。")
        assertEquals("喂，今晚别熬夜了。", cleanClosed)
        assertEquals("分析完成", reasonClosed)
    }

    @Test
    fun transactionDisplayTitlePrefersItemTitleThenNoteThenMerchant() {
        val base = TransactionEntity(
            amount = 18.5,
            type = "EXPENSE",
            merchant = "瑞幸咖啡",
            category = "餐饮",
            channel = "微信支付",
            timestamp = 100L,
        )
        assertEquals("瑞幸咖啡", base.displayTitle())
        assertEquals("下午提神", base.copy(note = "下午提神").displayTitle())
        assertEquals("生椰拿铁", base.copy(note = "下午提神", itemTitle = "生椰拿铁").displayTitle())
    }

    @Test
    fun secretCipherReadsPlaintextSafely() {
        assertFalse(SecretCipher.isEncrypted("sk-legacy-plain"))
        assertEquals("sk-legacy-plain", SecretCipher.decrypt("sk-legacy-plain"))
        assertEquals("", SecretCipher.decrypt(""))
    }
}
