package com.bangla.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class EnginesTest {

    /* ------------------------------------------------ Avro Phonetic (Omicronlab) */

    @Test
    fun avroWords() {
        assertEquals("আমি", Avro.convert("ami"))
        assertEquals("বাংলা", Avro.convert("bangla"))
        assertEquals("আমার", Avro.convert("amar"))
        assertEquals("তুমি", Avro.convert("tumi"))
        assertEquals("কি", Avro.convert("ki"))
        assertEquals("কথা", Avro.convert("kotha"))
        assertEquals("খুব", Avro.convert("khub"))
        assertEquals("বন্ধু", Avro.convert("bondhu"))
        assertEquals("সুন্দর", Avro.convert("sundor"))
        assertEquals("কর্ম", Avro.convert("kormo"))
        assertEquals("বাংলাদেশ", Avro.convert("bangladesh"))
        assertEquals("পৃথিবী", Avro.convert("prrithibI"))
    }

    @Test
    fun avroHaAndHyan() {
        assertEquals("হ", Avro.convert("h"))
        assertEquals("হা", Avro.convert("ha"))
        assertEquals("হ্যা", Avro.convert("hya"))
        assertEquals("হ্যাঁ", Avro.convert("hya^"))
        assertEquals("হ্যাঁ", Avro.convert("hya~"))
        assertEquals("হ্যাঁ", Avro.convert("hza^"))
        assertEquals("ধন্যবাদ", Avro.convert("dhonyobad"))
    }

    /** y after a consonant must be the jofola ্য, never য় — the old engine got this wrong. */
    @Test
    fun avroJofola() {
        assertEquals("ক্য", Avro.convert("ky"))
        assertEquals("হ্য", Avro.convert("hy"))
        assertEquals("য়", Avro.convert("y"))
        assertEquals("আয়", Avro.convert("ay"))
    }

    @Test
    fun avroHasantaAndClusters() {
        assertEquals("ক্", Avro.convert("k,,"))
        assertEquals("ক্ষ", Avro.convert("kkh"))
        assertEquals("ক্ষ", Avro.convert("kSh"))
        assertEquals("ক্ষ", Avro.convert("k,,Sh"))
        assertEquals("ৎ", Avro.convert("t``"))
        assertEquals("জ্ঞ", Avro.convert("GY"))
        assertEquals("জ্ঞ", Avro.convert("jny"))
        assertEquals("ক্স", Avro.convert("x"))
    }

    @Test
    fun avroLongVowelsAndCaps() {
        assertEquals("ঈ", Avro.convert("ee"))
        assertEquals("ঈ", Avro.convert("ii"))
        assertEquals("ঈ", Avro.convert("I"))
        assertEquals("উ", Avro.convert("oo"))
        assertEquals("ঊ", Avro.convert("uu"))
        assertEquals("আ", Avro.convert("A"))
        assertEquals("এ", Avro.convert("E"))
        assertEquals("ব", Avro.convert("w"))
        assertEquals("য়", Avro.convert("Y"))
        assertEquals("ছ", Avro.convert("Ch"))
        assertEquals("ঞ", Avro.convert("n~"))
        assertEquals("ং", Avro.convert("M"))
        assertEquals("ঃ", Avro.convert("H"))
    }

    /** bhalo keeps the inherent vowel (ভাল); the ও-kar needs a capital O (bhalO). */
    @Test
    fun avroWordFinalO() {
        assertEquals("ভাল", Avro.convert("bhalo"))
        assertEquals("ভালো", Avro.convert("bhalO"))
        assertEquals("ভালো", Avro.convert("valO"))
        assertEquals("ঢাকা", Avro.convert("Dhaka"))
        assertEquals("ধাকা", Avro.convert("dhaka"))
    }

    @Test
    fun avroDigits() {
        assertEquals("০১২৩৪৫৬৭৮৯", Avro.convert("0123456789"))
    }

    @Test
    fun avroPunctuationPassesThrough() {
        assertEquals("আমি.", Avro.convert("ami."))
    }

    @Test
    fun hangulComposeBasic() {
        assertEquals("가", Hangul.compose(listOf('ㄱ', 'ㅏ')))
    }

    @Test
    fun hangulComposeWithTail() {
        assertEquals("각", Hangul.compose(listOf('ㄱ', 'ㅏ', 'ㄱ')))
    }

    @Test
    fun hangulFeedSequence() {
        val cur = mutableListOf<Char>()
        assertEquals("", Hangul.feed(cur, 'ㄱ'))
        assertEquals("", Hangul.feed(cur, 'ㅏ'))
        assertEquals("가", Hangul.compose(cur))
        assertEquals("", Hangul.feed(cur, 'ㄱ'))
        assertEquals("각", Hangul.compose(cur))
        // a vowel arriving after a tail pushes the tail out into the next syllable
        assertEquals("가", Hangul.feed(cur, 'ㅏ'))
        assertEquals("가", Hangul.compose(cur))
    }

    /* ------------------------------------------------ Korean 3-set (세벌식 390) */

    @Test
    fun sebeol390KeyMap() {
        assertEquals(listOf('ㅅ', 'ㄹ', 'ㅕ', 'ㅐ', 'ㅓ', 'ㄹ', 'ㄷ', 'ㅁ', 'ㅊ', 'ㅍ'),
            "qwertyuiop".map { Sebeol.BASE[it]!! })
        assertEquals(listOf('ㅇ', 'ㄴ', 'ㅣ', 'ㅏ', 'ㅡ', 'ㄴ', 'ㅇ', 'ㄱ', 'ㅈ'),
            "asdfghjkl".map { Sebeol.BASE[it]!! })
        assertEquals(listOf('ㅁ', 'ㄱ', 'ㅔ', 'ㅗ', 'ㅜ', 'ㅅ', 'ㅎ'),
            "zxcvbnm".map { Sebeol.BASE[it]!! })
        // the number row carries jamo in 3-set
        assertEquals('ㅎ', Sebeol.DIGIT['1']!!)
        assertEquals('ㅆ', Sebeol.DIGIT['2']!!)
        assertEquals('ㅜ', Sebeol.DIGIT['9']!!)
        // 윗글쇠 layer
        assertEquals('ㅍ', Sebeol.SHIFT['q']!!)
        assertEquals('ㄺ', Sebeol.SHIFT['d']!!)
        assertEquals('ㅄ', Sebeol.SHIFT['x']!!)
    }

    @Test
    fun sebeolTypesGage() {
        // 가 = k f ; 각 = k f x  (x is the final ㄱ of the 3-set bottom row)
        val cur = mutableListOf<Char>()
        assertEquals("", Hangul.feed(cur, Sebeol.BASE['k']!!))
        assertEquals("", Hangul.feed(cur, Sebeol.BASE['f']!!))
        assertEquals("가", Hangul.compose(cur))
        assertEquals("", Hangul.feed(cur, Sebeol.BASE['x']!!))
        assertEquals("각", Hangul.compose(cur))
    }

    /* -------------------------------------------------------- 천지인 (Chunjiin) */

    @Test
    fun cheonjiinVowels() {
        assertEquals('ㅣ', Cheonjiin.vowel("ㅣ").second)
        assertEquals('ㅡ', Cheonjiin.vowel("ㅡ").second)
        assertEquals('ㅏ', Cheonjiin.vowel("ㅣㆍ").second)
        assertEquals('ㅓ', Cheonjiin.vowel("ㆍㅣ").second)
        assertEquals('ㅑ', Cheonjiin.vowel("ㅣㅣ").second)
        assertEquals('ㅕ', Cheonjiin.vowel("ㆍㆍ").second)
        assertEquals('ㅗ', Cheonjiin.vowel("ㆍㅡ").second)
        assertEquals('ㅜ', Cheonjiin.vowel("ㅡㆍ").second)
        assertEquals('ㅛ', Cheonjiin.vowel("ㆍㆍㅡ").second)
        assertEquals('ㅠ', Cheonjiin.vowel("ㅡㅡ").second)
        assertEquals('ㅐ', Cheonjiin.vowel("ㅣㆍㅣ").second)
        assertEquals('ㅔ', Cheonjiin.vowel("ㆍㅣㅣ").second)
        assertEquals('ㅘ', Cheonjiin.vowel("ㆍㅡㅣㆍ").second)
        assertEquals('ㅚ', Cheonjiin.vowel("ㆍㅡㅣ").second)
        assertEquals('ㅢ', Cheonjiin.vowel("ㅡㅣ").second)
        // longest prefix wins, the rest is reported back as a fresh sequence
        val (pref, v) = Cheonjiin.vowel("ㅣㆍㆍ")
        assertEquals("ㅣㆍ", pref)
        assertEquals('ㅏ', v)
        assertEquals(null, Cheonjiin.vowel("").second)
    }

    @Test
    fun cheonjiinConsonantCycles() {
        assertEquals("ㄱㅋㄲ", Cheonjiin.CON['ㄱ'])
        assertEquals("ㄴㄹ", Cheonjiin.CON['ㄴ'])
        assertEquals("ㄷㅌ", Cheonjiin.CON['ㄷ'])
        assertEquals("ㅂㅍ", Cheonjiin.CON['ㅂ'])
        assertEquals("ㅅㅎ", Cheonjiin.CON['ㅅ'])
        assertEquals("ㅈㅊ", Cheonjiin.CON['ㅈ'])
        assertEquals("ㅇㅁ", Cheonjiin.CON['ㅇ'])
    }

    @Test
    fun cheonjiinBuildsGageul() {
        // 가 = ㄱ then ㅣㆍ ; 글 = ㄱ ㅡ ㄹ (ㄴ twice)
        val cur = mutableListOf<Char>()
        assertEquals("", Hangul.feed(cur, Cheonjiin.CON['ㄱ']!![0]))
        assertEquals("", Hangul.feed(cur, Cheonjiin.vowel("ㅣㆍ").second!!))
        assertEquals("가", Hangul.compose(cur))
    }
}
