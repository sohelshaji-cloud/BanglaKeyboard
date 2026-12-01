package com.bangla.keyboard

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.SoundEffectConstants
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class ApiErr(val msg: String) : Exception(msg)

object Gemini {
    fun fix(key: String, model: String, text: String, lang: String): String {
        try {
            val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                .openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-goog-api-key", key)
            c.connectTimeout = 8000
            c.readTimeout = 15000
            c.doOutput = true
            val prompt = "Fix spelling and mis-heard words in this voice-typed $lang text. " +
                "Keep the meaning, add nothing. Reply with only the corrected text.\n\n$text"
            val body = JSONObject().put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code == 429) throw ApiErr("⚠️ আপনার API-র সীমা শেষ হয়েছে")
            if (code == 400 || code == 401 || code == 403) throw ApiErr("⚠️ API কী ভুল বা মেয়াদ শেষ")
            if (code != 200) throw ApiErr("⚠️ ঠিক করা গেল না ($code)")
            val resp = c.inputStream.bufferedReader().readText()
            return JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
        } catch (e: ApiErr) {
            throw e
        } catch (e: Exception) {
            throw ApiErr("⚠️ ইন্টারনেট নেই বা ত্রুটি")
        }
    }
}

class KeyboardService : InputMethodService() {

    companion object {
        const val M_BN = 0
        const val M_EN = 1
        const val M_KO = 2
        const val M_NUM = 3
        const val M_SYM = 4

        val HINT = mapOf('q' to "ক", 'w' to "ও", 'e' to "এ", 'r' to "র", 't' to "ত", 'y' to "য়", 'u' to "উ",
            'i' to "ই", 'o' to "অ", 'p' to "প", 'a' to "আ", 's' to "স", 'd' to "দ", 'f' to "ফ", 'g' to "গ",
            'h' to "হ", 'j' to "জ", 'k' to "ক", 'l' to "ল", 'z' to "য", 'x' to "ক্স", 'c' to "চ", 'v' to "ভ",
            'b' to "ব", 'n' to "ন", 'm' to "ম")

        /** 두벌식 (Dubeolsik) jamo rows — a real Korean layout, not the QWERTY grid. */
        val KO_ROWS = listOf("ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", "ㅋㅌㅊㅍㅠㅜㅡ")
        val KO_SHIFT = mapOf('ㅂ' to 'ㅃ', 'ㅈ' to 'ㅉ', 'ㄷ' to 'ㄸ', 'ㄱ' to 'ㄲ', 'ㅅ' to 'ㅆ',
            'ㅐ' to 'ㅒ', 'ㅔ' to 'ㅖ')

        val SYM_ROWS = listOf(
            "!@#$%^&*()",
            "-_=+[]{}\\|",
            ";:'\",./?~`",
            "৳₹€£°§©®™")

        val NAMES = arrayOf("বাংলা", "English", "한국어", "সংখ্যা", "প্রতীক")
        val LANGS = arrayOf("bn-BD", "en-US", "ko-KR", "en-US", "en-US")
        val LANGNAMES = arrayOf("Bengali", "English", "Korean", "English", "English")
        const val BN_DIGITS = "০১২৩৪৫৬৭৮৯"
        const val MIC_ON = 0xFFC43A2F.toInt()
    }

    private lateinit var prefs: Prefs
    private lateinit var db: Db
    private var th = Themes.get(0)

    private var mode = M_BN
    private var lastMode = M_BN
    private var shift = false
    private var ctrl = false
    private var panel = false

    private val avro = StringBuilder()
    private val ko = mutableListOf<Char>()
    private val typed = StringBuilder()

    private lateinit var rootView: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var keysBox: LinearLayout
    private lateinit var status: TextView

    private var sr: SpeechRecognizer? = null
    private var micOn = false
    private val ui = Handler(Looper.getMainLooper())

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        db = Db(this)
        th = Themes.get(prefs.theme)
    }

    /* ------------------------------------------------------------------ view */

    override fun onCreateInputView(): View {
        th = Themes.get(prefs.theme)
        rootView = LinearLayout(this)
        rootView.orientation = LinearLayout.VERTICAL
        rootView.setBackgroundColor(th.bg)
        rootView.setPadding(dp(4), dp(4), dp(4), dp(6))

        topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        rootView.addView(topBar)

        keysBox = LinearLayout(this)
        keysBox.orientation = LinearLayout.VERTICAL
        rootView.addView(keysBox)

        buildTop()
        build()
        return rootView
    }

    private fun buildTop() {
        topBar.removeAllViews()
        status = TextView(this)
        status.textSize = 13f
        status.setTextColor(th.text)
        status.setPadding(dp(10), dp(2), dp(6), dp(4))
        status.isSingleLine = true
        status.text = NAMES[mode]
        topBar.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        topBar.addView(key("📌", 1f, th.fn, 40) { panel = !panel; build() })
        topBar.addView(key("⚙", 1f, th.fn, 40) { openSettings() })
        topBar.addView(key("🎤", 1f, if (micOn) MIC_ON else th.accent, 40) { toggleMic() })
    }

    private fun applyTheme() {
        if (!::rootView.isInitialized) return
        rootView.setBackgroundColor(th.bg)
        buildTop()
        build()
    }

    private fun row(): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        return r
    }

    private fun key(label: String, w: Float = 1f, bg: Int = th.key, h: Int = 0,
                    hold: (() -> Unit)? = null, tap: () -> Unit): View {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.setTextColor(th.text)
        b.textSize = 15f
        b.setPadding(0, 0, 0, 0)
        b.minHeight = 0
        b.minimumHeight = 0
        b.stateListAnimator = null
        b.isSoundEffectsEnabled = false
        val g = GradientDrawable()
        g.setColor(bg)
        g.cornerRadius = dp(9).toFloat()
        b.background = g
        val hh = if (h == 0) prefs.keyHeight else h
        val lp = LinearLayout.LayoutParams(0, dp(hh), w)
        lp.setMargins(dp(2), dp(3), dp(2), dp(3))
        b.layoutParams = lp
        b.setOnClickListener { tap(); feedback(b) }
        val hd = hold
        if (hd != null) b.setOnLongClickListener { hd(); feedback(b); true }
        return b
    }

    private fun feedback(v: View) {
        if (prefs.sound) v.playSoundEffect(SoundEffectConstants.CLICK)
        if (prefs.vibrate) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun build() {
        if (!::keysBox.isInitialized) return
        keysBox.removeAllViews()
        if (panel) { buildPanel(); return }
        when (mode) {
            M_BN, M_EN -> buildLetters()
            M_KO -> buildKorean()
            M_NUM -> buildNum()
            else -> buildSym()
        }
    }

    private fun buildLetters() {
        val r0 = row()
        "1234567890".forEach { d ->
            val lb = if (mode == M_BN && prefs.banglaDigits) "$d\n${BN_DIGITS[d - '0']}" else "$d"
            r0.addView(key(lb) {
                if (mode == M_BN) avroKey(d) else { flush(); commit(d.toString()) }
            })
        }
        keysBox.addView(r0)

        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { i, s ->
            val r = row()
            if (i == 2) r.addView(key("⇧", 1.5f, if (shift) th.accent else th.fn) { shift = !shift; build() })
            s.forEach { c -> r.addView(key(label(c)) { onLetter(c) }) }
            if (i == 2) r.addView(key("⌫", 1.5f, th.fn, hold = { clearAll() }) { back() })
            keysBox.addView(r)
        }
        keysBox.addView(bottomRow())
    }

    private fun buildKorean() {
        KO_ROWS.forEachIndexed { i, s ->
            val r = row()
            if (i == 2) r.addView(key("⇧", 1.5f, if (shift) th.accent else th.fn) { shift = !shift; build() })
            s.forEach { j ->
                val out = if (shift) (KO_SHIFT[j] ?: j) else j
                r.addView(key(out.toString()) { koKey(out) })
            }
            if (i == 2) r.addView(key("⌫", 1.5f, th.fn, hold = { clearAll() }) { back() })
            keysBox.addView(r)
        }
        keysBox.addView(bottomRow())
    }

    private fun buildNum() {
        listOf("123", "456", "789", "-0.").forEach { s ->
            val r = row()
            s.forEach { c ->
                val bn = prefs.numBangla && c.isDigit()
                val lb = if (bn) "$c\n${BN_DIGITS[c - '0']}" else c.toString()
                r.addView(key(lb, 1f, th.key, 52) {
                    flush()
                    commit(if (bn) BN_DIGITS[c - '0'].toString() else c.toString())
                })
            }
            keysBox.addView(r)
        }
        val b = row()
        b.addView(key("🌐", 1.2f, th.fn) { switchLang() })
        b.addView(key("অABC", 1.6f, th.fn) { mode = lastMode; build() })
        b.addView(key("০/1", 1.4f, th.fn) { prefs.numBangla = !prefs.numBangla; build() })
        b.addView(key("space", 3f) { punct(" ") })
        b.addView(key("⌫", 1.4f, th.fn, hold = { clearAll() }) { back() })
        b.addView(key("↵", 1.4f, th.fn) { enter() })
        keysBox.addView(b)
    }

    private fun buildSym() {
        SYM_ROWS.forEach { s ->
            val r = row()
            s.forEach { c -> r.addView(key(c.toString()) { flush(); commit(c.toString()) }) }
            keysBox.addView(r)
        }
        val b = row()
        b.addView(key("🌐", 1.2f, th.fn) { switchLang() })
        b.addView(key("অABC", 1.6f, th.fn) { mode = lastMode; build() })
        b.addView(key("১২৩", 1.4f, th.fn) { mode = M_NUM; build() })
        b.addView(key("space", 3f) { punct(" ") })
        b.addView(key("⌫", 1.4f, th.fn, hold = { clearAll() }) { back() })
        b.addView(key("↵", 1.4f, th.fn) { enter() })
        keysBox.addView(b)
    }

    private fun bottomRow(): LinearLayout {
        val b = row()
        b.addView(key("🌐", 1.2f, th.fn) { switchLang() })
        b.addView(key(if (mode == M_BN) "১২৩" else "123", 1.4f, th.fn) { mode = M_NUM; build() })
        b.addView(key(if (ctrl) "Ctrl•" else "Ctrl", 1.3f, if (ctrl) th.accent else th.fn) {
            ctrl = !ctrl; build()
        })
        b.addView(key(spaceLabel(), 4f) { punct(" ") })
        b.addView(key(if (mode == M_BN) "।" else ".", 1f) { punct(if (mode == M_BN) "।" else ".") })
        b.addView(key("↵", 1.3f, th.fn) { enter() })
        return b
    }

    private fun spaceLabel() = when (mode) {
        M_BN -> "বাংলা"
        M_EN -> "English"
        M_KO -> "한글"
        else -> "space"
    }

    private fun buildPanel() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val title = TextView(this)
        title.text = "📌 পিন করা লেখা — ট্যাপ করে বসান"
        title.setTextColor(th.text)
        title.textSize = 14f
        title.setPadding(dp(10), dp(8), dp(10), dp(6))
        col.addView(title)

        val pinned = db.pinned()
        if (pinned.isEmpty()) {
            val e = TextView(this)
            e.text = "কোনো পিন করা লেখা নেই।\nঅ্যাপের তালিকা থেকে লেখা চেপে \"পিন করুন\" বেছে নিন।"
            e.setTextColor(th.sub)
            e.textSize = 13f
            e.setPadding(dp(10), dp(6), dp(10), dp(6))
            col.addView(e)
        } else {
            pinned.forEach { r ->
                val b = Button(this)
                b.text = r.txt.take(90)
                b.isAllCaps = false
                b.setTextColor(th.text)
                b.textSize = 14f
                val g = GradientDrawable()
                g.setColor(th.key)
                g.cornerRadius = dp(9).toFloat()
                b.background = g
                b.setOnClickListener { panel = false; commit(r.txt + " "); build() }
                val lp = LinearLayout.LayoutParams(-1, dp(44))
                lp.setMargins(dp(4), dp(2), dp(4), dp(2))
                col.addView(b, lp)
            }
        }

        val close = Button(this)
        close.text = "✕ বন্ধ করুন"
        close.isAllCaps = false
        close.setTextColor(th.text)
        val g2 = GradientDrawable()
        g2.setColor(th.fn)
        g2.cornerRadius = dp(9).toFloat()
        close.background = g2
        close.setOnClickListener { panel = false; build() }
        val lp2 = LinearLayout.LayoutParams(-1, dp(42))
        lp2.setMargins(dp(4), dp(6), dp(4), dp(4))
        col.addView(close, lp2)

        val sv = ScrollView(this)
        sv.addView(col)
        keysBox.addView(sv, LinearLayout.LayoutParams(-1, dp(250)))
    }

    /* --------------------------------------------------------------- typing */

    private fun label(c: Char): String =
        if (mode == M_BN) (if (shift) c.uppercase() else "$c\n${HINT[c]}")
        else (if (shift) c.uppercase() else c.toString())

    private fun onLetter(c: Char) {
        if (ctrl && mode != M_KO) {
            ctrl = false
            build()
            shortcut(c)
            return
        }
        val sh = shift
        if (sh) shift = false
        when (mode) {
            M_BN -> avroKey(if (sh) c.uppercaseChar() else c)
            M_EN -> { flush(); commit((if (sh) c.uppercaseChar() else c).toString()) }
        }
        if (sh) build()
    }

    private fun commit(s: String) {
        currentInputConnection?.commitText(s, 1)
        typed.append(s)
    }

    private fun avroKey(ch: Char) {
        avro.append(ch)
        currentInputConnection?.setComposingText(Avro.convert(avro.toString()), 1)
    }

    private fun koKey(j: Char) {
        val out = Hangul.feed(ko, j)
        if (out.isNotEmpty()) { currentInputConnection?.commitText(out, 1); typed.append(out) }
        currentInputConnection?.setComposingText(Hangul.compose(ko), 1)
    }

    private fun flush() {
        if (avro.isNotEmpty()) {
            val t = Avro.convert(avro.toString())
            avro.setLength(0)
            currentInputConnection?.commitText(t, 1)
            typed.append(t)
        }
        if (ko.isNotEmpty()) {
            val t = Hangul.compose(ko)
            ko.clear()
            currentInputConnection?.commitText(t, 1)
            typed.append(t)
        }
    }

    private fun punct(s: String) {
        flush()
        commit(s)
        if (prefs.autoSpace && (s == "।" || s == "." || s == "," || s == "?" || s == "!")) commit(" ")
    }

    private fun enter() {
        flush()
        saveTyped()
        if (!sendDefaultEditorAction(true)) currentInputConnection?.commitText("\n", 1)
    }

    private fun back() {
        if (avro.isNotEmpty()) {
            avro.deleteCharAt(avro.length - 1)
            currentInputConnection?.setComposingText(Avro.convert(avro.toString()), 1)
            return
        }
        if (ko.isNotEmpty()) {
            ko.removeAt(ko.size - 1)
            currentInputConnection?.setComposingText(Hangul.compose(ko), 1)
            return
        }
        currentInputConnection?.deleteSurroundingText(1, 0)
        if (typed.isNotEmpty()) typed.deleteCharAt(typed.length - 1)
    }

    /** Long-press on ⌫ — wipe the whole text at once. */
    private fun clearAll() {
        flush()
        val conn = currentInputConnection ?: return
        conn.performContextMenuAction(android.R.id.selectAll)
        conn.commitText("", 1)
        typed.setLength(0)
        toast("সব লেখা মুছে ফেলা হয়েছে")
    }

    private fun saveTyped() {
        val t = typed.toString()
        typed.setLength(0)
        if (t.isNotBlank()) db.add(t)
    }

    /* ------------------------------------------------------ copy / paste etc */

    private fun shortcut(c: Char) {
        val conn = currentInputConnection ?: return
        when (c) {
            'c' -> { flush(); conn.performContextMenuAction(android.R.id.copy); toast("কপি হয়েছে") }
            'v' -> paste()
            'x' -> { flush(); conn.performContextMenuAction(android.R.id.cut); toast("কাট হয়েছে") }
            'a' -> { flush(); conn.performContextMenuAction(android.R.id.selectAll); toast("সব সিলেক্ট") }
            'z' -> conn.performContextMenuAction(android.R.id.undo)
            'y' -> conn.performContextMenuAction(android.R.id.redo)
        }
    }

    private fun paste() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val t = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this).toString() else ""
        if (t.isEmpty()) { toast("ক্লিপবোর্ড খালি"); return }
        flush()
        commit(t)
    }

    private fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    private fun openSettings() {
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        i.putExtra("settings", true)
        startActivity(i)
    }

    private fun switchLang() {
        flush()
        if (micOn) stopMic()
        val order = intArrayOf(M_BN, M_EN, M_KO)
        val i = order.indexOf(mode)
        mode = if (i >= 0) order[(i + 1) % order.size] else M_BN
        lastMode = mode
        shift = false
        ctrl = false
        panel = false
        updateStatus()
        build()
    }

    private fun updateStatus() {
        if (::status.isInitialized) status.text = NAMES[mode]
    }

    /* ------------------------------------------------------------ lifecycle */

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        val cls = (attribute?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        mode = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> M_NUM
            else -> if (mode == M_NUM || mode == M_SYM) lastMode else mode
        }
        shift = false
        ctrl = false
        updateStatus()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val t = Themes.get(prefs.theme)
        if (t.name != th.name) { th = t; applyTheme() }
        updateStatus()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        flush()
        saveTyped()
        stopMic()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        sr?.destroy()
        super.onDestroy()
    }

    /* ---------------------------------------------------------------- voice */

    private fun toggleMic() { if (micOn) stopMic() else startMic() }

    private fun startMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("আগে অ্যাপ খুলে মাইক্রোফোনের অনুমতি দিন")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("এই ফোনে ভয়েস শনাক্তকরণ নেই")
            return
        }
        flush()
        micOn = true
        sr = SpeechRecognizer.createSpeechRecognizer(this)
        sr?.setRecognitionListener(listener)
        listen()
        status.text = "🎤 শুনছি…"
        build()
    }

    private fun stopMic() {
        val was = micOn
        micOn = false
        sr?.destroy()
        sr = null
        currentInputConnection?.finishComposingText()
        if (was) { updateStatus(); build() }
    }

    private fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGS[mode])
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
        sr?.startListening(i)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}

        /** Live captioning: the text appears while you are still speaking. */
        override fun onPartialResults(b: Bundle?) {
            val p = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!micOn || p.isNullOrBlank()) return
            status.text = "🎤 $p"
            currentInputConnection?.setComposingText(p, 1)
        }

        override fun onResults(b: Bundle?) {
            val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!t.isNullOrBlank()) handle(t) else currentInputConnection?.finishComposingText()
            if (micOn) ui.postDelayed({ if (micOn) listen() }, 150)
        }

        override fun onError(e: Int) {
            if (!micOn) return
            when (e) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    ui.postDelayed({ if (micOn) listen() }, 200)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    toast("মাইক্রোফোনের অনুমতি দিন")
                    stopMic()
                }
                else -> {
                    stopMic()
                    toast("ভয়েস ত্রুটি ($e), আবার চাপুন")
                }
            }
        }
    }

    private fun handle(text: String) {
        val key = prefs.key
        if (key.isBlank()) { voiceCommit(text); return }
        val lang = LANGNAMES[mode]
        Thread {
            try {
                val fixed = Gemini.fix(key, prefs.model, text, lang)
                ui.post { voiceCommit(fixed) }
            } catch (e: ApiErr) {
                ui.post { toast(e.msg); voiceCommit(text) }
            }
        }.start()
    }

    private fun voiceCommit(s: String) {
        currentInputConnection?.commitText("$s ", 1)
        typed.append("$s ")
        saveTyped()
        if (micOn) status.text = "🎤 শুনছি…"
    }
}
