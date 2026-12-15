package com.mmeng.slangdictionary.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Searched words the dictionary does not have yet, newest first, kept between launches. */
class MissingWordsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("missing_words", Context.MODE_PRIVATE)
    private val saved = MutableStateFlow(prefs.getString(KEY, null).orEmpty().lines().filter { it.isNotBlank() })

    val words: StateFlow<List<String>> = saved.asStateFlow()

    fun add(word: String) {
        // One word per line in storage, so a pasted line break becomes a space.
        val cleaned = word.trim().replace(WHITESPACE, " ")
        if (cleaned.isEmpty()) return
        saved.update { words -> listOf(cleaned) + words.filterNot { it.equals(cleaned, ignoreCase = true) } }
        persist()
    }

    fun remove(word: String) {
        val cleaned = word.trim().replace(WHITESPACE, " ")
        saved.update { words -> words.filterNot { it.equals(cleaned, ignoreCase = true) } }
        persist()
    }

    fun clear() {
        saved.value = emptyList()
        persist()
    }

    /** Brings cleared [words] back, below any added since. */
    fun restore(words: List<String>) {
        saved.update { current -> (current + words).distinctBy { it.lowercase() } }
        persist()
    }

    private fun persist() = prefs.edit().putString(KEY, saved.value.joinToString("\n")).apply()

    private companion object {
        const val KEY = "words"
        val WHITESPACE = Regex("\\s+")
    }
}
