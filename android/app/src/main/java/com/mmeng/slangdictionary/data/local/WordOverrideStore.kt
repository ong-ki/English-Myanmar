package com.mmeng.slangdictionary.data.local

import android.content.Context
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.model.ExampleSentence
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * User-approved local bilingual override for a dictionary entry.
 * Layered on top of base offline assets without modifying `extended_words.tsv` or `audio_pack`.
 */
@Serializable
data class WordOverride(
    val entryId: Int,
    val englishWord: String = "",
    val pronunciation: String = "",
    val burmeseWord: String = "",
    val meaning: String = "",
    val usageNote: String = "",
    val exampleSentences: List<ExampleSentence> = emptyList()
)

fun DictionaryEntry.applyOverride(override: WordOverride?): DictionaryEntry {
    if (override == null) return this
    val updatedSentences = if (override.exampleSentences.isNotEmpty()) {
        override.exampleSentences.mapIndexed { index, updated ->
            val original = exampleSentences.getOrNull(index)
            // Keep bundled audioAsset only if the English sentence text did not change.
            val preservedAsset = original?.audioAsset?.takeIf {
                original.english.equals(updated.english, ignoreCase = true)
            }
            updated.copy(audioAsset = preservedAsset)
        }
    } else {
        exampleSentences
    }
    return copy(
        pronunciation = override.pronunciation.trim().trim('/').ifBlank { pronunciation },
        burmeseWord = override.burmeseWord.ifBlank { burmeseWord },
        meaning = override.meaning.ifBlank { meaning },
        usageNote = override.usageNote.ifBlank { usageNote },
        exampleSentences = updatedSentences
    )
}

interface WordOverrideStore {
    val overrides: StateFlow<Map<Int, WordOverride>>
    fun save(override: WordOverride)
    fun remove(entryId: Int)
    fun clear()
}

class InMemoryWordOverrideStore : WordOverrideStore {
    private val _overrides = MutableStateFlow<Map<Int, WordOverride>>(emptyMap())
    override val overrides: StateFlow<Map<Int, WordOverride>> = _overrides.asStateFlow()

    override fun save(override: WordOverride) {
        _overrides.update { it + (override.entryId to override) }
    }

    override fun remove(entryId: Int) {
        _overrides.update { it - entryId }
    }

    override fun clear() {
        _overrides.value = emptyMap()
    }
}

class SharedPrefsWordOverrideStore(context: Context) : WordOverrideStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _overrides = MutableStateFlow(loadAll())
    override val overrides: StateFlow<Map<Int, WordOverride>> = _overrides.asStateFlow()

    override fun save(override: WordOverride) {
        _overrides.update { it + (override.entryId to override) }
        persist()
    }

    override fun remove(entryId: Int) {
        _overrides.update { it - entryId }
        persist()
    }

    override fun clear() {
        _overrides.value = emptyMap()
        prefs.edit().remove(KEY_OVERRIDES).apply()
    }

    private fun loadAll(): Map<Int, WordOverride> {
        val raw = prefs.getString(KEY_OVERRIDES, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            json.decodeFromString<List<WordOverride>>(raw).associateBy { it.entryId }
        }.getOrDefault(emptyMap())
    }

    private fun persist() {
        val encoded = runCatching {
            json.encodeToString(_overrides.value.values.toList())
        }.getOrNull() ?: return
        prefs.edit().putString(KEY_OVERRIDES, encoded).apply()
    }

    private companion object {
        const val PREFS_NAME = "word_overrides"
        const val KEY_OVERRIDES = "overrides_json"
    }
}
