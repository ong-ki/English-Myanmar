package com.mmeng.slangdictionary.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class SlangItem(
    val term: String,
    val register: String,
    val context: String,
    val burmeseNote: String,
    /** A full sentence that uses the term, with its translation. Empty only in data saved by an older version. */
    val exampleEnglish: String = "",
    val exampleBurmese: String = "",
    /** Bundled recording of [exampleEnglish], relative to the assets folder. Written by tools/generate_audio.py. */
    val audioAsset: String? = null
)

@Serializable
data class ExampleSentence(
    val english: String,
    val burmese: String,
    val slangHighlight: String? = null,
    /** Bundled recording, relative to the assets folder. Written by tools/generate_audio.py. */
    val audioAsset: String? = null
)

@Serializable
data class DictionaryEntry(
    val id: Int,
    val burmeseWord: String,
    val romanization: String = "",
    val englishWord: String,
    val partOfSpeech: String,
    val meaning: String,
    val usageNote: String,
    val localSlang: List<SlangItem>,
    val exampleSentences: List<ExampleSentence>,
    /** Bundled recording, relative to the assets folder. Written by tools/generate_audio.py. */
    val audioAsset: String? = null,
    val audioUrl: String? = null,
    val isBookmarked: Boolean = false,
    /** American English in IPA, without the slashes; from the CMU Pronouncing Dictionary. */
    val pronunciation: String = ""
)
