package com.mmeng.slangdictionary.audio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@Serializable
private data class FreeDictPhoneticDto(
    val text: String? = null,
    val audio: String? = null
)

@Serializable
private data class FreeDictEntryDto(
    val word: String? = null,
    val phonetics: List<FreeDictPhoneticDto> = emptyList()
)

data class CachedWordAudio(
    val file: File,
    val accent: String,
    val fromCache: Boolean
)

class FreeDictionaryClient(
    context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheDir = File(context.cacheDir, "pronunciation_audio").apply { mkdirs() }

    private fun getCachedWordFile(word: String): File? {
        val safeKey = sanitizeKey(word)
        val usFile = File(cacheDir, "word_${safeKey}_us.mp3")
        if (usFile.exists() && usFile.length() > 0L) return usFile
        val ukFile = File(cacheDir, "word_${safeKey}_uk.mp3")
        if (ukFile.exists() && ukFile.length() > 0L) return ukFile
        val genericFile = File(cacheDir, "word_${safeKey}_native.mp3")
        if (genericFile.exists() && genericFile.length() > 0L) return genericFile
        return null
    }

    /** Returns a previously downloaded recording without touching the network. */
    suspend fun getCachedWordAudio(word: String): CachedWordAudio? = withContext(Dispatchers.IO) {
        getCachedWordFile(word)?.let { cached ->
            val accent = when {
                cached.name.endsWith("_us.mp3") -> "US"
                cached.name.endsWith("_uk.mp3") -> "UK"
                else -> "Native"
            }
            CachedWordAudio(file = cached, accent = accent, fromCache = true)
        }
    }

    suspend fun fetchOrGetCachedWordAudio(word: String): CachedWordAudio? = withContext(Dispatchers.IO) {
        getCachedWordAudio(word)?.let { return@withContext it }
        val safeKey = sanitizeKey(word)

        val encoded = URLEncoder.encode(word.lowercase(), "UTF-8")
        val apiRequest = Request.Builder()
            .url("https://api.dictionaryapi.dev/api/v2/entries/en/$encoded")
            .get()
            .build()

        val resolved = try {
            httpClient.newCall(apiRequest).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body?.string() ?: return@withContext null
                val entries = json.decodeFromString<List<FreeDictEntryDto>>(body)
                selectBestAudio(entries)
            }
        } catch (_: Exception) {
            null
        } ?: return@withContext null

        val targetFile = File(cacheDir, "word_${safeKey}_${resolved.second.lowercase()}.mp3")
        val downloaded = downloadToFile(resolved.first, targetFile)
        if (!downloaded) return@withContext null

        CachedWordAudio(file = targetFile, accent = resolved.second, fromCache = false)
    }

    suspend fun downloadDirectUrl(url: String, cacheName: String): File? = withContext(Dispatchers.IO) {
        val target = File(cacheDir, "direct_${sanitizeKey(cacheName)}.mp3")
        if (target.exists() && target.length() > 0L) return@withContext target
        if (downloadToFile(url, target)) target else null
    }

    private fun selectBestAudio(entries: List<FreeDictEntryDto>): Pair<String, String>? {
        val candidates = mutableListOf<Triple<String, String, Int>>()
        for (entry in entries) {
            for (phonetic in entry.phonetics) {
                val raw = phonetic.audio?.trim().orEmpty()
                if (raw.isEmpty()) continue
                val normalized = if (raw.startsWith("//")) "https:$raw" else raw
                if (!normalized.startsWith("http")) continue

                val lower = normalized.lowercase()
                when {
                    lower.contains("-us.") || lower.contains("_us.") || lower.contains("/us/") ->
                        candidates.add(Triple(normalized, "US", 3))
                    lower.contains("-uk.") || lower.contains("_uk.") || lower.contains("/uk/") ->
                        candidates.add(Triple(normalized, "UK", 2))
                    else ->
                        candidates.add(Triple(normalized, "Native", 1))
                }
            }
        }
        val best = candidates.maxByOrNull { it.third } ?: return null
        return best.first to best.second
    }

    private fun downloadToFile(url: String, destination: File): Boolean {
        return try {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return false
                val bytes = res.body?.bytes() ?: return false
                if (bytes.isEmpty()) return false
                destination.writeBytes(bytes)
                true
            }
        } catch (_: Exception) {
            destination.delete()
            false
        }
    }

    private fun sanitizeKey(raw: String): String {
        return raw.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(48)
    }
}
