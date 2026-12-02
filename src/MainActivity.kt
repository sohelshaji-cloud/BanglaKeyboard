package com.bangla.keyboard

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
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
import android.widget.RadioButton
import android.widget.RadioGroup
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

    /**
     * Ask Gemini a tiny question with the key the user typed, so they find out whether
     * the key actually works instead of guessing why voice correction does nothing.
     */
    private fun testKey(ks: List<String>, m: String) {
        if (ks.all { it.isBlank() }) {
            Toast.makeText(this, "আগে API কী বসান", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "যাচাই করা হচ্ছে…", Toast.LENGTH_SHORT).show()
        Thread {
            val msg = try {
                val out = Gemini.fix(ks, m, "hello wrld")
                val used = Gemini.lastModel
                // If the model that worked is not the one configured, save it so voice
                // correction keeps working instead of retrying a retired name forever.
                if (used.isNotBlank() && used != m) prefs.model = used
                if (out.isBlank()) "⚠️ কী ঠিক আছে, কিন্তু উত্তর এলো না (মডেল: $used)"
                else "✅ API কী ঠিক আছে — মডেল: $used"
            } catch (e: ApiErr) {
                e.msg
            } catch (e: Exception) {
                "⚠️ ইন্টারনেট নেই বা ত্রুটি"
            }
            runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
        }.start()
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
        key.hint = "Gemini API কী — একাধিক হলে প্রতি লাইনে একটা"
        key.gravity = android.view.Gravity.TOP
        key.minLines = 2
        key.inputType = android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        key.setText(prefs.keys)
        val model = EditText(this)
        model.hint = "মডেল"
        model.setText(prefs.model)
        head.addView(key)
        head.addView(model)
        head.addView(btn("সেভ করুন") {
            prefs.keys = key.text.toString()
            prefs.model = model.text.toString().trim().ifEmpty { "gemini-flash-latest" }
            Toast.makeText(this, "সেভ হয়েছে (${prefs.keyList.size}টি কী)", Toast.LENGTH_SHORT).show()
        })
        head.addView(btn("🔍 API কী যাচাই করুন") {
            val ks = key.text.toString().split(',', '\n', '\r', '\t')
                .map { it.trim() }.filter { it.isNotEmpty() }
            val m = model.text.toString().trim().ifEmpty { "gemini-flash-latest" }
            prefs.keys = key.text.toString()
            prefs.model = m
            testKey(ks, m)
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
   ভাষা বদল: কিবোর্ডের একেবারে নিচে বাঁ কোণের 🌐 বাটনে চাপ দিন।

한국어: সেটিংসে ৩টি কোরিয়ান লেআউট আছে —
   • 두벌식 — QWERTY কী-তে উপরে ইংরেজি, নিচে কোরিয়ান 글자 (সবচেয়ে প্রচলিত)
   • 세벌식 390 — প্রতিটি 자모-র আলাদা কী (좌 = 첫소리, 우 = 가운뎃소리, নিচ = 끝소리);
     ⇧ চাপলে 윗글쇠 স্তর — 받침 ㄳ ㄶ ㄺ ㄻ ㄼ ㅄ ㅀ ㄲ, 모음 ㅒ ইত্যাদি
   • 천지인 — ক্লাসিক ৪-কলাম ফোন প্যাড (কোণায় কীপ্যাড নম্বর ১–৯, ০):
     ㅣㆍㅡ(১,২,৩) + ⌫ → ㄱㅋ ㄴㄹ ㄷㅌ(৪,৫,৬) + ↵ → ㅂㅍ ㅅㅎ ㅈㅊ(৭,৮,৯) + .,?!
     → !#1 🌐 ㅇㅁ(০) স্পেস ,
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

😊 — ইমোজি।   📌 — পিন করা লেখা।   ⚙ — সেটিংস।

🎤 ভয়েস টাইপিং — বলার সাথে সাথেই লেখা উঠতে থাকে। শোনার সময় মাইক বাটনটা
   🔴 লাল হয়ে **লাইভ ওয়েভফর্ম** দেখায় — অর্থাৎ আপনার গলা কতটা জোরে পৌঁছাচ্ছে।
   • API কী বসানো থাকলে **🤖 AI দিয়ে লেখা হয়** — আপনার কথা রেকর্ড হয়ে সোজা AI-কে
     যায়, তাই এক বাক্যে বাংলা-ইংরেজি মিশিয়ে বললেও ঠিকঠাক লেখে:
     *"আমি আজ office যাব"* → বাংলা অংশ বাংলায়, ইংরেজি অংশ ইংরেজিতে।
   • লেখার পাশে 🇧🇩 🇬🇧 🇰🇷 🇮🇳 🇸🇦 পতাকা দেখে বুঝবেন কোন ভাষা ধরেছে।
   • থামলে নিজেই বুঝে নেয় (১.২ সেকেন্ড নীরবতা)। তাড়াহুড়ো হলে মাইকে আবার চাপ দিন —
     তখনও যা বলেছেন তা লেখা হবে।
   • API কী না থাকলে ফোনের নিজের রেকগনাইজার চলে — ⚙ সেটিংস → 🎤 ভয়েস টাইপিং-এ
     কোন ভাষায় লিখবে তা বেছে নিতে পারবেন।

সব কিবোর্ডেই নিচের সারিতে আছে —  ,  ?  ।  .  !
   (কমা, প্রশ্নবোধক, দাঁড়ি, ফুলস্টপ, বিস্ময়চিহ্ন) — স্পেসবারের পরে ডান দিকে।

সিম্বল পাতা — উপরে ALT বাটনে চাপ দিন। ২টি পাতা, "১/২" কী চেপে বদলান (৮০+ চিহ্ন)।
   দ্বিতীয় পাতার নিচে:  ঁ  ্  শ  ষ  ।  ৳

সংখ্যা সারির কী চেপে ধরে রাখলে চিহ্ন (! @ # …) বসবে।

⚙ সেটিংসে: থিম (৮টা), আকার — কী-এর উচ্চতা (২০–৮৪dp), সংখ্যা সারির উচ্চতা,
   টুলবারের উচ্চতা, কী-এর ফাঁক, লেখার আকার; কোরিয়ান লেআউট (두벌식 / 세벌식 390 / 천지인),
   কী-এর নিচে বাংলা হিন্ট, বাংলা সংখ্যা (১২৩ / ০১২), শব্দ, কম্পন,
   অটো-স্পেস, অটো-ক্যাপিটাল, ভয়েসের জন্য AI কী।
        """.trimIndent()
        AlertDialog.Builder(this).setTitle("ব্যবহার নির্দেশিকা").setMessage(msg)
            .setPositiveButton("বুঝেছি", null).show()
    }

    private fun settings() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(18), dp(2), dp(18), dp(14))

        val accent = Themes.get(prefs.theme).accent

        fun head(t: String) {
            val tv = TextView(this)
            tv.text = t
            tv.setPadding(0, dp(18), 0, dp(4))
            tv.setTextSize(15f)
            tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
            tv.setTextColor(accent)
            col.addView(tv)
        }

        fun note(t: String) {
            val tv = TextView(this)
            tv.text = t
            tv.setPadding(0, 0, 0, dp(2))
            tv.setTextSize(12f)
            tv.alpha = 0.7f
            col.addView(tv)
        }

        val total = TextView(this)
        total.setPadding(0, dp(12), 0, 0)
        total.setTextSize(13f)
        fun totalText() {
            val k = prefs.keyHeight
            val n = if (prefs.numRowHeight > 0) prefs.numRowHeight else k + 8
            val g = (3 * prefs.keySpacing / 100).coerceIn(0, 14)
            val h = 12 + (prefs.toolbarHeight + 6) + 1 + (n + 2 * g) +
                    3 * (k + 2 * g) + (k + 2 * g)
            total.text = "📐 এখন কিবোর্ডের মোট উচ্চতা ≈ $h dp"
        }

        /** One labelled slider. `min` is the floor, so the user can go as small as they like. */
        fun slider(title: String, min: Int, max: Int, suffix: String,
                   get: () -> Int, set: (Int) -> Unit): SeekBar {
            val tv = TextView(this)
            tv.setPadding(0, dp(12), 0, dp(2))
            fun text() { tv.text = "$title — ${get()} $suffix" }
            text()
            col.addView(tv)
            val sb = SeekBar(this)
            sb.max = max - min
            sb.progress = (get() - min).coerceIn(0, max - min)
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, pr: Int, u: Boolean) {
                    set(min + pr); text(); totalText()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            col.addView(sb)
            return sb
        }

        fun check(t: String, get: () -> Boolean, set: (Boolean) -> Unit) {
            val c = CheckBox(this)
            c.text = t
            c.isChecked = get()
            c.setOnCheckedChangeListener { _, v -> set(v) }
            col.addView(c)
        }

        // ── চেহারা ──────────────────────────────────────────────
        head("🎨 চেহারা")
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            Themes.list.map { it.name })
        sp.setSelection(prefs.theme)
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { prefs.theme = pos }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        col.addView(sp)

        // ── আকার ────────────────────────────────────────────────
        head("📏 আকার — যত ছোট চান")
        note("স্লাইডার টেনে যেকোনো মাপে আনুন। কিবোর্ড বন্ধ করে আবার খুললেই বদল দেখবেন।")

        val keySb = slider("🔠 কী-এর উচ্চতা", 20, 84, "dp",
            { prefs.keyHeight }, { prefs.keyHeight = it })

        val presets = LinearLayout(this)
        presets.orientation = LinearLayout.HORIZONTAL
        listOf("অতি ছোট" to 20, "ছোট" to 28, "মাঝারি" to 40, "বড়" to 56).forEach { (nm, h) ->
            val b = Button(this)
            b.text = nm
            b.isAllCaps = false
            b.setTextSize(12f)
            b.setOnClickListener { keySb.progress = h - 20 }
            presets.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        col.addView(presets)

        slider("🔢 সংখ্যা সারির উচ্চতা (০ = কী-এর মতোই)", 0, 84, "dp",
            { prefs.numRowHeight }, { prefs.numRowHeight = it })
        slider("🧰 টুলবারের উচ্চতা", 20, 60, "dp",
            { prefs.toolbarHeight }, { prefs.toolbarHeight = it })
        slider("↔️ কী-এর ফাঁক", 0, 200, "%",
            { prefs.keySpacing }, { prefs.keySpacing = it })
        slider("🔤 লেখার আকার", 70, 160, "%",
            { prefs.fontScale }, { prefs.fontScale = it })

        totalText()
        col.addView(total)

        // ── ভাষা ও কী ───────────────────────────────────────────
        head("🇧🇩 ভাষা ও কী")
        check("সংখ্যা সারিতে বাংলা সংখ্যা দেখাও (123 → ১২৩)", { prefs.banglaDigits }, { prefs.banglaDigits = it })
        check("সংখ্যা কী-তে ইংরেজি সংখ্যাও দেখাও (1 / ১) — বন্ধ রাখলে বাটন বড় দেখাবে",
            { prefs.numLatinHint }, { prefs.numLatinHint = it })
        check("নাম্বার কিবোর্ডে বাংলা সংখ্যা (012 → ০১২)", { prefs.numBangla }, { prefs.numBangla = it })
        check("অভ্র কী-এর নিচে বাংলা অক্ষর দেখাও (s → স)", { prefs.bnHint }, { prefs.bnHint = it })

        // Korean layout — tappable rows instead of a Spinner: a Spinner nested in a
        // ScrollView swallows taps on some devices, which reads as "the option does nothing".
        head("🇰🇷 কোরিয়ান কিবোর্ডের ধরন")
        val koNames = listOf(
            "두벌식 (ডুবলসিক) — স্ট্যান্ডার্ড",
            "세벌식 390 (থ্রি-সেট)",
            "천지인 (চনজি-ইন) — ৪ কলাম ফোন প্যাড")
        val rg = RadioGroup(this)
        rg.orientation = RadioGroup.VERTICAL
        koNames.forEachIndexed { i, n ->
            val rb = RadioButton(this)
            rb.id = 9000 + i
            rb.text = n
            rb.isChecked = prefs.koLayout == i
            rb.setOnClickListener { prefs.koLayout = i }
            rg.addView(rb)
        }
        col.addView(rg)
        note("বদলানোর পর কিবোর্ড বন্ধ করে আবার খুললে নতুন লেআউট দেখবেন।")
        check("কোরিয়ান কী-তে ইংরেজি অক্ষরও দেখাও (q ㅂ)", { prefs.koLatin }, { prefs.koLatin = it })

        // ── ভয়েস টাইপিং ──────────────────────────────────────────
        head("🎤 ভয়েস টাইপিং — কোন ভাষায় লিখবে")
        val vmodes = listOf(
            "কিবোর্ডের পাতা অনুযায়ী (সবচেয়ে নির্ভরযোগ্য)",
            "ফোন নিজে শনাক্ত করবে — বলার সময়ই লেখা আসে (Android 14+)",
            "সবসময় একটি নির্দিষ্ট ভাষা",
            "🤖 AI দিয়ে (সব ভাষা — API কী লাগবে)")
        val vrg = RadioGroup(this)
        vrg.orientation = RadioGroup.VERTICAL
        vmodes.forEachIndexed { i, n ->
            val rb = RadioButton(this)
            rb.id = 9100 + i
            rb.text = n
            rb.isChecked = prefs.voiceMode == i
            rb.setOnClickListener { prefs.voiceMode = i }
            vrg.addView(rb)
        }
        col.addView(vrg)
        note("১ = বাংলা পাতায় বাংলা, ইংরেজি পাতায় ইংরেজি। কোন পাতা খোলা আছে সেটাই ধরে নেয়, " +
            "তাই কখনো উল্টাপাল্টা হবে না।")
        if (Build.VERSION.SDK_INT >= 34) {
            note("✅ আপনার ফোন নিজে থেকে ভাষা শনাক্ত করতে পারে — ২ নম্বরও কাজ করবে।")
        } else {
            note("⚠️ আপনার ফোনে (Android ${Build.VERSION.SDK_INT}) নিজে শনাক্ত করার সুবিধা নেই। " +
                "২ নম্বর বেছে নিলেও নিরাপদে কিবোর্ডের পাতার ভাষাতেই লিখবে।")
        }
        note("৩ নম্বরের জন্য নিচে একটি ভাষা বেছে নিন:")
        val frg = RadioGroup(this)
        frg.orientation = RadioGroup.VERTICAL
        KeyboardService.VOICE_LANGS.forEachIndexed { i, (tag, label) ->
            val rb = RadioButton(this)
            rb.id = 9200 + i
            rb.text = "$label  ($tag)"
            rb.isChecked = prefs.voiceLang == tag
            rb.setOnClickListener { prefs.voiceLang = tag }
            frg.addView(rb)
        }
        col.addView(frg)
        note("🤖 ৪ নম্বর — অডিওটা সোজা AI-কে পাঠানো হয়, তাই বাংলা-ইংরেজি মিশিয়ে বললেও " +
            "যে ভাষায় বলেছেন সেই ভাষাতেই লেখে। আগে উপরে Gemini API কী বসিয়ে নিন " +
            "ও \"যাচাই করুন\" চেপে দেখে নিন। কী না থাকলে নিজে থেকেই ফোনের রেকগনাইজারে ফিরে যায়।")
        note("🔑 Gemini-র ফ্রি কী-তে দিনে সীমিতবার চলে, তাই ভারী ব্যবহারে \"সীমা শেষ (429)\" " +
            "আসতে পারে। উপরে আরেকটা কী যোগ করে রাখুন — একটা ফুরালে অ্যাপ নিজেই পরেরটায় চলে যায়। " +
            "নতুন কী: aistudio.google.com/apikey — নতুন প্রজেক্টে বানালে আলাদা সীমা পাবেন।")
        note("২ নম্বরে (ফোন নিজে শনাক্ত) কোন কোন ভাষা চিনবে:")
        val chosen = prefs.voiceLangs.split(",").map { it.trim() }
            .filter { it.isNotEmpty() }.toMutableSet()
        KeyboardService.VOICE_LANGS.forEach { (tag, label) ->
            check("$label  ($tag)", { chosen.contains(tag) }) { on ->
                if (on) chosen.add(tag) else chosen.remove(tag)
                prefs.voiceLangs = chosen.joinToString(",")
            }
        }

        // ── টাইপিং ──────────────────────────────────────────────
        head("⌨️ টাইপিং")
        check("ইংরেজিতে বড় হাতের অক্ষর (Auto-capital)", { prefs.autoCap }, { prefs.autoCap = it })
        check("স্পেস দুইবার চাপলে দাঁড়ি বসবে", { prefs.doubleSpace }, { prefs.doubleSpace = it })
        check("দাঁড়ি / কমার পরে অটো-স্পেস", { prefs.autoSpace }, { prefs.autoSpace = it })
        check("কী চাপলে শব্দ", { prefs.sound }, { prefs.sound = it })
        check("কী চাপলে কম্পন", { prefs.vibrate }, { prefs.vibrate = it })

        val sv = ScrollView(this)
        sv.addView(col)
        AlertDialog.Builder(this).setTitle("⚙️ সেটিংস").setView(sv)
            .setPositiveButton("ঠিক আছে", null).show()
    }
}
