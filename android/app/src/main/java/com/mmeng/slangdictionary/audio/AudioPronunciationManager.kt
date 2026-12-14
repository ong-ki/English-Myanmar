package com.mmeng.slangdictionary.audio

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CancellationException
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
import java.io.File
import java.util.Locale

sealed interface AudioPlaybackState {
    data object Idle : AudioPlaybackState
    data class Loading(val key: String) : AudioPlaybackState
    data class Playing(
        val key: String,
        val sourceLabel: String,
        val isOfflineFallback: Boolean = false
    ) : AudioPlaybackState
    data class Error(val key: String, val message: String) : AudioPlaybackState
}

enum class AudioClipKind { WORD, SLANG, SENTENCE }

/**
 * Natural human-sounding pronunciation manager powered by Media3 ExoPlayer:
 * 1. Direct human audioUrl (cached locally)
 * 2. Audio already saved on the device, human recording first, then neural. Needs no network.
 * 3. Single English words via Free Dictionary API (US/UK MP3 cached in cacheDir for offline replay)
 * 4. Practical sentences & slang phrases via pluggable Neural VoiceProvider (ElevenLabs / Google Neural2)
 * 5. Device text-to-speech when nothing above is available
 */
class AudioPronunciationManager(
    context: Context,
    private val voiceProvider: VoiceProvider
) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dictionaryClient = FreeDictionaryClient(appContext)
    private val neuralCacheDir = File(appContext.cacheDir, "pronunciation_neural").apply { mkdirs() }

    private val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext).build()
    private var fallbackTts: TextToSpeech? = TextToSpeech(appContext, this)
    private var fallbackReady = false
    private var activeJob: Job? = null

    private val _playbackState = MutableStateFlow<AudioPlaybackState>(AudioPlaybackState.Idle)
    val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    _playbackState.value = AudioPlaybackState.Idle
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val activeKey = (_playbackState.value as? AudioPlaybackState.Playing)?.key
                    ?: (_playbackState.value as? AudioPlaybackState.Loading)?.key
                    ?: ""
                _playbackState.value = AudioPlaybackState.Error(
                    key = activeKey,
                    message = "Audio playback interrupted. Tap to retry."
                )
            }
        })
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = fallbackTts ?: return
            engine.language = Locale.US
            // Prefer highest-quality enhanced / network English voice when fallback is needed
            val bestVoice = engine.voices
                ?.filter { it.locale.language == "en" }
                ?.maxByOrNull { voice ->
                    var score = 0
                    if (voice.quality >= android.speech.tts.Voice.QUALITY_HIGH) score += 40
                    if (voice.isNetworkConnectionRequired) score += 20
                    if (voice.locale == Locale.US) score += 15
                    if (voice.locale == Locale.UK) score += 10
                    score
                }
            if (bestVoice != null) {
                engine.voice = bestVoice
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) = finishUtterance(utteranceId)
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = finishUtterance(utteranceId)
                override fun onError(utteranceId: String?, errorCode: Int) = finishUtterance(utteranceId)
            })
            fallbackReady = true
        }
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

    fun play(
        key: String,
        text: String,
        kind: AudioClipKind,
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
        _playbackState.value = AudioPlaybackState.Loading(key)

        activeJob = scope.launch {
            try {
                // 1. Optional direct human MP3 URL attached to DictionaryEntry
                if (!audioUrl.isNullOrBlank()) {
                    val file = dictionaryClient.downloadDirectUrl(audioUrl, key)
                    if (file != null) {
                        playLocalFile(key, file, speechRate, "Human MP3")
                        return@launch
                    }
                }

                // 2. Anything already saved on the device, before any network access
                val singleWord = extractSingleWord(text, allowSlashSplit = kind == AudioClipKind.WORD)
                val cachedWord = singleWord?.let { dictionaryClient.getCachedWordAudio(it) }
                if (cachedWord != null) {
                    playLocalFile(key, cachedWord.file, speechRate, "Cached ${cachedWord.accent} MP3")
                    return@launch
                }
                val cachedNeural = voiceProvider.getCachedFile(text, neuralCacheDir)
                if (cachedNeural != null) {
                    playLocalFile(key, cachedNeural, speechRate, "Cached ${voiceProvider.displayName}")
                    return@launch
                }

                // 3. Single English word via Free Dictionary API
                if (singleWord != null) {
                    val wordAudio = dictionaryClient.fetchOrGetCachedWordAudio(singleWord)
                    if (wordAudio != null) {
                        playLocalFile(key, wordAudio.file, speechRate, "${wordAudio.accent} human MP3")
                        return@launch
                    }
                }

                // 4. Practical sentences & slang phrases via pluggable Neural VoiceProvider
                if (voiceProvider.isConfigured() && isNetworkAvailable()) {
                    val neuralFile = voiceProvider.synthesizeToCacheFile(text, neuralCacheDir)
                    if (neuralFile != null) {
                        playLocalFile(key, neuralFile, speechRate, voiceProvider.displayName)
                        return@launch
                    }
                }

                // 5. Device voice
                playOfflineFallback(key, text, speechRate)
            } catch (e: CancellationException) {
                // The user stopped or switched clips: not an error, and the state is already theirs.
                throw e
            } catch (_: Exception) {
                _playbackState.value = AudioPlaybackState.Error(
                    key = key,
                    message = "Unable to load audio. Check your connection."
                )
            }
        }
    }

    private suspend fun playLocalFile(
        key: String,
        file: File,
        speechRate: Float,
        sourceLabel: String
    ) = withContext(Dispatchers.Main.immediate) {
        _playbackState.value = AudioPlaybackState.Playing(
            key = key,
            sourceLabel = sourceLabel,
            isOfflineFallback = false
        )
        exoPlayer.stop()
        exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        exoPlayer.playbackParameters = PlaybackParameters(speechRate)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    private fun playOfflineFallback(key: String, text: String, speechRate: Float) {
        if (!fallbackReady) {
            _playbackState.value = AudioPlaybackState.Error(
                key = key,
                message = "No cached audio available offline."
            )
            return
        }
        val label = if (isNetworkAvailable()) "Enhanced device voice" else "Offline voice fallback"
        _playbackState.value = AudioPlaybackState.Playing(
            key = key,
            sourceLabel = label,
            isOfflineFallback = true
        )
        fallbackTts?.setSpeechRate(speechRate)
        fallbackTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, key)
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

    private fun isNetworkAvailable(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun stop() {
        activeJob?.cancel()
        activeJob = null
        exoPlayer.stop()
        fallbackTts?.stop()
        _playbackState.value = AudioPlaybackState.Idle
    }

    fun release() {
        stop()
        scope.cancel()
        exoPlayer.release()
        fallbackTts?.shutdown()
        fallbackTts = null
    }
}
