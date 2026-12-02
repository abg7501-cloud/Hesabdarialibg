package com.example.hesabdari

import java.text.Normalizer
import java.util.Locale

/** Persian intent parser and in-memory invoice dialogue. It never writes to SQLite. */
class VoiceConversationEngine {
    enum class Kind { SALE, PURCHASE }
    enum class Step { CUSTOMER, PHONE, ITEM, QUANTITY, PRICE, PAYMENT, DUE_DAYS, CONFIRMATION }
    enum class Section { HOME, ITEMS, CONTACTS, SALES, PURCHASES, CASH, CHECKS, INSTALLMENTS, REPORTS, LEDGER }

    data class Draft(
        val kind: Kind,
        var customer: String? = null,
        var phone: String? = null,
        var item: String? = null,
        var quantity: Double? = null,
        var unitPrice: Long? = null,
        var payment: String? = null,
        var dueDays: Int? = null,
        var step: Step = Step.CUSTOMER
    ) {
        fun total(): Long? {
            val q = quantity ?: return null
            val p = unitPrice ?: return null
            if (!q.isFinite() || q <= 0.0 || p < 0L) return null
            return try {
                java.math.BigDecimal.valueOf(q).multiply(java.math.BigDecimal.valueOf(p))
                    .setScale(0, java.math.RoundingMode.DOWN).longValueExact()
            } catch (_: ArithmeticException) { null }
        }
    }

    sealed class Command {
        data class Open(val section: Section) : Command()
        data class StartInvoice(val kind: Kind) : Command()
        data class Answer(val text: String) : Command()
        object StopSpeaking : Command()
        object Confirm : Command()
        object Cancel : Command()
        object Unknown : Command()
    }

    var draft: Draft? = null
        private set

    fun normalize(input: String): String {
        val mapped = buildString(input.length) {
            input.forEach { ch -> append(when (ch) {
                'ي', 'ى' -> 'ی'
                'ك' -> 'ک'
                in '٠'..'٩' -> ('۰'.code + (ch - '٠')).toChar()
                else -> ch
            }) }
        }
        return Normalizer.normalize(mapped, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
            .replace(Regex("\\s+"), " ").trim()
    }

    fun parse(input: String): Command {
        val t = normalize(input)
        if (t.isBlank()) return Command.Unknown
        if (listOf("صبر کن", "بس کن", "ساکت شو", "قطع کن").any { t.contains(it) }) return Command.StopSpeaking
        if (t in listOf("تایید", "تأیید", "بله ثبت کن", "ثبت نهایی")) return Command.Confirm
        if (t in listOf("لغو", "انصراف", "بی خیال")) { draft = null; return Command.Cancel }
        if (t.contains("فاکتور فروش") || t.contains("فروش جدید")) {
            draft = Draft(Kind.SALE); return Command.StartInvoice(Kind.SALE)
        }
        if (t.contains("فاکتور خرید") || t.contains("خرید جدید")) {
            draft = Draft(Kind.PURCHASE); return Command.StartInvoice(Kind.PURCHASE)
        }
        val section = when {
            t.contains("کالا") || t.contains("انبار") -> Section.ITEMS
            t.contains("مشتری") || t.contains("مخاطب") || t.contains("طرف حساب") -> Section.CONTACTS
            t.contains("درآمد") || t.contains("هزینه") || t.contains("دریافت") || t.contains("پرداخت") -> Section.CASH
            t.contains("چک") -> Section.CHECKS
            t.contains("قسط") || t.contains("اقساط") -> Section.INSTALLMENTS
            t.contains("گزارش") -> Section.REPORTS
            t.contains("دفتر حساب") || t.contains("دفتر کل") -> Section.LEDGER
            t.contains("فروش") -> Section.SALES
            t.contains("خرید") -> Section.PURCHASES
            t == "خانه" || t.contains("صفحه اصلی") -> Section.HOME
            else -> null
        }
        return if (section != null) Command.Open(section) else Command.Answer(input.trim())
    }

    /** Collects a draft only; app/database validation and explicit final approval remain mandatory. */
    fun acceptAnswer(raw: String): String {
        val d = draft ?: return "هنوز فاکتوری برای تکمیل شروع نشده است."
        val a = raw.trim()
        if (a.isBlank()) return "لطفاً پاسخ را دوباره بگو."
        when (d.step) {
            Step.CUSTOMER -> { d.customer = a; d.step = Step.PHONE; return "شماره تماس مشتری را بگو؛ یا بگو رد شو." }
            Step.PHONE -> { d.phone = a.takeUnless { normalize(it) in listOf("رد شو", "بدون شماره", "ندارد") }; d.step = Step.ITEM; return "نام کالا را بگو." }
            Step.ITEM -> { d.item = a; d.step = Step.QUANTITY; return "تعداد یا مقدار کالا را بگو." }
            Step.QUANTITY -> {
                val n = parseDecimal(a)
                if (n == null || !n.isFinite() || n <= 0.0 || n > 1.0e12) return "مقدار معتبر نیست؛ دوباره بگو."
                d.quantity = n; d.step = Step.PRICE; return "قیمت هر واحد را به ریال بگو."
            }
            Step.PRICE -> {
                val n = parseNumber(a)
                if (n == null || n < 0L) return "قیمت معتبر نیست؛ دوباره بگو."
                d.unitPrice = n; d.step = Step.PAYMENT; return "پرداخت نقدی است یا اعتباری؟"
            }
            Step.PAYMENT -> {
                val t = normalize(a)
                d.payment = when {
                    t.contains("نقد") || t.contains("کارت") -> "نقدی"
                    t.contains("اعتبار") || t.contains("نسیه") -> "اعتباری"
                    else -> return "لطفاً بگو پرداخت نقدی است یا اعتباری."
                }
                d.step = if (d.payment == "اعتباری") Step.DUE_DAYS else Step.CONFIRMATION
            }
            Step.DUE_DAYS -> {
                val n = parseNumber(a)?.toInt()
                if (n == null || n < 0) return "مهلت پرداخت معتبر نیست."
                d.dueDays = n; d.step = Step.CONFIRMATION
            }
            Step.CONFIRMATION -> return "پیش‌نویس آمادهٔ بررسی است؛ برای ثبت نهایی باید تأیید صریح گرفته شود."
        }
        if (d.step == Step.CONFIRMATION) {
            val total = d.total() ?: return "مبلغ قابل محاسبه نیست؛ اطلاعات را بررسی کن."
            val due = d.dueDays?.let { "، مهلت " + it + " روز" } ?: ""
            return "پیش‌نویس: " + d.customer + "، کالا " + d.item + "، تعداد " + d.quantity +
                "، قیمت واحد " + d.unitPrice + " ریال، جمع " + total + " ریال، پرداخت " + d.payment +
                due + ". برای ثبت نهایی تأیید لازم است."
        }
        return when (d.step) {
            Step.PHONE -> "شماره تماس مشتری را بگو؛ یا بگو رد شو."
            Step.ITEM -> "نام کالا را بگو."
            Step.QUANTITY -> "تعداد یا مقدار کالا را بگو."
            Step.PRICE -> "قیمت هر واحد را به ریال بگو."
            Step.PAYMENT -> "پرداخت نقدی است یا اعتباری؟"
            Step.DUE_DAYS -> "چند روز مهلت پرداخت دارد؟"
            else -> "اطلاعات بعدی را بگو."
        }
    }

    fun clear() { draft = null }

    private fun asciiDigits(value: String): String = normalize(value).map {
        when (it) {
            in '۰'..'۹' -> ('0'.code + (it - '۰')).toChar()
            in '٠'..'٩' -> ('0'.code + (it - '٠')).toChar()
            else -> it
        }
    }.joinToString("")

    private fun parseDecimal(value: String): Double? {
        val digits = asciiDigits(value)
            .replace("٬", "")
            .replace(",", "")
            .replace("٫", ".")
            .replace(" ", "")
        if (!digits.matches(Regex("[0-9]+(?:\\.[0-9]{1,3})?"))) return null
        return digits.toDoubleOrNull()
    }

    private fun parseNumber(value: String): Long? {
        val digits = asciiDigits(value)
            .replace(",", "")
            .replace("٬", "")
            .replace(" ", "")
        return digits.toLongOrNull()
    }
}


/** Shared dialogue state survives navigation between app activities. */
object VoiceAssistantSession {
    val engine: VoiceConversationEngine = VoiceConversationEngine()
}
