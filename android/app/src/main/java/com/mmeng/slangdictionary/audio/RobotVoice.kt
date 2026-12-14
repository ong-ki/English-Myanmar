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

/** The phone's own text-to-speech. [onFinished] gets the key of each text, on a background thread. */
internal class RobotVoice(context: Context, private val onFinished: (key: String?) -> Unit) {

    private val started = CompletableDeferred<Boolean>()
    private val engine = TextToSpeech(context) { status -> started.complete(status == TextToSpeech.SUCCESS) }
    private var isSetUp = false

    /** Waits until the engine has started; false if the phone has none. */
    suspend fun awaitReady(): Boolean {
        if (withTimeoutOrNull(START_TIMEOUT_MS) { started.await() } != true) return false
        if (!isSetUp) {
            // Listing the voices asks another app and can take a while.
            withContext(Dispatchers.IO) { setUp() }
            isSetUp = true
        }
        return true
    }

    private fun setUp() {
        engine.language = Locale.US
        engine.voices?.filter { it.locale.language == "en" }?.maxByOrNull(::score)?.let { engine.voice = it }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = onFinished(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = onFinished(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = onFinished(utteranceId)
        })
    }

    private fun score(voice: Voice): Int {
        var score = 0
        // The recordings are a male voice, so prefer one here as well.
        if (MALE_VOICES.any { it in voice.name }) score += 50
        if (voice.quality >= Voice.QUALITY_HIGH) score += 40
        if (voice.isNetworkConnectionRequired) score += 20
        if (voice.locale == Locale.US) score += 15
        if (voice.locale == Locale.UK) score += 10
        return score
    }

    fun speak(key: String, text: String, speechRate: Float) {
        engine.setSpeechRate(speechRate)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, key)
    }

    fun stop() {
        engine.stop()
    }

    fun shutdown() = engine.shutdown()
}
