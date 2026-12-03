package com.example.hesabdari

import java.text.Normalizer
import java.util.Locale

/** Persian intent parser and in-memory invoice dialogue. It never writes to SQLite. */
class VoiceConversationEngine {
    enum class Kind { SALE, PURCHASE }
    enum class Step { CUSTOMER, PHONE, ITEM, QUANTITY, PRICE, PAYMENT, DUE_DAYS, CONFIRMATION }
    enum class ItemStep { NAME, CODE, BUY_PRICE, SELL_PRICE, STOCK, UNIT, CONFIRMATION }
    enum class ContactStep { NAME, PHONE, ADDRESS, KIND, CONFIRMATION }
    enum class CheckStep { KIND, PARTY, NUMBER, AMOUNT, DUE, CONFIRMATION }
    data class CheckDraft(var kind:String?=null, var party:String?=null, var number:String?=null, var amount:Long?=null, var due:String?=null, var step:CheckStep=CheckStep.KIND)
    data class ContactDraft(var name: String? = null, var phone: String? = null, var address: String? = null, var kind: String? = null, var step: ContactStep = ContactStep.NAME)
    enum class BankAction { ACCOUNT, DEPOSIT, WITHDRAW, TRANSFER }
    enum class BankStep { BANK_NAME, ACCOUNT_TITLE, ACCOUNT_NUMBER, OPENING_BALANCE, ACCOUNT, SOURCE_ACCOUNT, DESTINATION_ACCOUNT, AMOUNT, DESCRIPTION, CONFIRMATION }
    data class BankDraft(
        val action: BankAction,
        var bankName: String? = null,
        var accountTitle: String? = null,
        var accountNumber: String? = null,
        var openingBalance: Long? = null,
        var sourceAccount: String? = null,
        var destinationAccount: String? = null,
        var amount: Long? = null,
        var description: String? = null,
        var step: BankStep = when (action) {
            BankAction.ACCOUNT -> BankStep.BANK_NAME
            BankAction.DEPOSIT, BankAction.WITHDRAW -> BankStep.ACCOUNT
            BankAction.TRANSFER -> BankStep.SOURCE_ACCOUNT
        }
    )
    data class ItemDraft(var name:String?=null, var code:String?=null, var buyPrice:Long?=null, var sellPrice:Long?=null, var stock:Double?=null, var unit:String?=null, var step:ItemStep=ItemStep.NAME)
    enum class Section { HOME, ITEMS, CONTACTS, SALES, PURCHASES, CASH, CHECKS, INSTALLMENTS, BANKS, REPORTS, LEDGER, TRIAL_BALANCE, ACCOUNTS, JOURNAL_ENTRIES }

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
        object StartItemRegistration : Command()
        object StartContactRegistration : Command()
        object StartCheckRegistration : Command()
        data class Answer(val text: String) : Command()
        data class Navigate(val step: Step) : Command()
        data class NavigateItem(val step: ItemStep) : Command()
        data class StartBankAction(val action: BankAction) : Command()
        data class NavigateBank(val step: BankStep) : Command()
        object Next : Command()
        object Previous : Command()
        object StopSpeaking : Command()
        object Confirm : Command()
        object Cancel : Command()
        object Unknown : Command()
    }

    var draft: Draft? = null
        private set
    var itemDraft: ItemDraft? = null
        private set
    var bankDraft: BankDraft? = null
        private set
    var contactDraft: ContactDraft? = null
        private set
    var checkDraft: CheckDraft? = null
        private set

    fun cancelActiveWorkflow() { draft = null; itemDraft = null; bankDraft = null; contactDraft = null; checkDraft = null }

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
        if (bankDraft == null && itemDraft == null && draft == null && contactDraft == null && checkDraft == null && (t.contains("ثبت چک") || t.contains("چک جدید") || t.contains("چک دریافتی") || t.contains("چک پرداختی"))) { checkDraft = CheckDraft(); return Command.StartCheckRegistration }
        if (bankDraft == null && itemDraft == null && draft == null && contactDraft == null && checkDraft == null && (t.contains("افزودن مخاطب") || t.contains("ثبت مخاطب") || t.contains("مخاطب جدید"))) { contactDraft = ContactDraft(); return Command.StartContactRegistration }
        if (bankDraft == null && itemDraft == null && draft == null && contactDraft == null && checkDraft == null && (t.contains("ثبت حساب بانکی") || t.contains("افزودن حساب بانکی") || t.contains("حساب جدید بانکی"))) { bankDraft = BankDraft(BankAction.ACCOUNT); draft = null; itemDraft = null; return Command.StartBankAction(BankAction.ACCOUNT) }
        if (bankDraft == null && itemDraft == null && draft == null && contactDraft == null && checkDraft == null && (t.contains("واریز بانکی") || t.contains("ثبت واریز"))) { bankDraft = BankDraft(BankAction.DEPOSIT); draft = null; itemDraft = null; return Command.StartBankAction(BankAction.DEPOSIT) }
        if (bankDraft == null && itemDraft == null && draft == null && contactDraft == null && checkDraft == null && (t.contains("برداشت بانکی") || t.contains("ثبت برداشت"))) { bankDraft = BankDraft(BankAction.WITHDRAW); draft = null; itemDraft = null; return Command.StartBankAction(BankAction.WITHDRAW) }
        if (bankDraft == null && itemDraft == null && draft == null && contactDraft == null && checkDraft == null && (t.contains("انتقال وجه") || t.contains("انتقال بانکی"))) { bankDraft = BankDraft(BankAction.TRANSFER); draft = null; itemDraft = null; return Command.StartBankAction(BankAction.TRANSFER) }
        if (bankDraft == null && itemDraft == null && draft == null && contactDraft == null && checkDraft == null && (t.contains("ثبت کالا") || t.contains("افزودن کالا") || t.contains("کالای جدید"))) { itemDraft = ItemDraft(); draft = null; return Command.StartItemRegistration }
        // Explicit cancellation and dashboard phrases take priority over field-answer routing.
        if (listOf(
                "لغو", "لغو کن", "انصراف", "انصراف بده", "بی خیال", "لغو ثبت",
                "متوقف شو و برگرد", "پایان ثبت",
                "برگرد خانه", "برو خانه", "صفحه اصلی", "صفحهٔ اصلی",
                "بازگشت به صفحه اصلی", "برگرد صفحه اول", "برو صفحه اصلی"
            ).any { t == it || t.contains(it) }) {
            cancelActiveWorkflow()
            return Command.Cancel
        }
        if (listOf("متوقف شو", "متوقف کن").any { t == it || t.contains(it) }) {
            if (draft != null || itemDraft != null || bankDraft != null || contactDraft != null || checkDraft != null) {
                cancelActiveWorkflow()
                return Command.Cancel
            }
            return Command.StopSpeaking
        }
        if (listOf("صبر کن", "بس کن", "ساکت شو", "قطع کن").any { t.contains(it) }) return Command.StopSpeaking
        if (t in listOf("تایید", "تأیید", "بله ثبت کن", "ثبت نهایی")) return Command.Confirm
        if (bankDraft != null) {
            if (t in listOf("بعدی", "برو بعدی", "مرحله بعد", "فیلد بعدی", "بعد")) return Command.Next
            if (t in listOf("قبلی", "برو قبلی", "مرحله قبل", "فیلد قبلی", "برگرد")) return Command.Previous
            if (t.startsWith("برو ") || t.startsWith("برو به ")) {
                val target = t.removePrefix("برو به ").removePrefix("برو ").trim()
                val step = when {
                    target.contains("مقصد") -> BankStep.DESTINATION_ACCOUNT
                    target.contains("مبدأ") || target.contains("مبدا") -> BankStep.SOURCE_ACCOUNT
                    target.contains("بانک") -> BankStep.BANK_NAME
                    target.contains("عنوان") || target.contains("حساب") -> when (bankDraft?.action) { BankAction.ACCOUNT -> BankStep.ACCOUNT_TITLE; BankAction.TRANSFER -> BankStep.SOURCE_ACCOUNT; else -> BankStep.ACCOUNT }
                    target.contains("شماره") -> BankStep.ACCOUNT_NUMBER
                    target.contains("موجودی") -> BankStep.OPENING_BALANCE
                    target.contains("مبلغ") || target.contains("قیمت") -> BankStep.AMOUNT
                    target.contains("شرح") -> BankStep.DESCRIPTION
                    target.contains("تأیید") || target.contains("تایید") || target.contains("ثبت") -> BankStep.CONFIRMATION
                    else -> null
                }
                if (step != null) return Command.NavigateBank(step)
            }
        }
        if (itemDraft != null) {
            if (t in listOf("بعدی", "برو بعدی", "مرحله بعد", "فیلد بعدی", "بعد")) return Command.Answer("__ITEM_NEXT__")
            if (t in listOf("قبلی", "برو قبلی", "مرحله قبل", "فیلد قبلی", "برگرد")) return Command.Answer("__ITEM_PREVIOUS__")
            if (t.startsWith("برو ") || t.startsWith("برو به ") || t.startsWith("اصلاح ") || t.startsWith("اصلاح فیلد ")) {
                val target=t.removePrefix("اصلاح فیلد ").removePrefix("اصلاح ").removePrefix("برو به ").removePrefix("برو ").trim()
                val step=when {
                    target.contains("نام") || target.contains("کالا") -> ItemStep.NAME
                    target.contains("کد") -> ItemStep.CODE
                    target.contains("خرید") -> ItemStep.BUY_PRICE
                    target.contains("فروش") || target.contains("قیمت") || target.contains("مبلغ") -> ItemStep.SELL_PRICE
                    target.contains("موجودی") || target.contains("انبار") -> ItemStep.STOCK
                    target.contains("واحد") -> ItemStep.UNIT
                    target.contains("تأیید") || target.contains("تایید") || target.contains("ثبت") -> ItemStep.CONFIRMATION
                    else -> null
                }
                if(step!=null) return Command.NavigateItem(step)
            }
            if (t in listOf("تایید", "تأیید", "بله ثبت کن", "ثبت نهایی")) return Command.Confirm
        }
        if (draft != null) {
            if (t in listOf("بعدی", "برو بعدی", "مرحله بعد", "فیلد بعدی", "بعد")) return Command.Next
            if (t in listOf("قبلی", "برو قبلی", "مرحله قبل", "فیلد قبلی", "برگرد")) return Command.Previous
            if (t.startsWith("برو ") || t.startsWith("برو به ")) {
                val target = t.removePrefix("برو به ").removePrefix("برو ").trim()
                val step = when {
                    target.contains("مشتری") || target.contains("خریدار") || target.contains("فروشنده") -> Step.CUSTOMER
                    target.contains("تلفن") || target.contains("شماره") -> Step.PHONE
                    target.contains("کالا") || target.contains("محصول") || target.contains("نام") -> Step.ITEM
                    target.contains("تعداد") || target.contains("مقدار") -> Step.QUANTITY
                    target.contains("قیمت") || target.contains("مبلغ") || target.contains("نرخ") -> Step.PRICE
                    target.contains("پرداخت") || target.contains("نقد") || target.contains("اعتبار") -> Step.PAYMENT
                    target.contains("مهلت") || target.contains("روز") -> Step.DUE_DAYS
                    target.contains("تأیید") || target.contains("تایید") || target.contains("ثبت") -> Step.CONFIRMATION
                    else -> null
                }
                if (step != null) return Command.Navigate(step)
            }
        }
        // During an active dialogue, ordinary speech is an answer for the current field.
        // Explicit navigation/cancel/confirm commands have already been handled above.
        // Do not reject valid field values as unknown commands.
        if (bankDraft != null || itemDraft != null || draft != null || contactDraft != null || checkDraft != null) return Command.Answer(input.trim())

        if (t.contains("فاکتور فروش") || t.contains("فروش جدید")) {
            draft = Draft(Kind.SALE); return Command.StartInvoice(Kind.SALE)
        }
        if (t.contains("فاکتور خرید") || t.contains("خرید جدید")) {
            draft = Draft(Kind.PURCHASE); return Command.StartInvoice(Kind.PURCHASE)
        }
        val section = when {
            t.contains("حساب بانکی") || t.contains("بانک‌ها") || t.contains("بانک ها") || t.contains("بانک") || t.contains("انتقال وجه") || t.contains("واریز بانکی") || t.contains("برداشت بانکی") -> Section.BANKS
            t.contains("کالا") || t.contains("انبار") -> Section.ITEMS
            t.contains("مشتری") || t.contains("مخاطب") || t.contains("طرف حساب") -> Section.CONTACTS
            t.contains("درآمد") || t.contains("هزینه") || t.contains("دریافت") || t.contains("پرداخت") -> Section.CASH
            t.contains("چک") -> Section.CHECKS
            t.contains("قسط") || t.contains("اقساط") -> Section.INSTALLMENTS
            t.contains("گزارش") -> Section.REPORTS
            t.contains("تراز آزمایشی") || t == "تراز" -> Section.TRIAL_BALANCE
            t.contains("سرفصل") || t.contains("فهرست حساب") || t.contains("حساب‌ها") -> Section.ACCOUNTS
            t.contains("اسناد حسابداری") || t.contains("دفتر روزنامه") -> Section.JOURNAL_ENTRIES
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

    fun acceptCheckAnswer(raw: String): String {
        val d = checkDraft ?: return "فرم ثبت چک فعالی وجود ندارد."
        val a = raw.trim()
        if (a.isBlank()) return promptForCheck(d.step)
        when (d.step) {
            CheckStep.KIND -> {
                val t = normalize(a)
                d.kind = when { t.contains("دریافت") -> "دریافتی"; t.contains("پرداخت") -> "پرداختی"; else -> return "نوع چک را دریافتی یا پرداختی بگو." }
                d.step = CheckStep.PARTY
            }
            CheckStep.PARTY -> { d.party = a; d.step = CheckStep.NUMBER }
            CheckStep.NUMBER -> { d.number = a.takeUnless { normalize(it) in listOf("رد شو", "بدون شماره", "ندارد") }; d.step = CheckStep.AMOUNT }
            CheckStep.AMOUNT -> { val n = parseNumber(a); if (n == null || n <= 0L) return "مبلغ چک معتبر نیست؛ مبلغ را به ریال بگو."; d.amount = n; d.step = CheckStep.DUE }
            CheckStep.DUE -> { d.due = a; d.step = CheckStep.CONFIRMATION }
            CheckStep.CONFIRMATION -> return "پیش‌نویس چک آماده است؛ برای ثبت نهایی بگو تأیید."
        }
        return if (d.step == CheckStep.CONFIRMATION) "پیش‌نویس چک ${d.kind}، طرف حساب ${d.party}، شماره ${d.number ?: "ثبت نشده"}، مبلغ ${d.amount} ریال، سررسید ${d.due}. برای ثبت بگو تأیید." else promptForCheck(d.step)
    }

    private fun promptForCheck(step: CheckStep): String = when (step) {
        CheckStep.KIND -> "چک دریافتی است یا پرداختی؟"
        CheckStep.PARTY -> "نام طرف حساب را بگو."
        CheckStep.NUMBER -> "شماره چک را بگو؛ یا بگو رد شو."
        CheckStep.AMOUNT -> "مبلغ چک را به ریال بگو."
        CheckStep.DUE -> "تاریخ سررسید چک را بگو."
        CheckStep.CONFIRMATION -> "اطلاعات چک آماده است؛ برای ثبت نهایی بگو تأیید."
    }

    fun acceptContactAnswer(raw: String): String {
        val d = contactDraft ?: return "فرم مخاطب فعالی وجود ندارد."
        val a = raw.trim()
        if (a.isBlank()) return promptForContact(d.step)
        when (d.step) {
            ContactStep.NAME -> { d.name = a; d.step = ContactStep.PHONE }
            ContactStep.PHONE -> { d.phone = a.takeUnless { normalize(it) in listOf("رد شو", "بدون شماره", "ندارد") }; d.step = ContactStep.ADDRESS }
            ContactStep.ADDRESS -> { d.address = a.takeUnless { normalize(it) in listOf("رد شو", "بدون نشانی", "ندارد") }; d.step = ContactStep.KIND }
            ContactStep.KIND -> {
                val kind = normalize(a)
                d.kind = when {
                    kind.contains("هر دو") || kind.contains("مشتری و فروشنده") -> "هر دو"
                    kind.contains("مشتری") -> "مشتری"
                    kind.contains("فروشنده") -> "فروشنده"
                    else -> return "نوع مخاطب را مشتری، فروشنده یا هر دو بگو."
                }
                d.step = ContactStep.CONFIRMATION
            }
            ContactStep.CONFIRMATION -> return "برای ثبت مخاطب، تأیید نهایی را بگو."
        }
        return if (d.step == ContactStep.CONFIRMATION)
            "پیش‌نویس مخاطب: ${d.name}، تلفن ${d.phone ?: "ثبت نشده"}، نشانی ${d.address ?: "ثبت نشده"}، نوع ${d.kind}. برای ثبت بگو تأیید."
        else promptForContact(d.step)
    }

    private fun promptForContact(step: ContactStep): String = when (step) {
        ContactStep.NAME -> "نام شخص یا شرکت را بگو."
        ContactStep.PHONE -> "شماره تماس را بگو؛ یا بگو رد شو."
        ContactStep.ADDRESS -> "نشانی را بگو؛ یا بگو رد شو."
        ContactStep.KIND -> "نوع مخاطب را مشتری، فروشنده یا هر دو بگو."
        ContactStep.CONFIRMATION -> "اطلاعات مخاطب آماده است؛ برای ثبت نهایی بگو تأیید."
    }

    fun acceptBankAnswer(raw: String): String {
        val d = bankDraft ?: return "گفت‌وگوی بانکی فعالی وجود ندارد."
        val a = raw.trim()
        if (a.isBlank()) return promptForBank(d.step)
        when (d.step) {
            BankStep.BANK_NAME -> { d.bankName = a; d.step = BankStep.ACCOUNT_TITLE }
            BankStep.ACCOUNT_TITLE -> { d.accountTitle = a; d.step = BankStep.ACCOUNT_NUMBER }
            BankStep.ACCOUNT_NUMBER -> {
                d.accountNumber = a.takeUnless { normalize(it) in listOf("رد شو", "بدون شماره", "ندارد") }
                d.step = BankStep.OPENING_BALANCE
            }
            BankStep.OPENING_BALANCE -> {
                val n = parseNumber(a)
                if (n == null || n < 0L) return "موجودی افتتاحیه معتبر نیست؛ مبلغ را به ریال بگو."
                d.openingBalance = n; d.step = BankStep.CONFIRMATION
            }
            BankStep.ACCOUNT -> { d.accountTitle = a; d.step = BankStep.AMOUNT }
            BankStep.SOURCE_ACCOUNT -> { d.sourceAccount = a; d.step = BankStep.DESTINATION_ACCOUNT }
            BankStep.DESTINATION_ACCOUNT -> { d.destinationAccount = a; d.step = BankStep.AMOUNT }
            BankStep.AMOUNT -> {
                val n = parseNumber(a)
                if (n == null || n <= 0L) return "مبلغ باید عددی مثبت و به ریال باشد."
                d.amount = n
                d.step = if (d.action == BankAction.DEPOSIT || d.action == BankAction.WITHDRAW || d.action == BankAction.TRANSFER) BankStep.DESCRIPTION else BankStep.CONFIRMATION
            }
            BankStep.DESCRIPTION -> {
                d.description = a.takeUnless { normalize(it) in listOf("رد شو", "بدون شرح") } ?: "تراکنش بانکی"
                d.step = BankStep.CONFIRMATION
            }
            BankStep.CONFIRMATION -> return "پیش‌نویس بانکی آماده است؛ برای ثبت نهایی بگو تأیید."
        }
        return if (d.step == BankStep.CONFIRMATION) bankPreview(d) else promptForBank(d.step)
    }

    fun navigateBank(step: BankStep): String {
        val d = bankDraft ?: return "گفت‌وگوی بانکی فعالی وجود ندارد."
        d.step = step
        return promptForBank(step)
    }

    fun moveBank(delta: Int): String {
        val d = bankDraft ?: return "گفت‌وگوی بانکی فعالی وجود ندارد."
        val order = when (d.action) {
            BankAction.ACCOUNT -> listOf(BankStep.BANK_NAME, BankStep.ACCOUNT_TITLE, BankStep.ACCOUNT_NUMBER, BankStep.OPENING_BALANCE, BankStep.CONFIRMATION)
            BankAction.DEPOSIT, BankAction.WITHDRAW -> listOf(BankStep.ACCOUNT, BankStep.AMOUNT, BankStep.DESCRIPTION, BankStep.CONFIRMATION)
            BankAction.TRANSFER -> listOf(BankStep.SOURCE_ACCOUNT, BankStep.DESTINATION_ACCOUNT, BankStep.AMOUNT, BankStep.DESCRIPTION, BankStep.CONFIRMATION)
        }
        val index = order.indexOf(d.step).coerceAtLeast(0)
        d.step = order[(index + delta).coerceIn(0, order.lastIndex)]
        return promptForBank(d.step)
    }

    fun bankPreview(d: BankDraft): String = when (d.action) {
        BankAction.ACCOUNT -> "پیش‌نویس حساب بانکی: بانک ${d.bankName}، عنوان ${d.accountTitle}، شماره ${d.accountNumber ?: "ندارد"}، موجودی افتتاحیه ${d.openingBalance} ریال. برای ثبت بگو تأیید."
        BankAction.DEPOSIT -> "پیش‌نویس واریز: حساب ${d.accountTitle}، مبلغ ${d.amount} ریال، شرح ${d.description}. برای ثبت بگو تأیید."
        BankAction.WITHDRAW -> "پیش‌نویس برداشت: حساب ${d.accountTitle}، مبلغ ${d.amount} ریال، شرح ${d.description}. برای ثبت بگو تأیید."
        BankAction.TRANSFER -> "پیش‌نویس انتقال: از ${d.sourceAccount} به ${d.destinationAccount}، مبلغ ${d.amount} ریال، شرح ${d.description}. برای ثبت بگو تأیید."
    }

    private fun promptForBank(step: BankStep): String = when (step) {
        BankStep.BANK_NAME -> "نام بانک را بگو."
        BankStep.ACCOUNT_TITLE -> "یک عنوان برای حساب بگو؛ مثلاً حساب جاری."
        BankStep.ACCOUNT_NUMBER -> "شماره حساب را بگو؛ یا بگو رد شو."
        BankStep.OPENING_BALANCE -> "موجودی افتتاحیه را به ریال و به عدد بگو."
        BankStep.ACCOUNT -> "عنوان حساب بانکی را بگو."
        BankStep.SOURCE_ACCOUNT -> "عنوان حساب مبدأ را بگو."
        BankStep.DESTINATION_ACCOUNT -> "عنوان حساب مقصد را بگو."
        BankStep.AMOUNT -> "مبلغ را به ریال و به عدد بگو."
        BankStep.DESCRIPTION -> "شرح تراکنش را بگو؛ یا بگو رد شو."
        BankStep.CONFIRMATION -> "اطلاعات آماده است؛ برای ثبت نهایی بگو تأیید."
    }

    fun acceptItemAnswer(raw:String):String {
        val d=itemDraft ?: return "فرم ثبت کالا فعال نیست."
        val a=raw.trim()
        if(a.isBlank()) return promptForItem(d.step)
        when(d.step) {
            ItemStep.NAME -> { d.name=a; d.step=ItemStep.CODE }
            ItemStep.CODE -> { d.code=a.takeUnless { normalize(it) in listOf("رد شو","بدون کد","ندارد") }; d.step=ItemStep.BUY_PRICE }
            ItemStep.BUY_PRICE -> { val n=parseNumber(a); if(n==null||n<0) return "قیمت خرید معتبر نیست؛ دوباره بگو."; d.buyPrice=n; d.step=ItemStep.SELL_PRICE }
            ItemStep.SELL_PRICE -> { val n=parseNumber(a); if(n==null||n<0) return "قیمت فروش معتبر نیست؛ دوباره بگو."; d.sellPrice=n; d.step=ItemStep.STOCK }
            ItemStep.STOCK -> { val n=parseDecimal(a) ?: parseNumber(a)?.toDouble(); if(n==null||!n.isFinite()||n<0) return "موجودی معتبر نیست؛ دوباره بگو."; d.stock=n; d.step=ItemStep.UNIT }
            ItemStep.UNIT -> {
                val unit = normalize(a)
                d.unit = if (unit in listOf("رد شو", "ردش کن", "پیش فرض", "پیش‌فرض", "ندارد", "عدد", "واحد")) "عدد" else a.trim()
                d.step = ItemStep.CONFIRMATION
            }
            ItemStep.CONFIRMATION -> return "برای ثبت کالا، تأیید نهایی را بگو."
        }
        return if(d.step==ItemStep.CONFIRMATION) "پیش‌نویس کالا: ${d.name}، کد ${d.code ?: "ندارد"}، خرید ${d.buyPrice} ریال، فروش ${d.sellPrice} ریال، موجودی ${d.stock} ${d.unit}. برای ثبت بگو تأیید."
            else promptForItem(d.step)
    }
    fun navigateItem(step:ItemStep):String {
        val d=itemDraft ?: return "فرم ثبت کالا فعال نیست."
        d.step=step
        return promptForItem(step)
    }
    fun moveItem(delta:Int):String {
        val d=itemDraft ?: return "فرم ثبت کالا فعال نیست."
        val steps=ItemStep.values().toList(); val i=steps.indexOf(d.step).coerceAtLeast(0)
        d.step=steps[(i+delta).coerceIn(0,steps.lastIndex)]
        return promptForItem(d.step)
    }
    private fun promptForItem(step:ItemStep):String=when(step) {
        ItemStep.NAME -> "نام کالا را بگو."
        ItemStep.CODE -> "کد کالا را بگو؛ یا بگو رد شو."
        ItemStep.BUY_PRICE -> "قیمت خرید را به ریال بگو."
        ItemStep.SELL_PRICE -> "قیمت فروش را به ریال بگو."
        ItemStep.STOCK -> "موجودی اولیه را بگو؛ مثلاً ۲۵۰ یا دویست و پنجاه. اگر موجودی صفر است بگو صفر."
        ItemStep.UNIT -> "واحد کالا را بگو؛ مثلاً عدد، کیلو یا بسته. اگر واحد همان عدد است بگو رد شو."
        ItemStep.CONFIRMATION -> "اطلاعات کالا آماده است؛ برای ثبت نهایی بگو تأیید."
    }
    fun clear() { draft = null; itemDraft = null; bankDraft = null; contactDraft = null; checkDraft = null }

    fun navigate(step: Step): String {
        val d = draft ?: return "فرم گفت‌وگویی فعالی وجود ندارد."
        if (step == Step.DUE_DAYS && d.payment != "اعتباری") return "برای پرداخت نقدی، مهلت لازم نیست."
        d.step = step
        return promptFor(step)
    }

    fun move(delta: Int): String {
        val d = draft ?: return "فرم گفت‌وگویی فعالی وجود ندارد."
        val order = if (d.payment == "اعتباری") Step.values().toList() else Step.values().toList() - Step.DUE_DAYS
        val index = order.indexOf(d.step).coerceAtLeast(0)
        val next = (index + delta).coerceIn(0, order.lastIndex)
        d.step = order[next]
        return promptFor(d.step)
    }

    private fun promptFor(step: Step): String = when (step) {
        Step.CUSTOMER -> "نام مشتری یا فروشنده را بگو."
        Step.PHONE -> "شماره تماس را بگو؛ یا بگو رد شو."
        Step.ITEM -> "نام کالا را بگو."
        Step.QUANTITY -> "تعداد یا مقدار کالا را بگو."
        Step.PRICE -> "قیمت هر واحد را به ریال بگو."
        Step.PAYMENT -> "پرداخت نقدی است یا اعتباری؟"
        Step.DUE_DAYS -> "چند روز مهلت پرداخت دارد؟"
        Step.CONFIRMATION -> "اطلاعات آمادهٔ بررسی است؛ برای ثبت نهایی تأیید لازم است."
    }

    private fun asciiDigits(value: String): String = normalize(value).map {
        when (it) {
            in '۰'..'۹' -> ('0'.code + (it - '۰')).toChar()
            in '٠'..'٩' -> ('0'.code + (it - '٠')).toChar()
            else -> it
        }
    }.joinToString("")

    internal fun parseDecimal(value: String): Double? {
        val cleaned = value.trim()
            .replace(Regex("[\\u200c\\u200d\\u200e\\u200f]"), " ")
            .replace(Regex("\\s*(عدد|تا|کیلوگرم|کیلو|گرم|متر|بسته|کارتن|دستگاه|لیتر|تن|شاخه|جعبه|رول)$"), "")
            .trim()
        val digits = asciiDigits(cleaned)
            .replace("٬", "")
            .replace("،", "")
            .replace(",", "")
            .replace("٫", ".")
            .replace(" ", "")
        if (digits.matches(Regex("[0-9]+(?:\\.[0-9]{1,3})?"))) return digits.toDoubleOrNull()
        return parseNumber(cleaned)?.toDouble()
    }

    private fun parsePersianNumberWords(value: String): Long? {
        val units = mapOf("صفر" to 0L, "یک" to 1L, "یه" to 1L, "دو" to 2L, "سه" to 3L, "چهار" to 4L, "پنج" to 5L, "شش" to 6L, "شیش" to 6L, "هفت" to 7L, "هشت" to 8L, "نه" to 9L)
        val teens = mapOf("ده" to 10L, "یازده" to 11L, "دوازده" to 12L, "سیزده" to 13L, "چهارده" to 14L, "پانزده" to 15L, "شانزده" to 16L, "هفده" to 17L, "هجده" to 18L, "نوزده" to 19L)
        val tens = mapOf("بیست" to 20L, "سی" to 30L, "چهل" to 40L, "پنجاه" to 50L, "شصت" to 60L, "هفتاد" to 70L, "هشتاد" to 80L, "نود" to 90L)
        val hundreds = mapOf("صد" to 100L, "یکصد" to 100L, "دویست" to 200L, "سیصد" to 300L, "چهارصد" to 400L, "پانصد" to 500L, "ششصد" to 600L, "هفتصد" to 700L, "هشتصد" to 800L, "نهصد" to 900L)
        val scales = mapOf("هزار" to 1_000L, "میلیون" to 1_000_000L, "میلیارد" to 1_000_000_000L)
        val words = value.replace(" و ", " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return null
        var total = 0L
        var group = 0L
        try {
            for (word in words) {
                val n = units[word] ?: teens[word] ?: tens[word] ?: hundreds[word]
                if (n != null) group = Math.addExact(group, n)
                else {
                    val scale = scales[word] ?: return null
                    if (scale == 1_000L) group = Math.multiplyExact(group.coerceAtLeast(1L), scale)
                    else {
                        total = Math.addExact(total, Math.multiplyExact(group.coerceAtLeast(1L), scale))
                        group = 0L
                    }
                }
            }
            return Math.addExact(total, group)
        } catch (_: ArithmeticException) { return null }
    }

    internal fun parseNumber(value: String): Long? {
        var cleaned = normalize(value)
            .replace(Regex("[\\u200c\\u200d\\u200e\\u200f]"), " ")
            .replace(Regex("[،؛:]"), " ")
            .trim()
        val isToman = Regex("(?:^|\\s*)(تومان|تومن)$").containsMatchIn(cleaned)
        cleaned = cleaned.replace(Regex("\\s*(ریال|ریالی|تومان|تومن|عدد|تا|کیلوگرم|کیلو|گرم|متر|بسته|کارتن|روز)$"), "").trim()
        // Speech recognition sometimes joins the conjunction to the following number word.
        cleaned = cleaned.replace(Regex("(?<=\\s)و(?=\\S)"), " ")
        val digits = asciiDigits(cleaned)
            .replace(",", "")
            .replace("٬", "")
            .replace("،", "")
            .replace(" ", "")
        val parsed = digits.toLongOrNull() ?: parsePersianNumberWords(cleaned) ?: return null
        if (!isToman) return parsed
        return try { Math.multiplyExact(parsed, 10L) } catch (_: ArithmeticException) { null }
    }
}


/** Shared dialogue state survives navigation between app activities. */
object VoiceAssistantSession {
    val engine: VoiceConversationEngine = VoiceConversationEngine()
}
