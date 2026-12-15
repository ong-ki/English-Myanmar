package com.mmeng.slangdictionary.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BurmeseTextTest {

    private fun shortestStem(word: String) = BurmeseText.endingsRemoved(BurmeseText.key(word)).last()

    @Test
    fun `key ignores spaces, invisible characters and punctuation`() {
        val expected = BurmeseText.key("ပျင်းတယ်")
        for (typed in listOf("ပျင်း တယ်", " ပျင်းတယ် ", "ပျင်း​တယ်", "ပျင်းတယ်။")) {
            assertEquals(expected, BurmeseText.key(typed))
        }
    }

    @Test
    fun `key accepts signs typed in a different order`() {
        assertEquals(BurmeseText.key("မိုက်"), BurmeseText.key("မုိက်"))
        assertEquals(BurmeseText.key("လန့်"), BurmeseText.key("လန့်"))
    }

    @Test
    fun `removes common endings`() {
        for (form in listOf("ပျင်းတယ်", "ပျင်းနေတယ်", "ပျင်းတာ", "ပျင်းပြီး", "ပျင်းမယ်", "ပျင်းနေပြီ", "ပျင်းပါတယ်")) {
            assertEquals(form, BurmeseText.key("ပျင်း"), shortestStem(form))
        }
    }

    @Test
    fun `never strips a word down to nothing`() {
        for (word in listOf("တယ်", "ပြီး", "နေ", "မနေ")) {
            assertTrue(word, shortestStem(word).isNotEmpty())
        }
        assertEquals(BurmeseText.key("ပြီး"), shortestStem("ပြီးတယ်"))
    }

    @Test
    fun `matches whole syllables only`() {
        val text = BurmeseText.key("မိုက်တယ်")
        assertTrue(BurmeseText.containsWholeSyllables(text, BurmeseText.key("မိုက်")))
        assertFalse(BurmeseText.containsWholeSyllables(text, "တ"))
    }
}
