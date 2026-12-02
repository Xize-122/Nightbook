package com.nazuna.nightbook.data

import java.util.Locale
import kotlin.math.roundToLong

/**
 * Local-only one-liner / shared-text bill parser for the quick entry dialog.
 * It never needs a network call and never throws for malformed user notes.
 */
object SmartBillParser {
    const val TYPE_EXPENSE = "EXPENSE"
    const val TYPE_INCOME = "INCOME"

    val CATEGORIES = listOf("餐饮", "交通", "购物", "日用", "娱乐", "转账", "其他")

    data class ParsedBill(
        val amount: Double?,
        val type: String,
        val merchant: String,
        val category: String,
        val itemTitle: String = "",
    )

    fun parse(raw: String): ParsedBill {
        val text = raw.replace('\u00A0', ' ').trim()
        if (text.isBlank()) {
            return ParsedBill(null, TYPE_EXPENSE, "", CATEGORY_OTHER)
        }
        val type = detectType(text)
        val scrubbed = scrubForAmounts(text)
        val amount = extractAmount(scrubbed)
        val merchant = extractMerchant(text)
        val category = classify("$merchant\n$text")
        val itemTitle = if (amount == null) "" else extractItemTitle(text, merchant)
        return ParsedBill(amount, type, merchant, category, itemTitle)
    }

    fun classify(source: String): String {
        val text = source.lowercase(Locale.ROOT)
        return when {
            FOOD_HINTS.any { text.contains(it) } -> "餐饮"
            TRANSPORT_HINTS.any { text.contains(it) } -> "交通"
            SHOPPING_HINTS.any { text.contains(it) } -> "购物"
            DAILY_HINTS.any { text.contains(it) } -> "日用"
            ENTERTAINMENT_HINTS.any { text.contains(it) } -> "娱乐"
            TRANSFER_HINTS.any { text.contains(it) } -> "转账"
            else -> CATEGORY_OTHER
        }
    }

    private fun detectType(text: String): String =
        if (INCOME_MARKERS.containsMatchIn(text)) TYPE_INCOME else TYPE_EXPENSE

    private fun extractAmount(text: String): Double? {
        val candidates = buildList {
            AMOUNT_TOKEN.findAll(text).forEach { match ->
                candidateFrom(match, text)?.let(::add)
            }
        }
        return candidates.maxWithOrNull(
            compareBy<AmountCandidate> { it.score }.thenByDescending { it.start },
        )?.amount
    }

    private fun candidateFrom(match: MatchResult, text: String): AmountCandidate? {
        val rawNumber = match.groupValues[2]
        val digits = rawNumber.replace(",", "")
        if (digits.count { it.isDigit() } > 9) return null
        val amount = digits.toDoubleOrNull() ?: return null
        if (!amount.isFinite() || amount <= 0.0 || amount > MAX_AMOUNT) return null

        val start = match.range.first
        val endExclusive = match.range.last + 1
        val prefix = text.substring((start - 16).coerceAtLeast(0), start)
        val suffix = text.substring(endExclusive, (endExclusive + 8).coerceAtMost(text.length))
        val prefixCompact = prefix.replace(WHITESPACE, "")
        val suffixTrimmed = suffix.trimStart()

        if (prefixCompact.endsWith("年") || prefixCompact.endsWith("月") ||
            prefixCompact.endsWith("日") || prefixCompact.endsWith("时") ||
            prefixCompact.endsWith("分")
        ) {
            return null
        }
        if (suffixTrimmed.startsWith("年") || suffixTrimmed.startsWith("月") ||
            suffixTrimmed.startsWith("日") || suffixTrimmed.startsWith("时") ||
            suffixTrimmed.startsWith("分") || suffixTrimmed.startsWith("秒") ||
            suffixTrimmed.startsWith(":") || suffixTrimmed.startsWith("：")
        ) {
            return null
        }

        val lastInterference = INTERFERENCE_HINTS
            .map { prefixCompact.lastIndexOf(it) }
            .maxOrNull() ?: -1
        val lastPaymentCue = PAYMENT_CUES
            .map { prefixCompact.lastIndexOf(it) }
            .maxOrNull() ?: -1
        if (lastInterference >= 0 && lastInterference > lastPaymentCue) return null
        if (prefixCompact.endsWith("减") || prefixCompact.endsWith("抵扣")) return null

        val hasSymbol = match.groupValues[1].isNotBlank()
        val hasUnit = match.groupValues[3].isNotBlank()
        val nearPaymentCue = lastPaymentCue >= 0 &&
            prefixCompact.length - lastPaymentCue <= 10
        val atEnd = suffix.trim().isEmpty()
        val separated = start == 0 || text[start - 1].isWhitespace() ||
            text[start - 1] in SEPARATORS
        if (!hasSymbol && !hasUnit && !nearPaymentCue && !atEnd && !separated) return null
        if (!hasSymbol && !hasUnit && !nearPaymentCue && !atEnd) return null

        var score = 0
        if (hasSymbol) score += 60
        if (hasUnit) score += 35
        if (nearPaymentCue) score += 90
        if (atEnd) score += 8
        if (digits.contains('.')) score += 3
        return AmountCandidate(
            amount = (amount * 100.0).roundToLong() / 100.0,
            score = score,
            start = start,
        )
    }

    private fun extractMerchant(raw: String): String {
        val scrubbed = scrubForAmounts(raw)
        val withoutAmounts = AMOUNT_TOKEN.replace(scrubbed, " ")

        BRACKET_MERCHANT.findAll(withoutAmounts).forEach { match ->
            val candidate = cleanBillText(match.groupValues[1])
            if (candidate != null) return candidate
        }

        MERCHANT_LABELS.forEach { label ->
            val patterned = Regex(
                "(?:${Regex.escape(label)})\\s*[：:]?\\s*([^\\n，。；;,]{1,40})",
            )
            patterned.find(withoutAmounts)?.groupValues?.getOrNull(1)
                ?.let(::cleanBillText)
                ?.let { return it }
        }

        return ""
    }

    private fun extractItemTitle(raw: String, merchant: String): String {
        val text = AMOUNT_TOKEN.replace(scrubForAmounts(raw), " ")
        val explicit = Regex("""(?:物品|商品|用途|付费方向)\s*[:：]\s*([^\n，。；;,]+)""")
            .find(text)?.groupValues?.get(1)?.let(::cleanBillText)
        if (explicit != null) return explicit
        val withoutMerchant = if (merchant.isBlank()) text else {
            var remaining = text.replace(merchant, "")
            MERCHANT_LABELS.forEach { remaining = remaining.replace(it, "") }
            remaining
        }
        val stripped = withoutMerchant
            .replace(REPEATED_WHITESPACE, " ")
            .replace(BRACKETS, " ")
            .replace(BANK_NAMES, " ")
            .replace(STRUCTURAL_WORDS, " ")
            .replace(BANK_BOILERPLATE, " ")
            .replace(LEADING_FILLERS, " ")
            .replace(PUNCTUATION, " ")
            .replace(REPEATED_WHITESPACE, " ")
            .trim()
        return cleanBillText(stripped).orEmpty()
    }

    private fun cleanBillText(source: String): String? {
        var value = source
            .replace(AMOUNT_TOKEN, " ")
            .replace(BRACKETS, " ")
            .replace(STRUCTURAL_WORDS, " ")
            .replace(PUNCTUATION, " ")
            .replace(REPEATED_WHITESPACE, " ")
            .trim()
        if (value.isBlank()) return null
        if (GENERIC_MERCHANTS.any { value.equals(it, ignoreCase = true) }) return null
        if (GENERIC_MERCHANT_PARTS.any { value.contains(it, ignoreCase = true) }) return null
        if (value.all { it.isDigit() || it.isWhitespace() }) return null
        if (value.length > 30) value = value.take(30).trim()
        value = NotificationParser.redactSensitive(value).text.trim()
        return value.ifBlank { null }
    }

    private fun scrubForAmounts(text: String): String {
        var scrubbed = text
        scrubbed = DATE_PATTERN.replace(scrubbed, " ")
        scrubbed = MONTH_DAY_PATTERN.replace(scrubbed, " ")
        scrubbed = TIME_PATTERN.replace(scrubbed, " ")
        scrubbed = CARD_TAIL_PATTERN.replace(scrubbed, " ")
        scrubbed = ACCOUNT_PATTERN.replace(scrubbed, " ")
        scrubbed = PHONE_PATTERN.replace(scrubbed, " ")
        scrubbed = ID_PATTERN.replace(scrubbed, " ")
        return scrubbed
    }

    private data class AmountCandidate(val amount: Double, val score: Int, val start: Int)

    private const val CATEGORY_OTHER = "其他"
    private const val MAX_AMOUNT = 10_000_000.0

    private val WHITESPACE = Regex("\\s+")
    private val REPEATED_WHITESPACE = Regex("\\s+")
    private val SEPARATORS = charArrayOf('，', ',', '。', '.', '；', ';', '：', ':', '—', '-', '、')

    private val INCOME_MARKERS = Regex(
        "(?:收入|进账|收款(?!方|人|码|账户)|退款|报销|工资|奖金|转入|存入|汇入)",
        RegexOption.IGNORE_CASE,
    )

    private val AMOUNT_TOKEN = Regex(
        "(?<![\\d.])([¥￥]\\s*)?(\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)(\\s*(?:元|块))?",
    )
    private val INTERFERENCE_HINTS = listOf("余额", "优惠", "立减", "积分", "抵扣")
    private val PAYMENT_CUES = listOf(
        "实付", "实收", "支付", "付款", "消费", "支出", "收入", "进账", "收款",
        "退款", "报销", "工资", "转入", "到账", "扣款", "花了", "花费", "合计", "金额",
    )

    private val DATE_PATTERN = Regex(
        "(?<!\\d)(?:19|20)\\d{2}\\s*[年./-]\\s*\\d{1,2}\\s*[月./-]\\s*\\d{1,2}\\s*日?",
    )
    private val MONTH_DAY_PATTERN = Regex("(?<!\\d)\\d{1,2}\\s*月\\s*\\d{1,2}\\s*日")
    private val TIME_PATTERN = Regex("(?<!\\d)\\d{1,2}\\s*[:：]\\s*\\d{2}(?:\\s*[:：]\\s*\\d{2})?(?!\\d)")
    private val CARD_TAIL_PATTERN = Regex("(?:尾号|末四位|后四位)\\s*[:：]?\\s*\\d{3,6}")
    private val ACCOUNT_PATTERN = Regex(
        "(?:卡号|账号|账户|订单号|流水号|交易单号|凭证号|单号)\\s*[:：]?\\s*[A-Za-z0-9*Xx-]{4,}",
    )
    private val PHONE_PATTERN = Regex("(?<!\\d)1[3-9]\\d{9}(?!\\d)")
    private val ID_PATTERN = Regex("(?<!\\d)\\d{17}[\\dXx](?!\\d)")

    private val BRACKET_MERCHANT = Regex("[【\\[（(]([^】\\]）)]{1,30})[】\\]）)]")
    private val BRACKETS = Regex("[【\\[（(][^】\\]）)]{0,40}[】\\]）)]")
    private val MERCHANT_LABELS = listOf("收款方", "付款给", "商户名称", "商户", "商家名称", "商家", "交易对方")

    private val STRUCTURAL_WORDS = Regex(
        "(?:已支付|支付成功|付款成功|交易成功|支付完成|账单详情|支付|付款|消费|支出|收入|进账|收款|退款|工资|转入|转出|到账|扣款|花了|花费|用了|刷了|转账)",
    )
    private val BANK_NAMES = Regex(
        "(?:中国工商银行|中国农业银行|中国建设银行|中国邮政储蓄银行|招商银行|交通银行|邮储银行|工商银行|农业银行|建设银行|银行)",
    )
    private val BANK_BOILERPLATE = Regex(
        "(?:您|你的|尾号|银行卡|储蓄卡|信用卡|借记卡|账户|余额|可用|人民币|请|注意|交易提醒|短信|通知)",
    )
    private val LEADING_FILLERS = Regex("(?:刚才|刚刚|今天|昨天|前天|早上|中午|晚上|凌晨|夜里|刚才我)")
    private val PUNCTUATION = Regex("[\\p{Punct}，。；：、【】（）“”‘’]")
    private val GENERIC_MERCHANTS = setOf(
        "速记", "支出", "收入", "付款", "支付", "消费", "微信", "微信支付",
        "支付宝", "支付宝支付", "零钱", "银行卡", "账单",
    )
    private val GENERIC_MERCHANT_PARTS = listOf("支付成功", "付款成功", "交易成功", "账单详情", "收款方：", "商户：")

    private val FOOD_HINTS = listOf(
        "餐饮", "餐厅", "饭店", "饭馆", "火锅", "烧烤", "咖啡", "奶茶", "茶饮", "星巴克",
        "瑞幸", "麦当劳", "肯德基", "汉堡", "披萨", "外卖", "美团", "饿了么", "食堂",
        "早餐", "午餐", "晚餐", "夜宵", "小吃", "酒吧", "烘焙",
    )
    private val TRANSPORT_HINTS = listOf(
        "交通", "打车", "出租车", "网约车", "滴滴", "高德", "地铁", "公交", "加油",
        "中石化", "中石油", "停车", "充电桩", "高铁", "火车", "机票", "航空",
        "共享单车", "哈啰", "青桔", "车费",
    )
    private val SHOPPING_HINTS = listOf(
        "购物", "商城", "商场", "淘宝", "天猫", "京东", "拼多多", "唯品会", "服饰",
        "优衣库", "数码", "苹果", "apple", "电商", "免税", "奥莱", "买了",
    )
    private val DAILY_HINTS = listOf(
        "日用", "超市", "便利店", "药", "医院", "医疗", "水电", "燃气", "电费",
        "话费", "流量", "宽带", "物业", "快递", "家居", "洗护",
    )
    private val ENTERTAINMENT_HINTS = listOf(
        "娱乐", "电影", "影城", "游戏", "视频", "音乐", "会员", "ktv", "网吧",
        "剧本杀", "腾讯视频", "爱奇艺", "优酷", "哔哩哔哩", "steam", "健身", "演出", "门票",
    )
    private val TRANSFER_HINTS = listOf(
        "转账", "红包", "收款", "工资", "报销", "兼职", "转入", "转出", "退款", "奖金", "收入",
    )
}
