package com.xstudio.app.data.local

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

@Entity(tableName = "enhancement_history")
data class EnhancementHistoryEntity(
    @PrimaryKey val id: String,
    val mediaType: String,
    val originalUri: String,
    val enhancedFilePath: String,
    val resolutionLabel: String,
    val fpsLabel: String? = null,
    val isFavorite: Boolean = false,
    val createdAtEpochMs: Long,
    val expiresAtEpochMs: Long?
)

@Entity(tableName = "motion_projects")
data class MotionProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val projectType: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val durationMs: Int,
    val layerCount: Int,
    val thumbnailPath: String? = null,
    val compositionJson: String,
    val isTemplate: Boolean = false,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Dao
interface HistoryDao {
    // Expired photo rows are hidden immediately; the cleanup worker removes them (and their files) shortly after.
    // Rows with a NULL expiry (videos) are always shown.
    @Query(
        "SELECT * FROM enhancement_history " +
            "WHERE expiresAtEpochMs IS NULL OR expiresAtEpochMs > (CAST(strftime('%s','now') AS INTEGER) * 1000) " +
            "ORDER BY createdAtEpochMs DESC"
    )
    fun observeAllHistory(): Flow<List<EnhancementHistoryEntity>>

    @Query(
        "SELECT * FROM enhancement_history WHERE isFavorite = 1 " +
            "AND (expiresAtEpochMs IS NULL OR expiresAtEpochMs > (CAST(strftime('%s','now') AS INTEGER) * 1000)) " +
            "ORDER BY createdAtEpochMs DESC"
    )
    fun observeFavorites(): Flow<List<EnhancementHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(item: EnhancementHistoryEntity)

    @Query("UPDATE enhancement_history SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM enhancement_history WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM enhancement_history WHERE mediaType = 'PHOTO' AND expiresAtEpochMs IS NOT NULL AND expiresAtEpochMs <= :nowMs")
    suspend fun getExpiredPhotoItems(nowMs: Long): List<EnhancementHistoryEntity>
}

@Dao
interface MotionProjectDao {
    @Query("SELECT * FROM motion_projects WHERE isTemplate = 0 ORDER BY updatedAtEpochMs DESC")
    fun observeProjects(): Flow<List<MotionProjectEntity>>

    @Query("SELECT * FROM motion_projects WHERE isTemplate = 1 ORDER BY updatedAtEpochMs DESC")
    fun observeTemplates(): Flow<List<MotionProjectEntity>>

    @Query("SELECT * FROM motion_projects WHERE isTemplate = 0 ORDER BY updatedAtEpochMs DESC LIMIT :limit")
    fun observeRecentProjects(limit: Int = 10): Flow<List<MotionProjectEntity>>

    @Query("SELECT * FROM motion_projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MotionProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(project: MotionProjectEntity)

    @Query("UPDATE motion_projects SET name = :newName, updatedAtEpochMs = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, newName: String, updatedAt: Long)

    @Query("DELETE FROM motion_projects WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [EnhancementHistoryEntity::class, MotionProjectEntity::class],
    version = 2,
    exportSchema = false
)
abstract class XStudioDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
    abstract fun motionProjectDao(): MotionProjectDao

    companion object {
        @Volatile
        private var INSTANCE: XStudioDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `motion_projects` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `projectType` TEXT NOT NULL,
                        `width` INTEGER NOT NULL,
                        `height` INTEGER NOT NULL,
                        `fps` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `layerCount` INTEGER NOT NULL,
                        `thumbnailPath` TEXT,
                        `compositionJson` TEXT NOT NULL,
                        `isTemplate` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): XStudioDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    XStudioDatabase::class.java,
                    "xstudio_native.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
    }
}
