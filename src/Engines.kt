package com.bangla.keyboard

object Avro {
    private val CONS = mapOf(
        "kkh" to "ক\u09CDষ", "kSh" to "ক\u09CDষ", "GY" to "জ\u09CDঞ", "jny" to "জ\u09CDঞ",
        "chh" to "ছ", "Ch" to "ছ", "kh" to "খ", "gh" to "ঘ", "Ng" to "ঙ", "NG" to "ঞ", "n~" to "ঞ",
        "ch" to "চ", "jh" to "ঝ", "Th" to "ঠ", "Dh" to "ঢ", "th" to "থ", "dh" to "ধ", "ph" to "ফ", "bh" to "ভ",
        "sh" to "শ", "Sh" to "ষ", "Rh" to "ঢ়", "k" to "ক", "q" to "ক", "g" to "গ", "c" to "চ", "j" to "জ", "T" to "ট",
        "D" to "ড", "N" to "ণ", "t" to "ত", "d" to "দ", "n" to "ন", "p" to "প", "f" to "ফ", "b" to "ব", "w" to "ব",
        "v" to "ভ", "m" to "ম", "z" to "য", "r" to "র", "l" to "ল", "S" to "শ", "s" to "স", "h" to "হ",
        "R" to "ড়", "y" to "য়", "Y" to "য়", "x" to "ক\u09CDস"
    )
    private val VOW = mapOf(
        "rri" to ("ঋ" to "ৃ"),
        "aa" to ("আ" to "া"), "A" to ("আ" to "া"),
        "ii" to ("ঈ" to "ী"), "ee" to ("ঈ" to "ী"), "I" to ("ঈ" to "ী"),
        "oo" to ("উ" to "ু"), "uu" to ("ঊ" to "ূ"), "U" to ("ঊ" to "ূ"),
        "OI" to ("ঐ" to "ৈ"), "oi" to ("ঐ" to "ৈ"), "OU" to ("ঔ" to "ৌ"), "ou" to ("ঔ" to "ৌ"),
        "a" to ("আ" to "া"), "i" to ("ই" to "ি"), "u" to ("উ" to "ু"),
        "e" to ("এ" to "ে"), "E" to ("এ" to "ে"), "O" to ("ও" to "ো"), "o" to ("অ" to "")
    )
    private val SIGN = mapOf(
        "t``" to "ৎ", ",," to "\u09CD", "ng" to "ং", "M" to "ং",
        ":" to "ঃ", "H" to "ঃ", "^" to "ঁ", "~" to "ঁ")
    private const val BD = "০১২৩৪৫৬৭৮৯"

    fun convert(w: String): String {
        val sb = StringBuilder()
        var pc = false
        var i = 0
        while (i < w.length) {
            var done = false
            var l = 4
            while (l >= 1 && !done) {
                if (i + l <= w.length) {
                    val s = w.substring(i, i + l)
                    val c = CONS[s]; val v = VOW[s]; val g = SIGN[s]
                    if (c != null) {
                        // y / Y straight after a consonant is the jofola ্য — never য়
                        if (s == "y" || s == "Y") {
                            if (pc) sb.append("\u09CD\u09AF") else sb.append("য়")
                        } else {
                            if (pc) sb.append("\u09CD")
                            sb.append(c)
                        }
                        pc = true; i += l; done = true
                    }
                    else if (v != null) { sb.append(if (pc) v.second else v.first); pc = false; i += l; done = true }
                    else if (g != null) { sb.append(g); pc = false; i += l; done = true }
                }
                l--
            }
            if (!done) {
                val c = w[i]
                if (c in '0'..'9') sb.append(BD[c - '0']) else sb.append(c)
                pc = false; i++
            }
        }
        return sb.toString()
    }
}

object Hangul {
    private const val LEAD = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
    private const val VOW = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
    private const val TAIL = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"
    private val VC = mapOf("ㅗㅏ" to 'ㅘ', "ㅗㅐ" to 'ㅙ', "ㅗㅣ" to 'ㅚ', "ㅜㅓ" to 'ㅝ', "ㅜㅔ" to 'ㅞ', "ㅜㅣ" to 'ㅟ', "ㅡㅣ" to 'ㅢ')
    private val TC = mapOf("ㄱㅅ" to 'ㄳ', "ㄴㅈ" to 'ㄵ', "ㄴㅎ" to 'ㄶ', "ㄹㄱ" to 'ㄺ', "ㄹㅁ" to 'ㄻ', "ㄹㅂ" to 'ㄼ',
        "ㄹㅅ" to 'ㄽ', "ㄹㅌ" to 'ㄾ', "ㄹㅍ" to 'ㄿ', "ㄹㅎ" to 'ㅀ', "ㅂㅅ" to 'ㅄ')

    private fun isV(c: Char) = VOW.indexOf(c) >= 0

    fun compose(cur: List<Char>): String {
        if (cur.isEmpty()) return ""
        if (cur.size == 1 || isV(cur[0])) return cur[0].toString()
        val l = LEAD.indexOf(cur[0])
        var idx = 2
        var vch = cur[1]
        if (idx < cur.size && isV(cur[idx])) { vch = VC["${cur[1]}${cur[idx]}"]!!; idx++ }
        val v = VOW.indexOf(vch)
        if (l < 0 || v < 0) return cur.joinToString("")   // tail-only jamo with no vowel yet
        val tails = cur.subList(idx, cur.size)
        val t = when (tails.size) {
            0 -> 0
            1 -> TAIL.indexOf(tails[0])
            else -> TAIL.indexOf(TC["${tails[0]}${tails[1]}"]!!)
        }
        return (0xAC00 + (l * 21 + v) * 28 + t).toChar().toString()
    }

    /** Adds one jamo; returns text that is finished and must be committed. */
    fun feed(cur: MutableList<Char>, j: Char): String {
        if (cur.isEmpty()) { cur.add(j); return "" }
        if (cur.size == 1) {
            if (!isV(cur[0]) && isV(j)) { cur.add(j); return "" }
            val out = cur[0].toString(); cur.clear(); cur.add(j); return out
        }
        val vCount = if (cur.size > 2 && isV(cur[2])) 2 else 1
        val tCount = cur.size - 1 - vCount
        if (isV(j)) {
            if (tCount == 0) {
                if (vCount == 1 && VC.containsKey("${cur[1]}$j")) { cur.add(j); return "" }
                val out = compose(cur); cur.clear(); cur.add(j); return out
            }
            val moved = cur.removeAt(cur.size - 1)
            val out = compose(cur); cur.clear(); cur.add(moved); cur.add(j); return out
        }
        val canTail = when (tCount) {
            0 -> TAIL.indexOf(j) > 0
            1 -> TC.containsKey("${cur[cur.size - 1]}$j")
            else -> false
        }
        if (canTail) { cur.add(j); return "" }
        val out = compose(cur); cur.clear(); cur.add(j); return out
    }
}

/**
 * Korean 3-set (세벌식 390). Values come from the libhangul `hangul_keyboard_table_390`
 * table, so the key positions match the real 1990 공병우 layout.
 */
object Sebeol {
    val ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    val DIGITS = "1234567890"

    /** Unshifted layer — left hand writes 첫소리, right hand 가운뎃소리, bottom row 끝소리. */
    val BASE = mapOf(
        'q' to 'ㅅ', 'w' to 'ㄹ', 'e' to 'ㅕ', 'r' to 'ㅐ', 't' to 'ㅓ',
        'y' to 'ㄹ', 'u' to 'ㄷ', 'i' to 'ㅁ', 'o' to 'ㅊ', 'p' to 'ㅍ',
        'a' to 'ㅇ', 's' to 'ㄴ', 'd' to 'ㅣ', 'f' to 'ㅏ', 'g' to 'ㅡ',
        'h' to 'ㄴ', 'j' to 'ㅇ', 'k' to 'ㄱ', 'l' to 'ㅈ',
        'z' to 'ㅁ', 'x' to 'ㄱ', 'c' to 'ㅔ', 'v' to 'ㅗ', 'b' to 'ㅜ',
        'n' to 'ㅅ', 'm' to 'ㅎ')

    /** Shift (윗글쇠) layer — only the keys that carry a jamo. */
    val SHIFT = mapOf(
        'q' to 'ㅍ', 'w' to 'ㅌ', 'e' to 'ㅋ', 'r' to 'ㅒ',
        'a' to 'ㄷ', 's' to 'ㄶ', 'd' to 'ㄺ', 'f' to 'ㄲ',
        'z' to 'ㅊ', 'x' to 'ㅄ', 'c' to 'ㄻ', 'v' to 'ㅀ')

    /** The number row carries jamo too in 3-set. */
    val DIGIT = mapOf(
        '1' to 'ㅎ', '2' to 'ㅆ', '3' to 'ㅂ', '4' to 'ㅛ', '5' to 'ㅠ',
        '6' to 'ㅑ', '7' to 'ㅖ', '8' to 'ㅢ', '9' to 'ㅜ', '0' to 'ㅋ')
}

/** Korean 천지인 — three columns: ㅣ ㆍ ㅡ on top, consonants underneath. */
object Cheonjiin {
    /** Pressing the same consonant key again walks this cycle. */
    val CON = mapOf(
        'ㄱ' to "ㄱㅋㄲ", 'ㄴ' to "ㄴㄹ", 'ㄷ' to "ㄷㅌ", 'ㅂ' to "ㅂㅍ",
        'ㅅ' to "ㅅㅎ", 'ㅈ' to "ㅈㅊ", 'ㅇ' to "ㅇㅁ")

    val CON_ROWS = listOf(
        listOf('ㄱ', 'ㄴ', 'ㄷ'), listOf('ㅂ', 'ㅅ', 'ㅈ'), listOf('ㅇ'))

    val VOWEL_KEYS = listOf('ㅣ', 'ㆍ', 'ㅡ')

    /** Which ㅣ / ㆍ / ㅡ presses make which vowel. */
    val VOW = mapOf(
        "ㅣ" to 'ㅣ', "ㆍ" to 'ㆍ', "ㅡ" to 'ㅡ',
        "ㅣㆍ" to 'ㅏ', "ㆍㅣ" to 'ㅓ', "ㅣㅣ" to 'ㅑ', "ㆍㆍ" to 'ㅕ',
        "ㆍㅡ" to 'ㅗ', "ㅡㆍ" to 'ㅜ', "ㆍㆍㅡ" to 'ㅛ', "ㅡㅡ" to 'ㅠ',
        "ㅣㆍㅣ" to 'ㅐ', "ㆍㅣㅣ" to 'ㅔ', "ㅣㅣㅣ" to 'ㅒ', "ㆍㆍㅣ" to 'ㅖ',
        "ㆍㅡㅣ" to 'ㅚ', "ㆍㅡㅣㆍ" to 'ㅘ', "ㆍㅡㅣㆍㅣ" to 'ㅙ',
        "ㅡㆍㆍㅣ" to 'ㅝ', "ㅡㆍㆍㅣㅣ" to 'ㅞ', "ㅡㆍㅣ" to 'ㅟ', "ㅡㅣ" to 'ㅢ')

    /** Longest prefix of [seq] that is a real vowel, together with that vowel. */
    fun vowel(seq: String): Pair<String, Char?> {
        for (n in seq.length downTo 1) {
            val p = seq.substring(0, n)
            VOW[p]?.let { return p to it }
        }
        return "" to null
    }
}
