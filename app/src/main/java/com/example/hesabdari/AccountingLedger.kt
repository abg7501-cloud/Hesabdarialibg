 
package com.example.hesabdari

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.graphics.Typeface
import android.view.View
import android.widget.*
import android.text.InputType

class LedgerActivity : Activity() {

    private lateinit var db: SQLiteDatabase
    private lateinit var layout: LinearLayout
    private lateinit var offlineSpeech: OfflinePersianSpeech
    private lateinit var handsFreeButton: Button
    private var handsFreeEnabled = false
    private var assistantForeground = false
    private val voiceEngine = VoiceAssistantSession.engine

    private val accounts = listOf(
        Pair(1101, "صندوق"),
        Pair(1102, "بانک"),
        Pair(1103, "تنخواه گردان"),
        Pair(1201, "حساب‌های دریافتنی"),
        Pair(1202, "اسناد دریافتنی"),
        Pair(1301, "موجودی کالا"),
        Pair(1401, "دارایی ثابت"),
        Pair(2101, "حساب‌های پرداختنی"),
        Pair(2102, "اسناد پرداختنی"),
        Pair(2201, "تسهیلات و وام"),
        Pair(3101, "سرمایه"),
        Pair(3102, "سود و زیان انباشته"),
        Pair(4101, "فروش"),
        Pair(4102, "درآمد خدمات"),
        Pair(4201, "برگشت از فروش و تخفیفات"),
        Pair(5101, "بهای تمام‌شده کالای فروش‌رفته"),
        Pair(6101, "هزینه حقوق"),
        Pair(6102, "هزینه اجاره"),
        Pair(6103, "هزینه حمل"),
        Pair(6104, "هزینه آب و برق و گاز")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db(this).writableDatabase
        createTables()
        offlineSpeech = OfflinePersianSpeech(
            this,
            { spoken ->
                handleLedgerVoice(spoken)
                if (handsFreeEnabled && assistantForeground) offlineSpeech.start()
            },
            { error -> message(error) },
            { if (handsFreeEnabled && assistantForeground) offlineSpeech.start() }
        )
        showHome()
        when (intent.getStringExtra("voice_action")) {
            "trial_balance" -> showTrialBalance()
            "accounts" -> showAccounts()
            "entries" -> showEntries()
        }
    }

    private fun handleLedgerVoice(spoken: String) {
        when (val command = voiceEngine.parse(spoken)) {
            is VoiceConversationEngine.Command.StopSpeaking -> {
                handsFreeEnabled = false
                if (::handsFreeButton.isInitialized) handsFreeButton.text = "مکالمه پیوسته: خاموش"
                offlineSpeech.stopListening()
                message("مکالمه متوقف شد.")
            }
            is VoiceConversationEngine.Command.Cancel -> message("مکالمه لغو شد.")
            is VoiceConversationEngine.Command.StartInvoice -> message("پیش‌نویس فاکتور شروع شد؛ برای ادامه به صفحه اصلی برگرد.")
            is VoiceConversationEngine.Command.StartItemRegistration -> message("برای ثبت کالا به صفحه اصلی برگرد و فرمان ثبت کالا را اجرا کن.")
            is VoiceConversationEngine.Command.StartContactRegistration -> message("برای ثبت مخاطب به صفحه اصلی برگرد و فرمان ثبت مخاطب را اجرا کن.")
            is VoiceConversationEngine.Command.StartBankAction -> message("برای تکمیل عملیات بانکی به صفحه اصلی برگرد.")
            is VoiceConversationEngine.Command.StartCheckRegistration -> message("برای ثبت چک با صدا به صفحه اصلی برنامه برگرد و فرمان ثبت چک را اجرا کن.")
            is VoiceConversationEngine.Command.NavigateBank -> message(voiceEngine.navigateBank(command.step))
            is VoiceConversationEngine.Command.Next -> message(if (voiceEngine.bankDraft != null) voiceEngine.moveBank(1) else voiceEngine.move(1))
            is VoiceConversationEngine.Command.Previous -> message(if (voiceEngine.bankDraft != null) voiceEngine.moveBank(-1) else voiceEngine.move(-1))
            is VoiceConversationEngine.Command.Navigate -> message(voiceEngine.navigate(command.step))
            is VoiceConversationEngine.Command.NavigateItem -> message(voiceEngine.navigateItem(command.step))
            is VoiceConversationEngine.Command.Answer -> {
                if (voiceEngine.draft != null) message(voiceEngine.acceptAnswer(spoken))
                else message("فرمان دفتر حسابداری را بگو؛ مانند تراز آزمایشی یا فهرست حساب‌ها.")
            }
            is VoiceConversationEngine.Command.Confirm -> message("پیش‌نویس هنوز ثبت نشده است؛ ثبت نهایی از فرم فاکتور انجام می‌شود.")
            is VoiceConversationEngine.Command.Open -> when (command.section) {
                VoiceConversationEngine.Section.LEDGER -> showHome()
                VoiceConversationEngine.Section.REPORTS, VoiceConversationEngine.Section.TRIAL_BALANCE -> showTrialBalance()
                VoiceConversationEngine.Section.ACCOUNTS -> showAccounts()
                VoiceConversationEngine.Section.JOURNAL_ENTRIES -> showEntries()
                VoiceConversationEngine.Section.HOME -> finish()
                VoiceConversationEngine.Section.BANKS -> message("مدیریت حساب‌های بانکی در صفحه اصلی برنامه قرار دارد.")
                else -> message("این بخش در صفحه اصلی برنامه قرار دارد.")
            }
            is VoiceConversationEngine.Command.Unknown -> message("متوجه نشدم؛ دوباره بگو.")
        }
    }

    private fun createTables() {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS accounts (
                code INTEGER PRIMARY KEY,
                title TEXT NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS journal_entries (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                entry_date TEXT NOT NULL,
                description TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'POSTED',
                source_key TEXT UNIQUE
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS journal_lines (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                entry_id INTEGER NOT NULL,
                account_code INTEGER NOT NULL,
                debit INTEGER NOT NULL DEFAULT 0,
                credit INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS accounting_audit (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                action TEXT NOT NULL,
                details TEXT,
                created_at TEXT DEFAULT CURRENT_TIMESTAMP
            )
        """.trimIndent())

        accounts.forEach { account ->
            val values = ContentValues().apply {
                put("code", account.first)
                put("title", account.second)
            }
            db.insertWithOnConflict(
                "accounts", null, values,
                SQLiteDatabase.CONFLICT_IGNORE
            )
        }
    }

    private fun showHome() {
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val scroll = ScrollView(this)
        scroll.addView(layout)

        val title = TextView(this).apply {
            text = "دفتر حسابداری"
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 20)
        }
        layout.addView(title)

        addButton("🎙 دستیار صوتی", { offlineSpeech.start() })
        handsFreeButton = Button(this).apply {
            text = "مکالمه پیوسته: خاموش"
            setOnClickListener {
                handsFreeEnabled = !handsFreeEnabled
                text = if (handsFreeEnabled) "مکالمه پیوسته: روشن (برای توقف بزن)" else "مکالمه پیوسته: خاموش"
                if (handsFreeEnabled) offlineSpeech.start() else offlineSpeech.stopListening()
            }
        }
        layout.addView(handsFreeButton)
        addButton("ثبت سند حسابداری", ::newEntry)
        addButton("مشاهده اسناد حسابداری", ::showEntries)
        addButton("تراز آزمایشی", ::showTrialBalance)
        addButton("فهرست سرفصل حساب‌ها", ::showAccounts)

        setContentView(scroll)
    }

    private fun addButton(text: String, action: () -> Unit) {
        val button = Button(this).apply {
            this.text = text
            textSize = 16f
            setOnClickListener { action() }
        }
        layout.addView(button)
    }

    private fun newEntry() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 12)
        }

        fun field(hint: String, type: Int = InputType.TYPE_CLASS_TEXT): EditText {
            return EditText(this).apply {
                this.hint = hint
                inputType = type
                textSize = 16f
            }.also { panel.addView(it) }
        }

        val date = field("تاریخ سند، مانند 1405/09/09")
        val description = field("شرح سند")
        val amount = field(
            "مبلغ به ریال",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )

        val debitSpinner = Spinner(this)
        val creditSpinner = Spinner(this)

        val labels = accounts.map { "${it.first} - ${it.second}" }
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels
        )
        debitSpinner.adapter = adapter
        creditSpinner.adapter = adapter

        panel.addView(TextView(this).apply { text = "حساب بدهکار" })
        panel.addView(debitSpinner)
        panel.addView(TextView(this).apply { text = "حساب بستانکار" })
        panel.addView(creditSpinner)

        AlertDialog.Builder(this)
            .setTitle("ثبت سند جدید")
            .setView(panel)
            .setPositiveButton("ثبت") { _, _ ->
                val d = date.text.toString().trim()
                val desc = description.text.toString().trim()
                val value = parseAmount(amount.text.toString())

                val debitAccount = accounts[debitSpinner.selectedItemPosition].first
                val creditAccount = accounts[creditSpinner.selectedItemPosition].first

                if (d.isBlank() || desc.isBlank() || value <= 0L) {
                    message("تاریخ، شرح و مبلغ معتبر وارد کنید.")
                } else if (debitAccount == creditAccount) {
                    message("حساب بدهکار و بستانکار نباید یکسان باشند.")
                } else {
                    postEntry(d, desc, value, debitAccount, creditAccount)
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun postEntry(
        date: String,
        description: String,
        amount: Long,
        debitAccount: Int,
        creditAccount: Int
    ) {
        try {
            db.beginTransaction()

            val entry = ContentValues().apply {
                put("entry_date", date)
                put("description", description)
                put("status", "POSTED")
            }

            val entryId = db.insertOrThrow("journal_entries", null, entry)

            val debit = ContentValues().apply {
                put("entry_id", entryId)
                put("account_code", debitAccount)
                put("debit", amount)
                put("credit", 0L)
            }
            db.insertOrThrow("journal_lines", null, debit)

            val credit = ContentValues().apply {
                put("entry_id", entryId)
                put("account_code", creditAccount)
                put("debit", 0L)
                put("credit", amount)
            }
            db.insertOrThrow("journal_lines", null, credit)

            val audit = ContentValues().apply {
                put("action", "POST_ENTRY")
                put("details", "سند شماره $entryId")
            }
            db.insert("accounting_audit", null, audit)

            db.setTransactionSuccessful()
            message("سند با موفقیت ثبت شد.")
        } catch (e: Exception) {
            message("ثبت سند انجام نشد: ${e.message ?: "خطای نامشخص"}")
        } finally {
            db.endTransaction()
        }
    }

    private fun showEntries() {
        val cursor = db.rawQuery(
            """
            SELECT id, entry_date, description
            FROM journal_entries
            ORDER BY id DESC
            LIMIT 100
            """.trimIndent(),
            null
        )

        val items = mutableListOf<String>()
        while (cursor.moveToNext()) {
            items.add(
                "سند ${cursor.getLong(0)} | ${cursor.getString(1)}\n${cursor.getString(2)}"
            )
        }
        cursor.close()

        showList("اسناد حسابداری", items)
    }

    private fun showTrialBalance() {
        val cursor = db.rawQuery(
            """
            SELECT a.code, a.title,
                COALESCE(SUM(CASE WHEN j.status = 'POSTED' THEN l.debit ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN j.status = 'POSTED' THEN l.credit ELSE 0 END), 0)
            FROM accounts a
            LEFT JOIN journal_lines l ON l.account_code = a.code
            LEFT JOIN journal_entries j ON j.id = l.entry_id
            GROUP BY a.code, a.title
            ORDER BY a.code
            """.trimIndent(),
            null
        )

        val items = mutableListOf<String>()
        var totalDebit = 0L
        var totalCredit = 0L

        while (cursor.moveToNext()) {
            val debit = cursor.getLong(2)
            val credit = cursor.getLong(3)
            totalDebit += debit
            totalCredit += credit

            if (debit != 0L || credit != 0L) {
                items.add(
                    "${cursor.getInt(0)} - ${cursor.getString(1)}\n" +
                    "بدهکار: ${formatNumber(debit)} ریال\n" +
                    "بستانکار: ${formatNumber(credit)} ریال"
                )
            }
        }
        cursor.close()

        items.add(
            "جمع بدهکار: ${formatNumber(totalDebit)} ریال\n" +
            "جمع بستانکار: ${formatNumber(totalCredit)} ریال"
        )
        items.add(
            if (totalDebit == totalCredit) "وضعیت: تراز است"
            else "وضعیت: اختلاف دارد"
        )

        showList("تراز آزمایشی", items)
    }

    private fun showAccounts() {
        showList(
            "سرفصل حساب‌ها",
            accounts.map { "${it.first} - ${it.second}" }
        )
    }

    private fun showList(title: String, items: List<String>) {
        val text = if (items.isEmpty()) {
            "اطلاعاتی ثبت نشده است."
        } else {
            items.joinToString("\n\n--------------------\n\n")
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton("بستن", null)
            .show()
    }

    private fun parseAmount(input: String): Long {
        val normalized = input
            .replace('۰', '0').replace('۱', '1')
            .replace('۲', '2').replace('۳', '3')
            .replace('۴', '4').replace('۵', '5')
            .replace('۶', '6').replace('۷', '7')
            .replace('۸', '8').replace('۹', '9')
            .replace('٠', '0').replace('١', '1')
            .replace('٢', '2').replace('٣', '3')
            .replace('٤', '4').replace('٥', '5')
            .replace('٦', '6').replace('٧', '7')
            .replace('٨', '8').replace('٩', '9')
            .replace(",", "")
            .replace("٬", "")
            .replace(" ", "")

        return normalized.toLongOrNull() ?: 0L
    }

    private fun formatNumber(value: Long): String {
        return String.format("%,d", value)
    }

    private fun message(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (::offlineSpeech.isInitialized) offlineSpeech.onPermissionResult(requestCode, grantResults)
    }

    override fun onResume() {
        super.onResume()
        assistantForeground = true
        if (handsFreeEnabled && ::offlineSpeech.isInitialized) offlineSpeech.start()
    }

    override fun onPause() {
        assistantForeground = false
        if (::offlineSpeech.isInitialized) offlineSpeech.stopListening()
        super.onPause()
    }

    override fun onDestroy() {
        if (::offlineSpeech.isInitialized) offlineSpeech.close()
        super.onDestroy()
    }
}
