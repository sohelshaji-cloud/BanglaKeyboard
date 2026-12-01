package com.bangla.keyboard

/** One colour scheme for the keyboard. */
data class KTheme(
    val name: String,
    val bg: Int,
    val key: Int,
    val fn: Int,
    val accent: Int,
    val text: Int,
    val sub: Int
)

object Themes {
    val list = listOf(
        KTheme("ডার্ক", 0xFF1B211E.toInt(), 0xFF2A322E.toInt(), 0xFF39433E.toInt(),
            0xFF3FBF93.toInt(), 0xFFE8ECE9.toInt(), 0xFF9DB0A8.toInt()),
        KTheme("লাইট", 0xFFF3F5F4.toInt(), 0xFFFFFFFF.toInt(), 0xFFDCE3DF.toInt(),
            0xFF2E9E77.toInt(), 0xFF16211C.toInt(), 0xFF6B7A73.toInt()),
        KTheme("নীল", 0xFF0E1726.toInt(), 0xFF1B2740.toInt(), 0xFF25334F.toInt(),
            0xFF3B82F6.toInt(), 0xFFE6EEF8.toInt(), 0xFF8FA6C4.toInt()),
        KTheme("বেগুনি", 0xFF1A1026.toInt(), 0xFF271838.toInt(), 0xFF34214A.toInt(),
            0xFF9B6CF0.toInt(), 0xFFEDE4FA.toInt(), 0xFFA794C4.toInt()),
        KTheme("গোলাপি", 0xFFFFF4F8.toInt(), 0xFFFFFFFF.toInt(), 0xFFF7D9E4.toInt(),
            0xFFE0559A.toInt(), 0xFF2A1220.toInt(), 0xFF9A7385.toInt()),
        KTheme("সবুজ", 0xFF0C1F16.toInt(), 0xFF15301F.toInt(), 0xFF1D3F2A.toInt(),
            0xFF34C46B.toInt(), 0xFFE3F5E8.toInt(), 0xFF8FB59C.toInt()),
        KTheme("রাত", 0xFF000000.toInt(), 0xFF161616.toInt(), 0xFF242424.toInt(),
            0xFF9E9E9E.toInt(), 0xFFF2F2F2.toInt(), 0xFF9E9E9E.toInt()),
        KTheme("অ্যাম্বার", 0xFF211A0E.toInt(), 0xFF2E2513.toInt(), 0xFF3D3119.toInt(),
            0xFFF0A93B.toInt(), 0xFFF6EEDD.toInt(), 0xFFB8A279.toInt())
    )

    fun get(i: Int): KTheme {
        val t = list[i.coerceIn(0, list.size - 1)]
        // Function keys carry a hint of the accent colour — the keyboard's signature look.
        return t.copy(fn = blend(t.fn, t.accent, 0.20f))
    }

    /** Mix two ARGB colours; f = 0 keeps a, f = 1 gives b. */
    private fun blend(a: Int, b: Int, f: Float): Int {
        fun ch(s: Int): Int {
            val av = (a shr s) and 0xFF
            val bv = (b shr s) and 0xFF
            return (av + (bv - av) * f).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
