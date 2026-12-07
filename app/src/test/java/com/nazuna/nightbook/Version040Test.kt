package com.nazuna.nightbook

import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.paymentReferenceKey
import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.AiMessageFilter
import com.nazuna.nightbook.review.SummaryPlan
import com.nazuna.nightbook.review.isDeepSeekEndpoint
import com.nazuna.nightbook.review.modelServiceUrl
import com.nazuna.nightbook.review.modelRequest
import com.nazuna.nightbook.review.deepSeekBalanceRequest
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import com.nazuna.nightbook.review.parseNotificationAssessments
import com.nazuna.nightbook.review.resolveReviewTodoDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class Version040Test {
    private val date = LocalDate.parse("2026-11-23")
    private val zone = ZoneId.of("Asia/Hong_Kong")

    @Test fun reviewDatesUseMessageDayAndLeaveUnspecifiedDatesOpen() {
        val sent = LocalDate.of(2026, 12, 31)
        assertEquals("2026-12-31", resolveReviewTodoDate("", "TODAY", sent, "今晚发周报"))
        assertEquals("2027-01-01", resolveReviewTodoDate("", "TOMORROW", sent, "明天发周报"))
        assertEquals("", resolveReviewTodoDate("", "TOMORROW", sent, "今晚发周报"))
        assertEquals("2027-01-02", resolveReviewTodoDate("2027-01-02", "", null))
        assertEquals("", resolveReviewTodoDate("", "TODAY", null))
        assertEquals("", resolveReviewTodoDate("", "", sent))
        assertEquals("", resolveReviewTodoDate("2026-02-30", "", sent))
    }

    @Test fun independentStageAndDailySwitches() {
        val plan = SummaryPlan()
        assertEquals(listOf("FIXED", "FIXED", "DAILY"), plan.windows(date, date, zone).map { it.kind })
        assertEquals(2, plan.copy(daily = false).windows(date, date, zone).size)
        assertEquals(listOf("DAILY"), plan.copy(stages = false).windows(date, date, zone).map { it.kind })
        assertTrue(plan.copy(stages = false, daily = false).windows(date, date, zone).isEmpty())
    }

    @Test fun delayedRunUsesWallBoundariesAndMidnightBelongsToPreviousDay() {
        val legacyPlan = SummaryPlan(
            fixed = setOf(LocalTime.of(6, 0), LocalTime.NOON, LocalTime.of(18, 0)),
            from = LocalTime.MIDNIGHT,
            until = LocalTime.MIDNIGHT,
            dailyAt = LocalTime.MIDNIGHT,
        )
        val windows = legacyPlan.windows(date, date, zone)
        val actualRun = date.atTime(6, 8).atZone(zone).toInstant()
        assertEquals(date.atTime(6, 0).atZone(zone).toInstant(), windows.first { it.end < actualRun }.end)
        val midnight = windows.last()
        assertEquals(date, midnight.reportDate)
        assertEquals(date.plusDays(1).atStartOfDay(zone).toInstant(), midnight.end)
        val early = legacyPlan.copy(dailyAt = LocalTime.of(22, 30)).windows(date, date, zone).first { it.kind == "DAILY" }
        assertEquals(date.atTime(22, 30).atZone(zone).toInstant(), early.end)
    }

    @Test fun fixedAndIntervalCoincideWithSeparateWindows() {
        val plan = SummaryPlan(
            fixed = setOf(LocalTime.of(6, 0), LocalTime.NOON, LocalTime.of(18, 0)),
            intervalHours = 2,
            from = LocalTime.MIDNIGHT,
            until = LocalTime.MIDNIGHT,
            dailyAt = LocalTime.MIDNIGHT,
        )
        val next = plan.next(date.atTime(11, 45).atZone(zone).toInstant(), zone)
        assertEquals(3, next.size)
        assertEquals(setOf("FIXED", "INTERVAL"), next.first().map { it.kind }.toSet())
        assertEquals(setOf(6, 10), next.first().map { it.start.atZone(zone).hour }.toSet())
        assertEquals(2, next.first().map { it.id }.toSet().size)
    }

    @Test fun overnightRuleUsesStartingWeekdayAndEndsAtRestrictedHour() {
        val plan = SummaryPlan(daily = false, fixed = emptySet(), intervalHours = 2,
            days = setOf(DayOfWeek.MONDAY), from = LocalTime.of(22, 0), until = LocalTime.of(3, 0))
        val windows = plan.windows(date, date.plusDays(1), zone)
        assertEquals(listOf(0, 2, 3), windows.map { it.end.atZone(zone).hour })
        assertTrue(windows.all { it.reportDate == date })
        assertEquals(windows.map { it.id }, plan.windows(date, date.plusDays(1), ZoneId.of("UTC")).map { it.id })
    }

    @Test fun springForwardDoesNotCreateOverlappingWindows() {
        val transition = LocalDate.parse("2026-03-08")
        val ny = ZoneId.of("America/New_York")
        val plan = SummaryPlan(
            daily = false,
            fixed = setOf(LocalTime.of(2, 30), LocalTime.of(3, 0)),
            from = LocalTime.MIDNIGHT,
            until = LocalTime.MIDNIGHT,
        )
        val windows = plan.windows(transition, transition, ny)
        assertTrue(windows.all { it.start < it.end })
        assertTrue(windows.zipWithNext().all { (first, second) -> first.end == second.start })
        assertEquals(23 * 3600, windows.sumOf { it.end.epochSecond - it.start.epochSecond })
    }

    @Test fun splitAndPartialSettlementUseCentsAndKeepOrdinaryIncomeSeparate() {
        val original = bill(120.0).copy(id = 7, purpose = "SPLIT", personalCents = Ledger.share(12000, 3))
        val settled = bill(30.0).copy(type = "INCOME", settlesId = 7)
        val income = bill(10.0).copy(type = "INCOME")
        val totals = Ledger.totals(listOf(original, settled, income, bill(900.0).copy(status = "PENDING")))
        assertEquals(12000L, totals.expense)
        assertEquals(4000L, totals.personal)
        assertEquals(8000L, totals.receivable)
        assertEquals(5000L, totals.receivable - totals.recovered)
        assertEquals(1000L, totals.income)
        assertEquals(34L, Ledger.share(100, 3))
        assertEquals(267L, Ledger.cents(2.665))
    }

    @Test fun highConfidenceOnlyAndMalformedOrContradictoryRowsStayAvailable() {
        fun row(id: Int, tags: JSONArray = JSONArray()) = JSONObject().put("id", id)
            .put("category", "AD").put("confidence", 0.97).put("delete", true).put("reason", "广告")
            .put("facts", tags).put("actions", JSONArray())
        val response = JSONObject().put("assessments", JSONArray()
            .put(row(1))
            .put(row(2, JSONArray().put("周五交付")))
            .put(row(3).put("confidence", 1.7))
            .put(row(4)).put(row(4).put("delete", false))
            .put(row(5).put("confidence", 0.4))
            .put(row(6).put("id", "6"))
            .put(row(99)))
        val results = parseNotificationAssessments(response, (1L..7L).toSet())
        assertEquals(setOf(1L, 5L), results.keys)
        assertTrue(results.getValue(1).canExclude)
        assertFalse(results.getValue(5).canExclude)
    }

    @Test fun protectsLateTaskCueAndAcknowledgementsAcrossSyntheticBacklog() {
        val logs = (1..100).map { i -> notification(i.toLong(), "哈哈，真有意思 $i") } + listOf(
            notification(101, "随便聊聊".repeat(1000) + "请在明天 14:00 前发送合同"),
            notification(102, "群友：好的"),
            notification(103, "项目交付改期到周五"),
            notification(104, "合同交付再改期到下周一"),
        )
        val important = logs.filter { it.id > 100 }
        assertEquals(0, important.count { !AiMessageFilter.protected(it) })
        assertEquals(100, logs.count { !AiMessageFilter.protected(it) })
    }

    @Test fun onlyOfficialEndpointCanUseBalanceAndRequestsStayOnConfiguredPath() {
        assertTrue(isDeepSeekEndpoint("https://api.deepseek.com/v1/"))
        assertFalse(isDeepSeekEndpoint("https://api.deepseek.com.example.test/v1"))
        assertFalse(isDeepSeekEndpoint("https://api.deepseek.com:8443"))
        assertFalse(isDeepSeekEndpoint("https://api.deepseek.com/custom"))
        assertFalse(isDeepSeekEndpoint("http://api.deepseek.com"))
        val target = modelServiceUrl("https://example.test/gateway/v1", "chat/completions")
        assertEquals("https://example.test/gateway/v1/chat/completions", target.toString())
        assertEquals("https://example.test/gateway/v1/models", modelServiceUrl("https://example.test/gateway/v1", "models").toString())
        assertThrows(IllegalArgumentException::class.java) { modelServiceUrl("https://example.test/?next=x", "models") }
    }

    @Test fun fakeModelAndBalanceRequestsUseTheirConfiguredCredentials() {
        val custom = "https://example.test/gateway/v1"
        val official = "https://api.deepseek.com/v1"
        MockWebServer().use { server ->
            val destinations = mutableListOf<String>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val outgoing = chain.request()
                destinations.add(outgoing.url.host)
                // Keep the production URL visible to the test, and deliver the synthetic
                // request to the in-process server without contacting either service.
                chain.proceed(outgoing.newBuilder().url(server.url(outgoing.url.encodedPath)).build())
            }.build()
            fun call(request: okhttp3.Request) {
                server.enqueue(MockResponse().setBody("{}"))
                client.newCall(request).execute().use { assertEquals(200, it.code) }
            }
            call(modelRequest(custom, "fake-custom", "chat/completions").post("filter".toRequestBody()).build())
            call(modelRequest(custom, "fake-custom", "chat/completions").post("image".toRequestBody()).build())
            assertNull(deepSeekBalanceRequest(custom, "fake-custom"))
            repeat(2) { call(requireNotNull(deepSeekBalanceRequest(official, "fake-official"))) }
            assertEquals(listOf("example.test", "example.test", "api.deepseek.com", "api.deepseek.com"), destinations)
            repeat(2) {
                val request = server.takeRequest()
                assertEquals("/gateway/v1/chat/completions", request.path)
                assertEquals("Bearer fake-custom", request.getHeader("Authorization"))
            }
            repeat(2) {
                val request = server.takeRequest()
                assertEquals("/user/balance", request.path)
                assertEquals("Bearer fake-official", request.getHeader("Authorization"))
            }
        }
    }

    @Test fun receiptKeysRequireAFullReferenceAndIncludeTheProvider() {
        assertNull(paymentReferenceKey("微信支付", "12345"))
        val key = paymentReferenceKey("微信支付", " testRef1234567 ")
        assertNotNull(key)
        assertEquals(key, paymentReferenceKey("微信支付", "testRef1234567"))
        assertNotEquals(key, paymentReferenceKey("支付宝", "testRef1234567"))
    }

    private fun notification(id: Long, content: String) = NotifLogEntity(id = id, packageName = "test.example",
        appName = "合成通知", content = content, timestamp = Instant.EPOCH.toEpochMilli())

    private fun bill(amount: Double) = TransactionEntity(amount = amount, type = "EXPENSE", merchant = "虚构商户",
        category = "其他", channel = "测试", status = "CONFIRMED", timestamp = 50)
}
