package com.bangla.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * These tests exist because the voice language handling was shipped without them and
 * came back wrong: Bengali speech produced English, English produced Bengali. Every
 * case below is a bug that actually reached the phone.
 */
class VoiceTest {

    /* -------------------------------------------------- which language to request */

    @Test
    fun pageModeUsesThePageTheUserIsLookingAt() {
        assertEquals("bn-BD", Voice.requestLang(Voice.MODE_PAGE, "bn-BD", "", true, true))
        assertEquals("en-US", Voice.requestLang(Voice.MODE_PAGE, "en-US", "", true, true))
        assertEquals("ko-KR", Voice.requestLang(Voice.MODE_PAGE, "ko-KR", "", true, true))
    }

    @Test
    fun pageModeNeverAsksForDetection() {
        assertFalse(Voice.useDetection(Voice.MODE_PAGE, true, true))
    }

    @Test
    fun autoModeLetsThePhoneDecideWhenItCan() {
        assertTrue(Voice.useDetection(Voice.MODE_AUTO, true, true))
        assertEquals("", Voice.requestLang(Voice.MODE_AUTO, "bn-BD", "", true, true))
    }

    @Test
    fun autoModeOnAnOldPhoneFallsBackToThePageNotThePhoneLocale() {
        // The shipped bug: on Android 13 the fallback was the phone's own locale, so a
        // Bengali speaker using an English phone got English text.
        assertFalse(Voice.useDetection(Voice.MODE_AUTO, false, true))
        assertEquals("bn-BD", Voice.requestLang(Voice.MODE_AUTO, "bn-BD", "", false, true))
        assertEquals("en-US", Voice.requestLang(Voice.MODE_AUTO, "en-US", "", false, true))
    }

    @Test
    fun autoModeStopsTryingOnceThePhoneRefuses() {
        assertFalse(Voice.useDetection(Voice.MODE_AUTO, true, false))
        assertEquals("en-US", Voice.requestLang(Voice.MODE_AUTO, "en-US", "", true, false))
    }

    @Test
    fun fixedModeWinsOverEverything() {
        assertEquals("hi-IN", Voice.requestLang(Voice.MODE_FIXED, "bn-BD", "hi-IN", true, true))
        assertFalse(Voice.useDetection(Voice.MODE_FIXED, true, true))
    }

    @Test
    fun fixedModeWithNothingChosenFallsBackToThePage() {
        assertEquals("bn-BD", Voice.requestLang(Voice.MODE_FIXED, "bn-BD", "", true, true))
    }

    /* ------------------------------------------------------------- the AI dictation path */

    @Test
    fun aiModeIsUsedOnlyWhenAKeyIsPresent() {
        // Without a key there is nothing to call, so the phone's own recogniser runs
        // instead of the microphone silently doing nothing.
        assertTrue(Voice.usesAi(Voice.MODE_AI, true))
        assertFalse(Voice.usesAi(Voice.MODE_AI, false))
    }

    @Test
    fun onlyAiModeTakesTheMicrophoneOver() {
        assertFalse(Voice.usesAi(Voice.MODE_PAGE, true))
        assertFalse(Voice.usesAi(Voice.MODE_AUTO, true))
        assertFalse(Voice.usesAi(Voice.MODE_FIXED, true))
    }

    @Test
    fun aiModeStillHasASensibleLanguageForTheFallbackRecogniser() {
        // If the request fails we drop back to the OS recogniser, so it must have a
        // language — the keyboard page is always a valid answer.
        assertEquals("en-US", Voice.requestLang(Voice.MODE_AI, "en-US", "", false, true))
    }

    @Test
    fun aFailedAiRequestNeverLocksTheKeyboardIntoAnAppChosenLanguage() {
        // The shipped fallback set voiceMode = FIXED and voiceLang = "bn-BD": a language the
        // app picked, never let go, so from then on English speech was pushed through the
        // phone's Bengali recogniser and came back in Bengali script — reported as "ইংরেজি
        // বললে ইংরেজি টাইপ হয় না".
        assertEquals(Voice.MODE_AUTO, Voice.fallbackMode(canDetect = true))
        assertEquals(Voice.MODE_PAGE, Voice.fallbackMode(canDetect = false))
        // Never the mode that pins one language.
        assertTrue(Voice.fallbackMode(true) != Voice.MODE_FIXED)
        assertTrue(Voice.fallbackMode(false) != Voice.MODE_FIXED)
    }

    @Test
    fun aKeyMakesAiDictationTheDefault() {
        // The phone's own recogniser kept settling on English, so once a key exists there
        // is no reason to prefer it.
        assertEquals(Voice.MODE_AI, Voice.defaultMode(hasKey = true, canDetect = true))
        assertEquals(Voice.MODE_AI, Voice.defaultMode(hasKey = true, canDetect = false))
    }

    @Test
    fun withoutAKeyTheBestThePhoneCanDoIsChosen() {
        assertEquals(Voice.MODE_AUTO, Voice.defaultMode(hasKey = false, canDetect = true))
        assertEquals(Voice.MODE_PAGE, Voice.defaultMode(hasKey = false, canDetect = false))
    }

    /* ------------------------------------------------------- the detected-language flag */

    @Test
    fun flagsFollowTheDominantScript() {
        assertEquals("🇧🇩", Voice.scriptTag("আমি ভালো আছি"))
        assertEquals("🇬🇧", Voice.scriptTag("I am fine"))
        assertEquals("🇰🇷", Voice.scriptTag("안녕하세요"))
        assertEquals("🇮🇳", Voice.scriptTag("मैं ठीक हूँ"))
        assertEquals("🇸🇦", Voice.scriptTag("أنا بخير"))
    }

    @Test
    fun oneStrayWordDoesNotFlipTheFlag() {
        // The shipped bug: the flag was decided by the FIRST character, so a sentence
        // opening with a Latin word was labelled English.
        assertEquals("🇧🇩", Voice.scriptTag("OK আমি ভালো আছি"))
        assertEquals("🇬🇧", Voice.scriptTag("I am fine আমি"))
    }

    @Test
    fun digitsAndPunctuationCarryNoFlag() {
        assertEquals("", Voice.scriptTag("123 !!"))
        assertEquals("", Voice.scriptTag(""))
    }

    /* --------------------------------------------------------- the recording rule */

    @Test
    fun aTranscriptWithNoLettersOrDigitsIsNeverWorthTyping() {
        // Committing an empty answer types nothing and looks exactly like the keyboard
        // ignoring the user — the reported bug.
        assertFalse(Voice.hasSpeech(""))
        assertFalse(Voice.hasSpeech("   "))
        assertFalse(Voice.hasSpeech("!!!"))
        assertTrue(Voice.hasSpeech("আমি ভালো আছি"))
        assertTrue(Voice.hasSpeech("OK"))
        assertTrue(Voice.hasSpeech("১২৩"))
        assertTrue(Voice.hasSpeech("안녕하세요"))
    }

    @Test
    fun speechThenSilenceEndsTheUtteranceWellBeforeTheCap() {
        // This rule used to live inside the recording loop, so it could not be tested —
        // and when it failed to fire, the clip ran to the 30-second cap, the request
        // timed out, and the words were thrown away.
        val r = Voice.SpeechRun()
        var over = false
        repeat(10) { over = r.feed(1500.0) }        // ~1 s of speech
        assertFalse(over)
        assertTrue(r.heard)
        repeat(13) { over = r.feed(10.0) }          // ~1.3 s of quiet
        assertTrue(over)
    }

    @Test
    fun aSilentMicrophoneIsGivenUpOnInsteadOfRecordingForever() {
        val r = Voice.SpeechRun()
        var over = false
        repeat(35) { over = r.feed(10.0) }          // noise, never speech
        assertFalse(over)
        repeat(10) { over = r.feed(10.0) }          // ~4.5 s of nothing at all
        assertTrue(over)
        assertFalse(r.heard)
    }

    @Test
    fun oneBlipIsNotEnoughToCountAsSpeech() {
        // A door closing must not be sent to the model as an utterance.
        val r = Voice.SpeechRun()
        r.feed(2000.0)
        var over = false
        repeat(41) { over = r.feed(10.0) }
        assertTrue(over)
        assertFalse(r.heard)
    }

    @Test
    fun theHardCapAlwaysFreesTheMicrophone() {
        val r = Voice.SpeechRun()
        repeat(AI_MAX_SLICES) { r.feed(900.0) }
        assertTrue(r.full())
    }
}
