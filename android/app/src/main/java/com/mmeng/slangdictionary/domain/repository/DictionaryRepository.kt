package com.mmeng.slangdictionary.domain.repository

import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.search.ExtendedWords
import kotlinx.coroutines.flow.Flow

interface DictionaryRepository {
    fun observeAllEntries(): Flow<List<DictionaryEntry>>

    /** Empty until the list is loaded. */
    fun extendedWords(): Flow<ExtendedWords>

    fun observeBookmarkedEntries(): Flow<List<DictionaryEntry>>
    suspend fun setBookmarked(entry: DictionaryEntry, bookmarked: Boolean)
    suspend fun saveOfflineEntry(entry: DictionaryEntry)

    suspend fun clearBookmarks()

    suspend fun addBookmarks(entryIds: List<Int>)
}
