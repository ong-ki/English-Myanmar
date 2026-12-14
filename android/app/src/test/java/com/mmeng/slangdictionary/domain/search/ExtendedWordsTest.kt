package com.mmeng.slangdictionary.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class ExtendedWordsTest {

    private companion object {
        val file = File("src/main/assets/extended_words.tsv")
        val words by lazy { file.useLines { ExtendedWords.parse(it) } }
        val dictionary = DictionarySearch(SeedDictionary.entries)
    }

    @Before
    fun needsTheWordList() = assumeTrue("The word list is not in git", file.exists())

    private fun search(query: String) = dictionary.search(query, words)
    private fun english(query: String) = search(query).matches.map { it.englishWord }

    @Test
    fun `finds uncommon words exactly`() {
        for (word in listOf("geology", "abandon", "monopolize", "cardigan", "referendum", "incidentally")) {
            val result = search(word)
            assertEquals(word, result.matches.first().englishWord)
            assertEquals(MatchLevel.EXACT, result.level)
        }
    }

    @Test
    fun `finds other spellings and forms`() {
        assertEquals("monopolize", english("monopolise").first())
        assertTrue("abandon" in english("abandoning").take(3))
        assertTrue("aeroplane" in english("airplane"))
    }

    @Test
    fun `the main dictionary still comes first`() {
        val lost = SeedDictionary.entries.filter { entry ->
            val first = entry.englishWord.replace(Regex("\\(.*?\\)"), "").split("/").first().trim()
            search(first).matches.first().id >= ExtendedWords.FIRST_ID
        }
        assertEquals(emptyList<String>(), lost.map { it.englishWord })
        val lostBurmese = SeedDictionary.entries.filter { search(it.burmeseWord).matches.first().burmeseWord != it.burmeseWord }
        assertEquals(emptyList<String>(), lostBurmese.map { it.burmeseWord })
    }

    @Test
    fun `finds words by their Burmese meaning, also in spoken form`() {
        assertTrue("geology" in english("ဘူမဗေဒ"))
        assertTrue("abandon" in english("စွန့်ပစ်တယ်"))
    }

    @Test
    fun `words have slang and sentences of their own`() {
        fun full(word: String) = words.find(search(word).matches.first { it.id >= ExtendedWords.FIRST_ID }.id)!!
        assertEquals(2, full("geology").exampleSentences.size)
        val grand = full("grand").localSlang.first()
        assertEquals("He paid two grand for that bike.", grand.exampleEnglish)
        assertTrue(File("src/main/assets/${grand.audioAsset}").exists())
        assertTrue(full("heart").localSlang.any { it.term == "by heart" })
    }

    @Test
    fun `every entry can be opened`() {
        var id = ExtendedWords.FIRST_ID
        while (true) {
            val entry = words.find(id++) ?: break
            assertTrue(entry.englishWord, entry.meaning.isNotBlank() && entry.exampleSentences.none { it.english.isBlank() })
        }
        assertTrue(id > ExtendedWords.FIRST_ID + 26_000)
    }

    @Test
    fun `most words have a sentence in Burmese, with translated sentences first`() {
        val entries = generateSequence(ExtendedWords.FIRST_ID) { it + 1 }.map(words::find).takeWhile { it != null }
        val examples = entries.map { it!!.exampleSentences }.filter { it.isNotEmpty() }.toList()
        assertTrue(examples.count { it.first().burmese.isNotBlank() } > examples.size / 2)
        assertTrue(examples.none { it.first().burmese.isBlank() && it.last().burmese.isNotBlank() })
        // Text the translation model made up instead of translating.
        assertTrue(examples.flatten().none { "အောက်ခြေမှတ်ချက်" in it.burmese })
    }

    @Test
    fun `suggests the right spelling`() {
        assertTrue("receive" in search("recieve").similar.map { it.englishWord } + english("recieve"))
        assertTrue("accommodation" in search("acommodation").similar.map { it.englishWord })
    }

    @Test
    fun `still reports words that nobody has`() {
        val result = search("blorptastic")
        assertTrue(result.level < MatchLevel.FOUND)
    }

    @Test
    fun `ids lead back to their words and a blank query lists only the main dictionary`() {
        val entry = search("geology").matches.first()
        assertEquals(entry.englishWord, words.find(entry.id)?.englishWord)
        assertNull(words.find(1))
        assertFalse(search("").matches.any { it.id >= ExtendedWords.FIRST_ID })
    }

    @Test
    fun `is fast enough to search on every keystroke`() {
        words.prepare()
        val queries = listOf("a", "re", "run", "geolog", "recieve", "စား", "စွန့်ပစ်တယ်", "i want to buy water")
        queries.forEach(::search)
        for (query in queries) {
            val start = System.nanoTime()
            search(query)
            val ms = (System.nanoTime() - start) / 1_000_000
            println("SPEED $query ${ms}ms")
            assertTrue("$query took $ms ms", ms < 500)
        }
    }
}
