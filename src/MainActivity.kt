package com.bangla.keyboard

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var db: Db
    private lateinit var prefs: Prefs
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

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        db = Db(this)
        prefs = Prefs(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(12), dp(30), dp(12), dp(8))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.VERTICAL

        val title = TextView(this)
        val ver = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) { "" }
        title.text = "⌨️ বাংলা কিবোর্ড  v$ver"
        title.textSize = 20f
        title.setPadding(0, 0, 0, dp(6))
        head.addView(title)

        head.addView(btn("১. কিবোর্ড চালু করুন") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        head.addView(btn("২. কিবোর্ড বেছে নিন") {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        })
        head.addView(btn("৩. মাইক্রোফোনের অনুমতি দিন") {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        })

        val rowA = LinearLayout(this)
        rowA.orientation = LinearLayout.HORIZONTAL
        rowA.addView(btn("📖 ব্যবহার নির্দেশিকা") { help() }, LinearLayout.LayoutParams(0, -2, 1f))
        rowA.addView(btn("⚙️ সেটিংস") { settings() }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(rowA)

        val key = EditText(this)
        key.hint = "Gemini API কী (ভয়েস বানান ঠিক করতে, ঐচ্ছিক)"
        key.setText(prefs.key)
        val model = EditText(this)
        model.hint = "মডেল"
        model.setText(prefs.model)
        head.addView(key)
        head.addView(model)
        head.addView(btn("সেভ করুন") {
            prefs.key = key.text.toString().trim()
            prefs.model = model.text.toString().trim().ifEmpty { "gemini-2.5-flash" }
            Toast.makeText(this, "সেভ হয়েছে", Toast.LENGTH_SHORT).show()
        })

        q = EditText(this)
        q.hint = "🔍 সেভ করা লেখা খুঁজুন"
        q.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(e: Editable?) { refresh() }
            override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
        })
        head.addView(q)

        list = ListView(this)
        list.addHeaderView(head)
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        list.setOnItemClickListener { _, _, pos, _ -> onItem(pos - 1) }

        setContentView(root)
        if (intent?.getBooleanExtra("settings", false) == true) settings()
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (i.getBooleanExtra("settings", false)) settings()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val all = db.list(q.text.toString().trim())
        val out = mutableListOf<Row>()
        val pin = db.pinned()
        if (pin.isNotEmpty()) {
            out.add(Row(-2, "পিন করা", "", ""))
            out.addAll(pin)
        }
        var last = ""
        for (r in all) {
            if (r.pin) continue
            if (r.day != last) { out.add(Row(-1, r.day, "", "")); last = r.day }
            out.add(r)
        }
        rows = out
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, out.map {
            when {
                it.id == -2L -> "📌 পিন করা"
                it.id < 0L -> "📅 ${it.day}"
                it.pin -> "📌 ${it.tm}  ${it.txt}"
                else -> "${it.tm}  ${it.txt}"
            }
        })
    }

    private fun onItem(idx: Int) {
        if (idx < 0 || idx >= rows.size) return
        val r = rows[idx]
        if (r.id == -2L) return
        if (r.id < 0L) {
            AlertDialog.Builder(this).setMessage("${r.day} তারিখের সব লেখা মুছবেন?")
                .setPositiveButton("মুছুন") { _, _ -> db.delDay(r.day); refresh() }
                .setNegativeButton("না", null).show()
            return
        }
        val opts = arrayOf(
            if (r.pin) "📌 আনপিন করুন" else "📌 পিন করুন",
            "📋 কপি করুন",
            "🗑 ডিলিট করুন")
        AlertDialog.Builder(this).setTitle(r.txt.take(60)).setItems(opts) { _, which ->
            when (which) {
                0 -> { db.setPin(r.id, !r.pin); refresh() }
                1 -> {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("text", r.txt))
                    Toast.makeText(this, "কপি হয়েছে", Toast.LENGTH_SHORT).show()
                }
                2 -> AlertDialog.Builder(this).setMessage("এই লেখাটি মুছবেন?")
                    .setPositiveButton("মুছুন") { _, _ -> db.del(r.id); refresh() }
                    .setNegativeButton("না", null).show()
            }
        }.show()
    }

    private fun help() {
        val msg = """
🌐 ভাষা বদল — বাংলা → English → 한국어

বাংলা (অভ্র): ইংরেজি অক্ষরে লিখুন, বাংলা হবে।
   যেমন  ami → আমি,  bangla → বাংলা
   ঁ  ্  শ  ষ  ।  ৳  — ১২৩ পাতা → ALT (সিম্বল পাতা)।
     • ষ: শিফট চেপে s, তারপর h  (Sh) — অথবা সিম্বল পাতার ষ কী
     • হ্যাঁ = h + y + a,  তারপর ঁ
     • ক্ষ = k k h
     • ধন্যবাদ = dhonyobad
   মনে রাখুন: ছোট o = অ (ভাল), বড় O = ও (ভালো)।
   ছোট dh = ধ, বড় Dh = ঢ (Dhaka = ঢাকা)।
   ভাষা বদল: উপরে বাঁ দিকের 🌐 বাংলা / English / 한국어 বাটনে চাপ দিন
   (অথবা স্পেসবার চেপে ধরে রাখুন)।

한국어: সেটিংসে ৩টি কোরিয়ান লেআউট আছে —
   • 두벌식 — QWERTY কী-তে উপরে ইংরেজি, নিচে কোরিয়ান 글자 (সবচেয়ে প্রচলিত)
   • 세벌식 390 — প্রতিটি 자모-র আলাদা কী (좌 = 첫소리, 우 = 가운뎃소리, নিচ = 끝소리);
     ⇧ চাপলে 윗글쇠 স্তর — 받침 ㄳ ㄶ ㄺ ㄻ ㄼ ㅄ ㅀ ㄲ, 모음 ㅒ ইত্যাদি
   • 천지인 — ৩ কলাম: উপরে ㅣ ㆍ ㅡ, নিচে ব্যঞ্জনবর্ণ।
     একই কী বারবার চাপলে: ㄱ→ㅋ→ㄲ, ㄴ→ㄹ, ㄷ→ㅌ, ㅂ→ㅍ, ㅅ→ㅎ, ㅈ→ㅊ, ㅇ→ㅁ
     모음: ㅏ = ㅣㆍ  ㅓ = ㆍㅣ  ㅗ = ㆍㅡ  ㅜ = ㅡㆍ  ㅑ = ㅣㅣ  ㅕ = ㆍㆍ  ㅛ = ㆍㆍㅡ  ㅠ = ㅡㅡ
     예: 가 = ㄱ তারপর ㅣㆍ   |   고 = ㄱ তারপর ㆍㅡ   |   한 = ㅎ ㅏ ㄴ

🔢 ১২৩ / 123 — শুধু নাম্বারের জন্য আলাদা কিবোর্ড।

লেখা চেপে ধরে রাখুন (long-press):
   • C = কপি      • V = পেস্ট
   • X = কাট      • A = সব সিলেক্ট
   • Z = আনডু
   (শুধু এই ৫টা অক্ষরে long-press কাজ করে; অন্য অক্ষরে সাধারণ চাপেই লেখা বসে)

⌫ — একবার চাপ = একটা মুছে।
⌫ — চেপে ধরে রাখলে = পুরো লেখা একসাথে মুছে যাবে।

◀ ▶ — কার্সার বাম / ডানে সরান (১২৩ ও সিম্বল পাতায়)।

😊 — ইমোজি।   📌 — পিন করা লেখা।   ⚙ — সেটিংস।

🎤 (উপরে ডান পাশে) — ভয়েস টাইপিং; AI অ্যাপের মতো মাইক আইকন,
   শোনার সময় লাল হয়ে যায়। বলার সাথে সাথেই লেখা উঠতে থাকবে।

সব কিবোর্ডেই নিচের সারিতে আছে —  ,  ।  ?  !
   (কমা, দাঁড়ি, প্রশ্নবোধক, বিস্ময়চিহ্ন)।  । বা . চেপে ধরলেও ? বসবে।

সিম্বল পাতা — উপরে ALT বাটনে চাপ দিন। ২টি পাতা, "১/২" কী চেপে বদলান (৮০+ চিহ্ন)।
   দ্বিতীয় পাতার নিচে:  ঁ  ্  শ  ষ  ।  ৳

সংখ্যা সারির কী চেপে ধরে রাখলে চিহ্ন (! @ # …) বসবে।

⚙ সেটিংসে: থিম (৮টা), বাটনের আকার, কোরিয়ান লেআউট (두벌식 / 세벌식 390 / 천지인),
   কী-এর নিচে বাংলা হিন্ট, বাংলা সংখ্যা (১২৩ / ০১২), শব্দ, কম্পন,
   অটো-স্পেস, অটো-ক্যাপিটাল, ভয়েসের জন্য AI কী।
        """.trimIndent()
        AlertDialog.Builder(this).setTitle("ব্যবহার নির্দেশিকা").setMessage(msg)
            .setPositiveButton("বুঝেছি", null).show()
    }

    private fun settings() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(8), dp(16), dp(8))

        fun label(t: String) {
            val tv = TextView(this)
            tv.text = t
            tv.setPadding(0, dp(12), 0, dp(2))
            col.addView(tv)
        }

        label("🎨 থিম")
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            Themes.list.map { it.name })
        sp.setSelection(prefs.theme)
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { prefs.theme = pos }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        col.addView(sp)

        label("🇰🇷 কোরিয়ান কিবোর্ডের ধরন")
        val ksp = Spinner(this)
        ksp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("두벌식 (ডুবলসিক) — স্ট্যান্ডার্ড", "세벌식 390 (থ্রি-সেট)", "천지인 (চনজি-ইন) — ৩ কলাম"))
        ksp.setSelection(prefs.koLayout.coerceIn(0, 2))
        ksp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { prefs.koLayout = pos }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        col.addView(ksp)

        val sb = SeekBar(this)
        sb.max = 44
        sb.progress = (prefs.keyHeight - 40).coerceIn(0, 44)

        val sizeVal = TextView(this)
        sizeVal.setPadding(0, dp(12), 0, dp(2))
        fun sizeText() { sizeVal.text = "🔠 বাটনের আকার — এখন ${prefs.keyHeight} dp" }
        sizeText()

        val presets = LinearLayout(this)
        presets.orientation = LinearLayout.HORIZONTAL
        listOf("ছোট" to 44, "মাঝারি" to 54, "বড়" to 64, "খুব বড়" to 76).forEach { (nm, h) ->
            val b = Button(this)
            b.text = nm
            b.isAllCaps = false
            b.setOnClickListener {
                prefs.keyHeight = h
                sb.progress = h - 40
                sizeText()
            }
            presets.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }

        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, u: Boolean) {
                prefs.keyHeight = 40 + pr
                sizeText()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        col.addView(sizeVal)
        col.addView(presets)
        col.addView(sb)

        fun check(t: String, get: () -> Boolean, set: (Boolean) -> Unit) {
            val c = CheckBox(this)
            c.text = t
            c.isChecked = get()
            c.setOnCheckedChangeListener { _, v -> set(v) }
            col.addView(c)
        }
        check("ইংরেজিতে বড় হাতের অক্ষর (Auto-capital)", { prefs.autoCap }, { prefs.autoCap = it })
        check("স্পেস দুইবার চাপলে দাঁড়ি বসবে", { prefs.doubleSpace }, { prefs.doubleSpace = it })
        check("কী চাপলে শব্দ", { prefs.sound }, { prefs.sound = it })
        check("কী চাপলে কম্পন", { prefs.vibrate }, { prefs.vibrate = it })
        check("দাঁড়ি / কমার পরে অটো-স্পেস", { prefs.autoSpace }, { prefs.autoSpace = it })
        check("সংখ্যা সারিতে বাংলা সংখ্যা দেখাও (১২৩)", { prefs.banglaDigits }, { prefs.banglaDigits = it })
        check("অভ্র কী-এর নিচে বাংলা অক্ষর দেখাও (s → স)", { prefs.bnHint }, { prefs.bnHint = it })
        check("নাম্বার কিবোর্ডে বাংলা সংখ্যা (০১২)", { prefs.numBangla }, { prefs.numBangla = it })
        check("কোরিয়ান কী-তে ইংরেজি অক্ষরও দেখাও (q ㅂ)", { prefs.koLatin }, { prefs.koLatin = it })

        val sv = ScrollView(this)
        sv.addView(col)
        AlertDialog.Builder(this).setTitle("⚙️ সেটিংস").setView(sv)
            .setPositiveButton("ঠিক আছে", null).show()
    }
}
