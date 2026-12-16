package com.mmeng.slangdictionary.data.local

import com.mmeng.slangdictionary.data.ai.GeminiExampleSentence
import com.mmeng.slangdictionary.data.ai.GeminiGrammarIssue
import com.mmeng.slangdictionary.data.ai.GeminiTenseForm
import com.mmeng.slangdictionary.data.ai.SearchAssistantAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedOfflineEntriesTest {

    @Test
    fun `converts single-word Gemini search result into deterministic negative-ID offline entry`() {
        val answer = SearchAssistantAnswer(
            query = "romanization",
            partOfSpeech = "Noun",
            pronunciation = "ˌroʊmənəˈzeɪʃən",
            summaryEnglish = "Writing a non-Latin language in the Latin alphabet.",
            summaryBurmese = "လက်တင်အက္ခရာဖြင့် အသံထွက်ပြောင်းရေးသားခြင်း။",
            tenseBreakdown = listOf(
                GeminiTenseForm(
                    label = "Present",
                    form = "romanizes",
                    exampleEnglish = "This app uses simple romanization.",
                    exampleBurmese = "ဒီအက်ပ်က ရိုးရှင်းတဲ့ အသံထွက်ရေးနည်းကို သုံးတယ်။"
                )
            )
        )

        val entry = SavedOfflineEntries.toDictionaryEntry(answer, "romanization")
        assertNotNull(entry)
        entry!!

        assertTrue(entry.id <= -100_000)
        assertEquals(entry.id, SavedOfflineEntries.stableIdFor("  ROMANIZATION  "))
        assertEquals("romanization", entry.englishWord)
        assertEquals("လက်တင်အက္ခရာဖြင့် အသံထွက်ပြောင်းရေးသားခြင်း။", entry.burmeseWord)
        assertEquals("Noun", entry.partOfSpeech)
        assertEquals("ˌroʊmənəˈzeɪʃən", entry.pronunciation)
        assertTrue(entry.isBookmarked)
        assertEquals(1, entry.exampleSentences.size)
        assertEquals("This app uses simple romanization.", entry.exampleSentences.first().english)
        assertTrue(SavedOfflineEntries.isAlreadySaved("Romanization", listOf(entry)))
        assertFalse(SavedOfflineEntries.isAlreadySaved("other word", listOf(entry)))
    }

    @Test
    fun `converts sentence Gemini search result using correctedSentence and deduplicated examples`() {
        val answer = SearchAssistantAnswer(
            query = "that was my fault boss",
            correctedSentence = "That was my fault, boss.",
            correctedBurmese = "အဲဒါ ကျွန်တော့်အမှားပါ ဆရာ။",
            grammarIssues = listOf(
                GeminiGrammarIssue(
                    issue = "Missing comma before 'boss'",
                    correction = "Add a comma before direct address."
                )
            ),
            naturalExpressions = listOf(
                GeminiExampleSentence(
                    english = "My bad, I'll fix it right away.",
                    burmese = "ကျွန်တော့်အမှားပါ၊ ချက်ချင်းပြန်ပြင်လိုက်ပါ့မယ်။"
                ),
                GeminiExampleSentence(
                    english = "  my bad, i'll fix it right away. ",
                    burmese = "duplicate"
                )
            )
        )

        val entry = SavedOfflineEntries.toDictionaryEntry(answer, "that was my fault boss")!!

        assertEquals("That was my fault, boss.", entry.englishWord)
        assertEquals("အဲဒါ ကျွန်တော့်အမှားပါ ဆရာ။", entry.burmeseWord)
        assertEquals("Expression", entry.partOfSpeech)
        assertTrue(entry.usageNote.contains("Missing comma"))
        assertEquals(1, entry.exampleSentences.size)
    }
}
