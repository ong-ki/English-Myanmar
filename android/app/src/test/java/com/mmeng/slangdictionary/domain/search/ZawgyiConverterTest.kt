package com.mmeng.slangdictionary.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZawgyiConverterTest {

    private val converter = ZawgyiConverter()

    @Test
    fun `converts Zawgyi to Unicode`() {
        val expected = mapOf(
            "မိုက္တယ္" to "မိုက်တယ်",
            "ပ်င္းတယ္" to "ပျင်းတယ်",
            "ေကာင္းတယ္" to "ကောင်းတယ်",
            "စိတ္ညစ္တယ္" to "စိတ်ညစ်တယ်"
        )
        for ((zawgyi, unicode) in expected) {
            val best = converter.readingsOf(zawgyi).first()
            assertTrue("$zawgyi should be detected as Zawgyi", best.isConverted)
            assertEquals(unicode, best.text)
        }
    }

    @Test
    fun `leaves Unicode headwords as typed`() {
        // Very short words are ambiguous even to the detector; DictionarySearchTest covers those.
        for (entry in SeedDictionary.original) {
            val best = converter.readingsOf(entry.burmeseWord).first()
            assertFalse("${entry.burmeseWord} is already Unicode", best.isConverted)
            assertEquals(entry.burmeseWord, best.text)
        }
    }

    @Test
    fun `leaves English as typed`() {
        assertEquals(listOf(QueryReading("flex", false)), converter.readingsOf("flex"))
    }
}
