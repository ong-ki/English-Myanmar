package com.mmeng.slangdictionary.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.model.ExampleSentence
import com.mmeng.slangdictionary.domain.model.SlangItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(
    tableName = "dictionary_entries",
    indices = [
        Index(value = ["burmeseWord"], name = "idx_dictionary_burmese_word"),
        Index(value = ["englishWord"], name = "idx_dictionary_english_word")
    ]
)
data class DictionaryEntryEntity(
    @PrimaryKey val id: Int,
    val burmeseWord: String,
    val romanization: String,
    val englishWord: String,
    val partOfSpeech: String,
    val meaning: String,
    val usageNote: String,
    val localSlang: List<SlangItem>,
    val exampleSentences: List<ExampleSentence>,
    val audioAsset: String? = null,
    val audioUrl: String?,
    val isBookmarked: Boolean = false
)

fun DictionaryEntryEntity.toDomain(): DictionaryEntry = DictionaryEntry(
    id = id,
    burmeseWord = burmeseWord,
    romanization = romanization,
    englishWord = englishWord,
    partOfSpeech = partOfSpeech,
    meaning = meaning,
    usageNote = usageNote,
    localSlang = localSlang,
    exampleSentences = exampleSentences,
    audioAsset = audioAsset,
    audioUrl = audioUrl,
    isBookmarked = isBookmarked
)

fun DictionaryEntry.toEntity(): DictionaryEntryEntity = DictionaryEntryEntity(
    id = id,
    burmeseWord = burmeseWord,
    romanization = romanization,
    englishWord = englishWord,
    partOfSpeech = partOfSpeech,
    meaning = meaning,
    usageNote = usageNote,
    localSlang = localSlang,
    exampleSentences = exampleSentences,
    audioAsset = audioAsset,
    audioUrl = audioUrl,
    isBookmarked = isBookmarked
)

class DictionaryTypeConverters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun fromSlangList(value: List<SlangItem>): String = json.encodeToString(value)

    @TypeConverter
    fun toSlangList(raw: String): List<SlangItem> = json.decodeFromString(raw)

    @TypeConverter
    fun fromSentenceList(value: List<ExampleSentence>): String = json.encodeToString(value)

    @TypeConverter
    fun toSentenceList(raw: String): List<ExampleSentence> = json.decodeFromString(raw)
}
