package com.mmeng.slangdictionary.data.ai

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class GeminiClientTest {
    private val transport = OkHttpGeminiTransport()

    @Test
    fun `stripCodeFences removes markdown json fences and surrounding prose`() {
        val fenced = "```json\n{\"word\":\"run\"}\n```"
        assertEquals("{\"word\":\"run\"}", OkHttpGeminiTransport.stripCodeFences(fenced))

        val withProse = "Here is the JSON:\n```json\n{\"word\":\"run\"}\n```\nDone."
        assertEquals("{\"word\":\"run\"}", OkHttpGeminiTransport.stripCodeFences(withProse))

        val plain = "{\"word\":\"run\"}"
        assertEquals(plain, OkHttpGeminiTransport.stripCodeFences(plain))
    }

    @Test
    fun `mapException separates SocketTimeoutException, IOException, and parse errors`() {
        assertTrue(transport.mapException(SocketTimeoutException("timeout")) is GeminiError.Timeout)
        assertTrue(transport.mapException(IOException("no route")) is GeminiError.Network)
        assertTrue(transport.mapException(SerializationException("bad json")) is GeminiError.Parse)
        assertTrue(transport.mapException(IllegalStateException("unexpected")) is GeminiError.Parse)
    }

    @Test
    fun `mapHttpError maps 429 with Retry-After to RateLimited`() {
        val error = transport.mapHttpError(
            statusCode = 429,
            rawBody = """{"error":{"code":429,"message":"Quota exceeded"}}""",
            retryAfterHeader = "45"
        )
        assertTrue(error is GeminiError.RateLimited)
        val rateLimited = error as GeminiError.RateLimited
        assertEquals(45, rateLimited.retryAfterSeconds)
        assertTrue(rateLimited.userMessage.contains("429"))
        assertTrue(rateLimited.userMessage.contains("45s"))
    }

    @Test
    fun `mapHttpError maps 401, 403, and 400 API_KEY_INVALID to InvalidApiKey`() {
        assertTrue(transport.mapHttpError(401, "{}") is GeminiError.InvalidApiKey)
        assertTrue(transport.mapHttpError(403, "{}") is GeminiError.InvalidApiKey)
        val badKey400 = transport.mapHttpError(
            statusCode = 400,
            rawBody = """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key."}}"""
        )
        assertTrue(badKey400 is GeminiError.InvalidApiKey)
    }

    @Test
    fun `mapHttpError maps 500 to Server error`() {
        val error = transport.mapHttpError(
            statusCode = 500,
            rawBody = """{"error":{"code":500,"message":"Internal error"}}"""
        )
        assertTrue(error is GeminiError.Server)
        assertEquals(500, (error as GeminiError.Server).statusCode)
    }
}
