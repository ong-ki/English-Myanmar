package com.mmeng.slangdictionary.domain.search

import org.junit.Assert.assertEquals
import org.junit.Test

/** The lines of tools/import_ornagai.py, which need no word list to check. */
class ExtendedWordsFormatTest {

    private val withPronunciation = "record\tNoun\tမှတ်တမ်း\tမှတ်တမ်း\trecords\t\tKeep a record.~မှတ်တမ်းထားပါ။\tˈrɛkərd"
    private val older = "rizz\tNoun\tဆွဲဆောင်နိုင်စွမ်း\tဆွဲဆောင်နိုင်စွမ်း\t\t\t"

    private val words = ExtendedWords.parse(sequenceOf(withPronunciation, older))

    @Test
    fun `reads the pronunciation in the 8th column`() {
        val record = words.find(ExtendedWords.FIRST_ID)!!
        assertEquals("ˈrɛkərd", record.pronunciation)
        assertEquals(listOf("Keep a record."), record.exampleSentences.map { it.english })
    }

    @Test
    fun `reads a line without it as before`() {
        assertEquals("", words.find(ExtendedWords.FIRST_ID + 1)!!.pronunciation)
    }

    @Test
    fun `lends the pronunciation to the same word elsewhere`() {
        assertEquals("ˈrɛkərd", words.pronunciationOf("Records"))
        assertEquals("", words.pronunciationOf("rizz"))
        assertEquals("", words.pronunciationOf("yeet"))
    }
}
