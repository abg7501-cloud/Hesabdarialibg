package com.example.hesabdari

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceConversationEngineTest {
    @Test
    fun normalizesArabicLettersAndPersianDigits() {
        val engine = VoiceConversationEngine()
        assertEquals("کالا ۱۲۳", engine.normalize("كالا ١٢٣"))
    }

    @Test
    fun buildsVoiceCheckDraftAndRequiresExplicitConfirmation() {
        val engine = VoiceConversationEngine()
        assertEquals(VoiceConversationEngine.Command.StartCheckRegistration, engine.parse("ثبت چک"))
        assertEquals("چک دریافتی است یا پرداختی؟", engine.acceptCheckAnswer(" "))
        assertEquals("نام طرف حساب را بگو.", engine.acceptCheckAnswer("دریافتی"))
        assertEquals("شماره چک را بگو؛ یا بگو رد شو.", engine.acceptCheckAnswer("مشتری آزمایشی"))
        assertEquals("مبلغ چک را به ریال بگو.", engine.acceptCheckAnswer("۱۲۳۴۵"))
        assertEquals("تاریخ سررسید چک را بگو.", engine.acceptCheckAnswer("۲۵۶۷۸۹"))
        val preview = engine.acceptCheckAnswer("۱۴۰۵/۱۲/۲۰")
        org.junit.Assert.assertTrue(preview.contains("دریافتی"))
        org.junit.Assert.assertTrue(preview.contains("12345 ریال"))
        assertEquals(VoiceConversationEngine.CheckStep.CONFIRMATION, engine.checkDraft!!.step)
        assertEquals(VoiceConversationEngine.Command.Confirm, engine.parse("تأیید"))
    }

    @Test
    fun buildsCreditInvoiceDraftWithPersianDecimalQuantity() {
        val engine = VoiceConversationEngine()
        assertEquals(
            VoiceConversationEngine.Command.StartInvoice(VoiceConversationEngine.Kind.SALE),
            engine.parse("فاکتور فروش")
        )
        assertEquals("شماره تماس مشتری را بگو؛ یا بگو رد شو.", engine.acceptAnswer("مشتری نمونه"))
        assertEquals("نام کالا را بگو.", engine.acceptAnswer("رد شو"))
        assertEquals("تعداد یا مقدار کالا را بگو.", engine.acceptAnswer("کالای نمونه"))
        assertEquals("قیمت هر واحد را به ریال بگو.", engine.acceptAnswer("۲٫۵"))
        assertEquals("پرداخت نقدی است یا اعتباری؟", engine.acceptAnswer("۱۲۰۰"))
        assertEquals("چند روز مهلت پرداخت دارد؟", engine.acceptAnswer("اعتباری"))
        val summary = engine.acceptAnswer("۳۰")
        assertNotNull(engine.draft)
        assertEquals(3000L, engine.draft!!.total())
        org.junit.Assert.assertTrue(summary.contains("جمع 3000 ریال"))
        org.junit.Assert.assertTrue(summary.contains("مهلت 30 روز"))
    }

    @Test
    fun parsesSpokenPersianAmountsWithCurrencySuffix() {
        val engine = VoiceConversationEngine()
        engine.parse("ثبت کالا")
        engine.acceptItemAnswer("دفتر")
        engine.acceptItemAnswer("رد شو")
        assertEquals("قیمت فروش را به ریال بگو.", engine.acceptItemAnswer("دویست و پنجاه هزار تومان"))
        assertEquals(2_500_000L, engine.itemDraft!!.buyPrice)
    }

    @Test
    fun parsesBankOpeningBalanceWithSpokenTomanAmount() {
        val engine = VoiceConversationEngine()
        engine.parse("ثبت حساب بانکی")
        engine.acceptBankAnswer("ملت")
        engine.acceptBankAnswer("حساب اصلی")
        engine.acceptBankAnswer("رد شو")
        val preview = engine.acceptBankAnswer("یک میلیون و دویست هزار تومان")
        org.junit.Assert.assertTrue(preview.contains("12000000 ریال"))
        assertEquals(12_000_000L, engine.bankDraft!!.openingBalance)
    }

    @Test
    fun parsesAttachedPersianConjunctionInSpokenNumber() {
        val engine = VoiceConversationEngine()
        engine.parse("ثبت کالا")
        engine.acceptItemAnswer("دفتر")
        engine.acceptItemAnswer("رد شو")
        engine.acceptItemAnswer("دویست‌وپنجاه‌هزار")
        assertEquals(250_000L, engine.itemDraft!!.buyPrice)
    }

    @Test
    fun parsesAttachedConjunctionInStockQuantity() {
        val engine = VoiceConversationEngine()
        engine.parse("ثبت کالا")
        engine.acceptItemAnswer("دفتر")
        engine.acceptItemAnswer("رد شو")
        engine.acceptItemAnswer("۱۰۰")
        engine.acceptItemAnswer("۱۵۰")
        engine.acceptItemAnswer("دویست‌وپنجاه")
        assertEquals(250.0, engine.itemDraft!!.stock!!, 0.0001)
        assertEquals(VoiceConversationEngine.ItemStep.UNIT, engine.itemDraft!!.step)
    }

    @Test
    fun parsesPersianWordQuantitiesAndUnits() {
        val engine = VoiceConversationEngine()
        engine.parse("فاکتور خرید")
        engine.acceptAnswer("فروشنده")
        engine.acceptAnswer("رد شو")
        engine.acceptAnswer("دفتر")
        assertEquals("قیمت هر واحد را به ریال بگو.", engine.acceptAnswer("دو عدد"))
        assertEquals(2.0, engine.draft!!.quantity!!, 0.0001)
    }

    @Test
    fun invalidQuantityDoesNotAdvanceDraft() {
        val engine = VoiceConversationEngine()
        engine.parse("فاکتور خرید")
        engine.acceptAnswer("فروشنده")
        engine.acceptAnswer("رد شو")
        engine.acceptAnswer("کالا")
        val response = engine.acceptAnswer("صفر")
        assertEquals("مقدار معتبر نیست؛ دوباره بگو.", response)
        assertEquals(VoiceConversationEngine.Step.QUANTITY, engine.draft!!.step)
    }

    @Test
    fun cancelClearsPendingDraft() {
        val engine = VoiceConversationEngine()
        engine.parse("فاکتور فروش")
        assertNotNull(engine.draft)
        assertEquals(VoiceConversationEngine.Command.Cancel, engine.parse("لغو"))
        assertNull(engine.draft)
    }

    @Test
    fun stopAndReturnCancelsActiveItemAndAllowsBankWorkflow() {
        val engine = VoiceConversationEngine()
        assertEquals(VoiceConversationEngine.Command.StartItemRegistration, engine.parse("افزودن کالا"))
        engine.acceptItemAnswer("دفتر")
        assertNotNull(engine.itemDraft)

        assertEquals(VoiceConversationEngine.Command.Cancel, engine.parse("متوقف شو و برگرد"))
        assertNull(engine.itemDraft)
        assertNull(engine.bankDraft)
        assertNull(engine.draft)

        assertEquals(
            VoiceConversationEngine.Command.StartBankAction(VoiceConversationEngine.BankAction.ACCOUNT),
            engine.parse("ثبت حساب بانکی")
        )
        assertNotNull(engine.bankDraft)
        assertNull(engine.itemDraft)
    }

    @Test
    fun stopSpeakingWithoutActiveWorkflowDoesNotCreateDraft() {
        val engine = VoiceConversationEngine()
        assertEquals(VoiceConversationEngine.Command.StopSpeaking, engine.parse("متوقف شو"))
        assertNull(engine.itemDraft)
        assertNull(engine.bankDraft)
    }

    @Test
    fun stopDuringActiveBankWorkflowCancelsDraft() {
        val engine = VoiceConversationEngine()
        assertEquals(
            VoiceConversationEngine.Command.StartBankAction(VoiceConversationEngine.BankAction.ACCOUNT),
            engine.parse("ثبت حساب بانکی")
        )
        assertNotNull(engine.bankDraft)
        assertEquals(VoiceConversationEngine.Command.Cancel, engine.parse("متوقف شو"))
        assertNull(engine.bankDraft)
    }

    @Test
    fun dashboardPhraseCancelsActiveItemWorkflow() {
        val engine = VoiceConversationEngine()
        assertEquals(VoiceConversationEngine.Command.StartItemRegistration, engine.parse("افزودن کالا"))
        engine.acceptItemAnswer("دفتر")
        assertEquals(VoiceConversationEngine.Command.Cancel, engine.parse("برگرد خانه"))
        assertNull(engine.itemDraft)
    }

    @Test
    fun confirmationCommandIsAvailableOnlyAfterDialogueCompletes() {
        val engine = VoiceConversationEngine()
        assertEquals(
            VoiceConversationEngine.Command.StartInvoice(VoiceConversationEngine.Kind.SALE),
            engine.parse("فاکتور فروش")
        )
        engine.acceptAnswer("مشتری")
        engine.acceptAnswer("رد شو")
        engine.acceptAnswer("کالا")
        engine.acceptAnswer("۲")
        engine.acceptAnswer("۱۵۰۰")
        engine.acceptAnswer("نقدی")
        assertEquals(VoiceConversationEngine.Step.CONFIRMATION, engine.draft!!.step)
        assertEquals(VoiceConversationEngine.Command.Confirm, engine.parse("تأیید"))
    }

    @Test
    fun itemRegistrationCollectsFieldsAndSupportsNamedNavigation() {
        val engine=VoiceConversationEngine()
        assertEquals(VoiceConversationEngine.Command.StartItemRegistration,engine.parse("ثبت کالا"))
        assertEquals("کد کالا را بگو؛ یا بگو رد شو.",engine.acceptItemAnswer("دفتر"))
        assertEquals("قیمت خرید را به ریال بگو.",engine.acceptItemAnswer("رد شو"))
        assertEquals("قیمت فروش را به ریال بگو.",engine.acceptItemAnswer("دو میلیون و پانصد هزار"))
        assertEquals(VoiceConversationEngine.Command.NavigateItem(VoiceConversationEngine.ItemStep.BUY_PRICE),engine.parse("برو قیمت خرید"))
        assertEquals("قیمت خرید را به ریال بگو.",engine.navigateItem(VoiceConversationEngine.ItemStep.BUY_PRICE))
        assertEquals(VoiceConversationEngine.ItemStep.BUY_PRICE,engine.itemDraft!!.step)
        assertEquals("قیمت فروش را به ریال بگو.",engine.acceptItemAnswer("یک میلیون"))
        assertEquals("موجودی اولیه را بگو؛ مثلاً ۲۵۰ یا دویست و پنجاه. اگر موجودی صفر است بگو صفر.",engine.acceptItemAnswer("دو میلیون"))
        assertEquals("واحد کالا را بگو؛ مثلاً عدد، کیلو یا بسته. اگر واحد همان عدد است بگو رد شو.",engine.acceptItemAnswer("۱۲"))
        val preview=engine.acceptItemAnswer("عدد")
        org.junit.Assert.assertTrue(preview.contains("دفتر"))
        assertEquals(VoiceConversationEngine.ItemStep.CONFIRMATION,engine.itemDraft!!.step)
    }

    @Test
    fun parsesPersianSpokenMoneyAmount() {
        val engine=VoiceConversationEngine()
        engine.parse("ثبت کالا")
        engine.acceptItemAnswer("کالا")
        engine.acceptItemAnswer("رد شو")
        assertEquals("قیمت فروش را به ریال بگو.",engine.acceptItemAnswer("دو میلیون و پانصد هزار"))
        assertEquals(2_500_000L,engine.itemDraft!!.buyPrice)
    }

    @Test
    fun recognizesBankAccountAndTransferCommands() {
        val engine = VoiceConversationEngine()
        assertEquals(
            VoiceConversationEngine.Command.Open(VoiceConversationEngine.Section.BANKS),
            engine.parse("حساب‌های بانکی")
        )
        assertEquals(
            VoiceConversationEngine.Command.StartBankAction(VoiceConversationEngine.BankAction.TRANSFER),
            engine.parse("انتقال وجه")
        )
    }

    @Test
    fun bankAccountAndTransferFlowsCollectFieldsBeforeConfirmation() {
        val engine = VoiceConversationEngine()
        assertEquals(
            VoiceConversationEngine.Command.StartBankAction(VoiceConversationEngine.BankAction.ACCOUNT),
            engine.parse("ثبت حساب بانکی")
        )
        assertEquals("یک عنوان برای حساب بگو؛ مثلاً حساب جاری.", engine.acceptBankAnswer("ملت"))
        assertEquals("شماره حساب را بگو؛ یا بگو رد شو.", engine.acceptBankAnswer("حساب جاری"))
        assertEquals("موجودی افتتاحیه را به ریال و به عدد بگو.", engine.acceptBankAnswer("رد شو"))
        val accountPreview = engine.acceptBankAnswer("دو میلیون")
        org.junit.Assert.assertTrue(accountPreview.contains("موجودی افتتاحیه 2000000 ریال"))
        assertEquals(VoiceConversationEngine.BankStep.CONFIRMATION, engine.bankDraft!!.step)
        engine.clear() // Saving the confirmed account closes the current workflow.

        assertEquals(
            VoiceConversationEngine.Command.StartBankAction(VoiceConversationEngine.BankAction.TRANSFER),
            engine.parse("انتقال وجه")
        )
        assertEquals("عنوان حساب مقصد را بگو.", engine.acceptBankAnswer("حساب جاری"))
        assertEquals("مبلغ را به ریال و به عدد بگو.", engine.acceptBankAnswer("حساب پس‌انداز"))
        assertEquals("شرح تراکنش را بگو؛ یا بگو رد شو.", engine.acceptBankAnswer("۵۰۰۰۰"))
        val transferPreview = engine.acceptBankAnswer("رد شو")
        org.junit.Assert.assertTrue(transferPreview.contains("از حساب جاری به حساب پس‌انداز"))
        assertEquals(VoiceConversationEngine.BankStep.CONFIRMATION, engine.bankDraft!!.step)
    }

    @Test
    fun bankDepositAndWithdrawalRequireExplicitConfirmationAndSupportNavigation() {
        val engine = VoiceConversationEngine()
        assertEquals(
            VoiceConversationEngine.Command.StartBankAction(VoiceConversationEngine.BankAction.DEPOSIT),
            engine.parse("واریز بانکی")
        )
        assertEquals("عنوان حساب بانکی را بگو.", engine.acceptBankAnswer(" "))
        assertEquals("مبلغ را به ریال و به عدد بگو.", engine.acceptBankAnswer("حساب جاری"))
        assertEquals(
            VoiceConversationEngine.Command.NavigateBank(VoiceConversationEngine.BankStep.ACCOUNT),
            engine.parse("برو حساب")
        )
        assertEquals("عنوان حساب بانکی را بگو.", engine.navigateBank(VoiceConversationEngine.BankStep.ACCOUNT))
        assertEquals("مبلغ را به ریال و به عدد بگو.", engine.acceptBankAnswer("حساب جاری"))
        assertEquals("شرح تراکنش را بگو؛ یا بگو رد شو.", engine.acceptBankAnswer("۲۵۰۰۰"))
        val depositPreview = engine.acceptBankAnswer("قبض برق")
        org.junit.Assert.assertTrue(depositPreview.contains("پیش‌نویس واریز"))
        assertEquals(VoiceConversationEngine.BankStep.CONFIRMATION, engine.bankDraft!!.step)
        assertEquals(VoiceConversationEngine.Command.Confirm, engine.parse("تأیید"))
        engine.clear() // A successful confirmed deposit closes its workflow.

        assertEquals(
            VoiceConversationEngine.Command.StartBankAction(VoiceConversationEngine.BankAction.WITHDRAW),
            engine.parse("برداشت بانکی")
        )
        assertEquals("عنوان حساب بانکی را بگو.", engine.acceptBankAnswer(" "))
        assertEquals("مبلغ را به ریال و به عدد بگو.", engine.acceptBankAnswer("حساب جاری"))
        assertEquals("شرح تراکنش را بگو؛ یا بگو رد شو.", engine.acceptBankAnswer("۱۰۰۰۰"))
        val withdrawPreview = engine.acceptBankAnswer("رد شو")
        org.junit.Assert.assertTrue(withdrawPreview.contains("پیش‌نویس برداشت"))
        assertEquals(VoiceConversationEngine.BankStep.CONFIRMATION, engine.bankDraft!!.step)
    }

    @Test
    fun bankNextPreviousAndSpokenNumbersWork() {
        val engine = VoiceConversationEngine()
        engine.parse("ثبت حساب بانکی")
        assertEquals("یک عنوان برای حساب بگو؛ مثلاً حساب جاری.", engine.acceptBankAnswer("بانک ملت"))
        assertEquals("شماره حساب را بگو؛ یا بگو رد شو.", engine.acceptBankAnswer("حساب اصلی"))
        assertEquals("موجودی افتتاحیه را به ریال و به عدد بگو.", engine.acceptBankAnswer("رد شو"))
        assertEquals(
            VoiceConversationEngine.Command.Next,
            engine.parse("برو بعدی")
        )
        assertEquals("اطلاعات آماده است؛ برای ثبت نهایی بگو تأیید.", engine.moveBank(1))
        assertEquals("موجودی افتتاحیه را به ریال و به عدد بگو.", engine.moveBank(-1))
        val preview = engine.acceptBankAnswer("یک میلیون و دویست هزار")
        org.junit.Assert.assertTrue(preview.contains("1200000 ریال"))
    }

    @Test
    fun unrelatedCommandsDoNotResetActiveItemOrBankDialogue() {
        val engine = VoiceConversationEngine()
        assertEquals(VoiceConversationEngine.Command.StartItemRegistration, engine.parse("ثبت کالا"))
        engine.acceptItemAnswer("دفتر")
        assertEquals(VoiceConversationEngine.Command.Answer("افزودن کالا"), engine.parse("افزودن کالا"))
        assertEquals(VoiceConversationEngine.ItemStep.CODE, engine.itemDraft!!.step)
        assertEquals("قیمت خرید را به ریال بگو.", engine.acceptItemAnswer("رد شو"))

        engine.clear()
        assertEquals(
            VoiceConversationEngine.Command.StartBankAction(VoiceConversationEngine.BankAction.DEPOSIT),
            engine.parse("واریز بانکی")
        )
        assertEquals(VoiceConversationEngine.Command.Answer("ثبت کالا"), engine.parse("ثبت کالا"))
        assertEquals(VoiceConversationEngine.BankStep.ACCOUNT, engine.bankDraft!!.step)
    }

    @Test
    fun unrelatedWordsDuringInvoiceDoNotChangeActiveWorkflow() {
        val engine = VoiceConversationEngine()
        engine.parse("فاکتور فروش")
        engine.acceptAnswer("مشتری")
        assertEquals(VoiceConversationEngine.Command.Answer("گزارش فروش"), engine.parse("گزارش فروش"))
        assertEquals(VoiceConversationEngine.Step.PHONE, engine.draft!!.step)
    }



    @Test
    fun parsesAttachedCurrencySuffixAndGroupedDecimalQuantities() {
        val engine = VoiceConversationEngine()
        assertEquals(2_500_000L, engine.parseNumber("۲۵۰۰۰۰تومان"))
        assertEquals(1_250.0, engine.parseDecimal("۱٬۲۵۰عدد")!!, 0.0001)
        assertEquals(2.5, engine.parseDecimal("۲٫۵کیلو")!!, 0.0001)
    }

    @Test
    fun itemStockAcceptsZeroAndArabicDigitsWithDecimalSeparator() {
        val engine = VoiceConversationEngine()
        engine.parse("ثبت کالا")
        engine.acceptItemAnswer("کالای آزمایشی")
        engine.acceptItemAnswer("رد شو")
        engine.acceptItemAnswer("۱۰۰")
        engine.acceptItemAnswer("۱۵۰")
        assertEquals(
            "واحد کالا را بگو؛ مثلاً عدد، کیلو یا بسته. اگر واحد همان عدد است بگو رد شو.",
            engine.acceptItemAnswer("٠٫٥کیلو")
        )
        assertEquals(0.5, engine.itemDraft!!.stock!!, 0.0001)
        val preview = engine.acceptItemAnswer("رد شو")
        org.junit.Assert.assertTrue(preview.contains("برای ثبت بگو تأیید"))
        assertEquals("عدد", engine.itemDraft!!.unit)

        engine.clear()
        engine.parse("ثبت کالا")
        engine.acceptItemAnswer("کالای بدون موجودی")
        engine.acceptItemAnswer("رد شو")
        engine.acceptItemAnswer("۱۰۰")
        engine.acceptItemAnswer("۱۵۰")
        assertEquals(
            "واحد کالا را بگو؛ مثلاً عدد، کیلو یا بسته. اگر واحد همان عدد است بگو رد شو.",
            engine.acceptItemAnswer("۰")
        )
        assertEquals(0.0, engine.itemDraft!!.stock!!, 0.0001)
    }

    @Test
    fun itemStockAcceptsNumberWithAttachedUnitSuffix() {
        val engine = VoiceConversationEngine()
        engine.parse("ثبت کالا")
        engine.acceptItemAnswer("دفتر")
        engine.acceptItemAnswer("رد شو")
        engine.acceptItemAnswer("۱۰۰۰")
        engine.acceptItemAnswer("۱۵۰۰")
        engine.acceptItemAnswer("۲۵۰عدد")
        assertEquals(250.0, engine.itemDraft!!.stock!!, 0.0001)
        assertEquals(VoiceConversationEngine.ItemStep.UNIT, engine.itemDraft!!.step)
    }

    @Test
    fun itemStockAcceptsSpokenQuantityAndUnitCanBeSkipped() {
        val engine = VoiceConversationEngine()
        assertEquals(VoiceConversationEngine.Command.StartItemRegistration, engine.parse("افزودن کالا"))
        engine.acceptItemAnswer("دفتر")
        engine.acceptItemAnswer("رد شو")
        engine.acceptItemAnswer("یکصد و بیست هزار")
        engine.acceptItemAnswer("دویست و پنجاه هزار")
        assertEquals("واحد کالا را بگو؛ مثلاً عدد، کیلو یا بسته. اگر واحد همان عدد است بگو رد شو.", engine.acceptItemAnswer("پنجاه عدد"))
        assertEquals(50.0, engine.itemDraft!!.stock!!, 0.0001)
        val finalReply = engine.acceptItemAnswer("رد شو")
        org.junit.Assert.assertTrue(finalReply.contains("برای ثبت بگو تأیید"))
        assertEquals("عدد", engine.itemDraft!!.unit)
        assertEquals(VoiceConversationEngine.ItemStep.CONFIRMATION, engine.itemDraft!!.step)
    }


    @Test
    fun itemFieldsCanBeCorrectedWithNaturalCorrectionPhrases() {
        val engine = VoiceConversationEngine()
        engine.parse("ثبت کالا")
        engine.acceptItemAnswer("دفتر")
        engine.acceptItemAnswer("رد شو")
        engine.acceptItemAnswer("۱۰۰")
        engine.acceptItemAnswer("۱۵۰")
        engine.acceptItemAnswer("۲۵۰")

        assertEquals(
            VoiceConversationEngine.Command.NavigateItem(VoiceConversationEngine.ItemStep.STOCK),
            engine.parse("اصلاح موجودی")
        )
        assertEquals(
            "موجودی اولیه را بگو؛ مثلاً ۲۵۰ یا دویست و پنجاه. اگر موجودی صفر است بگو صفر.",
            engine.navigateItem(VoiceConversationEngine.ItemStep.STOCK)
        )
        assertEquals(VoiceConversationEngine.ItemStep.STOCK, engine.itemDraft!!.step)
        assertEquals(250.0, engine.itemDraft!!.stock!!, 0.0001)
        engine.acceptItemAnswer("۳۰۰")
        assertEquals(300.0, engine.itemDraft!!.stock!!, 0.0001)
    }
}

