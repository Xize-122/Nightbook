package com.nazuna.nightbook

import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.TransactionEntity
import com.nazuna.nightbook.review.BloodBankVoice
import com.nazuna.nightbook.review.BloodFlavorEngine
import com.nazuna.nightbook.review.BloodTone
import com.nazuna.nightbook.review.ExpressionTagParser
import com.nazuna.nightbook.review.NazunaMood
import com.nazuna.nightbook.review.NazunaPrompts
import com.nazuna.nightbook.review.NightBgmParser
import com.nazuna.nightbook.review.NightCounter
import com.nazuna.nightbook.review.NightLedgerInsights
import com.nazuna.nightbook.review.NightPhase
import com.nazuna.nightbook.review.ProfileSuggestion
import com.nazuna.nightbook.review.SleepRoomHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class Version060Test {

    @Test
    fun nightPhaseMapsFourCircadianWindowsAccurately() {
        assertEquals(NightPhase.DAY_SLEEP, NightPhase.forHourMinute(9, 30))
        assertEquals(NightPhase.DAY_SLEEP, NightPhase.forHourMinute(17, 29))
        assertEquals(NightPhase.DUSK_WAKE, NightPhase.forHourMinute(17, 30))
        assertEquals(NightPhase.DUSK_WAKE, NightPhase.forHourMinute(19, 59))
        assertEquals(NightPhase.NIGHT_PRIME, NightPhase.forHourMinute(20, 0))
        assertEquals(NightPhase.NIGHT_PRIME, NightPhase.forHourMinute(2, 15))
        assertEquals(NightPhase.DAWN_FADE, NightPhase.forHourMinute(4, 30))
        assertEquals(NightPhase.DAWN_FADE, NightPhase.forHourMinute(5, 59))
    }

    @Test
    fun expressionTagParserStripsMoodTagsAndHoldsIncompleteStreamingPrefix() {
        val holding = ExpressionTagParser.parse("〔破", streaming = true)
        assertTrue(holding.holdingIncompleteTag)
        assertEquals("", holding.visibleText)
        assertNull(holding.mood)

        val blush = ExpressionTagParser.parse("〔破防〕喂、别突然说这种话啊！", streaming = true)
        assertFalse(blush.holdingIncompleteTag)
        assertEquals(NazunaMood.BLUSH, blush.mood)
        assertEquals("喂、别突然说这种话啊！", blush.visibleText)

        val smug = ExpressionTagParser.parse("[得意] 算你没白忙活。", streaming = false)
        assertEquals(NazunaMood.SMUG, smug.mood)
        assertEquals("算你没白忙活。", smug.visibleText)

        val plain = ExpressionTagParser.parse("普通回复不带标签。", streaming = false)
        assertNull(plain.mood)
        assertEquals("普通回复不带标签。", plain.visibleText)
    }

    @Test
    fun nightBgmParserExtractsNeteaseAndSpotifyWhileIgnoringNoise() {
        val spotify = NightBgmParser.parse(
            packageName = NightBgmParser.PKG_SPOTIFY,
            title = "よふかしのうた",
            text = "Creepy Nuts • よふかしのうた",
        )
        assertNotNull(spotify)
        assertEquals("よふかしのうた", spotify!!.trackTitle)
        assertEquals("Creepy Nuts", spotify.artist)
        assertEquals("Spotify", spotify.appName)

        val netease = NightBgmParser.parse(
            packageName = NightBgmParser.PKG_NETEASE,
            title = "堕天",
            text = "Creepy Nuts - アンサンブル・プレイ",
        )
        assertNotNull(netease)
        assertEquals("堕天", netease!!.trackTitle)
        assertEquals("Creepy Nuts", netease.artist)
        assertEquals("网易云音乐", netease.appName)

        val neteaseTitleOnly = NightBgmParser.parse(
            packageName = NightBgmParser.PKG_NETEASE,
            title = "夜に駆ける - YOASOBI",
            text = "",
        )
        assertNotNull(neteaseTitleOnly)
        assertEquals("夜に駆ける", neteaseTitleOnly!!.trackTitle)
        assertEquals("YOASOBI", neteaseTitleOnly.artist)

        assertNull(NightBgmParser.parse(NightBgmParser.PKG_SPOTIFY, "Advertisement", "Spotify"))
        assertNull(NightBgmParser.parse(NightBgmParser.PKG_NETEASE, "网易云音乐", "下载完成"))
        assertNull(NightBgmParser.parse("com.tencent.mm", "微信", "你好"))
    }

    @Test
    fun bloodFlavorAndQuietRooftopModeReflectExhaustionSignals() {
        val bitter = BloodFlavorEngine.compute(
            eveningWorkNotifs = 5,
            lateNightMinutes = 30,
            screenMinutes = 300,
            nightExpenseYuan = 0.0,
            todoDoneCount = 1,
            todoTotalCount = 4,
        )
        assertEquals(BloodTone.BITTER, bitter.tone)
        assertTrue(bitter.isExhausted)
        assertTrue(BloodFlavorEngine.shouldUseQuietRooftopMode(hour = 1, flavor = bitter))
        assertFalse(BloodFlavorEngine.shouldUseQuietRooftopMode(hour = 15, flavor = bitter))

        val sweet = BloodFlavorEngine.compute(
            eveningWorkNotifs = 0,
            lateNightMinutes = 0,
            screenMinutes = 180,
            nightExpenseYuan = 0.0,
            todoDoneCount = 4,
            todoTotalCount = 5,
        )
        assertEquals(BloodTone.SWEET, sweet.tone)
        assertFalse(sweet.isExhausted)
    }

    @Test
    fun nightCounterComputesEpisodeNumbersFromAnchor() {
        val anchor = LocalDate.of(2026, 12, 1)
        assertEquals(1, NightCounter.nightNumber(anchor, anchor))
        assertEquals(10, NightCounter.nightNumber(LocalDate.of(2026, 12, 10), anchor))
        assertEquals("第 10 夜", NightCounter.formatEpisode(10))
        assertEquals("EP.010", NightCounter.formatEpisodeCode(10))
    }

    @Test
    fun nightLedgerInsightsDetectsNightBillsBeerCansOverdueAndStressSpending() {
        val zone = ZoneId.of("Asia/Shanghai")
        val day1 = LocalDate.of(2026, 12, 1)
        val day2 = LocalDate.of(2026, 12, 3)
        val day3 = LocalDate.of(2026, 12, 5)
        fun ts(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

        assertTrue(NightLedgerInsights.isNightTransaction(ts(day1, 23, 15), zone))
        assertTrue(NightLedgerInsights.isNightTransaction(ts(day1, 2, 10), zone))
        assertFalse(NightLedgerInsights.isNightTransaction(ts(day1, 14, 0), zone))
        assertEquals("4.0 罐", NightLedgerInsights.formatBeerCans(32.0, 8.0))

        val notifs = listOf(
            NotifLogEntity(1, "com.ss.android.lark", "飞书", "项目群", "今晚把评审稿改一下", ts(day1, 20, 10)),
            NotifLogEntity(2, "com.alibaba.android.rimet", "钉钉", "老板", "紧急看一下需求", ts(day2, 21, 0)),
            NotifLogEntity(3, "com.ss.android.lark", "飞书", "项目群", "上线排期确认", ts(day3, 20, 30)),
        )
        val txs = listOf(
            TransactionEntity(1, 36.0, "EXPENSE", "美团外卖", "餐饮", "微信支付", "CONFIRMED", ts(day1, 21, 0)),
            TransactionEntity(2, 48.0, "EXPENSE", "全家便利店", "餐饮", "微信支付", "CONFIRMED", ts(day2, 22, 10)),
            TransactionEntity(3, 88.0, "EXPENSE", "淘宝", "购物", "支付宝", "CONFIRMED", ts(day3, 21, 45)),
            TransactionEntity(
                4, 240.0, "EXPENSE", "聚餐垫付", "餐饮", "微信支付", "CONFIRMED",
                ts(LocalDate.of(2026, 11, 20), 19, 0),
                purpose = "SPLIT", personalCents = 8000L,
            ),
        )

        val insight = NightLedgerInsights.detectEmotionalSpending(notifs, txs, zone)
        assertNotNull(insight)
        assertEquals(3, insight!!.matchedDays)
        assertTrue(insight.headline.contains("3 个晚上"))

        val overdue = NightLedgerInsights.overdueReceivables(txs, ts(LocalDate.of(2026, 12, 10), 12, 0), 8.0)
        assertNotNull(overdue)
        assertEquals(1, overdue!!.count)
        assertEquals(160.0, overdue.yuan, 0.01)
    }

    @Test
    fun sleepRoomBarrierProtectsUrgentAndMusicWhileSnoozingWorkUntilWake() {
        val zone = ZoneId.of("Asia/Shanghai")
        val midnight30 = LocalDate.of(2026, 12, 10).atTime(0, 30).atZone(zone).toInstant().toEpochMilli()
        val dur = SleepRoomHelper.snoozeDurationUntilWake(midnight30, 8, 30, zone)
        assertEquals(8L * 3_600_000L, dur)

        assertTrue(SleepRoomHelper.shouldSnoozeDuringSleep("com.ss.android.lark", "项目群", "明天周报改一下"))
        assertFalse(SleepRoomHelper.shouldSnoozeDuringSleep("com.ss.android.lark", "安全提醒", "您的验证码 123456"))
        assertFalse(SleepRoomHelper.shouldSnoozeDuringSleep(NightBgmParser.PKG_SPOTIFY, "Song", "Artist"))
    }

    @Test
    fun promptsIncludeAntiWeirdnessConstraintsAndRuntimeMoodHintAndProfileSuggestionRoundTrip() {
        val chatPrompt = NazunaPrompts.buildSystemPrompt(
            mode = NazunaPrompts.Mode.CHAT,
            outputContract = "contract",
            customQuotes = "",
            liveProfile = "对用户的称呼：西泽",
            runtimeMoodHint = "【此刻情境】第 5 夜 · 血味：偏苦",
        )
        assertTrue(chatPrompt.contains("去异样感"))
        assertTrue(chatPrompt.contains("〔破防〕"))
        assertTrue(chatPrompt.contains("第 5 夜"))

        val sug = ProfileSuggestion("USER", "作息", "周五晚容易报复性熬夜", 5, "近两周规律")
        val decoded = ProfileSuggestion.fromJson(sug.toJsonString())
        assertEquals(sug, decoded)

        val blood = BloodBankVoice.statusSummary(50.0, 50.0, 4, 8, autoPaused = true)
        assertTrue(blood.contains("贫血保护"))
    }
}
