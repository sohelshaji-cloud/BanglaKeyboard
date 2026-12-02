package com.bangla.keyboard

/**
 * Hard cap on one AI utterance, in 100 ms slices — 20 seconds.
 *
 * The old code let a single utterance run to 30 s. A clip that long is ~1 MB of PCM,
 * ~1.3 MB once base64'd, and the request carries a 45 s read timeout: the words were
 * recorded and then thrown away on the timeout. Dictation that hears you and types
 * nothing is worse than dictation that stops early.
 */
const val AI_MAX_SLICES = 200

/**
 * Voice-typing language logic.
 *
 * Kept completely free of Android types so it can be unit tested. The earlier mess —
 * Bengali speech coming out as English and the other way round — came from *guessing*
 * here (falling back to the phone's own locale), and guessing is exactly what tests
 * are for.
 */
object Voice {

    /** Follow the keyboard page: Bengali page -> Bengali, English page -> English. */
    const val MODE_PAGE = 0

    /** Let the phone work the language out by itself. Android 14+ only. */
    const val MODE_AUTO = 1

    /** Always dictate in one language the user picked. */
    const val MODE_FIXED = 2

    /**
     * Record the clip and let Gemini write it down. The only way to get true
     * multi-language dictation on a phone whose own recogniser cannot detect languages
     * (Android 13 and older) — it needs an API key.
     */
    const val MODE_AI = 3

    /** True when this mode needs the microphone recorded rather than the OS recogniser. */
    fun usesAi(mode: Int, hasKey: Boolean): Boolean = mode == MODE_AI && hasKey

    /**
     * Where to land when AI dictation cannot run — out of quota, or no key at all.
     *
     * This used to land on MODE_FIXED with the language `bn-BD`: a language the app picked,
     * not the user, and it never let go. Worse than the failure it replaced — from then on
     * every utterance went through the phone's Bengali recogniser, so English speech came
     * back in Bengali script for ever, and the setting that caused it lived three taps deep
     * in a dialog the user had no reason to open. Land on the best the phone can actually
     * do, and leave choosing a single language to the user.
     */
    fun fallbackMode(canDetect: Boolean): Int = if (canDetect) MODE_AUTO else MODE_PAGE

    /**
     * Which mode to start in. With a key, AI dictation wins outright: the OS recogniser
     * takes one language per request, so a Bengali speaker kept getting English text.
     * Without one, fall back to whatever the phone can actually do.
     */
    fun defaultMode(hasKey: Boolean, canDetect: Boolean): Int = when {
        hasKey -> MODE_AI
        canDetect -> MODE_AUTO
        else -> MODE_PAGE
    }

    /**
     * Which BCP-47 tag to hand the recogniser. An empty string means "no hint — you
     * decide", which is what language detection wants.
     *
     * @param mode      MODE_PAGE / MODE_AUTO / MODE_FIXED
     * @param pageLang  language of the keyboard page the user is looking at
     * @param fixedLang the tag chosen in settings
     * @param canDetect true when this OS version can detect languages at all
     * @param detectOk  false once the phone has said detection does not work
     */
    fun requestLang(mode: Int, pageLang: String, fixedLang: String,
                    canDetect: Boolean, detectOk: Boolean): String {
        if (mode == MODE_FIXED && fixedLang.isNotBlank()) return fixedLang
        if (useDetection(mode, canDetect, detectOk)) return ""
        // MODE_PAGE, and every fallback: the page the user is looking at is the one
        // thing we can always trust. Never the phone's own locale — that is what made
        // a Bengali speaker on an English phone get English text.
        return pageLang
    }

    /** True when the request should carry the language-detection extras. */
    fun useDetection(mode: Int, canDetect: Boolean, detectOk: Boolean): Boolean =
        mode == MODE_AUTO && canDetect && detectOk

    /**
     * The flag for the language a transcript is written in, decided by counting
     * characters: whichever script most of the text uses wins. A stray Latin word
     * inside a Bengali sentence therefore does not flip the label.
     */
    fun scriptTag(text: String): String {
        var bn = 0; var ko = 0; var hi = 0; var ar = 0; var latin = 0
        for (ch in text) {
            val b = ch.code
            when {
                b in 0x0980..0x09FF -> bn++
                b in 0xAC00..0xD7AF || b in 0x1100..0x11FF -> ko++
                b in 0x0900..0x097F -> hi++
                b in 0x0600..0x06FF -> ar++
                b in 0x0041..0x024F -> latin++
            }
        }
        val best = maxOf(bn, ko, hi, ar, latin)
        if (best == 0) return ""
        // Ties resolve in this order, which matches the order of the language list.
        return when (best) {
            bn -> "🇧🇩"
            ko -> "🇰🇷"
            hi -> "🇮🇳"
            ar -> "🇸🇦"
            else -> "🇬🇧"
        }
    }

    /**
     * True when a transcript is worth typing at all.
     *
     * A clip that held no speech comes back empty (or as bare punctuation), and the app
     * used to commit that anyway — `commitText(" ")`, which looks exactly like the
     * keyboard ignoring the user. An answer with no letter or digit in any script is not
     * a transcript, so it must be reported, never silently committed.
     */
    fun hasSpeech(text: String): Boolean = text.any { it.isLetterOrDigit() }

    /**
     * The end-of-speech rule, as one testable object.
     *
     * This is where "I spoke and nothing was typed" came from. The rule lived inside the
     * recording loop, so it could only be tuned by ear on a phone, and a rule that never
     * fires records until the hard cap — by which time the request has timed out and the
     * words are gone. Noise is measured against the loudest moment of *this* utterance,
     * because an absolute threshold never fires on a noisy microphone.
     */
    class SpeechRun(
        /** Slices of speech (~100 ms each) before a pause is allowed to end the sentence. */
        private val minSpeech: Int = 3,
        /** Slices of quiet that end the sentence once speech has started (~1.2 s). */
        private val endQuiet: Int = 12,
        /** Slices of continuous quiet that end the utterance whatever came before (~4 s). */
        private val silentQuiet: Int = 40,
        /** Hard cap, in slices. */
        private val maxSlices: Int = AI_MAX_SLICES
    ) {
        var spoke = 0
            private set
        var quiet = 0
            private set
        private var peak = 0.0
        private var slices = 0

        /** True once enough speech has been heard for the clip to be worth sending. */
        val heard: Boolean get() = spoke >= minSpeech

        /** The noise floor of this utterance: 12% of its loudest moment, never below noise. */
        fun floor(): Double = maxOf(NOISE_FLOOR, peak * 0.12)

        /** Feed one slice's RMS. Returns true when the microphone should stop. */
        fun feed(rms: Double): Boolean {
            slices++
            if (rms > peak) peak = rms
            if (rms > floor()) { spoke++; quiet = 0 } else quiet++
            return over()
        }

        /** True when the utterance is over: a long enough pause, or nothing at all. */
        fun over(): Boolean = (spoke >= minSpeech && quiet > endQuiet) || quiet > silentQuiet

        /** True when the hard cap has been reached and the clip must be sent as it is. */
        fun full(): Boolean = slices >= maxSlices

        companion object {
            /** Below this the microphone is noise, whatever the utterance's peak was. */
            const val NOISE_FLOOR = 200.0
        }
    }
}
