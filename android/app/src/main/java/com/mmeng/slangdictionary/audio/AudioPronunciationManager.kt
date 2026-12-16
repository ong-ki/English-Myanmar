package com.mmeng.slangdictionary.audio

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException

sealed interface AudioPlaybackState {
    data object Idle : AudioPlaybackState
    data class Loading(val key: String) : AudioPlaybackState
    data class Playing(
        val key: String,
        val sourceLabel: String,
        val isRobotVoice: Boolean = false
    ) : AudioPlaybackState
    data class Error(val key: String, val message: String) : AudioPlaybackState
}

enum class AudioClipKind { WORD, SLANG, SENTENCE }

/**
 * Plays English pronunciation through Media3 ExoPlayer, trying in order:
 * 1. The natural-voice MP3 bundled in the app, as its own file or inside the [ClipPack]. Works offline.
 * 2. A human recording: the entry's audioUrl, or the Free Dictionary API for single words.
 *    Downloads are cached, so they also replay offline; network fetches are skipped when offline.
 * 3. The device's offline English text-to-speech, always labelled as such.
 *
 * The player and the speech engine are heavy, so each is created when it is first needed, at most once,
 * and given back by [release]. Playing again after that creates them anew.
 */
class AudioPronunciationManager internal constructor(
    private val assetExists: (String) -> Boolean,
    private val findPackedClip: (String) -> ByteArray?,
    private val downloadDirectUrl: suspend (url: String, key: String) -> File?,
    private val getCachedWordAudio: suspend (word: String) -> CachedWordAudio?,
    private val fetchOrGetCachedWordAudio: suspend (word: String) -> CachedWordAudio?,
    private val getCachedSentenceAudio: suspend (sentence: String) -> CachedSentenceAudio? = { null },
    private val fetchOrGetCachedSentenceAudio: suspend (sentence: String) -> CachedSentenceAudio? = { null },
    private val playAssetUri: (path: String, speechRate: Float) -> Unit,
    private val playPackedClip: (mp3: ByteArray, speechRate: Float) -> Unit,
    private val playFileUri: (file: File, speechRate: Float) -> Unit,
    private val stopMediaPlayer: () -> Unit,
    private val releaseMediaPlayer: () -> Unit,
    private val createSpeechFallback: (onFinished: (String?) -> Unit, onError: (String?) -> Unit) -> SpeechFallback,
    private val isOnline: () -> Boolean = { true },
    private val cloudSentenceTimeoutMs: Long = DEFAULT_CLOUD_SENTENCE_TIMEOUT_MS,
    private val cloudSentenceFailure: () -> CloudSentenceFailure? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private var robotVoice: SpeechFallback? = null
    private var activeJob: Job? = null
    private var playbackToken: Long = 0L

    private val _playbackState = MutableStateFlow<AudioPlaybackState>(AudioPlaybackState.Idle)
    val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

    companion object {
        /**
         * Gemini TTS usually answers in 2–8 s, but long sentences or a cold model can take 20 s+. The client's own
         * HTTP timeouts end hopeless requests; this only guards against a hang, so it must not cut good ones short.
         */
        const val DEFAULT_CLOUD_SENTENCE_TIMEOUT_MS = 45_000L

        private class ExoPlayerHolder(
            private val appContext: Context,
            private val onEnded: () -> Unit,
            private val onError: () -> Unit
        ) {
            private var player: ExoPlayer? = null

            private val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) onEnded()
                }

                override fun onPlayerError(error: PlaybackException) = onError()
            }

            private fun getOrCreate(): ExoPlayer =
                player ?: ExoPlayer.Builder(appContext).build().also {
                    it.addListener(listener)
                    player = it
                }

            fun playUri(uri: Uri, speechRate: Float) = start(speechRate) {
                setMediaItem(MediaItem.fromUri(uri))
            }

            @OptIn(UnstableApi::class)
            fun playClip(mp3: ByteArray, speechRate: Float) {
                val source = ProgressiveMediaSource.Factory { ByteArrayDataSource(mp3) }
                    .createMediaSource(MediaItem.fromUri(Uri.EMPTY))
                start(speechRate) { setMediaSource(source) }
            }

            private fun start(speechRate: Float, load: ExoPlayer.() -> Unit) {
                getOrCreate().run {
                    stop()
                    load()
                    playbackParameters = PlaybackParameters(speechRate)
                    prepare()
                    playWhenReady = true
                }
            }

            fun stop() {
                player?.stop()
            }

            fun release() {
                player?.release()
                player = null
            }
        }
    }

    constructor(
        context: Context,
        isOnline: () -> Boolean = { true },
        geminiApiKeyProvider: () -> String = { "" }
    ) : this(
        appContext = context.applicationContext,
        isOnline = isOnline,
        geminiApiKeyProvider = geminiApiKeyProvider
    )

    private constructor(
        appContext: Context,
        isOnline: () -> Boolean,
        geminiApiKeyProvider: () -> String,
        clipPack: ClipPack = ClipPack(appContext.assets),
        dictionaryClient: Lazy<FreeDictionaryClient> = lazy { FreeDictionaryClient(appContext) },
        cloudSentenceClient: Lazy<CloudSentenceAudioClient> = lazy {
            CloudSentenceAudioClient(appContext, geminiApiKeyProvider)
        },
        stateRef: Array<AudioPronunciationManager?> = arrayOfNulls(1),
        exoHolder: ExoPlayerHolder = ExoPlayerHolder(
            appContext = appContext,
            onEnded = { stateRef[0]?.onMediaEnded() },
            onError = { stateRef[0]?.onMediaError() }
        )
    ) : this(
        assetExists = { path ->
            try {
                appContext.assets.open(path).close()
                true
            } catch (_: IOException) {
                false
            }
        },
        findPackedClip = { text ->
            try {
                clipPack.find(text)
            } catch (_: IOException) {
                null
            }
        },
        downloadDirectUrl = { url, key -> dictionaryClient.value.downloadDirectUrl(url, key) },
        getCachedWordAudio = { word -> dictionaryClient.value.getCachedWordAudio(word) },
        fetchOrGetCachedWordAudio = { word -> dictionaryClient.value.fetchOrGetCachedWordAudio(word) },
        getCachedSentenceAudio = { sentence -> cloudSentenceClient.value.getCachedSentenceAudio(sentence) },
        fetchOrGetCachedSentenceAudio = { sentence -> cloudSentenceClient.value.fetchOrGetCachedSentenceAudio(sentence) },
        cloudSentenceFailure = {
            if (cloudSentenceClient.isInitialized()) cloudSentenceClient.value.lastFailure else null
        },
        playAssetUri = { path, rate -> exoHolder.playUri(Uri.parse("asset:///$path"), rate) },
        playPackedClip = { mp3, rate -> exoHolder.playClip(mp3, rate) },
        playFileUri = { file, rate -> exoHolder.playUri(Uri.fromFile(file), rate) },
        stopMediaPlayer = exoHolder::stop,
        releaseMediaPlayer = exoHolder::release,
        createSpeechFallback = { onFinished, onFailed ->
            RobotVoice(appContext, onFinished = onFinished, onFailed = onFailed, isOnline = isOnline)
        },
        isOnline = isOnline
    ) {
        stateRef[0] = this
    }

    internal fun onMediaEnded() {
        _playbackState.value = AudioPlaybackState.Idle
    }

    internal fun onMediaError() {
        val activeKey = (_playbackState.value as? AudioPlaybackState.Playing)?.key
            ?: (_playbackState.value as? AudioPlaybackState.Loading)?.key
            ?: ""
        _playbackState.value = AudioPlaybackState.Error(
            key = activeKey,
            message = "Audio playback interrupted. Tap to retry."
        )
    }

    /**
     * Speech callbacks arrive late on a background thread, so only clear the state if the clip that
     * finished is still the current one. Otherwise it would reset a clip the user just switched to.
     */
    private fun finishUtterance(utteranceId: String?) {
        _playbackState.update { current ->
            if (current is AudioPlaybackState.Playing && current.key == utteranceId) {
                AudioPlaybackState.Idle
            } else {
                current
            }
        }
    }

    private fun failUtterance(utteranceId: String?) {
        _playbackState.update { current ->
            if (current is AudioPlaybackState.Playing && current.key == utteranceId) {
                AudioPlaybackState.Error(
                    key = current.key,
                    message = "Device voice playback failed. Tap to retry."
                )
            } else {
                current
            }
        }
    }

    fun play(
        key: String,
        text: String,
        kind: AudioClipKind,
        audioAsset: String? = null,
        audioUrl: String? = null,
        speechRate: Float = 1.0f
    ) {
        val current = _playbackState.value
        if ((current is AudioPlaybackState.Playing && current.key == key) ||
            (current is AudioPlaybackState.Loading && current.key == key)
        ) {
            stop()
            return
        }

        stop()
        val token = ++playbackToken
        _playbackState.value = AudioPlaybackState.Loading(key)

        activeJob = scope.launch {
            try {
                if (audioAsset != null && withContext(ioDispatcher) { assetExists(audioAsset) }) {
                    if (token != playbackToken) return@launch
                    _playbackState.value = AudioPlaybackState.Playing(key = key, sourceLabel = "Natural voice")
                    playAssetUri(audioAsset, speechRate)
                    return@launch
                }

                val packed = withContext(ioDispatcher) { findPackedClip(text) }
                if (packed != null) {
                    if (token != playbackToken) return@launch
                    _playbackState.value = AudioPlaybackState.Playing(key = key, sourceLabel = "Natural voice")
                    playPackedClip(packed, speechRate)
                    return@launch
                }

                val online = isOnline()
                if (!audioUrl.isNullOrBlank() && online) {
                    val file = withContext(ioDispatcher) { downloadDirectUrl(audioUrl, key) }
                    if (file != null) {
                        if (token != playbackToken) return@launch
                        _playbackState.value = AudioPlaybackState.Playing(key = key, sourceLabel = "Human recording")
                        playFileUri(file, speechRate)
                        return@launch
                    }
                }

                val singleWord = extractSingleWord(text, allowSlashSplit = kind == AudioClipKind.WORD)
                val wordAudio = singleWord?.let { word ->
                    withContext(ioDispatcher) {
                        if (online) fetchOrGetCachedWordAudio(word) else getCachedWordAudio(word)
                    }
                }
                if (wordAudio != null) {
                    if (token != playbackToken) return@launch
                    _playbackState.value = AudioPlaybackState.Playing(
                        key = key,
                        sourceLabel = "${wordAudio.accent} human recording · Free Dictionary"
                    )
                    playFileUri(wordAudio.file, speechRate)
                    return@launch
                }

                var fallbackReason: String? = null
                if (kind != AudioClipKind.WORD) {
                    var timedOut = false
                    val cachedSentence = withContext(ioDispatcher) {
                        try {
                            getCachedSentenceAudio(text)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                    val sentenceAudio = cachedSentence ?: if (online) {
                        val fetched = withTimeoutOrNull(cloudSentenceTimeoutMs) {
                            withContext(ioDispatcher) {
                                try {
                                    Result.success(fetchOrGetCachedSentenceAudio(text))
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    Result.success<CachedSentenceAudio?>(null)
                                }
                            }
                        }
                        if (fetched == null && token == playbackToken) {
                            timedOut = true
                        }
                        fetched?.getOrNull()
                    } else {
                        null
                    }
                    if (token != playbackToken) return@launch
                    if (sentenceAudio != null) {
                        _playbackState.value = AudioPlaybackState.Playing(
                            key = key,
                            sourceLabel = if (sentenceAudio.fromCache) "Natural voice · Cached" else "Natural voice · Cloud"
                        )
                        playFileUri(sentenceAudio.file, speechRate)
                        return@launch
                    }
                    if (online) {
                        fallbackReason = if (timedOut) "Gemini voice timed out" else describeCloudFailure(cloudSentenceFailure())
                    }
                }

                playRobotVoice(token, key, text, speechRate, fallbackReason)
            } catch (e: CancellationException) {
                // The user stopped or switched clips: not an error, and the state is already theirs.
                throw e
            } catch (_: Exception) {
                if (token != playbackToken) return@launch
                _playbackState.value = AudioPlaybackState.Error(
                    key = key,
                    message = "Unable to load audio. Check your connection."
                )
            }
        }
    }

    private fun describeCloudFailure(failure: CloudSentenceFailure?): String? = when (failure) {
        null -> null
        is CloudSentenceFailure.QuotaExhausted -> {
            val hours = ((failure.resetAtMillis - clock()).coerceAtLeast(0L) + 3_599_999L) / 3_600_000L
            if (hours <= 1L) {
                "Gemini free voice limit reached · retry within the hour"
            } else {
                "Gemini free voice limit reached · resets in ~$hours h"
            }
        }
        CloudSentenceFailure.InvalidKey -> "Gemini voice needs a valid API key"
        CloudSentenceFailure.Network -> "Gemini voice unreachable"
        CloudSentenceFailure.Unavailable -> "Gemini voice unavailable"
    }

    private suspend fun playRobotVoice(
        token: Long,
        key: String,
        text: String,
        speechRate: Float,
        fallbackReason: String? = null
    ) {
        if (token != playbackToken) return
        val voice = robotVoice ?: createSpeechFallback(::finishUtterance, ::failUtterance).also { robotVoice = it }
        if (!voice.awaitReady()) {
            if (token != playbackToken) return
            _playbackState.value = AudioPlaybackState.Error(
                key = key,
                message = "No offline English voice available on this device."
            )
            return
        }
        if (token != playbackToken) return
        _playbackState.value = AudioPlaybackState.Playing(
            key = key,
            sourceLabel = fallbackReason?.let { "Device voice · $it" } ?: "Robotic device voice · offline fallback",
            isRobotVoice = true
        )
        if (!voice.speak(key, text, speechRate)) {
            if (token != playbackToken) return
            _playbackState.value = AudioPlaybackState.Error(
                key = key,
                message = "Device voice playback failed. Tap to retry."
            )
        }
    }

    private fun extractSingleWord(text: String, allowSlashSplit: Boolean): String? {
        val singleWordRegex = Regex("^[a-zA-Z][a-zA-Z'-]{1,28}$")
        val trimmed = text.trim()
        if (singleWordRegex.matches(trimmed)) return trimmed.lowercase()
        if (allowSlashSplit && trimmed.contains("/")) {
            return trimmed.split("/")
                .map { it.trim() }
                .firstOrNull { singleWordRegex.matches(it) }
                ?.lowercase()
        }
        return null
    }

    fun stop() {
        playbackToken++
        activeJob?.cancel()
        activeJob = null
        stopMediaPlayer()
        robotVoice?.stop()
        _playbackState.value = AudioPlaybackState.Idle
    }

    /** Frees the player and the speech engine, for as long as nothing is played. */
    fun release() {
        stop()
        releaseMediaPlayer()
        robotVoice?.shutdown()
        robotVoice = null
    }

    /** For when this object itself is no longer needed. */
    fun close() {
        release()
        scope.cancel()
    }
}
