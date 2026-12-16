package com.mmeng.slangdictionary.data.repository

import android.content.Context
import android.util.Log
import com.mmeng.slangdictionary.data.local.DictionaryDao
import com.mmeng.slangdictionary.data.local.DictionaryDatabase
import com.mmeng.slangdictionary.data.local.toDomain
import com.mmeng.slangdictionary.data.local.toEntity
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import com.mmeng.slangdictionary.domain.repository.DictionaryRepository
import com.mmeng.slangdictionary.domain.search.DictionarySearch
import com.mmeng.slangdictionary.domain.search.ExtendedWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.io.FileNotFoundException

/** Made by tools/import_ornagai.py and not in git, so a fresh checkout runs with the main dictionary only. */
private const val EXTENDED_WORDS = "extended_words.tsv"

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

    override fun extendedWords(): Flow<ExtendedWords> = flow {
        emit(ExtendedWords.Empty)
        try {
            val words = context.assets.open(EXTENDED_WORDS).bufferedReader().useLines { ExtendedWords.parse(it) }
            emit(words)
            words.prepare()
        } catch (_: FileNotFoundException) {
            Log.i("DictionaryRepository", "Built without $EXTENDED_WORDS")
        }
        DictionarySearch.prepare()
    }.flowOn(Dispatchers.IO)

    override suspend fun setBookmarked(entry: DictionaryEntry, bookmarked: Boolean) {
        if (bookmarked && (entry.id >= ExtendedWords.FIRST_ID || entry.id < 0)) {
            dao.replaceAll(listOf(entry.toEntity().copy(isBookmarked = true)))
        } else {
            dao.setBookmarked(entry.id, bookmarked)
        }
    }

    override suspend fun saveOfflineEntry(entry: DictionaryEntry) {
        dao.replaceAll(listOf(entry.toEntity().copy(isBookmarked = true)))
    }

    override suspend fun clearBookmarks() = dao.clearBookmarks()

    override suspend fun addBookmarks(entryIds: List<Int>) {
        // Older Android versions allow at most 999 values in one query.
        entryIds.chunked(900).forEach { dao.addBookmarks(it) }
    }
}
