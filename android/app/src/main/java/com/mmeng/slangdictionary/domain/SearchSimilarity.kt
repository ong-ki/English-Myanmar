package com.mmeng.slangdictionary.domain

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min

data class SimilarEntriesResult(
    val entries: List<DictionaryEntry>,
    val isFuzzyMatch: Boolean
)

/**
 * Pure Kotlin similarity matcher suggesting closest Burmese, romanization, English, or slang entries
 * when a search returns no direct matches.
 */
object SearchSimilarity {

    fun findSimilarEntries(
        entries: List<DictionaryEntry>,
        query: String,
        limit: Int = 4
    ): SimilarEntriesResult {
        val normalized = normalize(query)
        if (normalized.isEmpty() || entries.isEmpty()) {
            return SimilarEntriesResult(entries.take(limit), isFuzzyMatch = false)
        }

        val scored = entries.map { entry ->
            val candidates = buildList {
                add(normalize(entry.burmeseWord))
                add(normalize(entry.romanization))
                entry.englishWord.split('/', ',').forEach { add(normalize(it)) }
                entry.localSlang.forEach { add(normalize(it.term)) }
            }.filter { it.isNotEmpty() }

            var best = 0.0
            for (candidate in candidates) {
                best = max(best, similarity(normalized, candidate))
                candidate.split(Regex("\\s+")).forEach { token ->
                    if (token.length >= 2) {
                        best = max(best, similarity(normalized, token))
                    }
                }
            }
            entry to best
        }

        val close = scored
            .filter { it.second >= 0.42 }
            .sortedWith(compareByDescending<Pair<DictionaryEntry, Double>> { it.second }.thenBy { it.first.id })
            .take(limit)
            .map { it.first }

        return if (close.isNotEmpty()) {
            SimilarEntriesResult(close, isFuzzyMatch = true)
        } else {
            SimilarEntriesResult(entries.take(limit), isFuzzyMatch = false)
        }
    }

    private fun normalize(input: String): String {
        return Normalizer.normalize(input.trim(), Normalizer.Form.NFC).lowercase()
    }

    private fun similarity(query: String, candidate: String): Double {
        if (query == candidate) return 1.0
        if (candidate.contains(query) || query.contains(candidate)) {
            val ratio = min(query.length, candidate.length).toDouble() / max(query.length, candidate.length)
            return 0.78 + 0.15 * ratio
        }
        val maxLen = max(query.length, candidate.length).toDouble()
        val editSim = 1.0 - (levenshtein(query, candidate).toDouble() / maxLen)
        val diceSim = bigramDice(query, candidate)
        return max(editSim, diceSim * 0.95)
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)

        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(prev[j] + 1, curr[j - 1] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    private fun bigramDice(a: String, b: String): Double {
        if (a.length < 2 || b.length < 2) return 0.0
        val counts = mutableMapOf<String, Int>()
        for (i in 0 until a.length - 1) {
            val bg = a.substring(i, i + 2)
            counts[bg] = (counts[bg] ?: 0) + 1
        }
        var matches = 0
        for (i in 0 until b.length - 1) {
            val bg = b.substring(i, i + 2)
            val remaining = counts[bg] ?: 0
            if (remaining > 0) {
                matches++
                counts[bg] = remaining - 1
            }
        }
        return (2.0 * matches) / ((a.length - 1) + (b.length - 1))
    }
}
