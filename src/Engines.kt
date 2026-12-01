package com.bangla.keyboard

object Avro {
    private val CONS = mapOf(
        "kkh" to "ক\u09CDষ", "GG" to "জ\u09CDঞ", "chh" to "ছ", "kh" to "খ", "gh" to "ঘ", "Ng" to "ঙ", "NG" to "ঞ",
        "ch" to "চ", "jh" to "ঝ", "Th" to "ঠ", "Dh" to "ঢ", "th" to "থ", "dh" to "ধ", "ph" to "ফ", "bh" to "ভ",
        "sh" to "শ", "Sh" to "ষ", "Rh" to "ঢ়", "k" to "ক", "g" to "গ", "c" to "চ", "j" to "জ", "T" to "ট",
        "D" to "ড", "N" to "ণ", "t" to "ত", "d" to "দ", "n" to "ন", "p" to "প", "f" to "ফ", "b" to "ব",
        "v" to "ভ", "m" to "ম", "z" to "য", "r" to "র", "l" to "ল", "S" to "শ", "s" to "স", "h" to "হ",
        "R" to "ড়", "y" to "য়", "q" to "ক", "x" to "ক\u09CDস"
    )
    private val VOW = mapOf(
        "rri" to ("ঋ" to "ৃ"), "OI" to ("ঐ" to "ৈ"), "OU" to ("ঔ" to "ৌ"), "oi" to ("ঐ" to "ৈ"),
        "ou" to ("ঔ" to "ৌ"), "a" to ("আ" to "া"), "i" to ("ই" to "ি"), "I" to ("ঈ" to "ী"),
        "u" to ("উ" to "ু"), "U" to ("ঊ" to "ূ"), "e" to ("এ" to "ে"), "O" to ("ও" to "ো"), "o" to ("অ" to "")
    )
    private val SIGN = mapOf("ng" to "ং", ":" to "ঃ", "^" to "ঁ")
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
                    if (c != null) { if (pc) sb.append("\u09CD"); sb.append(c); pc = true; i += l; done = true }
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
