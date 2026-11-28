package com.dev.alamin.tgdrive.app.data.repo

import android.content.Context
import android.net.Uri
import com.dev.alamin.tgdrive.app.data.Category
import com.dev.alamin.tgdrive.app.data.SettingsStore
import com.dev.alamin.tgdrive.app.data.crypto.CryptoManager
import com.dev.alamin.tgdrive.app.data.db.AppDatabase
import com.dev.alamin.tgdrive.app.data.db.DriveFileEntity
import com.dev.alamin.tgdrive.app.data.db.UploadEntity
import com.dev.alamin.tgdrive.app.data.telegram.CHUNK_BYTES
import com.dev.alamin.tgdrive.app.data.telegram.ChunkUtil
import com.dev.alamin.tgdrive.app.data.telegram.HashUtil
import com.dev.alamin.tgdrive.app.data.telegram.SentDocument
import com.dev.alamin.tgdrive.app.data.telegram.TELEGRAM_MAX_FILE_BYTES
import com.dev.alamin.tgdrive.app.data.telegram.TelegramClient
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.json.JSONArray

/** One upload job as the UI sees it. */
data class UploadProgress(
    val uploadId: String,
    val name: String,
    val sent: Long,
    val total: Long,
    val status: String
)

sealed class UploadOutcome {
    data class Uploaded(val file: DriveFileEntity) : UploadOutcome()
    data class AlreadyExists(val file: DriveFileEntity) : UploadOutcome()
}

/**
 * Everything TGDrive does with files goes through here: the repository owns
 * the order of operations (hash → dedup → encrypt → split → upload → store)
 * and the matching reverse order on download.
 */
class DriveRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val telegram: TelegramClient,
    private val crypto: CryptoManager
) {
    private val filesDao = db.driveFileDao()
    private val uploadsDao = db.uploadDao()

    val allFiles: Flow<List<DriveFileEntity>> = filesDao.getAll()
    val trashedFiles: Flow<List<DriveFileEntity>> = filesDao.getTrashed()
    val activeUploads: Flow<List<UploadEntity>> = uploadsDao.getActive()
    val totalSize: Flow<Long> = filesDao.totalSize()
    val totalCount: Flow<Int> = filesDao.totalCount()
    val countByCategory: Flow<List<com.dev.alamin.tgdrive.app.data.db.CategoryCount>> =
        filesDao.countByCategory()
    val sizeByCategory: Flow<List<com.dev.alamin.tgdrive.app.data.db.CategorySize>> =
        filesDao.sizeByCategory()

    fun filesByCategory(category: String): Flow<List<DriveFileEntity>> =
        filesDao.getByCategory(category)

    fun search(query: String, category: String): Flow<List<DriveFileEntity>> =
        filesDao.search(query, category)

    /**
     * Make sure the category channel exists before an upload. A stored
     * channel id is NOT trusted blindly: it is checked with GetChat first,
     * because a channel deleted in Telegram (or an id from another account)
     * would otherwise make every upload fail with a cryptic TDLib error
     * and nothing would ever arrive. A stale id is re-created (private).
     * Returns the channel id, or a failure with the real error text.
     */
    suspend fun ensureChannel(category: String): Result<Long> = runCatching {
        val stored = settings.channelId(category)
        if (stored != 0L && telegram.chatExists(stored)) return@runCatching stored
        val current = Category.ALL.associateWith { settings.channelId(it) }.toMutableMap()
        if (stored != 0L) current[category] = 0L // stale id → create fresh
        val map = telegram.ensureCategoryChannels(current).getOrThrow()
        for ((cat, id) in map) settings.saveChannelId(cat, id)
        settings.setChannelsReady(true)
        map[category] ?: throw IllegalStateException(
            "Could not create the $category channel"
        )
    }

    /**
     * Put all five category channels into the ONE "TGDrive" chat folder in
     * Telegram (account-level — the folder shows in every Telegram app).
     * The folder id is stored in DataStore so later runs reuse it.
     */
    suspend fun ensureDriveFolder(): Result<Int> = runCatching {
        val channelIds = Category.ALL.map { settings.channelId(it) }.filter { it != 0L }
        require(channelIds.isNotEmpty()) { "No category channels exist yet" }
        val folderId = telegram.ensureDriveFolder(
            channelIds,
            settings.folderIdValue()
        ).getOrThrow()
        settings.saveFolderId(folderId)
        folderId
    }

    suspend fun getFile(id: Long): DriveFileEntity? = filesDao.getById(id)

    suspend fun getVersions(groupId: String): List<DriveFileEntity> =
        filesDao.getVersions(groupId)

    /** Copy a SAF / picker uri into the app cache so TDLib can read it by path.
     * This is a TEMPORARY stream copy, not a permanent download: the file is
     * named with a random prefix and the caller deletes it after the upload
     * finishes (see TgDriveViewModel.uploadPicked and AutoBackupWorker).
     * Photos picked from Google Photos (cloud-backed) stream through here
     * the same way — the bytes pass through the phone, but nothing is kept. */
    fun copyUriToCache(uri: Uri, name: String): File {
        val dir = File(context.cacheDir, "upload").apply { mkdirs() }
        val dest = File(dir, "${UUID.randomUUID()}_$name")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Could not read the picked file")
        return dest
    }

    /**
     * Upload [sourceFile] into [category].
     * Order: SHA-256 → dedup check → optional encryption → optional split
     * (over 2 GB) → upload each part to the category channel → store the row.
     * A file with the same name in the same category becomes a new version.
     */
    suspend fun uploadFile(
        sourceFile: File,
        displayName: String,
        category: String,
        mimeType: String,
        encrypt: Boolean,
        onProgress: (sent: Long, total: Long) -> Unit
    ): UploadOutcome {
        val hash = HashUtil.sha256(sourceFile)
        val existing = filesDao.getByHash(hash)
        if (existing != null) return UploadOutcome.AlreadyExists(existing)

        val channelId = settings.channelId(category)
        require(channelId != 0L) { "Category channel is not set up yet — log in first" }

        val uploadId = UUID.randomUUID().toString()
        uploadsDao.insert(
            UploadEntity(
                id = uploadId,
                localUri = sourceFile.absolutePath,
                name = displayName,
                category = category,
                mimeType = mimeType,
                size = sourceFile.length(),
                sha256 = hash,
                status = "UPLOADING",
                createdAt = System.currentTimeMillis()
            )
        )
        try {
            // Encrypt first (chunking then applies to the encrypted bytes).
            val workDir = File(context.cacheDir, "work-$uploadId").apply { mkdirs() }
            val uploadSource = if (encrypt) {
                val encrypted = File(workDir, "$displayName.enc")
                crypto.encryptFile(sourceFile, encrypted)
                encrypted
            } else {
                sourceFile
            }

            val groupId = groupIdFor(displayName, category)
            val version = (filesDao.maxVersion(groupId) ?: 0) + 1
            val now = System.currentTimeMillis()

            if (uploadSource.length() > TELEGRAM_MAX_FILE_BYTES) {
                // Split-and-join: each chunk is its own document message.
                val parts = ChunkUtil.split(uploadSource, File(workDir, "parts"))
                val chunkMessageIds = mutableListOf<Long>()
                var first: com.dev.alamin.tgdrive.app.data.telegram.SentDocument? = null
                var sentSoFar = 0L
                val total = uploadSource.length()
                for ((index, part) in parts.withIndex()) {
                    val sent = telegram.uploadDocument(
                        channelId,
                        part,
                        "$displayName (part ${index + 1}/${parts.size})"
                    ) { sentBytes, _ ->
                        onProgress(sentSoFar + sentBytes, total)
                    }.getOrThrow()
                    if (first == null) first = sent
                    chunkMessageIds.add(sent.messageId)
                    sentSoFar += part.length()
                    onProgress(sentSoFar, total)
                }
                val firstSent = first!!
                // Hard guard: only a confirmed message in the exact channel
                // may be recorded (see confirmDelivery).
                confirmDelivery(firstSent, channelId, displayName)
                val entity = DriveFileEntity(
                    name = displayName,
                    category = category,
                    mimeType = mimeType,
                    size = sourceFile.length(),
                    sha256 = hash,
                    remoteFileId = firstSent.remoteFileId,
                    messageId = firstSent.messageId,
                    channelId = channelId,
                    channelTitle = com.dev.alamin.tgdrive.app.data.Category.channelTitle(category),
                    tdFileId = firstSent.tdFileId,
                    encrypted = encrypt,
                    groupId = groupId,
                    version = version,
                    chunkMessageIds = JSONArray(chunkMessageIds).toString(),
                    chunkCount = parts.size,
                    createdAt = now
                )
                val id = filesDao.insert(entity)
                uploadsDao.deleteById(uploadId)
                workDir.deleteRecursively()
                return UploadOutcome.Uploaded(entity.copy(id = id))
            }

            val sent = telegram.uploadDocument(
                channelId,
                uploadSource,
                displayName,
                onProgress
            ).getOrThrow()
            // Hard guard: only a confirmed message in the exact channel
            // may be recorded (see confirmDelivery).
            confirmDelivery(sent, channelId, displayName)
            val entity = DriveFileEntity(
                name = displayName,
                category = category,
                mimeType = mimeType,
                size = sourceFile.length(),
                sha256 = hash,
                remoteFileId = sent.remoteFileId,
                messageId = sent.messageId,
                channelId = channelId,
                channelTitle = com.dev.alamin.tgdrive.app.data.Category.channelTitle(category),
                tdFileId = sent.tdFileId,
                encrypted = encrypt,
                groupId = groupId,
                version = version,
                createdAt = now
            )
            val id = filesDao.insert(entity)
            uploadsDao.deleteById(uploadId)
            if (encrypt) workDir.deleteRecursively()
            return UploadOutcome.Uploaded(entity.copy(id = id))
        } catch (e: CancellationException) {
            // Pause: keep the job row as PAUSED so it can be resumed later.
            // TDLib resumes a re-sent file from the parts it already uploaded.
            uploadsDao.getById(uploadId)?.let {
                uploadsDao.update(it.copy(status = "PAUSED"))
            }
            throw e
        } catch (e: Exception) {
            uploadsDao.getById(uploadId)?.let {
                uploadsDao.update(it.copy(status = "FAILED"))
            }
            throw e
        }
    }

    /**
     * Hard guard (v1.2): a file is recorded in Room ONLY when Telegram
     * confirms the message landed in the exact channel it was sent to.
     * If TDLib returns a message with no id, or a message in a different
     * chat, the upload counts as failed and no row is ever written — the
     * app can never show a file in Files that is not in the channel.
     */
    private fun confirmDelivery(sent: SentDocument, channelId: Long, displayName: String) {
        require(sent.messageId > 0) {
            "Telegram returned no message id for $displayName — not saving"
        }
        require(sent.chatId == channelId) {
            "Telegram put $displayName in chat ${sent.chatId}, not the " +
                "channel $channelId — not saving"
        }
        android.util.Log.d(
            "TGDrive",
            "Uploaded $displayName → channel $channelId msg ${sent.messageId}"
        )
    }

    /** Re-run a paused upload from its stored local path. */
    suspend fun resumeUpload(
        upload: UploadEntity,
        onProgress: (sent: Long, total: Long) -> Unit
    ): UploadOutcome {
        val file = File(upload.localUri)
        require(file.exists()) { "Original file is gone — pick it again to upload" }
        uploadsDao.deleteById(upload.id)
        val encrypt = settings.encryptionEnabled.first() && crypto.unlocked.value
        return uploadFile(file, upload.name, upload.category, upload.mimeType, encrypt, onProgress)
    }

    suspend fun markUploadPaused(uploadId: String) {
        uploadsDao.getById(uploadId)?.let {
            uploadsDao.update(it.copy(status = "PAUSED"))
        }
    }

    /**
     * Download a stored file into [destDir] and return the ready-to-open file.
     * Chunks are downloaded one by one and joined; encrypted files are
     * decrypted after the bytes are complete.
     */
    suspend fun downloadFile(
        file: DriveFileEntity,
        destDir: File,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): File {
        destDir.mkdirs()
        val finalFile = File(destDir, file.name)
        if (finalFile.exists() && finalFile.length() == file.size) return finalFile

        val workDir = File(context.cacheDir, "dl-${file.id}").apply { mkdirs() }
        if (file.chunkCount > 0) {
            val messageIds = JSONArray(file.chunkMessageIds).let { arr ->
                List(arr.length()) { i -> arr.getLong(i) }
            }
            val parts = mutableListOf<File>()
            var downloadedSoFar = 0L
            for ((index, messageId) in messageIds.withIndex()) {
                val part = downloadMessageFile(file, messageId, workDir, index) { d, t ->
                    onProgress(downloadedSoFar + d, file.size)
                }
                parts.add(part)
                downloadedSoFar += part.length()
                onProgress(downloadedSoFar, file.size)
            }
            val joined = File(workDir, "joined")
            ChunkUtil.join(parts, joined)
            if (file.encrypted) {
                crypto.decryptFile(joined, finalFile)
            } else {
                joined.copyTo(finalFile, overwrite = true)
            }
            workDir.deleteRecursively()
        } else {
            val downloaded = File(workDir, "file")
            telegram.downloadFile(file.tdFileId, downloaded, onProgress).getOrThrow()
            if (file.encrypted) {
                crypto.decryptFile(downloaded, finalFile)
            } else {
                downloaded.copyTo(finalFile, overwrite = true)
            }
            workDir.deleteRecursively()
        }
        return finalFile
    }

    private suspend fun downloadMessageFile(
        file: DriveFileEntity,
        messageId: Long,
        workDir: File,
        index: Int,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): File {
        // A chunk message holds its own document; resolve its TDLib file id
        // through the message itself. The first chunk reuses the stored id.
        val tdId = if (index == 0) file.tdFileId else resolveTdFileId(file, messageId)
        val dest = File(workDir, "part$index")
        return telegram.downloadFile(tdId, dest, onProgress).getOrThrow()
    }

    /** Chunk messages after the first one: read the document id back from the message. */
    private suspend fun resolveTdFileId(file: DriveFileEntity, messageId: Long): Int =
        telegram.resolveMessageFileId(file.channelId, messageId)

    /** Share link for a file (t.me/c/... when Telegram provides one). */
    suspend fun shareLink(file: DriveFileEntity): Result<String> =
        telegram.getMessageLink(file.channelId, file.messageId)

    /** Move to Trash — kept 30 days, restorable, then permanently deleted. */
    suspend fun moveToTrash(file: DriveFileEntity) {
        filesDao.update(file.copy(isTrashed = true, trashedAt = System.currentTimeMillis()))
    }

    suspend fun restoreFromTrash(file: DriveFileEntity) {
        filesDao.update(file.copy(isTrashed = false, trashedAt = null))
    }

    /** Permanently delete: remove the Telegram message(s) and the local row. */
    suspend fun deletePermanently(file: DriveFileEntity) {
        val messageIds = if (file.chunkCount > 0) {
            JSONArray(file.chunkMessageIds).let { arr ->
                LongArray(arr.length()) { i -> arr.getLong(i) }
            }
        } else {
            longArrayOf(file.messageId)
        }
        runCatching { telegram.deleteMessages(file.channelId, messageIds).getOrThrow() }
        filesDao.deleteById(file.id)
    }

    /** Delete everything in Trash older than 30 days. Runs on app start. */
    suspend fun purgeOldTrash() {
        val cutoff = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
        for (old in filesDao.getTrashedOlderThan(cutoff)) {
            deletePermanently(old)
        }
    }

    private suspend fun groupIdFor(name: String, category: String): String {
        // A version group is keyed by name + category; the first upload of a
        // name creates the group, later uploads of the same name join it.
        val existing = filesDao.search(name, category).first()
            .firstOrNull { it.name == name && it.category == category }
        return existing?.groupId ?: "$category::$name"
    }
}
