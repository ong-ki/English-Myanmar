package com.mmeng.slangdictionary.domain.search

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import kotlinx.serialization.json.Json
import java.io.File

/** The word list that ships in the app, so tests cover the real content. */
internal object SeedDictionary {
    private val json = Json { ignoreUnknownKeys = true }

    val entries: List<DictionaryEntry> = json
        .decodeFromString(File("src/main/assets/dictionary_seed.json").readText())
}
