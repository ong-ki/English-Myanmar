package com.mmeng.slangdictionary.data.ai

import kotlinx.serialization.Serializable

/** Supported free-tier-eligible Gemini Flash / Flash-Lite models selectable by the user. */
enum class GeminiModel(
    val id: String,
    val label: String,
    val subtitle: String
) {
    FLASH_3_8(
        id = "gemini-3.8-flash",
        label = "Gemini 3.8 Flash",
        subtitle = "Free tier · Best quality for nuance & Burmese"
    ),
    FLASH_3_6(
        id = "gemini-3.6-flash",
        label = "Gemini 3.6 Flash",
        subtitle = "Free tier · Fast & balanced Flash"
    ),
    FLASH_3_5_LITE(
        id = "gemini-3.5-flash-lite",
        label = "Gemini 3.5 Flash-Lite",
        subtitle = "Free tier · Fastest & lighter quota"
    ),
    FLASH_3_1_LITE(
        id = "gemini-3.1-flash-lite",
        label = "Gemini 3.1 Flash-Lite",
        subtitle = "Free tier · Ultra-lightweight fallback"
    );

    companion object {
        val DEFAULT = FLASH_3_8

        fun fromId(id: String?): GeminiModel =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

@Serializable
data class GeminiExampleSentence(
    val english: String = "",
    val burmese: String = "",
    val note: String = ""
)

@Serializable
data class GeminiPosUsage(
    val partOfSpeech: String = "",
    val explanation: String = "",
    val burmeseSummary: String = ""
)

@Serializable
data class GeminiTenseForm(
    val label: String = "",
    val form: String = "",
    val burmeseNote: String = "",
    val exampleEnglish: String = "",
    val exampleBurmese: String = ""
)

@Serializable
data class GeminiUsagePattern(
    val title: String = "",
    val explanationEnglish: String = "",
    val explanationBurmese: String = "",
    val examples: List<GeminiExampleSentence> = emptyList()
)

@Serializable
data class GeminiConfusedWord(
    val word: String = "",
    val difference: String = "",
    val burmeseNote: String = ""
)

@Serializable
data class WordExplanation(
    val word: String = "",
    val overviewEnglish: String = "",
    val overviewBurmese: String = "",
    val contextualNuance: List<String> = emptyList(),
    val partOfSpeechDifferences: List<GeminiPosUsage> = emptyList(),
    val tenseForms: List<GeminiTenseForm> = emptyList(),
    val usagePatterns: List<GeminiUsagePattern> = emptyList(),
    val naturalExamples: List<GeminiExampleSentence> = emptyList(),
    val synonymsAndConfused: List<GeminiConfusedWord> = emptyList()
)

@Serializable
data class GeminiGrammarIssue(
    val issue: String = "",
    val correction: String = "",
    val burmeseNote: String = ""
)

@Serializable
data class SearchAssistantAnswer(
    val query: String = "",
    val partOfSpeech: String = "",
    val pronunciation: String = "",
    val correctedSentence: String = "",
    val correctedBurmese: String = "",
    val grammarStatus: String = "",
    val grammarIssues: List<GeminiGrammarIssue> = emptyList(),
    val summaryEnglish: String = "",
    val summaryBurmese: String = "",
    val tenseBreakdown: List<GeminiTenseForm> = emptyList(),
    val registerAndNuance: String = "",
    val naturalExpressions: List<GeminiExampleSentence> = emptyList(),
    val relatedTerms: List<String> = emptyList()
)

@Serializable
data class RandomWordSuggestion(
    val englishWord: String = "",
    val pronunciation: String = "",
    val burmeseWord: String = "",
    val romanization: String = "",
    val partOfSpeech: String = "Expression",
    val meaning: String = "",
    val usageNote: String = "",
    val slangTerm: String = "",
    val slangContext: String = "",
    val exampleEnglish: String = "",
    val exampleBurmese: String = ""
)

@Serializable
data class BilingualEntryFix(
    val englishWord: String = "",
    val pronunciation: String = "",
    val burmeseWord: String = "",
    val meaning: String = "",
    val usageNote: String = "",
    val exampleSentences: List<GeminiExampleSentence> = emptyList(),
    val changeSummary: String = ""
)

@Serializable
internal data class RandomWordBatchDto(
    val words: List<RandomWordSuggestion> = emptyList()
)

@Serializable
internal data class SearchHintsBatchDto(
    val hints: List<String> = emptyList()
)

sealed interface GeminiError {
    val userMessage: String

    data object MissingApiKey : GeminiError {
        override val userMessage: String =
            "Add your own Google AI Studio API key in Settings to use Gemini AI."
    }

    data object Offline : GeminiError {
        override val userMessage: String =
            "You are offline. The local dictionary and built-in audio still work, and Gemini will be ready when you reconnect."
    }

    data class RateLimited(
        val retryAfterSeconds: Int? = null,
        val detail: String? = null
    ) : GeminiError {
        override val userMessage: String = buildString {
            append("Gemini free-tier rate limit reached (429).")
            if (retryAfterSeconds != null && retryAfterSeconds > 0) {
                append(" Try again in about ${retryAfterSeconds}s")
            } else {
                append(" Please wait a moment and try again")
            }
            append(", or switch to Gemini 3.5 Flash-Lite in Settings.")
        }
    }

    data class InvalidApiKey(val detail: String? = null) : GeminiError {
        override val userMessage: String =
            "Your Gemini API key was rejected. Check or update it in Settings."
    }

    data class Timeout(val detail: String = "") : GeminiError {
        override val userMessage: String =
            "Gemini took too long to respond. Tap Retry or try Gemini 3.5 Flash-Lite in Settings."
    }

    data class Network(val detail: String) : GeminiError {
        override val userMessage: String =
            "Could not reach Gemini. Check your connection and try again."
    }

    data class Server(val statusCode: Int, val detail: String) : GeminiError {
        override val userMessage: String =
            "Gemini returned an error (HTTP $statusCode). Please try again."
    }

    data class Parse(val detail: String) : GeminiError {
        override val userMessage: String =
            "Gemini returned an unexpected response format. Please try again."
    }
}

sealed interface GeminiResult<out T> {
    data class Success<T>(
        val data: T,
        val fromCache: Boolean,
        val modelId: String
    ) : GeminiResult<T>

    data class Failure(val error: GeminiError) : GeminiResult<Nothing>
}

sealed interface GeminiUiState<out T> {
    data object Idle : GeminiUiState<Nothing>
    data object Loading : GeminiUiState<Nothing>
    data class Success<T>(
        val data: T,
        val fromCache: Boolean,
        val modelId: String
    ) : GeminiUiState<T>

    data class Error(val error: GeminiError) : GeminiUiState<Nothing>
}
