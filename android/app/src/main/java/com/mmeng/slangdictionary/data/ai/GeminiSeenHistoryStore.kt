package com.mmeng.slangdictionary.data.ai

import android.content.Context

/**
 * Bounded on-device history of recently displayed Gemini search hints, showcase words, and
 * showcase example sentences so fresh unseen items are preferred across sessions.
 */
interface GeminiSeenHistoryStore {
    fun seenHints(): List<String>
    fun recordSeenHints(hints: Collection<String>)
    fun seenShowcaseWords(): List<String>
    fun seenShowcaseSentences(): List<String>
    fun recordSeenShowcase(words: Collection<String>, sentences: Collection<String>)
    fun clear()

    companion object {
        const val MAX_SEEN_HINTS = 40
        const val MAX_SEEN_WORDS = 80
        const val MAX_SEEN_SENTENCES = 80
        private val WHITESPACE = Regex("\\s+")

        fun normalize(raw: String): String = raw.trim().replace(WHITESPACE, " ").lowercase()

        internal fun appendBounded(existing: List<String>, additions: Collection<String>, cap: Int): List<String> {
            val ordered = LinkedHashSet<String>(existing.size + additions.size)
            existing.forEach { ordered.add(it) }
            additions.forEach { raw ->
                val cleaned = normalize(raw)
                if (cleaned.isNotEmpty()) {
                    ordered.remove(cleaned)
                    ordered.add(cleaned)
                }
            }
            val list = ordered.toList()
            return if (list.size > cap) list.takeLast(cap) else list
        }
    }
}

class InMemoryGeminiSeenHistoryStore(
    private val maxHints: Int = GeminiSeenHistoryStore.MAX_SEEN_HINTS,
    private val maxWords: Int = GeminiSeenHistoryStore.MAX_SEEN_WORDS,
    private val maxSentences: Int = GeminiSeenHistoryStore.MAX_SEEN_SENTENCES
) : GeminiSeenHistoryStore {
    private val lock = Any()
    private var hints = emptyList<String>()
    private var words = emptyList<String>()
    private var sentences = emptyList<String>()

    override fun seenHints(): List<String> = synchronized(lock) { hints }

    override fun recordSeenHints(hints: Collection<String>) {
        synchronized(lock) {
            this.hints = GeminiSeenHistoryStore.appendBounded(this.hints, hints, maxHints)
        }
    }

    override fun seenShowcaseWords(): List<String> = synchronized(lock) { words }

    override fun seenShowcaseSentences(): List<String> = synchronized(lock) { sentences }

    override fun recordSeenShowcase(words: Collection<String>, sentences: Collection<String>) {
        synchronized(lock) {
            this.words = GeminiSeenHistoryStore.appendBounded(this.words, words, maxWords)
            this.sentences = GeminiSeenHistoryStore.appendBounded(this.sentences, sentences, maxSentences)
        }
    }

    override fun clear() {
        synchronized(lock) {
            hints = emptyList()
            words = emptyList()
            sentences = emptyList()
        }
    }
}

class SharedPrefsGeminiSeenHistoryStore(
    context: Context,
    private val maxHints: Int = GeminiSeenHistoryStore.MAX_SEEN_HINTS,
    private val maxWords: Int = GeminiSeenHistoryStore.MAX_SEEN_WORDS,
    private val maxSentences: Int = GeminiSeenHistoryStore.MAX_SEEN_SENTENCES
) : GeminiSeenHistoryStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    override fun seenHints(): List<String> = synchronized(lock) { readList(KEY_HINTS) }

    override fun recordSeenHints(hints: Collection<String>) {
        synchronized(lock) {
            val updated = GeminiSeenHistoryStore.appendBounded(readList(KEY_HINTS), hints, maxHints)
            writeList(KEY_HINTS, updated)
        }
    }

    override fun seenShowcaseWords(): List<String> = synchronized(lock) { readList(KEY_WORDS) }

    override fun seenShowcaseSentences(): List<String> = synchronized(lock) { readList(KEY_SENTENCES) }

    override fun recordSeenShowcase(words: Collection<String>, sentences: Collection<String>) {
        synchronized(lock) {
            val updatedWords = GeminiSeenHistoryStore.appendBounded(readList(KEY_WORDS), words, maxWords)
            val updatedSentences = GeminiSeenHistoryStore.appendBounded(readList(KEY_SENTENCES), sentences, maxSentences)
            prefs.edit()
                .putString(KEY_WORDS, updatedWords.joinToString("\n"))
                .putString(KEY_SENTENCES, updatedSentences.joinToString("\n"))
                .apply()
        }
    }

    override fun clear() {
        synchronized(lock) {
            prefs.edit().clear().apply()
        }
    }

    private fun readList(key: String): List<String> =
        prefs.getString(key, null).orEmpty().lines().filter { it.isNotBlank() }

    private fun writeList(key: String, values: List<String>) {
        prefs.edit().putString(key, values.joinToString("\n")).apply()
    }

    private companion object {
        const val PREFS_NAME = "gemini_seen_history"
        const val KEY_HINTS = "seen_hints"
        const val KEY_WORDS = "seen_showcase_words"
        const val KEY_SENTENCES = "seen_showcase_sentences"
    }
}
