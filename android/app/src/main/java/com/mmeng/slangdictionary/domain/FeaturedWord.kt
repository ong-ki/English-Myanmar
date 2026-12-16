package com.mmeng.slangdictionary.domain

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.model.ExampleSentence
import com.mmeng.slangdictionary.domain.model.SlangItem
import kotlin.random.Random

/** One word with a slang phrase and an example, each short enough for a single line. */
data class FeaturedWord(val entry: DictionaryEntry, val slang: SlangItem, val example: ExampleSentence) {

    companion object {
        private const val MAX_LINE = 42
        private const val MAX_SLANG_LINE = 38
        private const val MAX_ENGLISH = 20
        private const val MAX_BURMESE = 14

        /** Every suitable word once, in an order that depends only on [seed]. */
        fun shuffled(entries: List<DictionaryEntry>, seed: Int): List<FeaturedWord> =
            entries.mapNotNull(::candidate).shuffled(Random(seed))

        /**
         * Places [primary] (e.g., fresh Gemini showcase words) first and appends deduplicated
         * [fallback] (local offline words) so cycling always has multiple entries and never stalls.
         */
        fun mergeShowcase(primary: List<FeaturedWord>, fallback: List<FeaturedWord>): List<FeaturedWord> {
            if (primary.isEmpty()) return fallback
            if (fallback.isEmpty()) return primary
            val seen = HashSet<String>(primary.size)
            val merged = ArrayList<FeaturedWord>(primary.size + fallback.size)
            for (word in primary) {
                val key = word.entry.englishWord.trim().lowercase()
                if (seen.add(key)) merged += word
            }
            for (word in fallback) {
                val key = word.entry.englishWord.trim().lowercase()
                if (seen.add(key)) merged += word
            }
            return merged
        }

        private fun candidate(entry: DictionaryEntry): FeaturedWord? {
            val slang = entry.localSlang.firstOrNull { it.term.length + it.context.length <= MAX_SLANG_LINE } ?: return null
            val example = entry.exampleSentences.firstOrNull { it.english.length <= MAX_LINE } ?: return null
            return FeaturedWord(entry, slang, example)
                .takeIf { entry.englishWord.length <= MAX_ENGLISH && entry.burmeseWord.length <= MAX_BURMESE }
        }
    }
}
