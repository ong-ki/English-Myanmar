package com.mmeng.slangdictionary.domain.search

import com.mmeng.slangdictionary.domain.SearchSimilarity
import com.mmeng.slangdictionary.domain.model.DictionaryEntry

data class SearchResult(
    val matches: List<DictionaryEntry> = emptyList(),
    /** Close spellings, only filled in when there are no [matches]. */
    val similar: List<DictionaryEntry> = emptyList(),
    /** The Unicode text that was searched for, when the query was typed in Zawgyi. */
    val convertedQuery: String? = null
)

/** Precomputed search keys for one entry. Only real content is included, never storage field names. */
internal class IndexedEntry(val entry: DictionaryEntry) {
    val headword = BurmeseText.key(entry.burmeseWord)
    val headwordStems = BurmeseText.headwordStems(headword)
    val romanization = latinKey(entry.romanization).replace(" ", "")
    val english = entry.englishWord.split('/', ',').map(::latinKey).filter { it.isNotEmpty() }
    val slang = entry.localSlang.map { latinKey(it.term) }

    private val slangTexts = entry.localSlang.flatMap { listOf(it.context, it.burmeseNote) }
    private val sentenceTexts = entry.exampleSentences.flatMap { listOf(it.english, it.burmese) }

    /** Longer texts with the score a match in them is worth. */
    val burmeseTexts = scoredTexts(BurmeseText::key)
    val latinTexts = scoredTexts(::latinKey)

    private fun scoredTexts(toKey: (String) -> String): List<Pair<String, Int>> =
        slangTexts.map { toKey(it) to 45 } +
            (toKey(entry.meaning) to 40) +
            sentenceTexts.map { toKey(it) to 30 }
}

/** Lowercase words separated by single spaces; apostrophes dropped, other punctuation ignored. */
internal fun latinKey(text: String): String =
    text.lowercase()
        .replace(Regex("['’‘]"), "")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

/**
 * In-memory dictionary search over Burmese (Unicode or Zawgyi), romanization, English, slang and
 * example sentences. Plain Kotlin with no Android dependencies, so it is covered by unit tests.
 */
class DictionarySearch(val entries: List<DictionaryEntry>) {

    private val index = entries.map(::IndexedEntry)

    fun search(query: String): SearchResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return SearchResult(matches = entries)

        val readings = zawgyiConverter.readingsOf(trimmed)
        for (reading in readings) {
            val matches = rank(reading.text)
            if (matches.isNotEmpty()) return SearchResult(matches, convertedQuery = reading.convertedText())
        }
        for (reading in readings) {
            val similar = SearchSimilarity.findSimilarEntries(index, reading.text)
            if (similar.isNotEmpty()) return SearchResult(similar = similar, convertedQuery = reading.convertedText())
        }
        return SearchResult(convertedQuery = readings.first().convertedText())
    }

    private fun QueryReading.convertedText() = text.takeIf { isConverted }

    private fun rank(query: String): List<DictionaryEntry> {
        val score = if (BurmeseText.containsBurmese(query)) burmeseScorer(query) else latinScorer(query)
        return index
            .map { it.entry to score(it) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<DictionaryEntry, Int>> { it.second }.thenBy { it.first.id })
            .map { it.first }
    }

    private fun burmeseScorer(query: String): (IndexedEntry) -> Int {
        val key = BurmeseText.key(query)
        if (key.isEmpty()) return { 0 }

        // Use the least altered form that is a known word, so a real word is never over-stripped.
        val stem = firstKnownStem(BurmeseText.stemsOf(key))
            ?: firstKnownStem(BurmeseText.stemsIgnoringPartialEnding(key))

        // A single leftover syllable (စား from စားတယ်) appears inside many unrelated words, so
        // sentences are only searched for what was typed, or for stems of two syllables or more.
        // A lone letter or ending is in nearly every sentence, so it is not searched for at all.
        val forms = BurmeseText.endingsRemoved(key)
        val textTerm = forms.last().takeIf {
            it.length > 1 && !BurmeseText.isOnlyAnEnding(it) &&
                (forms.size == 1 || BurmeseText.syllableCount(it) >= 2)
        }

        return { item ->
            when {
                item.headword == key -> 100
                stem != null && stem in item.headwordStems -> 95
                item.headword.startsWith(key) -> 90
                textTerm == null -> 0
                item.headwordStems.any { BurmeseText.containsWholeSyllables(it, textTerm) } -> 65
                else -> item.burmeseTexts
                    .filter { BurmeseText.containsWholeSyllables(it.first, textTerm) }
                    .maxOfOrNull { it.second } ?: 0
            }
        }
    }

    private fun firstKnownStem(stems: List<String>): String? =
        stems.firstOrNull { stem -> index.any { stem in it.headwordStems } }

    private fun latinScorer(query: String): (IndexedEntry) -> Int {
        val key = latinKey(query)
        if (key.isEmpty()) return { 0 }
        val compact = key.replace(" ", "")

        return { item ->
            when {
                key in item.english || compact == item.romanization -> 85
                key in item.slang -> 82
                item.english.any { it.startsWith(key) } || item.romanization.startsWith(compact) -> 75
                item.slang.any { it.startsWith(key) } -> 72
                key.length < 2 -> 0
                item.slang.any { hasWordStartingWith(it, key) } -> 60
                item.english.any { hasWordStartingWith(it, key) } -> 55
                else -> item.latinTexts
                    .filter { hasWordStartingWith(it.first, key) }
                    .maxOfOrNull { it.second } ?: 0
            }
        }
    }

    private fun hasWordStartingWith(text: String, key: String): Boolean = " $text".contains(" $key")

    private companion object {
        /** Loading the detection model is slow enough to do only once. */
        val zawgyiConverter by lazy { ZawgyiConverter() }
    }
}
