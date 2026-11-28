package com.dev.alamin.tgdrive.app.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * One row per stored file. A row points at one Telegram message (the uploaded
 * document) in its category channel. The same row also carries versioning
 * (groupId + version), trash state, encryption state and chunk info.
 */
@Entity(tableName = "drive_files")
data class DriveFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val mimeType: String,
    val size: Long,
    /** SHA-256 of the original (pre-encryption) file bytes. Used for dedup. */
    val sha256: String,
    /** TDLib RemoteFile.id — the Telegram-side file handle. */
    val remoteFileId: String,
    /** Message id of the uploaded document inside its category channel. */
    val messageId: Long,
    val channelId: Long,
    /** Human-readable channel title, e.g. "TGDrive Videos" — shown on file cards. */
    val channelTitle: String = "",
    /** TDLib-side integer file id (needed for DownloadFile). */
    val tdFileId: Int = 0,
    val encrypted: Boolean,
    /** Files with the same name in the same category share a groupId. */
    val groupId: String,
    val version: Int,
    /** JSON array of message ids, one per chunk, for files split over 2 GB. "[]" otherwise. */
    val chunkMessageIds: String = "[]",
    val chunkCount: Int = 0,
    val isTrashed: Boolean = false,
    val trashedAt: Long? = null,
    val createdAt: Long
)

/** Persisted upload job, so a paused upload can be resumed after the app restarts. */
@Entity(tableName = "uploads")
data class UploadEntity(
    @PrimaryKey val id: String,
    val localUri: String,
    val name: String,
    val category: String,
    val mimeType: String,
    val size: Long,
    val sha256: String,
    /** QUEUED, UPLOADING, PAUSED, DONE, FAILED */
    val status: String,
    val createdAt: Long
)

@Dao
interface DriveFileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(file: DriveFileEntity): Long

    @Update
    suspend fun update(file: DriveFileEntity)

    @Query("DELETE FROM drive_files WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM drive_files WHERE id = :id")
    suspend fun getById(id: Long): DriveFileEntity?

    @Query("SELECT * FROM drive_files WHERE isTrashed = 0 ORDER BY createdAt DESC")
    fun getAll(): Flow<List<DriveFileEntity>>

    @Query("SELECT * FROM drive_files WHERE category = :category AND isTrashed = 0 ORDER BY createdAt DESC")
    fun getByCategory(category: String): Flow<List<DriveFileEntity>>

    @Query(
        "SELECT * FROM drive_files WHERE isTrashed = 0 " +
            "AND (:category = 'All' OR category = :category) " +
            "AND name LIKE '%' || :query || '%' ORDER BY createdAt DESC"
    )
    fun search(query: String, category: String): Flow<List<DriveFileEntity>>

    @Query("SELECT * FROM drive_files WHERE sha256 = :hash AND isTrashed = 0 LIMIT 1")
    suspend fun getByHash(hash: String): DriveFileEntity?

    @Query("SELECT * FROM drive_files WHERE groupId = :groupId ORDER BY version DESC")
    suspend fun getVersions(groupId: String): List<DriveFileEntity>

    @Query("SELECT MAX(version) FROM drive_files WHERE groupId = :groupId")
    suspend fun maxVersion(groupId: String): Int?

    @Query("SELECT * FROM drive_files WHERE isTrashed = 1 ORDER BY trashedAt DESC")
    fun getTrashed(): Flow<List<DriveFileEntity>>

    @Query("SELECT * FROM drive_files WHERE isTrashed = 1 AND trashedAt < :before")
    suspend fun getTrashedOlderThan(before: Long): List<DriveFileEntity>

    @Query("SELECT category, COUNT(*) AS c FROM drive_files WHERE isTrashed = 0 GROUP BY category")
    fun countByCategory(): Flow<List<CategoryCount>>

    @Query("SELECT category, COALESCE(SUM(size), 0) AS s FROM drive_files WHERE isTrashed = 0 GROUP BY category")
    fun sizeByCategory(): Flow<List<CategorySize>>

    @Query("SELECT COALESCE(SUM(size), 0) FROM drive_files WHERE isTrashed = 0")
    fun totalSize(): Flow<Long>

    @Query("SELECT COUNT(*) FROM drive_files WHERE isTrashed = 0")
    fun totalCount(): Flow<Int>
}

data class CategoryCount(val category: String, val c: Int)

data class CategorySize(val category: String, val s: Long)

@Dao
interface UploadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(upload: UploadEntity)

    @Update
    suspend fun update(upload: UploadEntity)

    @Query("DELETE FROM uploads WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM uploads WHERE status IN ('QUEUED', 'UPLOADING', 'PAUSED') ORDER BY createdAt ASC")
    fun getActive(): Flow<List<UploadEntity>>

    @Query("SELECT * FROM uploads WHERE id = :id")
    suspend fun getById(id: String): UploadEntity?
}
