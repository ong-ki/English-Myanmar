package com.mmeng.slangdictionary.audio

import android.content.Context
import com.mmeng.slangdictionary.data.ai.OkHttpGeminiTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.ByteString.Companion.decodeBase64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Properties
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class CachedSentenceAudio(
    val file: File,
    val fromCache: Boolean
)

/** Why the last cloud sentence request produced no audio, so the UI can say why the device voice is used. */
sealed interface CloudSentenceFailure {
    /** Every usable Gemini TTS model hit its free-tier quota; [resetAtMillis] is when the earliest one resets. */
    data class QuotaExhausted(val resetAtMillis: Long) : CloudSentenceFailure
    data object InvalidKey : CloudSentenceFailure
    data object Network : CloudSentenceFailure
    data object Unavailable : CloudSentenceFailure
}

@Serializable
private data class TtsRequestPartDto(
    val text: String
)

@Serializable
private data class TtsRequestContentDto(
    val role: String,
    val parts: List<TtsRequestPartDto>
)

@Serializable
private data class TtsPartDto(
    val text: String? = null,
    val inlineData: TtsInlineDataDto? = null
)

@Serializable
private data class TtsInlineDataDto(
    val mimeType: String? = null,
    val data: String? = null
)

@Serializable
private data class TtsContentDto(
    val role: String? = null,
    val parts: List<TtsPartDto> = emptyList()
)

@Serializable
private data class TtsPrebuiltVoiceConfigDto(
    val voiceName: String = DEFAULT_VOICE_NAME
)

@Serializable
private data class TtsVoiceConfigDto(
    val prebuiltVoiceConfig: TtsPrebuiltVoiceConfigDto = TtsPrebuiltVoiceConfigDto()
)

@Serializable
private data class TtsSpeechConfigDto(
    val voiceConfig: TtsVoiceConfigDto = TtsVoiceConfigDto()
)

@Serializable
private data class TtsGenerationConfigDto(
    val responseModalities: List<String> = listOf("AUDIO"),
    val speechConfig: TtsSpeechConfigDto = TtsSpeechConfigDto()
)

@Serializable
private data class TtsGenerateRequestDto(
    val contents: List<TtsRequestContentDto>,
    val generationConfig: TtsGenerationConfigDto = TtsGenerationConfigDto()
)

@Serializable
private data class TtsCandidateDto(
    val content: TtsContentDto? = null,
    val finishReason: String? = null
)

@Serializable
private data class TtsGenerateResponseDto(
    val candidates: List<TtsCandidateDto> = emptyList()
)

@Serializable
private data class ListedModelDto(
    val name: String = "",
    val supportedGenerationMethods: List<String> = emptyList()
)

@Serializable
private data class ListModelsResponseDto(
    val models: List<ListedModelDto> = emptyList(),
    val nextPageToken: String? = null
)

/** Neutral, clear male prebuilt voice in Gemini speech generation. */
internal const val DEFAULT_VOICE_NAME = "Charon"

/**
 * Generates and caches natural-voice English sentence audio via the official Gemini speech-generation API
 * using the user's own local API key, always with the neutral male [DEFAULT_VOICE_NAME] voice.
 *
 * The free tier allows only a handful of TTS requests per model per day, so this client:
 * - caches every clip on disk (keyed by the normalized sentence) and never re-requests a cached sentence;
 * - reads Google's 429 `QuotaFailure`/`RetryInfo` and remembers, across restarts, when a model's daily quota
 *   resets, so taps fall back instantly instead of re-sending requests that cannot succeed;
 * - waits out short per-minute limits, retries transient 5xx errors once, and tries any other TTS model the
 *   key can see (discovered through ListModels) before giving up.
 *
 * Returns null cleanly on missing key, offline, quota or error; [lastFailure] says why, so
 * [AudioPronunciationManager] can fall back to the device voice and tell the user the reason.
 */
class CloudSentenceAudioClient(
    private val cacheDir: File,
    private val apiKeyProvider: () -> String,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = OkHttpGeminiTransport.DEFAULT_BASE_URL,
    private val ttsModels: List<String> = DEFAULT_TTS_MODELS,
    private val stateFile: File = File(cacheDir, STATE_FILE_NAME),
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) }
) {
    constructor(context: Context, apiKeyProvider: () -> String) : this(
        cacheDir = File(context.applicationContext.cacheDir, "cloud_sentence_audio").apply { mkdirs() },
        apiKeyProvider = apiKeyProvider
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** One synthesis at a time: parallel taps would only burn the tiny free-tier quota twice. */
    private val requestMutex = Mutex()
    private val stateLock = Any()
    private var stateLoaded = false

    /** model id -> epoch millis until which it must not be called (quota or rate limit). */
    private val blockedUntil = mutableMapOf<String, Long>()
    private val unavailableModels = mutableSetOf<String>()
    private var discoveredModels: List<String> = emptyList()
    private var discoveredAtMillis = 0L
    private var discoveredForKeyHash = ""

    @Volatile
    private var preferredModelId: String? = null

    @Volatile
    var lastFailure: CloudSentenceFailure? = null
        private set

    internal fun candidateModels(): List<String> {
        ensureStateLoaded()
        val now = clock()
        val all = synchronized(stateLock) {
            (ttsModels + discoveredModels).distinct().filterNot { it in unavailableModels }
        }
        val active = all.filter { (blockedUntil[it] ?: 0L) <= now }
        val preferred = preferredModelId
        return if (preferred != null && preferred in active) {
            listOf(preferred) + active.filterNot { it == preferred }
        } else {
            active
        }
    }

    /** Returns a previously synthesized sentence audio file without touching the network. */
    suspend fun getCachedSentenceAudio(sentence: String): CachedSentenceAudio? = withContext(Dispatchers.IO) {
        val cleaned = sanitizeSpokenText(sentence)
        if (cleaned.isEmpty()) return@withContext null
        findCachedFile(cleaned)?.let { CachedSentenceAudio(file = it, fromCache = true) }
    }

    /** Returns cached audio if present; otherwise synthesizes online via Gemini TTS and caches on disk. */
    suspend fun fetchOrGetCachedSentenceAudio(sentence: String): CachedSentenceAudio? = withContext(Dispatchers.IO) {
        val cleaned = sanitizeSpokenText(sentence)
        if (cleaned.isEmpty()) return@withContext null
        findCachedFile(cleaned)?.let {
            lastFailure = null
            return@withContext CachedSentenceAudio(file = it, fromCache = true)
        }

        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty()) {
            lastFailure = CloudSentenceFailure.InvalidKey
            return@withContext null
        }

        requestMutex.withLock {
            // Another tap may have synthesized the same sentence while this one waited.
            findCachedFile(cleaned)?.let {
                lastFailure = null
                return@withLock CachedSentenceAudio(file = it, fromCache = true)
            }
            synthesize(apiKey, cleaned)
        }
    }

    private suspend fun synthesize(apiKey: String, cleaned: String): CachedSentenceAudio? {
        cacheDir.mkdirs()
        var models = candidateModels()
        if (models.isEmpty() && refreshDiscoveredModels(apiKey)) models = candidateModels()
        if (models.isEmpty()) {
            lastFailure = quotaFailureOrUnavailable()
            return null
        }

        val tried = mutableSetOf<String>()
        while (true) {
            val modelId = models.firstOrNull { it !in tried } ?: break
            tried += modelId
            when (val outcome = requestWithRetries(apiKey, modelId, cleaned)) {
                is ModelAudioOutcome.Audio -> {
                    if (preferredModelId != modelId) {
                        preferredModelId = modelId
                        saveState()
                    }
                    val target = File(cacheDir, "${CACHE_FILE_PREFIX}${hashKey(cleaned)}.${outcome.ext}")
                    val written = runCatching {
                        target.writeBytes(outcome.bytes)
                        target.exists() && target.length() > 0L
                    }.getOrDefault(false)
                    if (written) {
                        lastFailure = null
                        pruneCacheIfNeeded()
                        return CachedSentenceAudio(file = target, fromCache = false)
                    }
                    target.delete()
                }
                is ModelAudioOutcome.Blocked -> blockModel(modelId, outcome.untilMillis)
                ModelAudioOutcome.ModelUnavailable -> {
                    synchronized(stateLock) { unavailableModels += modelId }
                    saveState()
                }
                ModelAudioOutcome.InvalidKey -> {
                    lastFailure = CloudSentenceFailure.InvalidKey
                    return null
                }
                ModelAudioOutcome.Network -> {
                    lastFailure = CloudSentenceFailure.Network
                    return null
                }
                else -> Unit
            }
            // Every known model is out: look once for other TTS models this key can use.
            if (models.none { it !in tried } && refreshDiscoveredModels(apiKey)) {
                models = candidateModels()
            }
        }
        lastFailure = quotaFailureOrUnavailable()
        return null
    }

    private suspend fun requestWithRetries(apiKey: String, modelId: String, sentence: String): ModelAudioOutcome {
        var serverErrorRetried = false
        var rateLimitRetried = false
        while (true) {
            when (val outcome = requestAudioFromModel(apiKey, modelId, sentence)) {
                is ModelAudioOutcome.Blocked -> {
                    val waitMs = outcome.untilMillis - clock()
                    if (!outcome.daily && !rateLimitRetried && waitMs in 0..MAX_INLINE_RATE_LIMIT_WAIT_MS) {
                        rateLimitRetried = true
                        sleep(waitMs.coerceAtLeast(500L))
                        continue
                    }
                    return outcome
                }
                is ModelAudioOutcome.ServerError -> {
                    if (!serverErrorRetried) {
                        serverErrorRetried = true
                        sleep(SERVER_ERROR_RETRY_DELAY_MS)
                        continue
                    }
                    return ModelAudioOutcome.TryNextModel
                }
                else -> return outcome
            }
        }
    }

    private sealed interface ModelAudioOutcome {
        data class Audio(val ext: String, val bytes: ByteArray) : ModelAudioOutcome
        data class Blocked(val untilMillis: Long, val daily: Boolean) : ModelAudioOutcome
        data object ServerError : ModelAudioOutcome
        data object TryNextModel : ModelAudioOutcome
        data object ModelUnavailable : ModelAudioOutcome
        data object InvalidKey : ModelAudioOutcome
        data object Network : ModelAudioOutcome
    }

    internal fun buildRequestJson(sentence: String): String {
        val spokenText = sanitizeSpokenText(sentence)
        val payload = TtsGenerateRequestDto(
            contents = listOf(
                TtsRequestContentDto(
                    role = "user",
                    parts = listOf(TtsRequestPartDto(text = spokenText))
                )
            )
        )
        return json.encodeToString(payload)
    }

    private suspend fun execute(request: Request, onResponse: (Response) -> ModelAudioOutcome): ModelAudioOutcome =
        try {
            suspendCancellableCoroutine { cont ->
                val call = httpClient.newCall(request)
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        log("${request.url.encodedPath} network failure: ${e.javaClass.simpleName} ${e.message}")
                        if (cont.isActive) cont.resume(ModelAudioOutcome.Network)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val result = runCatching { response.use(onResponse) }
                            .getOrElse { ModelAudioOutcome.TryNextModel }
                        if (cont.isActive) cont.resume(result)
                    }
                })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ModelAudioOutcome.Network
        }

    private suspend fun requestAudioFromModel(
        apiKey: String,
        modelId: String,
        sentence: String
    ): ModelAudioOutcome {
        val request = Request.Builder()
            .url("$baseUrl/v1beta/models/$modelId:generateContent")
            .header("x-goog-api-key", apiKey)
            .header("Accept", "application/json")
            .post(buildRequestJson(sentence).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return execute(request) { res ->
            val rawBody = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                log("$modelId HTTP ${res.code}: ${rawBody.take(300)}")
                return@execute classifyError(res.code, rawBody)
            }
            val parsed = runCatching { json.decodeFromString<TtsGenerateResponseDto>(rawBody) }.getOrNull()
                ?: return@execute ModelAudioOutcome.TryNextModel
            val inline = parsed.candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.firstOrNull { !it.inlineData?.data.isNullOrBlank() }
                ?.inlineData
            if (inline == null) {
                log("$modelId returned no audio, finishReason=${parsed.candidates.firstOrNull()?.finishReason}")
                return@execute ModelAudioOutcome.TryNextModel
            }
            val rawBytes = inline.data?.decodeBase64()?.toByteArray()
            if (rawBytes == null || rawBytes.isEmpty()) return@execute ModelAudioOutcome.TryNextModel
            val (ext, bytes) = packageAudioBytes(rawBytes, inline.mimeType.orEmpty())
            ModelAudioOutcome.Audio(ext, bytes)
        }
    }

    private fun classifyError(code: Int, body: String): ModelAudioOutcome = when (code) {
        429 -> {
            val quota = parseQuotaError(body)
            val wait = quota.retryDelayMillis ?: if (quota.daily) DAILY_FALLBACK_BLOCK_MS else DEFAULT_RATE_LIMIT_BLOCK_MS
            ModelAudioOutcome.Blocked(untilMillis = clock() + wait, daily = quota.daily)
        }
        401, 403 -> ModelAudioOutcome.InvalidKey
        404 -> ModelAudioOutcome.ModelUnavailable
        400 -> if (MODEL_NOT_SUPPORTED_REGEX.containsMatchIn(body)) {
            ModelAudioOutcome.ModelUnavailable
        } else {
            ModelAudioOutcome.TryNextModel
        }
        in 500..599 -> ModelAudioOutcome.ServerError
        else -> ModelAudioOutcome.TryNextModel
    }

    /**
     * Lists the TTS models this key can call, at most once a day per key, so a newly released or
     * renamed free-tier TTS model is picked up without an app update. Returns true if new models appeared.
     */
    private suspend fun refreshDiscoveredModels(apiKey: String): Boolean {
        ensureStateLoaded()
        val keyHash = hashKey(apiKey)
        val fresh = synchronized(stateLock) {
            discoveredForKeyHash == keyHash && clock() - discoveredAtMillis < DISCOVERY_INTERVAL_MS
        }
        if (fresh) return false

        val before = candidateModels().toSet()
        val found = mutableListOf<String>()
        var pageToken: String? = null
        var pages = 0
        do {
            val url = buildString {
                append("$baseUrl/v1beta/models?pageSize=1000")
                pageToken?.let { append("&pageToken=").append(it) }
            }
            val request = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .header("Accept", "application/json")
                .get()
                .build()
            var page: ListModelsResponseDto? = null
            val outcome = execute(request) { res ->
                if (res.isSuccessful) {
                    page = runCatching {
                        json.decodeFromString<ListModelsResponseDto>(res.body?.string().orEmpty())
                    }.getOrNull()
                }
                ModelAudioOutcome.TryNextModel
            }
            if (outcome == ModelAudioOutcome.Network) return false
            val listed = page ?: break
            found += listed.models
                .filter { "generateContent" in it.supportedGenerationMethods }
                .map { it.name.removePrefix("models/") }
                .filter { isTtsModelId(it) }
            pageToken = listed.nextPageToken?.takeIf { it.isNotBlank() }
            pages++
        } while (pageToken != null && pages < 5)

        synchronized(stateLock) {
            discoveredModels = rankTtsModels(found.distinct())
            discoveredAtMillis = clock()
            discoveredForKeyHash = keyHash
        }
        saveState()
        return (candidateModels().toSet() - before).isNotEmpty()
    }

    private fun blockModel(modelId: String, untilMillis: Long) {
        synchronized(stateLock) {
            blockedUntil[modelId] = maxOf(blockedUntil[modelId] ?: 0L, untilMillis)
        }
        saveState()
    }

    private fun quotaFailureOrUnavailable(): CloudSentenceFailure {
        val now = clock()
        val resets = synchronized(stateLock) { blockedUntil.values.filter { it > now } }
        return resets.minOrNull()?.let { CloudSentenceFailure.QuotaExhausted(it) } ?: CloudSentenceFailure.Unavailable
    }

    private fun ensureStateLoaded() {
        synchronized(stateLock) {
            if (stateLoaded) return
            stateLoaded = true
            val props = Properties()
            runCatching { if (stateFile.exists()) stateFile.inputStream().use { props.load(it) } }
            val now = clock()
            props.stringPropertyNames().forEach { name ->
                val value = props.getProperty(name).orEmpty()
                when {
                    name.startsWith("blocked.") -> value.toLongOrNull()?.takeIf { it > now }?.let {
                        blockedUntil[name.removePrefix("blocked.")] = it
                    }
                    name.startsWith("unavailable.") -> unavailableModels += name.removePrefix("unavailable.")
                }
            }
            discoveredModels = props.getProperty("discovered").orEmpty().split(',').filter { it.isNotBlank() }
            discoveredAtMillis = props.getProperty("discoveredAt")?.toLongOrNull() ?: 0L
            discoveredForKeyHash = props.getProperty("discoveredKey").orEmpty()
            preferredModelId = props.getProperty("preferred")?.takeIf { it.isNotBlank() }
        }
    }

    private fun saveState() {
        val props = Properties()
        synchronized(stateLock) {
            val now = clock()
            blockedUntil.filterValues { it > now }.forEach { (model, until) -> props["blocked.$model"] = until.toString() }
            unavailableModels.forEach { props["unavailable.$it"] = "1" }
            props["discovered"] = discoveredModels.joinToString(",")
            props["discoveredAt"] = discoveredAtMillis.toString()
            props["discoveredKey"] = discoveredForKeyHash
            preferredModelId?.let { props["preferred"] = it }
        }
        runCatching {
            stateFile.parentFile?.mkdirs()
            stateFile.outputStream().use { props.store(it, null) }
        }
    }

    private fun pruneCacheIfNeeded() {
        val files = cacheDir.listFiles()?.filter { it.isFile && it.name.startsWith("sentence_") } ?: return
        // Clips from earlier voices are never played again: drop them first.
        files.filterNot { it.name.startsWith(CACHE_FILE_PREFIX) }.forEach { it.delete() }
        val current = files.filter { it.name.startsWith(CACHE_FILE_PREFIX) && it.exists() }
        if (current.size <= MAX_CACHED_SENTENCE_FILES) return
        current.sortedBy { it.lastModified() }
            .take(current.size - MAX_CACHED_SENTENCE_FILES)
            .forEach { it.delete() }
    }

    private fun findCachedFile(normalizedSentence: String): File? {
        val keyHash = hashKey(normalizedSentence)
        for (ext in listOf("wav", "mp3")) {
            val file = File(cacheDir, "${CACHE_FILE_PREFIX}${keyHash}.$ext")
            if (file.exists() && file.length() > 0L) {
                // Keeps often-played clips from being pruned first.
                runCatching { file.setLastModified(clock()) }
                return file
            }
        }
        return null
    }

    private fun log(message: String) {
        runCatching { android.util.Log.w(LOG_TAG, message) }
    }

    internal data class QuotaError(val daily: Boolean, val retryDelayMillis: Long?)

    companion object {
        private const val LOG_TAG = "CloudSentenceAudio"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val WHITESPACE = Regex("\\s+")
        private val RATE_REGEX = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)
        private val DURATION_REGEX = Regex("^(\\d+(?:\\.\\d+)?)s$")
        private val RETRY_IN_REGEX = Regex("retry in (?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+(?:\\.\\d+)?)s)?", RegexOption.IGNORE_CASE)
        private val MODEL_NOT_SUPPORTED_REGEX = Regex(
            "not (?:found|supported)|does not support|is not available|unsupported",
            RegexOption.IGNORE_CASE
        )
        private val INSTRUCTION_PREFIX_REGEX = Regex(
            "^(?:please\\s+)?(?:read|speak|pronounce|say)\\s+(?:this|the)\\s+[^:]{0,60}:\\s*",
            RegexOption.IGNORE_CASE
        )

        /** Versioned prefix so earlier cached clips from the previous voice are bypassed cleanly. */
        internal const val CACHE_FILE_PREFIX = "sentence_v3_male_"
        internal const val STATE_FILE_NAME = "tts_quota_state.properties"

        /** Each clip is ~100–350 KB of WAV; 250 clips stay well under 100 MB of cache. */
        private const val MAX_CACHED_SENTENCE_FILES = 250
        private const val MAX_INLINE_RATE_LIMIT_WAIT_MS = 8_000L
        private const val SERVER_ERROR_RETRY_DELAY_MS = 700L
        private const val DEFAULT_RATE_LIMIT_BLOCK_MS = 60_000L
        private const val DAILY_FALLBACK_BLOCK_MS = 6 * 60 * 60_000L
        private const val DISCOVERY_INTERVAL_MS = 24 * 60 * 60_000L

        /** Free-tier Gemini TTS models, cheapest and most generous first. More are discovered at runtime. */
        val DEFAULT_TTS_MODELS = listOf(
            "gemini-2.5-flash-preview-tts"
        )

        internal fun isTtsModelId(id: String): Boolean {
            val lower = id.lowercase()
            return lower.startsWith("gemini") && lower.contains("tts")
        }

        /** Flash before Pro (Pro TTS has no free tier), newer versions first, previews after stable models. */
        internal fun rankTtsModels(ids: List<String>): List<String> = ids.sortedWith(
            compareBy<String> { if (it.contains("pro", ignoreCase = true)) 1 else 0 }
                .thenByDescending { VERSION_REGEX.find(it)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0 }
                .thenBy { if (it.contains("preview", ignoreCase = true)) 1 else 0 }
                .thenBy { it }
        )

        private val VERSION_REGEX = Regex("gemini-(\\d+(?:\\.\\d+)?)")

        /** Reads Google's 429 body: whether a per-day quota is exhausted and how long until it resets. */
        internal fun parseQuotaError(body: String): QuotaError {
            val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
            val error = root?.get("error") as? JsonObject
            val details = (error?.get("details") as? JsonArray).orEmpty()
            var daily = false
            var retryMillis: Long? = null
            for (detail in details) {
                val obj = detail as? JsonObject ?: continue
                val type = obj["@type"]?.jsonPrimitive?.contentOrNull.orEmpty()
                when {
                    type.endsWith("QuotaFailure") -> {
                        val violations = runCatching { obj["violations"]?.jsonArray }.getOrNull().orEmpty()
                        if (violations.any {
                                val quotaId = (it as? JsonObject)?.get("quotaId")?.jsonPrimitive?.contentOrNull.orEmpty()
                                quotaId.contains("PerDay", ignoreCase = true)
                            }
                        ) daily = true
                    }
                    type.endsWith("RetryInfo") -> {
                        val raw = obj["retryDelay"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        DURATION_REGEX.find(raw.trim())?.groupValues?.get(1)?.toDoubleOrNull()?.let {
                            retryMillis = (it * 1000).toLong()
                        }
                    }
                }
            }
            val message = error?.get("message")?.jsonPrimitive?.contentOrNull.orEmpty()
            if (!daily && message.contains("per day", ignoreCase = true)) daily = true
            if (retryMillis == null) {
                RETRY_IN_REGEX.find(message)?.takeIf { it.value.length > "retry in ".length }?.let { m ->
                    val h = m.groupValues[1].toLongOrNull() ?: 0L
                    val min = m.groupValues[2].toLongOrNull() ?: 0L
                    val s = m.groupValues[3].toDoubleOrNull() ?: 0.0
                    retryMillis = h * 3_600_000L + min * 60_000L + (s * 1000).toLong()
                }
            }
            return QuotaError(daily = daily, retryDelayMillis = retryMillis)
        }

        fun normalizeSentence(raw: String): String = raw.trim().replace(WHITESPACE, " ")

        /** Removes accidental TTS instruction prefixes and extra whitespace so only the target English sentence is spoken. */
        fun sanitizeSpokenText(raw: String): String =
            normalizeSentence(raw).replaceFirst(INSTRUCTION_PREFIX_REGEX, "").trim()

        fun hashKey(normalized: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(normalized.lowercase().toByteArray(Charsets.UTF_8))
            return digest.take(12).joinToString("") { "%02x".format(it) }
        }

        /**
         * Wraps raw linear PCM returned by Gemini TTS into a playable RIFF/WAVE byte array,
         * or passes through already-containerized WAV/MP3 payloads.
         */
        fun packageAudioBytes(rawBytes: ByteArray, mimeType: String): Pair<String, ByteArray> {
            val lower = mimeType.lowercase()
            return when {
                lower.contains("mpeg") || lower.contains("mp3") -> "mp3" to rawBytes
                lower.contains("wav") -> "wav" to rawBytes
                else -> {
                    val sampleRate = RATE_REGEX.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 24_000
                    "wav" to wrapPcm16MonoAsWav(rawBytes, sampleRate)
                }
            }
        }

        fun wrapPcm16MonoAsWav(pcmData: ByteArray, sampleRate: Int = 24_000): ByteArray {
            val channels = 1
            val bitsPerSample = 16
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val blockAlign = channels * bitsPerSample / 8
            val dataSize = pcmData.size
            val chunkSize = 36 + dataSize

            val out = ByteArrayOutputStream(44 + dataSize)
            fun writeString(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
            fun writeIntLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v shr 8) and 0xFF)
                out.write((v shr 16) and 0xFF)
                out.write((v shr 24) and 0xFF)
            }
            fun writeShortLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v shr 8) and 0xFF)
            }

            writeString("RIFF")
            writeIntLE(chunkSize)
            writeString("WAVE")
            writeString("fmt ")
            writeIntLE(16) // PCM subchunk size
            writeShortLE(1) // AudioFormat = 1 (PCM)
            writeShortLE(channels)
            writeIntLE(sampleRate)
            writeIntLE(byteRate)
            writeShortLE(blockAlign)
            writeShortLE(bitsPerSample)
            writeString("data")
            writeIntLE(dataSize)
            out.write(pcmData)
            return out.toByteArray()
        }
    }
}
