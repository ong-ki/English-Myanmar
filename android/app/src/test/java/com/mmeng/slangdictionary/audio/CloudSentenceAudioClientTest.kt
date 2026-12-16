package com.mmeng.slangdictionary.audio

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempDirectory

class CloudSentenceAudioClientTest {

    @Test
    fun `wrapPcm16MonoAsWav writes valid RIFF WAVE header and payload`() {
        val pcm = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val wav = CloudSentenceAudioClient.wrapPcm16MonoAsWav(pcm, sampleRate = 24_000)

        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + pcm.size, buf.getInt(4))
        assertEquals(1.toShort(), buf.getShort(20)) // PCM
        assertEquals(1.toShort(), buf.getShort(22)) // mono
        assertEquals(24_000, buf.getInt(24)) // sample rate
        assertEquals(16.toShort(), buf.getShort(34)) // bits per sample
        assertEquals(pcm.size, buf.getInt(40)) // data size
        assertTrue(pcm.contentEquals(wav.copyOfRange(44, wav.size)))
    }

    @Test
    fun `packageAudioBytes wraps PCM with parsed rate and preserves mp3 or wav`() {
        val raw = byteArrayOf(10, 20, 30, 40)

        val (pcmExt, pcmWav) = CloudSentenceAudioClient.packageAudioBytes(raw, "audio/L16;codec=pcm;rate=16000")
        assertEquals("wav", pcmExt)
        val buf = ByteBuffer.wrap(pcmWav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16_000, buf.getInt(24))

        val (mp3Ext, mp3Bytes) = CloudSentenceAudioClient.packageAudioBytes(raw, "audio/mpeg")
        assertEquals("mp3", mp3Ext)
        assertTrue(raw.contentEquals(mp3Bytes))

        val (wavExt, wavBytes) = CloudSentenceAudioClient.packageAudioBytes(raw, "audio/wav")
        assertEquals("wav", wavExt)
        assertTrue(raw.contentEquals(wavBytes))
    }

    @Test
    fun `returns cached sentence audio offline and returns null when API key is blank`() = runBlocking {
        val dir = createTempDirectory("cloud_tts_test").toFile()
        try {
            val client = CloudSentenceAudioClient(cacheDir = dir, apiKeyProvider = { "" })

            // Uncached with blank API key -> returns null without network error.
            assertNull(client.fetchOrGetCachedSentenceAudio("Break a leg tonight!"))

            // Pre-populate cache file and verify case/whitespace-insensitive offline hit.
            val key = CloudSentenceAudioClient.hashKey("Break a leg tonight!")
            val cachedFile = File(dir, "${CloudSentenceAudioClient.CACHE_FILE_PREFIX}${key}.wav").apply {
                writeBytes(CloudSentenceAudioClient.wrapPcm16MonoAsWav(byteArrayOf(1, 2, 3, 4)))
            }
            val cached = client.getCachedSentenceAudio("  break a   leg tonight! ")
            assertNotNull(cached)
            assertEquals(cachedFile.absolutePath, cached!!.file.absolutePath)
            assertTrue(cached.fromCache)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `sanitizeSpokenText and buildRequestJson send only the clean English sentence without prompt prefixes`() {
        assertEquals(
            "She runs a small bakery.",
            CloudSentenceAudioClient.sanitizeSpokenText("Read this English sentence clearly and naturally: She runs a small bakery.")
        )
        assertEquals(
            "That makes total sense.",
            CloudSentenceAudioClient.sanitizeSpokenText("Read this English neutral: That makes total sense.")
        )
        assertEquals(
            "The train leaves at 5:30 PM.",
            CloudSentenceAudioClient.sanitizeSpokenText("  The train leaves at 5:30 PM.  ")
        )

        val dir = createTempDirectory("cloud_tts_payload_test").toFile()
        try {
            val client = CloudSentenceAudioClient(cacheDir = dir, apiKeyProvider = { "test-key" })
            assertEquals("gemini-2.5-flash-preview-tts", client.candidateModels().first())
            val payloadJson = client.buildRequestJson("Read this English neutral: Break a leg tonight!")
            assertTrue(payloadJson.contains("\"text\":\"Break a leg tonight!\""))
            assertTrue(payloadJson.contains("\"responseModalities\":[\"AUDIO\"]"))
            assertTrue(payloadJson.contains("\"voiceName\":\"Charon\""))
            assertFalse(payloadJson.contains("Read this English"))
            assertFalse(payloadJson.contains("inlineData"))
            assertFalse(payloadJson.contains(":null"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
