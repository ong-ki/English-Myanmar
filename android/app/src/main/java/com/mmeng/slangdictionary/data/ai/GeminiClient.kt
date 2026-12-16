package com.mmeng.slangdictionary.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

sealed interface GeminiTransportResult {
    data class Success(val text: String) : GeminiTransportResult
    data class Error(val error: GeminiError) : GeminiTransportResult
}

/** Abstraction over the Gemini HTTP transport so repository and parsing logic can be unit-tested offline. */
interface GeminiTransport {
    suspend fun generateJson(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        userPrompt: String
    ): GeminiTransportResult
}

@Serializable
private data class GeminiPartDto(val text: String? = null)

@Serializable
private data class GeminiContentDto(
    val role: String? = null,
    val parts: List<GeminiPartDto> = emptyList()
)

@Serializable
private data class GeminiGenerationConfigDto(
    val temperature: Double = 0.3,
    val responseMimeType: String = "application/json"
)

@Serializable
private data class GeminiGenerateRequestDto(
    val systemInstruction: GeminiContentDto,
    val contents: List<GeminiContentDto>,
    val generationConfig: GeminiGenerationConfigDto
)

@Serializable
private data class GeminiCandidateDto(
    val content: GeminiContentDto? = null
)

@Serializable
private data class GeminiErrorBodyDto(
    val code: Int? = null,
    val message: String? = null,
    val status: String? = null
)

@Serializable
private data class GeminiGenerateResponseDto(
    val candidates: List<GeminiCandidateDto> = emptyList(),
    val error: GeminiErrorBodyDto? = null
)

/**
 * Lightweight coroutine-based Gemini REST client backed by OkHttp and kotlinx.serialization.
 * Sends the user-supplied key in the `x-goog-api-key` header instead of the URL.
 */
class OkHttpGeminiTransport(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .callTimeout(70, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = DEFAULT_BASE_URL
) : GeminiTransport {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun generateJson(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        userPrompt: String
    ): GeminiTransportResult = withContext(Dispatchers.IO) {
        val payload = GeminiGenerateRequestDto(
            systemInstruction = GeminiContentDto(parts = listOf(GeminiPartDto(text = systemInstruction))),
            contents = listOf(GeminiContentDto(role = "user", parts = listOf(GeminiPartDto(text = userPrompt)))),
            generationConfig = GeminiGenerationConfigDto()
        )
        val requestBody = json.encodeToString(payload).toRequestBody(JSON_MEDIA_TYPE)
        val url = "$baseUrl/v1beta/models/$modelId:generateContent"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .header("Accept", "application/json")
            .post(requestBody)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext GeminiTransportResult.Error(
                        mapHttpError(
                            statusCode = response.code,
                            rawBody = rawBody,
                            retryAfterHeader = response.header("Retry-After")
                        )
                    )
                }

                val parsed = try {
                    json.decodeFromString<GeminiGenerateResponseDto>(rawBody)
                } catch (e: Exception) {
                    return@withContext GeminiTransportResult.Error(
                        GeminiError.Parse(e.message ?: "Failed to decode Gemini response")
                    )
                }

                val text = parsed.candidates
                    .firstOrNull()
                    ?.content
                    ?.parts
                    ?.mapNotNull { it.text }
                    ?.joinToString("")
                    ?.trim()
                    .orEmpty()

                if (text.isEmpty()) {
                    return@withContext GeminiTransportResult.Error(
                        GeminiError.Parse("Gemini returned an empty response.")
                    )
                }
                GeminiTransportResult.Success(stripCodeFences(text))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            GeminiTransportResult.Error(mapException(e))
        }
    }

    internal fun mapException(error: Throwable): GeminiError = when (error) {
        is SocketTimeoutException -> GeminiError.Timeout(error.message ?: "Request timed out")
        is IOException -> GeminiError.Network(error.message ?: "Network error")
        is SerializationException -> GeminiError.Parse(error.message ?: "Failed to decode response")
        else -> GeminiError.Parse(error.message ?: "Unexpected response error")
    }

    internal fun mapHttpError(
        statusCode: Int,
        rawBody: String,
        retryAfterHeader: String? = null
    ): GeminiError {
        val apiError = runCatching {
            json.decodeFromString<GeminiGenerateResponseDto>(rawBody).error
        }.getOrNull()
        val detail = apiError?.message?.takeIf { it.isNotBlank() } ?: rawBody.take(200)

        if (statusCode == 429) {
            val retrySeconds = retryAfterHeader?.trim()?.toIntOrNull()
            return GeminiError.RateLimited(retryAfterSeconds = retrySeconds, detail = detail)
        }

        val lowerDetail = detail.lowercase()
        val looksLikeBadKey = statusCode == 401 ||
            statusCode == 403 ||
            (statusCode == 400 && (
                lowerDetail.contains("api key") ||
                    lowerDetail.contains("api_key_invalid") ||
                    lowerDetail.contains("invalid key")
                ))

        if (looksLikeBadKey) {
            return GeminiError.InvalidApiKey(detail = detail)
        }

        return GeminiError.Server(statusCode = statusCode, detail = detail)
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /** Strips optional ```json ... ``` fences and surrounding prose around a JSON object. */
        fun stripCodeFences(raw: String): String {
            val trimmed = raw.trim()
            val unfenced = if (!trimmed.startsWith("```")) {
                trimmed
            } else {
                val firstNewline = trimmed.indexOf('\n')
                if (firstNewline == -1) {
                    trimmed.removePrefix("```").removeSuffix("```").trim()
                } else {
                    trimmed.substring(firstNewline + 1).removeSuffix("```").trim()
                }
            }
            val start = unfenced.indexOf('{')
            val end = unfenced.lastIndexOf('}')
            return if (start >= 0 && end > start) unfenced.substring(start, end + 1) else unfenced
        }
    }
}
