package com.mmeng.slangdictionary.data.repository

import android.content.Context
import com.mmeng.slangdictionary.data.local.DictionaryDao
import com.mmeng.slangdictionary.data.local.DictionaryDatabase
import com.mmeng.slangdictionary.data.local.toDomain
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.repository.DictionaryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DictionaryRepositoryImpl(
    private val context: Context,
    private val dao: DictionaryDao
) : DictionaryRepository {

    suspend fun initializeSeedIfNeeded() {
        DictionaryDatabase.ensureSeeded(context, dao)
    }

    override fun observeAllEntries(): Flow<List<DictionaryEntry>> {
        return dao.observeAll().map { entities -> entities.map { it.toDomain() } }
    }

    override fun observeBookmarkedEntries(): Flow<List<DictionaryEntry>> {
        return dao.observeBookmarked().map { entities -> entities.map { it.toDomain() } }
    }

    override fun searchEntries(query: String): Flow<List<DictionaryEntry>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return observeAllEntries()
        return dao.search(trimmed).map { entities -> entities.map { it.toDomain() } }
    }

    override suspend fun getEntryById(id: Int): DictionaryEntry? {
        return dao.getById(id)?.toDomain()
    }

    override suspend fun setBookmarked(entryId: Int, bookmarked: Boolean) {
        dao.setBookmarked(entryId, bookmarked)
    }
}
