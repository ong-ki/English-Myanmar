package com.mmeng.slangdictionary.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** A search the user made. Ids only grow, so the highest one is the latest. */
@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val term: String
)

@Dao
interface RecentSearchDao {

    @Query("SELECT term FROM recent_searches ORDER BY id DESC")
    fun observeTerms(): Flow<List<String>>

    @Query("SELECT term FROM recent_searches ORDER BY id DESC")
    suspend fun terms(): List<String>

    @Insert
    suspend fun insert(search: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE term = :term COLLATE NOCASE")
    suspend fun delete(term: String)

    @Query("DELETE FROM recent_searches WHERE id NOT IN (SELECT id FROM recent_searches ORDER BY id DESC LIMIT :count)")
    suspend fun keepLatest(count: Int)

    @Query("DELETE FROM recent_searches")
    suspend fun clear()

    /** Puts [term] at the top, in place of any older copy and of [replaced]. */
    @Transaction
    suspend fun record(term: String, replaced: String?) {
        replaced?.let { delete(it) }
        delete(term)
        insert(RecentSearchEntity(term = term))
        keepLatest(MAX_RECENT_SEARCHES)
    }

    /** Brings cleared [terms] back, newest first, below anything searched since. */
    @Transaction
    suspend fun restore(terms: List<String>) {
        val all = (terms() + terms).distinctBy { it.lowercase() }
        clear()
        all.asReversed().forEach { insert(RecentSearchEntity(term = it)) }
        keepLatest(MAX_RECENT_SEARCHES)
    }
}

private const val MAX_RECENT_SEARCHES = 25
