package com.bangla.keyboard

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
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
import android.util.Base64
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
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class KeyboardService : InputMethodService() {

    companion object {
        const val M_BN = 0
        const val M_EN = 1
        const val M_KO = 2
        const val M_NUM = 3
        const val M_SYM = 4

        /** Sample rate for the AI dictation clip — speech models want 16 kHz mono. */
        const val AI_RATE = 16000

        /**
         * Languages offered to the phone's recogniser for automatic detection. Bengali,
         * English and Korean come first — they are the three the keyboard itself speaks.
         */
        val VOICE_LANGS = listOf(
            "bn-BD" to "🇧🇩 বাংলা",
            "en-US" to "🇺🇸 English",
            "ko-KR" to "🇰🇷 한국어",
            "hi-IN" to "🇮🇳 हिन्दी",
            "ar-SA" to "🇸🇦 العربية",
            "ur-PK" to "🇵🇰 اردو")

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

    /**
     * Written by the main thread, read in the recording loop. It must be `@Volatile`: as
     * a plain field the loop can cache it in a register and never see the tap that
     * stopped the microphone, so the utterance only ends at the hard cap — by which time
     * the request has timed out and the dictation is lost. On the phone this looked like
     * "it hears me, and sometimes, after a long wait, something appears".
     */
    @Volatile private var micOn = false
    private var wave: VoiceWave? = null

    /** Flag of the language the recogniser last heard ("🇧🇩", "🇬🇧", …). */
    @Volatile private var voiceTag = ""

    /** True until the phone tells us it cannot detect languages by itself. */
    private var detectOk = true

    /** The recording worker, so stopping the mic can stop it. */
    private var aiThread: Thread? = null
    private val ui = Handler(Looper.getMainLooper())

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    /** Gap around every key, scaled by the user's spacing setting. */
    private fun keyGap() = (3 * prefs.keySpacing / 100).coerceIn(0, 14)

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

    /** The spacebar carries a whisper of the accent colour — it is the centrepiece. */
    private fun spaceTint() = blend(th.key, th.accent, 0.16f)

    /** A soft top-to-bottom wash instead of one flat colour. */
    private fun bgDrawable(): Drawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(th.bg, blend(th.bg, th.key, 0.55f)))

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
        rootView.setBackground(bgDrawable())
        rootView.setPadding(dp(5), dp(5), dp(5), dp(7))

        topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        rootView.addView(topBar)

        // a hairline of accent under the toolbar — the keyboard's signature
        val line = View(this)
        line.setBackgroundColor(blend(th.bg, th.accent, 0.5f))
        rootView.addView(line, LinearLayout.LayoutParams(-1, dp(1)))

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
        style(status, 13f, Gravity.CENTER_VERTICAL or Gravity.CENTER)
        status.setPadding(dp(6), 0, dp(6), 0)
        status.isSingleLine = true
        status.text = if (micOn) voiceStatusText() else NAMES[mode]
        status.setTextColor(th.accent)
        status.isClickable = false
        val slp = LinearLayout.LayoutParams(0, dp(prefs.toolbarHeight), 1.5f)
        slp.setMargins(dp(3), dp(3), dp(3), dp(3))
        topBar.addView(status, slp)
        // ALT lives up here — the symbol pages are one tap away from any layout.
        topBar.addView(key("ALT", 1.2f, if (mode == M_SYM) th.accent else th.fn, prefs.toolbarHeight, 14f) {
            if (mode == M_SYM) {
                mode = lastMode; build()
            } else {
                if (mode != M_NUM) lastMode = mode
                symPage = 0
                mode = M_SYM; build()
            }
        })
        // the speech button sits in the middle of the toolbar
        topBar.addView(micKey())
        val th2 = prefs.toolbarHeight
        topBar.addView(key("📌", 0.9f, th.fn, th2, 16f) { panel = if (panel == P_PIN) P_NONE else P_PIN; build() })
        topBar.addView(key("😊", 0.9f, th.fn, th2, 16f) { panel = if (panel == P_EMOJI) P_NONE else P_EMOJI; build() })
        topBar.addView(key("⚙", 0.9f, th.fn, th2, 16f) { openSettings() })
    }

    /** The toolbar caption while the mic is live — with the flag of the language it heard. */
    private fun voiceStatusText(): String {
        val tag = if (voiceTag.isEmpty()) "" else "$voiceTag "
        return if (Voice.usesAi(prefs.voiceMode, prefs.key.isNotBlank())) "${tag}🤖 শুনছি…"
        else "${tag}🎤 শুনছি…"
    }

    /** The mic key — a drawn microphone like the voice buttons in AI apps, red while listening. */
    private fun micKey(): View {
        val f = FrameLayout(this)
        val lp = LinearLayout.LayoutParams(0, dp(prefs.toolbarHeight), 1.1f)
        lp.setMargins(dp(3), dp(3), dp(3), dp(3))
        f.layoutParams = lp
        f.background = keyBg(th.key, if (micOn) MIC_ON else 0, 16)
        f.isClickable = true
        if (micOn) {
            // While listening the key becomes a live level meter, so you can see it hearing you.
            val wv = VoiceWave(this)
            f.addView(wv, FrameLayout.LayoutParams(-1, -1))
            wave = wv
        } else {
            val icon = MicIcon(this)
            icon.listening = false
            f.addView(icon, FrameLayout.LayoutParams(-1, -1))
            wave = null
        }
        f.setOnClickListener { toggleMic(); feedback(f) }
        return f
    }

    /** The listening face of the mic key: five bars that rise and fall with your voice. */
    private inner class VoiceWave(ctx: Context) : View(ctx) {
        private val bars = FloatArray(5)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MIC_ON }

        /** Feed a raw RMS value (roughly 0-10) straight from the recogniser. */
        fun push(v: Float) {
            val n = (v / 10f).coerceIn(0f, 1f)
            for (i in bars.indices) {
                // A fixed per-bar offset keeps neighbours out of step, so it reads as a wave
                // rather than five bars jumping together.
                val bias = 0.45f + 0.55f * (((i * 3) % 5) / 4f)
                val target = (n * bias).coerceIn(0.10f, 1f)
                bars[i] += (target - bars[i]) * 0.5f
            }
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val padX = w * 0.20f
            val inner = w - padX * 2f
            val gap = inner * 0.16f
            val bw = (inner - gap * (bars.size - 1)) / bars.size
            if (bw <= 0f) return
            for (i in bars.indices) {
                val bh = (h * 0.70f * bars[i]).coerceAtLeast(bw)
                val x = padX + i * (bw + gap)
                val top = (h - bh) / 2f
                c.drawRoundRect(x, top, x + bw, top + bh, bw / 2f, bw / 2f, p)
            }
        }
    }

    /** A vector-style microphone glyph, drawn by hand so it matches AI-app voice buttons. */
    private inner class MicIcon(ctx: Context) : View(ctx) {
        var listening = false
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val cx = w / 2f
            val r = minOf(w, h) * 0.155f
            val top = h * 0.18f
            val bot = h * 0.55f
            p.color = if (listening) MIC_ON else th.text
            p.style = Paint.Style.FILL
            canvas.drawRoundRect(RectF(cx - r, top, cx + r, bot), r, r, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = minOf(w, h) * 0.072f
            p.strokeCap = Paint.Cap.ROUND
            val ar = r * 1.9f
            canvas.drawArc(RectF(cx - ar, top + r * 0.45f, cx + ar, bot + r * 0.65f), 0f, 180f, false, p)
            canvas.drawLine(cx, bot + r * 0.9f, cx, h * 0.83f, p)
            canvas.drawLine(cx - r * 0.95f, h * 0.85f, cx + r * 0.95f, h * 0.85f, p)
            if (listening) {
                p.style = Paint.Style.FILL
                canvas.drawCircle(cx, h * 0.12f, r * 0.4f, p)
            }
        }
    }

    private fun applyTheme() {
        if (!::rootView.isInitialized) return
        rootView.setBackground(bgDrawable())
        buildTop()
        build()
    }

    private fun row(): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        return r
    }

    private fun key(label: String, w: Float = 1f, bg: Int = th.key, h: Int = 0, ts: Float = 0f,
                    stroke: Int = 0, hold: (() -> Unit)? = null, sub: String = "",
                    tap: () -> Unit): View {
        val tv = TextView(this)
        tv.text = label
        tv.setPadding(0, 0, 0, 0)
        val hh = if (h == 0) prefs.keyHeight else h
        val base = (if (ts > 0f) ts else (hh * 0.30f).coerceIn(12f, 27f)) * (prefs.fontScale / 100f)
        // A two-line label (Latin over Bengali, e.g. "1\n১") gets clipped once the keys
        // are small, so step the face down whenever the label wraps.
        style(tv, if (label.contains('\n')) (base * 0.72f).coerceAtLeast(8f) else base, Gravity.CENTER)
        val g = keyGap()
        val lp = LinearLayout.LayoutParams(0, dp(hh), w)
        lp.setMargins(dp(g), dp(g), dp(g), dp(g))

        if (sub.isEmpty()) {
            tv.background = keyBg(bg, stroke, hh / 2)
            tv.layoutParams = lp
            tv.setOnClickListener { tap(); feedback(tv) }
            val hd = hold
            if (hd != null) tv.setOnLongClickListener { hd(); feedback(tv); true }
            return tv
        }

        // A phone-pad number in the top-right corner — the 천지인 keypad is numbered 1-9, 0.
        val f = FrameLayout(this)
        f.layoutParams = lp
        f.background = keyBg(bg, stroke, hh / 2)
        // The inner label must NOT be clickable, or it swallows the tap and the key goes dead.
        tv.isClickable = false
        f.addView(tv, FrameLayout.LayoutParams(-1, -1))
        val badge = TextView(this)
        badge.text = sub
        badge.gravity = Gravity.TOP or Gravity.END
        badge.setTextColor(th.sub)
        badge.textSize = (hh * 0.20f).coerceIn(7f, 13f)
        badge.includeFontPadding = false
        badge.setPadding(0, dp(2), dp(6), 0)
        f.addView(badge, FrameLayout.LayoutParams(-1, -1))
        f.setOnClickListener { tap(); feedback(f) }
        val hd = hold
        if (hd != null) f.setOnLongClickListener { hd(); feedback(f); true }
        return f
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
        val tv = TextView(this)
        tv.text = "⌫"
        tv.setPadding(0, 0, 0, 0)
        val hh = prefs.keyHeight
        style(tv, (hh * 0.30f).coerceIn(12f, 27f), Gravity.CENTER)
        tv.background = keyBg(th.fn, 0, hh / 2)
        val g = keyGap()
        val lp = LinearLayout.LayoutParams(0, dp(hh), w)
        lp.setMargins(dp(g), dp(g), dp(g), dp(g))
        tv.layoutParams = lp
        tv.setOnTouchListener { v, e ->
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
        return tv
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
        keysBox.addView(digitRow())

        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { i, s ->
            val r = row()
            if (i == 2) r.addView(key("⇧", 1.6f, if (shift) th.accent else th.fn) { shift = !shift; build() })
            s.forEach { c ->
                // Only the copy/paste shortcut letters keep a long-press. Every other letter
                // must still fire a normal tap — a slightly long press used to send "H" instead
                // of "h", which is why "ha" came out as "Hআ".
                val h: (() -> Unit)? = if (c in "cvxaz") ({ holdLetter(c) }) else null
                r.addView(key(label(c), hold = h) { onLetter(c) })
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
        keysBox.addView(digitRow())
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { i, s ->
            val r = row()
            if (i == 2) r.addView(key("⇧", 1.6f, if (shift) th.accent else th.fn) { shift = !shift; build() })
            s.forEach { c ->
                val j = KO[c]!!
                val out = if (shift) (KOS[c] ?: j) else j
                r.addView(key(if (prefs.koLatin) "$c\n$out" else "$out") { koKey(out) })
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
            r0.addView(key(if (prefs.koLatin) "$d\n$dj" else "$dj", 1f, th.key) { koKey(dj) })
        }
        keysBox.addView(r0)
        Sebeol.ROWS.forEachIndexed { i, s ->
            val r = row()
            if (i == 2) r.addView(key("⇧", 1.5f, if (koShift) th.accent else th.fn) {
                koShift = !koShift; build()
            })
            s.forEach { c ->
                val base = Sebeol.BASE[c]!!
                val j = if (koShift) (Sebeol.SHIFT[c] ?: base) else base
                r.addView(key(if (prefs.koLatin) "$c\n$j" else "$j") { koKey(j) })
            }
            if (i == 2) r.addView(backspaceKey(1.6f))
            keysBox.addView(r)
        }
        keysBox.addView(bottomRow())
    }

    /** 천지인 — the classic 4-column phone pad, keypad numbers 1-9, 0 in the corner. */
    private fun buildKoCheonjiin() {
        val k = prefs.keyHeight
        // 1 2 3 — the three vowel strokes, then backspace.
        val r1 = row()
        Cheonjiin.VOWEL_KEYS.forEachIndexed { i, v ->
            r1.addView(key("$v", 1f, th.accent, k, sub = "${i + 1}") { koCjVowel(v) })
        }
        r1.addView(backspaceKey(1f))
        keysBox.addView(r1)
        // 4 5 6 / 7 8 9 — the consonant pairs, with enter and the punctuation key on the right.
        Cheonjiin.CON_ROWS.forEachIndexed { ri, cs ->
            val r = row()
            cs.forEachIndexed { ci, c ->
                r.addView(key(Cheonjiin.CON[c]!!, 1f, th.key, k, sub = "${4 + ri * 3 + ci}") { koCjCon(c) })
            }
            if (ri == 0) {
                r.addView(key("↵", 1f, th.fn, k) { enter() })
            } else {
                r.addView(key(".,?!", 1f, th.fn, k, ts = 13f) { symPage = 0; mode = M_SYM; build() })
            }
            keysBox.addView(r)
        }
        // 0 — ㅇㅁ, then the bottom row.
        val r4 = row()
        r4.addView(key("!#1", 1f, th.fn, k) { mode = M_NUM; build() })
        r4.addView(key("🌐", 1f, th.accent, k, ts = 16f) { switchLang() })
        r4.addView(key(Cheonjiin.CON['ㅇ']!!, 1f, th.key, k, sub = "0") { koCjCon('ㅇ') })
        r4.addView(key("space", 2f, spaceTint(), k) { space() })
        r4.addView(key(",", 1f, th.fn, k) { punct(",") })
        keysBox.addView(r4)
    }

    /** An invisible key-width gap (keeps the 천지인 ㅇ row centred). */
    private fun spacer(w: Float): View {
        val v = View(this)
        val lp = LinearLayout.LayoutParams(0, dp(prefs.keyHeight), w)
        lp.setMargins(dp(3), dp(4), dp(3), dp(4))
        v.layoutParams = lp
        return v
    }

    /** The shared 0-9 row. Long-press a digit for the symbol printed above it. */
    private fun digitRow(): LinearLayout {
        val r = row()
        // One digit per key. The Latin hint is opt-in — two lines on a small key is unreadable.
        val twoLine = mode == M_BN && prefs.banglaDigits && prefs.numLatinHint
        val h = if (prefs.numRowHeight > 0) prefs.numRowHeight else prefs.keyHeight + (if (twoLine) 8 else 0)
        "1234567890".forEach { d ->
            val lb = when {
                mode != M_BN || !prefs.banglaDigits -> "$d"
                prefs.numLatinHint -> "$d\n${BN_DIGITS[d - '0']}"
                else -> BN_DIGITS[d - '0'].toString()
            }
            r.addView(key(lb, 1f, th.key, h, hold = { flush(); commit(NUMSYM[d]!!) }) {
                if (mode == M_BN) avroKey(d) else { flush(); commit(d.toString()) }
            })
        }
        return r
    }

    private fun buildNum() {
        // One digit per key, so the face stays readable at any size.
        val twoLine = prefs.numBangla && prefs.numLatinHint
        val h = if (prefs.numRowHeight > 0) prefs.numRowHeight else prefs.keyHeight + (if (twoLine) 6 else 0)
        listOf("123-", "456+", "789*", ".0/").forEach { s ->
            val r = row()
            s.forEach { c ->
                val bn = prefs.numBangla && c.isDigit()
                val lb = when {
                    !bn -> c.toString()
                    prefs.numLatinHint -> "$c\n${BN_DIGITS[c - '0']}"
                    else -> BN_DIGITS[c - '0'].toString()
                }
                r.addView(key(lb, 1f, th.key, h) {
                    flush()
                    commit(if (bn) BN_DIGITS[c - '0'].toString() else c.toString())
                })
            }
            keysBox.addView(r)
        }
        val b = row()
        b.addView(key("ABC", 1.4f, th.fn) { mode = lastMode; build() })
        b.addView(key(if (prefs.numBangla) "০১২" else "123", 1.5f, th.fn) { prefs.numBangla = !prefs.numBangla; build() })
        b.addView(key("space", 3.0f, spaceTint()) { space() })
        b.addView(backspaceKey(1.4f))
        b.addView(key("↵", 1.4f, th.fn) { enter() })
        keysBox.addView(b)
    }

    private fun buildSym() {
        SYM_PAGES[symPage].forEach { s ->
            val r = row()
            s.forEach { c -> r.addView(key(c.toString()) { flush(); commit(c.toString()) }) }
            keysBox.addView(r)
        }
        // Bengali signs live on the symbol pages (ALT) — the ১২৩ page stays numbers only.
        val s1 = row()
        s1.addView(key("ঁ", 1f, th.fn) { flush(); commit("ঁ") })
        s1.addView(key("্", 1f, th.fn) { flush(); commit("\u09CD") })
        s1.addView(key("শ", 1f, th.fn) { flush(); commit("শ") })
        s1.addView(key("ষ", 1f, th.fn) { flush(); commit("ষ") })
        s1.addView(key("।", 1f, th.fn) { flush(); commit("।") })
        s1.addView(key("৳", 1f, th.fn) { flush(); commit("৳") })
        keysBox.addView(s1)
        val b = row()
        b.addView(key("ABC", 1.15f, th.fn) { mode = lastMode; build() })
        b.addView(key("১২৩", 1.1f, th.fn) { mode = M_NUM; build() })
        b.addView(key(if (symPage == 0) "১/২" else "২/২", 1.1f, th.accent, ts = 15f) {
            symPage = 1 - symPage; build()
        })
        b.addView(key("space", 3.0f, spaceTint()) { space() })
        b.addView(backspaceKey(1.3f))
        b.addView(key("↵", 1.2f, th.fn) { enter() })
        keysBox.addView(b)
    }

    private fun bottomRow(): LinearLayout {
        val bn = mode == M_BN
        val b = row()
        // The globe sits at the very bottom-left. The full stop now sits on the RIGHT,
        // straight after the question mark, as asked.
        b.addView(key("🌐", 1.1f, th.accent, ts = 16f) { switchLang() })
        b.addView(key(if (bn) "১২৩" else "123", 1.5f, th.fn) { mode = M_NUM; build() })
        b.addView(key(",", 1.5f) { punct(",") })
        b.addView(key(spaceLabel(), 2.6f, spaceTint(), hold = { switchLang() }) { space() })
        b.addView(key("?", 0.8f) { punct("?") })
        // Bangla gets the dari AND a plain full stop, side by side after the question mark.
        if (bn) b.addView(key("।", 0.8f) { punct("।") })
        b.addView(key(".", 0.8f) { punct(".") })
        b.addView(key("!", 0.8f) { punct("!") })
        b.addView(key("↵", 1.1f, th.fn) { enter() })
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
        keysBox.addView(sv, LinearLayout.LayoutParams(-1, dp(200)))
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
        keysBox.addView(sv, LinearLayout.LayoutParams(-1, dp(200)))
    }

    /* --------------------------------------------------------------- typing */

    private fun label(c: Char): String {
        // Avro keys stay plain English unless the user asks for the Bengali hint.
        if (shift) return c.uppercase()
        return if (mode == M_BN && prefs.bnHint) "$c\n${HINT[c]}" else c.toString()
    }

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
        if (Voice.usesAi(prefs.voiceMode, prefs.key.isNotBlank())) {
            startAiMic()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("এই ফোনে ভয়েস শনাক্তকরণ নেই")
            return
        }
        flush()
        panel = P_NONE
        micOn = true
        voiceTag = ""
        if (::rootView.isInitialized) rootView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        sr = SpeechRecognizer.createSpeechRecognizer(this)
        sr?.setRecognitionListener(listener)
        listen()
        // The toolbar has to be rebuilt too: build() only redraws the keys, so without
        // buildTop() the mic never turns red and the level meter never appears.
        buildTop()
        build()
    }

    private fun stopMic() {
        val was = micOn
        micOn = false
        voiceTag = ""
        sr?.destroy()
        sr = null
        wave = null
        currentInputConnection?.finishComposingText()
        if (was) { buildTop(); build() }
    }

    /* --------------------------------------------------- AI dictation (Gemini audio) */

    /**
     * Records the microphone and posts the clip to Gemini, which understands every
     * language at once. This is the only way to get real multi-language dictation when
     * the phone's own recogniser is unreliable or cannot detect languages.
     */
    private fun startAiMic() {
        flush()
        panel = P_NONE
        micOn = true
        voiceTag = ""
        if (::rootView.isInitialized) rootView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        buildTop()
        build()
        val t = Thread {
            var running = true
            while (running) {
                val clip = recordClip()
                if (clip == null) {
                    ui.post { toast("মাইক্রোফোন খোলা গেল না"); stopMic() }
                    return@Thread
                }
                // Transcribe whatever was captured even if the user tapped the mic to
                // stop — their words must never be thrown away, and a tap is how anyone
                // ends an utterance when the silence detector has not fired yet.
                if (clip.pcm.size >= AI_RATE / 4) {
                    ui.post { status.text = "🤖 লেখা হচ্ছে…" }
                    try {
                        val b64 = Base64.encodeToString(Wav.of(clip.pcm, AI_RATE, 1), Base64.NO_WRAP)
                        val text = Gemini.transcribe(prefs.keyList, prefs.model, b64)
                        if (Voice.hasSpeech(text)) {
                            ui.post {
                                voiceTag = Voice.scriptTag(text)
                                voiceCommit(text)
                            }
                        } else {
                            // A clip of nothing comes back empty. Committing that anyway is
                            // committed-as-nothing, which is indistinguishable from a broken
                            // keyboard — so say what happened instead.
                            val why = if (clip.heard) "🔇 বোঝা গেল না — আবার বলুন" else "🔇 কিছু শোনা যায়নি — আবার বলুন"
                            ui.post { status.text = why }
                        }
                    } catch (e: ApiErr) {
                        ui.post {
                            toast(e.msg)
                            status.text = e.msg
                            // Out of quota with no other key: rather than leaving the user
                            // with a keyboard that types nothing, drop to the best the phone
                            // can do — never to a language the app chose for them, which
                            // used to leave English speech coming back in Bengali script for
                            // ever (see Voice.fallbackMode).
                            if (e.quota && prefs.keyList.size == 1) {
                                val m = Voice.fallbackMode(canDetect())
                                prefs.voiceMode = m
                                toast(if (m == Voice.MODE_AUTO)
                                    "🎤 ফোন নিজেই ভাষা বুঝে লিখবে — ইংরেজি বললে ইংরেজি"
                                else "🎤 ফোনের রেকগনাইজারে বদলে দিলাম — তখনও লিখতে পারবেন")
                            }
                        }
                        break
                    } catch (e: Exception) {
                        // A toast is easy to miss and vanishes; the status line stays put.
                        ui.post {
                            toast("⚠️ ইন্টারনেট নেই বা ত্রুটি")
                            status.text = "⚠️ ইন্টারনেট নেই বা ত্রুটি"
                        }
                        break
                    }
                } else if (clip.pcm.isEmpty()) {
                    ui.post { status.text = "🤖 শুনছি… বলুন" }
                }
                running = micOn
            }
            // A failed request used to leave the key red and "listening" for ever, which
            // is how a dead microphone looked from the outside: the toolbar said it was
            // hearing you while nothing could ever arrive.
            if (micOn) ui.post { stopMic() }
        }
        aiThread = t
        t.start()
    }

    /** One utterance ready to send: the samples, and whether they held any speech. */
    private class Clip(val pcm: ByteArray, val heard: Boolean)

    /**
     * One utterance. Reads 100 ms at a time and lets [Voice.SpeechRun] decide when the
     * sentence is over — see the note on that class for why the rule lives there.
     *
     * Returns null only when the microphone itself could not be opened: an empty or
     * speechless clip is returned as it is, so the caller can tell the user what it heard.
     */
    private fun recordClip(): Clip? {
        val min = AudioRecord.getMinBufferSize(AI_RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, AI_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, AI_RATE * 2))
        } catch (e: Exception) {
            null
        } ?: return null
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
        val buf = ByteArrayOutputStream()
        val chunk = ShortArray(AI_RATE / 10)
        val run = Voice.SpeechRun()
        var badReads = 0
        try {
            rec.startRecording()
            while (micOn) {
                val n = rec.read(chunk, 0, chunk.size)
                if (n <= 0) {
                    // A microphone another app is holding answers every read with an error
                    // code. Spinning on that burned the battery until the cap expired and
                    // produced a clip of nothing, so give up on it quickly instead.
                    if (++badReads > 20) break
                    continue
                }
                badReads = 0
                var sum = 0.0
                for (i in 0 until n) sum += chunk[i].toDouble() * chunk[i]
                val rms = Math.sqrt(sum / n)
                ui.post { wave?.push((rms / 700.0).toFloat()) }
                for (i in 0 until n) {
                    val v = chunk[i].toInt()
                    buf.write(v and 0xFF)
                    buf.write((v shr 8) and 0xFF)
                }
                if (run.feed(rms)) break
                if (run.full()) break
            }
        } catch (e: Exception) {
            return null
        } finally {
            try { rec.stop() } catch (e: Exception) {}
            rec.release()
            ui.post { wave?.push(0f) }
        }
        return Clip(buf.toByteArray(), run.heard)
    }

    /** The phone's own language, used only for the settings caption. */
    private fun deviceLang(): String =
        Locale.getDefault().toLanguageTag().takeIf { it.isNotBlank() } ?: "en-US"

    /** True when this phone can work the spoken language out by itself. */
    private fun canDetect(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    private fun scriptTag(s: String): String = Voice.scriptTag(s)

    private fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
        val canDetect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        if (Voice.useDetection(prefs.voiceMode, canDetect, detectOk)) {
            // No EXTRA_LANGUAGE here — a hint fights the detector.
            i.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
            val allowed = prefs.voiceLangs.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (allowed.isNotEmpty())
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, ArrayList(allowed))
        } else {
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,
                Voice.requestLang(prefs.voiceMode, LANGS[mode], prefs.voiceLang, canDetect, detectOk))
        }
        sr?.startListening(i)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) { wave?.push(v) }
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() { wave?.push(0f) }
        override fun onEvent(t: Int, p: Bundle?) {}

        /** Live captioning: the text appears while you are still speaking. */
        override fun onPartialResults(b: Bundle?) {
            val p = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!micOn || p.isNullOrBlank()) return
            voiceTag = scriptTag(p)
            status.text = if (voiceTag.isEmpty()) "🎤 $p" else "$voiceTag $p"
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
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                    ui.postDelayed({ if (micOn) listen() }, 200)
                // The phone cannot do language detection after all — drop back to the
                // device language instead of failing the whole dictation.
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> {
                    detectOk = false
                    ui.postDelayed({ if (micOn) listen() }, 200)
                }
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
        val keys = prefs.keyList
        if (keys.isEmpty()) { voiceCommit(text); return }
        Thread {
            try {
                val fixed = Gemini.fix(keys, prefs.model, text)
                ui.post { voiceCommit(fixed) }
            } catch (e: ApiErr) {
                ui.post { toast(e.msg); voiceCommit(text) }
            }
        }.start()
    }

    private fun voiceCommit(s: String) {
        // An empty answer must never be committed: `commitText(" ")` types nothing and
        // looks exactly like the keyboard ignoring the user, which is the bug this whole
        // path was reported as.
        if (!Voice.hasSpeech(s)) {
            status.text = "🔇 কিছু বোঝা গেল না — আবার বলুন"
            return
        }
        currentInputConnection?.commitText("$s ", 1)
        typed.append("$s ")
        saveTyped()
        // Set the flag from the final text as well — some phones never send partials,
        // and then this is the only chance to show which language was heard.
        voiceTag = scriptTag(s)
        if (micOn) status.text = voiceStatusText()
    }
}
