package com.nazuna.nightbook

import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.NotificationParser
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.AiMessageFilter
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.NightLedgerInsights
import com.nazuna.nightbook.review.SummaryPlan
import com.nazuna.nightbook.review.SummaryScheduler
import com.nazuna.nightbook.review.modelCompletionBody
import com.nazuna.nightbook.review.uncoveredTimeRanges
import com.nazuna.nightbook.ui.screens.resolveMorningStartMillis
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class Version063Test {
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun rollingDailyWindowCovers2300To2400WithoutBlindSpotAcrossDays() {
        val day1 = LocalDate.of(2026, 12, 21)
        val day2 = LocalDate.of(2026, 12, 22)
        val dailyWindows = SummaryPlan().windows(day1, day2, zone).filter { it.kind == "DAILY" }
        assertEquals(2, dailyWindows.size)
        assertEquals(day1.minusDays(1).atTime(23, 0).atZone(zone).toInstant(), dailyWindows[0].start)
        assertEquals(day1.atTime(23, 0).atZone(zone).toInstant(), dailyWindows[0].end)
        assertEquals(dailyWindows[0].end, dailyWindows[1].start)
        assertEquals(day2.atTime(23, 0).atZone(zone).toInstant(), dailyWindows[1].end)

        // Explicit 24:00 plan continues to use exact natural day [00:00, 24:00)
        val naturalDay = SummaryPlan(dailyAt = LocalTime.MIDNIGHT).windows(day2, day2, zone).single { it.kind == "DAILY" }
        assertEquals(day2.atStartOfDay(zone).toInstant(), naturalDay.start)
        assertEquals(day2.plusDays(1).atStartOfDay(zone).toInstant(), naturalDay.end)
    }

    @Test
    fun uncoveredTimeRangesSubtractsStageWindowsCleanly() {
        val day = LocalDate.of(2026, 12, 22)
        fun ts(d: LocalDate, h: Int) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        val windowStart = ts(day.minusDays(1), 23)
        val windowEnd = ts(day, 23)
        val covered = listOf(
            ts(day, 0) to ts(day, 12),
            ts(day, 12) to ts(day, 18),
        )
        val uncovered = uncoveredTimeRanges(windowStart, windowEnd, covered)
        assertEquals(
            listOf(
                ts(day.minusDays(1), 23) to ts(day, 0),
                ts(day, 18) to ts(day, 23),
            ),
            uncovered,
        )
        assertTrue(uncoveredTimeRanges(windowStart, windowEnd, listOf(windowStart to windowEnd)).isEmpty())
    }

    @Test
    fun biweeklySettlementParserSalvagesTruncatedPayload() {
        assertEquals(25, AiMessageFilter.BATCH_SIZE)
        val truncated = """
            {
              "comparison_review": "西沢，这两周节奏拉开差距了。\n【双周范围】12-08 至 12-21\n【双周数据】支出降低 18%。\n【双周事实】本周按时交付核心版本。\n【双周分析】晚间加班减少带动睡眠改善。",
              "impression_profile": "倾向夜间集中攻克复杂工程问题，白天更适合处理同步类任务。",
              "profile_suggestion": {"side": "USER", "category": "作息", "content": "晚间十点后不
        """.trimIndent()
        val settled = LlmReviewClient.parseBiweeklySettlement(truncated)
        assertTrue(settled.comparisonReview.contains("支出降低 18%"))
        assertTrue(settled.impressionProfile.contains("倾向夜间集中攻克"))
        assertNull(settled.profileSuggestion)

        val partialNoProfile = """
            {"comparison_review": "西沢，双周节奏平稳。\n【双周分析】无异常波动。", "impression_pro
        """.trimIndent()
        val fallbackSettled = LlmReviewClient.parseBiweeklySettlement(
            partialNoProfile,
            existingImpression = "已有稳定档案。",
        )
        assertEquals("已有稳定档案。", fallbackSettled.impressionProfile)
    }

    @Test
    fun reasoningExhaustionPreservesActualUsageTokensAndAlternativeKeys() {
        val exhaustedBody = JSONObject()
            .put(
                "choices",
                JSONArray().put(
                    JSONObject()
                        .put("finish_reason", "length")
                        .put(
                            "message",
                            JSONObject()
                                .put("content", "")
                                .put("reasoning_content", "长篇推理过程占满了全部输出配额"),
                        ),
                ),
            )
            .put(
                "usage",
                JSONObject()
                    .put("input_tokens", 2450)
                    .put("output_tokens", 12800),
            )
            .toString()

        val parsed = LlmReviewClient.parseCompletionJson(exhaustedBody, allowTruncated = true)
        assertEquals(2450L, parsed.promptTokens)
        assertEquals(12800L, parsed.completionTokens)
        assertNotNull(parsed.errorMessage)
        assertTrue(parsed.errorMessage!!.contains("推理过程占满了输出额度"))
    }

    @Test
    fun effectiveMaxTokensDistinguishesFlashFromProAndCompatRetryStepsThroughBoth400s() {
        assertEquals(2_400, LlmReviewClient.effectiveMaxTokens("deepseek-v4-flash", 2_400))
        assertEquals(2_400, LlmReviewClient.effectiveMaxTokens("gemini-2.5-flash", 2_400))
        assertTrue(LlmReviewClient.effectiveMaxTokens("gemini-2.5-flash-thinking", 2_400) >= 8_192)
        assertTrue(LlmReviewClient.effectiveMaxTokens("deepseek-v4-pro", 2_400) >= 8_192)

        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(400)
                    .setBody("""{"error":{"message":"max_tokens exceeds 8192 limit"}}"""),
            )
            server.enqueue(
                MockResponse().setResponseCode(400)
                    .setBody("""{"error":{"message":"temperature is not supported for this model"}}"""),
            )
            server.enqueue(
                MockResponse().setResponseCode(200)
                    .setBody("""{"choices":[{"message":{"content":"ok"}}]}"""),
            )
            val httpClient = OkHttpClient()
            val messages = JSONArray().put(JSONObject().put("role", "user").put("content", "hi"))
            val body = LlmReviewClient.executeChatCompletionRaw(
                httpClient = httpClient,
                requestBuilder = { json ->
                    Request.Builder().url(server.url("/chat/completions"))
                        .post(modelCompletionBody(json)).build()
                },
                model = "o3-mini",
                messages = messages,
                temperature = 0.78,
                requestedMaxTokens = 12_800,
            )
            assertTrue(body.contains("\"ok\""))
            assertEquals(3, server.requestCount)
            val firstReq = JSONObject(server.takeRequest().body.readUtf8())
            val secondReq = JSONObject(server.takeRequest().body.readUtf8())
            val thirdReq = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(12_800, firstReq.getInt("max_tokens"))
            assertEquals(8_192, secondReq.getInt("max_tokens"))
            assertTrue(secondReq.has("temperature"))
            assertEquals(8_192, thirdReq.getInt("max_tokens"))
            assertFalse(thirdReq.has("temperature"))
        }
    }

    @Test
    fun zeroBalanceStillTriggersBudgetGuardWhileUninitializedDoesNot() {
        assertEquals(
            "BUDGET_GUARD_PAUSED",
            SummaryScheduler.evaluateAutoPauseReason(
                budgetGuardEnabled = true,
                isDeepSeek = true,
                monthlyBudgetYuan = 20.0,
                monthStartBalance = 50.0,
                lastKnownBalance = 0.0,
                dailyLimit = 24,
                todayAutoCalls = 0,
                todayAutoFailures = 0,
            ),
        )
        assertNull(
            SummaryScheduler.evaluateAutoPauseReason(
                budgetGuardEnabled = true,
                isDeepSeek = true,
                monthlyBudgetYuan = 20.0,
                monthStartBalance = 50.0,
                lastKnownBalance = -1.0,
                dailyLimit = 24,
                todayAutoCalls = 0,
                todayAutoFailures = 0,
            ),
        )
    }

    @Test
    fun morningRangeHandlesPostMidnightNightOwlHoursWithoutInvertingBounds() {
        val lateNight = LocalDate.of(2026, 12, 22).atTime(1, 30).atZone(zone).toInstant().toEpochMilli()
        val lateStart = resolveMorningStartMillis(lateNight, zone)
        assertEquals(
            LocalDate.of(2026, 12, 21).atTime(6, 0).atZone(zone).toInstant().toEpochMilli(),
            lateStart,
        )
        assertTrue(lateStart < lateNight)

        val afternoon = LocalDate.of(2026, 12, 22).atTime(14, 0).atZone(zone).toInstant().toEpochMilli()
        val afternoonStart = resolveMorningStartMillis(afternoon, zone)
        assertEquals(
            LocalDate.of(2026, 12, 22).atTime(6, 0).atZone(zone).toInstant().toEpochMilli(),
            afternoonStart,
        )
    }

    @Test
    fun overdueReceivablesMatchesLedgerContractAndEmotionalWindowReflectsActualSpan() {
        val now = LocalDate.of(2026, 12, 22).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val tenDaysAgo = LocalDate.of(2026, 12, 12).atTime(19, 0).atZone(zone).toInstant().toEpochMilli()
        val txs = listOf(
            // personalCents == null -> Ledger.receivable treats as 0 (not full amount!)
            TransactionEntity(1, 200.0, "EXPENSE", "聚餐", "餐饮", "微信支付", "CONFIRMED", tenDaysAgo, purpose = "SPLIT", personalCents = null),
            // REFUND with personalCents = 0 -> full 80 yuan receivable
            TransactionEntity(2, 80.0, "EXPENSE", "退货商品", "购物", "支付宝", "CONFIRMED", tenDaysAgo, purpose = "REFUND", personalCents = 0L),
        )
        val overdue = NightLedgerInsights.overdueReceivables(txs, now, 8.0)
        assertNotNull(overdue)
        assertEquals(1, overdue!!.count)
        assertEquals(80.0, overdue.yuan, 0.01)

        // Short 5-day notification span uses "近期" instead of misleading "近四周"
        fun ts(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        val d1 = LocalDate.of(2026, 12, 18)
        val d2 = LocalDate.of(2026, 12, 20)
        val d3 = LocalDate.of(2026, 12, 22)
        val shortNotifs = listOf(
            NotifLogEntity(1, "com.ss.android.lark", "飞书", "项目", "加班改一下", ts(d1, 20, 0)),
            NotifLogEntity(2, "com.ss.android.lark", "飞书", "项目", "紧急评审", ts(d2, 20, 30)),
            NotifLogEntity(3, "com.ss.android.lark", "飞书", "项目", "需求汇报", ts(d3, 21, 0)),
        )
        val shortTxs = listOf(
            TransactionEntity(11, 30.0, "EXPENSE", "外卖", "餐饮", "微信支付", "CONFIRMED", ts(d1, 20, 45)),
            TransactionEntity(12, 40.0, "EXPENSE", "外卖", "餐饮", "微信支付", "CONFIRMED", ts(d2, 21, 15)),
            TransactionEntity(13, 50.0, "EXPENSE", "便利店", "餐饮", "微信支付", "CONFIRMED", ts(d3, 21, 30)),
        )
        val shortInsight = NightLedgerInsights.detectEmotionalSpending(shortNotifs, shortTxs, zone)
        assertNotNull(shortInsight)
        assertTrue(shortInsight!!.headline.startsWith("近期有 3 个晚上"))
    }

    @Test
    fun biweeklyDueResolverSupportsSundayAndMondayCatchUpWithoutFalseTriggers() {
        // 2024-01-01 is anchor Monday (2024 leap year); 2026-12-14 is period start Monday (1078 % 14 == 0),
        // so 2026-12-27 is due Sunday and 2026-12-28 is next Monday.
        val periodStart = LocalDate.of(2026, 12, 14)
        val dueSunday = LocalDate.of(2026, 12, 27)
        val nextMonday = LocalDate.of(2026, 12, 28)
        val nextThursday = LocalDate.of(2026, 12, 31)

        assertEquals(periodStart, LlmReviewClient.resolveDueBiweeklyPeriodStart(dueSunday, "", periodStart))
        assertNull(LlmReviewClient.resolveDueBiweeklyPeriodStart(dueSunday, periodStart.toString(), periodStart))

        // Missed Sunday -> Monday catches up the just-ended period when user had records
        assertEquals(periodStart, LlmReviewClient.resolveDueBiweeklyPeriodStart(nextMonday, "", periodStart))
        // Brand-new user starting on Monday should NOT settle empty previous period
        assertNull(LlmReviewClient.resolveDueBiweeklyPeriodStart(nextMonday, "", nextMonday))
        // Past 3-day catch-up window does not settle stale period
        assertNull(LlmReviewClient.resolveDueBiweeklyPeriodStart(nextThursday, "", periodStart))
    }

    @Test
    fun notificationParserBlocksTitleOnlyVerificationCodes() {
        val analysis = NotificationParser.analyze(
            content = "请勿泄露给他人，5分钟内有效",
            title = "登录验证码 482910",
            packageName = "com.android.mms",
            appName = "信息",
        )
        assertTrue(analysis.hasVerificationCode)
        assertTrue(analysis.isVerificationOnly)
        assertNull(analysis.payment)
    }
}
