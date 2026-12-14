package com.mmeng.slangdictionary.audio

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Clean pluggable interface for synthesizing practical sentences and multi-word slang phrases
 * using a natural Neural TTS API (e.g. ElevenLabs or Google Cloud Neural2 TTS).
 */
interface VoiceProvider {
    val displayName: String
    fun isConfigured(): Boolean
    suspend fun synthesizeToCacheFile(text: String, cacheDir: File): File?
}

class ElevenLabsVoiceProvider(
    private val apiKey: String,
    private val voiceId: String = "21m00Tcm4TlvDq8ikWAM",
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) : VoiceProvider {

    override val displayName: String = "ElevenLabs Neural"

    override fun isConfigured(): Boolean = apiKey.isNotBlank()

    override suspend fun synthesizeToCacheFile(text: String, cacheDir: File): File? =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext null

            val outFile = File(cacheDir, "neural_el_${sha1(text)}.mp3")
            if (outFile.exists() && outFile.length() > 0L) return@withContext outFile

            val payload = """{"text":${Json.encodeToString(kotlinx.serialization.serializer<String>(), text)},"model_id":"eleven_turbo_v2_5"}"""
            val request = Request.Builder()
                .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId")
                .addHeader("xi-api-key", apiKey)
                .addHeader("Accept", "audio/mpeg")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    val bytes = res.body?.bytes() ?: return@withContext null
                    if (bytes.isEmpty()) return@withContext null
                    outFile.writeBytes(bytes)
                    outFile
                }
            } catch (_: Exception) {
                outFile.delete()
                null
            }
        }
}

@Serializable
private data class GoogleTtsResponse(val audioContent: String? = null)

class GoogleCloudNeural2VoiceProvider(
    private val apiKey: String,
    private val voiceName: String = "en-US-Neural2-F",
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) : VoiceProvider {

    private val json = Json { ignoreUnknownKeys = true }

    override val displayName: String = "Google Neural2"

    override fun isConfigured(): Boolean = apiKey.isNotBlank()

    override suspend fun synthesizeToCacheFile(text: String, cacheDir: File): File? =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext null

            val outFile = File(cacheDir, "neural_g2_${sha1(text)}.mp3")
            if (outFile.exists() && outFile.length() > 0L) return@withContext outFile

            val escaped = Json.encodeToString(kotlinx.serialization.serializer<String>(), text)
            val payload = """
                {
                  "input": {"text": $escaped},
                  "voice": {"languageCode": "en-US", "name": "$voiceName"},
                  "audioConfig": {"audioEncoding": "MP3"}
                }
            """.trimIndent()

            val request = Request.Builder()
                .url("https://texttospeech.googleapis.com/v1/text:synthesize?key=$apiKey")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            try {
                httpClient.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    val body = res.body?.string() ?: return@withContext null
                    val decoded = json.decodeFromString<GoogleTtsResponse>(body).audioContent
                        ?: return@withContext null
                    outFile.writeBytes(Base64.decode(decoded, Base64.DEFAULT))
                    outFile
                }
            } catch (_: Exception) {
                outFile.delete()
                null
            }
        }
}

object VoiceProviderFactory {
    fun createFromBuildConfig(provider: String, apiKey: String): VoiceProvider {
        return when (provider.lowercase()) {
            "google_neural2" -> GoogleCloudNeural2VoiceProvider(apiKey = apiKey)
            else -> ElevenLabsVoiceProvider(apiKey = apiKey)
        }
    }
}

private fun sha1(input: String): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
    return digest.joinToString("") { "%02x".format(it) }.take(16)
}
