
package com.example.hesabdari

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class LedgerActivity : Activity() {

    private lateinit var db: SQLiteDatabase
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val helper = object : SQLiteOpenHelper(
            this, "hesabdari.db", null, 1
        ) {
            override fun onCreate(db: SQLiteDatabase) {}

            override fun onUpgrade(
                db: SQLiteDatabase,
                oldVersion: Int,
                newVersion: Int
            ) {}
        }

        db = helper.readableDatabase

        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(Color.rgb(245, 247, 250))
        }

        val title = TextView(this).apply {
            text = "📖 دفتر حسابداری"
            textSize = 23f
            setTextColor(Color.rgb(30, 60, 100))
            gravity = Gravity.CENTER
            setPadding(8, 20, 8, 24)
        }

        container.addView(title)

        addSection("فاکتورهای فروش", "invoices")
        addSection("دریافت‌ها و پرداخت‌ها", "cash")
        addSection("چک‌ها", "checks")
        addSection("اقساط", "installments")

        setContentView(container)
    }

    private fun addSection(title: String, table: String) {
        val count = try {
            db.rawQuery(
                "SELECT COUNT(*) FROM $table",
                null
            ).use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
        } catch (e: Exception) {
            -1
        }

        val text = TextView(this).apply {
            text = if (count >= 0) {
                "$title\nتعداد ثبت‌شده: $count"
            } else {
                "$title\nاطلاعات در دسترس نیست"
            }

            textSize = 17f
            setTextColor(Color.DKGRAY)
            setBackgroundColor(Color.WHITE)
            setPadding(20, 22, 20, 22)
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.setMargins(0, 8, 0, 8)

        container.addView(text, params)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::db.isInitialized && db.isOpen) {
            db.close()
        }
    }
}
