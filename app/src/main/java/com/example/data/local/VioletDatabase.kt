package com.example.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "cached_files",
    indices = [
        Index(value = ["categoryName"]),
        Index(value = ["lastModified"]),
        Index(value = ["isPinned"])
    ]
)
data class CachedFileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val uriString: String,
    val mediaContentUri: String = "",
    val parentFolder: String,
    val relativePath: String,
    val categoryName: String,
    val originName: String,
    val isInDownloads: Boolean = false,
    val isStarred: Boolean,
    val isPinned: Boolean = false,
    val isInSafeFolder: Boolean,
    val sourceTag: String
)

@Entity(tableName = "conversion_history")
data class ConversionRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceName: String,
    val sourceFormat: String,
    val targetFormat: String,
    val outputName: String,
    val outputUriString: String,
    val outputSizeBytes: Long,
    val timestamp: Long,
    val notes: String
)

data class StarredKeyRow(
    val id: String,
    val mediaContentUri: String
)

@Dao
interface CachedFileDao {
    @Query("SELECT * FROM cached_files ORDER BY lastModified DESC")
    fun observeAllFiles(): Flow<List<CachedFileEntity>>

    @Query("SELECT * FROM cached_files")
    suspend fun getAllSnapshot(): List<CachedFileEntity>

    @Query("SELECT id, mediaContentUri FROM cached_files WHERE isStarred = 1")
    suspend fun getStarredKeys(): List<StarredKeyRow>

    @Query("SELECT id, mediaContentUri FROM cached_files WHERE isPinned = 1")
    suspend fun getPinnedKeys(): List<StarredKeyRow>

    @Query("SELECT id FROM cached_files WHERE isInSafeFolder = 0")
    suspend fun getNonSafeIds(): List<String>

    @Query("SELECT * FROM cached_files WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CachedFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(files: List<CachedFileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: CachedFileEntity)

    @Query("DELETE FROM cached_files WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM cached_files WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM cached_files WHERE mediaContentUri = :mediaUri OR id = :mediaUri")
    suspend fun deleteByMediaUri(mediaUri: String)

    @Query("SELECT COUNT(*) FROM cached_files WHERE isInSafeFolder = 0")
    suspend fun getNonSafeCount(): Int

    @Query("DELETE FROM cached_files WHERE isInSafeFolder = 0")
    suspend fun clearNonSafeFiles()

    @Query("SELECT * FROM cached_files WHERE sizeBytes <= 0")
    suspend fun getZeroByteFiles(): List<CachedFileEntity>

    @Query("DELETE FROM cached_files WHERE sizeBytes <= 0")
    suspend fun deleteZeroByteFiles()

    @Query("UPDATE cached_files SET isStarred = :starred WHERE id = :id")
    suspend fun setStarred(id: String, starred: Boolean)

    @Query("UPDATE cached_files SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)
}

@Dao
interface ConversionHistoryDao {
    @Query("SELECT * FROM conversion_history ORDER BY timestamp DESC LIMIT 50")
    fun observeRecentConversions(): Flow<List<ConversionRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: ConversionRecordEntity)

    @Query("DELETE FROM conversion_history WHERE id = :id")
    suspend fun deleteRecord(id: Long)

    @Query("DELETE FROM conversion_history")
    suspend fun clearHistory()
}

@Entity(tableName = "trash_items")
data class TrashItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val originalPath: String,
    val trashFilePath: String,
    val parentFolder: String,
    val categoryName: String,
    val deletedAt: Long,
    val expiresAt: Long
)

@Dao
interface TrashDao {
    @Query("SELECT * FROM trash_items ORDER BY deletedAt DESC")
    fun observeTrashItems(): Flow<List<TrashItemEntity>>

    @Query("SELECT * FROM trash_items")
    suspend fun getAllSnapshot(): List<TrashItemEntity>

    @Query("SELECT * FROM trash_items WHERE expiresAt <= :nowMillis")
    suspend fun getExpired(nowMillis: Long): List<TrashItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<TrashItemEntity>)

    @Query("DELETE FROM trash_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM trash_items")
    suspend fun clearAll()
}

@Entity(tableName = "audio_playlists")
data class AudioPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long
)

@Entity(
    tableName = "audio_playlist_tracks",
    primaryKeys = ["playlistId", "fileId"],
    foreignKeys = [
        ForeignKey(
            entity = AudioPlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["playlistId"])]
)
data class AudioPlaylistTrackEntity(
    val playlistId: String,
    val fileId: String,
    val addedAt: Long
)

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM audio_playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<AudioPlaylistEntity>>

    @Query("SELECT * FROM audio_playlist_tracks ORDER BY addedAt ASC")
    fun observeAllPlaylistTracks(): Flow<List<AudioPlaylistTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: AudioPlaylistEntity)

    @Query("UPDATE audio_playlists SET name = :name WHERE id = :id")
    suspend fun renamePlaylist(id: String, name: String)

    @Query("DELETE FROM audio_playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTracks(tracks: List<AudioPlaylistTrackEntity>)

    @Query("DELETE FROM audio_playlist_tracks WHERE playlistId = :playlistId AND fileId = :fileId")
    suspend fun removeTrack(playlistId: String, fileId: String)

    @Query("DELETE FROM audio_playlist_tracks WHERE fileId IN (:fileIds)")
    suspend fun removeTracksForDeletedFiles(fileIds: List<String>)

    @Query("UPDATE OR REPLACE audio_playlist_tracks SET fileId = :newFileId WHERE fileId = :oldFileId")
    suspend fun reassignTrackFileId(oldFileId: String, newFileId: String)
}

@Database(
    entities = [
        CachedFileEntity::class,
        ConversionRecordEntity::class,
        TrashItemEntity::class,
        AudioPlaylistEntity::class,
        AudioPlaylistTrackEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class VioletFilesDatabase : RoomDatabase() {
    abstract fun cachedFileDao(): CachedFileDao
    abstract fun conversionHistoryDao(): ConversionHistoryDao
    abstract fun trashDao(): TrashDao
    abstract fun playlistDao(): PlaylistDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `trash_items` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `name` TEXT NOT NULL,
                        `extension` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `originalPath` TEXT NOT NULL,
                        `trashFilePath` TEXT NOT NULL,
                        `parentFolder` TEXT NOT NULL,
                        `categoryName` TEXT NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `expiresAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audio_playlists` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audio_playlist_tracks` (
                        `playlistId` TEXT NOT NULL,
                        `fileId` TEXT NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `fileId`),
                        FOREIGN KEY(`playlistId`) REFERENCES `audio_playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_audio_playlist_tracks_playlistId` ON `audio_playlist_tracks` (`playlistId`)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cached_files` ADD COLUMN `isPinned` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_files_categoryName` ON `cached_files` (`categoryName`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_files_lastModified` ON `cached_files` (`lastModified`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_files_isPinned` ON `cached_files` (`isPinned`)")
            }
        }
    }
}
