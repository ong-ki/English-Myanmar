package com.mmeng.slangdictionary.domain.search

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.search.RecentSearchRecorder.Record
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentSearchRecorderTest {
    private val recorder = RecentSearchRecorder()

    private fun entry(english: String, burmese: String = "ဓာတ်ပုံ") = DictionaryEntry(
        id = 1, burmeseWord = burmese, romanization = "", englishWord = english, partOfSpeech = "Noun",
        meaning = "", usageNote = "", localSlang = emptyList(), exampleSentences = emptyList(),
        audioUrl = null
    )

    @Test
    fun `longer text replaces the unfinished word`() {
        assertEquals(Record("pho"), recorder.onPause("pho", emptyList()))
        assertEquals(Record("photo", replaced = "pho"), recorder.onPause("photo", listOf("pho")))
    }

    @Test
    fun `a search made earlier on purpose survives`() {
        recorder.onPause("go", listOf("go"))
        assertEquals(Record("gone"), recorder.onPause("gone", listOf("go")))
        recorder.reset()
        recorder.onSubmit("run")
        assertEquals(Record("running"), recorder.onPause("running", listOf("run")))
    }

    @Test
    fun `erasing and single letters are not searches`() {
        recorder.onPause("photo", emptyList())
        assertNull(recorder.onPause("pho", listOf("photo")))
        recorder.reset()
        assertNull(recorder.onPause("p", emptyList()))
        assertNull(recorder.onPause("  ", emptyList()))
    }

    @Test
    fun `a different word is a separate search`() {
        recorder.onPause("photo", emptyList())
        assertEquals(Record("money"), recorder.onPause("money", listOf("photo")))
    }

    @Test
    fun `opening a word completes a half typed query`() {
        recorder.onPause("pho", emptyList())
        assertEquals(Record("Photo", replaced = "pho"), recorder.onOpen("pho", entry("Photo")))
        assertNull("the late pause adds nothing", recorder.onPause("pho", listOf("Photo")))
    }

    @Test
    fun `opening a word keeps a finished query`() {
        assertEquals(Record("photo"), recorder.onOpen("photo", entry("Photo")))
        assertEquals(Record("go"), recorder.onOpen("go", entry("Go out")))
        assertEquals(Record("camera"), recorder.onOpen("camera", entry("Photo")))
        assertNull(recorder.onOpen("", entry("Photo")))
    }
}
