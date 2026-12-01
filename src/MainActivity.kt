package com.bangla.keyboard

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var db: Db
    private lateinit var list: ListView
    private lateinit var q: EditText
    private var rows = listOf<Row>()

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    private fun btn(t: String, f: () -> Unit): Button {
        val b = Button(this)
        b.text = t
        b.isAllCaps = false
        b.setOnClickListener { f() }
        return b
    }

    private fun confirm(msg: String, ok: () -> Unit) {
        AlertDialog.Builder(this).setMessage(msg)
            .setPositiveButton("মুছুন") { _, _ -> ok() }
            .setNegativeButton("না", null).show()
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        db = Db(this)
        val sp = getSharedPreferences("p", 0)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(12), dp(36), dp(12), dp(8))
        root.addView(btn("১. কিবোর্ড চালু করুন") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) })
        root.addView(btn("২. কিবোর্ড বেছে নিন") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })
        root.addView(btn("৩. মাইক্রোফোনের অনুমতি দিন") {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        })
        val key = EditText(this)
        key.hint = "Gemini API কী (ঐচ্ছিক)"
        key.setText(sp.getString("key", ""))
        val model = EditText(this)
        model.hint = "মডেল"
        model.setText(sp.getString("model", "gemini-2.5-flash"))
        root.addView(key)
        root.addView(model)
        root.addView(btn("সেভ করুন") {
            val m = model.text.toString().trim().ifEmpty { "gemini-2.5-flash" }
            sp.edit().putString("key", key.text.toString().trim()).putString("model", m).apply()
            Toast.makeText(this, "সেভ হয়েছে", Toast.LENGTH_SHORT).show()
        })
        q = EditText(this)
        q.hint = "🔍 সেভ করা লেখা খুঁজুন"
        q.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(e: Editable?) { refresh() }
            override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
        })
        root.addView(q)
        list = ListView(this)
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        list.setOnItemClickListener { _, _, pos, _ ->
            val r = rows[pos]
            val msg = if (r.id < 0) "${r.day} তারিখের সব লেখা মুছবেন?" else "এই লেখাটি মুছবেন?"
            confirm(msg) {
                if (r.id < 0) db.delDay(r.day) else db.del(r.id)
                refresh()
            }
        }
        setContentView(root)
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        val all = db.list(q.text.toString().trim())
        val out = mutableListOf<Row>()
        var last = ""
        for (r in all) {
            if (r.day != last) { out.add(Row(-1, r.day, "", "")); last = r.day }
            out.add(r)
        }
        rows = out
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1,
            out.map { if (it.id < 0) "📅 ${it.day}  (পুরো দিন মুছতে ট্যাপ করুন)" else "${it.tm}  ${it.txt}" })
    }
}
