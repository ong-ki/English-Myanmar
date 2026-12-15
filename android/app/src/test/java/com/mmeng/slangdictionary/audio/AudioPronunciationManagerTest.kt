package com.mmeng.slangdictionary.audio

import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class AudioPronunciationManagerTest {

    private class FakeSpeechFallback(
        var ready: Boolean = true,
        var speakResult: Boolean = true,
        val onFinished: (String?) -> Unit,
        val onError: (String?) -> Unit
    ) : SpeechFallback {
        val spoken = mutableListOf<Triple<String, String, Float>>()
        var stopCount = 0
        var shutdownCount = 0

        override suspend fun awaitReady(): Boolean = ready

        override fun speak(key: String, text: String, speechRate: Float): Boolean {
            spoken.add(Triple(key, text, speechRate))
            return speakResult
        }

        override fun stop() {
            stopCount++
        }

        override fun shutdown() {
            shutdownCount++
        }
    }

    private fun manager(
        packedClips: Map<String, ByteArray> = emptyMap(),
        cachedWord: CachedWordAudio? = null,
        online: Boolean = false,
        ttsReady: Boolean = true,
        ttsSpeakOk: Boolean = true,
        onNetworkCall: () -> Unit = {},
        onPackedPlayed: (ByteArray, Float) -> Unit = { _, _ -> },
        onFilePlayed: (File, Float) -> Unit = { _, _ -> },
        onMediaStopped: () -> Unit = {},
        onMediaReleased: () -> Unit = {},
        onTtsCreated: (FakeSpeechFallback) -> Unit = {}
    ): AudioPronunciationManager = AudioPronunciationManager(
        assetExists = { false },
        findPackedClip = { packedClips[it] },
        downloadDirectUrl = { _, _ ->
            onNetworkCall()
            null
        },
        getCachedWordAudio = { cachedWord },
        fetchOrGetCachedWordAudio = {
            onNetworkCall()
            cachedWord
        },
        playAssetUri = { _, _ -> },
        playPackedClip = onPackedPlayed,
        playFileUri = onFilePlayed,
        stopMediaPlayer = onMediaStopped,
        releaseMediaPlayer = onMediaReleased,
        createSpeechFallback = { onFinished, onError ->
            FakeSpeechFallback(ttsReady, ttsSpeakOk, onFinished, onError).also(onTtsCreated)
        },
        isOnline = { online },
        mainDispatcher = Dispatchers.Unconfined,
        ioDispatcher = Dispatchers.Unconfined
    )

    @Test
    fun `uses audio_pack first and never initializes TTS when clip exists`() {
        val clip = byteArrayOf(1, 2, 3)
        var playedBytes: ByteArray? = null
        var playedRate = 0f
        var ttsCreated = false
        val audio = manager(
            packedClips = mapOf("hello" to clip),
            onPackedPlayed = { bytes, rate ->
                playedBytes = bytes
                playedRate = rate
            },
            onTtsCreated = { ttsCreated = true }
        )

        audio.play(key = "word-1", text = "hello", kind = AudioClipKind.WORD, speechRate = 0.75f)

        assertEquals(AudioPlaybackState.Playing("word-1", "Natural voice", isRobotVoice = false), audio.playbackState.value)
        assertTrue(clip.contentEquals(playedBytes))
        assertEquals(0.75f, playedRate)
        assertFalse(ttsCreated)
        audio.close()
    }

    @Test
    fun `falls back to offline TTS when audio_pack has no entry and skips network when offline`() {
        var networkCalls = 0
        lateinit var tts: FakeSpeechFallback
        val audio = manager(
            online = false,
            onNetworkCall = { networkCalls++ },
            onTtsCreated = { tts = it }
        )

        audio.play(key = "word-2", text = "serendipity", kind = AudioClipKind.WORD, speechRate = 0.75f)

        assertEquals(0, networkCalls)
        val state = audio.playbackState.value as AudioPlaybackState.Playing
        assertEquals("word-2", state.key)
        assertTrue(state.isRobotVoice)
        assertEquals(listOf(Triple("word-2", "serendipity", 0.75f)), tts.spoken)

        tts.onFinished("word-2")
        assertEquals(AudioPlaybackState.Idle, audio.playbackState.value)
        audio.close()
    }

    @Test
    fun `stale utterance completion does not clear a newer clip`() {
        lateinit var tts: FakeSpeechFallback
        val audio = manager(onTtsCreated = { tts = it })

        audio.play(key = "word-1", text = "alpha", kind = AudioClipKind.WORD)
        audio.play(key = "word-2", text = "beta", kind = AudioClipKind.WORD)

        tts.onFinished("word-1")
        val state = audio.playbackState.value as AudioPlaybackState.Playing
        assertEquals("word-2", state.key)

        tts.onFinished("word-2")
        assertEquals(AudioPlaybackState.Idle, audio.playbackState.value)
        audio.close()
    }

    @Test
    fun `reports error gracefully when no English TTS engine or voice is available`() {
        val audio = manager(ttsReady = false)

        audio.play(key = "word-3", text = "unrecorded", kind = AudioClipKind.WORD)

        val state = audio.playbackState.value
        assertTrue(state is AudioPlaybackState.Error)
        assertEquals("word-3", (state as AudioPlaybackState.Error).key)
        audio.close()
    }

    @Test
    fun `reports error when TTS speak fails or fires utterance error`() {
        val failingSpeak = manager(ttsSpeakOk = false)
        failingSpeak.play(key = "word-4", text = "hello", kind = AudioClipKind.WORD)
        assertTrue(failingSpeak.playbackState.value is AudioPlaybackState.Error)
        failingSpeak.close()

        lateinit var tts: FakeSpeechFallback
        val failingCallback = manager(onTtsCreated = { tts = it })
        failingCallback.play(key = "word-5", text = "hello", kind = AudioClipKind.WORD)
        tts.onError("word-5")
        val err = failingCallback.playbackState.value as AudioPlaybackState.Error
        assertEquals("word-5", err.key)
        failingCallback.close()
    }

    @Test
    fun `toggles off on second tap and shuts down TTS on release`() {
        val created = mutableListOf<FakeSpeechFallback>()
        var releasedMedia = 0
        val audio = manager(
            onMediaReleased = { releasedMedia++ },
            onTtsCreated = { created.add(it) }
        )

        audio.play(key = "word-6", text = "hello", kind = AudioClipKind.WORD)
        assertEquals(1, created.size)
        assertTrue(audio.playbackState.value is AudioPlaybackState.Playing)

        // Tapping same key stops playback.
        audio.play(key = "word-6", text = "hello", kind = AudioClipKind.WORD)
        assertEquals(AudioPlaybackState.Idle, audio.playbackState.value)
        assertEquals(1, created[0].stopCount)

        // release() shuts down TTS and releases ExoPlayer; next play lazily creates a new TTS instance.
        audio.release()
        assertEquals(1, created[0].shutdownCount)
        assertEquals(1, releasedMedia)

        audio.play(key = "word-7", text = "world", kind = AudioClipKind.WORD)
        assertEquals(2, created.size)
        audio.close()
        assertEquals(1, created[1].shutdownCount)
    }

    @Test
    fun `clip pack returns null cleanly when audio_pack index is absent`() {
        val missingPack = ClipPack(
            readIndex = { throw IOException("audio_pack/index.bin missing") },
            readPack = { _, _, _ -> error("should not be called") }
        )
        assertNull(missingPack.find("hello"))
        assertNull(missingPack.find("world"))
    }
}
