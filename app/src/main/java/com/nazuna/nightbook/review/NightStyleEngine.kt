package com.nazuna.nightbook.review

import com.nazuna.nightbook.data.Ledger
import com.nazuna.nightbook.data.NotifLogEntity
import com.nazuna.nightbook.data.TransactionEntity
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Local circadian phase driving both the visual nocturnal rhythm and Nazuna's presence.
 * All daytime productivity features stay 100% available in every phase.
 */
enum class NightPhase(
    val badge: String,
    val titleHint: String,
    val chatSubtitle: String,
    val backdropAlpha: Float,
    val neonIntensity: Float,
) {
    DAY_SLEEP(
        badge = "◇ 拉帘补觉中",
        titleHint = "拉帘补觉 · 白昼潜行",
        chatSubtitle = "拉着窗帘打盹 · 叫她也会醒",
        backdropAlpha = 0.16f,
        neonIntensity = 0.52f,
    ),
    DUSK_WAKE(
        badge = "✦ 黄昏刚醒",
        titleHint = "黄昏苏醒 · 准备入夜",
        chatSubtitle = "刚伸完懒腰 · 准备出门",
        backdropAlpha = 0.25f,
        neonIntensity = 0.82f,
    ),
    NIGHT_PRIME(
        badge = "☽ 霓虹夜游中",
        titleHint = "深夜全盛 · 屋顶在线",
        chatSubtitle = "天台在线 · 随时开聊",
        backdropAlpha = 0.34f,
        neonIntensity = 1.0f,
    ),
    DAWN_FADE(
        badge = "☾ 黎明将至",
        titleHint = "天快亮了 · 该收手去睡",
        chatSubtitle = "太阳快出来了 · 别硬撑",
        backdropAlpha = 0.22f,
        neonIntensity = 0.68f,
    ),
    ;

    companion object {
        fun forTime(time: LocalTime): NightPhase = forHourMinute(time.hour, time.minute)

        fun forHourMinute(hour: Int, minute: Int = 0): NightPhase {
            val mins = hour * 60 + minute
            return when {
                mins in (6 * 60) until (17 * 60 + 30) -> DAY_SLEEP
                mins in (17 * 60 + 30) until (20 * 60) -> DUSK_WAKE
                mins >= 20 * 60 || mins < 4 * 60 -> NIGHT_PRIME
                else -> DAWN_FADE
            }
        }
    }
}

/** Real-time expression states driven by lightweight leading mood tags in chat replies. */
enum class NazunaMood(val tag: String, val label: String) {
    NORMAL("平常", "平常"),
    SMUG("得意", "得意"),
    DISDAIN("嫌弃", "嫌弃"),
    BLUSH("破防", "破防"),
    QUIET("安静", "安静"),
}

data class ParsedMoodReply(
    val mood: NazunaMood?,
    val visibleText: String,
    val holdingIncompleteTag: Boolean = false,
)

/**
 * Strips an optional leading mood tag such as `〔得意〕` / `〔破防〕` while preventing
 * incomplete tag brackets from flickering on screen during SSE streaming.
 */
object ExpressionTagParser {
    private val leadingTag = Regex("""^\s*[〔【\[]\s*(平常|得意|嫌弃|破防|安静)\s*[〕】\]]\s*""")
    private val openBracket = setOf('〔', '【', '[')
    private val closeBracket = setOf('〕', '】', ']')

    fun parse(raw: String, streaming: Boolean = false): ParsedMoodReply {
        val trimmedStart = raw.trimStart()
        val match = leadingTag.find(trimmedStart)
        if (match != null) {
            val mood = NazunaMood.entries.firstOrNull { it.tag == match.groupValues[1] }
            val clean = trimmedStart.substring(match.range.last + 1).trimStart()
            return ParsedMoodReply(mood = mood, visibleText = clean, holdingIncompleteTag = false)
        }
        if (streaming && trimmedStart.isNotEmpty() && trimmedStart[0] in openBracket &&
            trimmedStart.length <= 6 && trimmedStart.none { it in closeBracket }
        ) {
            return ParsedMoodReply(mood = null, visibleText = "", holdingIncompleteTag = true)
        }
        return ParsedMoodReply(mood = null, visibleText = raw, holdingIncompleteTag = false)
    }
}

enum class BloodTone { BITTER, ASTRINGENT, TIPSY, SWEET, CRISP }

data class BloodFlavor(
    val label: String,
    val tone: BloodTone,
    val isExhausted: Boolean,
    val bitterness: Int,
)

/** Computes a zero-token local "blood flavor" summary from today's signals. */
object BloodFlavorEngine {
    private val workPackages = setOf(
        "com.alibaba.android.rimet",
        "com.ss.android.lark",
        "com.tencent.wework",
        "com.microsoft.teams",
        "com.slack",
    )
    private val workKeywords = Regex("""加班|上线|评审|需求|报销|客户|周报|汇报|会议|排期|紧急|处理一下|发一下|改一下""")

    fun isWorkNotification(log: NotifLogEntity): Boolean =
        log.packageName in workPackages || workKeywords.containsMatchIn("${log.title} ${log.content}")

    fun compute(
        eveningWorkNotifs: Int,
        lateNightMinutes: Int,
        screenMinutes: Int,
        nightExpenseYuan: Double,
        todoDoneCount: Int,
        todoTotalCount: Int,
    ): BloodFlavor {
        val bitterScore = (eveningWorkNotifs * 18 + (if (screenMinutes > 360) 20 else 0) +
            (if (lateNightMinutes >= 45) 25 else lateNightMinutes / 2)).coerceIn(0, 100)
        val completionRate = if (todoTotalCount > 0) todoDoneCount.toFloat() / todoTotalCount else 0f
        return when {
            eveningWorkNotifs >= 4 || (eveningWorkNotifs >= 2 && lateNightMinutes >= 40) -> BloodFlavor(
                label = "偏苦 · 带加班咖啡因",
                tone = BloodTone.BITTER,
                isExhausted = true,
                bitterness = bitterScore.coerceAtLeast(65),
            )
            lateNightMinutes >= 45 || screenMinutes >= 420 -> BloodFlavor(
                label = "发涩 · 凌晨还在刷屏",
                tone = BloodTone.ASTRINGENT,
                isExhausted = true,
                bitterness = bitterScore.coerceAtLeast(55),
            )
            nightExpenseYuan >= 20.0 -> BloodFlavor(
                label = "微醺 · 深夜便利店味",
                tone = BloodTone.TIPSY,
                isExhausted = false,
                bitterness = bitterScore,
            )
            todoTotalCount >= 2 && completionRate >= 0.7f && eveningWorkNotifs <= 1 -> BloodFlavor(
                label = "回甘 · 难得没被白天纠缠",
                tone = BloodTone.SWEET,
                isExhausted = false,
                bitterness = bitterScore.coerceAtMost(28),
            )
            else -> BloodFlavor(
                label = "清冽 · 屋顶晚风味",
                tone = BloodTone.CRISP,
                isExhausted = false,
                bitterness = bitterScore.coerceAtMost(35),
            )
        }
    }

    fun shouldUseQuietRooftopMode(hour: Int, flavor: BloodFlavor, lateNightMinutes: Int = 0): Boolean =
        (hour in 0..4) && (flavor.isExhausted || lateNightMinutes >= 45)
}

/** Episode-style "第 N 夜" calculator anchored at covenant start date or earliest DB record. */
object NightCounter {
    fun nightNumber(targetDate: LocalDate, anchorDate: LocalDate?): Int {
        val base = anchorDate ?: targetDate
        return (ChronoUnit.DAYS.between(base, targetDate) + 1L).coerceAtLeast(1L).toInt()
    }

    fun formatEpisode(nightNumber: Int): String = "第 ${nightNumber.coerceAtLeast(1)} 夜"

    fun formatEpisodeCode(nightNumber: Int): String =
        String.format(Locale.ROOT, "EP.%03d", nightNumber.coerceAtLeast(1))
}

data class ParsedBgm(
    val trackTitle: String,
    val artist: String,
    val appName: String,
    val packageName: String,
) {
    fun displayLine(): String = if (artist.isBlank()) trackTitle else "$trackTitle — $artist"
}

/**
 * Local-only music notification extractor tuned for NetEase Cloud Music and Spotify
 * (with graceful fallback for common players). Never sends music logs to AI screening.
 */
object NightBgmParser {
    const val PKG_NETEASE = "com.netease.cloudmusic"
    const val PKG_NETEASE_LITE = "com.netease.cloudmusic.lite"
    const val PKG_SPOTIFY = "com.spotify.music"
    private const val PKG_QQ_MUSIC = "com.tencent.qqmusic"
    private const val PKG_APPLE_MUSIC = "com.apple.android.music"

    val supportedPackages = setOf(
        PKG_NETEASE,
        PKG_NETEASE_LITE,
        PKG_SPOTIFY,
        PKG_QQ_MUSIC,
        PKG_APPLE_MUSIC,
    )

    private val ignoredTitles = setOf(
        "网易云音乐", "spotify", "qq音乐", "apple music", "正在播放", "暂停播放",
        "advertisement", "广告", "心动模式", "私人fm", "私人漫游", "推荐", "每日推荐",
    )
    private val systemNoise = Regex("""下载完成|正在下载|缓存|更新|已连接|蓝牙|歌词已开启|桌面歌词|听歌识曲""")

    fun isMusicPackage(packageName: String): Boolean = packageName in supportedPackages

    fun parse(packageName: String, title: String, text: String, subText: String = ""): ParsedBgm? {
        if (!isMusicPackage(packageName)) return null
        val rawTitle = title.replace(Regex("\\s+"), " ").trim()
        val rawText = text.replace(Regex("\\s+"), " ").trim()
        val rawSub = subText.replace(Regex("\\s+"), " ").trim()
        if (rawTitle.isBlank()) return null
        if (rawTitle.lowercase(Locale.ROOT) in ignoredTitles) return null
        if (systemNoise.containsMatchIn("$rawTitle $rawText")) return null

        val appName = when (packageName) {
            PKG_NETEASE, PKG_NETEASE_LITE -> "网易云音乐"
            PKG_SPOTIFY -> "Spotify"
            PKG_QQ_MUSIC -> "QQ音乐"
            PKG_APPLE_MUSIC -> "Apple Music"
            else -> "音乐"
        }

        val (track, artist) = when (packageName) {
            PKG_SPOTIFY -> parseSpotify(rawTitle, rawText, rawSub)
            PKG_NETEASE, PKG_NETEASE_LITE -> parseNetease(rawTitle, rawText)
            else -> parseGeneric(rawTitle, rawText)
        }
        val cleanTrack = track.trim().take(80)
        val cleanArtist = artist.trim().take(60)
        if (cleanTrack.isBlank() || cleanTrack.lowercase(Locale.ROOT) in ignoredTitles) return null
        return ParsedBgm(
            trackTitle = cleanTrack,
            artist = cleanArtist,
            appName = appName,
            packageName = packageName,
        )
    }

    private fun parseSpotify(title: String, text: String, subText: String): Pair<String, String> {
        // Spotify MediaStyle: title = track name; text = artist (or "Artist • Album" / "Artist — Album")
        val rawArtist = text.ifBlank { subText }
        val artist = rawArtist
            .substringBefore(" • ")
            .substringBefore(" · ")
            .substringBefore(" — ")
            .trim()
        return title to artist
    }

    private fun parseNetease(title: String, text: String): Pair<String, String> {
        // NetEase Cloud Music: title = song title (or "Song - Artist"); text = "Artist - Album" or lyric/artist
        if (text.isBlank() && title.contains(" - ")) {
            val song = title.substringBefore(" - ").trim()
            val artist = title.substringAfter(" - ").trim()
            if (song.isNotBlank()) return song to artist
        }
        val artist = text
            .substringBefore(" - ")
            .substringBefore(" — ")
            .substringBefore(" · ")
            .trim()
        // If NetEase puts a long lyric sentence in text, avoid mistaking a 30+ char lyric line for artist
        val safeArtist = if (artist.length > 32 && artist.contains(' ')) "" else artist
        return title to safeArtist
    }

    private fun parseGeneric(title: String, text: String): Pair<String, String> {
        val artist = text.substringBefore(" - ").substringBefore(" • ").trim()
        return title to artist
    }
}

data class OverdueReceivableSummary(
    val count: Int,
    val yuan: Double,
    val beerCans: Double,
    val maxDays: Int,
)

data class EmotionalSpendingInsight(
    val matchedDays: Int,
    val totalNightSpendYuan: Double,
    val headline: String,
)

/** Cross-week local ledger insights: night bills, beer cans, overdue receivables, stress spending. */
object NightLedgerInsights {
    private val impulseCategories = setOf("餐饮", "购物", "娱乐", "日用", "其他")
    private const val TWO_HOURS_MILLIS = 2L * 60L * 60L * 1000L
    private const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L

    fun isNightTransaction(timestampMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val hour = Instant.ofEpochMilli(timestampMillis).atZone(zone).hour
        return hour >= 22 || hour < 5
    }

    fun beerCans(yuan: Double, canPriceYuan: Double): Double {
        val price = canPriceYuan.coerceIn(1.0, 100.0)
        return (yuan.coerceAtLeast(0.0) / price)
    }

    fun formatBeerCans(yuan: Double, canPriceYuan: Double): String {
        val cans = beerCans(yuan, canPriceYuan)
        return if (cans >= 10.0) {
            String.format(Locale.US, "%.0f 罐", cans)
        } else {
            String.format(Locale.US, "%.1f 罐", cans)
        }
    }

    fun overdueReceivables(
        transactions: List<TransactionEntity>,
        nowMillis: Long,
        canPriceYuan: Double = 8.0,
    ): OverdueReceivableSummary? {
        val confirmed = transactions.filter { it.status == "CONFIRMED" }
        val settledByParent = confirmed.filter { it.type == "INCOME" && it.settlesId != null }
            .groupBy { it.settlesId!! }
            .mapValues { (_, list) -> list.sumOf { Ledger.cents(it.amount) } }

        var count = 0
        var openCents = 0L
        var maxDays = 0
        confirmed.filter {
            it.type == "EXPENSE" && it.purpose in setOf("SPLIT", "REIMBURSEMENT", "REFUND") &&
                nowMillis - it.timestamp >= SEVEN_DAYS_MILLIS
        }.forEach { tx ->
            val receivable = Ledger.receivable(tx)
            if (receivable <= 0L) return@forEach
            val recovered = settledByParent[tx.id] ?: 0L
            val remaining = (receivable - recovered).coerceAtLeast(0L)
            if (remaining > 0L) {
                count++
                openCents += remaining
                val days = ((nowMillis - tx.timestamp) / (24L * 60L * 60L * 1000L)).toInt()
                if (days > maxDays) maxDays = days
            }
        }
        if (count == 0 || openCents <= 0L) return null
        val yuan = Ledger.yuan(openCents)
        return OverdueReceivableSummary(
            count = count,
            yuan = yuan,
            beerCans = beerCans(yuan, canPriceYuan),
            maxDays = maxDays,
        )
    }

    /**
     * Detects repeated "evening work notification (>=19:30) -> impulse expense within 2 hours"
     * across distinct days. Returns null unless observed on >= 3 separate days.
     */
    fun detectEmotionalSpending(
        notifs: List<NotifLogEntity>,
        transactions: List<TransactionEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): EmotionalSpendingInsight? {
        val eveningWork = notifs.filter { log ->
            val t = Instant.ofEpochMilli(log.timestamp).atZone(zone).toLocalTime()
            val after1930 = t.hour > 19 || (t.hour == 19 && t.minute >= 30) || t.hour < 4
            after1930 && BloodFlavorEngine.isWorkNotification(log)
        }
        if (eveningWork.isEmpty()) return null

        val expenses = transactions.filter {
            it.status == "CONFIRMED" && it.type == "EXPENSE" && it.amount > 0.0 &&
                it.category in impulseCategories
        }
        if (expenses.isEmpty()) return null

        val matchedDays = LinkedHashSet<LocalDate>()
        var matchedSpend = 0.0
        for (tx in expenses) {
            val hit = eveningWork.any { log ->
                tx.timestamp >= log.timestamp && tx.timestamp - log.timestamp <= TWO_HOURS_MILLIS
            }
            if (hit) {
                matchedDays += Instant.ofEpochMilli(tx.timestamp).atZone(zone).toLocalDate()
                matchedSpend += tx.amount
            }
        }
        if (matchedDays.size < 3) return null
        val minNotifTs = notifs.minOf { it.timestamp }
        val maxNotifTs = notifs.maxOf { it.timestamp }
        val windowLabel = if (maxNotifTs - minNotifTs >= 10L * 24L * 60L * 60L * 1000L) "近四周" else "近期"
        val formattedSpend = String.format(Locale.US, "%.0f", matchedSpend)
        return EmotionalSpendingInsight(
            matchedDays = matchedDays.size,
            totalNightSpendYuan = matchedSpend,
            headline = "${windowLabel}有 ${matchedDays.size} 个晚上，刚收到工作消息不到两小时就花了钱（共约 ¥$formattedSpend）——别用啤酒基金替白天消气。",
        )
    }
}

/** Pending suggestion extracted during biweekly settlement to evolve Dual Profile automatically. */
data class ProfileSuggestion(
    val side: String,
    val category: String,
    val content: String,
    val weight: Int = 5,
    val reason: String = "",
) {
    fun toJsonString(): String = JSONObject()
        .put("side", side)
        .put("category", category)
        .put("content", content)
        .put("weight", weight)
        .put("reason", reason)
        .toString()

    companion object {
        fun fromJson(raw: String): ProfileSuggestion? {
            if (raw.isBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val content = obj.optString("content", "").trim()
                if (content.isBlank()) return null
                val side = obj.optString("side", "USER").uppercase(Locale.ROOT)
                    .takeIf { it == "USER" || it == "CHARACTER" } ?: "USER"
                val category = obj.optString("category", "偏好").trim().ifBlank { "偏好" }.take(20)
                val weight = obj.optInt("weight", 5).let { if (it in setOf(0, 5, 10)) it else 5 }
                val reason = obj.optString("reason", "").trim().take(80)
                ProfileSuggestion(side, category, content.take(200), weight, reason)
            }.getOrNull()
        }
    }
}

/** Helpers for Sleep Room ("陪睡屋") Night Barrier and zero-token goodnight lines. */
object SleepRoomHelper {
    private val goodnightLines = listOf(
        "手机扣下吧，剩下的事天亮再算。今晚的屋顶我替你看着。",
        "工作通知我先按住，天亮再放回来。别刷了，闭眼。",
        "白天的时间卖给别人了，至少睡觉这几个小时得归你自己。",
        "睡不着也不用硬逼自己，把屏幕调暗、放空五分钟就行。",
        "明天那些破事不会因为你多熬一小时就自己消失。快睡。",
        "屋顶风有点凉了，我也准备收工。晚安，西泽。",
    )

    fun lineForIndex(index: Int, userAddress: String): String {
        val safeIdx = ((index % goodnightLines.size) + goodnightLines.size) % goodnightLines.size
        return goodnightLines[safeIdx].replace("西泽", userAddress.ifBlank { "西泽" })
    }

    /** Computes duration in milliseconds until the next local wakeHour:wakeMinute (clamped 15m..16h). */
    fun snoozeDurationUntilWake(
        nowMillis: Long,
        wakeHour: Int,
        wakeMinute: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val todayWake = nowZoned.toLocalDate().atTime(wakeHour.coerceIn(4, 13), wakeMinute.coerceIn(0, 59)).atZone(zone)
        val target = if (todayWake.toInstant().toEpochMilli() > nowMillis + 15 * 60_000L) {
            todayWake
        } else {
            todayWake.plusDays(1)
        }
        return (target.toInstant().toEpochMilli() - nowMillis).coerceIn(15 * 60_000L, 16 * 3_600_000L)
    }

    fun shouldSnoozeDuringSleep(packageName: String, title: String, content: String): Boolean {
        if (NightBgmParser.isMusicPackage(packageName)) return false
        val urgent = Regex("""验证码|紧急电话|火警|地震|报警|异常登录|盗刷""")
        if (urgent.containsMatchIn("$title $content")) return false
        return BloodFlavorEngine.isWorkNotification(
            NotifLogEntity(packageName = packageName, appName = "", title = title, content = content, timestamp = 0L),
        )
    }

    fun formatSleepFeedback(durationMinutes: Int, snoozedCount: Int): String {
        val h = durationMinutes / 60
        val m = durationMinutes % 60
        val dur = if (h > 0) "${h}小时${m}分" else "${m}分钟"
        val barrier = if (snoozedCount > 0) "，昨晚替你按住了 $snoozedCount 条工作消息" else ""
        return when {
            durationMinutes < 300 -> "昨晚只睡了 $dur$barrier——别仗着年轻硬熬，今晚早点进陪睡屋。"
            durationMinutes < 420 -> "睡了 $dur$barrier，勉强及格。醒了就去洗把脸。"
            else -> "睡满 $dur$barrier，今天这口血应该会清爽点。"
        }
    }
}

/** Translates API budget & daily auto-call status into "血库 / 贫血" voice. */
object BloodBankVoice {
    fun statusSummary(
        spentYuan: Double,
        budgetYuan: Double,
        todayAutoCalls: Int,
        dailyLimit: Int,
        autoPaused: Boolean,
    ): String = when {
        autoPaused && budgetYuan > 0.0 && spentYuan >= budgetYuan ->
            "血库见底（本月已消耗 ¥${String.format(Locale.US, "%.2f", spentYuan)} / ¥${String.format(Locale.US, "%.2f", budgetYuan)}），已进入贫血保护，后台复盘暂歇。"
        autoPaused && dailyLimit > 0 && todayAutoCalls >= dailyLimit ->
            "今天喝太猛了（后台调用 $todayAutoCalls/$dailyLimit 次），自动复盘歇会儿，手动聊随时在。"
        budgetYuan > 0.0 -> {
            val pct = ((spentYuan / budgetYuan) * 100.0).toInt().coerceIn(0, 999)
            "血库状态：本月已用 $pct% · 今日后台调用 $todayAutoCalls/${if (dailyLimit == 0) "不限" else dailyLimit} 次"
        }
        else -> "血库状态：今日后台调用 $todayAutoCalls/${if (dailyLimit == 0) "不限" else dailyLimit} 次"
    }
}
