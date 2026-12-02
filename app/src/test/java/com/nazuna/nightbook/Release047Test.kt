package com.nazuna.nightbook

import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.review.SummaryPlan
import com.nazuna.nightbook.review.cleanReviewBody
import com.nazuna.nightbook.review.modelCompletionBody
import com.nazuna.nightbook.review.reviewNotifications
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class Release047Test {
    @Test fun retryAfterZeroDoesNotReplayModelCompletion() {
        val client = OkHttpClient.Builder().retryOnConnectionFailure(false).build()
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            fun request() = Request.Builder().url(server.url("/v1/chat/completions"))
                .post(modelCompletionBody("""{"model":"fixture"}""")).build()

            client.newCall(request()).execute().use { assertEquals(503, it.code) }
            assertEquals(1, server.requestCount)
            val sent = server.takeRequest()
            assertEquals("POST", sent.method)
            assertEquals("""{"model":"fixture"}""", sent.body.readUtf8())

            client.newCall(request()).execute().use { assertEquals(200, it.code) }
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun coincidentStageWindowsRunOnceAndAnEqualDailyWindowSurvives() {
        val day = LocalDate.of(2026, 12, 2)
        val plan = SummaryPlan(fixed = setOf(LocalTime.NOON), intervalHours = 12)
        val windows = plan.windows(day, day, ZoneOffset.UTC)
        assertEquals(listOf("FIXED", "FIXED", "DAILY"), windows.map { it.kind })
        assertEquals(day.atTime(12, 0).toInstant(ZoneOffset.UTC), windows[0].end)
        assertEquals(7, plan.copy(intervalHours = 6).windows(day, day, ZoneOffset.UTC).size)

        val sameDay = plan.copy(fixed = setOf(LocalTime.MIDNIGHT), intervalHours = 24)
            .windows(day, day, ZoneOffset.UTC)
        assertEquals(listOf("FIXED", "DAILY"), sameDay.map { it.kind })
        assertEquals(sameDay[0].start, sameDay[1].start)
        assertEquals(sameDay[0].end, sameDay[1].end)
    }

    @Test fun keepsActionableTitlesAndActualPaymentsWhileDroppingPromotions() {
        fun notice(id: Long, title: String, body: String) = NotifLogEntity(
            id = id, packageName = "fixture.audit", appName = "测试", title = title,
            content = body, timestamp = id,
        )
        val rows = listOf(
            notice(1, "系统", "充电中"),
            notice(2, "双十二优惠", "满200减50，立即领取优惠券"),
            notice(3, "项目会议改期", "收到"),
            notice(4, "扣款通知", "使用优惠券后实付 30 元"),
            notice(5, "通知", "谢谢"),
        )
        assertEquals(listOf(3L, 4L), reviewNotifications(rows).map { it.id })
    }

    @Test fun stripsReferencesAndSourceListsWhileKeepingConclusionsAndActions() {
        val body = """
            T3: 支出偏高，月底应复核预算。
            [N12] 项目已经重新排期。

            ## 已用到的账单
            - 店铺一：12 元
            - 店铺二：30 元

            【通知与账单明细】
            | 来源 | 信息 |
            | ---- | ---- |
            | 通知 | 原始消息 |

            ## 行动建议
            - 调整次月预算，复核账单后归档。
            - [N23] 不应出现的原始通知。
        """.trimIndent()
        val cleaned = cleanReviewBody(body)
        assertTrue(cleaned.startsWith("支出偏高，月底应复核预算。\n项目已经重新排期。"))
        assertTrue(cleaned.endsWith("## 行动建议\n- 调整次月预算，复核账单后归档。"))
        assertFalse(Regex("[NT]\\d+|店铺|来源|原始|明细").containsMatchIn(cleaned))
    }
}
