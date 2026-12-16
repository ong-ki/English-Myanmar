package com.mmeng.slangdictionary.audio

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

private const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"

/**
 * Male English voices by name. Android does not expose gender, so this lists the voice codes Google
 * Speech Services uses (en-US: iol, iom, tpd; en-GB: rjs, gbb, gbd; en-AU: aub, aud; en-IN: end),
 * Samsung's `SMTm…` voices and generic `male` markers.
 */
private val MALE_VOICES = listOf(
    "en-us-x-iom",
    "en-us-x-iol",
    "en-us-x-tpd",
    "en-gb-x-rjs",
    "en-gb-x-gbb",
    "en-gb-x-gbd",
    "en-au-x-aub",
    "en-au-x-aud",
    "en-in-x-end",
    "smtm",
    "#male",
    "_male",
    "-male",
    ".male"
)

private val FEMALE_VOICES = listOf(
    "en-us-x-sfg",
    "en-us-x-tpf",
    "en-us-x-iog",
    "en-us-x-iob",
    "en-us-x-tpc",
    "en-gb-x-gba",
    "en-gb-x-gbc",
    "en-gb-x-gbg",
    "en-gb-x-fis",
    "en-au-x-aua",
    "en-au-x-auc",
    "en-au-x-afh",
    "en-in-x-ahp",
    "en-in-x-cxx",
    "en-in-x-ene",
    "smtf",
    "#female",
    "_female",
    "-female",
    ".female"
)

/** Known robotic/synthetic TTS voice/engine markers to avoid whenever a natural voice is available. */
private val ROBOTIC_VOICE_MARKERS = listOf(
    "espeak",
    "pico",
    "svox",
    "flite",
    "mbrola",
    "festival",
    "robot",
    "compact",
    "legacy",
    "sapi"
)

internal data class VoiceCandidate(
    val name: String,
    val locale: Locale,
    val quality: Int,
    val isNetworkRequired: Boolean,
    val isNotInstalled: Boolean = false
)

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
    private val onFailed: (key: String?) -> Unit = onFinished,
    private val isOnline: () -> Boolean = { false }
) : SpeechFallback {

    private val appContext = context.applicationContext
    private var engine: TextToSpeech? = null
    private var isSetUp = false
    private var hasEnglishVoice = false
    private var hasSelectedNaturalMaleVoice = false
    private var selectedVoiceRequiresNetwork = false
    private var isShutdown = false

    /** Waits until the engine has started and verified an English voice; false if unavailable. */
    override suspend fun awaitReady(): Boolean {
        if (isShutdown) return false
        val tts = ensureEngineStarted() ?: return false
        val online = isOnline()
        if (!isSetUp || (!hasSelectedNaturalMaleVoice && online) || (selectedVoiceRequiresNetwork && !online)) {
            // Listing the voices asks another app and can take a while.
            hasEnglishVoice = withContext(Dispatchers.IO) { setUp(tts) }
            isSetUp = true
        }
        return !isShutdown && hasEnglishVoice
    }

    private suspend fun ensureEngineStarted(): TextToSpeech? {
        engine?.let { return it }
        if (isShutdown) return null

        val preferGoogle = withContext(Dispatchers.IO) { hasGoogleTtsEngine(appContext) }
        val started = if (preferGoogle) {
            createAndStartEngine(GOOGLE_TTS_PACKAGE) ?: createAndStartEngine(null)
        } else {
            createAndStartEngine(null)
        }
        if (isShutdown) {
            runCatching { started?.shutdown() }
            return null
        }
        engine = started
        return started
    }

    private suspend fun createAndStartEngine(enginePackage: String?): TextToSpeech? {
        val ready = CompletableDeferred<Boolean>()
        val created = try {
            if (enginePackage != null) {
                TextToSpeech(appContext, { status -> ready.complete(status == TextToSpeech.SUCCESS) }, enginePackage)
            } else {
                TextToSpeech(appContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
            }
        } catch (_: Throwable) {
            ready.complete(false)
            null
        } ?: return null

        val ok = withTimeoutOrNull(START_TIMEOUT_MS) { ready.await() } == true
        if (!ok || isShutdown) {
            runCatching { created.shutdown() }
            return null
        }
        return created
    }

    private fun hasGoogleTtsEngine(context: Context): Boolean = runCatching {
        val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
        context.packageManager.queryIntentServices(intent, 0)
            .any { it.serviceInfo?.packageName == GOOGLE_TTS_PACKAGE }
    }.getOrDefault(false)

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

        val candidates = englishVoices.mapNotNull { voice ->
            val locale = voice.locale ?: return@mapNotNull null
            val notInstalled = runCatching {
                voice.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }.getOrDefault(false)
            VoiceCandidate(
                name = voice.name,
                locale = locale,
                quality = voice.quality,
                isNetworkRequired = voice.isNetworkConnectionRequired,
                isNotInstalled = notInstalled
            )
        }
        val ranked = rankVoices(candidates, isOnline = isOnline())
        val voicesByName = englishVoices.associateBy { it.name }

        hasSelectedNaturalMaleVoice = false
        selectedVoiceRequiresNetwork = false
        for (candidate in ranked) {
            val voice = voicesByName[candidate.name] ?: continue
            val applied = runCatching { tts.setVoice(voice) == TextToSpeech.SUCCESS }.getOrDefault(false)
            if (applied) {
                hasSelectedNaturalMaleVoice = isMaleVoiceName(candidate.name) &&
                    !isRoboticVoiceName(candidate.name) &&
                    candidate.quality >= Voice.QUALITY_NORMAL
                selectedVoiceRequiresNetwork = candidate.isNetworkRequired
                supported = true
                break
            }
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

    companion object {
        internal fun isMaleVoiceName(name: String): Boolean {
            if (isFemaleVoiceName(name)) return false
            val lower = name.lowercase()
            return MALE_VOICES.any { it in lower }
        }

        internal fun isFemaleVoiceName(name: String): Boolean {
            val lower = name.lowercase()
            return FEMALE_VOICES.any { it in lower }
        }

        internal fun isRoboticVoiceName(name: String): Boolean {
            val lower = name.lowercase()
            return ROBOTIC_VOICE_MARKERS.any { it in lower }
        }

        /**
         * Ranks usable English voices in priority order so [setUp] can apply the best installed natural
         * neutral male voice (and step down cleanly if the engine rejects a voice):
         * 1. Excludes uninstalled voices (`KEY_FEATURE_NOT_INSTALLED`) and offline-unusable network voices.
         * 2. Prefers high-quality natural offline male voices, then high-quality natural network male voices
         *    when online (avoiding robotic/low-quality local voices when a natural male voice exists).
         * 3. Falls back to any natural male voice, then natural non-robotic English voices, and only uses
         *    robotic/low-quality voices as a last resort.
         */
        internal fun rankVoices(
            candidates: List<VoiceCandidate>,
            isOnline: Boolean
        ): List<VoiceCandidate> {
            val usable = candidates.filter { candidate ->
                !candidate.isNotInstalled && (isOnline || !candidate.isNetworkRequired)
            }
            if (usable.isEmpty()) return emptyList()
            return usable.sortedWith(
                compareBy<VoiceCandidate> { tier(it) }
                    .thenByDescending { score(it) }
            )
        }

        internal fun selectBestVoice(
            candidates: List<VoiceCandidate>,
            isOnline: Boolean
        ): VoiceCandidate? = rankVoices(candidates, isOnline).firstOrNull()

        private fun tier(voice: VoiceCandidate): Int {
            val isMale = isMaleVoiceName(voice.name)
            val isNatural = !isRoboticVoiceName(voice.name) && voice.quality >= Voice.QUALITY_NORMAL
            val isHighQuality = !isRoboticVoiceName(voice.name) && voice.quality >= Voice.QUALITY_HIGH
            return when {
                isMale && isHighQuality && !voice.isNetworkRequired -> 0
                isMale && isHighQuality && voice.isNetworkRequired -> 1
                isMale && isNatural && !voice.isNetworkRequired -> 2
                isMale && isNatural && voice.isNetworkRequired -> 3
                isHighQuality && !voice.isNetworkRequired -> 4
                isHighQuality && voice.isNetworkRequired -> 5
                isNatural && !voice.isNetworkRequired -> 6
                isNatural && voice.isNetworkRequired -> 7
                isMale && !voice.isNetworkRequired -> 8
                else -> 9
            }
        }

        private fun score(voice: VoiceCandidate): Int {
            var score = 0
            if (!voice.isNetworkRequired) score += 20
            if (isMaleVoiceName(voice.name)) score += 100
            if (isFemaleVoiceName(voice.name)) score -= 40
            if (isRoboticVoiceName(voice.name)) score -= 120
            if (voice.quality >= Voice.QUALITY_VERY_HIGH) score += 55
            else if (voice.quality >= Voice.QUALITY_HIGH) score += 40
            else if (voice.quality >= Voice.QUALITY_NORMAL) score += 15
            else score -= 60
            if (voice.locale == Locale.US) score += 15
            if (voice.locale == Locale.UK) score += 10
            return score
        }
    }

    override fun speak(key: String, text: String, speechRate: Float): Boolean {
        val tts = engine ?: return false
        if (isShutdown) return false
        return try {
            tts.setPitch(1.0f)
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
        engine = null
    }
}
