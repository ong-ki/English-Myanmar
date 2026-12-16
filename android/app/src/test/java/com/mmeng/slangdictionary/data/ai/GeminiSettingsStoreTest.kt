package com.mmeng.slangdictionary.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiSettingsStoreTest {

    @Test
    fun `sanitizeKey trims spaces and line breaks`() {
        assertEquals(
            "AIzaSyTestKey123456789",
            SharedPrefsGeminiSettingsStore.sanitizeKey("  AIzaSyTestKey123456789\r\n ")
        )
    }

    @Test
    fun `maskKey hides middle characters and handles short or empty keys`() {
        assertEquals("", SharedPrefsGeminiSettingsStore.maskKey("   "))
        assertEquals("••••56", SharedPrefsGeminiSettingsStore.maskKey("123456"))
        assertEquals("AIza••••••6789", SharedPrefsGeminiSettingsStore.maskKey("AIzaSyTestKey123456789"))
    }

    @Test
    fun `validateKeyFormat rejects blank, whitespace, or too short keys`() {
        assertNotNull(SharedPrefsGeminiSettingsStore.validateKeyFormat(""))
        assertNotNull(SharedPrefsGeminiSettingsStore.validateKeyFormat("AIza key with spaces"))
        assertNotNull(SharedPrefsGeminiSettingsStore.validateKeyFormat("shortkey"))
        assertNull(SharedPrefsGeminiSettingsStore.validateKeyFormat("AIzaSyValidLengthKey12345"))
    }

    @Test
    fun `GeminiModel fromId supports all free-tier Flash models and falls back to default`() {
        assertEquals(GeminiModel.FLASH_3_8, GeminiModel.fromId("gemini-3.8-flash"))
        assertEquals(GeminiModel.FLASH_3_6, GeminiModel.fromId("gemini-3.6-flash"))
        assertEquals(GeminiModel.FLASH_3_5_LITE, GeminiModel.fromId("gemini-3.5-flash-lite"))
        assertEquals(GeminiModel.FLASH_3_1_LITE, GeminiModel.fromId("gemini-3.1-flash-lite"))
        assertEquals(GeminiModel.DEFAULT, GeminiModel.fromId("unknown-model"))
        assertEquals(GeminiModel.DEFAULT, GeminiModel.fromId(null))
    }
}
