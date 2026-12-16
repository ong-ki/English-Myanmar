package com.mmeng.slangdictionary.data.local

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.model.ExampleSentence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordOverrideStoreTest {

    private val baseEntry = DictionaryEntry(
        id = 101,
        burmeseWord = "ပြေးသည်",
        englishWord = "run",
        partOfSpeech = "Verb",
        meaning = "Old meaning",
        usageNote = "Old note",
        localSlang = emptyList(),
        exampleSentences = listOf(
            ExampleSentence("She runs every day.", "Old Burmese", audioAsset = "audio/s1.mp3"),
            ExampleSentence("He run fast yesterday.", "Old Burmese 2", audioAsset = "audio/s2.mp3")
        ),
        pronunciation = "rʌn"
    )

    @Test
    fun `applyOverride updates bilingual text, preserves unchanged audioAsset, and clears changed audioAsset`() {
        val override = WordOverride(
            entryId = 101,
            englishWord = "run",
            burmeseWord = "ပြေးသည် / လည်ပတ်သည်",
            meaning = "To move fast on foot or operate a business.",
            usageNote = "Common in everyday speech.",
            exampleSentences = listOf(
                ExampleSentence("She runs every day.", "သူမ နေ့တိုင်း ပြေးတယ်။"),
                ExampleSentence("He ran fast yesterday.", "မနေ့က သူ မြန်မြန်ပြေးခဲ့တယ်။")
            )
        )

        val updated = baseEntry.applyOverride(override)

        assertEquals(101, updated.id)
        assertEquals("run", updated.englishWord)
        assertEquals("rʌn", updated.pronunciation)
        assertEquals("ပြေးသည် / လည်ပတ်သည်", updated.burmeseWord)
        assertEquals("To move fast on foot or operate a business.", updated.meaning)
        assertEquals("Common in everyday speech.", updated.usageNote)
        // Sentence 0 unchanged -> preserves bundled audioAsset.
        assertEquals("audio/s1.mp3", updated.exampleSentences[0].audioAsset)
        // Sentence 1 grammar fixed -> clears stale audioAsset so new English is spoken.
        assertNull(updated.exampleSentences[1].audioAsset)
        assertEquals("He ran fast yesterday.", updated.exampleSentences[1].english)
    }

    @Test
    fun `InMemoryWordOverrideStore saves and removes overrides cleanly`() {
        val store = InMemoryWordOverrideStore()
        val override = WordOverride(entryId = 101, pronunciation = "/ˈrʌn/", burmeseWord = "အသစ်")

        store.save(override)
        assertEquals(override, store.overrides.value[101])
        assertEquals("ˈrʌn", baseEntry.applyOverride(override).pronunciation)

        store.remove(101)
        assertNull(store.overrides.value[101])
    }
}
