package com.nazuna.nightbook.data

import java.util.Locale
import kotlin.math.roundToLong

/**
 * Pure local notification analysis: redaction first, then conservative bill extraction.
 * No text or derived value ever leaves the device from this class.
 */
object NotificationParser {
    const val TYPE_EXPENSE = "EXPENSE"
    const val TYPE_INCOME = "INCOME"

    val CATEGORIES = listOf("餐饮", "交通", "购物", "日用", "娱乐", "其他")

    data class RedactionResult(
        val text: String,
        val hasVerificationCode: Boolean,
    )

    data class PaymentDraft(
        val amount: Double,
        val type: String,
        val merchant: String,
        val category: String,
        val channel: String,
    )

    data class Analysis(
        val redactedContent: String,
        val hasVerificationCode: Boolean,
        val isVerificationOnly: Boolean,
        val payment: PaymentDraft?,
    )

    /**
     * Masks codes, phones, cards and IDs in place. [titleContext] is needed because a common
     * message shape puts only the six digits in the body and "验证码" in the title.
     */
    fun redactSensitive(content: String, titleContext: String = ""): RedactionResult {
        val explicitCode = CODE_AFTER.containsMatchIn(content) || CODE_BEFORE.containsMatchIn(content)
        val titleHasCodeContext = CODE_CONTEXT.containsMatchIn(titleContext)
        val titleImpliesCode = titleHasCodeContext && SHORT_STANDALONE.containsMatchIn(content)
        val bareCode = BARE_CODE.matches(content)
        val hasCode = explicitCode || titleImpliesCode || bareCode

        var redacted = SPACED_BANK_CARD.replace(content, MASK)
        redacted = BANK_CARD.replace(redacted, MASK)
        redacted = ID_NUMBER.replace(redacted, MASK)
        redacted = PHONE.replace(redacted, MASK)
        redacted = CODE_AFTER.replace(redacted) { match ->
            match.groupValues[1] + MASK
        }
        redacted = CODE_BEFORE.replace(redacted, MASK)
        if (titleHasCodeContext || bareCode) {
            redacted = SHORT_STANDALONE.replace(redacted, MASK)
        }
        return RedactionResult(redacted, hasCode)
    }

    /**
     * Conservative payment parser. It needs both a direction cue and a money-bearing amount;
     * failed, pending, refund-failure and reminder notifications are ignored.
     */
    fun parsePayment(
        content: String,
        title: String,
        packageName: String,
        appName: String,
    ): PaymentDraft? {
        val searchable = "$title\n$content"
        if (NON_EVENT.containsMatchIn(searchable)) return null

        val type = when {
            INCOME_MARKERS.containsMatchIn(searchable) -> TYPE_INCOME
            EXPENSE_MARKERS.containsMatchIn(searchable) -> TYPE_EXPENSE
            else -> return null
        }
        val amount = extractAmount(content) ?: extractAmount(title) ?: return null

        val merchant = extractMerchant(content, title, appName)
        val category = if (type == TYPE_INCOME) CATEGORY_OTHER else classify(merchant, searchable)
        val channel = resolveChannel(packageName, appName, searchable)

        return PaymentDraft(
            amount = amount,
            type = type,
            merchant = merchant,
            category = category,
            channel = channel,
        )
    }

    fun analyze(
        content: String,
        title: String,
        packageName: String,
        appName: String,
    ): Analysis {
        val redaction = redactSensitive(content, title)
        val titleRedaction = redactSensitive(title, content)
        val hasCode = redaction.hasVerificationCode || titleRedaction.hasVerificationCode
        val payment = parsePayment(content, title, packageName, appName)
        return Analysis(
            redactedContent = redaction.text,
            hasVerificationCode = hasCode,
            isVerificationOnly = hasCode && payment == null,
            payment = payment,
        )
    }

    fun appDisplayName(packageName: String): String? = APP_NAMES[packageName]

    private fun extractAmount(text: String): Double? {
        val labeled = AMOUNT_LABELED.find(text)?.groupValues?.getOrNull(1)
        val eventCue = AMOUNT_EVENT.find(text)?.let { match ->
            match.groupValues.getOrNull(1)?.takeIf { it.isNotEmpty() }
                ?: match.groupValues.getOrNull(2)?.takeIf { it.isNotEmpty() }
        }
        val raw = labeled
            ?: eventCue
            ?: AMOUNT_CURRENCY.find(text)?.groupValues?.getOrNull(1)
            ?: AMOUNT_YUAN.find(text)?.groupValues?.getOrNull(1)
            ?: return null
        val value = raw.replace(",", "").toDoubleOrNull() ?: return null
        if (!value.isFinite() || value <= 0.0 || value > MAX_AMOUNT) return null
        return (value * 100.0).roundToLong() / 100.0
    }

    private fun extractMerchant(content: String, title: String, appName: String): String {
        val candidates = listOf(
            MERCHANT_LABELED.find(content)?.groupValues?.getOrNull(1),
            PAY_TO.find(content)?.groupValues?.getOrNull(1),
            GAVE_TO.find(content)?.groupValues?.getOrNull(1),
            XIANG_MERCHANT.find(content)?.groupValues?.getOrNull(1),
            AT_MERCHANT.find(content)?.groupValues?.getOrNull(1),
            MERCHANT_LABELED.find(title)?.groupValues?.getOrNull(1),
        )
        for (candidate in candidates) {
            normalizeMerchant(candidate)?.let { return it }
        }
        return normalizeMerchant(title)
            ?: normalizeMerchant(appName)
            ?: "未知商户"
    }

    private fun normalizeMerchant(candidate: String?): String? {
        if (candidate == null) return null
        var value = candidate.trim().trim(*MERCHANT_TRIM_CHARS)
        value = value.replace(Regex("\\s+"), " ")
        value = value.replace(TRAILING_EVENT_WORDS, "").trim(*MERCHANT_TRIM_CHARS)
        if (value.isBlank() || value.matches(NUMERIC_ONLY)) return null
        val safe = redactSensitive(value).text.replace('\n', ' ').trim()
        if (safe.isBlank()) return null
        return safe.take(60)
    }

    private fun resolveChannel(packageName: String, appName: String, searchText: String): String {
        PACKAGE_CHANNELS[packageName]?.let { return it }
        for ((hint, channel) in CHANNEL_HINTS) {
            if (searchText.contains(hint, ignoreCase = true)) return channel
        }
        return appName.trim().ifBlank { packageName }
    }

    private fun classify(merchant: String, fullText: String): String {
        val haystack = "$merchant\n$fullText".lowercase(Locale.ROOT)
        return when {
            FOOD_HINTS.any { haystack.contains(it) } -> CATEGORY_FOOD
            TRANSPORT_HINTS.any { haystack.contains(it) } -> CATEGORY_TRANSPORT
            ENTERTAINMENT_HINTS.any { haystack.contains(it) } -> CATEGORY_ENTERTAINMENT
            SHOPPING_HINTS.any { haystack.contains(it) } -> CATEGORY_SHOPPING
            DAILY_HINTS.any { haystack.contains(it) } -> CATEGORY_DAILY
            else -> CATEGORY_OTHER
        }
    }

    private const val MASK = "[已脱敏]"
    private const val MAX_AMOUNT = 10_000_000_000.0

    private const val CATEGORY_FOOD = "餐饮"
    private const val CATEGORY_TRANSPORT = "交通"
    private const val CATEGORY_SHOPPING = "购物"
    private const val CATEGORY_DAILY = "日用"
    private const val CATEGORY_ENTERTAINMENT = "娱乐"
    private const val CATEGORY_OTHER = "其他"

    private const val CODE_WORDS =
        "(?:验证码|校验码|动态码|动态口令|动态密码|安全码|确认码|短信密码|一次性密码|登录码|otp|verification\\s*code)"

    private val SPACED_BANK_CARD =
        Regex("""(?<!\d)(?:\d{4}[ -]){3}\d{4}(?:[ -]?\d{1,3})?(?!\d)""")
    private val BANK_CARD = Regex("""(?<!\d)\d{16,19}(?!\d)""")
    private val ID_NUMBER = Regex("""(?<![\dA-Za-z])\d{17}[\dXx](?![\dA-Za-z])""")
    private val PHONE = Regex("""(?<!\d)1[3-9]\d{9}(?!\d)""")
    private val SHORT_STANDALONE = Regex("""(?<!\d)\d{4,8}(?!\d)""")
    private val BARE_CODE = Regex("""^\s*[【\[（(]?\s*\d{4,8}\s*[】\]）)]?\s*$""")
    private val CODE_CONTEXT = Regex("(?i)$CODE_WORDS")
    private val CODE_AFTER = Regex(
        "(?i)($CODE_WORDS\\s*(?:是|为|如下)?\\s*[:：=]?\\s*)(?<!\\d)(\\d{4,8})(?!\\d)"
    )
    private val CODE_BEFORE = Regex(
        "(?i)(?<!\\d)(\\d{4,8})(?!\\d)(?=\\s*(?:是|为)?\\s*(?:您的|你的)?\\s*$CODE_WORDS)"
    )

    private val NON_EVENT = Regex(
        "(?:支付失败|付款失败|交易失败|扣款失败|转账失败|转出失败|转入失败|退款失败|未支付|待支付|请支付|去支付|支付未完成|交易关闭|交易已关闭|已取消|已撤销|已撤回|账单待还|待还款|还款提醒|请及时还款|即将到期|还未到账|入账失败)"
    )
    private val INCOME_MARKERS = Regex(
        "(?:收款到账|收款成功|收款金额|新的收款|已收款|收款(?!方|人|码|账|卡)|到账金额|已到账|入账|收入|转入|退款|退回|红包|工资|奖金|存入|汇入|收到.{0,8}(?:款|转账))"
    )
    private val EXPENSE_MARKERS = Regex(
        "(?:消费|扣款|付款成功|付款给|付款|支付成功|已支付|支付凭证|付款凭证|支出|转出|取现|刷卡|缴费|扫码支付|交易成功|转账给|已转账)"
    )

    private val AMOUNT_LABELED = Regex(
        "(?:交易金额|付款金额|支付金额|收款金额|到账金额|消费金额|退款金额|支出金额|收入金额|金额)" +
            "\\s*(?:为|是|[:：])?\\s*(?:人民币|RMB|CNY|¥|￥)?\\s*" +
            "([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT_EVENT = Regex(
        "(?:消费|扣款|付款|支付|收款|到账|退款|转出|转入|还款|取现|收入|支出)" +
            "\\s*(?:为|是|[:：])?\\s*" +
            "(?:(?:人民币|RMB|CNY|¥|￥)\\s*([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)" +
            "|([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)\\s*(?:元|块))",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT_CURRENCY = Regex(
        "(?:¥|￥|人民币|RMB|CNY)\\s*" +
            "([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT_YUAN = Regex(
        "([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)\\s*(?:元|块)"
    )

    private val MERCHANT_LABELED = Regex(
        "(?:商户名称|商户名|商户|商家名称|商家|收款方名称|收款方|收款人|付款方名称|付款方|对方户名|对方名称|交易对方|交易商户)" +
            "\\s*[：:]\\s*([^，。,.；;\\n]{1,60})"
    )
    private val PAY_TO = Regex("(?:付款给|支付给|转账给)\\s*([^，。,.；;\\n]{1,40})")
    private val GAVE_TO = Regex("(?:已支付|支付|付款|转账)[^，,；;\\n]{0,30}?给\\s*([^，。,.；;\\n]{1,40})")
    private val XIANG_MERCHANT = Regex("向\\s*([^，。,.；;\\n]{1,40}?)\\s*(?:付款|支付|转账)")
    private val AT_MERCHANT = Regex("在\\s*([^，。,.；;\\n]{1,40}?)\\s*(?:消费|付款|支付)")
    private val TRAILING_EVENT_WORDS = Regex("(?:消费成功|支付成功|付款成功|交易成功|消费|付款|交易|完成)+\\s*$")
    private val NUMERIC_ONLY = Regex("[\\d\\s.,:：\\-—]+")
    private val MERCHANT_TRIM_CHARS = charArrayOf(
        '“', '”', '"', '\'', '‘', '’', '(', ')', '（', '）', '[', ']', '【', '】',
        '，', ',', '。', '.', '；', ';', '：', ':', '-', '—', '、', ' ',
    )

    private val PACKAGE_CHANNELS = linkedMapOf(
        "com.tencent.mm" to "微信支付",
        "com.eg.android.AlipayGphone" to "支付宝",
        "com.unionpay" to "云闪付",
        "com.unionpay.mobilepay" to "云闪付",
        "com.icbc" to "工商银行",
        "com.chinamworld.main" to "建设银行",
        "com.chinamworld.bocmbci" to "中国银行",
        "com.android.bankabc" to "农业银行",
        "cmb.pb" to "招商银行",
        "com.bankcomm.Bankcomm" to "交通银行",
        "com.yitong.mbank.psbc" to "邮储银行",
    )

    private val APP_NAMES = linkedMapOf(
        "com.tencent.mm" to "微信",
        "com.eg.android.AlipayGphone" to "支付宝",
        "com.unionpay" to "云闪付",
        "com.unionpay.mobilepay" to "云闪付",
        "com.alibaba.android.rimet" to "钉钉",
        "com.ss.android.lark" to "飞书",
        "com.android.mms" to "信息",
        "com.android.messaging" to "信息",
        "com.google.android.apps.messaging" to "信息",
        "com.samsung.android.messaging" to "信息",
        "com.icbc" to "工商银行",
        "com.chinamworld.main" to "建设银行",
        "com.chinamworld.bocmbci" to "中国银行",
        "com.android.bankabc" to "农业银行",
        "cmb.pb" to "招商银行",
        "com.bankcomm.Bankcomm" to "交通银行",
        "com.yitong.mbank.psbc" to "邮储银行",
    )

    private val CHANNEL_HINTS = listOf(
        "微信支付" to "微信支付",
        "微信" to "微信支付",
        "支付宝" to "支付宝",
        "云闪付" to "云闪付",
        "银联" to "云闪付",
        "中国工商银行" to "工商银行",
        "工商银行" to "工商银行",
        "工行" to "工商银行",
        "中国农业银行" to "农业银行",
        "农业银行" to "农业银行",
        "农行" to "农业银行",
        "中国建设银行" to "建设银行",
        "建设银行" to "建设银行",
        "建行" to "建设银行",
        "中国银行" to "中国银行",
        "招商银行" to "招商银行",
        "招行" to "招商银行",
        "交通银行" to "交通银行",
        "交行" to "交通银行",
        "中国邮政储蓄银行" to "邮储银行",
        "邮储银行" to "邮储银行",
        "邮政储蓄" to "邮储银行",
    )

    private val FOOD_HINTS = listOf(
        "餐饮", "餐厅", "饭店", "饭馆", "火锅", "烧烤", "咖啡", "奶茶", "茶饮", "星巴克", "瑞幸",
        "麦当劳", "肯德基", "汉堡", "披萨", "外卖", "美团", "饿了么", "食堂", "早餐", "午餐",
        "晚餐", "夜宵", "面馆", "小吃", "酒吧", "烘焙",
    )
    private val TRANSPORT_HINTS = listOf(
        "交通", "出行", "打车", "滴滴", "高德", "地铁", "公交", "加油", "中石化", "中石油",
        "停车", "充电桩", "高铁", "火车", "机票", "航空", "共享单车", "哈啰", "青桔", "车费",
        "出租车", "网约车",
    )
    private val SHOPPING_HINTS = listOf(
        "购物", "商城", "商场", "淘宝", "天猫", "京东", "拼多多", "唯品会", "服饰", "优衣库",
        "数码", "苹果", "apple", "电商", "免税", "奥莱",
    )
    private val DAILY_HINTS = listOf(
        "日用", "超市", "便利店", "药", "医院", "医疗", "水电", "燃气", "电费", "话费", "流量",
        "宽带", "物业", "快递", "家居", "洗护", "生活缴费", "美团优选",
    )
    private val ENTERTAINMENT_HINTS = listOf(
        "娱乐", "电影", "影城", "游戏", "视频", "音乐", "会员", "ktv", "网吧", "剧本杀",
        "腾讯视频", "爱奇艺", "优酷", "哔哩哔哩", "steam", "健身", "演出", "门票",
    )
}
