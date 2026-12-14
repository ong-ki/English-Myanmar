package com.mmeng.slangdictionary.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mmeng.slangdictionary.domain.model.DictionaryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@Database(
    entities = [DictionaryEntryEntity::class, RecentSearchEntity::class],
    version = 4,
    exportSchema = false
)
@TypeConverters(DictionaryTypeConverters::class)
abstract class DictionaryDatabase : RoomDatabase() {

    abstract fun dictionaryDao(): DictionaryDao

    abstract fun recentSearchDao(): RecentSearchDao

    companion object {
        private const val DB_NAME = "mm_eng_slang_dictionary.db"
        private const val SEED_ASSET = "dictionary_seed.json"
        private const val SEED_PREFS = "dictionary_seed"
        private const val KEY_SEEDED_AT = "seeded_for_app_update_time"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE dictionary_entries ADD COLUMN isBookmarked INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE dictionary_entries ADD COLUMN audioAsset TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS recent_searches " +
                        "(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, term TEXT NOT NULL)"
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
            return Room.databaseBuilder(
                appContext,
                DictionaryDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
        }

        /**
         * Loads the bundled dictionary on first launch and again after every app update, so existing
         * installs also receive new entries, corrections and audio.
         */
        suspend fun ensureSeeded(context: Context, dao: DictionaryDao) = withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences(SEED_PREFS, Context.MODE_PRIVATE)
            val installedAt = context.packageManager
                .getPackageInfo(context.packageName, 0)
                .lastUpdateTime
            if (dao.count() > 0 && prefs.getLong(KEY_SEEDED_AT, 0L) == installedAt) return@withContext

            val rawJson = context.assets.open(SEED_ASSET).bufferedReader().use { it.readText() }
            val entries = json.decodeFromString<List<DictionaryEntry>>(rawJson)
            dao.refreshContent(entries.map { it.toEntity() })
            prefs.edit().putLong(KEY_SEEDED_AT, installedAt).apply()
        }
    }
}
