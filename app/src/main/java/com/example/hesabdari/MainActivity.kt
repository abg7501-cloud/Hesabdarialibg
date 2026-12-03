package com.example.hesabdari

import android.app.*
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.PixelFormat
import android.graphics.ColorFilter
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.database.sqlite.*
import android.database.Cursor
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Handler
import android.os.Looper
import java.util.Locale
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.Paint
import android.text.TextPaint
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import java.nio.charset.Charset
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import java.security.SecureRandom
import java.security.MessageDigest
import android.util.Base64
import android.view.*
import android.widget.*

class Db(c: Activity) : SQLiteOpenHelper(c, "hesabdari.db", null, 9) {
    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL("CREATE TABLE contacts(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,phone TEXT,address TEXT,kind TEXT)")
        d.execSQL("CREATE TABLE items(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,code TEXT,buy INTEGER DEFAULT 0,sell INTEGER DEFAULT 0,stock REAL DEFAULT 0,unit TEXT DEFAULT 'عدد',active INTEGER NOT NULL DEFAULT 1)")
        d.execSQL("CREATE TABLE invoices(id INTEGER PRIMARY KEY AUTOINCREMENT,kind TEXT,party TEXT,total INTEGER,created TEXT DEFAULT CURRENT_TIMESTAMP,payment_method TEXT NOT NULL DEFAULT 'نامشخص',due_days INTEGER,party_phone TEXT)")
        d.execSQL("CREATE TABLE invoice_lines(id INTEGER PRIMARY KEY AUTOINCREMENT,invoice_id INTEGER,item_id INTEGER,item_name TEXT,qty REAL,price INTEGER,line_total INTEGER)")
        d.execSQL("CREATE TABLE cash(id INTEGER PRIMARY KEY AUTOINCREMENT,kind TEXT,title TEXT,party TEXT,amount INTEGER,created TEXT DEFAULT CURRENT_TIMESTAMP)")
        d.execSQL("CREATE TABLE checks(id INTEGER PRIMARY KEY AUTOINCREMENT,kind TEXT,party TEXT,number TEXT,amount INTEGER,due TEXT,status TEXT DEFAULT 'در انتظار',bank_account_id INTEGER)")
        d.execSQL("CREATE TABLE installments(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT,amount INTEGER,due TEXT,status TEXT DEFAULT 'باز',paid_amount INTEGER NOT NULL DEFAULT 0)")
        d.execSQL("ALTER TABLE items ADD COLUMN avg_cost REAL NOT NULL DEFAULT 0")
        d.execSQL("ALTER TABLE invoice_lines ADD COLUMN unit_cost INTEGER NOT NULL DEFAULT 0")
        d.execSQL("ALTER TABLE invoice_lines ADD COLUMN cogs_total INTEGER NOT NULL DEFAULT 0")
        d.execSQL("CREATE TABLE installment_payments(id INTEGER PRIMARY KEY AUTOINCREMENT,installment_id INTEGER NOT NULL,amount INTEGER NOT NULL,paid_at TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(installment_id) REFERENCES installments(id))")
        d.execSQL("CREATE TABLE bank_accounts(id INTEGER PRIMARY KEY AUTOINCREMENT,bank_name TEXT NOT NULL,title TEXT NOT NULL UNIQUE,account_number TEXT,opening_balance INTEGER NOT NULL DEFAULT 0,balance INTEGER NOT NULL DEFAULT 0)")
        d.execSQL("CREATE TABLE bank_transactions(id INTEGER PRIMARY KEY AUTOINCREMENT,account_id INTEGER NOT NULL,kind TEXT NOT NULL,amount INTEGER NOT NULL,description TEXT,party TEXT,created TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(account_id) REFERENCES bank_accounts(id))")
        d.execSQL("CREATE TABLE invoice_settlements(id INTEGER PRIMARY KEY AUTOINCREMENT,invoice_id INTEGER NOT NULL,amount INTEGER NOT NULL,method TEXT NOT NULL,bank_account_id INTEGER,description TEXT,created TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(invoice_id) REFERENCES invoices(id),FOREIGN KEY(bank_account_id) REFERENCES bank_accounts(id))")
        ensureAccountingTables(d)
    }
    private fun ensureAccountingTables(d: SQLiteDatabase) {
        d.execSQL("CREATE TABLE IF NOT EXISTS accounts(code INTEGER PRIMARY KEY,title TEXT NOT NULL)")
        d.execSQL("CREATE TABLE IF NOT EXISTS journal_entries(id INTEGER PRIMARY KEY AUTOINCREMENT,entry_date TEXT NOT NULL,description TEXT NOT NULL,status TEXT NOT NULL DEFAULT 'POSTED',source_key TEXT UNIQUE)")
        d.execSQL("CREATE TABLE IF NOT EXISTS journal_lines(id INTEGER PRIMARY KEY AUTOINCREMENT,entry_id INTEGER NOT NULL,account_code INTEGER NOT NULL,debit INTEGER NOT NULL DEFAULT 0,credit INTEGER NOT NULL DEFAULT 0)")
        d.execSQL("CREATE TABLE IF NOT EXISTS accounting_audit(id INTEGER PRIMARY KEY AUTOINCREMENT,action TEXT NOT NULL,details TEXT,created_at TEXT DEFAULT CURRENT_TIMESTAMP)")
        val seed = listOf(
            1101 to "صندوق", 1102 to "بانک", 1103 to "تنخواه گردان",
            1201 to "حساب‌های دریافتنی", 1202 to "اسناد دریافتنی", 1301 to "موجودی کالا",
            1401 to "دارایی ثابت", 2101 to "حساب‌های پرداختنی", 2102 to "اسناد پرداختنی",
            2201 to "تسهیلات و وام", 3101 to "سرمایه", 3102 to "سود و زیان انباشته",
            4101 to "فروش", 4102 to "درآمد خدمات", 4201 to "برگشت از فروش و تخفیفات",
            5101 to "بهای تمام‌شده کالای فروش‌رفته", 6101 to "هزینه حقوق", 6102 to "هزینه اجاره",
            6103 to "هزینه حمل", 6104 to "هزینه آب و برق و گاز"
        )
        for ((code, title) in seed) {
            val values = android.content.ContentValues().apply { put("code", code); put("title", title) }
            d.insertWithOnConflict("accounts", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }
    override fun onUpgrade(d: SQLiteDatabase, old: Int, now: Int) {
        if (old < 2) {
            d.execSQL("CREATE TABLE IF NOT EXISTS invoice_lines(id INTEGER PRIMARY KEY AUTOINCREMENT,invoice_id INTEGER,item_id INTEGER,item_name TEXT,qty REAL,price INTEGER,line_total INTEGER)")
            d.execSQL("CREATE TABLE IF NOT EXISTS checks(id INTEGER PRIMARY KEY AUTOINCREMENT,kind TEXT,party TEXT,number TEXT,amount INTEGER,due TEXT,status TEXT DEFAULT 'در انتظار')")
            d.execSQL("CREATE TABLE IF NOT EXISTS installments(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT,amount INTEGER,due TEXT,status TEXT DEFAULT 'باز')")
        }
        if (old < 4) {
            d.execSQL("ALTER TABLE invoices ADD COLUMN payment_method TEXT NOT NULL DEFAULT 'نامشخص'")
            d.execSQL("ALTER TABLE invoices ADD COLUMN due_days INTEGER")
            d.execSQL("ALTER TABLE invoices ADD COLUMN party_phone TEXT")
        }
        if (old < 5) {
            d.execSQL("CREATE TABLE IF NOT EXISTS bank_accounts(id INTEGER PRIMARY KEY AUTOINCREMENT,bank_name TEXT NOT NULL,title TEXT NOT NULL UNIQUE,account_number TEXT,opening_balance INTEGER NOT NULL DEFAULT 0,balance INTEGER NOT NULL DEFAULT 0)")
            d.execSQL("CREATE TABLE IF NOT EXISTS bank_transactions(id INTEGER PRIMARY KEY AUTOINCREMENT,account_id INTEGER NOT NULL,kind TEXT NOT NULL,amount INTEGER NOT NULL,description TEXT,party TEXT,created TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(account_id) REFERENCES bank_accounts(id))")
        }
        if (old < 6) {
            d.execSQL("ALTER TABLE items ADD COLUMN active INTEGER NOT NULL DEFAULT 1")
        }
        if (old < 7) {
            d.execSQL("CREATE TABLE IF NOT EXISTS invoice_settlements(id INTEGER PRIMARY KEY AUTOINCREMENT,invoice_id INTEGER NOT NULL,amount INTEGER NOT NULL,method TEXT NOT NULL,bank_account_id INTEGER,description TEXT,created TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(invoice_id) REFERENCES invoices(id),FOREIGN KEY(bank_account_id) REFERENCES bank_accounts(id))")
        }
        if (old < 8) ensureAccountingTables(d)
        if (old < 9) d.execSQL("ALTER TABLE checks ADD COLUMN bank_account_id INTEGER")
        if (old < 3) {
            d.execSQL("ALTER TABLE items ADD COLUMN avg_cost REAL NOT NULL DEFAULT 0")
            d.execSQL("UPDATE items SET avg_cost=buy WHERE avg_cost=0")
            d.execSQL("ALTER TABLE invoice_lines ADD COLUMN unit_cost INTEGER NOT NULL DEFAULT 0")
            d.execSQL("ALTER TABLE invoice_lines ADD COLUMN cogs_total INTEGER NOT NULL DEFAULT 0")
            d.execSQL("ALTER TABLE installments ADD COLUMN paid_amount INTEGER NOT NULL DEFAULT 0")
            d.execSQL("CREATE TABLE IF NOT EXISTS installment_payments(id INTEGER PRIMARY KEY AUTOINCREMENT,installment_id INTEGER NOT NULL,amount INTEGER NOT NULL,paid_at TEXT DEFAULT CURRENT_TIMESTAMP,FOREIGN KEY(installment_id) REFERENCES installments(id))")
        }
    }
}

class MainActivity : Activity() {
    class MicDrawable : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(33, 150, 243)
        style = Paint.Style.STROKE
        strokeWidth = 4f
        strokeCap = Paint.Cap.ROUND
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val cx = b.exactCenterX()

        canvas.drawRoundRect(
            cx - 7, b.top + 5f,
            cx + 7, b.top + 29f,
            7f, 7f, paint
        )

        canvas.drawArc(
            cx - 13, b.top + 14f,
            cx + 13, b.top + 36f,
            0f, 180f, false, paint
        )

        canvas.drawLine(cx, b.top + 36f, cx, b.top + 43f, paint)
        canvas.drawLine(cx - 8, b.top + 43f, cx + 8, b.top + 43f, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    override fun getOpacity(): Int {
        return PixelFormat.TRANSLUCENT
    }

    override fun getIntrinsicWidth() = 48
    override fun getIntrinsicHeight() = 48
    }
        private val VOICE_REQUEST = 4105
    private var pendingVoiceField: EditText? = null
    private lateinit var offlineSpeech: OfflinePersianSpeech
    private var systemTts: TextToSpeech? = null
    @Volatile private var persianTtsReady = false
    private val voiceHandler = Handler(Looper.getMainLooper())
    private lateinit var handsFreeButton: Button
    private var handsFreeEnabled = false
    private var assistantForeground = false
    private var voiceConfirmationDialogOpen = false
    private val voiceEngine = VoiceAssistantSession.engine
    private lateinit var db: Db
    private lateinit var body: LinearLayout
    private lateinit var contactResults: LinearLayout
    private val green = 0xFF176B50.toInt()
    
override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    db = Db(this)

    window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
    window.statusBarColor = 0xFF10382D.toInt()
    window.navigationBarColor = 0xFF10382D.toInt()

    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(16, 16, 16, 12)
        setBackgroundColor(0xFFF3F6F4.toInt())
    }

    val header = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(18, 18, 18, 18)
        setBackground(
            android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF174D3C.toInt())
                cornerRadius = 22f
            }
        )
    }

    header.addView(TextView(this).apply {
        text = "حسابداری حرفه‌ای من"
        textSize = 23f
        setTextColor(0xFFFFFFFF.toInt())
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.RIGHT
    })

    header.addView(TextView(this).apply {
        text = "مدیریت هوشمند امور مالی و حسابداری"
        textSize = 13f
        setTextColor(0xFFE0EDE7.toInt())
        gravity = Gravity.RIGHT
        setPadding(0, 8, 0, 0)
    })
    header.addView(Button(this).apply {
        text = "🎙 دستیار صوتی"
        isAllCaps = false
        setOnClickListener { startVoiceInput(null) }
    })
    handsFreeButton = Button(this).apply {
        isAllCaps = false
        text = "مکالمه پیوسته: خاموش"
        setOnClickListener {
            handsFreeEnabled = !handsFreeEnabled
            updateHandsFreeButton()
            if (handsFreeEnabled) beginHandsFreeListening(showMessage = true)
            else {
                offlineSpeech.stopListening()
                systemTts?.stop()
                toast("مکالمه پیوسته خاموش شد.")
            }
        }
    }
    header.addView(handsFreeButton)

    root.addView(
        header,
        LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = 14
        }
    )

    body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(2, 4, 2, 16)
    }

    root.addView(
        ScrollView(this).apply {
            isFillViewport = true
            addView(body)
        },
        LinearLayout.LayoutParams(-1, 0, 1f)
    )

    setContentView(root)
    offlineSpeech = OfflinePersianSpeech(
        this,
        onText = { spoken ->
            val target = pendingVoiceField
            pendingVoiceField = null
            if (target != null) target.setText(spoken) else handleAssistantUtterance(spoken)
        },
        onFailure = { message ->
            pendingVoiceField = null
            toast(message)
            // Recover from transient recognizer errors only when hands-free was explicitly enabled.
            // Do not loop on permission, model-loading, or recognizer-initialization failures.
            val permanentSetupFailure = message.contains("اجازهٔ ضبط صدا") ||
                message.startsWith("مدل فارسی آفلاین آماده نشد") ||
                message.startsWith("شروع تشخیص گفتار ممکن نشد")
            if (handsFreeEnabled && assistantForeground && !permanentSetupFailure) {
                voiceHandler.postDelayed({ resumeHandsFreeAfterReply() }, 1200L)
            }
        },
        onListeningTimeout = {
            if (handsFreeEnabled && assistantForeground) beginHandsFreeListening(showMessage = false)
        }
    )
    systemTts = TextToSpeech(this) { status ->
        if (status == TextToSpeech.SUCCESS) {
            try {
                systemTts?.setLanguage(Locale("fa", "IR"))
                val offlinePersianVoice = systemTts?.voices
                    ?.filter { it.locale.language == "fa" && !it.isNetworkConnectionRequired }
                    ?.maxByOrNull { it.quality }
                persianTtsReady = offlinePersianVoice != null
                if (offlinePersianVoice != null) systemTts?.voice = offlinePersianVoice
                systemTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) { voiceHandler.post { resumeHandsFreeAfterReply() } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { voiceHandler.post { resumeHandsFreeAfterReply() } }
                    override fun onError(utteranceId: String?, errorCode: Int) { voiceHandler.post { resumeHandsFreeAfterReply() } }
                })
            } catch (_: Exception) { persianTtsReady = false }
        } else persianTtsReady = false
    }
    home()
    enforcePinIfConfigured()
    // Keep startup silent: initialize and use Persian TTS only after an explicit voice action.
}

    

private fun formatGrouped(value: Long): String = String.format(Locale.US, "%,d", value)
private fun normalizedNumericInput(value: String): String = value.trim().map { ch ->
    when (ch) {
        in '۰'..'۹' -> ('0'.code + (ch - '۰')).toChar()
        in '٠'..'٩' -> ('0'.code + (ch - '٠')).toChar()
        '٫' -> '.'
        else -> ch
    }
}.joinToString("").replace(",", "").replace("٬", "").replace("،", "").replace(" ", "")

private fun parseLongField(value: String): Long? =
    normalizedNumericInput(value).toLongOrNull()

private fun parseDoubleField(value: String): Double? =
    normalizedNumericInput(value).toDoubleOrNull()


private fun txt(
    s: String,
    size: Int = 15,
    bold: Boolean = false
) = TextView(this).apply {
    text = s
    textSize = size.toFloat()
    gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
    layoutDirection = View.LAYOUT_DIRECTION_RTL
    setPadding(16, 14, 16, 14)
    setLineSpacing(3f, 1f)
    if (bold) {
        setTextColor(0xFF174D3C.toInt())
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFFE7F1EB.toInt())
            cornerRadius = 16f
        }
    } else {
        setTextColor(0xFF34483E.toInt())
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFFFFFFFF.toInt())
            cornerRadius = 14f
            setStroke(1, 0xFFE3EBE5.toInt())
        }
    }
}

private fun btn(s: String, f: () -> Unit) {
    val danger = s.contains("حذف") || s.contains("ابطال")
    val button = Button(this).apply {
        text = s
        isAllCaps = false
        textSize = 14f
        setTextColor(if (danger) 0xFFB3263E.toInt() else 0xFF175B43.toInt())
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(14, 12, 14, 12)
        minHeight = 54
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(if (danger) 0xFFFFEEF0.toInt() else 0xFFE5F1E9.toInt())
            cornerRadius = 16f
            setStroke(1, if (danger) 0xFFF3C8CF.toInt() else 0xFFD4E5D9.toInt())
        }
        elevation = 1.5f
        setOnClickListener { f() }
    }
    body.addView(button, LinearLayout.LayoutParams(-1, -2).apply {
        bottomMargin = 9
    })
}

private fun field(h: String) = EditText(this).apply {
    hint = h
    val mic = MicDrawable()
    setCompoundDrawablesWithIntrinsicBounds(null, null, mic, null)
    compoundDrawablePadding = 10
    setOnTouchListener { _, event ->
        if (event.action == MotionEvent.ACTION_UP &&
            event.x >= width - paddingRight - mic.intrinsicWidth - compoundDrawablePadding) {
            startVoiceInput(this)
            true
        } else false
    }
    setOnLongClickListener {
        startVoiceInput(this)
        true
    }
    textSize = 15f
    setTextColor(0xFF19372D.toInt())
    setHintTextColor(0xFF82938A.toInt())
    setPadding(16, 13, 16, 13)
    minHeight = 54
    gravity = Gravity.RIGHT
    layoutDirection = View.LAYOUT_DIRECTION_RTL
    background = android.graphics.drawable.GradientDrawable().apply {
        setColor(0xFFFFFFFF.toInt())
        cornerRadius = 14f
        setStroke(1, 0xFFD7E4DB.toInt())
    }
}

private fun ask(title: String, hints: List<String>, done: (List<String>) -> Unit) {
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(18, 12, 18, 12)
        setBackgroundColor(0xFFF3F7F5.toInt())
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    val inputs = hints.map { hint ->
        field(hint).also { edit ->
            box.addView(edit, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = 12
            })
        }
    }

    val dialog = AlertDialog.Builder(this)
        .setTitle(title)
        .setView(box)
        .setPositiveButton("ذخیره") { _, _ ->
            done(inputs.map { it.text.toString().trim() })
        }
        .setNegativeButton("انصراف", null)
        .create()

    dialog.setOnShowListener {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setTextColor(0xFF2196F3.toInt())
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            .setTextColor(0xFFE85D75.toInt())
    }

    dialog.show()
}
    private fun rows(sql:String, render:(Cursor)->String) {
        val c=db.readableDatabase.rawQuery(sql,null)
        while(c.moveToNext()) {
            val content = render(c)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 14, 16, 14)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFFFFFFFF.toInt())
                    cornerRadius = 18f
                    setStroke(1, 0xFFDCE9E1.toInt())
                }
                elevation = 2f
            }
            card.addView(TextView(this).apply {
                text = content
                textSize = 14f
                setTextColor(0xFF40564A.toInt())
                gravity = Gravity.RIGHT
                textDirection = View.TEXT_DIRECTION_RTL
                setLineSpacing(3f, 1.05f)
            })
            body.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = 10
            })
        }
        c.close()
    }
    
private fun home() {
    // Dashboard presentation refresh; existing navigation and accounting data remain intact.
    body.removeAllViews()
    val d = db.readableDatabase
    fun sum(q: String): Long = d.rawQuery(q, null).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    val tabs = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    fun tab(label: String, action: () -> Unit, selected: Boolean = false) {
        val b = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 12f
            setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(if (selected) Color.WHITE else 0xFF59645E.toInt())
            setPadding(5, 14, 5, 14)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (selected) 0xFF1674C5.toInt() else 0xFFF4F5F4.toInt())
                setStroke(1, 0xFFE0E5E2.toInt())
            }
            setOnClickListener { action() }
        }
        tabs.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
    }
    tab("گزارش‌ها", ::reports)
    tab("اقساط", ::installments)
    tab("چک‌ها", ::checks)
    tab("درآمدها", { home() }, true)
    tab("هزینه‌ها", ::cash)
    body.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })

    fun cell(parent: LinearLayout, value: String, weight: Float, color: Int, bold: Boolean = false) {
        parent.addView(TextView(this).apply {
            text = value
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(color)
            if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 2
            setPadding(2, 7, 2, 7)
        }, LinearLayout.LayoutParams(0, -2, weight))
    }
    val table = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFFFFFFFF.toInt())
            cornerRadius = 12f
            setStroke(1, 0xFFE0E5E2.toInt())
        }
    }
    val header = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(4, 4, 4, 4)
        setBackgroundColor(0xFFF4F5F4.toInt())
    }
    cell(header, "تاریخ", 1.05f, 0xFF1976C8.toInt(), true)
    cell(header, "حساب", 0.9f, 0xFF1976C8.toInt(), true)
    cell(header, "دسته‌بندی", 1.25f, 0xFF1976C8.toInt(), true)
    cell(header, "مبلغ (ریال)", 1.2f, 0xFF1976C8.toInt(), true)
    table.addView(header)

    val records = mutableListOf<Array<String>>()
    d.rawQuery(
        "SELECT COALESCE(created,''),COALESCE(party,''),COALESCE(title,''),amount FROM cash WHERE kind='درآمد' ORDER BY id DESC LIMIT 10",
        null
    ).use { c ->
        while (c.moveToNext()) {
            val date = c.getString(0).take(10).replace('-', '/')
            records.add(arrayOf(date, c.getString(1).ifBlank { "—" }, c.getString(2), formatGrouped(c.getLong(3))))
        }
    }
    if (records.isEmpty()) {
        table.addView(TextView(this).apply {
            text = "هنوز درآمدی ثبت نشده است"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFF78837D.toInt())
            setPadding(12, 30, 12, 30)
        })
    } else {
        records.forEachIndexed { index, values ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(4, 3, 4, 3)
                setBackgroundColor(if (index % 2 == 0) 0xFFFFFFFF.toInt() else 0xFFF5F5F5.toInt())
            }
            cell(row, values[0], 1.05f, 0xFF5F6662.toInt())
            cell(row, values[1], 0.9f, 0xFF5F6662.toInt())
            cell(row, values[2], 1.25f, 0xFF5F6662.toInt())
            cell(row, values[3], 1.2f, 0xFF15945E.toInt(), true)
            table.addView(row)
            if (index != records.lastIndex) table.addView(View(this).apply { setBackgroundColor(0xFFE7E9E8.toInt()) }, LinearLayout.LayoutParams(-1, 1))
        }
    }
    body.addView(table, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 10 })

    val todayIncome = sum("SELECT COALESCE(SUM(amount),0) FROM cash WHERE kind='درآمد' AND date(created)=date('now','localtime')")
    val footer = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(12, 12, 12, 12)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFF26323C.toInt())
            cornerRadius = 14f
        }
    }
    footer.addView(TextView(this).apply {
        text = "درآمدهای امروز: ${formatGrouped(todayIncome)} ریال"
        textSize = 17f
        gravity = Gravity.RIGHT
        setTextColor(Color.WHITE)
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        setPadding(4, 2, 4, 10)
    })
    val actions = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    fun action(label: String, color: Int, callback: () -> Unit) {
        val b = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(3, 5, 3, 5)
            minHeight = 58
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(color)
                cornerRadius = 10f
            }
            setOnClickListener { callback() }
        }
        actions.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginStart = 3
            marginEnd = 3
        })
    }
    action("ثبت درآمد\nجدید", 0xFF00A968.toInt()) { cash() }
    action("فاکتور فروش\nجدید", 0xFF00A968.toInt()) { invoice("فروش") }
    action("خروجی فایل", 0xFF079DDA.toInt(), ::exportMenu)
    footer.addView(actions)
    body.addView(footer, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 })
}

private fun voiceDraftPanel(title: String, values: List<Pair<String, String>>, current: String, cancel: () -> Unit) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 14, 16, 14)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFFEAF4EF.toInt())
                cornerRadius = 18f
                setStroke(2, 0xFF2E8061.toInt())
            }
        }
        panel.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(0xFF174D3C.toInt())
            gravity = Gravity.RIGHT
        })
        values.forEach { (label, value) ->
            panel.addView(TextView(this).apply {
                text = "$label: ${value.ifBlank { "—" }}"
                textSize = 14f
                setTextColor(0xFF263B32.toInt())
                gravity = Gravity.RIGHT
                setPadding(0, 7, 0, 2)
            })
        }
        panel.addView(TextView(this).apply {
            text = "مرحلهٔ فعلی: $current"
            textSize = 15f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(0xFF00695C.toInt())
            gravity = Gravity.RIGHT
            setPadding(0, 12, 0, 4)
        })
        body.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
        val cancelButton = Button(this).apply {
            text = "لغو ثبت و بازگشت به صفحهٔ اصلی"
            isAllCaps = false
            setOnClickListener { cancel() }
        }
        body.addView(cancelButton, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
    }

    private fun items() {
        body.removeAllViews(); body.addView(txt("کالاها و موجودی",20,true))
        voiceEngine.itemDraft?.let { d ->
            val current = when (d.step) {
                VoiceConversationEngine.ItemStep.NAME -> "نام کالا"
                VoiceConversationEngine.ItemStep.CODE -> "کد کالا"
                VoiceConversationEngine.ItemStep.BUY_PRICE -> "قیمت خرید"
                VoiceConversationEngine.ItemStep.SELL_PRICE -> "قیمت فروش"
                VoiceConversationEngine.ItemStep.STOCK -> "موجودی اولیه"
                VoiceConversationEngine.ItemStep.UNIT -> "واحد کالا"
                VoiceConversationEngine.ItemStep.CONFIRMATION -> "بررسی و تأیید نهایی"
            }
            voiceDraftPanel("فرم ثبت کالا — اطلاعات واردشده", listOf(
                "نام" to (d.name ?: ""), "کد" to (d.code ?: ""),
                "قیمت خرید" to (d.buyPrice?.let { formatGrouped(it) + " ریال" } ?: ""),
                "قیمت فروش" to (d.sellPrice?.let { formatGrouped(it) + " ریال" } ?: ""),
                "موجودی" to (d.stock?.let { java.text.DecimalFormat("#,##0.###").format(it) } ?: ""),
                "واحد" to (d.unit ?: "")
            ), current) {
                voiceEngine.cancelActiveWorkflow()
                val keepHandsFree = handsFreeEnabled
                offlineSpeech.stopListening()
                systemTts?.stop()
                home()
                if (keepHandsFree) {
                    handsFreeEnabled = true
                    updateHandsFreeButton()
                    voiceHandler.postDelayed({ resumeHandsFreeAfterReply() }, 300L)
                }
            }
        }
        btn("افزودن کالا"){ask("کالای جدید",listOf("نام کالا","کد کالا","قیمت خرید به ریال","قیمت فروش به ریال","موجودی اولیه","واحد")){v->
            val buy = parseLongField(v[2])
            val sell = parseLongField(v[3])
            val stock = parseDoubleField(v[4])
            if (v[0].isBlank() || buy == null || sell == null || stock == null || buy < 0 || sell < 0 || !stock.isFinite() || stock < 0) {
                toast("نام، قیمت‌ها و موجودی را با مقادیر معتبر و غیرمنفی وارد کنید")
                return@ask
            }
            val itemName = v[0].trim()
            val itemCode = v[1].trim()
            val duplicate = db.readableDatabase.rawQuery(
                "SELECT 1 FROM items WHERE lower(trim(name))=lower(trim(?)) OR (?<>'' AND trim(COALESCE(code,''))=trim(?)) LIMIT 1",
                arrayOf(itemName, itemCode, itemCode)
            ).use { it.moveToFirst() }
            if (duplicate) {
                toast("کالایی با همین نام یا کد از قبل ثبت شده است")
                return@ask
            }
            try {
                db.writableDatabase.execSQL(
                    "INSERT INTO items(name,code,buy,sell,stock,unit,avg_cost) VALUES(?,?,?,?,?,?,?)",
                    arrayOf(itemName,itemCode.ifBlank { null },buy,sell,stock,v[5].ifBlank{"عدد"},buy.toDouble())
                )
                toast("کالا ثبت شد")
                items()
            } catch (e: Exception) {
                toast("ثبت کالا انجام نشد: ${e.message ?: "خطای نامشخص"}")
            }
        }}
        val itemRows=mutableListOf<Triple<Long,String,Boolean>>()
        db.readableDatabase.rawQuery("SELECT id,name,active FROM items ORDER BY active DESC,name",null).use{c->while(c.moveToNext())itemRows.add(Triple(c.getLong(0),c.getString(1),c.getInt(2)==1))}
        for ((id,name,isActive) in itemRows) {
            val details=db.readableDatabase.rawQuery("SELECT code,buy,sell,stock,unit,avg_cost FROM items WHERE id=?",arrayOf(id.toString())).use{c->if(c.moveToFirst())"کد ${c.getString(0)?.takeIf { it.isNotBlank() } ?: "ندارد"} | شناسه $id | $name | موجودی ${java.text.DecimalFormat("#,##0.###").format(c.getDouble(3))} ${c.getString(4)} | خرید ${formatGrouped(c.getLong(1))} ریال | فروش ${formatGrouped(c.getLong(2))} ریال | میانگین بهای تمام‌شده ${formatGrouped(c.getDouble(5).toLong())} ریال" else name}
            
val itemCard = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(16, 14, 16, 14)
    background = android.graphics.drawable.GradientDrawable().apply {
        setColor(0xFFFFFFFF.toInt())
        cornerRadius = 20f
        setStroke(2, 0xFFDCE9E1.toInt())
    }
    elevation = 3f
}

itemCard.addView(TextView(this).apply {
    text = "${if (isActive) "📦" else "⏸"} $name${if (isActive) "" else " (غیرفعال)"}"
    textSize = 17f
    setTypeface(Typeface.DEFAULT, Typeface.BOLD)
    setTextColor(0xFF174D3C.toInt())
    gravity = Gravity.RIGHT
})

itemCard.addView(TextView(this).apply {
    text = details
    textSize = 13f
    setTextColor(0xFF52665B.toInt())
    gravity = Gravity.RIGHT
    setPadding(0, 10, 0, 4)
    layoutDirection = View.LAYOUT_DIRECTION_RTL
})

body.addView(
    itemCard,
    LinearLayout.LayoutParams(-1, -2).apply {
        bottomMargin = 10
    }
)

            btn("ویرایش / حذف کالا: $name") {
                AlertDialog.Builder(this).setTitle(name).setItems(arrayOf("ویرایش اطلاعات", "حذف کالا", if (isActive) "غیرفعال‌سازی کالا" else "فعال‌سازی کالا")){_,choice->
                    if(choice==0) {
                        val current=db.readableDatabase.rawQuery("SELECT name,code,buy,sell,stock,unit FROM items WHERE id=?",arrayOf(id.toString())).use{c->if(c.moveToFirst())listOf(c.getString(0),c.getString(1)?:"",formatGrouped(c.getLong(2)),formatGrouped(c.getLong(3)),java.text.DecimalFormat("#,##0.###").format(c.getDouble(4)),c.getString(5)?:"عدد") else emptyList()}
                        if(current.size==6) {
                            val box=LinearLayout(this).apply{orientation=1;setPadding(18,4,18,4)}
                            val labels=listOf("نام","کد","قیمت خرید (ریال)","قیمت فروش (ریال)","موجودی فعلی (فقط‌خواندنی؛ تغییر موجودی باید با گردش انبار ثبت شود)","واحد")
                            val fields=labels.mapIndexed{i,label->field(label).also{it.setText(current[i]);if(i==4){it.isEnabled=false;it.isFocusable=false;it.isClickable=false};box.addView(it,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=8})}}
                            // Keep all six fields reachable on smaller screens and when the keyboard is open.
                            val editScroll=ScrollView(this).apply {
                                isFillViewport=true
                                addView(box)
                            }
                            val editDialog = AlertDialog.Builder(this)
                                .setTitle("ویرایش کالا")
                                .setView(editScroll)
                                .setPositiveButton("ذخیره", null)
                                .setNegativeButton("انصراف", null)
                                .create()
                            editDialog.setOnShowListener {
                                editDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                                    val v=fields.map{it.text.toString().trim()}
                                    val b=parseLongField(v[2]); val sell=parseLongField(v[3])
                                    if(v[0].isBlank()||b==null||sell==null||b<0||sell<0){
                                        toast("نام و قیمت‌های کالا باید معتبر و غیرمنفی باشند")
                                        return@setOnClickListener
                                    }
                                    val itemName = v[0].trim()
                                    val itemCode = v[1].trim()
                                    val duplicate = db.readableDatabase.rawQuery(
                                        "SELECT 1 FROM items WHERE id<>? AND (lower(trim(name))=lower(trim(?)) OR (?<>'' AND trim(COALESCE(code,''))=trim(?))) LIMIT 1",
                                        arrayOf(id.toString(), itemName, itemCode, itemCode)
                                    ).use { it.moveToFirst() }
                                    if (duplicate) {
                                        toast("کالای دیگری با همین نام یا کد وجود دارد")
                                        return@setOnClickListener
                                    }
                                    try {
                                        db.writableDatabase.execSQL(
                                            "UPDATE items SET name=?,code=?,buy=?,sell=?,unit=? WHERE id=?",
                                            arrayOf(itemName,itemCode.ifBlank { null },b,sell,v[5].ifBlank{"عدد"},id)
                                        )
                                        toast("اطلاعات کالا ویرایش شد")
                                        editDialog.dismiss()
                                        items()
                                    } catch(e:Exception) {
                                        toast("ویرایش انجام نشد: ${e.message ?: "خطای نامشخص"}")
                                    }
                                }
                            }
                            editDialog.show()
                        }
                    } else if (choice==1) {
                        val stock=db.readableDatabase.rawQuery("SELECT stock FROM items WHERE id=?",arrayOf(id.toString())).use{c->if(c.moveToFirst())c.getDouble(0) else 0.0}
                        val used=db.readableDatabase.rawQuery("SELECT COUNT(*) FROM invoice_lines WHERE item_id=?",arrayOf(id.toString())).use{c->if(c.moveToFirst())c.getLong(0) else 0L}
                        if(stock!=0.0||used>0) {
                            AlertDialog.Builder(this)
                                .setTitle("امکان حذف کالا نیست")
                                .setMessage("این کالا موجودی غیرصفر یا سابقهٔ فاکتور دارد. برای حفظ موجودی و سوابق حسابداری، حذف مستقیم آن مجاز نیست.")
                                .setPositiveButton("متوجه شدم",null)
                                .show()
                        } else {
                            AlertDialog.Builder(this)
                                .setTitle("حذف کالا")
                                .setMessage("کالای «$name» حذف شود؟ این کار فقط برای کالایی ممکن است که موجودی و سابقهٔ فاکتور نداشته باشد.")
                                .setNegativeButton("انصراف",null)
                                .setPositiveButton("حذف") { _, _ ->
                                    try {
                                        // Recheck stock and invoice history atomically at deletion time;
                                        // the item may have been used after the confirmation dialog opened.
                                        val deleted=db.writableDatabase.delete(
                                            "items",
                                            "id=? AND stock=0 AND NOT EXISTS (SELECT 1 FROM invoice_lines WHERE invoice_lines.item_id=items.id)",
                                            arrayOf(id.toString())
                                        )
                                        if(deleted>0) {
                                            toast("کالا حذف شد")
                                            items()
                                        } else {
                                            toast("حذف انجام نشد؛ کالا موجودی یا سابقهٔ فاکتور دارد یا دیگر وجود ندارد")
                                        }
                                    } catch(e:Exception) {
                                        toast("حذف انجام نشد: ${e.message ?: "خطای نامشخص"}")
                                    }
                                }
                                .show()
                        }
                    } else {
                        val newActive = if (isActive) 0 else 1
                        val label = if (isActive) "غیرفعال" else "فعال"
                        AlertDialog.Builder(this)
                            .setTitle(if (isActive) "غیرفعال‌سازی کالا" else "فعال‌سازی کالا")
                            .setMessage("کالای «$name» $label شود؟ سوابق و موجودی آن حفظ می‌شود.")
                            .setNegativeButton("انصراف", null)
                            .setPositiveButton(if (isActive) "غیرفعال‌سازی" else "فعال‌سازی") { _, _ ->
                                try {
                                    val changed = db.writableDatabase.update(
                                        "items",
                                        android.content.ContentValues().apply { put("active", newActive) },
                                        "id=? AND active=?",
                                        arrayOf(id.toString(), if (isActive) "1" else "0")
                                    )
                                    if (changed > 0) toast("وضعیت کالا تغییر کرد") else toast("وضعیت کالا تغییر نکرد؛ دوباره فهرست را بررسی کن")
                                    items()
                                } catch (e: Exception) {
                                    toast("تغییر وضعیت انجام نشد: ${e.message ?: "خطای نامشخص"}")
                                }
                            }.show()
                    }
                }.show()
            }
        }
        btn("بازگشت",::home)
    }
    private fun contacts() {
        body.removeAllViews(); body.addView(txt("مخاطبین",20,true))
        voiceEngine.contactDraft?.let { d ->
            val current = when (d.step) {
                VoiceConversationEngine.ContactStep.NAME -> "نام مخاطب"
                VoiceConversationEngine.ContactStep.PHONE -> "شماره تماس"
                VoiceConversationEngine.ContactStep.ADDRESS -> "نشانی"
                VoiceConversationEngine.ContactStep.KIND -> "نوع مخاطب"
                VoiceConversationEngine.ContactStep.CONFIRMATION -> "بررسی و تأیید نهایی"
            }
            voiceDraftPanel("فرم ثبت مخاطب — اطلاعات واردشده", listOf(
                "نام" to (d.name ?: ""), "تلفن" to (d.phone ?: ""),
                "نشانی" to (d.address ?: ""), "نوع" to (d.kind ?: "")
            ), current) {
                voiceEngine.cancelActiveWorkflow()
                val keepHandsFree = handsFreeEnabled
                offlineSpeech.stopListening()
                systemTts?.stop()
                home()
                if (keepHandsFree) {
                    handsFreeEnabled = true
                    updateHandsFreeButton()
                    voiceHandler.postDelayed({ resumeHandsFreeAfterReply() }, 300L)
                }
            }
        }
        btn("افزودن مخاطب"){ask("مخاطب جدید",listOf("نام شخص یا شرکت","شماره تماس","نشانی","نوع: مشتری / فروشنده / هر دو")){v->
            if(v[0].isNotBlank()) db.writableDatabase.execSQL("INSERT INTO contacts(name,phone,address,kind) VALUES(?,?,?,?)",v.toTypedArray())
            contacts()
        }}
        val search=field("جستجوی نام"); body.addView(search)
        btn("جستجو"){ showContactResults(search.text.toString()) }
        contactResults = LinearLayout(this).apply { orientation = 1 }
        body.addView(contactResults)
        showContactResults("")
        btn("مدیریت / ویرایش / حذف مخاطب") {
            val contactRows=mutableListOf<Pair<Long,String>>()
            db.readableDatabase.rawQuery("SELECT id,name FROM contacts ORDER BY name",null).use{c->while(c.moveToNext())contactRows.add(Pair(c.getLong(0),c.getString(1)))}
            if(contactRows.isEmpty()){toast("مخاطبی ثبت نشده است");return@btn}
            AlertDialog.Builder(this).setTitle("انتخاب مخاطب").setItems(contactRows.map{it.second}.toTypedArray()){_,which->
                val (id,name)=contactRows[which]
                AlertDialog.Builder(this).setTitle(name).setItems(arrayOf("ویرایش", "حذف")){_,action->
                    if(action==0){
                        val current=db.readableDatabase.rawQuery("SELECT name,phone,address,kind FROM contacts WHERE id=?",arrayOf(id.toString())).use{c->if(c.moveToFirst())listOf(c.getString(0),c.getString(1)?:"",c.getString(2)?:"",c.getString(3)?:"")else emptyList()}
                        if(current.size==4){val box=LinearLayout(this).apply{orientation=1;setPadding(18,4,18,4)};val f=listOf("نام","تلفن","نشانی","نوع").mapIndexed{i,h->field(h).also{it.setText(current[i]);box.addView(it)}}
                            AlertDialog.Builder(this).setTitle("ویرایش مخاطب").setView(box).setPositiveButton("ذخیره"){_,_->if(f[0].text.isNullOrBlank())toast("نام الزامی است")else{db.writableDatabase.execSQL("UPDATE contacts SET name=?,phone=?,address=?,kind=? WHERE id=?",arrayOf(f[0].text.toString(),f[1].text.toString(),f[2].text.toString(),f[3].text.toString(),id));contacts()}}.setNegativeButton("انصراف",null).show()}
                    } else {
                        AlertDialog.Builder(this).setMessage("مخاطب حذف شود؟ سوابق فاکتورها به صورت متن حفظ می‌شوند.").setPositiveButton("حذف"){_,_->db.writableDatabase.delete("contacts","id=?",arrayOf(id.toString()));contacts()}.setNegativeButton("انصراف",null).show()
                    }
                }.show()
            }.show()
        }
        btn("بازگشت",::home)
    }
    private fun showContactResults(term:String) {
        contactResults.removeAllViews()
        val c=db.readableDatabase.rawQuery("SELECT id,name,phone,kind FROM contacts WHERE name LIKE ? ORDER BY name",arrayOf("%$term%"))
        
while (c.moveToNext()) {
    val contactCard = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(16, 14, 16, 14)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFFFFFFFF.toInt())
            cornerRadius = 19f
            setStroke(2, 0xFFE0EAE4.toInt())
        }
        elevation = 3f
    }

    contactCard.addView(TextView(this).apply {
        text = "👤 ${c.getString(1)}"
        textSize = 17f
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        setTextColor(0xFF174D3C.toInt())
        gravity = Gravity.RIGHT
    })

    contactCard.addView(TextView(this).apply {
        text = "شماره تماس: ${c.getString(2) ?: "ثبت نشده"}"
        textSize = 14f
        setTextColor(0xFF52665B.toInt())
        gravity = Gravity.RIGHT
        setPadding(0, 8, 0, 4)
    })

    contactCard.addView(TextView(this).apply {
        text = "نوع مخاطب: ${c.getString(3) ?: "نامشخص"}  |  کد: ${c.getLong(0)}"
        textSize = 13f
        setTextColor(0xFF607D8B.toInt())
        gravity = Gravity.RIGHT
    })

    contactResults.addView(
        contactCard,
        LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = 10
        }
    )
}

        if (contactResults.childCount == 0) contactResults.addView(txt("موردی پیدا نشد"))
    }
    private data class InvoiceLine(val itemId:Long, val name:String, val qty:Double, val price:Long) {
        val total:Long get() = BigDecimal.valueOf(qty)
            .multiply(BigDecimal.valueOf(price))
            .setScale(0, RoundingMode.DOWN)
            .longValueExact()
    }

    private fun invoice(kind:String) {
        val d=db.writableDatabase
        val available=mutableListOf<Triple<Long,String,Double>>()
        d.rawQuery("SELECT id,name,stock FROM items WHERE active=1 ORDER BY name",null).use { c ->
            while(c.moveToNext()) available.add(Triple(c.getLong(0),c.getString(1),c.getDouble(2)))
        }
        if(available.isEmpty()) {
            AlertDialog.Builder(this).setMessage("ابتدا کالا ثبت کن.").setPositiveButton("باشه",null).show()
            return
        }
        ask("ثبت فاکتور $kind",listOf("نام مشتری / خریدار","روش تسویه (نقدی یا اعتباری)","تاریخ فاکتور (مثلاً ۱۴۰۵/۰۹/۱۲)","توضیحات فاکتور")){ party ->
            val checked=BooleanArray(available.size)
            AlertDialog.Builder(this).setTitle("انتخاب کالاها (امکان انتخاب چند کالا)")
                .setMultiChoiceItems(available.map{it.second}.toTypedArray(),checked){_,which,isChecked->checked[which]=isChecked}
                .setPositiveButton("ادامه"){_,_->
                    val selected=available.indices.filter{checked[it]}.map{available[it]}
                    if(selected.isEmpty()){toast("حداقل یک کالا انتخاب کن");return@setPositiveButton}
                    val lines=mutableListOf<InvoiceLine>()
                    fun enterLine(index:Int) {
                        if(index>=selected.size) {
                            val total = try {
                                lines.fold(0L) { acc, line -> Math.addExact(acc, line.total) }
                            } catch (_: ArithmeticException) {
                                toast("مبلغ کل فاکتور بیش از حد مجاز است")
                                return
                            }
                            d.beginTransaction()
                            try {
                                var invoiceCogsTotal = 0L
                                val header=android.content.ContentValues().apply {
                                    put("kind",kind); put("party",party[0]); put("total",total); put("payment_method",if(party.getOrNull(1)?.contains("نقد") == true) "نقدی" else "اعتباری")
                                }
                                val invoiceId=d.insertOrThrow("invoices",null,header)
                                for(line in lines) {
                                    val values=android.content.ContentValues().apply {
                                        put("invoice_id",invoiceId); put("item_id",line.itemId)
                                        put("item_name",line.name); put("qty",line.qty)
                                        put("price",line.price); put("line_total",line.total)
                                    }
                                    val oldStock = d.rawQuery("SELECT stock,avg_cost,active FROM items WHERE id=?", arrayOf(line.itemId.toString())).use { c ->
                                        if (c.moveToFirst()) {
                                            if (c.getInt(2) != 1) throw IllegalStateException("کالای «${line.name}» غیرفعال شده است")
                                            Pair(c.getDouble(0), c.getDouble(1))
                                        } else throw IllegalStateException("کالای «${line.name}» دیگر وجود ندارد")
                                    }
                                    val unitCost = if (kind == "فروش") oldStock.second.toLong().coerceAtLeast(0L) else line.price
                                    values.put("unit_cost", unitCost)
                                    values.put("cogs_total", if (kind == "فروش") BigDecimal.valueOf(line.qty).multiply(BigDecimal.valueOf(unitCost)).setScale(0, RoundingMode.HALF_UP).longValueExact() else 0L)
                                    d.insertOrThrow("invoice_lines",null,values)
                                    if (kind == "فروش") invoiceCogsTotal = Math.addExact(invoiceCogsTotal, values.getAsLong("cogs_total") ?: 0L)
                                    if (kind == "خرید") {
                                        val newStock = oldStock.first + line.qty
                                        val newAverage = if (newStock > 0.0) ((oldStock.first * oldStock.second) + (line.qty * line.price.toDouble())) / newStock else line.price.toDouble()
                                        d.execSQL("UPDATE items SET stock=?,avg_cost=? WHERE id=?", arrayOf(newStock, newAverage, line.itemId))
                                    } else {
                                        val changed = d.compileStatement(
                                            "UPDATE items SET stock=stock-? WHERE id=? AND stock>=?"
                                        ).run {
                                            bindDouble(1, line.qty)
                                            bindLong(2, line.itemId)
                                            bindDouble(3, line.qty)
                                            executeUpdateDelete()
                                        }
                                        if (changed != 1) throw IllegalStateException("موجودی ${line.name} کافی نیست")
                                    }
                                }
                                postInvoiceJournal(d, invoiceId, kind, total, invoiceCogsTotal, party[0], if(party.getOrNull(1)?.contains("نقد") == true) "نقدی" else "اعتباری")
                                d.setTransactionSuccessful()
                                toast("فاکتور $kind با ${lines.size} قلم ثبت شد؛ مبلغ $total ریال")
                            } catch(e:Exception) {
                                toast("ثبت فاکتور انجام نشد: ${e.message ?: "خطای نامشخص"}")
                            } finally { d.endTransaction() }
                            home()
                            return
                        }
                        val item=selected[index]
                        val defaultPrice=d.rawQuery("SELECT "+(if(kind=="خرید")"buy" else "sell")+" FROM items WHERE id=?",arrayOf(item.first.toString())).use{c->if(c.moveToFirst())c.getLong(0).toString() else "0"}
                        ask("ردیف ${index+1}: ${item.second}",listOf("تعداد (موجودی فعلی: ${item.third})","قیمت واحد به ریال (پیشنهادی: $defaultPrice)")){v->
                            val qty=v[0].toDoubleOrNull()?:0.0
                            val price=v[1].toLongOrNull()?:-1L
                            val lineTotal=qty*price.toDouble()
                            if(!qty.isFinite() || qty<=0 || BigDecimal.valueOf(qty).scale().coerceAtLeast(0)>3 || price<0 || !lineTotal.isFinite()) {
                                toast("تعداد (حداکثر سه رقم اعشار) و قیمت را درست وارد کن")
                                return@ask
                            }
                            val line = try { InvoiceLine(item.first,item.second,qty,price).also { it.total } }
                                catch (_: ArithmeticException) {
                                    toast("مبلغ این ردیف بیش از حد مجاز است")
                                    return@ask
                                }
                            if(kind=="فروش" && qty>item.third) {toast("موجودی ${item.second} کافی نیست");return@ask}
                            lines.add(line)
                            enterLine(index+1)
                        }
                    }
                    enterLine(0)
                }
                .setNegativeButton("انصراف", null)
.show()
.also { dialog ->
    dialog.window?.setBackgroundDrawable(
        android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFFF3F7F5.toInt())
                        cornerRadius = 22f
        }
    )
    dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        .setTextColor(0xFF2196F3.toInt())
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        .setTextColor(0xFFE85D75.toInt())
    }
}
}

    private fun saveVoiceCheckDraft(draft: VoiceConversationEngine.CheckDraft) {
        val kind = draft.kind?.trim().orEmpty()
        val party = draft.party?.trim().orEmpty()
        val amount = draft.amount
        val due = draft.due?.trim().orEmpty()
        if (kind !in listOf("دریافتی", "پرداختی") || party.isBlank() || amount == null || amount <= 0L || due.isBlank()) {
            assistantReply("اطلاعات چک کامل یا معتبر نیست؛ چیزی ثبت نشد.")
            return
        }
        val database = db.writableDatabase
        try {
            database.beginTransaction()
            val values = android.content.ContentValues().apply {
                put("kind", kind); put("party", party); put("number", draft.number)
                put("amount", amount); put("due", due); put("status", "در انتظار")
            }
            val checkId = database.insertOrThrow("checks", null, values)
            postCheckJournal(database, checkId, "ISSUED",
                if (kind == "دریافتی") 1202 else 2101,
                if (kind == "دریافتی") 1201 else 2102,
                amount, "ثبت چک $kind شماره ${draft.number} برای $party")
            database.setTransactionSuccessful()
            voiceEngine.clear()
            checks()
            assistantReply("چک $kind به نام $party با مبلغ $amount ریال و سررسید $due ثبت شد.")
        } catch (e: Exception) {
            assistantReply("ثبت چک انجام نشد: ${e.message ?: "خطای پایگاه داده"}")
        } finally {
            if (database.inTransaction()) database.endTransaction()
        }
    }

    /** Persists a single-item voice invoice after explicit confirmation. */
    private fun showVoiceBankConfirmation() {
        val d = voiceEngine.bankDraft ?: return
        assistantReply(voiceEngine.bankPreview(d))
    }

    private fun saveVoiceBankDraft(draft: VoiceConversationEngine.BankDraft) {
        val database = db.writableDatabase
        try {
            when (draft.action) {
                VoiceConversationEngine.BankAction.ACCOUNT -> {
                    val bank = draft.bankName?.trim().orEmpty()
                    val title = draft.accountTitle?.trim().orEmpty()
                    val opening = draft.openingBalance
                    if (bank.isBlank() || title.isBlank() || opening == null || opening < 0L) {
                        assistantReply("اطلاعات حساب بانکی کامل نیست؛ ثبت انجام نشد.")
                        return
                    }
                    val duplicate = database.rawQuery("SELECT 1 FROM bank_accounts WHERE lower(trim(title))=lower(trim(?)) LIMIT 1", arrayOf(title)).use { it.moveToFirst() }
                    if (duplicate) { assistantReply("عنوان حساب تکراری است؛ با فرمان برو عنوان حساب آن را اصلاح کن."); return }
                    database.execSQL("INSERT INTO bank_accounts(bank_name,title,account_number,opening_balance,balance) VALUES(?,?,?,?,?)", arrayOf(bank,title,draft.accountNumber,opening,opening))
                    voiceEngine.clear()
                    bankAccounts()
                    assistantReply("حساب بانکی $title ثبت شد.")
                }
                VoiceConversationEngine.BankAction.DEPOSIT, VoiceConversationEngine.BankAction.WITHDRAW -> {
                    val title = draft.accountTitle?.trim().orEmpty()
                    val amount = draft.amount
                    if (title.isBlank() || amount == null || amount <= 0L) { assistantReply("اطلاعات تراکنش بانکی کامل نیست."); return }
                    val account = database.rawQuery("SELECT id,balance FROM bank_accounts WHERE title=?", arrayOf(title)).use { cur -> if (cur.moveToFirst()) Pair(cur.getLong(0),cur.getLong(1)) else null }
                    if (account == null) { assistantReply("حساب بانکی با این عنوان پیدا نشد؛ عنوان را اصلاح کن."); return }
                    val isDeposit = draft.action == VoiceConversationEngine.BankAction.DEPOSIT
                    if (!isDeposit && account.second < amount) { assistantReply("موجودی حساب برای برداشت کافی نیست؛ تراکنش ثبت نشد."); return }
                    database.beginTransaction()
                    try {
                        val delta = if (isDeposit) amount else -amount
                        database.execSQL("UPDATE bank_accounts SET balance=balance+? WHERE id=?", arrayOf(delta,account.first))
                        database.execSQL("INSERT INTO bank_transactions(account_id,kind,amount,description) VALUES(?,?,?,?)", arrayOf(account.first,if(isDeposit)"واریز" else "برداشت",amount,draft.description ?: "تراکنش بانکی"))
                        database.setTransactionSuccessful()
                    } finally { database.endTransaction() }
                    voiceEngine.clear()
                    bankAccounts()
                    assistantReply(if(isDeposit) "واریز $amount ریال به $title ثبت شد." else "برداشت $amount ریال از $title ثبت شد.")
                }
                VoiceConversationEngine.BankAction.TRANSFER -> {
                    val sourceTitle = draft.sourceAccount?.trim().orEmpty()
                    val destinationTitle = draft.destinationAccount?.trim().orEmpty()
                    val amount = draft.amount
                    if (sourceTitle.isBlank() || destinationTitle.isBlank() || sourceTitle == destinationTitle || amount == null || amount <= 0L) {
                        assistantReply("اطلاعات انتقال بانکی معتبر نیست.")
                        return
                    }
                    val source = database.rawQuery("SELECT id,balance FROM bank_accounts WHERE title=?", arrayOf(sourceTitle)).use { cur -> if(cur.moveToFirst()) Pair(cur.getLong(0),cur.getLong(1)) else null }
                    val destination = database.rawQuery("SELECT id FROM bank_accounts WHERE title=?", arrayOf(destinationTitle)).use { cur -> if(cur.moveToFirst()) cur.getLong(0) else null }
                    if (source == null || destination == null || source.first == destination) { assistantReply("حساب مبدأ یا مقصد پیدا نشد."); return }
                    if (source.second < amount) { assistantReply("موجودی حساب مبدأ کافی نیست؛ انتقال انجام نشد."); return }
                    database.beginTransaction()
                    try {
                        database.execSQL("UPDATE bank_accounts SET balance=balance-? WHERE id=?", arrayOf(amount,source.first))
                        database.execSQL("UPDATE bank_accounts SET balance=balance+? WHERE id=?", arrayOf(amount,destination))
                        database.execSQL("INSERT INTO bank_transactions(account_id,kind,amount,description,party) VALUES(?,?,?,?,?)", arrayOf(source.first,"انتقال",amount,draft.description ?: "انتقال بانکی",destinationTitle))
                        database.execSQL("INSERT INTO bank_transactions(account_id,kind,amount,description,party) VALUES(?,?,?,?,?)", arrayOf(destination,"دریافت انتقال",amount,draft.description ?: "انتقال بانکی",sourceTitle))
                        database.setTransactionSuccessful()
                    } finally { database.endTransaction() }
                    voiceEngine.clear()
                    bankAccounts()
                    assistantReply("انتقال $amount ریال از $sourceTitle به $destinationTitle ثبت شد.")
                }
            }
        } catch (exception: Exception) {
            assistantReply("ثبت عملیات بانکی انجام نشد: ${exception.message ?: "خطای نامشخص"}")
        }
    }

    private fun showVoiceItemConfirmation() {
        val d=voiceEngine.itemDraft ?: return
        val name=d.name?.trim().orEmpty(); val buy=d.buyPrice; val sell=d.sellPrice; val stock=d.stock
        if(name.isBlank()||buy==null||sell==null||stock==null) { assistantReply("اطلاعات کالا کامل نیست."); return }
        val duplicate=db.readableDatabase.rawQuery(
            "SELECT name FROM items WHERE lower(trim(name))=lower(trim(?)) OR (? IS NOT NULL AND trim(?)<>'' AND trim(code)=trim(?)) LIMIT 1",
            arrayOf(name,d.code,d.code,d.code)
        ).use { it.moveToFirst() }
        if(duplicate) { assistantReply("کالایی با همین نام یا کد از قبل وجود دارد؛ اطلاعات را اصلاح کن."); return }
        val preview="نام: $name\nکد: ${d.code ?: "ندارد"}\nقیمت خرید: ${formatGrouped(buy)} ریال\nقیمت فروش: ${formatGrouped(sell)} ریال\nموجودی: ${java.text.DecimalFormat("#,##0.###").format(stock)} ${d.unit ?: "عدد"}"
        voiceConfirmationDialogOpen = true
        val dialog = AlertDialog.Builder(this).setTitle("تأیید ثبت کالا").setMessage(preview)
            .setPositiveButton("تأیید و ذخیره") { _, _ ->
                try {
                    db.writableDatabase.execSQL("INSERT INTO items(name,code,buy,sell,stock,unit,avg_cost) VALUES(?,?,?,?,?,?,?)",
                        arrayOf(name,d.code,buy,sell,stock,d.unit ?: "عدد",buy.toDouble()))
                    voiceEngine.clear()
                    assistantReply("کالای $name ثبت شد.")
                    items()
                } catch(e:Exception) { assistantReply("ثبت کالا انجام نشد: ${e.message ?: "خطای نامشخص"}") }
            }.setNegativeButton("اصلاح",null).create()
        dialog.setOnDismissListener {
            voiceConfirmationDialogOpen = false
            if (handsFreeEnabled && assistantForeground) beginHandsFreeListening(showMessage = false)
        }
        dialog.show()
    }

    private fun saveVoiceInvoice(draft: VoiceConversationEngine.Draft) {
        val party = draft.customer?.trim().orEmpty()
        val itemName = draft.item?.trim().orEmpty()
        val qty = draft.quantity
        val price = draft.unitPrice
        val total = draft.total()
        if (party.isBlank() || itemName.isBlank() || qty == null || price == null || total == null) {
            assistantReply("اطلاعات پیش‌نویس کامل یا معتبر نیست؛ فاکتور ثبت نشد.")
            return
        }
        val kind = if (draft.kind == VoiceConversationEngine.Kind.SALE) "فروش" else "خرید"
        val d = db.writableDatabase
        val matches = mutableListOf<Triple<Long, String, Pair<Double, Double>>>()
        d.rawQuery("SELECT id,name,stock,avg_cost FROM items WHERE active=1 ORDER BY name", null).use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1)
                if (voiceEngine.normalize(name) == voiceEngine.normalize(itemName)) {
                    matches.add(Triple(c.getLong(0), name, Pair(c.getDouble(2), c.getDouble(3))))
                }
            }
        }
        if (matches.size != 1) {
            assistantReply(if (matches.isEmpty()) "کالای «$itemName» در فهرست کالاها پیدا نشد؛ فاکتور ثبت نشد."
                else "نام کالا تکراری است؛ فاکتور را از فرم معمولی ثبت کن.")
            return
        }
        val item = matches.single()
        if (kind == "فروش" && qty > item.third.first) {
            assistantReply("موجودی ${item.second} کافی نیست؛ موجودی فعلی ${item.third.first} است.")
            return
        }
        val payment = draft.payment ?: "نامشخص"
        val dueText = draft.dueDays?.let { "، مهلت $it روز" } ?: ""
        val preview = "نوع: فاکتور $kind\nطرف حساب: $party\nکالا: ${item.second}\nتعداد: $qty\nقیمت واحد: $price ریال\nجمع: $total ریال\nپرداخت: $payment$dueText\n\nبا تأیید شما فاکتور در پایگاه داده ثبت و موجودی کالا به‌روزرسانی می‌شود."
        AlertDialog.Builder(this).setTitle("تأیید نهایی فاکتور صوتی").setMessage(preview)
            .setPositiveButton("تأیید و ثبت") { _, _ ->
                d.beginTransaction()
                try {
                    val current = d.rawQuery("SELECT stock,avg_cost,active FROM items WHERE id=?", arrayOf(item.first.toString())).use { c ->
                        if (c.moveToFirst()) {
                            if (c.getInt(2) != 1) throw IllegalStateException("این کالا غیرفعال شده است")
                            Pair(c.getDouble(0), c.getDouble(1))
                        } else throw IllegalStateException("کالا دیگر در دسترس نیست")
                    }
                    if (kind == "فروش" && qty > current.first) throw IllegalStateException("موجودی کالا کافی نیست")
                    val header = android.content.ContentValues().apply {
                        put("kind", kind); put("party", party); put("total", total); put("payment_method", payment)
                        if (draft.phone != null) put("party_phone", draft.phone)
                        if (draft.dueDays != null) put("due_days", draft.dueDays)
                    }
                    val invoiceId = d.insertOrThrow("invoices", null, header)
                    val unitCost = if (kind == "فروش") current.second.toLong().coerceAtLeast(0L) else price
                    val cogs = if (kind == "فروش") BigDecimal.valueOf(qty).multiply(BigDecimal.valueOf(unitCost))
                        .setScale(0, RoundingMode.HALF_UP).longValueExact() else 0L
                    val line = android.content.ContentValues().apply {
                        put("invoice_id", invoiceId); put("item_id", item.first); put("item_name", item.second)
                        put("qty", qty); put("price", price); put("line_total", total)
                        put("unit_cost", unitCost); put("cogs_total", cogs)
                    }
                    d.insertOrThrow("invoice_lines", null, line)
                    postInvoiceJournal(d, invoiceId, kind, total, cogs, party, payment)
                    if (payment == "نقدی") {
                        d.execSQL("INSERT INTO cash(kind,title,party,amount) VALUES(?,?,NULL,?)",
                            arrayOf(if (kind == "فروش") "درآمد" else "هزینه", "پرداخت نقدی فاکتور #$invoiceId", total))
                        d.execSQL("INSERT INTO invoice_settlements(invoice_id,amount,method,description) VALUES(?,?,?,?)",
                            arrayOf(invoiceId, total, "نقدی", "پرداخت هنگام صدور فاکتور"))
                    }
                    if (kind == "خرید") {
                        val newStock = current.first + qty
                        val newAverage = if (newStock > 0.0) ((current.first * current.second) + (qty * price.toDouble())) / newStock else price.toDouble()
                        d.execSQL("UPDATE items SET stock=?,avg_cost=? WHERE id=?", arrayOf(newStock, newAverage, item.first))
                    } else {
                        val changed = d.compileStatement("UPDATE items SET stock=stock-? WHERE id=? AND stock>=?").run {
                            bindDouble(1, qty); bindLong(2, item.first); bindDouble(3, qty); executeUpdateDelete()
                        }
                        if (changed != 1) throw IllegalStateException("موجودی کالا تغییر کرده و کافی نیست")
                    }
                    d.setTransactionSuccessful()
                    voiceEngine.clear()
                    assistantReply("فاکتور $kind شماره $invoiceId با مبلغ $total ریال ثبت شد.")
                    home()
                } catch (e: Exception) {
                    assistantReply("ثبت فاکتور انجام نشد: " + (e.message ?: "خطای نامشخص"))
                } finally { d.endTransaction() }
            }.setNegativeButton("بازگشت و اصلاح", null).show()
    }

private fun invoiceHistory() {
        body.removeAllViews(); body.addView(txt("سوابق فاکتورها",20,true))
        btn("ثبت دریافت / پرداخت فاکتور", ::invoiceSettlements)
        rows("SELECT id,kind,COALESCE(party,''),total,created,payment_method,due_days,party_phone FROM invoices ORDER BY id DESC") {
    val due = if (it.isNull(6)) "" else "\nمهلت پرداخت: ${it.getInt(6)} روز"
    val phone = if (it.isNull(7)) "" else "\nتلفن: ${it.getString(7)}"
    "🧾 فاکتور شماره ${it.getLong(0)}\nنوع: ${it.getString(1)}\nطرف حساب: ${it.getString(2)}$phone\nمبلغ: ${it.getLong(3)} ریال\nپرداخت: ${it.getString(5)}$due\nتاریخ: ${it.getString(4)}"
        }
        btn("ابطال فاکتور با اصلاح موجودی") {
            ask("ابطال فاکتور", listOf("شماره فاکتور")) { v ->
                val id = v[0].toLongOrNull()
                if (id == null || id <= 0L) { toast("شماره فاکتور معتبر نیست"); return@ask }
                val d = db.writableDatabase
                d.beginTransaction()
                try {
                    val header = d.rawQuery("SELECT kind FROM invoices WHERE id=?", arrayOf(id.toString())).use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                    if (header == null) { toast("فاکتور پیدا نشد"); return@ask }
                    val settled = d.rawQuery("SELECT COALESCE(SUM(amount),0) FROM invoice_settlements WHERE invoice_id=?", arrayOf(id.toString())).use { c ->
                        if (c.moveToFirst()) c.getLong(0) else 0L
                    }
                    if (settled > 0L) throw IllegalStateException("برای این فاکتور دریافت یا پرداخت ثبت شده است؛ ابتدا تسویه‌ها را اصلاح کنید")
                    val lines = mutableListOf<Triple<Long, Double, String>>()
                    d.rawQuery("SELECT item_id,qty,item_name FROM invoice_lines WHERE invoice_id=?", arrayOf(id.toString())).use { c ->
                        while (c.moveToNext()) lines.add(Triple(c.getLong(0), c.getDouble(1), c.getString(2)))
                    }
                    for ((itemId, qty, name) in lines) {
                        if (header == "خرید") {
                            val changed = d.compileStatement("UPDATE items SET stock=stock-? WHERE id=? AND stock>=?").run {
                                bindDouble(1, qty); bindLong(2, itemId); bindDouble(3, qty); executeUpdateDelete()
                            }
                            if (changed != 1) throw IllegalStateException("ابطال خرید $name باعث موجودی منفی می‌شود")
                        } else {
                            d.execSQL("UPDATE items SET stock=stock+? WHERE id=?", arrayOf(qty, itemId))
                        }
                    }
                    d.delete("invoices", "id=?", arrayOf(id.toString()))
                    d.delete("invoice_lines", "invoice_id=?", arrayOf(id.toString()))
                    d.setTransactionSuccessful()
                    toast("فاکتور $id با موفقیت باطل شد")
                } catch (e: Exception) {
                    toast("ابطال انجام نشد: ${e.message ?: "خطای نامشخص"}")
                } finally { d.endTransaction() }
                invoiceHistory()
            }
        }
        btn("بازگشت",::home)
    }

    private fun cash() {
        AlertDialog.Builder(this).setTitle("نوع تراکنش").setItems(arrayOf("درآمد","هزینه")){_,i->
            val kind=if(i==0)"درآمد" else "هزینه"
            ask("ثبت $kind",listOf("شرح","نام طرف حساب (اختیاری)","مبلغ به ریال")){v->
                val n=v[2].toLongOrNull()
                if(v[0].isBlank() || n == null || n <= 0L) { toast("شرح و مبلغ مثبت معتبر را وارد کنید"); return@ask }
                db.writableDatabase.execSQL("INSERT INTO cash(kind,title,party,amount) VALUES(?,?,?,?)",arrayOf(kind,v[0],v[1],n))
                toast("$kind ثبت شد");home()
            }
        }.show()
    }
    private fun bankAccounts() {
        body.removeAllViews()
        body.addView(txt("حساب‌های بانکی و گردش حساب", 20, true))
        voiceEngine.bankDraft?.let { d ->
            val current = when (d.step) {
                VoiceConversationEngine.BankStep.BANK_NAME -> "نام بانک"
                VoiceConversationEngine.BankStep.ACCOUNT_TITLE, VoiceConversationEngine.BankStep.ACCOUNT -> "عنوان حساب"
                VoiceConversationEngine.BankStep.ACCOUNT_NUMBER -> "شماره حساب"
                VoiceConversationEngine.BankStep.OPENING_BALANCE -> "موجودی افتتاحیه"
                VoiceConversationEngine.BankStep.SOURCE_ACCOUNT -> "حساب مبدأ"
                VoiceConversationEngine.BankStep.DESTINATION_ACCOUNT -> "حساب مقصد"
                VoiceConversationEngine.BankStep.AMOUNT -> "مبلغ"
                VoiceConversationEngine.BankStep.DESCRIPTION -> "شرح تراکنش"
                VoiceConversationEngine.BankStep.CONFIRMATION -> "بررسی و تأیید نهایی"
            }
            voiceDraftPanel("فرم عملیات بانکی — اطلاعات واردشده", listOf(
                "بانک" to (d.bankName ?: ""), "عنوان حساب" to (d.accountTitle ?: ""),
                "شماره حساب" to (d.accountNumber ?: ""),
                "موجودی افتتاحیه" to (d.openingBalance?.toString() ?: ""),
                "حساب مبدأ" to (d.sourceAccount ?: ""), "حساب مقصد" to (d.destinationAccount ?: ""),
                "مبلغ" to (d.amount?.toString() ?: ""), "شرح" to (d.description ?: "")
            ), current) {
                voiceEngine.cancelActiveWorkflow()
                val keepHandsFree = handsFreeEnabled
                offlineSpeech.stopListening()
                systemTts?.stop()
                home()
                if (keepHandsFree) {
                    handsFreeEnabled = true
                    updateHandsFreeButton()
                    voiceHandler.postDelayed({ resumeHandsFreeAfterReply() }, 300L)
                }
            }
        }
        body.addView(txt("اطلاعات حساب‌ها و تراکنش‌ها فقط در پایگاه داده محلی برنامه نگهداری می‌شود.", 13))

        btn("افزودن حساب بانکی") {
            ask("حساب بانکی جدید", listOf("نام بانک", "عنوان دلخواه حساب", "شماره حساب (اختیاری)", "موجودی افتتاحیه به ریال")) { v ->
                val opening = v[3].toLongOrNull()
                if (v[0].isBlank() || v[1].isBlank() || opening == null || opening < 0L) {
                    toast("نام بانک، عنوان حساب و موجودی غیرمنفی معتبر لازم است")
                    return@ask
                }
                try {
                    db.writableDatabase.execSQL(
                        "INSERT INTO bank_accounts(bank_name,title,account_number,opening_balance,balance) VALUES(?,?,?,?,?)",
                        arrayOf(v[0].trim(), v[1].trim(), v[2].trim().ifBlank { null }, opening, opening)
                    )
                    toast("حساب بانکی ثبت شد")
                    bankAccounts()
                } catch (_: Exception) {
                    toast("عنوان حساب تکراری است یا اطلاعات قابل ثبت نیست")
                }
            }
        }

        btn("ثبت واریز یا برداشت") {
            val rows = mutableListOf<Pair<Long, String>>()
            db.readableDatabase.rawQuery("SELECT id,title FROM bank_accounts ORDER BY title", null).use { cur ->
                while (cur.moveToNext()) rows.add(Pair(cur.getLong(0), cur.getString(1)))
            }
            if (rows.isEmpty()) { toast("ابتدا یک حساب بانکی اضافه کن"); return@btn }
            AlertDialog.Builder(this).setTitle("انتخاب حساب").setItems(rows.map { it.second }.toTypedArray()) { _, index ->
                val (accountId, accountTitle) = rows[index]
                AlertDialog.Builder(this).setTitle("نوع تراکنش").setItems(arrayOf("واریز", "برداشت")) { _, kindIndex ->
                    val kind = if (kindIndex == 0) "واریز" else "برداشت"
                    ask("$kind از/به $accountTitle", listOf("مبلغ به ریال", "شرح تراکنش", "طرف حساب (اختیاری)")) { values ->
                        val amount = values[0].toLongOrNull()
                        if (amount == null || amount <= 0L || values[1].isBlank()) {
                            toast("مبلغ مثبت و شرح تراکنش لازم است")
                            return@ask
                        }
                        val database = db.writableDatabase
                        database.beginTransaction()
                        try {
                            val current = database.rawQuery("SELECT balance FROM bank_accounts WHERE id=?", arrayOf(accountId.toString())).use { cur ->
                                if (cur.moveToFirst()) cur.getLong(0) else null
                            }
                            if (current == null || (kind == "برداشت" && current < amount)) {
                                toast("حساب پیدا نشد یا موجودی برای برداشت کافی نیست")
                                return@ask
                            }
                            val delta = if (kind == "واریز") amount else -amount
                            database.execSQL("UPDATE bank_accounts SET balance=balance+? WHERE id=?", arrayOf(delta, accountId))
                            database.execSQL(
                                "INSERT INTO bank_transactions(account_id,kind,amount,description,party) VALUES(?,?,?,?,?)",
                                arrayOf(accountId, kind, amount, values[1].trim(), values[2].trim())
                            )
                            database.setTransactionSuccessful()
                            toast("$kind بانکی ثبت شد")
                        } finally {
                            database.endTransaction()
                        }
                        bankAccounts()
                    }
                }.show()
            }.show()
        }

        btn("انتقال وجه بین حساب‌ها") {
            ask("انتقال بین حساب‌های بانکی", listOf("عنوان حساب مبدأ", "عنوان حساب مقصد", "مبلغ به ریال", "شرح (اختیاری)")) { values ->
                val amount = values[2].toLongOrNull()
                if (values[0].isBlank() || values[1].isBlank() || values[0].trim() == values[1].trim() || amount == null || amount <= 0L) {
                    toast("حساب‌های متفاوت و مبلغ مثبت معتبر وارد کن")
                    return@ask
                }
                val database = db.writableDatabase
                fun accountId(title: String): Pair<Long, Long>? =
                    database.rawQuery("SELECT id,balance FROM bank_accounts WHERE title=?", arrayOf(title.trim())).use { cur ->
                        if (cur.moveToFirst()) Pair(cur.getLong(0), cur.getLong(1)) else null
                    }
                val source = accountId(values[0])
                val destination = accountId(values[1])
                if (source == null || destination == null || source.first == destination.first) {
                    toast("حساب مبدأ یا مقصد پیدا نشد")
                    return@ask
                }
                if (source.second < amount) {
                    toast("موجودی حساب مبدأ کافی نیست")
                    return@ask
                }
                database.beginTransaction()
                try {
                    database.execSQL("UPDATE bank_accounts SET balance=balance-? WHERE id=?", arrayOf(amount, source.first))
                    database.execSQL("UPDATE bank_accounts SET balance=balance+? WHERE id=?", arrayOf(amount, destination.first))
                    database.execSQL(
                        "INSERT INTO bank_transactions(account_id,kind,amount,description,party) VALUES(?,?,?,?,?)",
                        arrayOf(source.first, "انتقال", amount, values[3].ifBlank { "انتقال به ${values[1]}" }, values[1].trim())
                    )
                    database.execSQL(
                        "INSERT INTO bank_transactions(account_id,kind,amount,description,party) VALUES(?,?,?,?,?)",
                        arrayOf(destination.first, "دریافت انتقال", amount, values[3].ifBlank { "انتقال از ${values[0]}" }, values[0].trim())
                    )
                    database.setTransactionSuccessful()
                    toast("انتقال وجه ثبت شد")
                } finally {
                    database.endTransaction()
                }
                bankAccounts()
            }
        }

        val rows = mutableListOf<Triple<Long, String, String>>()
        db.readableDatabase.rawQuery("SELECT id,bank_name,title FROM bank_accounts ORDER BY title", null).use { cur ->
            while (cur.moveToNext()) rows.add(Triple(cur.getLong(0), cur.getString(1), cur.getString(2)))
        }
        if (rows.isEmpty()) body.addView(txt("هنوز حساب بانکی ثبت نشده است."))
        for ((id, bank, title) in rows) {
            val details = db.readableDatabase.rawQuery(
                "SELECT account_number,balance,opening_balance FROM bank_accounts WHERE id=?",
                arrayOf(id.toString())
            ).use { cur ->
                if (cur.moveToFirst()) "شماره: ${cur.getString(0) ?: "ثبت نشده"} | موجودی: ${cur.getLong(1)} ریال | افتتاحیه: ${cur.getLong(2)} ریال" else ""
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12, 12, 12, 12)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFFFFFFFF.toInt())
                    cornerRadius = 18f
                    setStroke(1, 0xFFE0E9E3.toInt())
                }
            }
            card.addView(txt("🏦 $title", 16, true))
            card.addView(txt(bank, 13))
            card.addView(txt(details, 14))
            val historyButton = Button(this).apply {
                text = "مشاهده گردش حساب"
                isAllCaps = false
                textSize = 14f
                setTextColor(0xFF175B43.toInt())
                typeface = Typeface.DEFAULT_BOLD
                minHeight = 50
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFFE5F1E9.toInt())
                    cornerRadius = 14f
                    setStroke(1, 0xFFD4E5D9.toInt())
                }
                setOnClickListener { bankTransactions(id, title) }
            }
            card.addView(historyButton, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = 8
            })
            body.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = 12
            })
        }
        btn("بازگشت", ::home)
    }

    private fun bankTransactions(accountId: Long, title: String) {
        body.removeAllViews()
        body.addView(txt("گردش حساب $title", 20, true))
        db.readableDatabase.rawQuery(
            "SELECT kind,amount,description,party,created FROM bank_transactions WHERE account_id=? ORDER BY id DESC LIMIT 100",
            arrayOf(accountId.toString())
        ).use { cur ->
            if (!cur.moveToFirst()) body.addView(txt("تراکنشی ثبت نشده است"))
            else do {
                body.addView(txt(
                    "${cur.getString(0)} | ${cur.getLong(1)} ریال\n${cur.getString(2) ?: ""}\nطرف حساب: ${cur.getString(3) ?: "—"} | ${cur.getString(4)}",
                    14
                ))
            } while (cur.moveToNext())
        }
        btn("بازگشت به حساب‌ها", ::bankAccounts)
    }

    private fun checks() {
        body.removeAllViews(); body.addView(txt("مدیریت چک‌ها",20,true))
        btn("ثبت چک") { ask("چک جدید", listOf("دریافتی یا پرداختی", "نام طرف حساب", "شماره چک", "مبلغ به ریال", "تاریخ سررسید")) { v ->
            val kind = v[0].trim()
            val party = v[1].trim()
            val amount = v[3].toLongOrNull()
            if (kind !in listOf("دریافتی", "پرداختی") || party.isBlank() || amount == null || amount <= 0L || v[4].isBlank()) {
                toast("نوع چک، طرف حساب، مبلغ مثبت و سررسید معتبر لازم است"); return@ask
            }
            val database = db.writableDatabase
            try {
                database.beginTransaction()
                val values = android.content.ContentValues().apply {
                    put("kind", kind); put("party", party); put("number", v[2].trim())
                    put("amount", amount); put("due", v[4].trim()); put("status", "در انتظار")
                }
                val checkId = database.insertOrThrow("checks", null, values)
                postCheckJournal(database, checkId, "ISSUED",
                    if (kind == "دریافتی") 1202 else 2101,
                    if (kind == "دریافتی") 1201 else 2102,
                    amount, "ثبت چک $kind شماره ${v[2].trim()} برای $party")
                database.setTransactionSuccessful()
                checks()
            } catch (e: Exception) {
                toast("ثبت چک انجام نشد: ${e.message ?: "خطای پایگاه داده"}")
            } finally {
                if (database.inTransaction()) database.endTransaction()
            }
        } }
        val cursor = db.readableDatabase.rawQuery("SELECT c.id,c.kind,c.party,c.number,c.amount,c.due,c.status,COALESCE(ba.title,'') FROM checks c LEFT JOIN bank_accounts ba ON ba.id=c.bank_account_id ORDER BY c.due,c.id",null)
        while(cursor.moveToNext()) {
            val id = cursor.getLong(0)
            val kind = cursor.getString(1)
            val party = cursor.getString(2)
            val number = cursor.getString(3)
            val amount = cursor.getLong(4)
            val due = cursor.getString(5)
            val status = cursor.getString(6)
            val bankTitle = cursor.getString(7) ?: ""
            val checkCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 14, 16, 14)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFFFFFFFF.toInt())
                    cornerRadius = 18f
                    setStroke(1, 0xFFDCE9E1.toInt())
                }
                elevation = 2f
            }
            checkCard.addView(TextView(this).apply {
                text = "چک شماره $id | $number"
                textSize = 16f
                setTextColor(0xFF174D3C.toInt())
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.RIGHT
            })
            checkCard.addView(TextView(this).apply {
                text = "$kind | $party\\nمبلغ: $amount ریال\\nسررسید: $due\\nوضعیت: $status" + if (bankTitle.isNotBlank()) "\\nحساب بانکی: $bankTitle" else ""
                textSize = 14f
                setTextColor(0xFF40564A.toInt())
                gravity = Gravity.RIGHT
                setPadding(0, 8, 0, 0)
                setLineSpacing(3f, 1.05f)
            })
            body.addView(checkCard, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = 10
            })
            if (status == "در انتظار") {
                btn("تغییر وضعیت چک #$id") {
                    val states = if (kind == "دریافتی") arrayOf("وصول‌شده", "برگشتی", "لغوشده")
                                 else arrayOf("پرداخت‌شده", "برگشتی", "لغوشده")
                    AlertDialog.Builder(this).setTitle("وضعیت نهایی چک").setItems(states) { _, which ->
                        val nextStatus = states[which]
                        if (nextStatus == "وصول‌شده" || nextStatus == "پرداخت‌شده") {
                            val accounts = mutableListOf<Pair<Long, String>>()
                            db.readableDatabase.rawQuery("SELECT id,title FROM bank_accounts ORDER BY title", null).use { ac ->
                                while (ac.moveToNext()) accounts.add(ac.getLong(0) to ac.getString(1))
                            }
                            if (accounts.isEmpty()) {
                                toast("برای وصول یا پرداخت چک، ابتدا یک حساب بانکی ثبت کن")
                            } else {
                                AlertDialog.Builder(this).setTitle("انتخاب حساب بانکی").setItems(accounts.map { it.second }.toTypedArray()) { _, index ->
                                    updateCheckStatus(id, nextStatus, accounts[index].first)
                                }.setNegativeButton("انصراف", null).show()
                            }
                        } else {
                            updateCheckStatus(id, nextStatus, null)
                        }
                    }.show()
                }
            }
        }
        cursor.close()
        btn("بازگشت",::home)
    }
    private fun updateCheckStatus(checkId: Long, nextStatus: String, bankAccountId: Long?) {
        val database = db.writableDatabase
        try {
            database.beginTransaction()
            val current = database.rawQuery("SELECT kind,party,amount,status FROM checks WHERE id=?", arrayOf(checkId.toString())).use { cur ->
                if (cur.moveToFirst()) arrayOf(cur.getString(0), cur.getString(1), cur.getLong(2).toString(), cur.getString(3)) else null
            } ?: throw IllegalStateException("چک پیدا نشد")
            if (current[3] != "در انتظار") throw IllegalStateException("وضعیت چک قبلاً نهایی شده است")
            val kind = current[0]; val party = current[1]; val amount = current[2].toLong()
            postCheckJournal(database, checkId, "ISSUED", if (kind == "دریافتی") 1202 else 2101, if (kind == "دریافتی") 1201 else 2102, amount, "ثبت چک $kind شماره $checkId برای $party")
            when (nextStatus) {
                "وصول‌شده", "پرداخت‌شده" -> {
                    val accountId = bankAccountId ?: throw IllegalArgumentException("حساب بانکی انتخاب نشده است")
                    val balance = database.rawQuery("SELECT balance FROM bank_accounts WHERE id=?", arrayOf(accountId.toString())).use { cur -> if (cur.moveToFirst()) cur.getLong(0) else throw IllegalStateException("حساب بانکی پیدا نشد") }
                    if (nextStatus == "پرداخت‌شده" && balance < amount) throw IllegalStateException("موجودی حساب بانکی برای پرداخت چک کافی نیست")
                    val delta = if (nextStatus == "وصول‌شده") amount else -amount
                    database.execSQL("UPDATE bank_accounts SET balance=balance+? WHERE id=?", arrayOf(delta, accountId))
                    database.execSQL("INSERT INTO bank_transactions(account_id,kind,amount,description,party) VALUES(?,?,?,?,?)", arrayOf(accountId, if (nextStatus == "وصول‌شده") "واریز" else "برداشت", amount, "چک شماره $checkId - $nextStatus", party))
                    if (nextStatus == "وصول‌شده") postCheckJournal(database, checkId, "CLEARED", 1102, 1202, amount, "وصول چک دریافتی #$checkId از $party")
                    else postCheckJournal(database, checkId, "CLEARED", 2102, 1102, amount, "پرداخت چک #$checkId به $party")
                }
                "برگشتی", "لغوشده" -> {
                    val debit = if (kind == "دریافتی") 1201 else 2102
                    val credit = if (kind == "دریافتی") 1202 else 2101
                    postCheckJournal(database, checkId, "REVERSED", debit, credit, amount, (if (nextStatus == "برگشتی") "برگشت" else "ابطال") + " چک #$checkId ($party)")
                }
                else -> throw IllegalArgumentException("وضعیت چک معتبر نیست")
            }
            val values = android.content.ContentValues().apply { put("status", nextStatus); if (bankAccountId != null) put("bank_account_id", bankAccountId) }
            val changed = database.update("checks", values, "id=? AND status='در انتظار'", arrayOf(checkId.toString()))
            if (changed != 1) throw IllegalStateException("وضعیت چک تغییر کرده است؛ دوباره بررسی کن")
            database.setTransactionSuccessful()
            checks()
        } catch (e: Exception) {
            toast("تغییر وضعیت ثبت نشد: ${e.message ?: "خطای نامشخص"}")
        } finally {
            if (database.inTransaction()) database.endTransaction()
        }
    }
    private fun installments() {
        body.removeAllViews(); body.addView(txt("مدیریت اقساط و پرداخت‌ها",20,true))
        btn("ثبت قسط") { ask("قسط جدید", listOf("عنوان / طرف حساب", "مبلغ به ریال", "تاریخ سررسید")) { v ->
            val amount=v[1].toLongOrNull()
            if(v[0].isBlank() || amount==null || amount<=0 || v[2].isBlank()) { toast("اطلاعات قسط معتبر نیست"); return@ask }
            db.writableDatabase.execSQL("INSERT INTO installments(title,amount,due) VALUES(?,?,?)",arrayOf(v[0],amount,v[2])); installments()
        } }
        val c=db.readableDatabase.rawQuery("SELECT id,title,amount,due,paid_amount,status FROM installments ORDER BY due,id",null)
        while(c.moveToNext()) {
            val id=c.getLong(0); val title=c.getString(1); val amount=c.getLong(2); val paid=c.getLong(4); val remaining=(amount-paid).coerceAtLeast(0)
            val installmentCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 14, 16, 14)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFFFFFFFF.toInt())
                    cornerRadius = 18f
                    setStroke(1, 0xFFDCE9E1.toInt())
                }
                elevation = 2f
            }
            installmentCard.addView(TextView(this).apply {
                text = "قسط شماره $id | $title"
                textSize = 16f
                setTextColor(0xFF174D3C.toInt())
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.RIGHT
            })
            installmentCard.addView(TextView(this).apply {
                text = "کل مبلغ: $amount ریال\nپرداخت‌شده: $paid ریال\nمانده: $remaining ریال\nسررسید: ${c.getString(3)}\nوضعیت: ${c.getString(5)}"
                textSize = 14f
                setTextColor(0xFF40564A.toInt())
                gravity = Gravity.RIGHT
                setPadding(0, 8, 0, 8)
                setLineSpacing(3f, 1.05f)
            })
            val progress = if (amount > 0) ((paid.coerceAtLeast(0) * 100L) / amount).coerceIn(0L, 100L).toInt() else 0
            installmentCard.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                this.progress = progress
                progressTintList = android.content.res.ColorStateList.valueOf(0xFF39835F.toInt())
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFFE7EEE9.toInt())
            }, LinearLayout.LayoutParams(-1, 10))
            body.addView(installmentCard, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = 10
            })
            if(remaining>0) btn("ثبت پرداخت برای قسط #$id") { ask("پرداخت قسط",listOf("مبلغ پرداختی (مانده $remaining ریال)")){v->
                val pay=v[0].toLongOrNull()
                if(pay==null || pay<=0 || pay>remaining){toast("مبلغ باید مثبت و حداکثر برابر مانده باشد");return@ask}
                val d=db.writableDatabase; d.beginTransaction()
                try {
                    d.execSQL("INSERT INTO installment_payments(installment_id,amount) VALUES(?,?)",arrayOf(id,pay))
                    d.execSQL("UPDATE installments SET paid_amount=paid_amount+?,status=CASE WHEN paid_amount+?>=amount THEN 'تسویه‌شده' ELSE 'در حال پرداخت' END WHERE id=?",arrayOf(pay,pay,id))
                    d.setTransactionSuccessful(); toast("پرداخت ثبت شد")
                } catch(e:Exception){toast("خطا: ${e.message}")} finally {d.endTransaction()}
                installments()
            } }
            btn("نمایش گردش پرداخت قسط #$id") {
                val history=StringBuilder()
                db.readableDatabase.rawQuery("SELECT amount,paid_at FROM installment_payments WHERE installment_id=? ORDER BY id",arrayOf(id.toString())).use{p->while(p.moveToNext())history.append("${p.getLong(0)} ریال - ${p.getString(1)}\n")}
                AlertDialog.Builder(this).setTitle("پرداخت‌های $title").setMessage(if(history.isEmpty())"پرداختی ثبت نشده" else history.toString()).setPositiveButton("بستن",null).show()
            }
        }
        c.close(); btn("بازگشت",::home)
    }
    private fun pinPrefs() = getSharedPreferences("app_security", MODE_PRIVATE)
    private fun derivePin(pin:String, salt:ByteArray):ByteArray {
        val spec=PBEKeySpec(pin.toCharArray(),salt,120000,256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }
    private fun verifyPin(pin:String):Boolean {
        val saltText=pinPrefs().getString("salt",null) ?: return false
        val hashText=pinPrefs().getString("hash",null) ?: return false
        val salt=Base64.decode(saltText,Base64.NO_WRAP); val expected=Base64.decode(hashText,Base64.NO_WRAP)
        return MessageDigest.isEqual(expected,derivePin(pin,salt))
    }
    private fun storePin(pin:String) {
        val salt=ByteArray(16); SecureRandom().nextBytes(salt); val hash=derivePin(pin,salt)
        pinPrefs().edit().putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP)).putString("hash",Base64.encodeToString(hash,Base64.NO_WRAP)).apply()
    }
    private fun enforcePinIfConfigured() {
        if(pinPrefs().getString("hash",null)==null) return
        val input=EditText(this).apply{hint="رمز ورود";inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD}
        val dialog=AlertDialog.Builder(this).setTitle("قفل حسابداری").setMessage("برای ورود، رمز شش‌رقمی یا بیشتر را وارد کنید.").setView(input).setCancelable(false).setPositiveButton("ورود",null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if(verifyPin(input.text.toString())) dialog.dismiss() else {input.error="رمز نادرست است"}
        } }
        dialog.show()
    }
    private fun securitySettings() {
        val configured=pinPrefs().getString("hash",null)!=null
        if(!configured) { changePinDialog(false); return }
        val old=EditText(this).apply{hint="رمز فعلی";inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD}
        AlertDialog.Builder(this).setTitle("تأیید رمز فعلی").setView(old).setPositiveButton("ادامه"){_,_->
            if(verifyPin(old.text.toString())) changePinDialog(true) else toast("رمز فعلی نادرست است")
        }.setNegativeButton("انصراف",null).show()
    }
    private fun changePinDialog(allowRemove:Boolean) {
        val box=LinearLayout(this).apply{orientation=1;setPadding(18,4,18,4)}
        val pin=EditText(this).apply{hint="رمز جدید (حداقل ۶ رقم)";inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD}
        val confirm=EditText(this).apply{hint="تکرار رمز جدید";inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD}
        box.addView(pin);box.addView(confirm)
        val builder=AlertDialog.Builder(this).setTitle("تنظیم رمز ورود").setView(box).setPositiveButton("ذخیره",null).setNegativeButton("انصراف",null)
        if(allowRemove) builder.setNeutralButton("حذف رمز",null)
        val dialog=builder.create(); dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val a=pin.text.toString(); val b=confirm.text.toString()
                if(a.length<6 || a.any{!it.isDigit()}) {pin.error="حداقل شش رقم وارد کنید";return@setOnClickListener}
                if(a!=b){confirm.error="تکرار رمز مطابقت ندارد";return@setOnClickListener}
                storePin(a);toast("رمز ورود ذخیره شد");dialog.dismiss()
            }
            if(allowRemove) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                pinPrefs().edit().clear().apply();toast("رمز ورود غیرفعال شد");dialog.dismiss()
            }
        };dialog.show()
    }

    private fun reports() {
        body.removeAllViews()
        body.addView(txt("گزارش مالی و سود کالا", 20, true))
        val d = db.readableDatabase
        fun total(q: String) = d.rawQuery(q, null).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        val inc = total("SELECT COALESCE(SUM(amount),0) FROM cash WHERE kind='درآمد'")
        val exp = total("SELECT COALESCE(SUM(amount),0) FROM cash WHERE kind='هزینه'")
        val bankBalance = total("SELECT COALESCE(SUM(balance),0) FROM bank_accounts")
        val buy = total("SELECT COALESCE(SUM(total),0) FROM invoices WHERE kind='خرید'")
        val sell = total("SELECT COALESCE(SUM(total),0) FROM invoices WHERE kind='فروش'")
        val cogs = total("SELECT COALESCE(SUM(cogs_total),0) FROM invoice_lines l JOIN invoices i ON i.id=l.invoice_id WHERE i.kind='فروش'")
        val gross = sell - cogs
        val net = gross + inc - exp

        fun metricCard(label: String, amount: Long, emphasized: Boolean = false) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(18, 14, 18, 14)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (emphasized) 0xFFEAF5EE.toInt() else 0xFFFFFFFF.toInt())
                    cornerRadius = 18f
                    setStroke(1, 0xFFDCE9E1.toInt())
                }
                elevation = 2f
            }
            card.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setTextColor(0xFF52645A.toInt())
            })
            card.addView(TextView(this).apply {
                text = "$amount ریال"
                textSize = if (emphasized) 19f else 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (emphasized) 0xFF176B43.toInt() else 0xFF26352C.toInt())
                setPadding(0, 6, 0, 0)
            })
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
            body.addView(card, params)
        }

        metricCard("درآمدهای متفرقه", inc)
        metricCard("هزینه‌های متفرقه", exp)
        metricCard("موجودی مجموع حساب‌های بانکی", bankBalance)
        metricCard("مجموع خرید کالا", buy)
        metricCard("مجموع فروش کالا", sell)
        metricCard("بهای تمام‌شده کالای فروش‌رفته (میانگین موزون)", cogs)
        metricCard("سود ناخالص فروش کالا", gross, true)
        metricCard("نتیجه عملیاتی ساده (سود ناخالص + درآمد متفرقه - هزینه متفرقه)", net, true)
        body.addView(txt("فاکتورهای ثبت‌شده در نسخه‌های قبلی، بهای تمام‌شده ذخیره‌شده ندارند و در سود ناخالص تاریخی لحاظ نمی‌شوند."))
        body.addView(txt("این گزارش بر مبنای میانگین موزون متحرک محاسبه می‌شود و جایگزین دفاتر قانونی/مالیاتی نیست."))
        btn("مانده طرف‌حساب‌ها", ::partyBalances)
        btn("بازگشت", ::home)
    }

    private fun postInvoiceJournal(database: SQLiteDatabase, invoiceId: Long, kind: String, total: Long, cogsTotal: Long, party: String, paymentMethod: String = "اعتباری") {
        val sourceKey = "INVOICE:$invoiceId"
        val alreadyPosted = database.rawQuery("SELECT 1 FROM journal_entries WHERE source_key=? LIMIT 1", arrayOf(sourceKey)).use { it.moveToFirst() }
        if (alreadyPosted) return
        val isSale = kind == "فروش"
        val paidInCash = paymentMethod == "نقدی"
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        val description = if (isSale) "صدور فاکتور فروش #$invoiceId برای $party" else "صدور فاکتور خرید #$invoiceId از $party"
        val header = android.content.ContentValues().apply { put("entry_date", date); put("description", description); put("status", "POSTED"); put("source_key", sourceKey) }
        val entryId = database.insertOrThrow("journal_entries", null, header)
        fun line(account: Int, debitAmount: Long, creditAmount: Long) {
            val values = android.content.ContentValues().apply { put("entry_id", entryId); put("account_code", account); put("debit", debitAmount); put("credit", creditAmount) }
            database.insertOrThrow("journal_lines", null, values)
        }
        if (isSale) {
            line(if (paidInCash) 1101 else 1201, total, 0L)
            line(4101, 0L, total)
            if (cogsTotal > 0L) { line(5101, cogsTotal, 0L); line(1301, 0L, cogsTotal) }
        } else {
            line(1301, total, 0L)
            line(if (paidInCash) 1101 else 2101, 0L, total)
        }
        val audit = android.content.ContentValues().apply { put("action", "POST_INVOICE"); put("details", "فاکتور $invoiceId، نوع $kind، مبلغ $total، بهای تمام‌شده $cogsTotal ریال") }
        database.insert("accounting_audit", null, audit)
    }

    private fun postCheckJournal(database: SQLiteDatabase, checkId: Long, event: String, debitAccount: Int, creditAccount: Int, amount: Long, description: String) {
        require(amount > 0L) { "مبلغ چک باید مثبت باشد" }
        val sourceKey = "CHECK:$checkId:$event"
        val exists = database.rawQuery("SELECT 1 FROM journal_entries WHERE source_key=? LIMIT 1", arrayOf(sourceKey)).use { it.moveToFirst() }
        if (exists) return
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        val header = android.content.ContentValues().apply {
            put("entry_date", date); put("description", description); put("status", "POSTED"); put("source_key", sourceKey)
        }
        val entryId = database.insertOrThrow("journal_entries", null, header)
        val debit = android.content.ContentValues().apply {
            put("entry_id", entryId); put("account_code", debitAccount); put("debit", amount); put("credit", 0L)
        }
        database.insertOrThrow("journal_lines", null, debit)
        val credit = android.content.ContentValues().apply {
            put("entry_id", entryId); put("account_code", creditAccount); put("debit", 0L); put("credit", amount)
        }
        database.insertOrThrow("journal_lines", null, credit)
        val audit = android.content.ContentValues().apply {
            put("action", "POST_CHECK_$event"); put("details", "چک $checkId، $description، مبلغ $amount ریال")
        }
        database.insertOrThrow("accounting_audit", null, audit)
    }

    private fun postSettlementJournal(database: SQLiteDatabase, settlementId: Long, invoiceId: Long, amount: Long, incoming: Boolean, method: String, party: String) {
        val sourceKey = "INVOICE_SETTLEMENT:$settlementId"
        val alreadyPosted = database.rawQuery("SELECT 1 FROM journal_entries WHERE source_key=? LIMIT 1", arrayOf(sourceKey)).use { it.moveToFirst() }
        if (alreadyPosted) return
        val cashOrBank = if (method == "بانکی") 1102 else 1101
        val debitAccount = if (incoming) cashOrBank else 2101
        val creditAccount = if (incoming) 1201 else cashOrBank
        val entryDate = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        val description = if (incoming) "دریافت بابت فاکتور فروش #$invoiceId از $party" else "پرداخت بابت فاکتور خرید #$invoiceId به $party"
        val entry = android.content.ContentValues().apply { put("entry_date", entryDate); put("description", description); put("status", "POSTED"); put("source_key", sourceKey) }
        val entryId = database.insertOrThrow("journal_entries", null, entry)
        val debit = android.content.ContentValues().apply { put("entry_id", entryId); put("account_code", debitAccount); put("debit", amount); put("credit", 0L) }
        database.insertOrThrow("journal_lines", null, debit)
        val credit = android.content.ContentValues().apply { put("entry_id", entryId); put("account_code", creditAccount); put("debit", 0L); put("credit", amount) }
        database.insertOrThrow("journal_lines", null, credit)
        val audit = android.content.ContentValues().apply { put("action", "POST_INVOICE_SETTLEMENT"); put("details", "تسویه $settlementId، فاکتور $invoiceId، مبلغ $amount ریال") }
        database.insert("accounting_audit", null, audit)
    }
    private fun invoiceSettlements() {
        body.removeAllViews()
        body.addView(txt("دریافت و پرداخت فاکتورها", 20, true))
        body.addView(txt("برای فاکتور فروش، دریافت وجه و برای فاکتور خرید، پرداخت وجه ثبت می‌شود. هر تسویه به همان فاکتور متصل است و مانده آن را کاهش می‌دهد."))
        val d = db.readableDatabase
        val rows = mutableListOf<Triple<Long, String, Long>>()
        d.rawQuery(
            "SELECT i.id, i.kind || ' - ' || COALESCE(i.party,''), i.total-COALESCE((SELECT SUM(s.amount) FROM invoice_settlements s WHERE s.invoice_id=i.id),0) FROM invoices i WHERE i.total>COALESCE((SELECT SUM(s.amount) FROM invoice_settlements s WHERE s.invoice_id=i.id),0) ORDER BY i.id DESC",
            null
        ).use { c -> while (c.moveToNext()) rows.add(Triple(c.getLong(0), c.getString(1), c.getLong(2))) }
        if (rows.isEmpty()) body.addView(txt("فاکتور تسویه‌نشده‌ای وجود ندارد."))
        for ((invoiceId, label, remaining) in rows) {
            val settlementCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 14, 16, 14)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFFFFFFFF.toInt())
                    cornerRadius = 18f
                    setStroke(1, 0xFFDCE9E1.toInt())
                }
                elevation = 2f
            }
            settlementCard.addView(TextView(this).apply {
                text = "فاکتور #$invoiceId"
                textSize = 16f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(0xFF174D3C.toInt())
                gravity = Gravity.RIGHT
            })
            settlementCard.addView(TextView(this).apply {
                text = label
                textSize = 14f
                setTextColor(0xFF52665B.toInt())
                gravity = Gravity.RIGHT
                setPadding(0, 7, 0, 5)
            })
            settlementCard.addView(TextView(this).apply {
                text = "مانده قابل تسویه: ${formatGrouped(remaining)} ریال"
                textSize = 14f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(0xFF176B50.toInt())
                gravity = Gravity.RIGHT
            })
            body.addView(settlementCard, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = 8
            })
            btn("ثبت تسویه فاکتور #$invoiceId") {
                ask("تسویه فاکتور #$invoiceId", listOf("مبلغ به ریال (حداکثر $remaining)", "روش: نقدی یا بانکی", "شرح (اختیاری)")) { values ->
                    val amount = parseLongField(values[0])
                    val method = values[1].trim()
                    if (amount == null || amount <= 0L || amount > remaining || method !in listOf("نقدی", "بانکی")) {
                        toast("مبلغ باید مثبت و حداکثر برابر مانده باشد؛ روش را نقدی یا بانکی وارد کن")
                        return@ask
                    }
                    fun persistSettlement(bankId: Long?) {
                        val writable = db.writableDatabase
                        writable.beginTransaction()
                        try {
                            val invoice = writable.rawQuery("SELECT kind,COALESCE(party,''),total FROM invoices WHERE id=?", arrayOf(invoiceId.toString())).use { c ->
                                if (c.moveToFirst()) Triple(c.getString(0), c.getString(1), c.getLong(2)) else null
                            } ?: throw IllegalStateException("فاکتور دیگر وجود ندارد")
                            val alreadyPaid = writable.rawQuery("SELECT COALESCE(SUM(amount),0) FROM invoice_settlements WHERE invoice_id=?", arrayOf(invoiceId.toString())).use { c ->
                                if (c.moveToFirst()) c.getLong(0) else 0L
                            }
                            val liveRemaining = invoice.third - alreadyPaid
                            if (amount > liveRemaining || liveRemaining <= 0L) throw IllegalStateException("مانده فاکتور تغییر کرده است؛ فهرست را تازه‌سازی کن")
                            val incoming = invoice.first == "فروش"
                            if (method == "بانکی") {
                                val account = writable.rawQuery("SELECT balance,title FROM bank_accounts WHERE id=?", arrayOf(bankId?.toString() ?: "")).use { c ->
                                    if (c.moveToFirst()) Pair(c.getLong(0), c.getString(1)) else null
                                } ?: throw IllegalStateException("حساب بانکی انتخاب‌شده پیدا نشد")
                                if (!incoming && account.first < amount) throw IllegalStateException("موجودی حساب بانکی برای پرداخت کافی نیست")
                                writable.execSQL("UPDATE bank_accounts SET balance=balance+? WHERE id=?", arrayOf(if (incoming) amount else -amount, bankId))
                                writable.execSQL(
                                    "INSERT INTO bank_transactions(account_id,kind,amount,description,party) VALUES(?,?,?,?,?)",
                                    arrayOf(bankId, if (incoming) "واریز" else "برداشت", amount, "تسویه فاکتور #$invoiceId ${values[2].trim()}", invoice.second)
                                )
                            } else {
                                writable.execSQL(
                                    "INSERT INTO cash(kind,title,party,amount) VALUES(?,?,NULL,?)",
                                    arrayOf(if (incoming) "درآمد" else "هزینه", "تسویه فاکتور #$invoiceId ${values[2].trim()}", amount)
                                )
                            }
                            val settlementValues = android.content.ContentValues().apply {
                                put("invoice_id", invoiceId); put("amount", amount); put("method", method)
                                if (bankId != null) put("bank_account_id", bankId)
                                put("description", values[2].trim())
                            }
                            val settlementId = writable.insertOrThrow("invoice_settlements", null, settlementValues)
                            postSettlementJournal(writable, settlementId, invoiceId, amount, incoming, method, invoice.second)
                            writable.setTransactionSuccessful()
                        } catch (e: Exception) {
                            toast("ثبت تسویه انجام نشد: ${e.message ?: "خطای نامشخص"}")
                            return
                        } finally {
                            writable.endTransaction()
                        }
                        toast("تسویه فاکتور #$invoiceId ثبت شد")
                        invoiceSettlements()
                    }
                    if (method == "نقدی") {
                        persistSettlement(null)
                    } else {
                        val accounts = mutableListOf<Pair<Long, String>>()
                        db.readableDatabase.rawQuery("SELECT id,title FROM bank_accounts ORDER BY title", null).use { c ->
                            while (c.moveToNext()) accounts.add(Pair(c.getLong(0), c.getString(1)))
                        }
                        if (accounts.isEmpty()) {
                            toast("برای تسویه بانکی ابتدا حساب بانکی ثبت کن")
                            return@ask
                        }
                        AlertDialog.Builder(this).setTitle("انتخاب حساب بانکی")
                            .setItems(accounts.map { it.second }.toTypedArray()) { _, index -> persistSettlement(accounts[index].first) }
                            .setNegativeButton("انصراف", null).show()
                    }
                }
            }
        }
        btn("بازگشت", ::invoiceHistory)
    }

    private fun partyBalances() {
        body.removeAllViews(); body.addView(txt("مانده طرف‌حساب‌ها",20,true))
        btn("ثبت دریافت / پرداخت فاکتور", ::invoiceSettlements)
        body.addView(txt("فروش نسیه/فاکتور فروش، طلب را افزایش می‌دهد؛ دریافت ثبت‌شده از طرف‌حساب آن را کم می‌کند. خرید، بدهی را افزایش می‌دهد و هزینه پرداختی به طرف‌حساب آن را کم می‌کند."))
        val names=linkedSetOf<String>()
        db.readableDatabase.rawQuery("SELECT DISTINCT party FROM invoices WHERE TRIM(COALESCE(party,''))<>'' UNION SELECT DISTINCT party FROM cash WHERE TRIM(COALESCE(party,''))<>'' ORDER BY party",null).use{c->while(c.moveToNext())names.add(c.getString(0))}
        if(names.isEmpty()) body.addView(txt("طرف‌حسابی ثبت نشده است"))
        for(name in names) {
            fun amount(sql:String):Long=db.readableDatabase.rawQuery(sql,arrayOf(name)).use{c->if(c.moveToFirst())c.getLong(0) else 0L}
            val sales=amount("SELECT COALESCE(SUM(total),0) FROM invoices WHERE kind='فروش' AND party=?")
            val purchases=amount("SELECT COALESCE(SUM(total),0) FROM invoices WHERE kind='خرید' AND party=?")
            val receipts=amount("SELECT COALESCE(SUM(amount),0) FROM cash WHERE kind='درآمد' AND party=?") +
                amount("SELECT COALESCE(SUM(s.amount),0) FROM invoice_settlements s JOIN invoices i ON i.id=s.invoice_id WHERE i.kind='فروش' AND i.party=?")
            val payments=amount("SELECT COALESCE(SUM(amount),0) FROM cash WHERE kind='هزینه' AND party=?") +
                amount("SELECT COALESCE(SUM(s.amount),0) FROM invoice_settlements s JOIN invoices i ON i.id=s.invoice_id WHERE i.kind='خرید' AND i.party=?")
            val receivable=sales-receipts
            val payable=purchases-payments
            val balanceCard = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(16, 14, 16, 14)
    background = android.graphics.drawable.GradientDrawable().apply {
        setColor(0xFFFFFFFF.toInt())
        cornerRadius = 19f
        setStroke(2, 0xFFDCE9E1.toInt())
    }
    elevation = 3f
}
balanceCard.addView(txt("👤 $name", 17, true))
balanceCard.addView(txt("💰 مانده طلب: $receivable ریال"))
balanceCard.addView(txt("💳 مانده بدهی: $payable ریال"))
body.addView(balanceCard, LinearLayout.LayoutParams(-1, -2).apply {
    bottomMargin = 10
})
        }
        body.addView(txt("این خلاصه بر اساس نام یکسان واردشده در فاکتور و دریافت/پرداخت است؛ چک‌ها و اقساط در آن منظور نشده‌اند."))
        btn("بازگشت به گزارش",::reports)
    }

    private val EXPORT_PDF = 4103
    private val EXPORT_CSV = 4104
    private var pendingExport = ""
    private fun exportMenu() {
        AlertDialog.Builder(this).setTitle("خروجی گزارش‌ها").setItems(arrayOf("گزارش PDF", "گزارش Excel (CSV سازگار با Excel)")){_,which->
            pendingExport=if(which==0)"pdf" else "csv"
            val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type=if(which==0)"application/pdf" else "text/csv"
                putExtra(Intent.EXTRA_TITLE,if(which==0)"hesabdari-report.pdf" else "hesabdari-report.csv")
            }
            startActivityForResult(intent,if(which==0)EXPORT_PDF else EXPORT_CSV)
        }.show()
    }
    private fun exportCsv(uri:Uri) {
        val d=db.readableDatabase
        val out=contentResolver.openOutputStream(uri) ?: throw IllegalStateException("فایل مقصد باز نشد")
        out.bufferedWriter(Charset.forName("UTF-8")).use { w ->
            w.write("\uFEFF")
            w.write("گزارش حسابداری\nبخش,شناسه,شرح,طرف حساب,تاریخ,مبلغ,وضعیت\n")
            fun dump(section:String,sql:String,mapper:(Cursor)->List<String>) {
                d.rawQuery(sql,null).use { c -> while(c.moveToNext()) {
                    val values=listOf(section)+mapper(c)
                    w.write(values.joinToString(","){csv(it)}+"\n")
                } }
            }
            dump("مخاطب","SELECT id,name,phone,address,kind FROM contacts ORDER BY id"){listOf(it.getString(0),it.getString(1),it.getString(2)?:"",it.getString(3)?:"",it.getString(4)?:"", "")}
            dump("کالا","SELECT id,name,stock,avg_cost FROM items ORDER BY id"){listOf(it.getString(0),it.getString(1),"", "",it.getString(2),it.getString(3),"")}
            dump("فاکتور","SELECT id,kind,party,created,total FROM invoices ORDER BY id"){listOf(it.getString(0),it.getString(1),it.getString(2),it.getString(3),it.getString(4),"")}
            dump("ردیف فاکتور","SELECT id,invoice_id,item_name,qty,price,line_total,cogs_total FROM invoice_lines ORDER BY id"){listOf(it.getString(0),"فاکتور #${it.getString(1)}",it.getString(2),"",it.getString(3),it.getString(5),it.getString(6))}
            dump("درآمد و هزینه","SELECT id,kind,title,party,created,amount FROM cash ORDER BY id"){listOf(it.getString(0),it.getString(2),it.getString(3),it.getString(4),it.getString(5),it.getString(1))}
            dump("چک","SELECT id,kind,party,due,amount,status FROM checks ORDER BY id"){listOf(it.getString(0),it.getString(1),it.getString(2),it.getString(3),it.getString(4),it.getString(5))}
            dump("قسط","SELECT id,title,title,due,amount,status FROM installments ORDER BY id"){listOf(it.getString(0),it.getString(1),"",it.getString(3),it.getString(4),it.getString(5))}
            dump("پرداخت قسط","SELECT id,installment_id,amount,paid_at FROM installment_payments ORDER BY id"){listOf(it.getString(0),"قسط #${it.getString(1)}","",it.getString(3),it.getString(2),"","")}
            dump("حساب بانکی","SELECT id,bank_name,title,account_number,opening_balance,balance FROM bank_accounts ORDER BY title"){listOf(it.getString(0),it.getString(2),it.getString(1),it.getString(3) ?: "",it.getString(5),"افتتاحیه: ${it.getString(4)}")}
            dump("گردش بانکی","SELECT id,account_id,kind,amount,description,party,created FROM bank_transactions ORDER BY id"){listOf(it.getString(0),"حساب #${it.getString(1)} - ${it.getString(2)}",it.getString(4) ?: "",it.getString(5) ?: "",it.getString(6),it.getString(3))}
        }
        toast("فایل CSV آماده شد؛ در Excel باز می‌شود")
    }
    private fun csv(v:String):String="\""+v.replace("\"","\"\"")+"\""
    private fun exportPdf(uri:Uri) {
        val d=db.readableDatabase
        fun sum(q:String)=d.rawQuery(q,null).use{if(it.moveToFirst())it.getLong(0) else 0L}
        val sales=sum("SELECT COALESCE(SUM(total),0) FROM invoices WHERE kind='فروش'")
        val purchases=sum("SELECT COALESCE(SUM(total),0) FROM invoices WHERE kind='خرید'")
        val cogs=sum("SELECT COALESCE(SUM(cogs_total),0) FROM invoice_lines l JOIN invoices i ON i.id=l.invoice_id WHERE i.kind='فروش'")
        val income=sum("SELECT COALESCE(SUM(amount),0) FROM cash WHERE kind='درآمد'")
        val expense=sum("SELECT COALESCE(SUM(amount),0) FROM cash WHERE kind='هزینه'")
        val bankBalance=sum("SELECT COALESCE(SUM(balance),0) FROM bank_accounts")
        val doc=PdfDocument(); val page=doc.startPage(PdfDocument.PageInfo.Builder(595,842,1).create())
        val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{textSize=17f;color=android.graphics.Color.BLACK}
        val lines=listOf("گزارش حسابداری", "تاریخ تهیه: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.US).format(java.util.Date())}","مجموع فروش: $sales ریال","مجموع خرید: $purchases ریال","بهای تمام‌شده کالای فروش‌رفته: $cogs ریال","سود ناخالص: ${sales-cogs} ریال","درآمد متفرقه: $income ریال","هزینه متفرقه: $expense ریال","موجودی مجموع حساب‌های بانکی: $bankBalance ریال","نتیجه عملیاتی ساده: ${sales-cogs+income-expense} ریال","مبنای بهای تمام‌شده: میانگین موزون متحرک","این گزارش برای کنترل داخلی است و جایگزین اسناد قانونی نیست.")
        var y=48
        for(line in lines) {
            val layout=StaticLayout.Builder.obtain(line,0,line.length,paint,505)
                .setAlignment(android.text.Layout.Alignment.ALIGN_OPPOSITE)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setIncludePad(true).build()
            page.canvas.save(); page.canvas.translate(45f,y.toFloat()); layout.draw(page.canvas); page.canvas.restore()
            y += layout.height + 18
        }
        doc.finishPage(page)
        try { contentResolver.openOutputStream(uri)?.use{doc.writeTo(it)} ?: throw IllegalStateException("فایل مقصد باز نشد") }
        finally { doc.close() }
        toast("گزارش PDF ذخیره شد")
    }
    private val BACKUP_CREATE = 4101
    private val BACKUP_OPEN = 4102

    private fun backupInfo() {
        AlertDialog.Builder(this).setTitle("پشتیبان‌گیری و بازیابی")
            .setMessage("از پایگاه داده برنامه یک فایل پشتیبان تهیه کنید. بازیابی، اطلاعات فعلی برنامه را با اطلاعات فایل جایگزین می‌کند؛ پیش از بازیابی حتماً نسخه پشتیبان تازه بگیرید.")
            .setPositiveButton("تهیه پشتیبان") { _, _ ->
                val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "application/octet-stream"
                    putExtra(Intent.EXTRA_TITLE, "hesabdari-backup.db")
                }
                startActivityForResult(i, BACKUP_CREATE)
            }
            .setNeutralButton("بازیابی پشتیبان") { _, _ ->
                AlertDialog.Builder(this).setMessage("هشدار: بازیابی، اطلاعات فعلی را جایگزین می‌کند. ادامه می‌دهید؟")
                    .setPositiveButton("انتخاب فایل") { _, _ ->
                        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE); type = "application/octet-stream"
                        }
                        startActivityForResult(i, BACKUP_OPEN)
                    }.setNegativeButton("انصراف", null).show()
            }.setNegativeButton("بستن", null).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (::offlineSpeech.isInitialized) {
            offlineSpeech.onPermissionResult(requestCode, grantResults)
        }
    }

    override fun onResume() {
        super.onResume()
        assistantForeground = true
        if (handsFreeEnabled && ::offlineSpeech.isInitialized) {
            beginHandsFreeListening(showMessage = false)
        }
    }

    override fun onPause() {
        // Microphone and speech playback must never continue after this screen leaves foreground.
        assistantForeground = false
        if (::offlineSpeech.isInitialized) offlineSpeech.stopListening()
        systemTts?.stop()
        super.onPause()
    }

    override fun onDestroy() {
        if (::offlineSpeech.isInitialized) offlineSpeech.close()
        systemTts?.stop()
        systemTts?.shutdown()
        systemTts = null
        super.onDestroy()
    }

    @Deprecated("Use Activity Result APIs in a future update")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
                if (requestCode == VOICE_REQUEST) {
            val spokenText = if (resultCode == RESULT_OK) {
                data?.getStringArrayListExtra(
                    RecognizerIntent.EXTRA_RESULTS
                )?.firstOrNull()
            } else null

            if (!spokenText.isNullOrBlank()) {
                val target = pendingVoiceField
                if (target != null) {
                    target.setText(spokenText)
                    pendingVoiceField = null
                } else {
                    runVoiceCommand(spokenText)
                }
            } else {
                pendingVoiceField = null
                toast("گفتار دریافت نشد؛ دوباره تلاش کنید")
            }
            return
                }
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            when (requestCode) {
                BACKUP_CREATE -> exportDatabase(uri)
                BACKUP_OPEN -> importDatabase(uri)
                EXPORT_PDF -> exportPdf(uri)
                EXPORT_CSV -> exportCsv(uri)
            }
        } catch (e: Exception) {
            toast("عملیات پشتیبان انجام نشد: ${e.message ?: "خطای فایل"}")
        }
    }

    private fun exportDatabase(uri: Uri) {
        val d = db.readableDatabase
        d.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { }
        db.close()
        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(getDatabasePath("hesabdari.db")).use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("فایل مقصد باز نشد")
            toast("فایل پشتیبان ذخیره شد")
        } finally { db = Db(this) }
    }

    private fun importDatabase(uri: Uri) {
        // Validate the incoming SQLite file before replacing the current database.
        val temp = java.io.File(cacheDir, "restore-check.db")
        contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(temp).use { output -> input.copyTo(output) } }
            ?: throw IllegalStateException("فایل انتخاب‌شده قابل خواندن نیست")
        val check = SQLiteDatabase.openDatabase(temp.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            check.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='items'", null).use {
                if (!it.moveToFirst()) throw IllegalArgumentException("این فایل، پشتیبان معتبر حسابداری نیست")
            }
            val required = setOf("contacts", "items", "invoices", "invoice_lines", "cash", "checks", "installments")
            val present = mutableSetOf<String>()
            check.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                while (c.moveToNext()) present.add(c.getString(0))
            }
            if (!present.containsAll(required)) throw IllegalArgumentException("ساختار فایل پشتیبان کامل نیست")
            check.rawQuery("PRAGMA integrity_check", null).use { c ->
                if (!c.moveToFirst() || c.getString(0) != "ok") throw IllegalArgumentException("سلامت پایگاه داده تأیید نشد")
            }
        } finally { check.close() }
        db.close()
        try {
            val target = getDatabasePath("hesabdari.db")
            // Remove old WAL/SHM files so they cannot replay stale pages over the restored database.
            File(target.absolutePath + "-wal").delete()
            File(target.absolutePath + "-shm").delete()
            val staged = File(target.parentFile, "hesabdari-restore.tmp")
            temp.copyTo(staged, overwrite = true)
            if (target.exists() && !target.delete()) throw IllegalStateException("پایگاه داده قبلی حذف نشد")
            if (!staged.renameTo(target)) {
                staged.copyTo(target, overwrite = true)
                staged.delete()
            }
            toast("بازیابی انجام شد")
        } finally {
            db = Db(this)
            db.writableDatabase
            temp.delete()
        }
        home()
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun assistantReply(s: String) {
        toast(s)
        offlineSpeech.stopListening()
        val engine = systemTts
        if (!persianTtsReady || engine == null) {
            if (handsFreeEnabled && assistantForeground) voiceHandler.postDelayed({ resumeHandsFreeAfterReply() }, 1200L)
            return
        }
        val result = engine.speak(s.take(350), TextToSpeech.QUEUE_FLUSH, null, "fa_reply_" + System.nanoTime())
        if (result == TextToSpeech.ERROR && handsFreeEnabled && assistantForeground) voiceHandler.postDelayed({ resumeHandsFreeAfterReply() }, 1200L)
    }

    private fun resumeHandsFreeAfterReply() {
        if (handsFreeEnabled && assistantForeground && !isFinishing && !isDestroyed) beginHandsFreeListening(showMessage = false)
    }

    private fun updateHandsFreeButton() {
        if (::handsFreeButton.isInitialized) {
            handsFreeButton.text = if (handsFreeEnabled) "مکالمه پیوسته: روشن (برای توقف بزن)" else "مکالمه پیوسته: خاموش"
        }
    }

    private fun beginHandsFreeListening(showMessage: Boolean) {
        if (!handsFreeEnabled || !assistantForeground || voiceConfirmationDialogOpen || isFinishing || isDestroyed) return
        pendingVoiceField = null
        if (showMessage) toast("مکالمه پیوستهٔ آفلاین روشن شد؛ صحبت کن.")
        offlineSpeech.start()
    }

    private fun startVoiceInput(target: EditText? = null) {
        pendingVoiceField = target
        toast("تشخیص گفتار فارسی آفلاین؛ صحبت کن")
        offlineSpeech.start()
    }

    private fun handleAssistantUtterance(raw: String) {
        val command = voiceEngine.parse(raw)
        when (command) {
            is VoiceConversationEngine.Command.StopSpeaking -> {
                handsFreeEnabled = false
                updateHandsFreeButton()
                offlineSpeech.stopListening()
                systemTts?.stop()
                toast("مکالمه متوقف شد.")
            }
            is VoiceConversationEngine.Command.Cancel -> {
                // Cancel the current form, but preserve hands-free mode if the user had enabled it.
                val keepHandsFree = handsFreeEnabled
                voiceEngine.cancelActiveWorkflow()
                offlineSpeech.stopListening()
                systemTts?.stop()
                home()
                if (keepHandsFree) {
                    handsFreeEnabled = true
                    updateHandsFreeButton()
                    assistantReply("فرایند لغو شد؛ به صفحهٔ اصلی برگشتی. مکالمهٔ پیوسته روشن می‌ماند.")
                } else {
                    assistantReply("فرایند لغو شد؛ به صفحهٔ اصلی برگشتی.")
                }
            }
            is VoiceConversationEngine.Command.StartInvoice -> {
                assistantReply("نام مشتری یا فروشنده را بگو.")
            }
            is VoiceConversationEngine.Command.StartCheckRegistration -> {
                checks()
                assistantReply(voiceEngine.acceptCheckAnswer(" "))
            }
            is VoiceConversationEngine.Command.StartContactRegistration -> {
                contacts()
                assistantReply(voiceEngine.acceptContactAnswer(" "))
            }
            is VoiceConversationEngine.Command.StartItemRegistration -> {
                items()
                assistantReply("ثبت کالای جدید. " + voiceEngine.acceptItemAnswer(" "))
            }
            is VoiceConversationEngine.Command.StartBankAction -> {
                bankAccounts()
                assistantReply(voiceEngine.acceptBankAnswer(" "))
            }
            is VoiceConversationEngine.Command.Open -> {
                when (command.section) {
                    VoiceConversationEngine.Section.HOME -> home()
                    VoiceConversationEngine.Section.ITEMS -> items()
                    VoiceConversationEngine.Section.CONTACTS -> contacts()
                    VoiceConversationEngine.Section.SALES -> invoice("فروش")
                    VoiceConversationEngine.Section.PURCHASES -> invoice("خرید")
                    VoiceConversationEngine.Section.CASH -> cash()
                    VoiceConversationEngine.Section.BANKS -> bankAccounts()
                    VoiceConversationEngine.Section.CHECKS -> checks()
                    VoiceConversationEngine.Section.INSTALLMENTS -> installments()
                    VoiceConversationEngine.Section.REPORTS -> reports()
                    VoiceConversationEngine.Section.LEDGER -> startActivity(Intent(this, LedgerActivity::class.java))
                    VoiceConversationEngine.Section.TRIAL_BALANCE -> startActivity(Intent(this, LedgerActivity::class.java).putExtra("voice_action", "trial_balance"))
                    VoiceConversationEngine.Section.ACCOUNTS -> startActivity(Intent(this, LedgerActivity::class.java).putExtra("voice_action", "accounts"))
                    VoiceConversationEngine.Section.JOURNAL_ENTRIES -> startActivity(Intent(this, LedgerActivity::class.java).putExtra("voice_action", "entries"))
                }
                assistantReply("بخش موردنظر باز شد؛ فرمان بعدی را بگو.")
            }
            is VoiceConversationEngine.Command.Next -> {
                val reply = if (voiceEngine.bankDraft != null) voiceEngine.moveBank(1) else if (voiceEngine.itemDraft != null) voiceEngine.moveItem(1) else voiceEngine.move(1)
                if (voiceEngine.bankDraft != null) bankAccounts() else if (voiceEngine.itemDraft != null) items()
                assistantReply(reply)
            }
            is VoiceConversationEngine.Command.Previous -> {
                val reply = if (voiceEngine.bankDraft != null) voiceEngine.moveBank(-1) else if (voiceEngine.itemDraft != null) voiceEngine.moveItem(-1) else voiceEngine.move(-1)
                if (voiceEngine.bankDraft != null) bankAccounts() else if (voiceEngine.itemDraft != null) items()
                assistantReply(reply)
            }
            is VoiceConversationEngine.Command.Navigate -> assistantReply(voiceEngine.navigate(command.step))
            is VoiceConversationEngine.Command.NavigateItem -> {
                val reply = voiceEngine.navigateItem(command.step)
                items()
                assistantReply(reply)
            }
            is VoiceConversationEngine.Command.NavigateBank -> {
                val reply = voiceEngine.navigateBank(command.step)
                bankAccounts()
                assistantReply(reply)
            }
            is VoiceConversationEngine.Command.Answer -> {
                if (voiceEngine.bankDraft != null) {
                    val reply = voiceEngine.acceptBankAnswer(raw)
                    bankAccounts()
                    assistantReply(reply)
                    if (voiceEngine.bankDraft?.step == VoiceConversationEngine.BankStep.CONFIRMATION) showVoiceBankConfirmation()
                } else if (voiceEngine.itemDraft != null) {
                    val reply = when(raw) {
                        "بعدی", "برو بعدی", "مرحله بعد", "فیلد بعدی", "بعد" -> voiceEngine.moveItem(1)
                        "قبلی", "برو قبلی", "مرحله قبل", "فیلد قبلی", "برگرد" -> voiceEngine.moveItem(-1)
                        else -> voiceEngine.acceptItemAnswer(raw)
                    }
                    items()
                    assistantReply(reply)
                    if(voiceEngine.itemDraft?.step==VoiceConversationEngine.ItemStep.CONFIRMATION) showVoiceItemConfirmation()
                } else if (voiceEngine.checkDraft != null) {
                    val reply = voiceEngine.acceptCheckAnswer(raw)
                    checks()
                    assistantReply(reply)
                } else if (voiceEngine.contactDraft != null) {
                    val reply = voiceEngine.acceptContactAnswer(raw)
                    contacts()
                    assistantReply(reply)
                } else if (voiceEngine.draft != null) assistantReply(voiceEngine.acceptAnswer(raw))
                else assistantReply("فرمان شناخته نشد: " + raw)
            }
            is VoiceConversationEngine.Command.Confirm -> {
                val bankDraft = voiceEngine.bankDraft
                val itemDraft=voiceEngine.itemDraft
                val contactDraft=voiceEngine.contactDraft
                val checkDraft=voiceEngine.checkDraft
                val draft = voiceEngine.draft
                if (checkDraft != null && checkDraft.step == VoiceConversationEngine.CheckStep.CONFIRMATION) saveVoiceCheckDraft(checkDraft)
                else if (bankDraft != null && bankDraft.step == VoiceConversationEngine.BankStep.CONFIRMATION) saveVoiceBankDraft(bankDraft)
                else if(itemDraft!=null && itemDraft.step==VoiceConversationEngine.ItemStep.CONFIRMATION) showVoiceItemConfirmation()
                else if (contactDraft != null && contactDraft.step == VoiceConversationEngine.ContactStep.CONFIRMATION) {
                    val name = contactDraft.name
                    if (name.isNullOrBlank()) assistantReply("نام مخاطب الزامی است.")
                    else {
                        db.writableDatabase.execSQL(
                            "INSERT INTO contacts(name,phone,address,kind) VALUES(?,?,?,?)",
                            arrayOf(name, contactDraft.phone, contactDraft.address, contactDraft.kind)
                        )
                        voiceEngine.cancelActiveWorkflow()
                        contacts()
                        assistantReply("مخاطب با موفقیت ثبت شد.")
                    }
                } else if (draft == null || draft.step != VoiceConversationEngine.Step.CONFIRMATION) {
                    assistantReply("پیش‌نویس آماده تأیید وجود ندارد.")
                } else {
                    saveVoiceInvoice(draft)
                }
            }
            is VoiceConversationEngine.Command.Unknown -> assistantReply("متوجه نشدم؛ دوباره بگو.")
        }
    }

    private fun runVoiceCommand(raw: String) = handleAssistantUtterance(raw)
}
