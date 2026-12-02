package com.bangla.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The shipped default model (`gemini-2.5-flash`) was retired by Google, so every voice
 * correction came back 404 and the app reported it as a generic "could not fix". These
 * tests pin down the model resolution that replaced the hard-coded name.
 */
class GeminiTest {

    private fun models(vararg entries: Pair<String, Boolean>): String {
        val arr = entries.joinToString(",") { (name, gen) ->
            val methods = if (gen) """["generateContent"]""" else """["embedContent"]"""
            """{"name":"models/$name","supportedGenerationMethods":$methods}"""
        }
        return """{"models":[$arr]}"""
    }

    @Test
    fun picksAFlashModelThatCanGenerateContent() {
        assertEquals("gemini-3.8-flash", Gemini.pickModel(models(
            "gemini-embedding-001" to false,
            "gemini-3.8-flash" to true)))
    }

    @Test
    fun prefersTheLatestAliasBecauseItNeverGoesStale() {
        assertEquals("gemini-flash-latest", Gemini.pickModel(models(
            "gemini-3.8-flash" to true,
            "gemini-flash-latest" to true)))
    }

    @Test
    fun skipsImageSpeechAndLiveOnlyModels() {
        // A model that answers with a picture, a voice clip or a live stream cannot
        // correct a dictated sentence.
        assertEquals("gemini-3.6-flash", Gemini.pickModel(models(
            "gemini-3-pro-image" to true,
            "gemini-3.8-flash-tts" to true,
            "gemini-3.8-live" to true,
            "gemini-3.6-flash" to true)))
    }

    @Test
    fun readsTheRenamedCapabilityFieldToo() {
        // The API has exposed this as both supportedGenerationMethods and supportedActions.
        val json = """{"models":[{"name":"models/gemini-3.8-flash","supportedActions":["generateContent"]}]}"""
        assertEquals("gemini-3.8-flash", Gemini.pickModel(json))
    }

    @Test
    fun aResponseWithNoCapabilityFieldStillYieldsAModel() {
        // A missing field must not hide every model, or auto-discovery returns nothing.
        val json = """{"models":[{"name":"models/gemini-3.8-flash"}]}"""
        assertEquals("gemini-3.8-flash", Gemini.pickModel(json))
    }

    @Test
    fun ignoresModelsThatCannotGenerateContent() {
        assertNull(Gemini.pickModel(models("gemini-embedding-001" to false)))
    }

    @Test
    fun survivesRubbishInsteadOfCrashing() {
        assertNull(Gemini.pickModel("not json at all"))
        assertNull(Gemini.pickModel("{}"))
        assertNull(Gemini.pickModel("""{"models":[]}"""))
        assertNull(Gemini.pickModel(""))
    }

    @Test
    fun alwaysHasFallbacksToTryWhenTheConfiguredModelIsGone() {
        // The list must not be empty, or a retired model leaves the user with nothing.
        assertEquals(true, Gemini.FALLBACKS.isNotEmpty())
        assertEquals(true, Gemini.FALLBACKS.contains("gemini-flash-latest"))
    }

    /* ------------------------------------------------------------ audio dictation */

    @Test
    fun audioBodyCarriesTheClipAsInlineWavData() {
        val body = org.json.JSONObject(Gemini.audioBody("TRANSCRIBE", "QUJD"))
        val parts = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("TRANSCRIBE", parts.getJSONObject(0).getString("text"))
        val inline = parts.getJSONObject(1).getJSONObject("inline_data")
        assertEquals("audio/wav", inline.getString("mime_type"))
        assertEquals("QUJD", inline.getString("data"))
    }

    @Test
    fun parseTextReadsTheFirstCandidateAndTrimsIt() {
        val resp = """{"candidates":[{"content":{"parts":[{"text":"  আমি ভালো আছি  "}]}}]}"""
        assertEquals("আমি ভালো আছি", Gemini.parseText(resp))
    }

    @Test
    fun aBlockedOrEmptyAnswerReadsAsAnEmptyTranscriptInsteadOfThrowing() {
        // A safety-blocked reply has no `content` at all. Throwing here surfaced as
        // "no internet", which sent the user off to check their Wi-Fi for nothing; an
        // empty transcript is the honest answer, and the caller reports it as such.
        assertEquals("", Gemini.parseText("""{"candidates":[{"finishReason":"SAFETY"}]}"""))
        assertEquals("", Gemini.parseText("""{"promptFeedback":{"blockReason":"OTHER"}}"""))
        assertEquals("", Gemini.parseText("not json"))
    }

    @Test
    fun theTranscribePromptForbidsTranslatingAndAnswering() {
        // The whole point is that English stays English and Bengali stays Bengali, and
        // that the model writes the words down instead of replying to them.
        val p = Gemini.TRANSCRIBE_PROMPT.lowercase()
        assertEquals(true, p.contains("never translate"))
        assertEquals(true, p.contains("only the transcript"))
    }

    @Test
    fun theTranscribePromptTellsTheModelToMixScriptsInsideOneSentence() {
        // "ami আজ office যাব" must come back with Bengali in Bengali script and the
        // English words in Latin letters, not all of it forced into one script.
        val p = Gemini.TRANSCRIBE_PROMPT.lowercase()
        assertEquals(true, p.contains("bengali words in bengali script"))
        assertEquals(true, p.contains("english words in latin letters"))
        assertEquals(true, p.contains("same sentence"))
    }

    /* ------------------------------------------------------------ failure handling */

    @Test
    fun fiveHundredsCountAsBusyAndWorthRetrying() {
        // A 503 means Google is overloaded, not that the request was wrong. Reporting it
        // as a plain failure (the shipped behaviour) made the user think the key was bad.
        assertEquals(true, Gemini.isBusy(500))
        assertEquals(true, Gemini.isBusy(502))
        assertEquals(true, Gemini.isBusy(503))
        assertEquals(true, Gemini.isBusy(504))
        assertEquals(false, Gemini.isBusy(404))
        assertEquals(false, Gemini.isBusy(429))
        assertEquals(false, Gemini.isBusy(400))
    }

    @Test
    fun aBusyServerIsMarkedRetryableAndSaysSo() {
        val e = Gemini.errFor(503, "gemini-flash-latest")
        assertEquals(true, e.retryable)
        assertEquals(false, e.notFound)
        assertEquals(true, e.msg.contains("503"))
    }

    @Test
    fun aRetiredModelIsMarkedNotFoundSoTheNextNameIsTried() {
        val e = Gemini.errFor(404, "gemini-2.5-flash")
        assertEquals(true, e.notFound)
        assertEquals(false, e.retryable)
        assertEquals(true, e.msg.contains("gemini-2.5-flash"))
    }

    @Test
    fun aSpentQuotaIsMarkedSoTheNextKeyIsTried() {
        val e = Gemini.errFor(429, "gemini-flash-latest")
        assertEquals(true, e.quota)
        assertEquals(true, e.retryable)
        assertEquals(false, e.notFound)
        assertEquals(true, e.msg.contains("429"))
    }

    @Test
    fun aBadKeyIsNotRetriedAndNotBlamedOnTheModel() {
        for (code in intArrayOf(400, 401, 403)) {
            val e = Gemini.errFor(code, "gemini-flash-latest")
            assertEquals(false, e.retryable)
            assertEquals(false, e.notFound)
            assertEquals(false, e.quota)
            assertEquals(true, e.msg.contains("$code"))
        }
    }
}
