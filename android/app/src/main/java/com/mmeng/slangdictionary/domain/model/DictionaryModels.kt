package com.mmeng.slangdictionary.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class SlangItem(
    val term: String,
    val register: String,
    val context: String,
    val burmeseNote: String
)

@Serializable
data class ExampleSentence(
    val english: String,
    val burmese: String,
    val slangHighlight: String? = null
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
    val audioUrl: String? = null,
    val isBookmarked: Boolean = false
)
