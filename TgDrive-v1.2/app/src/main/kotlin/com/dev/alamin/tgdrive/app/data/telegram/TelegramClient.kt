package com.dev.alamin.tgdrive.app.data.telegram

import java.io.File
import kotlinx.coroutines.flow.StateFlow

/** Authorization state of the Telegram account, as the UI needs to see it. */
sealed class AuthState {
    object Unknown : AuthState()
    object NeedApiKeys : AuthState()
    object WaitPhone : AuthState()
    data class WaitCode(val phoneNumber: String) : AuthState()
    data class WaitPassword(val hint: String) : AuthState()
    object Ready : AuthState()
    data class Error(val message: String) : AuthState()
}

data class SentDocument(
    val messageId: Long,
    val chatId: Long,
    val remoteFileId: String,
    val tdFileId: Int
)

/**
 * A thumbnail reference for a Telegram document message, resolved from the
 * message itself. Ground truth (TDLib core 0.1.3 AAR, verified 2026-11-28):
 * TdApi.Document has `thumbnail: TdApi$Thumbnail?` (with `file: TdApi$File`)
 * and `minithumbnail: TdApi$Minithumbnail?` (with raw JPEG `data: ByteArray`).
 * Prefer [miniBytes] — no download needed; fall back to [tdFileId].
 */
data class ThumbRef(
    val tdFileId: Int?,
    val miniBytes: ByteArray?
)

/**
 * The single seam between TGDrive and Telegram. The app only ever talks to
 * this interface; the TDLib implementation behind it can be swapped without
 * touching the repository, the workers or the UI.
 */
interface TelegramClient {
    val authState: StateFlow<AuthState>

    /** Start TDLib and send api_id / api_hash. Must be called once per app start. */
    suspend fun start(apiId: Int, apiHash: String): Result<Unit>

    suspend fun sendPhoneNumber(phone: String): Result<Unit>
    suspend fun sendCode(code: String): Result<Unit>
    suspend fun sendPassword(password: String): Result<Unit>
    suspend fun logout()

    /** Create the five private category channels on first login, return id per category. */
    suspend fun ensureCategoryChannels(existing: Map<String, Long>): Result<Map<String, Long>>

    /**
     * Put all category channels into ONE Telegram chat folder named "TGDrive".
     * Creates the folder on first run (returns its id) or reuses the stored
     * folder id, merging in any missing channels. Folders are account-level,
     * so the TGDrive folder shows in every Telegram app on this account.
     */
    suspend fun ensureDriveFolder(
        channelIds: List<Long>,
        storedFolderId: Int
    ): Result<Int>

    /**
     * Upload a local file as a document message into a channel.
     * Progress is reported through the single active-upload listener (uploads
     * are serialised by the repository, so one listener is enough).
     */
    suspend fun uploadDocument(
        channelId: Long,
        file: File,
        caption: String,
        onProgress: (sent: Long, total: Long) -> Unit
    ): Result<SentDocument>

    /** Download a file by its TDLib integer id into [dest]. */
    suspend fun downloadFile(
        tdFileId: Int,
        dest: File,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): Result<File>

    /** Public message link (t.me/c/...) for a message, when Telegram provides one. */
    suspend fun getMessageLink(chatId: Long, messageId: Long): Result<String>

    /** Integer TDLib file id of the document inside a message (for chunk downloads). */
    suspend fun resolveMessageFileId(chatId: Long, messageId: Long): Int

    /** True when a chat with this id still exists on the account (validates a stored channel id). */
    suspend fun chatExists(chatId: Long): Boolean

    /**
     * True when an upload is running but no upload progress arrived for
     * longer than [thresholdMs] — the upload has stalled (dead connection),
     * so the caller can cancel it instead of hanging forever.
     */
    fun uploadStalled(thresholdMs: Long): Boolean

    /** Thumbnail reference of the document inside a message (null if Telegram has none). */
    suspend fun resolveMessageThumb(chatId: Long, messageId: Long): ThumbRef?

    suspend fun deleteMessages(chatId: Long, messageIds: LongArray): Result<Unit>

    fun close()
}
