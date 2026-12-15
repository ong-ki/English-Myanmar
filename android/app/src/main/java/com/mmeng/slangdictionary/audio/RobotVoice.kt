package com.mmeng.slangdictionary.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** Google's male English voices. Android itself does not say which voices are male. */
private val MALE_VOICES = listOf("en-us-x-iom", "en-us-x-iol", "en-us-x-tpd")

private const val START_TIMEOUT_MS = 5_000L

/** Offline text-to-speech fallback used when no bundled or cached recording is available. */
internal interface SpeechFallback {
    suspend fun awaitReady(): Boolean
    fun speak(key: String, text: String, speechRate: Float): Boolean
    fun stop()
    fun shutdown()
}

/** The phone's own text-to-speech. [onFinished] gets the key of each text, on a background thread. */
internal class RobotVoice(
    context: Context,
    private val onFinished: (key: String?) -> Unit,
    private val onFailed: (key: String?) -> Unit = onFinished
) : SpeechFallback {

    private val started = CompletableDeferred<Boolean>()
    private val engine: TextToSpeech? = try {
        TextToSpeech(context) { status -> started.complete(status == TextToSpeech.SUCCESS) }
    } catch (_: Throwable) {
        started.complete(false)
        null
    }
    private var isSetUp = false
    private var hasEnglishVoice = false
    private var isShutdown = false

    /** Waits until the engine has started and verified an English voice; false if unavailable. */
    override suspend fun awaitReady(): Boolean {
        if (isShutdown || engine == null) return false
        if (withTimeoutOrNull(START_TIMEOUT_MS) { started.await() } != true) return false
        if (!isSetUp) {
            // Listing the voices asks another app and can take a while.
            hasEnglishVoice = withContext(Dispatchers.IO) { setUp(engine) }
            isSetUp = true
        }
        return !isShutdown && hasEnglishVoice
    }

    private fun setUp(tts: TextToSpeech): Boolean {
        val usResult = runCatching { tts.setLanguage(Locale.US) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        var supported = usResult != TextToSpeech.LANG_MISSING_DATA && usResult != TextToSpeech.LANG_NOT_SUPPORTED
        if (!supported) {
            val enResult = runCatching { tts.setLanguage(Locale.ENGLISH) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            supported = enResult != TextToSpeech.LANG_MISSING_DATA && enResult != TextToSpeech.LANG_NOT_SUPPORTED
        }

        val englishVoices = runCatching {
            tts.voices.orEmpty().filter { it.locale?.language.equals("en", ignoreCase = true) }
        }.getOrDefault(emptyList())

        // Prefer offline voices so playback works cleanly without internet (e.g. GitHub clones without audio_pack).
        val chosen = englishVoices
            .filterNot { it.isNetworkConnectionRequired }
            .maxByOrNull(::score)
            ?: englishVoices.maxByOrNull(::score)

        if (chosen != null) {
            runCatching { tts.voice = chosen }
            supported = true
        }
        if (!supported) return false

        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = onFinished(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = onFinished(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = onFailed(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = onFailed(utteranceId)
        })
        return true
    }

    private fun score(voice: Voice): Int {
        var score = 0
        if (!voice.isNetworkConnectionRequired) score += 60
        // The recordings are a male voice, so prefer one here as well.
        if (MALE_VOICES.any { it in voice.name }) score += 50
        if (voice.quality >= Voice.QUALITY_HIGH) score += 40
        if (voice.locale == Locale.US) score += 15
        if (voice.locale == Locale.UK) score += 10
        return score
    }

    override fun speak(key: String, text: String, speechRate: Float): Boolean {
        val tts = engine ?: return false
        if (isShutdown) return false
        return try {
            tts.setSpeechRate(speechRate)
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, key) == TextToSpeech.SUCCESS
        } catch (_: Throwable) {
            false
        }
    }

    override fun stop() {
        if (isShutdown) return
        runCatching { engine?.stop() }
    }

    override fun shutdown() {
        if (isShutdown) return
        isShutdown = true
        runCatching { engine?.stop() }
        runCatching { engine?.shutdown() }
    }
}
