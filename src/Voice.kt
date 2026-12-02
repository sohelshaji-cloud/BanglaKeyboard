package com.bangla.keyboard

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
}
