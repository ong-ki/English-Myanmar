package com.mmeng.slangdictionary.audio

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
        cachedSentence: CachedSentenceAudio? = null,
        fetchedSentence: CachedSentenceAudio? = null,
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
        getCachedSentenceAudio = { cachedSentence },
        fetchOrGetCachedSentenceAudio = {
            onNetworkCall()
            fetchedSentence ?: cachedSentence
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
    fun `sentence playback checks audio_pack first, then cloud natural voice, then offline TTS fallback`() {
        val packedClip = byteArrayOf(9, 8, 7)
        val cloudFile = File("cloud_sentence.wav")
        var networkCalls = 0
        var playedPacked = false
        var playedFile: File? = null
        var playedRate = 0f
        var ttsCreated = false

        // 1. Exact audio_pack match wins even when online.
        val packedManager = manager(
            packedClips = mapOf("Break a leg tonight!" to packedClip),
            fetchedSentence = CachedSentenceAudio(cloudFile, fromCache = false),
            online = true,
            onNetworkCall = { networkCalls++ },
            onPackedPlayed = { _, rate ->
                playedPacked = true
                playedRate = rate
            },
            onTtsCreated = { ttsCreated = true }
        )
        packedManager.play(
            key = "ai-sent-1",
            text = "Break a leg tonight!",
            kind = AudioClipKind.SENTENCE,
            speechRate = 0.75f
        )
        assertTrue(playedPacked)
        assertEquals(0.75f, playedRate)
        assertEquals(0, networkCalls)
        assertFalse(ttsCreated)
        packedManager.close()

        // 2. When not in audio_pack and online, uses cloud natural voice with speech rate & tap-to-stop.
        var mediaStopped = 0
        val cloudManager = manager(
            fetchedSentence = CachedSentenceAudio(cloudFile, fromCache = false),
            online = true,
            onNetworkCall = { networkCalls++ },
            onFilePlayed = { file, rate ->
                playedFile = file
                playedRate = rate
            },
            onMediaStopped = { mediaStopped++ },
            onTtsCreated = { ttsCreated = true }
        )
        cloudManager.play(
            key = "ai-sent-2",
            text = "She runs a bakery downtown.",
            kind = AudioClipKind.SENTENCE,
            speechRate = 0.75f
        )
        assertEquals(1, networkCalls)
        assertEquals(cloudFile, playedFile)
        assertEquals(0.75f, playedRate)
        assertEquals(
            AudioPlaybackState.Playing("ai-sent-2", "Natural voice · Cloud", isRobotVoice = false),
            cloudManager.playbackState.value
        )
        assertFalse(ttsCreated)
        // Tap same key to stop.
        cloudManager.play(key = "ai-sent-2", text = "She runs a bakery downtown.", kind = AudioClipKind.SENTENCE)
        assertEquals(AudioPlaybackState.Idle, cloudManager.playbackState.value)
        assertTrue(mediaStopped > 0)
        cloudManager.close()

        // 3. Cached cloud sentence replays offline with zero network calls.
        val offlineCachedManager = manager(
            cachedSentence = CachedSentenceAudio(cloudFile, fromCache = true),
            online = false,
            onNetworkCall = { networkCalls++ },
            onFilePlayed = { file, _ -> playedFile = file },
            onTtsCreated = { ttsCreated = true }
        )
        offlineCachedManager.play(
            key = "ai-sent-3",
            text = "She runs a bakery downtown.",
            kind = AudioClipKind.SENTENCE
        )
        assertEquals(1, networkCalls)
        assertEquals(
            AudioPlaybackState.Playing("ai-sent-3", "Natural voice · Cached", isRobotVoice = false),
            offlineCachedManager.playbackState.value
        )
        assertFalse(ttsCreated)
        offlineCachedManager.close()

        // 4. When cloud returns null (e.g. no key / 429 / offline uncached), falls back to offline TTS.
        lateinit var tts: FakeSpeechFallback
        val fallbackManager = manager(
            online = true,
            fetchedSentence = null,
            onTtsCreated = { tts = it }
        )
        fallbackManager.play(
            key = "ai-sent-4",
            text = "That makes total sense.",
            kind = AudioClipKind.SENTENCE,
            speechRate = 0.75f
        )
        val state = fallbackManager.playbackState.value as AudioPlaybackState.Playing
        assertTrue(state.isRobotVoice)
        assertEquals(listOf(Triple("ai-sent-4", "That makes total sense.", 0.75f)), tts.spoken)
        fallbackManager.close()
    }

    @Test
    fun `slow cloud sentence audio times out promptly to offline TTS without overlapping playback`() = runBlocking {
        var filePlayedCount = 0
        lateinit var tts: FakeSpeechFallback
        val audio = AudioPronunciationManager(
            assetExists = { false },
            findPackedClip = { null },
            downloadDirectUrl = { _, _ -> null },
            getCachedWordAudio = { null },
            fetchOrGetCachedWordAudio = { null },
            getCachedSentenceAudio = { null },
            fetchOrGetCachedSentenceAudio = {
                delay(500L)
                CachedSentenceAudio(File("late_cloud.wav"), fromCache = false)
            },
            playAssetUri = { _, _ -> },
            playPackedClip = { _, _ -> },
            playFileUri = { _, _ -> filePlayedCount++ },
            stopMediaPlayer = {},
            releaseMediaPlayer = {},
            createSpeechFallback = { onFinished, onError ->
                FakeSpeechFallback(true, true, onFinished, onError).also { tts = it }
            },
            isOnline = { true },
            cloudSentenceTimeoutMs = 40L,
            mainDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Default
        )

        audio.play(
            key = "slow-sent-1",
            text = "They will detain anyone causing trouble.",
            kind = AudioClipKind.SENTENCE,
            speechRate = 0.75f
        )

        val state = withTimeout(1_000L) {
            audio.playbackState.first { it is AudioPlaybackState.Playing }
        } as AudioPlaybackState.Playing
        assertEquals("slow-sent-1", state.key)
        assertTrue(state.isRobotVoice)
        assertEquals(0, filePlayedCount)

        // Wait past the slow cloud delay; verify TTS spoke and no cloud file ever interrupted or overlapped.
        delay(550L)
        assertEquals(1, tts.spoken.size)
        assertEquals(0.75f, tts.spoken.first().third)
        assertEquals(0, filePlayedCount)
        audio.close()
    }

    @Test
    fun `stopping while cloud sentence audio is in flight prevents late response from playing`() = runBlocking {
        val gate = CompletableDeferred<CachedSentenceAudio?>()
        var filePlayedCount = 0
        val audio = AudioPronunciationManager(
            assetExists = { false },
            findPackedClip = { null },
            downloadDirectUrl = { _, _ -> null },
            getCachedWordAudio = { null },
            fetchOrGetCachedWordAudio = { null },
            getCachedSentenceAudio = { null },
            fetchOrGetCachedSentenceAudio = { gate.await() },
            playAssetUri = { _, _ -> },
            playPackedClip = { _, _ -> },
            playFileUri = { _, _ -> filePlayedCount++ },
            stopMediaPlayer = {},
            releaseMediaPlayer = {},
            createSpeechFallback = { onFinished, onError -> FakeSpeechFallback(true, true, onFinished, onError) },
            isOnline = { true },
            cloudSentenceTimeoutMs = 2_000L,
            mainDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Default
        )

        audio.play(key = "cancel-sent-1", text = "Police detained the suspect.", kind = AudioClipKind.SENTENCE)
        audio.stop()
        gate.complete(CachedSentenceAudio(File("late_after_stop.wav"), fromCache = false))
        delay(50L)

        assertEquals(AudioPlaybackState.Idle, audio.playbackState.value)
        assertEquals(0, filePlayedCount)
        audio.close()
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
