package com.bangla.keyboard

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** A failure worth showing the user verbatim. */
class ApiErr(
    val msg: String,
    /** The model name does not exist any more — another name is worth trying. */
    val notFound: Boolean = false,
    /** The server is busy (5xx). The request was fine, so retrying usually works. */
    val retryable: Boolean = false
) : Exception(msg)

/**
 * Voice-dictation cleanup via Gemini.
 *
 * Model names get retired without warning — the shipped default `gemini-2.5-flash` was
 * gone and every request came back 404, which the app reported as a generic "could not
 * fix". So the model is now resolved at runtime: try what is configured, and if the
 * server says it does not exist, ask Google which models this key can actually use.
 */
object Gemini {

    /** Model names tried in order when the configured one has been retired. */
    val FALLBACKS = listOf(
        "gemini-flash-latest", "gemini-3.8-flash", "gemini-3.6-flash",
        "gemini-3.5-flash-lite", "gemini-2.5-flash")

    /** The model the last successful call used, so the UI can save it. */
    @Volatile
    var lastModel: String = ""

    /**
     * 5xx means Google's side is overloaded or briefly down — nothing is wrong with the
     * request, so it is worth trying again (and worth trying another model).
     */
    fun isBusy(code: Int): Boolean = code == 500 || code == 502 || code == 503 || code == 504

    /** The message for an HTTP status, shared by both request kinds. */
    fun errFor(code: Int, model: String): ApiErr = when {
        code == 404 -> ApiErr("⚠️ মডেল '$model' আর নেই", notFound = true)
        code == 429 -> ApiErr("⚠️ আপনার API-র সীমা শেষ হয়েছে (429)")
        code == 400 || code == 401 || code == 403 -> ApiErr("⚠️ API কী ভুল বা মেয়াদ শেষ ($code)")
        isBusy(code) -> ApiErr("⚠️ AI সার্ভার এখন ব্যস্ত ($code) — একটু পরে আবার চেষ্টা করুন", retryable = true)
        else -> ApiErr("⚠️ সার্ভার ত্রুটি ($code)")
    }

    /**
     * Run one attempt, giving a busy server a second and third chance with a growing
     * pause. Anything that is not a busy-server error is returned to the caller straight
     * away, because repeating it would fail the same way.
     */
    private fun <T> attempt(tries: Int, block: () -> T): T {
        var last: ApiErr? = null
        for (i in 0 until tries) {
            try {
                return block()
            } catch (e: ApiErr) {
                last = e
                if (!e.retryable) throw e
                if (i < tries - 1) {
                    try { Thread.sleep(900L * (i + 1)) } catch (x: InterruptedException) {}
                }
            }
        }
        throw last ?: ApiErr("⚠️ সার্ভার ত্রুটি")
    }

    /**
     * Choose a usable model from a `/v1beta/models` response body.
     *
     * Kept pure so it can be unit tested. Prefers a text "flash" model and skips the
     * image / speech / live-only ones, which would answer with the wrong kind of content.
     */
    fun pickModel(json: String): String? {
        val arr: JSONArray = try {
            JSONObject(json).optJSONArray("models") ?: return null
        } catch (e: Exception) {
            return null
        }
        var pick: String? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name").removePrefix("models/")
            if (name.isBlank()) continue
            val methods = o.optJSONArray("supportedGenerationMethods")
                ?: o.optJSONArray("supportedActions")
            if (methods != null) {
                var generates = false
                for (j in 0 until methods.length()) {
                    if (methods.optString(j).endsWith("generateContent")) { generates = true; break }
                }
                if (!generates) continue
            }
            // A response with neither field is judged on its name alone — the field has
            // been renamed once already and a missing one must not hide every model.
            val lower = name.lowercase()
            if (!lower.contains("flash")) continue
            if (lower.contains("image") || lower.contains("tts") || lower.contains("live") ||
                lower.contains("embedding")) continue
            pick = name
            // "…-latest" always points at a current model, so prefer it outright.
            if (lower.contains("latest")) break
        }
        return pick
    }

    /** Ask Google which models this key may use. Returns null when the call fails. */
    fun bestModel(key: String): String? {
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models")
            .openConnection() as HttpURLConnection
        c.setRequestProperty("x-goog-api-key", key)
        c.connectTimeout = 8000
        c.readTimeout = 15000
        if (c.responseCode != 200) return null
        return pickModel(c.inputStream.bufferedReader().readText())
    }

    /**
     * Correct the spelling of a dictated sentence, never translating it.
     * Walks the configured model, the known-good list, then live discovery.
     */
    fun fix(key: String, model: String, text: String, lang: String): String {
        var last: ApiErr? = null
        val tried = ArrayList<String>()
        for (m in (listOf(model) + FALLBACKS).distinct()) {
            if (m.isBlank()) continue
            tried.add(m)
            try {
                return attempt(3) { call(key, m, text) }
            } catch (e: ApiErr) {
                last = e
                // A retired model name and a busy server are both worth another name;
                // a bad key or a spent quota fails the same way on every model.
                if (!e.notFound && !e.retryable) throw e
            }
        }
        val auto = try { bestModel(key) } catch (e: Exception) { null }
        if (auto != null && auto !in tried) {
            try {
                return attempt(2) { call(key, auto, text) }
            } catch (e: ApiErr) {
                last = e
            }
        }
        throw last ?: ApiErr("⚠️ কোনো সচল মডেল পাওয়া গেল না — API কী দেখুন")
    }

    /**
     * The instruction sent with a recorded clip. It has to say "write each part in the
     * language it was spoken in" or a mixed Bengali/English sentence comes back all in
     * one script, which is the exact complaint this whole path exists to fix.
     */
    const val TRANSCRIBE_PROMPT =
        "Transcribe this recording exactly as it was spoken, word for word. The speaker mixes " +
        "languages freely and often uses Bengali and English inside the same sentence, so write " +
        "each part in the language it was actually spoken in: Bengali words in Bengali script, " +
        "English words in Latin letters, Korean in Hangul, Hindi in Devanagari, Arabic in Arabic " +
        "script. Never translate anything, never answer it, never add a comment or a language " +
        "label. Reply with only the transcript, punctuated normally."

    /**
     * Build the request body for an audio transcription. Pure, so the exact JSON shape
     * (which Gemini is strict about) can be unit tested.
     */
    fun audioBody(prompt: String, wavBase64: String): String =
        JSONObject().put("contents", JSONArray().put(
            JSONObject().put("parts", JSONArray()
                .put(JSONObject().put("text", prompt))
                .put(JSONObject().put("inline_data", JSONObject()
                    .put("mime_type", "audio/wav")
                    .put("data", wavBase64)))))).toString()

    /** Pull the answer text out of a generateContent response. Pure. */
    fun parseText(resp: String): String =
        JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
            .getString("text").trim()

    /**
     * Turn a recorded clip into text.
     *
     * This is what makes voice typing work in every language on a phone whose own
     * recogniser cannot detect languages at all (Android 13 and older) — the audio goes
     * straight to the model instead of through `SpeechRecognizer`.
     */
    fun transcribe(key: String, model: String, wavBase64: String): String {
        var last: ApiErr? = null
        val tried = ArrayList<String>()
        for (m in (listOf(model) + FALLBACKS).distinct()) {
            if (m.isBlank()) continue
            tried.add(m)
            try {
                return attempt(3) { callAudio(key, m, wavBase64) }
            } catch (e: ApiErr) {
                last = e
                if (!e.notFound && !e.retryable) throw e
            }
        }
        val auto = try { bestModel(key) } catch (e: Exception) { null }
        if (auto != null && auto !in tried) {
            try {
                return attempt(2) { callAudio(key, auto, wavBase64) }
            } catch (e: ApiErr) {
                last = e
            }
        }
        throw last ?: ApiErr("⚠️ কোনো সচল মডেল পাওয়া গেল না — API কী দেখুন")
    }

    private fun callAudio(key: String, model: String, wavBase64: String): String {
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("x-goog-api-key", key)
        c.connectTimeout = 10000
        c.readTimeout = 45000
        c.doOutput = true
        val body = audioBody(TRANSCRIBE_PROMPT, wavBase64)
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        if (code != 200) throw errFor(code, model)
        val resp = c.inputStream.bufferedReader().readText()
        lastModel = model
        return parseText(resp)
    }

    private fun call(key: String, model: String, text: String): String {
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("x-goog-api-key", key)
        c.connectTimeout = 8000
        c.readTimeout = 15000
        c.doOutput = true
        // Never translate: whatever language was spoken is the language that comes out.
        val prompt = "You are a dictation corrector. The text below was dictated by voice and may be " +
            "in any language — the speaker normally uses Bengali, English or Korean. Fix only spelling " +
            "and obviously mis-heard words, keeping the text in the SAME language it is already written in. " +
            "Never translate it. Add nothing and drop nothing. Reply with only the corrected text.\n\n$text"
        val body = JSONObject().put("contents", JSONArray().put(
            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        if (code != 200) throw errFor(code, model)
        val resp = c.inputStream.bufferedReader().readText()
        lastModel = model
        return parseText(resp)
    }
}
