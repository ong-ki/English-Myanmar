package com.mmeng.slangdictionary.domain.search

import com.google.myanmartools.TransliterateU2Z
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionarySearchTest {

    private val search = DictionarySearch(SeedDictionary.original)
    private val fullSearch = DictionarySearch(SeedDictionary.entries)

    private fun matches(query: String) = search.search(query).matches.map { it.burmeseWord }
    private fun similar(query: String) = search.search(query).similar.map { it.burmeseWord }

    @Test
    fun `blank query lists every entry`() {
        assertEquals(SeedDictionary.original, search.search("  ").matches)
    }

    @Test
    fun `every headword finds itself first`() {
        for (entry in SeedDictionary.entries) {
            val result = fullSearch.search(entry.burmeseWord)
            assertEquals(entry.burmeseWord, result.matches.first().burmeseWord)
            assertNull("${entry.burmeseWord} is already Unicode", result.convertedQuery)
        }
    }

    @Test
    fun `every headword typed in Zawgyi finds itself first`() {
        val toZawgyi = TransliterateU2Z("Unicode to Zawgyi")
        val lost = SeedDictionary.entries.filter { entry ->
            fullSearch.search(toZawgyi.convert(entry.burmeseWord)).matches.firstOrNull() != entry
        }
        assertEquals(emptyList<String>(), lost.map { "${it.burmeseWord} (${toZawgyi.convert(it.burmeseWord)})" })
    }

    @Test
    fun `reports the converted query only for Zawgyi`() {
        assertEquals("မိုက်တယ်", search.search("မိုက္တယ္").convertedQuery)
        assertNull(search.search("မိုက်တယ်").convertedQuery)
        assertNull(search.search("flex").convertedQuery)
    }

    @Test
    fun `inflected forms find the headword first`() {
        val forms = listOf(
            "ပျင်း", "ပျင်းနေတယ်", "ပျင်းတာ", "ပျင်းပြီး", "ပျင်းမယ်", "ပျင်း တယ်", "ပျင်းနေပြီ",
            "ပျင်းလိုက်တာ", "မပျင်းဘူး", "အရမ်းပျင်းတယ်", "ပ်င္းေနတယ္"
        )
        for (form in forms) assertEquals(form, "ပျင်းတယ်", matches(form).firstOrNull())
        assertEquals("မနာလိုဘူး", matches("မနာလိုတယ်").first())
        assertEquals("အရမ်းကောင်းတယ်", matches("ကောင်းတယ်").first())
    }

    @Test
    fun `keeps matching while an ending is being typed`() {
        val full = "ပျင်းနေတယ်"
        for (length in 1..full.length) {
            val typed = full.take(length)
            assertTrue(typed, "ပျင်းတယ်" in matches(typed))
        }
    }

    @Test
    fun `a shared ending does not make words related`() {
        for (word in listOf("ချစ်တယ်", "ဗိုက်ဆာတယ်", "စားတယ်", "တယ်", "နေ", "နေတယ်")) {
            assertEquals(word, emptyList<String>(), matches(word))
            assertEquals(word, emptyList<String>(), similar(word))
        }
    }

    @Test
    fun `a headword that is also an ending can still be found`() {
        val finish = SeedDictionary.entries.first().copy(id = 99, burmeseWord = "ပြီးတယ်")
        val result = DictionarySearch(SeedDictionary.original + finish).search("ပြီး")
        assertEquals(listOf(finish), result.matches)
    }

    @Test
    fun `suggests the right word for a misspelling`() {
        assertEquals(listOf("ပျင်းတယ်"), similar("ပြင်းတယ်"))
        assertEquals("ကြွားတယ်", similar("flexx").first())
        assertEquals(emptyList<String>(), similar("hello"))
    }

    @Test
    fun `storage field names and wildcards match nothing`() {
        for (query in listOf("burmeseNote", "slangHighlight", "register", "%", "_", "{", "\"")) {
            assertEquals(query, emptyList<String>(), matches(query))
        }
        assertTrue(matches("term").size < 3)
        assertTrue(matches("context").size < 3)
    }

    @Test
    fun `searches example sentences in both languages`() {
        assertTrue("ပျင်းတယ်" in matches("noodles"))
        assertTrue("ပျင်းတယ်" in matches("ခေါက်ဆွဲ"))
    }

    @Test
    fun `finds English, slang and romanization`() {
        assertEquals("ကြွားတယ်", matches("flex").first())
        assertEquals("ပျင်းတယ်", matches("Can’t be bothered").first())
        assertEquals("ပျင်းတယ်", matches("pyin deh").first())
        assertNotNull(matches("laid back").firstOrNull())
    }

    @Test
    fun `finds everyday English words first`() {
        val expected = mapOf(
            "flexible" to "ပြောင်းလွယ်ပြင်လွယ်ရှိတယ်", "water" to "ရေ", "hungry" to "ဗိုက်ဆာတယ်",
            "chicken" to "ကြက်သား", "husband" to "ယောက်ျား", "salary" to "လစာ", "Excuse me" to "ခွင့်ပြုပါ"
        )
        for ((query, word) in expected) {
            assertEquals(query, word, fullSearch.search(query).matches.first().burmeseWord)
        }
    }

    @Test
    fun `explains a match inside a longer text`() {
        val result = search.search("noodles")
        val id = result.matches.first { it.burmeseWord == "ပျင်းတယ်" }.id
        val source = result.sources.getValue(id)
        val snippet = source.snippet()
        assertEquals("example", source.field)
        assertEquals("noodles", snippet.text.substring(snippet.highlight!!))
    }

    @Test
    fun `searches and explains the usage note`() {
        val result = search.search("clinical")
        assertEquals("usage", result.sources.getValue(result.matches.single().id).field)
    }

    @Test
    fun `explains nothing when the card already shows the match`() {
        for (query in listOf("ပျင်းတယ်", "bored", "potato mode")) {
            val result = search.search(query)
            assertNull(query, result.sources[result.matches.first().id])
        }
    }

    @Test
    fun `every explanation highlights what was searched for`() {
        for (query in listOf("can't", "ခေါက်ဆွဲ", "good", "အိမ်", "i'm so", "မိုး", "pyin")) {
            val result = fullSearch.search(query)
            for ((id, source) in result.sources) {
                val snippet = source.snippet()
                val marked = snippet.text.substring(requireNotNull(snippet.highlight) { "$query in $id: ${snippet.text}" })
                if (BurmeseText.containsBurmese(query)) {
                    assertEquals(BurmeseText.key(query), BurmeseText.key(marked))
                } else {
                    assertTrue("$query: $marked", latinKey(marked).startsWith(latinKey(query)))
                }
            }
        }
    }

    /** Each query has to open with an entry for this English word. */
    private fun assertFinds(vararg cases: Pair<String, String>) {
        val wrong = cases.mapNotNull { (query, english) ->
            val result = fullSearch.search(query)
            val top = result.matches.firstOrNull()?.englishWord.orEmpty()
            if (result.level >= MatchLevel.FOUND && top.contains(english, ignoreCase = true)) null else "$query -> $top (${result.level})"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `finds other forms of an English word`() = assertFinds(
        "eating" to "Eat", "went" to "Go", "drank" to "Drink", "children" to "Child", "forgot" to "Forget",
        "cheaper" to "Cheap", "happiest" to "Happy", "studied" to "Study", "buses" to "Bus"
    )

    @Test
    fun `finds words of the same meaning`() = assertFinds(
        "huge" to "Big", "fridge" to "Refrigerator", "purchase" to "Buy", "supper" to "Dinner", "wealthy" to "Rich"
    )

    @Test
    fun `ignores small words around the one that matters`() = assertFinds(
        "to eat" to "Eat", "the car" to "Car", "very hot" to "Hot", "I am hungry" to "Hungry", "im tired" to "Tired"
    )

    @Test
    fun `finds Burmese words with everyday endings`() = assertFinds(
        "စားချင်တယ်" to "Eat", "စားမလား" to "Eat", "သွားရမယ်" to "Go", "သွားမယ်" to "Go", "သွားတွေ" to "Tooth", "ကလေးတွေ" to "Child", "အိမ်မှာ" to "House"
    )

    @Test
    fun `finds romanized Burmese however the ending is spelled`() = assertFinds(
        "sar tal" to "Eat", "sar deh" to "Eat", "chit tal" to "Love", "mingalaba" to "Hello"
    )

    @Test
    fun `an English word is not mistaken for a pronunciation`() {
        for (query in listOf("let", "can't", "in")) {
            val result = fullSearch.search(query)
            val topField = result.sources[result.matches.first().id]?.field
            assertTrue("$query: $topField", topField != "pronunciation" || result.level < MatchLevel.FOUND)
        }
    }

    @Test
    fun `joined Burmese words list each known part`() {
        val result = fullSearch.search("ဖုန်းပြောတယ်")
        assertEquals(MatchLevel.RELATED, result.level)
        assertEquals(setOf("ဖုန်း", "ပြောတယ်"), result.matches.take(2).map { it.burmeseWord }.toSet())
    }

    @Test
    fun `reports how well a word was found`() {
        assertEquals(MatchLevel.EXACT, fullSearch.search("eat").level)
        assertEquals(MatchLevel.FOUND, fullSearch.search("brother").level)
        assertEquals(MatchLevel.RELATED, fullSearch.search("expensiv").level)
        assertEquals(MatchLevel.NONE, fullSearch.search("xylophone").level)
    }

    @Test
    fun `a misspelled word suggests the right one`() {
        val result = fullSearch.search("tommorow")
        assertTrue(result.level < MatchLevel.FOUND)
        assertEquals("Tomorrow", result.similar.first().englishWord)
    }
}
