package com.mmeng.slangdictionary.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DictionaryDao {

    @Query("SELECT * FROM dictionary_entries ORDER BY id ASC")
    fun observeAll(): Flow<List<DictionaryEntryEntity>>

    @Query(
        """
        SELECT * FROM dictionary_entries
        WHERE burmeseWord LIKE '%' || :query || '%'
           OR englishWord LIKE '%' || :query || '%'
           OR romanization LIKE '%' || :query || '%'
           OR localSlang LIKE '%' || :query || '%'
           OR meaning LIKE '%' || :query || '%'
        ORDER BY
            CASE
                WHEN burmeseWord = :query THEN 0
                WHEN burmeseWord LIKE :query || '%' THEN 1
                WHEN englishWord LIKE :query || '%' THEN 2
                ELSE 3
            END,
            id ASC
        """
    )
    fun search(query: String): Flow<List<DictionaryEntryEntity>>

    @Query("SELECT * FROM dictionary_entries WHERE isBookmarked = 1 ORDER BY id ASC")
    fun observeBookmarked(): Flow<List<DictionaryEntryEntity>>

    @Query("UPDATE dictionary_entries SET isBookmarked = :bookmarked WHERE id = :id")
    suspend fun setBookmarked(id: Int, bookmarked: Boolean)

    @Query("SELECT * FROM dictionary_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Int): DictionaryEntryEntity?

    @Query("SELECT COUNT(*) FROM dictionary_entries")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(entries: List<DictionaryEntryEntity>)
}
