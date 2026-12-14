package com.mmeng.slangdictionary.domain.search

import com.google.myanmartools.TransliterateU2Z
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionarySearchTest {

    private val search = DictionarySearch(SeedDictionary.entries)

    private fun matches(query: String) = search.search(query).matches.map { it.burmeseWord }
    private fun similar(query: String) = search.search(query).similar.map { it.burmeseWord }

    @Test
    fun `blank query lists every entry`() {
        assertEquals(SeedDictionary.entries, search.search("  ").matches)
    }

    @Test
    fun `every headword finds itself first`() {
        for (entry in SeedDictionary.entries) assertEquals(entry.burmeseWord, matches(entry.burmeseWord).first())
    }

    @Test
    fun `every headword typed in Zawgyi finds itself first`() {
        val toZawgyi = TransliterateU2Z("Unicode to Zawgyi")
        for (entry in SeedDictionary.entries) {
            val zawgyi = toZawgyi.convert(entry.burmeseWord)
            assertEquals("Zawgyi $zawgyi", entry.burmeseWord, matches(zawgyi).firstOrNull())
        }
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
        val result = DictionarySearch(SeedDictionary.entries + finish).search("ပြီး")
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
}
