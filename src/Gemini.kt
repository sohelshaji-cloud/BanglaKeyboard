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
    /** Another key, or another moment, may well work: the request itself was fine. */
    val retryable: Boolean = false,
    /** How long to wait before repeating this exact request. */
    val waitMs: Long = 900L,
    /** This key has run out of free quota — the only real answer is a different key. */
    val quota: Boolean = false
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
        code == 429 -> ApiErr(
            "⚠️ এই API কী-র সীমা শেষ (429)। সেটিংসে আরেকটা কী যোগ করুন, " +
                "নয়তো কিছুক্ষণ পরে আবার চেষ্টা করুন।",
            retryable = true, waitMs = 1500L, quota = true)
        code == 400 || code == 401 || code == 403 -> ApiErr("⚠️ API কী ভুল বা মেয়াদ শেষ ($code)")
        isBusy(code) -> ApiErr("⚠️ AI সার্ভার এখন ব্যস্ত ($code) — একটু পরে আবার চেষ্টা করুন",
            retryable = true, waitMs = 900L)
        else -> ApiErr("⚠️ সার্ভার ত্রুটি ($code)")
    }

    /**
     * Run one attempt, giving a busy or rate-limited server a second chance after a
     * pause. Anything else is handed straight back, because repeating it fails the same
     * way every time.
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
                    try { Thread.sleep(e.waitMs * (i + 1)) } catch (x: InterruptedException) {}
                }
            }
        }
        throw last ?: ApiErr("⚠️ সার্ভার ত্রুটি")
    }

    /**
     * Try every key against every usable model name.
     *
     * A key carries its own quota, so the moment one comes back 429 the useful move is
     * the next key, not another model name — which is why the two loops are nested this
     * way round. A retired model name, by contrast, is about the name, so that one walks
     * the list. Discovery through `/v1beta/models` is the last resort.
     */
    private fun <T> run(keys: List<String>, model: String, call: (String, String) -> T): T {
        var last: ApiErr? = null
        val names = (listOf(model) + FALLBACKS).filter { it.isNotBlank() }.distinct()
        for (k in keys) {
            for (m in names) {
                try {
                    return attempt(2) { call(k, m) }
                } catch (e: ApiErr) {
                    last = e
                    // A retired name is about the name, so the next name is the answer.
                    if (e.notFound) continue
                    // A spent quota belongs to the key: another name would only spend
                    // more of it, so move to the next key.
                    if (e.quota) break
                    // An overloaded server (5xx) is momentary and unrelated to the name —
                    // giving up here is what made dictation fail at random, so try the
                    // next name before the next key.
                    if (e.retryable) continue
                    break                        // a bad key or a malformed request — next key
                }
            }
        }
        for (k in keys) {
            val auto = try { bestModel(k) } catch (e: Exception) { null } ?: continue
            if (auto in names) continue
            try {
                return attempt(2) { call(k, auto) }
            } catch (e: ApiErr) {
                last = e
            }
        }
        throw last ?: ApiErr("⚠️ কোনো API কী কাজ করল না")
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
     *
     * Takes every key the user has saved, so a key whose quota is spent is simply skipped.
     */
    fun fix(keys: List<String>, model: String, text: String): String {
        val good = keys.filter { it.isNotBlank() }
        if (good.isEmpty()) throw ApiErr("⚠️ আগে সেটিংসে API কী বসান")
        return run(good, model) { k, m -> call(k, m, text) }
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
    fun parseText(resp: String): String = try {
        JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
            .getString("text").trim()
    } catch (e: Exception) {
        // A blocked or empty answer has no `content` at all. Throwing here turned that
        // into "no internet", which sent the user off to check their Wi-Fi for nothing:
        // an empty transcript is the honest answer, and the caller reports it as such.
        ""
    }

    /**
     * Turn a recorded clip into text.
     *
     * This is what makes voice typing work in every language, and in mixed sentences, on a
     * phone whose own recogniser takes one language per request and settles on English —
     * the audio goes straight to the model instead of through `SpeechRecognizer`.
     */
    fun transcribe(keys: List<String>, model: String, wavBase64: String): String {
        val good = keys.filter { it.isNotBlank() }
        if (good.isEmpty()) throw ApiErr("⚠️ আগে সেটিংসে API কী বসান")
        return run(good, model) { k, m -> callAudio(k, m, wavBase64) }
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
