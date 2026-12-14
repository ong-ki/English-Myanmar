package com.mmeng.slangdictionary.domain

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.search.BurmeseText
import com.mmeng.slangdictionary.domain.search.IndexedEntry
import com.mmeng.slangdictionary.domain.search.latinKey
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Finds likely misspellings when a search has no matches. Burmese words are compared by stem, so a
 * shared ending such as တယ် never makes two words look alike.
 */
internal object SearchSimilarity {

    const val MIN_SIMILARITY = 0.75
    private const val SWAPPED = 0.95

    /** How alike two English words are; 1.0 is the same word. */
    fun ofLatin(a: String, b: String): Double = if (areSwapped(a, b)) SWAPPED else similarity(a, b) { 1 }

    /** Two neighboring letters in the wrong order, as in "recieve", are one mistake and not two. */
    private fun areSwapped(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        val at = a.indices.firstOrNull { a[it] != b[it] } ?: return false
        return at + 1 < a.length && a[at] == b[at + 1] && a[at + 1] == b[at] && a.substring(at + 2) == b.substring(at + 2)
    }

    /** The closest entries of [index] and [others], which are already compared with [query]. */
    fun findSimilarEntries(
        index: List<IndexedEntry>,
        query: String,
        limit: Int = 4,
        others: List<Pair<DictionaryEntry, Double>> = emptyList()
    ): List<DictionaryEntry> {
        val similarity: (IndexedEntry) -> Double = if (BurmeseText.containsBurmese(query)) {
            val key = BurmeseText.key(query)
            if (key.isEmpty() || BurmeseText.isOnlyAnEnding(key)) return emptyList()
            val stems = BurmeseText.stemsOf(key)
            ({ item -> bestPair(stems, item.headwordStems, ::burmeseWeight) })
        } else {
            val key = latinKey(query)
            if (key.isEmpty()) return emptyList()
            val keys = listOf(key, key.replace(" ", "")).distinct()
            ({ item -> bestPair(keys, item.english + item.slang + item.romanization) { 1 } })
        }

        return index
            .map { it.entry to similarity(it) }
            .filter { it.second >= MIN_SIMILARITY }
            .plus(others)
            .sortedWith(compareByDescending<Pair<DictionaryEntry, Double>> { it.second }.thenBy { it.first.id })
            .take(limit)
            .map { it.first }
    }

    /** Vowel and tone signs are easy to mistype; a different consonant usually means a different word. */
    private fun burmeseWeight(ch: Char): Int = if (BurmeseText.isLetter(ch)) 2 else 1

    private fun bestPair(queries: List<String>, candidates: List<String>, weight: (Char) -> Int): Double =
        queries.maxOf { q -> candidates.maxOfOrNull { similarity(q, it, weight) } ?: 0.0 }

    /** 1.0 for equal strings, falling as the weighted edit distance grows; may be 0.0 for anything below [MIN_SIMILARITY]. */
    private fun similarity(a: String, b: String, weight: (Char) -> Int): Double {
        val weightA = a.sumOf(weight)
        val weightB = b.sumOf(weight)
        val longest = max(weightA, weightB)
        // The distance is at least the difference in length, which already rules out most words.
        if (abs(weightA - weightB) > (1 - MIN_SIMILARITY) * longest) return 0.0
        return if (longest == 0) 0.0 else 1.0 - editDistance(a, b, weight).toDouble() / longest
    }

    private fun editDistance(a: String, b: String, weight: (Char) -> Int): Int {
        var prev = IntArray(b.length + 1)
        for (j in 1..b.length) prev[j] = prev[j - 1] + weight(b[j - 1])
        for (i in 1..a.length) {
            val curr = IntArray(b.length + 1)
            curr[0] = prev[0] + weight(a[i - 1])
            for (j in 1..b.length) {
                val replace = if (a[i - 1] == b[j - 1]) 0 else max(weight(a[i - 1]), weight(b[j - 1]))
                curr[j] = min(
                    min(prev[j] + weight(a[i - 1]), curr[j - 1] + weight(b[j - 1])),
                    prev[j - 1] + replace
                )
            }
            prev = curr
        }
        return prev[b.length]
    }
}
