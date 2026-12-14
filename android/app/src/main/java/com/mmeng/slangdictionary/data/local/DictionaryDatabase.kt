package com.mmeng.slangdictionary.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

@Database(
    entities = [DictionaryEntryEntity::class],
    version = 2,
    exportSchema = false
)
@TypeConverters(DictionaryTypeConverters::class)
abstract class DictionaryDatabase : RoomDatabase() {

    abstract fun dictionaryDao(): DictionaryDao

    companion object {
        private const val DB_NAME = "mm_eng_slang_dictionary.db"
        private const val SEED_ASSET = "dictionary_seed.json"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE dictionary_entries ADD COLUMN isBookmarked INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        @Volatile
        private var INSTANCE: DictionaryDatabase? = null

        private val json = Json { ignoreUnknownKeys = true }

        fun getInstance(context: Context): DictionaryDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(appContext: Context): DictionaryDatabase {
            val seedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            return Room.databaseBuilder(
                appContext,
                DictionaryDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        seedScope.launch {
                            seedFromAssets(appContext, getInstance(appContext).dictionaryDao())
                        }
                    }
                })
                .build()
        }

        suspend fun ensureSeeded(context: Context, dao: DictionaryDao) {
            if (dao.count() == 0) {
                seedFromAssets(context.applicationContext, dao)
            }
        }

        private suspend fun seedFromAssets(context: Context, dao: DictionaryDao) {
            val rawJson = context.assets.open(SEED_ASSET).bufferedReader().use { it.readText() }
            val entries = json.decodeFromString<List<DictionaryEntry>>(rawJson)
            dao.insertAll(entries.map { it.toEntity() })
        }
    }
}
