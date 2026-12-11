package com.nazuna.nightbook

import com.nazuna.nightbook.review.AiException
import com.nazuna.nightbook.review.LlmReviewClient
import com.nazuna.nightbook.review.SummaryScheduler
import com.nazuna.nightbook.review.parseNotificationAssessmentsSalvage
import com.nazuna.nightbook.review.splitReviewReply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class Version061Test {

    @Test
    fun parseReviewResponseHandlesBoldHeadersInlineFenceAndDedupedEpisodeTitle() {
        val raw = """
            〔安静〕
            **TITLE:** 第 8 夜 · 完成了核心模块联调与账目核对
            **NOTE:** 主线交付收尾，晚间消费克制。
            ```json{"review":{"greeting":"喂，西沢，第 8 夜收工了。","core_conclusion":"今天完成了接口联调与回归测试。","progress_and_anomalies":"飞书项目群确认明早发版，无阻塞异常。","spending_and_tasks":"今日确认支出 ¥36.50，明日优先提交发布单。"},"next_preview":"明早 10 点前发版，顺手催回聚餐垫款。","work_todos":[{"title":"提交发布单","priority":"HIGH","first_step_hint":"核对版本号与变更记录"}],"life_todos":[]}```
        """.trimIndent()

        val parsed = LlmReviewClient.parseReviewResponse(raw, "第 8 夜 ·", "全天进展与待办回顾")
        assertEquals("第 8 夜 · 完成了核心模块联调与账目核对", parsed.title)
        assertEquals("主线交付收尾，晚间消费克制。", parsed.userNote)
        assertTrue(parsed.summary.contains("喂，西沢，第 8 夜收工了。"))
        assertTrue(parsed.summary.contains("【核心结论】\n今天完成了接口联调与回归测试。"))
        assertTrue(parsed.summary.contains("【关键进展与异常】\n飞书项目群确认明早发版，无阻塞异常。"))
        assertTrue(parsed.summary.contains("【收支与待办建议】\n今日确认支出 ¥36.50，明日优先提交发布单。"))
        assertFalse(parsed.summary.contains("\"core_conclusion\""))
        assertEquals("明早 10 点前发版，顺手催回聚餐垫款。", parsed.nextPreview)
        assertEquals(1, parsed.payload.optJSONArray("work_todos")?.length())
    }

    @Test
    fun parseReviewResponseSupportsFlatJsonArraySectionsAndEmbeddedMeta() {
        val raw = """
            {
              "title": "工作日高强度评审与支出盘点",
              "note": "会议密集但进度可控，晚间注意休息。",
              "greeting": "西沢，今天跑得够满的。",
              "core_conclusion": ["完成三场技术评审", "修复线上复盘解析异常"],
              "progress_and_anomalies": ["14:00 通过版本验收", "19:40 收到客户临时改期消息"],
              "spending_and_tasks": ["支出 ¥52.00（餐饮）", "明日确认客户新排期"],
              "next_preview": "明天周五，把改期方案同步给客户。",
              "work_todos": []
            }
        """.trimIndent()

        val parsed = LlmReviewClient.parseReviewResponse(raw, "第 9 夜 ·", "全天进展与待办回顾")
        assertEquals("第 9 夜 · 工作日高强度评审与支出盘点", parsed.title)
        assertEquals("会议密集但进度可控，晚间注意休息。", parsed.userNote)
        assertTrue(parsed.summary.contains("完成三场技术评审；修复线上复盘解析异常"))
        assertTrue(parsed.summary.contains("14:00 通过版本验收；19:40 收到客户临时改期消息"))
        assertTrue(parsed.summary.contains("支出 ¥52.00（餐饮）；明日确认客户新排期"))
        assertEquals("明天周五，把改期方案同步给客户。", parsed.nextPreview)
    }

    @Test
    fun parseReviewResponseSupportsStringReviewAndTrailingBraces() {
        val raw = """
            TITLE: 今日复盘简报记录
            NOTE: 整体节奏平稳，无异常支出。
            {
              "review": "西沢，今晚挺安静的。\n\n【核心结论】\n白天按计划收尾了全部日常任务。\n\n【关键进展与异常】\n无明显异常。\n\n【收支与待办建议】\n今日确认支出 ¥18.00。",
              "next_preview": "周末好好补一觉。"
            }
            备注：以上依据窗口内记录生成 {v0.6.1}
        """.trimIndent()

        val parsed = LlmReviewClient.parseReviewResponse(raw, "第 10 夜 ·", "全天进展与待办回顾")
        assertTrue(parsed.summary.contains("白天按计划收尾了全部日常任务。"))
        assertFalse(parsed.summary.contains("{v0.6.1}"))
        assertEquals("周末好好补一觉。", parsed.nextPreview)
    }

    @Test
    fun parseReviewResponseSalvagesTruncatedJsonInsteadOfFailingOrDumpingRawJson() {
        val truncatedRaw = """
            TITLE: 晚间复盘与次日安排
            NOTE: 核心开发完成，待办明早继续。
            {
              "review": {
                "greeting": "喂，西沢，今天忙到挺晚啊。",
                "core_conclusion": "完成了 Android 端复盘引擎重构并通过全部单测。",
                "progress_and_anomalies": "排查出定时限流死循环与通知筛选截断两个根因，已修复。",
                "spending_and_tasks": "今日无大额支出，明早打包发布新版本。"
              },
              "next_preview": "明早发版后记得测一下定时复盘。",
              "work_todos": [{"title": "发布新版本", "priority": "HI
        """.trimIndent()

        val parsed = LlmReviewClient.parseReviewResponse(
            content = truncatedRaw,
            prefix = "第 11 夜 ·",
            fallbackTitle = "全天进展与待办回顾",
            truncated = true,
        )
        assertEquals("第 11 夜 · 晚间复盘与次日安排", parsed.title)
        assertTrue(parsed.summary.contains("完成了 Android 端复盘引擎重构并通过全部单测。"))
        assertTrue(parsed.summary.contains("排查出定时限流死循环与通知筛选截断两个根因，已修复。"))
        assertTrue(parsed.summary.contains("今日无大额支出，明早打包发布新版本。"))
        assertFalse(parsed.summary.contains("\"work_todos\""))
        assertEquals("明早发版后记得测一下定时复盘。", parsed.nextPreview)
    }

    @Test
    fun parseReviewResponseRejectsCorruptEmptyJsonAndSupportsPlainTextReview() {
        assertThrows(AiException::class.java) {
            LlmReviewClient.parseReviewResponse("""{"review": {""", "第 1 夜 ·", "全天进展与待办回顾", truncated = true)
        }

        val plain = """
            TITLE: 轻松度过的一天记录
            NOTE: 没有新增紧急事项。
            【核心结论】
            今天没有重要工作消息（模板 {示例} 不影响正文）。
        """.trimIndent()
        val parsed = LlmReviewClient.parseReviewResponse(plain, "第 2 夜 ·", "全天进展与待办回顾")
        assertTrue(parsed.summary.contains("今天没有重要工作消息"))
    }

    @Test
    fun splitReviewReplyStripsHeadersEvenWithIntroAndMarkdown() {
        val reply = splitReviewReply(
            """
            - **TITLE**: 阶段工作进展同步
            - **NOTE**: 接口验收已完成
            ```json
            {"review":{"core_conclusion":"ok"}}
            ```
            """.trimIndent(),
        )
        assertEquals("阶段工作进展同步", reply.title)
        assertEquals("接口验收已完成", reply.note)
        assertTrue(reply.body.startsWith("{"))
    }

    @Test
    fun effectiveMaxTokensCoversModernReasoningModelsWithoutBreakingStandardCaps() {
        assertEquals(800, LlmReviewClient.effectiveMaxTokens("deepseek-chat", 800))
        assertEquals(2_400, LlmReviewClient.effectiveMaxTokens("gpt-4o-mini", 2_400))
        assertTrue(LlmReviewClient.effectiveMaxTokens("deepseek-reasoner", 1_400) >= 6_144)
        assertTrue(LlmReviewClient.effectiveMaxTokens("qwq-32b", 1_400) >= 6_144)
        assertTrue(LlmReviewClient.effectiveMaxTokens("qwen3-235b-a22b", 1_400) >= 6_144)
        assertTrue(LlmReviewClient.effectiveMaxTokens("gemini-2.5-pro", 1_400) >= 6_144)
        assertTrue(LlmReviewClient.effectiveMaxTokens("deepseek-reasoner", 3_200) <= 16_384)
    }

    @Test
    fun pausedNextAlarmDefersCleanlyWithoutTwoSecondLoop() {
        val zone = ZoneId.of("Asia/Shanghai")
        val now = LocalDate.of(2026, 12, 10).atTime(18, 5).atZone(zone).toInstant().toEpochMilli()

        val dailyDeferred = SummaryScheduler.pausedNextAlarmMillis("DAILY_LIMIT_PAUSED", now, zone)
        val dailyZoned = Instant.ofEpochMilli(dailyDeferred).atZone(zone)
        assertEquals(LocalDate.of(2026, 12, 11), dailyZoned.toLocalDate())
        assertEquals(0, dailyZoned.hour)
        assertEquals(1, dailyZoned.minute)

        val budgetDeferred = SummaryScheduler.pausedNextAlarmMillis("BUDGET_GUARD_PAUSED", now, zone)
        assertEquals(now + 6L * 3_600_000L, budgetDeferred)
    }

    @Test
    fun notificationAssessmentSalvageRecoversCompletedItemsFromTruncatedBatch() {
        val truncated = """
            {"assessments":[
              {"id":1000000,"category":"AD","delete":true,"confidence":0.95,"reason":"促销广告","facts":[],"actions":[]},
              {"id":2000000,"category":"WORK","delete":false,"confidence":0.92,"reason":"会议提醒","facts":["下午3点评审"],"actions":["准备PPT"]},
              {"id":3000000,"category":"CASUAL","delete":true,"confi
        """.trimIndent()

        val recovered = parseNotificationAssessmentsSalvage(truncated, setOf(1_000_000L, 2_000_000L, 3_000_000L))
        assertEquals(setOf(1_000_000L, 2_000_000L), recovered.keys)
        assertTrue(recovered.getValue(1_000_000L).canExclude)
        assertFalse(recovered.getValue(2_000_000L).canExclude)
    }
}
