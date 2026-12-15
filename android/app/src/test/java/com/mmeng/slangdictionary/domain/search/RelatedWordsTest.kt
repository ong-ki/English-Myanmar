package com.mmeng.slangdictionary.domain.search

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class RelatedWordsTest {

    private fun entry(id: Int, english: String, pos: String = "Verb", meaning: String = "• $english") = DictionaryEntry(
        id = id, burmeseWord = "b$id", englishWord = english, partOfSpeech = pos, meaning = meaning,
        usageNote = "", localSlang = emptyList(), exampleSentences = emptyList()
    )

    private val words = listOf(
        entry(1, "eat"),
        entry(2, "ate"),
        entry(3, "eaten", meaning = "Past participle\n• b3"),
        entry(4, "eating", pos = "Noun"),
        entry(5, "eats"),
        entry(6, "will eat", pos = "Expression"),
        entry(7, "eat out", pos = "Expression"),
        entry(8, "be"),
        entry(9, "was"),
        entry(10, "is"),
        entry(11, "bake"),
        entry(12, "baked"),
        entry(13, "child", pos = "Noun"),
        entry(14, "children", pos = "Noun"),
        entry(15, "car", pos = "Noun"),
        entry(16, "cars", pos = "Noun"),
        entry(17, "east", pos = "Noun"),
        entry(18, "give up", pos = "Expression"),
        entry(19, "give"),
        entry(20, "Bake / Roast"),
        entry(21, "Hang out / Chill")
    )
    private val search = DictionarySearch(words)

    private fun groupsOf(english: String): Map<RelatedTime, List<String>> =
        RelatedWords.groups(words.first { it.englishWord == english }, search)
            .associate { group -> group.time to group.entries.map { it.englishWord } }

    @Test
    fun `sorts the forms of a verb by time`() {
        val groups = groupsOf("eat")
        assertEquals(listOf("eats"), groups[RelatedTime.PRESENT])
        assertEquals(setOf("ate", "eaten"), groups[RelatedTime.PAST]?.toSet())
        assertEquals(listOf("will eat"), groups[RelatedTime.FUTURE])
        assertEquals(setOf("eating", "eat out"), groups[RelatedTime.OTHER]?.toSet())
    }

    @Test
    fun `groups come in a fixed order and never list the word itself`() {
        val groups = RelatedWords.groups(words[0], search)
        assertEquals(listOf(RelatedTime.PRESENT, RelatedTime.PAST, RelatedTime.FUTURE, RelatedTime.OTHER), groups.map { it.time })
        assertTrue(groups.none { group -> group.entries.any { it.id == 1 } })
    }

    @Test
    fun `an irregular form finds its base as the present`() {
        val groups = groupsOf("ate")
        assertEquals(setOf("eat", "eats"), groups[RelatedTime.PRESENT]?.toSet())
        assertEquals(listOf("eaten"), groups[RelatedTime.PAST])
    }

    @Test
    fun `a regular form finds a base that is a real headword`() {
        assertEquals(mapOf(RelatedTime.PRESENT to listOf("bake", "Bake / Roast")), groupsOf("baked"))
    }

    @Test
    fun `was is past even though it ends in s`() {
        val groups = groupsOf("be")
        assertEquals(listOf("was"), groups[RelatedTime.PAST])
        assertEquals(listOf("is"), groups[RelatedTime.PRESENT])
    }

    @Test
    fun `plurals are other forms, not tenses`() {
        assertEquals(mapOf(RelatedTime.OTHER to listOf("children")), groupsOf("child"))
        assertEquals(mapOf(RelatedTime.OTHER to listOf("cars")), groupsOf("car"))
        // A noun has no present tense: "child" on the page of "children" is just another form.
        assertEquals(mapOf(RelatedTime.OTHER to listOf("child")), groupsOf("children"))
    }

    @Test
    fun `words that only look alike are not related`() {
        assertTrue(groupsOf("eat").values.flatten().none { it == "east" })
    }

    @Test
    fun `a headword with alternatives uses its first single word`() {
        // A third of the dictionary is written like this: "Be / Happen", "Bored / Lazy".
        assertEquals(mapOf(RelatedTime.PAST to listOf("baked")), groupsOf("Bake / Roast"))
        assertEquals(emptyMap<RelatedTime, List<String>>(), groupsOf("Hang out / Chill").filterKeys { it != RelatedTime.PRESENT })
    }

    @Test
    fun `an entry with alternatives is filed by the alternative that matches`() {
        assertEquals(listOf("Bake / Roast"), groupsOf("baked")[RelatedTime.PRESENT]?.filter { '/' in it })
    }

    @Test
    fun `a phrase has no related forms`() {
        assertEquals(emptyMap<RelatedTime, List<String>>(), groupsOf("give up"))
    }

    private fun realGroupsOf(english: String): Map<RelatedTime, List<String>> {
        val file = File("src/main/assets/extended_words.tsv")
        assumeTrue("The word list is not in git", file.exists())
        val extended = realExtended
        val entry = realDictionary.search(english, extended).matches.first { it.englishWord.equals(english, ignoreCase = true) }
        return RelatedWords.groups(entry, realDictionary, extended)
            .associate { group -> group.time to group.entries.map { it.englishWord.lowercase() } }
    }

    @Test
    fun `finds past forms in the real word list`() {
        val past = realGroupsOf("go")[RelatedTime.PAST].orEmpty()
        assertTrue("past of go was $past", "went" in past)
    }

    @Test
    fun `single word forms are not crowded out by idioms in the real word list`() {
        // "eat" has many idioms ("eat humble pie"), which once filled the groups before "eats" was looked for.
        val groups = realGroupsOf("eat")
        assertTrue("present of eat was ${groups[RelatedTime.PRESENT]}", "eats" in groups[RelatedTime.PRESENT].orEmpty())
        assertTrue("other forms of eat were ${groups[RelatedTime.OTHER]}", "eating" in groups[RelatedTime.OTHER].orEmpty())
        assertTrue("past of eat was ${groups[RelatedTime.PAST]}", "ate" in groups[RelatedTime.PAST].orEmpty())
    }

    private companion object {
        val realExtended by lazy {
            File("src/main/assets/extended_words.tsv").useLines { ExtendedWords.parse(it) }.also { it.prepare() }
        }
        val realDictionary by lazy { DictionarySearch(SeedDictionary.entries) }
    }
}
