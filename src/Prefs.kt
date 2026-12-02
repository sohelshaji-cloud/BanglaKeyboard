package com.bangla.keyboard

import android.content.Context

/** All user settings, stored in SharedPreferences "p". */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("p", Context.MODE_PRIVATE)

    init {
        // The keyboard has been shrunk twice. Anyone still sitting on an older default
        // comes along; a size the user chose himself is never touched.
        if (!sp.getBoolean("size32", false)) {
            val v = sp.getInt("keyH", 0)
            if (v == 0 || v == 56 || v == 48 || v == 44 || v == 42 || v == 40) {
                sp.edit().putInt("keyH", 32).apply()
            }
            sp.edit().putBoolean("size32", true).apply()
        }
        // The phone's own recogniser takes one language per request and on many phones
        // settles on English, which is why a Bengali speaker kept getting English text.
        // Once an API key exists, AI dictation is simply the better path, so move
        // existing installs across once — a mode picked by hand is left alone.
        if (!sp.getBoolean("voiceAi", false) && !sp.getString("key", "").isNullOrBlank()) {
            val v = sp.getInt("voiceMode", -1)
            if (v == -1 || v == Voice.MODE_PAGE || v == Voice.MODE_AUTO) {
                sp.edit().putInt("voiceMode", Voice.MODE_AI).apply()
            }
            sp.edit().putBoolean("voiceAi", true).apply()
        }
    }

    var theme: Int
        get() = sp.getInt("theme", 0)
        set(v) { sp.edit().putInt("theme", v).apply() }

    var keyHeight: Int
        get() = sp.getInt("keyH", 32)
        set(v) { sp.edit().putInt("keyH", v).apply() }

    var sound: Boolean
        get() = sp.getBoolean("sound", true)
        set(v) { sp.edit().putBoolean("sound", v).apply() }

    var vibrate: Boolean
        get() = sp.getBoolean("vib", true)
        set(v) { sp.edit().putBoolean("vib", v).apply() }

    var autoSpace: Boolean
        get() = sp.getBoolean("aspace", true)
        set(v) { sp.edit().putBoolean("aspace", v).apply() }

    /** English: capitalise the first letter of a sentence. */
    var autoCap: Boolean
        get() = sp.getBoolean("autocap", true)
        set(v) { sp.edit().putBoolean("autocap", v).apply() }

    /** Space twice quickly -> ". " (or "। " in Bangla). */
    var doubleSpace: Boolean
        get() = sp.getBoolean("dspace", true)
        set(v) { sp.edit().putBoolean("dspace", v).apply() }

    /** Show Bengali numerals (১২৩) under the digit row in the Bangla keyboard. */
    var banglaDigits: Boolean
        get() = sp.getBoolean("bdigits", true)
        set(v) { sp.edit().putBoolean("bdigits", v).apply() }

    /** Number keyboard types Bengali numerals (০১২) instead of ASCII. */
    var numBangla: Boolean
        get() = sp.getBoolean("nbangla", false)
        set(v) { sp.edit().putBoolean("nbangla", v).apply() }

    /**
     * Gemini API keys, one per line (or comma separated).
     *
     * A free key carries a daily quota, and dictation eats it quickly. Keeping more than
     * one here means the app simply moves to the next key the moment one answers 429,
     * instead of the user being stuck until tomorrow.
     */
    var keys: String
        get() = sp.getString("keys", sp.getString("key", "") ?: "") ?: ""
        set(v) { sp.edit().putString("keys", v).apply() }

    /** The saved keys as a clean list, blanks and stray whitespace removed. */
    val keyList: List<String>
        get() = keys.split(',', '\n', '\r', '\t').map { it.trim() }.filter { it.isNotEmpty() }

    /** The first key — used wherever only "is AI available at all?" matters. */
    val key: String get() = keyList.firstOrNull() ?: ""

    var model: String
        get() = sp.getString("model", "gemini-flash-latest") ?: "gemini-flash-latest"
        set(v) { sp.edit().putString("model", v).apply() }

    /** Height of the 0-9 row; 0 = follow the letter keys. */
    var numRowHeight: Int
        get() = sp.getInt("numH", 0)
        set(v) { sp.edit().putInt("numH", v).apply() }

    /** Toolbar height in dp. */
    var toolbarHeight: Int
        get() = sp.getInt("topH", 32)
        set(v) { sp.edit().putInt("topH", v).apply() }

    /** Gap around each key, as a percentage of the default (100 = default). */
    var keySpacing: Int
        get() = sp.getInt("spacing", 100)
        set(v) { sp.edit().putInt("spacing", v).apply() }

    /** Key label size, as a percentage (70..160). */
    var fontScale: Int
        get() = sp.getInt("fontScale", 100)
        set(v) { sp.edit().putInt("fontScale", v).apply() }

    /** Voice typing: which language to dictate in — see Voice.MODE_*. */
    var voiceMode: Int
        // With a key, AI dictation is the best answer by a wide margin: it handles every
        // language and even mixed sentences. Without one, fall back by capability.
        get() = sp.getInt("voiceMode",
            Voice.defaultMode(key.isNotBlank(), android.os.Build.VERSION.SDK_INT >= 34))
        set(v) { sp.edit().putInt("voiceMode", v).apply() }

    /** The one language used when voiceMode is Voice.MODE_FIXED. */
    var voiceLang: String
        get() = sp.getString("voiceLang", "bn-BD") ?: "bn-BD"
        set(v) { sp.edit().putString("voiceLang", v).apply() }

    /** Languages handed to the recogniser for automatic detection (comma separated BCP-47). */
    var voiceLangs: String
        get() = sp.getString("voiceLangs", "bn-BD,en-US,ko-KR") ?: "bn-BD,en-US,ko-KR"
        set(v) { sp.edit().putString("voiceLangs", v).apply() }

    /** Show the Latin digit next to the Bengali one on the number keys ("1 / ১"). */
    var numLatinHint: Boolean
        get() = sp.getBoolean("numLatin", false)
        set(v) { sp.edit().putBoolean("numLatin", v).apply() }

    /** Show the Bengali letter under each Latin key in the Bangla (Avro) keyboard. */
    var bnHint: Boolean
        get() = sp.getBoolean("bnhint", false)
        set(v) { sp.edit().putBoolean("bnhint", v).apply() }

    /** Korean layout: 0 = 두벌식 (Dubeolsik), 1 = 세벌식 390, 2 = 천지인. */
    var koLayout: Int
        get() = sp.getInt("kolayout", 0)
        set(v) { sp.edit().putInt("kolayout", v).apply() }

    /** Show the Latin letter above the jamo on the Korean keys (off = plain Korean look). */
    var koLatin: Boolean
        get() = sp.getBoolean("kolatin", false)
        set(v) { sp.edit().putBoolean("kolatin", v).apply() }
}
