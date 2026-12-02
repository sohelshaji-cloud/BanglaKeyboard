package com.bangla.keyboard

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Wraps raw microphone PCM in a WAV container so it can be posted to Gemini.
 *
 * Deliberately free of Android types: the header is 44 exact bytes and a wrong field
 * makes Gemini reject the clip, so the bytes are unit tested rather than trusted.
 */
object Wav {

    const val HEADER_BYTES = 44

    /** The canonical 44-byte RIFF/WAVE header for 16-bit PCM. */
    fun header(pcmBytes: Int, sampleRate: Int, channels: Int): ByteArray {
        val bits = 16
        val blockAlign = channels * bits / 8
        val byteRate = sampleRate * blockAlign
        val b = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray(Charsets.US_ASCII))
        b.putInt(36 + pcmBytes)          // file size minus the first 8 bytes
        b.put("WAVE".toByteArray(Charsets.US_ASCII))
        b.put("fmt ".toByteArray(Charsets.US_ASCII))
        b.putInt(16)                     // PCM fmt chunk size
        b.putShort(1)                    // format 1 = uncompressed PCM
        b.putShort(channels.toShort())
        b.putInt(sampleRate)
        b.putInt(byteRate)
        b.putShort(blockAlign.toShort())
        b.putShort(bits.toShort())
        b.put("data".toByteArray(Charsets.US_ASCII))
        b.putInt(pcmBytes)
        return b.array()
    }

    /** Header + samples, ready to be base64'd into a Gemini request. */
    fun of(pcm: ByteArray, sampleRate: Int, channels: Int): ByteArray {
        val out = ByteArrayOutputStream(HEADER_BYTES + pcm.size)
        out.write(header(pcm.size, sampleRate, channels))
        out.write(pcm)
        return out.toByteArray()
    }
}
