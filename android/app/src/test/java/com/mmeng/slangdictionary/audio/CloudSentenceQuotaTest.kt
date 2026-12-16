package com.mmeng.slangdictionary.audio

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64
import java.util.Collections
import kotlin.io.path.createTempDirectory

/** Cloud sentence audio under the Gemini free tier's per-day TTS quota, with no real network. */
class CloudSentenceQuotaTest {

    private val dir: File = createTempDirectory("cloud_tts_quota_test").toFile()
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var now = 1_000_000L

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun client(routes: (path: String) -> Pair<Int, String>): CloudSentenceAudioClient {
        val http = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val path = chain.request().url.encodedPath
                requests += path
                val (code, body) = routes(path)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("test")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        return CloudSentenceAudioClient(
            cacheDir = dir,
            apiKeyProvider = { "test-key" },
            httpClient = http,
            baseUrl = "https://example.invalid",
            clock = { now },
            sleep = { now += it }
        )
    }

    private fun audioBody(): String {
        val pcm = Base64.getEncoder().encodeToString(ByteArray(64) { it.toByte() })
        return """{"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"audio/L16;codec=pcm;rate=24000","data":"$pcm"}}]}}]}"""
    }

    private val dailyQuotaBody = """
        {"error":{"code":429,"message":"Quota exceeded ... limit: 10 ... Please retry in 20h28m47.3s.","status":"RESOURCE_EXHAUSTED",
         "details":[
          {"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier","quotaValue":"10"}]},
          {"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"73727s"}]}}
    """.trimIndent()

    private val modelList = """
        {"models":[
          {"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent"]},
          {"name":"models/gemini-2.5-flash-preview-tts","supportedGenerationMethods":["generateContent"]},
          {"name":"models/gemini-2.5-pro-preview-tts","supportedGenerationMethods":["generateContent"]},
          {"name":"models/gemini-3.8-flash-tts","supportedGenerationMethods":["generateContent"]}]}
    """.trimIndent()

    @Test
    fun `parses per-day free-tier quota and its retry delay`() {
        val parsed = CloudSentenceAudioClient.parseQuotaError(dailyQuotaBody)
        assertTrue(parsed.daily)
        assertEquals(73_727_000L, parsed.retryDelayMillis)

        val perMinute = CloudSentenceAudioClient.parseQuotaError(
            """{"error":{"code":429,"message":"Please retry in 7.5s.","details":[
               {"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]}]}}"""
        )
        assertFalse(perMinute.daily)
        assertEquals(7_500L, perMinute.retryDelayMillis)
    }

    @Test
    fun `ranks free flash TTS models before pro and newest first`() {
        val ranked = CloudSentenceAudioClient.rankTtsModels(
            listOf("gemini-2.5-pro-preview-tts", "gemini-2.5-flash-preview-tts", "gemini-3.8-flash-tts")
        )
        assertEquals(listOf("gemini-3.8-flash-tts", "gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts"), ranked)
        assertFalse(CloudSentenceAudioClient.isTtsModelId("gemini-3.8-flash"))
    }

    @Test
    fun `daily quota on one model switches to another free TTS model and caches the clip`() = runBlocking {
        val client = client { path ->
            when {
                path.endsWith("gemini-2.5-flash-preview-tts:generateContent") -> 429 to dailyQuotaBody
                path.endsWith("/v1beta/models") -> 200 to modelList
                path.endsWith("gemini-3.8-flash-tts:generateContent") -> 200 to audioBody()
                else -> 404 to "{}"
            }
        }

        val audio = client.fetchOrGetCachedSentenceAudio("She is in Honolulu right now.")
        assertNotNull(audio)
        assertFalse(audio!!.fromCache)
        assertTrue(audio.file.name.startsWith(CloudSentenceAudioClient.CACHE_FILE_PREFIX))
        assertNull(client.lastFailure)

        // The working model is now first, and the exhausted one is skipped without a request.
        assertEquals("gemini-3.8-flash-tts", client.candidateModels().first())
        requests.clear()
        assertNotNull(client.fetchOrGetCachedSentenceAudio("They visited Honolulu last year."))
        assertEquals(listOf("/v1beta/models/gemini-3.8-flash-tts:generateContent"), requests.toList())

        // Replaying a sentence never touches the network.
        requests.clear()
        assertTrue(client.fetchOrGetCachedSentenceAudio("She is in Honolulu right now.")!!.fromCache)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `remembers exhausted quota across restarts and reports when it resets`() = runBlocking {
        val first = client { path ->
            if (path.endsWith("/v1beta/models")) 200 to """{"models":[]}""" else 429 to dailyQuotaBody
        }
        assertNull(first.fetchOrGetCachedSentenceAudio("She is in Honolulu right now."))
        val failure = first.lastFailure as CloudSentenceFailure.QuotaExhausted
        assertEquals(now + 73_727_000L, failure.resetAtMillis)

        // A fresh client (app restart) skips the blocked model instantly, without a request.
        requests.clear()
        val restarted = client { 500 to "{}" }
        assertNull(restarted.fetchOrGetCachedSentenceAudio("Another sentence entirely."))
        assertTrue(requests.isEmpty())
        assertTrue(restarted.lastFailure is CloudSentenceFailure.QuotaExhausted)

        // After the reset time the model is tried again.
        now += 73_727_001L
        val nextDay = client { 200 to audioBody() }
        assertNotNull(nextDay.fetchOrGetCachedSentenceAudio("Another sentence entirely."))
    }

    @Test
    fun `retries a transient server error once before giving up on a model`() = runBlocking {
        var calls = 0
        val client = client { path ->
            if (path.endsWith("/v1beta/models")) {
                200 to """{"models":[]}"""
            } else {
                calls++
                if (calls == 1) 503 to "{}" else 200 to audioBody()
            }
        }
        assertNotNull(client.fetchOrGetCachedSentenceAudio("Break a leg tonight!"))
        assertEquals(2, calls)
    }

    @Test
    fun `invalid key stops immediately`() = runBlocking {
        val client = client { 403 to """{"error":{"code":403}}""" }
        assertNull(client.fetchOrGetCachedSentenceAudio("Break a leg tonight!"))
        assertEquals(CloudSentenceFailure.InvalidKey, client.lastFailure)
        assertEquals(1, requests.size)
    }
}
