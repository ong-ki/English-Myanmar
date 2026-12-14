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
 *    Downloads are cached, so they also replay offline.
 * 3. The device's robotic text-to-speech, always labelled as such.
 *
 * The player and the speech engine are heavy, so each is created when it is first needed, at most once,
 * and given back by [release]. Playing again after that creates them anew.
 */
class AudioPronunciationManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clipPack = ClipPack(appContext.assets)
    private val dictionaryClient by lazy { FreeDictionaryClient(appContext) }

    private var player: ExoPlayer? = null
    private var robotVoice: RobotVoice? = null
    private var activeJob: Job? = null

    private val _playbackState = MutableStateFlow<AudioPlaybackState>(AudioPlaybackState.Idle)
    val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

    private val playerListener = object : Player.Listener {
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
    }

    private fun player(): ExoPlayer =
        player ?: ExoPlayer.Builder(appContext).build().also {
            it.addListener(playerListener)
            player = it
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
        _playbackState.value = AudioPlaybackState.Loading(key)

        activeJob = scope.launch {
            try {
                if (audioAsset != null && assetExists(audioAsset)) {
                    playUri(key, Uri.parse("asset:///$audioAsset"), speechRate, "Natural voice")
                    return@launch
                }

                val packed = withContext(Dispatchers.IO) { findPackedClip(text) }
                if (packed != null) {
                    playClip(key, packed, speechRate)
                    return@launch
                }

                if (!audioUrl.isNullOrBlank()) {
                    val file = withContext(Dispatchers.IO) { dictionaryClient }.downloadDirectUrl(audioUrl, key)
                    if (file != null) {
                        playUri(key, Uri.fromFile(file), speechRate, "Human recording")
                        return@launch
                    }
                }

                val singleWord = extractSingleWord(text, allowSlashSplit = kind == AudioClipKind.WORD)
                val wordAudio = singleWord?.let { withContext(Dispatchers.IO) { dictionaryClient }.fetchOrGetCachedWordAudio(it) }
                if (wordAudio != null) {
                    playUri(
                        key,
                        Uri.fromFile(wordAudio.file),
                        speechRate,
                        "${wordAudio.accent} human recording · Free Dictionary"
                    )
                    return@launch
                }

                playRobotVoice(key, text, speechRate)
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

    private suspend fun assetExists(path: String): Boolean = withContext(Dispatchers.IO) {
        try {
            appContext.assets.open(path).close()
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun findPackedClip(text: String): ByteArray? = try {
        clipPack.find(text)
    } catch (_: IOException) {
        null
    }

    private fun playUri(key: String, uri: Uri, speechRate: Float, sourceLabel: String) {
        start(key, speechRate, sourceLabel) { setMediaItem(MediaItem.fromUri(uri)) }
    }

    @OptIn(UnstableApi::class)
    private fun playClip(key: String, mp3: ByteArray, speechRate: Float) {
        val source = ProgressiveMediaSource.Factory { ByteArrayDataSource(mp3) }
            .createMediaSource(MediaItem.fromUri(Uri.EMPTY))
        start(key, speechRate, "Natural voice") { setMediaSource(source) }
    }

    private fun start(key: String, speechRate: Float, sourceLabel: String, load: ExoPlayer.() -> Unit) {
        _playbackState.value = AudioPlaybackState.Playing(key = key, sourceLabel = sourceLabel)
        player().run {
            stop()
            load()
            playbackParameters = PlaybackParameters(speechRate)
            prepare()
            playWhenReady = true
        }
    }

    private suspend fun playRobotVoice(key: String, text: String, speechRate: Float) {
        val voice = robotVoice ?: RobotVoice(appContext, onFinished = ::finishUtterance).also { robotVoice = it }
        if (!voice.awaitReady()) {
            _playbackState.value = AudioPlaybackState.Error(
                key = key,
                message = "No recording available for this yet."
            )
            return
        }
        _playbackState.value = AudioPlaybackState.Playing(
            key = key,
            sourceLabel = "Robotic device voice · no natural recording available",
            isRobotVoice = true
        )
        voice.speak(key, text, speechRate)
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
        activeJob?.cancel()
        activeJob = null
        player?.stop()
        robotVoice?.stop()
        _playbackState.value = AudioPlaybackState.Idle
    }

    /** Frees the player and the speech engine, for as long as nothing is played. */
    fun release() {
        stop()
        player?.release()
        player = null
        robotVoice?.shutdown()
        robotVoice = null
    }

    /** For when this object itself is no longer needed. */
    fun close() {
        release()
        scope.cancel()
    }
}
