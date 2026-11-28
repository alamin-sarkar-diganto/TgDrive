package com.dev.alamin.tgdrive.app.data.telegram

import android.content.Context
import com.dev.alamin.tgdrive.app.data.Category
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

/**
 * TDLib implementation of [TelegramClient], built on the verified prebuilt AAR
 * io.github.tdlib-android:core:0.1.3 (TDLib 1.8.x, Maven Central).
 *
 * TDLib is fully asynchronous: every request is sent with [Client.send] and
 * answered later on TDLib's own thread. [sendSuspend] bridges that to a
 * suspend function with a [CompletableDeferred] per request.
 *
 * Honest limits, kept here so the UI and README can repeat them:
 * - TDLib exposes no "cancel upload" call. Pausing an upload stops the UI
 *   progress and defers the send; when the same file is sent again TDLib
 *   resumes from the parts it already uploaded (its local file cache).
 *   Pausing between chunks of a >2 GB file is a real pause.
 * - The 2 GB per-file limit is Telegram's server limit, not TDLib's.
 */
class TdlibClient(private val context: Context) : TelegramClient {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _authState = MutableStateFlow<AuthState>(AuthState.Unknown)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    @Volatile
    private var client: Client? = null

    @Volatile
    private var paramsRequested = false

    @Volatile
    private var uploadProgress: ((Long, Long) -> Unit)? = null

    @Volatile
    private var downloadProgress: ((Long, Long) -> Unit)? = null

    /**
     * Last time upload progress arrived (millis). 0 when no upload is
     * running. Used by uploadStalled() so a dead connection fails loudly
     * instead of hanging the Upload screen forever.
     */
    @Volatile
    private var lastUploadProgressAt: Long = 0L

    private fun tdlibDir(): String =
        File(context.filesDir, "tdlib").apply { mkdirs() }.absolutePath

    override suspend fun start(apiId: Int, apiHash: String): Result<Unit> {
        return try {
            if (client != null) return Result.success(Unit)
            try {
                System.loadLibrary("tdjni")
            } catch (_: UnsatisfiedLinkError) {
                // The AAR's Client class loads libtdjni itself; this is a fallback.
            }
            Client.execute(TdApi.SetLogVerbosityLevel(1))
            // Updates arrive on the first handler; the 2nd/3rd params are
            // exception handlers, not update handlers.
            val created = Client.create(
                { result -> handleUpdate(result) },
                { error -> _authState.value = AuthState.Error(error.message ?: "TDLib error") },
                null
            )
            client = created
            // Wait until TDLib asks for parameters, then send them.
            var waited = 0
            while (!paramsRequested && waited < 100) {
                kotlinx.coroutines.delay(100)
                waited++
            }
            // This TDLib build's SetTdlibParameters has 14 fields (no
            // enableStorageOptimizer / ignoreBackgroundUpdates).
            val params = TdApi.SetTdlibParameters(
                false,
                tdlibDir(),
                tdlibDir(),
                byteArrayOf(),
                true,
                true,
                true,
                false,
                apiId,
                apiHash,
                "en",
                android.os.Build.MODEL,
                android.os.Build.VERSION.RELEASE,
                "1.2.2"
            )
            sendSuspend<TdApi.Ok>(params)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun handleUpdate(update: TdApi.Object) {
        when (update) {
            is TdApi.UpdateAuthorizationState -> {
                _authState.value = when (val s = update.authorizationState) {
                    is TdApi.AuthorizationStateWaitTdlibParameters -> {
                        paramsRequested = true
                        AuthState.Unknown
                    }
                    is TdApi.AuthorizationStateWaitPhoneNumber -> AuthState.WaitPhone
                    is TdApi.AuthorizationStateWaitCode ->
                        AuthState.WaitCode(s.codeInfo.phoneNumber)
                    is TdApi.AuthorizationStateWaitPassword ->
                        AuthState.WaitPassword(s.passwordHint)
                    is TdApi.AuthorizationStateReady -> AuthState.Ready
                    is TdApi.AuthorizationStateLoggingOut,
                    is TdApi.AuthorizationStateClosing,
                    is TdApi.AuthorizationStateClosed -> AuthState.Unknown
                    else -> AuthState.Unknown
                }
            }
            is TdApi.UpdateFile -> {
                val file = update.file
                if (file.remote.isUploadingActive) {
                    lastUploadProgressAt = System.currentTimeMillis()
                    uploadProgress?.invoke(file.remote.uploadedSize, file.expectedSize)
                }
                if (file.local.isDownloadingActive) {
                    downloadProgress?.invoke(file.local.downloadedSize, file.expectedSize)
                }
            }
            else -> Unit
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : TdApi.Object> sendSuspend(
        function: TdApi.Function<T>,
        timeoutMs: Long = 120_000
    ): T {
        val deferred = CompletableDeferred<TdApi.Object>()
        val c = client ?: throw IllegalStateException("TDLib client is not started")
        c.send(function) { result -> deferred.complete(result) }
        val result = if (timeoutMs > 0) {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } else {
            deferred.await()
        } ?: throw IllegalStateException("TDLib request timed out")
        if (result is TdApi.Error) {
            throw IllegalStateException("TDLib error ${result.code}: ${result.message}")
        }
        return result as T
    }

    override suspend fun sendPhoneNumber(phone: String): Result<Unit> = runCatching {
        // (allowFlashCall, allowMissedCall, isCurrentPhoneNumber,
        // hasUnknownPhoneNumber, allowSmsRetrieverApi, firebaseSettings, tokens)
        val settings = TdApi.PhoneNumberAuthenticationSettings(
            false, false, false, false, false, null, emptyArray()
        )
        sendSuspend<TdApi.Ok>(TdApi.SetAuthenticationPhoneNumber(phone, settings))
        Unit
    }

    override suspend fun sendCode(code: String): Result<Unit> = runCatching {
        sendSuspend<TdApi.Ok>(TdApi.CheckAuthenticationCode(code))
        Unit
    }

    override suspend fun sendPassword(password: String): Result<Unit> = runCatching {
        sendSuspend<TdApi.Ok>(TdApi.CheckAuthenticationPassword(password))
        Unit
    }

    // NOTE: the interface declares logout(): Unit (not Result<Unit>), so the
    // runCatching result is intentionally discarded here.
    override suspend fun logout() {
        runCatching {
            sendSuspend<TdApi.Ok>(TdApi.LogOut())
            // Wait for TDLib to reach the Closed state, then release the client
            // so a later start() creates a fresh one.
            var waited = 0
            while (_authState.value != AuthState.Unknown && waited < 50) {
                kotlinx.coroutines.delay(100)
                waited++
            }
            // LogOut already drives TDLib to the Closed state; just drop the reference.
            client = null
            paramsRequested = false
        }
    }

    override suspend fun ensureCategoryChannels(
        existing: Map<String, Long>
    ): Result<Map<String, Long>> = runCatching {
        val out = existing.toMutableMap()
        for (category in Category.ALL) {
            val known = existing[category] ?: 0L
            if (known != 0L) {
                out[category] = known
                continue
            }
            // A supergroup channel created this way is PRIVATE by default:
            // it has no username and no public invite link. This code never
            // calls SetChatUsername and never creates a public link, so the
            // channels stay private — only this Telegram account can open
            // them. Share links use the private t.me/c/... format only.
            val chat = sendSuspend<TdApi.Chat>(
                TdApi.CreateNewSupergroupChat(
                    Category.channelTitle(category),
                    false,
                    true,
                    "TGDrive storage for $category",
                    null,
                    0,
                    false
                )
            )
            out[category] = chat.id
        }
        out
    }

    /**
     * "TGDrive" chat folder (account-level — shows in every Telegram app).
     * Ground truth (TDLib core 0.1.3 AAR, verified 2026-11-28):
     * - CreateChatFolder(ChatFolder) -> ChatFolderInfo (id: Int)
     * - EditChatFolder(chatFolderId: Int, ChatFolder) -> ChatFolderInfo
     * - GetChatFolder(chatFolderId: Int) -> ChatFolder
     * - ChatFolder(ChatFolderName, ChatFolderIcon?, colorId, isShareable,
     *   pinnedChatIds, includedChatIds, excludedChatIds, excludeMuted,
     *   excludeRead, excludeArchived, includeContacts, includeNonContacts,
     *   includeBots, includeGroups, includeChannels)
     * - ChatFolderName(FormattedText, animateCustomEmoji)
     */
    override suspend fun ensureDriveFolder(
        channelIds: List<Long>,
        storedFolderId: Int
    ): Result<Int> = runCatching {
        val folderName = TdApi.ChatFolderName(
            TdApi.FormattedText("TGDrive", emptyArray()),
            false
        )
        if (storedFolderId != 0) {
            val existing = runCatching {
                sendSuspend<TdApi.ChatFolder>(TdApi.GetChatFolder(storedFolderId))
            }.getOrNull()
            if (existing != null) {
                val merged = (existing.includedChatIds.toList() + channelIds)
                    .distinct().toLongArray()
                val updated = TdApi.ChatFolder(
                    existing.name,
                    existing.icon,
                    existing.colorId,
                    existing.isShareable,
                    existing.pinnedChatIds,
                    merged,
                    existing.excludedChatIds,
                    existing.excludeMuted,
                    existing.excludeRead,
                    existing.excludeArchived,
                    existing.includeContacts,
                    existing.includeNonContacts,
                    existing.includeBots,
                    existing.includeGroups,
                    existing.includeChannels
                )
                sendSuspend<TdApi.ChatFolderInfo>(
                    TdApi.EditChatFolder(storedFolderId, updated)
                )
                return@runCatching storedFolderId
            }
            // Stored folder is gone (deleted in Telegram) — create a new one.
        }
        val folder = TdApi.ChatFolder(
            folderName,
            null,
            0,
            false,
            longArrayOf(),
            channelIds.toLongArray(),
            longArrayOf(),
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false
        )
        val info = sendSuspend<TdApi.ChatFolderInfo>(TdApi.CreateChatFolder(folder))
        info.id
    }

    override suspend fun chatExists(chatId: Long): Boolean =
        runCatching { sendSuspend<TdApi.Chat>(TdApi.GetChat(chatId)) }.isSuccess

    override fun uploadStalled(thresholdMs: Long): Boolean {
        val last = lastUploadProgressAt
        return last != 0L && System.currentTimeMillis() - last > thresholdMs
    }

    override suspend fun uploadDocument(
        channelId: Long,
        file: File,
        caption: String,
        onProgress: (sent: Long, total: Long) -> Unit
    ): Result<SentDocument> = runCatching {
        uploadProgress = onProgress
        lastUploadProgressAt = System.currentTimeMillis()
        try {
            // Ground truth (TDLib core 0.1.3 AAR): InputMessageDocument is
            // (InputDocument, FormattedText); InputDocument is a concrete
            // public class (InputFile, thumbnail, disableContentTypeDetection).
            val content = TdApi.InputMessageDocument(
                TdApi.InputDocument(
                    TdApi.InputFileLocal(file.absolutePath),
                    null,
                    false
                ),
                TdApi.FormattedText(caption, emptyArray())
            )
            // Ground truth (TDLib core 0.1.3 AAR): 11 params —
            // (suggestedPostInfo, disableNotification, fromBackground,
            // protectContent, allowPaidBroadcast, paidMessageStarCount,
            // updateOrderOfInstalledStickerSets, schedulingState,
            // effectId, sendingId, onlyPreview)
            val options = TdApi.MessageSendOptions(
                null, false, false, false, false, 0L, false, null, 0L, 0, false
            )
            val message = sendSuspend<TdApi.Message>(
                // (chatId, topic=null for the general topic, replyTo,
                // options, replyMarkup, content)
                TdApi.SendMessage(channelId, null, null, options, null, content),
                timeoutMs = 0L // large files take a while; no timeout on uploads
            )
            val document = (message.content as? TdApi.MessageDocument)
                ?.document ?: throw IllegalStateException("Telegram did not return a document")
            val tdFile = document.document
            SentDocument(
                messageId = message.id,
                chatId = message.chatId,
                remoteFileId = tdFile.remote.id,
                tdFileId = tdFile.id
            )
        } finally {
            uploadProgress = null
            lastUploadProgressAt = 0L
        }
    }

    override suspend fun downloadFile(
        tdFileId: Int,
        dest: File,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): Result<File> = runCatching {
        downloadProgress = onProgress
        try {
            val file = sendSuspend<TdApi.File>(
                TdApi.DownloadFile(tdFileId, 1, 0, 0, true)
            )
            val localPath = file.local.path
            if (localPath.isEmpty()) {
                throw IllegalStateException("Telegram did not return a downloaded file")
            }
            val source = File(localPath)
            if (source.absolutePath != dest.absolutePath) {
                source.copyTo(dest, overwrite = true)
            }
            dest
        } finally {
            downloadProgress = null
        }
    }

    override suspend fun resolveMessageFileId(chatId: Long, messageId: Long): Int {
        val message = sendSuspend<TdApi.Message>(TdApi.GetMessage(chatId, messageId))
        val document = (message.content as? TdApi.MessageDocument)?.document
            ?: throw IllegalStateException("Message $messageId has no document")
        return document.document.id
    }

    override suspend fun resolveMessageThumb(
        chatId: Long,
        messageId: Long
    ): ThumbRef? {
        val message = sendSuspend<TdApi.Message>(TdApi.GetMessage(chatId, messageId))
        val document = (message.content as? TdApi.MessageDocument)?.document
            ?: return null
        val thumbId = document.thumbnail?.file?.id
        val mini = document.minithumbnail?.data
        if (thumbId == null && mini == null) return null
        return ThumbRef(tdFileId = thumbId, miniBytes = mini)
    }

    override suspend fun getMessageLink(chatId: Long, messageId: Long): Result<String> =
        runCatching {
            val link = sendSuspend<TdApi.MessageLink>(
                // (chatId, messageId, mediaTimestamp, checklistTaskId,
                // pollOptionId, forAlbum, inMessageThread)
                TdApi.GetMessageLink(chatId, messageId, 0, 0, "", false, false)
            )
            link.link
        }

    override suspend fun deleteMessages(chatId: Long, messageIds: LongArray): Result<Unit> =
        runCatching {
            sendSuspend<TdApi.Ok>(TdApi.DeleteMessages(chatId, messageIds, true))
            Unit
        }

    override fun close() {
        scope.launch {
            // Client has no close() method; TdApi.Close() shuts TDLib down.
            runCatching { withTimeoutOrNull(5_000) { sendSuspend<TdApi.Ok>(TdApi.Close()) } }
            client = null
            paramsRequested = false
        }
    }
}
