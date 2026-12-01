package com.bangla.keyboard

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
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

        const val P_NONE = 0
        const val P_PIN = 1
        const val P_EMOJI = 2

        val HINT = mapOf('q' to "ক", 'w' to "ব", 'e' to "এ", 'r' to "র", 't' to "ত", 'y' to "য়", 'u' to "উ",
            'i' to "ই", 'o' to "অ", 'p' to "প", 'a' to "আ", 's' to "স", 'd' to "দ", 'f' to "ফ", 'g' to "গ",
            'h' to "হ", 'j' to "জ", 'k' to "ক", 'l' to "ল", 'z' to "য", 'x' to "ক্স", 'c' to "চ", 'v' to "ভ",
            'b' to "ব", 'n' to "ন", 'm' to "ম")

        /** 두벌식 — the standard Korean keyboard on QWERTY key positions. */
        val KO = mapOf('q' to 'ㅂ', 'w' to 'ㅈ', 'e' to 'ㄷ', 'r' to 'ㄱ', 't' to 'ㅅ', 'y' to 'ㅛ', 'u' to 'ㅕ',
            'i' to 'ㅑ', 'o' to 'ㅐ', 'p' to 'ㅔ', 'a' to 'ㅁ', 's' to 'ㄴ', 'd' to 'ㅇ', 'f' to 'ㄹ', 'g' to 'ㅎ',
            'h' to 'ㅗ', 'j' to 'ㅓ', 'k' to 'ㅏ', 'l' to 'ㅣ', 'z' to 'ㅋ', 'x' to 'ㅌ', 'c' to 'ㅊ', 'v' to 'ㅍ',
            'b' to 'ㅠ', 'n' to 'ㅜ', 'm' to 'ㅡ')
        val KOS = mapOf('q' to 'ㅃ', 'w' to 'ㅉ', 'e' to 'ㄸ', 'r' to 'ㄲ', 't' to 'ㅆ', 'o' to 'ㅒ', 'p' to 'ㅖ')

        /** Two pages of symbols — the "১/২ ২/২" key flips between them. */
        val SYM_PAGES = listOf(
            listOf(
                "!@#$%^&*()",
                "-_=+[]{}\\|",
                ";:'\",./?~`",
                "৳₹€£¥°§©®™"),
            listOf(
                "±×÷≠≤≥∞√π∆",
                "←↑→↓↔•·…¿¡¶",
                "«»‹›“”‘’–—",
                "€¢₩₺₽₴¤‰№†"))

        val NUMSYM = mapOf('1' to "!", '2' to "@", '3' to "#", '4' to "$", '5' to "%",
            '6' to "^", '7' to "&", '8' to "*", '9' to "(", '0' to ")")

        val EMOJI = ("😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😙 😚 😋 😛 😝 😜 🤪 🤨 🧐 🤓 😎 🥳 " +
            "😏 😒 😞 😔 😟 😕 🙁 😣 😖 😫 😩 🥺 😢 😭 😤 😠 😡 🤬 🤯 😳 🥵 🥶 😱 😨 😰 😥 😓 🤗 🤔 🤭 🤫 🤥 " +
            "😶 😐 😑 😬 🙄 😯 😦 😧 😮 😲 🥱 😴 🤤 😪 😵 🤐 🥴 🤢 🤮 🤧 😷 🤒 🤕 👍 👎 👌 ✌️ 🤞 🤟 🤘 🤙 👋 " +
            "🙏 💪 👏 🙌 🤝 ❤️ 🧡 💛 💚 💙 💜 🖤 🤍 💔 💯 🔥 ⭐ ✨ 🎉 🎊 🎁 🎂 🍎 🍌 🍕 🍔 🍟 🍰 ☕ 🍵 ⚽ 🏏 " +
            "🎵 🎶 📱 💻 📷 🚗 ✈️ 🌙 ☀️ 🌧️ 🌈 🌸 🌹 🌺 🍀 🐱 🐶 🐦").split(" ")

        val NAMES = arrayOf("বাংলা", "English", "한국어", "সংখ্যা", "প্রতীক")
        val LANGS = arrayOf("bn-BD", "en-US", "ko-KR", "en-US", "en-US")
        val LANGNAMES = arrayOf("Bengali", "English", "Korean", "English", "English")
        const val BN_DIGITS = "০১২৩৪৫৬৭৮৯"
        const val MIC_ON = 0xFFC43A2F.toInt()
        const val GLYPH_MIC = 1
        const val GLYPH_SHIFT = 2
        const val GLYPH_BACK = 3
        const val GLYPH_ENTER = 4
        const val GLYPH_LEFT = 5
        const val GLYPH_RIGHT = 6
    }

    private lateinit var prefs: Prefs
    private lateinit var db: Db
    private var th = Themes.get(0)

    private var mode = M_BN
    private var lastMode = M_BN
    private var shift = false
    private var panel = P_NONE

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

    /* ------------------------------------------------------------------ look */

    private fun blend(a: Int, b: Int, f: Float): Int {
        fun ch(s: Int): Int {
            val av = (a shr s) and 0xFF
            val bv = (b shr s) and 0xFF
            return (av + (bv - av) * f).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun round(color: Int, radius: Int, stroke: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radius).toFloat()
        if (stroke != 0) g.setStroke(dp(2), stroke)
        return g
    }

    /** Rounded key with a soft "pressed" state instead of the default old button look. */
    private fun keyBg(color: Int, stroke: Int = 0, radius: Int = 12): Drawable {
        val normal = round(color, radius, stroke)
        val pressed = round(blend(color, 0xFFFFFFFF.toInt(), 0.24f), radius, stroke)
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    private fun style(tv: TextView, size: Float, gravity: Int) {
        tv.gravity = gravity
        tv.setTextColor(th.text)
        tv.textSize = size
        tv.includeFontPadding = false
        tv.isClickable = true
        tv.isFocusable = false
        tv.isSoundEffectsEnabled = false
    }

    /* ------------------------------------------------------------------ view */

    override fun onCreateInputView(): View {
        th = Themes.get(prefs.theme)
        rootView = LinearLayout(this)
        rootView.orientation = LinearLayout.VERTICAL
        rootView.setBackgroundColor(th.bg)
        rootView.setPadding(dp(5), dp(5), dp(5), dp(7))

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
        style(status, 14f, Gravity.CENTER_VERTICAL or Gravity.START)
        status.isClickable = false
        status.setPadding(dp(12), 0, dp(8), 0)
        status.isSingleLine = true
        status.text = NAMES[mode]
        topBar.addView(status, LinearLayout.LayoutParams(0, dp(46), 1f))
        topBar.addView(key("📌", 1f, th.fn, 42, 15f) { panel = if (panel == P_PIN) P_NONE else P_PIN; build() })
        topBar.addView(key("😊", 1f, th.fn, 42, 15f) { panel = if (panel == P_EMOJI) P_NONE else P_EMOJI; build() })
        topBar.addView(key("⚙", 1f, th.fn, 42, 15f) { openSettings() })
        topBar.addView(micKey())
    }

    /** The mic key — a drawn microphone like the voice buttons in AI apps, red while listening. */
    private fun micKey(): View {
        val f = FrameLayout(this)
        val lp = LinearLayout.LayoutParams(0, dp(46), 1.05f)
        lp.setMargins(dp(3), dp(4), dp(3), dp(4))
        f.layoutParams = lp
        f.background = keyBg(th.key, if (micOn) MIC_ON else 0, (46 * 0.28f).toInt())
        f.isClickable = true
        val icon = Glyph(this, GLYPH_MIC)
        icon.listening = micOn
        f.addView(icon, FrameLayout.LayoutParams(-1, -1))
        f.setOnClickListener { toggleMic(); feedback(f) }
        return f
    }

    /** A vector-style microphone glyph, drawn by hand so it matches AI-app voice buttons. */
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

    /**
     * One key. [sub] is the small hint drawn in the top-right corner (like the reference
     * design), [glyph] draws a vector icon instead of a letter.
     */
    private fun key(label: String, w: Float = 1f, bg: Int = th.key, h: Int = 0, ts: Float = 0f,
                    stroke: Int = 0, hold: (() -> Unit)? = null, sub: String = "",
                    glyph: Int = 0, tap: () -> Unit): View {
        val hh = if (h == 0) prefs.keyHeight else h
        val rad = (hh * 0.28f).toInt()
        val f = FrameLayout(this)
        val lp = LinearLayout.LayoutParams(0, dp(hh), w)
        lp.setMargins(dp(3), dp(4), dp(3), dp(4))
        f.layoutParams = lp
        f.background = keyBg(bg, stroke, rad)
        f.isClickable = true
        if (glyph != 0) {
            val g = Glyph(this, glyph)
            g.tint = th.text
            f.addView(g, FrameLayout.LayoutParams(-1, -1))
        } else {
            val tv = TextView(this)
            tv.text = label
            style(tv, if (ts > 0f) ts else (hh * 0.30f).coerceIn(12f, 27f), Gravity.CENTER)
            f.addView(tv, FrameLayout.LayoutParams(-1, -1))
            if (sub.isNotEmpty()) {
                val st = TextView(this)
                st.text = sub
                st.setTextColor(th.sub)
                st.textSize = (hh * 0.16f).coerceIn(9f, 15f)
                st.includeFontPadding = false
                st.gravity = Gravity.CENTER
                val slp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
                slp.setMargins(0, dp(4), dp(7), 0)
                f.addView(st, slp)
            }
        }
        f.setOnClickListener { tap(); feedback(f) }
        val hd = hold
        if (hd != null) f.setOnLongClickListener { hd(); feedback(f); true }
        return f
    }

    /** Vector icons drawn by hand, so the keys match the reference design. */
    private inner class Glyph(ctx: Context, private val kind: Int) : View(ctx) {
        var tint = 0xFFFFFFFF.toInt()
        var listening = false
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val cx = w / 2f; val cy = h / 2f
            val s = minOf(w, h)
            p.color = if (kind == GLYPH_MIC && listening) MIC_ON else tint
            p.strokeJoin = Paint.Join.ROUND
            p.strokeCap = Paint.Cap.ROUND
            when (kind) {
                GLYPH_MIC -> {
                    val r = s * 0.155f
                    val top = cy - h * 0.5f + h * 0.18f
                    val bot = cy - h * 0.5f + h * 0.55f
                    p.style = Paint.Style.FILL
                    canvas.drawRoundRect(RectF(cx - r, top, cx + r, bot), r, r, p)
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = s * 0.072f
                    val ar = r * 1.9f
                    canvas.drawArc(RectF(cx - ar, top + r * 0.45f, cx + ar, bot + r * 0.65f), 0f, 180f, false, p)
                    canvas.drawLine(cx, bot + r * 0.9f, cx, cy + h * 0.33f, p)
                    canvas.drawLine(cx - r * 0.95f, cy + h * 0.35f, cx + r * 0.95f, cy + h * 0.35f, p)
                    if (listening) {
                        p.style = Paint.Style.FILL
                        canvas.drawCircle(cx, cy - h * 0.38f, r * 0.4f, p)
                    }
                }
                GLYPH_SHIFT -> {
                    val hh = s * 0.30f; val ww = s * 0.34f
                    val path = Path()
                    path.moveTo(cx, cy - hh)
                    path.lineTo(cx - ww, cy)
                    path.lineTo(cx - ww * 0.45f, cy)
                    path.lineTo(cx - ww * 0.45f, cy + hh)
                    path.lineTo(cx + ww * 0.45f, cy + hh)
                    path.lineTo(cx + ww * 0.45f, cy)
                    path.lineTo(cx + ww, cy)
                    path.close()
                    p.style = Paint.Style.FILL
                    canvas.drawPath(path, p)
                }
                GLYPH_BACK -> {
                    val hh = s * 0.26f; val ww = s * 0.40f
                    val path = Path()
                    path.moveTo(cx - ww, cy)
                    path.lineTo(cx - ww * 0.35f, cy - hh)
                    path.lineTo(cx + ww * 0.75f, cy - hh)
                    path.lineTo(cx + ww * 0.75f, cy + hh)
                    path.lineTo(cx - ww * 0.35f, cy + hh)
                    path.close()
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = s * 0.055f
                    canvas.drawPath(path, p)
                    val k = s * 0.10f
                    canvas.drawLine(cx - k, cy - k, cx + k, cy + k, p)
                    canvas.drawLine(cx + k, cy - k, cx - k, cy + k, p)
                }
                GLYPH_ENTER -> {
                    val ww = s * 0.22f; val hh = s * 0.18f
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = s * 0.06f
                    canvas.drawLine(cx + ww, cy - hh, cx - ww * 0.25f, cy - hh, p)
                    canvas.drawLine(cx - ww * 0.25f, cy - hh, cx - ww * 0.25f, cy + hh * 0.6f, p)
                    val path = Path()
                    path.moveTo(cx - ww * 0.75f, cy + hh * 0.15f)
                    path.lineTo(cx - ww * 0.25f, cy + hh)
                    path.lineTo(cx + ww * 0.25f, cy + hh * 0.15f)
                    p.style = Paint.Style.FILL
                    canvas.drawPath(path, p)
                }
                GLYPH_LEFT -> {
                    p.style = Paint.Style.FILL
                    val a = s * 0.20f
                    val path = Path()
                    path.moveTo(cx - a, cy)
                    path.lineTo(cx + a * 0.7f, cy - a * 1.1f)
                    path.lineTo(cx + a * 0.7f, cy + a * 1.1f)
                    path.close()
                    canvas.drawPath(path, p)
                }
                GLYPH_RIGHT -> {
                    p.style = Paint.Style.FILL
                    val a = s * 0.20f
                    val path = Path()
                    path.moveTo(cx + a, cy)
                    path.lineTo(cx - a * 0.7f, cy - a * 1.1f)
                    path.lineTo(cx - a * 0.7f, cy + a * 1.1f)
                    path.close()
                    canvas.drawPath(path, p)
                }
            }
        }
    }

    /** Full-width row (used in the pin / emoji panels). */
    private fun wide(label: String, bg: Int, h: Int, ts: Float, tap: () -> Unit): View {
        val tv = TextView(this)
        tv.text = label
        tv.setPadding(dp(16), 0, dp(16), 0)
        style(tv, ts, Gravity.CENTER_VERTICAL or Gravity.START)
        tv.background = keyBg(bg)
        val lp = LinearLayout.LayoutParams(-1, dp(h))
        lp.setMargins(dp(6), dp(3), dp(6), dp(3))
        tv.layoutParams = lp
        tv.setOnClickListener { tap(); feedback(tv) }
        return tv
    }

    private fun feedback(v: View) {
        if (prefs.sound) v.playSoundEffect(SoundEffectConstants.CLICK)
        if (prefs.vibrate) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private var repRunnable: Runnable? = null
    private var downAt = 0L

    private fun stopRepeat() {
        repRunnable?.let { ui.removeCallbacks(it) }
        repRunnable = null
    }

    /**
     * Backspace. Tap = one character. Hold = fast repeated delete, speeding up as you keep
     * holding; hold very long (>2.6s) and the rest of the text is wiped at once.
     */
    private fun backspaceKey(w: Float = 1.6f): View {
        val hh = prefs.keyHeight
        val f = FrameLayout(this)
        f.background = keyBg(th.fn, 0, (hh * 0.28f).toInt())
        val lp = LinearLayout.LayoutParams(0, dp(hh), w)
        lp.setMargins(dp(3), dp(4), dp(3), dp(4))
        f.layoutParams = lp
        f.isClickable = true
        val g = Glyph(this, GLYPH_BACK)
        g.tint = th.text
        f.addView(g, FrameLayout.LayoutParams(-1, -1))
        f.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    feedback(v)
                    downAt = SystemClock.uptimeMillis()
                    var d = 300L
                    val r = object : Runnable {
                        override fun run() {
                            if (SystemClock.uptimeMillis() - downAt > 3500) {
                                stopRepeat()
                                v.isPressed = false
                                clearAll()
                                return
                            }
                            back()
                            if (prefs.vibrate) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            d = (d * 0.68).toLong().coerceAtLeast(26L)
                            ui.postDelayed(this, d)
                        }
                    }
                    repRunnable = r
                    ui.postDelayed(r, d)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    stopRepeat()
                    v.isPressed = false
                    if (SystemClock.uptimeMillis() - downAt < 300) back()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    stopRepeat()
                    v.isPressed = false
                    true
                }
                else -> false
            }
        }
        return f
    }

    /**
     * Spacebar in the reference style: the language name in the middle, cursor arrows at the
     * ends. Tap = space, long press = switch language.
     */
    private fun spaceBar(w: Float): View {
        val hh = prefs.keyHeight
        val f = FrameLayout(this)
        val lp = LinearLayout.LayoutParams(0, dp(hh), w)
        lp.setMargins(dp(3), dp(4), dp(3), dp(4))
        f.layoutParams = lp
        f.background = keyBg(th.key, 0, (hh * 0.28f).toInt())
        f.isClickable = true

        val lbl = TextView(this)
        lbl.text = spaceLabel()
        style(lbl, (hh * 0.26f).coerceIn(11f, 22f), Gravity.CENTER)
        f.addView(lbl, FrameLayout.LayoutParams(-1, -1))

        val left = Glyph(this, GLYPH_LEFT)
        left.tint = th.text
        left.isClickable = true
        val llp = FrameLayout.LayoutParams(dp(26), dp(26), Gravity.START or Gravity.CENTER_VERTICAL)
        llp.setMargins(dp(12), 0, 0, 0)
        f.addView(left, llp)
        left.setOnClickListener { moveCursor(true); feedback(f) }

        val right = Glyph(this, GLYPH_RIGHT)
        right.tint = th.text
        right.isClickable = true
        val rlp = FrameLayout.LayoutParams(dp(26), dp(26), Gravity.END or Gravity.CENTER_VERTICAL)
        rlp.setMargins(0, 0, dp(12), 0)
        f.addView(right, rlp)
        right.setOnClickListener { moveCursor(false); feedback(f) }

        f.setOnClickListener { space(); feedback(f) }
        f.setOnLongClickListener { switchLang(); feedback(f); true }
        return f
    }

    private var symPage = 0

    /* ---------------------------------------------------- Korean layout state */
    private var koShift = false                 // 세벌식 윗글쇠 layer
    private val cjSeq = StringBuilder()         // 천지인: the ㅣ ㆍ ㅡ presses so far
    private var cjFed: Char? = null             // 천지인: vowel sitting in the composing syllable
    private var cjCon: Char = ' '               // 천지인: consonant key being cycled
    private var cjIdx = 0                       // 천지인: cycle position
    private var cjFedCon: Char? = null          // 천지인: consonant sitting in the composing syllable

    private fun cjReset() {
        cjSeq.setLength(0)
        cjFed = null
        cjCon = ' '
        cjIdx = 0
        cjFedCon = null
    }

    private fun build() {
        if (!::keysBox.isInitialized) return
        keysBox.removeAllViews()
        when (panel) {
            P_PIN -> { buildPanel(); return }
            P_EMOJI -> { buildEmoji(); return }
        }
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
            val sb = if (mode == M_BN && prefs.banglaDigits) BN_DIGITS[d - '0'].toString() else ""
            r0.addView(key("$d", hold = { flush(); commit(NUMSYM[d]!!) }, sub = sb) {
                if (mode == M_BN) avroKey(d) else { flush(); commit(d.toString()) }
            })
        }
        keysBox.addView(r0)

        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { i, s ->
            val r = row()
            if (i == 2) r.addView(key("", 1.6f, if (shift) th.accent else th.fn, glyph = GLYPH_SHIFT) { shift = !shift; build() })
            s.forEach { c ->
                // Only the copy/paste shortcut letters keep a long-press. Every other letter
                // must still fire a normal tap — a slightly long press used to send "H" instead
                // of "h", which is why "ha" came out as "Hআ".
                val h: (() -> Unit)? = if (c in "cvxaz") ({ holdLetter(c) }) else null
                val main = if (shift) c.uppercase() else c.toString()
                val sb = if (mode == M_BN && !shift) HINT[c].toString() else ""
                r.addView(key(main, hold = h, sub = sb) { onLetter(c) })
            }
            if (i == 2) r.addView(backspaceKey(1.6f))
            keysBox.addView(r)
        }
        keysBox.addView(bottomRow())
    }

    /** Korean — whichever layout was picked in Settings. */
    private fun buildKorean() {
        when (prefs.koLayout) {
            1 -> buildKoSebeol()
            2 -> buildKoCheonjiin()
            else -> buildKoDubeol()
        }
    }

    /** 두벌식 — the QWERTY keyboard; each key shows the Latin letter and the jamo it types. */
    private fun buildKoDubeol() {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { i, s ->
            val r = row()
            if (i == 2) r.addView(key("", 1.6f, if (shift) th.accent else th.fn, glyph = GLYPH_SHIFT) { shift = !shift; build() })
            s.forEach { c ->
                val j = KO[c]!!
                val out = if (shift) (KOS[c] ?: j) else j
                r.addView(key(out.toString(), sub = if (prefs.koLatin) c.toString() else "") { koKey(out) })
            }
            if (i == 2) r.addView(backspaceKey(1.6f))
            keysBox.addView(r)
        }
        keysBox.addView(bottomRow())
    }

    /** 세벌식 390 — every jamo has its own key; ⇧ switches to the 윗글쇠 (final-consonant) layer. */
    private fun buildKoSebeol() {
        val r0 = row()
        Sebeol.DIGITS.forEach { d ->
            val dj = Sebeol.DIGIT[d]!!
            r0.addView(key(dj.toString(), 1f, th.key, sub = if (prefs.koLatin) d.toString() else "") { koKey(dj) })
        }
        keysBox.addView(r0)
        Sebeol.ROWS.forEachIndexed { i, s ->
            val r = row()
            if (i == 2) r.addView(key("", 1.5f, if (koShift) th.accent else th.fn, glyph = GLYPH_SHIFT) {
                koShift = !koShift; build()
            })
            s.forEach { c ->
                val base = Sebeol.BASE[c]!!
                val j = if (koShift) (Sebeol.SHIFT[c] ?: base) else base
                r.addView(key(j.toString(), sub = if (prefs.koLatin) c.toString() else "") { koKey(j) })
            }
            if (i == 2) r.addView(backspaceKey(1.6f))
            keysBox.addView(r)
        }
        keysBox.addView(bottomRow())
    }

    /** 천지인 — three columns: ㅣ ㆍ ㅡ on top, then the consonant keys. */
    private fun buildKoCheonjiin() {
        val r0 = row()
        Cheonjiin.VOWEL_KEYS.forEach { v ->
            r0.addView(key("$v", 1f, th.accent, prefs.keyHeight + 8) { koCjVowel(v) })
        }
        keysBox.addView(r0)
        Cheonjiin.CON_ROWS.forEach { cs ->
            val r = row()
            if (cs.size == 1) r.addView(spacer(1f))
            cs.forEach { c ->
                val cyc = Cheonjiin.CON[c]!!
                r.addView(key("$c", 1f, th.key, prefs.keyHeight + 4, sub = cyc.substring(1)) { koCjCon(c) })
            }
            if (cs.size == 1) r.addView(spacer(1f))
            keysBox.addView(r)
        }
        keysBox.addView(bottomRow())
    }

    /** An invisible key-width gap (keeps the 천지인 ㅇ row centred). */
    private fun spacer(w: Float): View {
        val v = View(this)
        val lp = LinearLayout.LayoutParams(0, dp(prefs.keyHeight), w)
        lp.setMargins(dp(3), dp(4), dp(3), dp(4))
        v.layoutParams = lp
        return v
    }

    private fun buildNum() {
        listOf("123-", "456+", "789*", ".0/").forEach { s ->
            val r = row()
            s.forEach { c ->
                val bn = prefs.numBangla && c.isDigit()
                val sb = if (bn) BN_DIGITS[c - '0'].toString() else ""
                r.addView(key(c.toString(), 1f, th.key, (prefs.keyHeight + 6), sub = sb) {
                    flush()
                    commit(if (bn) BN_DIGITS[c - '0'].toString() else c.toString())
                })
            }
            keysBox.addView(r)
        }
        val b = row()
        b.addView(key("🌐", 0.9f, th.fn) { switchLang() })
        b.addView(key("ABC", 1.0f, th.fn) { mode = lastMode; build() })
        b.addView(key("০/1", 0.9f, th.fn) { prefs.numBangla = !prefs.numBangla; build() })
        b.addView(spaceBar(2.9f))
        b.addView(backspaceKey(1.2f))
        b.addView(key("", 1.2f, th.fn, glyph = GLYPH_ENTER) { enter() })
        keysBox.addView(b)
    }

    private fun buildSym() {
        SYM_PAGES[symPage].forEach { s ->
            val r = row()
            s.forEach { c -> r.addView(key(c.toString()) { flush(); commit(c.toString()) }) }
            keysBox.addView(r)
        }
        val b = row()
        b.addView(key("🌐", 0.9f, th.fn) { switchLang() })
        b.addView(key("ABC", 1.0f, th.fn) { mode = lastMode; build() })
        b.addView(key("ALT", 0.9f, if (symPage == 1) th.accent else th.fn, ts = 17f) {
            symPage = 1 - symPage; build()
        })
        b.addView(spaceBar(2.9f))
        b.addView(backspaceKey(1.2f))
        b.addView(key("", 1.2f, th.fn, glyph = GLYPH_ENTER) { enter() })
        keysBox.addView(b)
    }

    private fun bottomRow(): LinearLayout {
        val bn = mode == M_BN
        val b = row()
        b.addView(key(if (bn) "১২৩" else "123", 1.0f, th.fn) { mode = M_NUM; build() })
        b.addView(key("😊", 0.85f, th.fn, ts = 19f) {
            panel = if (panel == P_EMOJI) P_NONE else P_EMOJI; build()
        })
        if (bn) b.addView(key("ঁ", 0.7f, th.fn) { avroRaw("^") })
        b.addView(spaceBar(if (bn) 2.7f else 4.4f))
        if (bn) b.addView(key("্", 0.7f, th.fn) { avroRaw(",,") })
        b.addView(key(if (bn) "।" else ".", 0.8f) { punct(if (bn) "।" else ".") })
        b.addView(key("?", 0.8f) { punct("?") })
        b.addView(key("!", 0.8f) { punct("!") })
        b.addView(key("", 1.2f, th.fn, glyph = GLYPH_ENTER) { enter() })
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
        title.setTextColor(th.sub)
        title.textSize = 13f
        title.setPadding(dp(14), dp(10), dp(14), dp(8))
        col.addView(title)

        val pinned = db.pinned()
        if (pinned.isEmpty()) {
            val e = TextView(this)
            e.text = "কোনো পিন করা লেখা নেই।\nঅ্যাপের তালিকা থেকে লেখা চেপে \"পিন করুন\" বেছে নিন।"
            e.setTextColor(th.sub)
            e.textSize = 13f
            e.setPadding(dp(14), dp(6), dp(14), dp(6))
            col.addView(e)
        } else {
            pinned.forEach { r ->
                col.addView(wide(r.txt.take(90), th.key, 48, 14f) {
                    panel = P_NONE; commit(r.txt + " "); build()
                })
            }
        }
        col.addView(wide("✕  বন্ধ করুন", th.fn, 46, 15f) { panel = P_NONE; build() })

        val sv = ScrollView(this)
        sv.addView(col)
        keysBox.addView(sv, LinearLayout.LayoutParams(-1, dp(258)))
    }

    private fun buildEmoji() {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        var r = row()
        EMOJI.forEachIndexed { i, e ->
            val tv = TextView(this)
            tv.text = e
            style(tv, 24f, Gravity.CENTER)
            tv.background = keyBg(th.key)
            val lp = LinearLayout.LayoutParams(0, dp(46), 1f)
            lp.setMargins(dp(3), dp(3), dp(3), dp(3))
            tv.layoutParams = lp
            tv.setOnClickListener { commit(e); feedback(tv) }
            r.addView(tv)
            if ((i + 1) % 7 == 0) { col.addView(r); r = row() }
        }
        if (r.childCount > 0) col.addView(r)
        col.addView(wide("✕  বন্ধ করুন", th.fn, 46, 15f) { panel = P_NONE; build() })

        val sv = ScrollView(this)
        sv.addView(col)
        keysBox.addView(sv, LinearLayout.LayoutParams(-1, dp(258)))
    }

    /* --------------------------------------------------------------- typing */

    private fun shouldAutoCap(): Boolean {
        val b = currentInputConnection?.getTextBeforeCursor(2, 0)?.toString() ?: return true
        if (b.isEmpty()) return true
        return b.endsWith(". ") || b.endsWith("। ") || b.endsWith("? ") ||
            b.endsWith("! ") || b.endsWith("\n")
    }

    private fun onLetter(c: Char) {
        val sh = shift
        if (sh) shift = false
        when (mode) {
            M_BN -> avroKey(if (sh) c.uppercaseChar() else c)
            M_EN -> {
                val up = sh || (prefs.autoCap && shouldAutoCap())
                flush()
                commit((if (up) c.uppercaseChar() else c).toString())
            }
        }
        if (sh) build()
    }

    /** Long-press on a letter: copy / paste / cut / select-all / undo, or just uppercase. */
    private fun holdLetter(c: Char) {
        when (c) {
            'c' -> doCopy()
            'v' -> paste()
            'x' -> doCut()
            'a' -> doSelectAll()
            'z' -> currentInputConnection?.performContextMenuAction(android.R.id.undo)
            else -> {
                if (mode == M_BN) avroKey(c.uppercaseChar())
                else { flush(); commit(c.uppercase()) }
            }
        }
    }

    private fun commit(s: String) {
        currentInputConnection?.commitText(s, 1)
        typed.append(s)
    }

    private fun avroKey(ch: Char) {
        avro.append(ch)
        currentInputConnection?.setComposingText(Avro.convert(avro.toString()), 1)
    }

    /** Feed a whole phonetic token at once — used by the ঁ and ্ keys. */
    private fun avroRaw(s: String) {
        avro.append(s)
        currentInputConnection?.setComposingText(Avro.convert(avro.toString()), 1)
    }

    private fun koKey(j: Char) {
        val out = Hangul.feed(ko, j)
        if (out.isNotEmpty()) { currentInputConnection?.commitText(out, 1); typed.append(out) }
        currentInputConnection?.setComposingText(Hangul.compose(ko), 1)
    }

    /** 천지인 vowel key (ㅣ / ㆍ / ㅡ) — the presses build up into a single vowel. */
    private fun koCjVowel(k: Char) {
        cjCon = ' '
        cjFedCon = null
        cjSeq.append(k)
        val (pref, v) = Cheonjiin.vowel(cjSeq.toString())
        if (v == null) {                       // not a vowel yet — ignore the press
            cjSeq.deleteCharAt(cjSeq.length - 1)
            return
        }
        if (cjFed != null && ko.isNotEmpty() && ko.last() == cjFed) {
            ko[ko.size - 1] = v                // grow the vowel already in place
        } else {
            val out = Hangul.feed(ko, v)
            if (out.isNotEmpty()) { currentInputConnection?.commitText(out, 1); typed.append(out) }
        }
        cjFed = v
        if (pref.length < cjSeq.length) {      // the leftover starts a fresh vowel
            val rest = cjSeq.substring(pref.length)
            cjSeq.setLength(0)
            cjSeq.append(rest)
            cjFed = null
        }
        currentInputConnection?.setComposingText(Hangul.compose(ko), 1)
    }

    /** 천지인 consonant key — pressing it again walks the cycle (ㄱ → ㅋ → ㄲ). */
    private fun koCjCon(base: Char) {
        cjSeq.setLength(0)
        cjFed = null
        val cyc = Cheonjiin.CON[base]!!
        if (cjCon == base) cjIdx = (cjIdx + 1) % cyc.length else { cjCon = base; cjIdx = 0 }
        val j = cyc[cjIdx]
        if (cjIdx > 0 && cjFedCon != null && ko.isNotEmpty() && ko.last() == cjFedCon) {
            ko[ko.size - 1] = j                // swap for the next letter of the cycle
        } else {
            val out = Hangul.feed(ko, j)
            if (out.isNotEmpty()) { currentInputConnection?.commitText(out, 1); typed.append(out) }
        }
        cjFedCon = j
        currentInputConnection?.setComposingText(Hangul.compose(ko), 1)
    }

    private fun flush() {
        cjReset()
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

    /** Space bar — a second space becomes ". " (or "। " in Bangla). */
    private fun space() {
        flush()
        val before = currentInputConnection?.getTextBeforeCursor(1, 0)?.toString() ?: ""
        if (prefs.doubleSpace && before == " ") {
            currentInputConnection?.deleteSurroundingText(1, 0)
            if (typed.isNotEmpty()) typed.deleteCharAt(typed.length - 1)
            commit(if (mode == M_BN) "। " else ". ")
        } else {
            commit(" ")
        }
    }

    private fun moveCursor(left: Boolean) {
        flush()
        val conn = currentInputConnection ?: return
        val code = if (left) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun enter() {
        flush()
        saveTyped()
        if (!sendDefaultEditorAction(true)) currentInputConnection?.commitText("\n", 1)
    }

    private fun back() {
        cjReset()
        if (avro.isNotEmpty()) {
            // Remove exactly one rendered character, not one raw keystroke: otherwise a
            // three-key cluster such as ক্ষ (kkh) jumped to কক.
            val full = Avro.convert(avro.toString())
            var n = avro.length
            while (n > 0) {
                n--
                if (Avro.convert(avro.substring(0, n)).length < full.length) break
            }
            val keep = avro.substring(0, n)
            avro.setLength(0)
            avro.append(keep)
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

    private fun doCopy() {
        val conn = currentInputConnection ?: return
        flush()
        val sel = conn.getSelectedText(0)
        if (sel.isNullOrEmpty()) {
            conn.performContextMenuAction(android.R.id.selectAll)
            conn.performContextMenuAction(android.R.id.copy)
            conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
            conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT))
            toast("সব লেখা কপি হয়েছে")
        } else {
            conn.performContextMenuAction(android.R.id.copy)
            toast("কপি হয়েছে")
        }
    }

    private fun doCut() {
        val conn = currentInputConnection ?: return
        flush()
        if (conn.getSelectedText(0).isNullOrEmpty()) { toast("আগে A চেপে ধরে সব সিলেক্ট করুন"); return }
        conn.performContextMenuAction(android.R.id.cut)
        typed.setLength(0)
        toast("কাট হয়েছে")
    }

    private fun doSelectAll() {
        flush()
        currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
        toast("সব সিলেক্ট হয়েছে")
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
        panel = P_NONE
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
        // never let a half-typed word leak out of the previous field into this one
        avro.setLength(0)
        ko.clear()
        cjReset()
        updateStatus()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val t = Themes.get(prefs.theme)
        if (t.name != th.name) { th = t; applyTheme() }
        updateStatus()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopRepeat()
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
        panel = P_NONE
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
