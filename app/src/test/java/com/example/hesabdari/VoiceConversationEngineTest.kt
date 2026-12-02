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
        assertEquals("موجودی اولیه را به عدد بگو.",engine.acceptItemAnswer("دو میلیون"))
        assertEquals("واحد کالا را بگو؛ مثلاً عدد یا کیلو.",engine.acceptItemAnswer("۱۲"))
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
            VoiceConversationEngine.Command.Open(VoiceConversationEngine.Section.BANKS),
            engine.parse("انتقال وجه")
        )
    }

}
