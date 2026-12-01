package com.bangla.keyboard

import android.Manifest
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
import android.view.View
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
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
        val HINT = mapOf('q' to "ক", 'w' to "ও", 'e' to "এ", 'r' to "র", 't' to "ত", 'y' to "য়", 'u' to "উ",
            'i' to "ই", 'o' to "অ", 'p' to "প", 'a' to "আ", 's' to "স", 'd' to "দ", 'f' to "ফ", 'g' to "গ",
            'h' to "হ", 'j' to "জ", 'k' to "ক", 'l' to "ল", 'z' to "য", 'x' to "ক্স", 'c' to "চ", 'v' to "ভ",
            'b' to "ব", 'n' to "ন", 'm' to "ম")
        val KO = mapOf('q' to 'ㅂ', 'w' to 'ㅈ', 'e' to 'ㄷ', 'r' to 'ㄱ', 't' to 'ㅅ', 'y' to 'ㅛ', 'u' to 'ㅕ',
            'i' to 'ㅑ', 'o' to 'ㅐ', 'p' to 'ㅔ', 'a' to 'ㅁ', 's' to 'ㄴ', 'd' to 'ㅇ', 'f' to 'ㄹ', 'g' to 'ㅎ',
            'h' to 'ㅗ', 'j' to 'ㅓ', 'k' to 'ㅏ', 'l' to 'ㅣ', 'z' to 'ㅋ', 'x' to 'ㅌ', 'c' to 'ㅊ', 'v' to 'ㅍ',
            'b' to 'ㅠ', 'n' to 'ㅜ', 'm' to 'ㅡ')
        val KOS = mapOf('q' to 'ㅃ', 'w' to 'ㅉ', 'e' to 'ㄸ', 'r' to 'ㄲ', 't' to 'ㅆ', 'o' to 'ㅒ', 'p' to 'ㅖ')
        val NAMES = arrayOf("বাংলা (অভ্র)", "English", "한국어")
        val LANGS = arrayOf("bn-BD", "en-US", "ko-KR")
        val LANGNAMES = arrayOf("Bengali", "English", "Korean")
        const val KEYC = 0xFF2A322E.toInt()
        const val FNC = 0xFF39433E.toInt()
        const val ACC = 0xFF3FBF93.toInt()
    }

    private var mode = 0
    private var shift = false
    private val avro = StringBuilder()
    private val ko = mutableListOf<Char>()
    private val typed = StringBuilder()
    private lateinit var db: Db
    private lateinit var status: TextView
    private lateinit var keysBox: LinearLayout
    private var sr: SpeechRecognizer? = null
    private var micOn = false
    private val ui = Handler(Looper.getMainLooper())
    private val ic: InputConnection? get() = currentInputConnection

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    override fun onCreate() { super.onCreate(); db = Db(this) }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(0xFF1B211E.toInt())
        root.setPadding(dp(4), dp(4), dp(4), dp(6))
        status = TextView(this)
        status.textSize = 13f
        status.setTextColor(0xFFE8ECE9.toInt())
        status.setPadding(dp(8), dp(2), dp(8), dp(4))
        status.text = NAMES[mode]
        keysBox = LinearLayout(this)
        keysBox.orientation = LinearLayout.VERTICAL
        root.addView(status)
        root.addView(keysBox)
        build()
        return root
    }

    private fun row(): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        return r
    }

    private fun key(label: String, w: Float = 1f, bg: Int = KEYC, tap: () -> Unit): View {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.setTextColor(0xFFE8ECE9.toInt())
        b.textSize = 15f
        b.setPadding(0, 0, 0, 0)
        b.minHeight = 0
        b.minimumHeight = 0
        b.stateListAnimator = null
        val g = GradientDrawable()
        g.setColor(bg)
        g.cornerRadius = dp(8).toFloat()
        b.background = g
        val lp = LinearLayout.LayoutParams(0, dp(48), w)
        lp.setMargins(dp(2), dp(3), dp(2), dp(3))
        b.layoutParams = lp
        b.setOnClickListener { tap() }
        return b
    }

    private fun koChar(c: Char, sh: Boolean): Char = (if (sh) KOS[c] else null) ?: KO[c]!!

    private fun label(c: Char): String = when (mode) {
        0 -> if (shift) c.uppercase() else "$c\n${HINT[c]}"
        1 -> if (shift) c.uppercase() else c.toString()
        else -> koChar(c, shift).toString()
    }

    private fun build() {
        keysBox.removeAllViews()
        val r0 = row()
        "1234567890".forEach { d ->
            val lb = if (mode == 0) "$d\n${"০১২৩৪৫৬৭৮৯"[d - '0']}" else "$d"
            r0.addView(key(lb) { if (mode == 0) avroKey(d) else { flush(); commit(d.toString()) } })
        }
        keysBox.addView(r0)
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { i, s ->
            val r = row()
            if (i == 2) r.addView(key("⇧", 1.5f, if (shift) ACC else FNC) { shift = !shift; build() })
            s.forEach { c -> r.addView(key(label(c)) { onLetter(c) }) }
            if (i == 2) r.addView(key("⌫", 1.5f, FNC) { back() })
            keysBox.addView(r)
        }
        val b = row()
        b.addView(key("🌐", 1.2f, FNC) { switchLang() })
        b.addView(key("🎤", 1.2f, if (micOn) 0xFFC43A2F.toInt() else ACC) { toggleMic() })
        b.addView(key(",") { punct(",") })
        b.addView(key(NAMES[mode], 3.5f) { punct(" ") })
        b.addView(key(if (mode == 0) "।" else ".") { punct(if (mode == 0) "।" else ".") })
        b.addView(key("↵", 1.2f, FNC) { enter() })
        keysBox.addView(b)
    }

    private fun switchLang() {
        flush(); mode = (mode + 1) % 3; shift = false
        status.text = NAMES[mode]
        if (micOn) { stopMic() }
        build()
    }

    private fun onLetter(c: Char) {
        val sh = shift
        if (sh) shift = false
        when (mode) {
            0 -> avroKey(if (sh) c.uppercaseChar() else c)
            1 -> { flush(); commit((if (sh) c.uppercaseChar() else c).toString()) }
            else -> koKey(koChar(c, sh))
        }
        if (sh) build()
    }

    private fun commit(s: String) { ic?.commitText(s, 1); typed.append(s) }

    private fun avroKey(ch: Char) {
        avro.append(ch)
        ic?.setComposingText(Avro.convert(avro.toString()), 1)
    }

    private fun koKey(j: Char) {
        val out = Hangul.feed(ko, j)
        if (out.isNotEmpty()) { ic?.commitText(out, 1); typed.append(out) }
        ic?.setComposingText(Hangul.compose(ko), 1)
    }

    private fun flush() {
        if (avro.isNotEmpty()) {
            val t = Avro.convert(avro.toString()); avro.setLength(0)
            ic?.commitText(t, 1); typed.append(t)
        }
        if (ko.isNotEmpty()) {
            val t = Hangul.compose(ko); ko.clear()
            ic?.commitText(t, 1); typed.append(t)
        }
    }

    private fun punct(s: String) { flush(); commit(s) }

    private fun enter() {
        flush(); saveTyped()
        if (!sendDefaultEditorAction(true)) ic?.commitText("\n", 1)
    }

    private fun back() {
        if (avro.isNotEmpty()) {
            avro.deleteCharAt(avro.length - 1)
            ic?.setComposingText(Avro.convert(avro.toString()), 1)
            return
        }
        if (ko.isNotEmpty()) {
            ko.removeAt(ko.size - 1)
            ic?.setComposingText(Hangul.compose(ko), 1)
            return
        }
        ic?.deleteSurroundingText(1, 0)
        if (typed.isNotEmpty()) typed.deleteCharAt(typed.length - 1)
    }

    private fun saveTyped() {
        val t = typed.toString(); typed.setLength(0)
        if (t.isNotBlank()) db.add(t)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        flush(); saveTyped(); stopMic()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() { sr?.destroy(); super.onDestroy() }

    /* ---------- voice typing ---------- */
    private fun toggleMic() { if (micOn) stopMic() else startMic() }

    private fun startMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.text = "আগে অ্যাপ খুলে মাইক্রোফোনের অনুমতি দিন"; return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "এই ফোনে ভয়েস শনাক্তকরণ নেই"; return
        }
        flush()
        micOn = true
        sr = SpeechRecognizer.createSpeechRecognizer(this)
        sr?.setRecognitionListener(listener)
        listen()
        status.text = "শুনছি…"
        build()
    }

    private fun stopMic() {
        val was = micOn
        micOn = false
        sr?.destroy(); sr = null
        if (was && ::keysBox.isInitialized) { status.text = NAMES[mode]; build() }
    }

    private fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGS[mode])
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        sr?.startListening(i)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(b: Bundle?) {
            val p = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (micOn && !p.isNullOrEmpty()) status.text = "শুনছি… $p"
        }
        override fun onResults(b: Bundle?) {
            val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!t.isNullOrBlank()) handle(t)
            if (micOn) ui.postDelayed({ if (micOn) listen() }, 250)
        }
        override fun onError(e: Int) {
            if (!micOn) return
            when (e) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    ui.postDelayed({ if (micOn) listen() }, 300)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    status.text = "মাইক্রোফোনের অনুমতি দিন"; stopMic()
                }
                else -> { stopMic(); status.text = "ভয়েস ত্রুটি ($e), আবার চাপুন" }
            }
        }
    }

    private fun handle(text: String) {
        val sp = getSharedPreferences("p", 0)
        val key = sp.getString("key", "") ?: ""
        val model = sp.getString("model", "gemini-2.5-flash") ?: "gemini-2.5-flash"
        val lang = LANGNAMES[mode]
        if (key.isBlank()) { voiceCommit(text); return }
        Thread {
            try {
                val fixed = Gemini.fix(key, model, text, lang)
                ui.post { voiceCommit(fixed) }
            } catch (e: ApiErr) {
                ui.post { status.text = e.msg; voiceCommit(text) }
            }
        }.start()
    }

    private fun voiceCommit(s: String) {
        flush(); commit("$s "); saveTyped()
    }
}
