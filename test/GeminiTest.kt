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
}
