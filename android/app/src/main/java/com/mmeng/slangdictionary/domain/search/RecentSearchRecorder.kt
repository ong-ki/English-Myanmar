package com.mmeng.slangdictionary.domain.search

import com.mmeng.slangdictionary.domain.model.DictionaryEntry

/**
 * Decides what one round of typing leaves in the recent searches. A pause after "pho" and another
 * after "photo" are the same search, so the longer text replaces the shorter one.
 */
class RecentSearchRecorder {

    /** [term] goes to the top of the history, and [replaced] leaves it. */
    data class Record(val term: String, val replaced: String? = null)

    /** Recorded only because of a pause, so it may turn out to be an unfinished word. */
    private var draft: String? = null
    private var last: String? = null

    /** The user stopped typing for a moment. [history] holds the searches already recorded. */
    fun onPause(query: String, history: List<String>): Record? {
        val term = query.cleaned()
        if (term.length < 2) return null
        // Erasing part of a recorded search is not a new one.
        if (last?.startsWith(term, ignoreCase = true) == true) return null
        val record = record(term)
        // An older search for the same text was made on purpose, so it must survive further typing.
        draft = term.takeIf { new -> history.none { it.equals(new, ignoreCase = true) } }
        return record
    }

    /** The user pressed search, or picked an earlier search. */
    fun onSubmit(query: String): Record? {
        val term = query.cleaned()
        if (term.isEmpty()) return null
        return record(term).also { draft = null }
    }

    /** The user opened [entry] from the results. A half-typed word is recorded in full. */
    fun onOpen(query: String, entry: DictionaryEntry): Record? {
        val term = query.cleaned()
        if (term.isEmpty()) return null
        val names = listOf(entry.burmeseWord) + entry.englishWord.split("/").map { it.trim() }
        val fullWord = names.firstOrNull {
            it.startsWith(term, ignoreCase = true) && it.getOrNull(term.length)?.isWhitespace() == false
        }
        return onSubmit(fullWord ?: term)
    }

    /** The search field was emptied; what comes next is a different search. */
    fun reset() {
        draft = null
        last = null
    }

    private fun record(term: String): Record {
        last = term
        return Record(term, replaced = draft?.takeIf { term.startsWith(it, ignoreCase = true) && !term.equals(it, ignoreCase = true) })
    }

    private fun String.cleaned() = trim().replace(WHITESPACE, " ")

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}
