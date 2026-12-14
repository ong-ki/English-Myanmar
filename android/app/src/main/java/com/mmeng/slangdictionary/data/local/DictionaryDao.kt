package com.mmeng.slangdictionary.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.mmeng.slangdictionary.domain.search.ExtendedWords
import kotlinx.coroutines.flow.Flow

@Dao
interface DictionaryDao {

    /** The main dictionary. Words of the extended list are only stored here once they are bookmarked. */
    @Query("SELECT * FROM dictionary_entries WHERE id < ${ExtendedWords.FIRST_ID} ORDER BY id ASC")
    fun observeAll(): Flow<List<DictionaryEntryEntity>>

    @Query("SELECT * FROM dictionary_entries WHERE isBookmarked = 1 ORDER BY id ASC")
    fun observeBookmarked(): Flow<List<DictionaryEntryEntity>>

    @Query("UPDATE dictionary_entries SET isBookmarked = :bookmarked WHERE id = :id")
    suspend fun setBookmarked(id: Int, bookmarked: Boolean)

    @Query("UPDATE dictionary_entries SET isBookmarked = 0 WHERE isBookmarked = 1")
    suspend fun clearBookmarks()

    @Query("UPDATE dictionary_entries SET isBookmarked = 1 WHERE id IN (:ids)")
    suspend fun addBookmarks(ids: List<Int>)

    @Query("SELECT * FROM dictionary_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Int): DictionaryEntryEntity?

    @Query("SELECT COUNT(*) FROM dictionary_entries")
    suspend fun count(): Int

    @Query("SELECT id FROM dictionary_entries WHERE isBookmarked = 1")
    suspend fun bookmarkedIds(): List<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(entries: List<DictionaryEntryEntity>)

    /** Installs the bundled entries over any older copies without losing the user's bookmarks. */
    @Transaction
    suspend fun refreshContent(entries: List<DictionaryEntryEntity>) {
        val saved = bookmarkedIds().toSet()
        replaceAll(entries.map { it.copy(isBookmarked = it.id in saved) })
    }
}
