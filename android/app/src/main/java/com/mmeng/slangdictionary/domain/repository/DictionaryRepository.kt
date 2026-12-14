package com.mmeng.slangdictionary.domain.repository

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import kotlinx.coroutines.flow.Flow

interface DictionaryRepository {
    fun observeAllEntries(): Flow<List<DictionaryEntry>>
    fun observeBookmarkedEntries(): Flow<List<DictionaryEntry>>
    fun searchEntries(query: String): Flow<List<DictionaryEntry>>
    suspend fun getEntryById(id: Int): DictionaryEntry?
    suspend fun setBookmarked(entryId: Int, bookmarked: Boolean)
}
