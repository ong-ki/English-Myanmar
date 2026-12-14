package com.mmeng.slangdictionary.audio

import com.mmeng.slangdictionary.domain.search.SeedDictionary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** If these fail after editing the dictionary, run tools/generate_audio.py. */
class BundledAudioTest {

    private val clips: List<Pair<String, String?>> = SeedDictionary.entries.flatMap { entry ->
        listOf(entry.englishWord to entry.audioAsset) +
            entry.localSlang.map { it.exampleEnglish to it.audioAsset } +
            entry.exampleSentences.map { it.english to it.audioAsset }
    }

    @Test
    fun `every word, slang example and sentence has a bundled recording`() {
        val missing = clips.filter { (_, asset) ->
            asset == null || File("src/main/assets/$asset").length() == 0L
        }
        assertTrue("No recording for: ${missing.map { it.first }}", missing.isEmpty())
    }

    @Test
    fun `every slang term has a full example sentence`() {
        val missing = SeedDictionary.entries.flatMap { it.localSlang }
            .filter { it.exampleEnglish.isBlank() || it.exampleBurmese.isBlank() }
        assertTrue("No example for: ${missing.map { it.term }}", missing.isEmpty())
    }

    @Test
    fun `no unused recordings are shipped`() {
        val shipped = File("src/main/assets/audio").list().orEmpty().map { "audio/$it" }.toSet()
        assertEquals(clips.mapNotNull { it.second }.toSet(), shipped)
    }
}
