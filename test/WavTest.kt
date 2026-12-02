package com.bangla.keyboard

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A wrong WAV header makes Gemini reject the clip with a 400 and the user just sees
 * "it does not work", so the exact bytes are pinned down here.
 */
class WavTest {

    @Test
    fun headerIsExactlyFortyFourBytes() {
        assertEquals(44, Wav.header(0, 16000, 1).size)
        assertEquals(Wav.HEADER_BYTES, Wav.header(32000, 16000, 1).size)
    }

    @Test
    fun headerCarriesTheExpectedFields() {
        val h = Wav.header(pcmBytes = 16000, sampleRate = 16000, channels = 1)
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(h, 0, 4, Charsets.US_ASCII))
        assertEquals(36 + 16000, b.getInt(4))            // chunk size
        assertEquals("WAVE", String(h, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(h, 12, 4, Charsets.US_ASCII))
        assertEquals(16, b.getInt(16))                    // fmt chunk length
        assertEquals(1, b.getShort(20).toInt())           // PCM
        assertEquals(1, b.getShort(22).toInt())           // mono
        assertEquals(16000, b.getInt(24))                 // sample rate
        assertEquals(32000, b.getInt(28))                 // byte rate = rate * 1ch * 2B
        assertEquals(2, b.getShort(32).toInt())           // block align
        assertEquals(16, b.getShort(34).toInt())          // bits per sample
        assertEquals("data", String(h, 36, 4, Charsets.US_ASCII))
        assertEquals(16000, b.getInt(40))                 // data length
    }

    @Test
    fun stereoDoublesTheByteRate() {
        val b = ByteBuffer.wrap(Wav.header(4000, 16000, 2)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(2, b.getShort(22).toInt())
        assertEquals(64000, b.getInt(28))
        assertEquals(4, b.getShort(32).toInt())
    }

    @Test
    fun ofPrependsTheHeaderAndKeepsEverySample() {
        val pcm = byteArrayOf(1, 2, 3, 4, 5)
        val w = Wav.of(pcm, 16000, 1)
        assertEquals(44 + 5, w.size)
        assertArrayEquals(pcm, w.copyOfRange(44, w.size))
        assertTrue(String(w, 0, 4, Charsets.US_ASCII) == "RIFF")
    }

    @Test
    fun emptyRecordingStillProducesAValidFile() {
        val w = Wav.of(ByteArray(0), 16000, 1)
        assertEquals(44, w.size)
        assertEquals(36, ByteBuffer.wrap(w).order(ByteOrder.LITTLE_ENDIAN).getInt(4))
    }
}
