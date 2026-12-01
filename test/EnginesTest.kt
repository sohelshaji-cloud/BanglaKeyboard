package com.bangla.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class EnginesTest {

    @Test
    fun avroWords() {
        assertEquals("আমি", Avro.convert("ami"))
        assertEquals("বাংলা", Avro.convert("bangla"))
        assertEquals("কি", Avro.convert("ki"))
        assertEquals("কথা", Avro.convert("kotha"))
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
}
