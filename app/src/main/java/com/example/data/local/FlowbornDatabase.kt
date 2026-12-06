package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "library_items")
data class LibraryEntity(
    @PrimaryKey val mediaId: Int,
    val title: String,
    val cover: String,
    val banner: String,
    val kind: String,
    val format: String,
    val status: String,
    val readingStatus: String,
    val chaptersTotal: Int?,
    val averageScore: Int?,
    val savedAt: Long,
    val canonicalKey: String = "",
    val aniListId: Int? = null,
    val malId: Int? = null,
    val kitsuId: String? = null,
    val chaptersRead: Int = 0,
)

@Entity(tableName = "reading_history")
data class HistoryEntity(
    @PrimaryKey val mediaId: Int,
    val title: String,
    val cover: String,
    val itemId: String,
    val chapterLabel: String,
    val sourceId: String,
    val pageIndex: Int,
    val totalPages: Int,
    val updatedAt: Long,
    val canonicalKey: String = "",
    val chapterNumber: String = "",
    val aniListId: Int? = null,
    val malId: Int? = null,
    val kitsuId: String? = null,
)

@Entity(tableName = "feed_cache")
data class FeedCacheEntity(
    @PrimaryKey val cacheKey: String,
    val jsonPayload: String,
    val updatedAt: Long,
)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library_items ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<LibraryEntity>>

    @Query("SELECT * FROM library_items ORDER BY savedAt DESC")
    suspend fun getAllSnapshot(): List<LibraryEntity>

    @Query("SELECT * FROM library_items WHERE mediaId = :mediaId LIMIT 1")
    fun observeById(mediaId: Int): Flow<LibraryEntity?>

    @Query(
        """
        SELECT * FROM library_items
        WHERE mediaId = :mediaId
           OR (:canonicalKey != '' AND canonicalKey = :canonicalKey)
           OR (:aniListId IS NOT NULL AND aniListId = :aniListId)
           OR (:malId IS NOT NULL AND malId = :malId)
           OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId)
        ORDER BY savedAt DESC LIMIT 1
        """
    )
    fun observeMatching(
        mediaId: Int,
        canonicalKey: String,
        aniListId: Int?,
        malId: Int?,
        kitsuId: String?,
    ): Flow<LibraryEntity?>

    @Query("SELECT * FROM library_items WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getById(mediaId: Int): LibraryEntity?

    @Query(
        """
        SELECT * FROM library_items
        WHERE mediaId = :mediaId
           OR (:canonicalKey != '' AND canonicalKey = :canonicalKey)
           OR (:aniListId IS NOT NULL AND aniListId = :aniListId)
           OR (:malId IS NOT NULL AND malId = :malId)
           OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId)
        ORDER BY savedAt DESC LIMIT 1
        """
    )
    suspend fun findMatching(
        mediaId: Int,
        canonicalKey: String,
        aniListId: Int?,
        malId: Int?,
        kitsuId: String?,
    ): LibraryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: LibraryEntity)

    @Query("DELETE FROM library_items WHERE mediaId = :mediaId")
    suspend fun deleteById(mediaId: Int)

    @Query("DELETE FROM library_items WHERE mediaId = :mediaId OR (:canonicalKey != '' AND canonicalKey = :canonicalKey)")
    suspend fun deleteMatching(mediaId: Int, canonicalKey: String)

    @Query("DELETE FROM library_items")
    suspend fun clearAll()
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM reading_history ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM reading_history WHERE mediaId = :mediaId LIMIT 1")
    fun observeByMediaId(mediaId: Int): Flow<HistoryEntity?>

    @Query(
        """
        SELECT * FROM reading_history
        WHERE mediaId = :mediaId
           OR (:canonicalKey != '' AND canonicalKey = :canonicalKey)
           OR (:aniListId IS NOT NULL AND aniListId = :aniListId)
           OR (:malId IS NOT NULL AND malId = :malId)
           OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId)
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    fun observeMatching(
        mediaId: Int,
        canonicalKey: String,
        aniListId: Int?,
        malId: Int?,
        kitsuId: String?,
    ): Flow<HistoryEntity?>

    @Query("SELECT * FROM reading_history WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getByMediaId(mediaId: Int): HistoryEntity?

    @Query(
        """
        SELECT * FROM reading_history
        WHERE mediaId = :mediaId
           OR (:canonicalKey != '' AND canonicalKey = :canonicalKey)
           OR (:aniListId IS NOT NULL AND aniListId = :aniListId)
           OR (:malId IS NOT NULL AND malId = :malId)
           OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId)
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun findMatching(
        mediaId: Int,
        canonicalKey: String,
        aniListId: Int?,
        malId: Int?,
        kitsuId: String?,
    ): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: HistoryEntity)

    @Query("DELETE FROM reading_history WHERE mediaId = :mediaId")
    suspend fun deleteByMediaId(mediaId: Int)

    @Query("DELETE FROM reading_history")
    suspend fun clearAll()
}

@Dao
interface FeedCacheDao {
    @Query("SELECT * FROM feed_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): FeedCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: FeedCacheEntity)

    @Query("DELETE FROM feed_cache")
    suspend fun clearAll()
}

@Database(
    entities = [LibraryEntity::class, HistoryEntity::class, FeedCacheEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class FlowbornDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun historyDao(): HistoryDao
    abstract fun feedCacheDao(): FeedCacheDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE library_items ADD COLUMN canonicalKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE library_items ADD COLUMN aniListId INTEGER")
                db.execSQL("ALTER TABLE library_items ADD COLUMN malId INTEGER")
                db.execSQL("ALTER TABLE library_items ADD COLUMN kitsuId TEXT")
                db.execSQL("ALTER TABLE reading_history ADD COLUMN canonicalKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE reading_history ADD COLUMN chapterNumber TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE reading_history ADD COLUMN aniListId INTEGER")
                db.execSQL("ALTER TABLE reading_history ADD COLUMN malId INTEGER")
                db.execSQL("ALTER TABLE reading_history ADD COLUMN kitsuId TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE library_items ADD COLUMN chaptersRead INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun build(context: Context): FlowbornDatabase =
            Room.databaseBuilder(context, FlowbornDatabase::class.java, "flowborn_manga.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
