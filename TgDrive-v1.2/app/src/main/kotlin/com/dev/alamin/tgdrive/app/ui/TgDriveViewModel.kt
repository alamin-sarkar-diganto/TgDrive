package com.dev.alamin.tgdrive.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dev.alamin.tgdrive.app.TgDriveApplication
import com.dev.alamin.tgdrive.app.data.Category
import com.dev.alamin.tgdrive.app.data.db.CategoryCount
import com.dev.alamin.tgdrive.app.data.db.DriveFileEntity
import com.dev.alamin.tgdrive.app.data.db.UploadEntity
import com.dev.alamin.tgdrive.app.data.repo.UploadOutcome
import com.dev.alamin.tgdrive.app.data.telegram.AuthState
import com.dev.alamin.tgdrive.app.data.telegram.SmartCategory
import com.dev.alamin.tgdrive.app.data.worker.AutoBackupWorker
import com.dev.alamin.tgdrive.app.ui.components.formatSize
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PickedFile(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val size: Long,
    val suggestion: SmartCategory.Suggestion
)

class TgDriveViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as TgDriveApplication).container
    private val settings = container.settings
    private val repository = container.repository
    private val telegram = container.telegram
    private val crypto = container.crypto
    val thumbnails = container.thumbnails

    val authState: StateFlow<AuthState> = telegram.authState
    val allFiles: StateFlow<List<DriveFileEntity>> = repository.allFiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trashedFiles: StateFlow<List<DriveFileEntity>> = repository.trashedFiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val activeUploads: StateFlow<List<UploadEntity>> = repository.activeUploads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val totalSize: StateFlow<Long> = repository.totalSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)
    val totalCount: StateFlow<Int> = repository.totalCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val countByCategory: StateFlow<List<CategoryCount>> = repository.countByCategory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val sizeByCategory: StateFlow<List<com.dev.alamin.tgdrive.app.data.db.CategorySize>> =
        repository.sizeByCategory
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val apiId = settings.apiId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
    val apiHash = settings.apiHash
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
    val autoBackup = settings.autoBackup
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val encryptionEnabled = settings.encryptionEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val webEnabled = settings.webEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val webToken = settings.webToken
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
    val channelsReady = settings.channelsReady
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val lastBackupStatus = settings.lastBackupStatus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")
    val cryptoUnlocked = crypto.unlocked
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /**
     * Last manual upload result, kept on screen (not just a snackbar):
     * "Uploaded to TGDrive Videos — 2.4 MB" or "Upload failed: <real error>".
     * Null while nothing has been attempted yet.
     */
    private val _lastUploadResult = MutableStateFlow<String?>(null)
    val lastUploadResult: StateFlow<String?> = _lastUploadResult.asStateFlow()

    private val _uploadProgress = MutableStateFlow<Pair<Long, Long>?>(null)
    val uploadProgress: StateFlow<Pair<Long, Long>?> = _uploadProgress.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Pair<Long, Long>?>(null)
    val downloadProgress: StateFlow<Pair<Long, Long>?> = _downloadProgress.asStateFlow()

    private val _pickedFile = MutableStateFlow<PickedFile?>(null)
    val pickedFile: StateFlow<PickedFile?> = _pickedFile.asStateFlow()

    private var uploadJob: Job? = null

    fun searchFiles(query: String, category: String): Flow<List<DriveFileEntity>> =
        repository.search(query, category)

    suspend fun getFile(id: Long): DriveFileEntity? = repository.getFile(id)

    suspend fun getVersions(groupId: String): List<DriveFileEntity> =
        repository.getVersions(groupId)

    fun showMessage(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }

    /** Start TDLib with the saved credentials, if any. */
    fun startTelegram() {
        viewModelScope.launch {
            val id = settings.apiIdValue().toIntOrNull()
            val hash = settings.apiHashValue()
            if (id == null || hash.isEmpty()) {
                return@launch
            }
            telegram.start(id, hash).onFailure {
                _message.value = "Telegram start failed: ${it.message}"
            }
        }
    }

    fun saveApiCredentials(apiId: String, apiHash: String) {
        viewModelScope.launch {
            settings.saveApiCredentials(apiId, apiHash)
            _message.value = "Saved. Log in with your phone number to connect."
        }
    }

    fun sendPhoneNumber(phone: String) {
        viewModelScope.launch {
            telegram.sendPhoneNumber(phone).onFailure {
                _message.value = "Could not send code: ${it.message}"
            }
        }
    }

    fun sendCode(code: String) {
        viewModelScope.launch {
            telegram.sendCode(code).onFailure {
                _message.value = "Wrong code: ${it.message}"
            }
        }
    }

    fun sendPassword(password: String) {
        viewModelScope.launch {
            telegram.sendPassword(password).onFailure {
                _message.value = "Wrong password: ${it.message}"
            }
        }
    }

    /**
     * Validate (and if needed re-create) all five category channels, then
     * put them into the ONE "TGDrive" chat folder in Telegram.
     * Runs on every login — the stored ids are checked with GetChat, so a
     * channel deleted in Telegram is re-created instead of silently
     * breaking every later upload.
     */
    suspend fun ensureAllChannels(): Boolean {
        var ok = true
        var firstError: String? = null
        for (category in Category.ALL) {
            repository.ensureChannel(category).onFailure {
                ok = false
                if (firstError == null) firstError = it.message
            }
        }
        if (!ok) {
            _message.value = "Channel setup failed: ${firstError ?: "unknown error"}"
            return false
        }
        // Folder is a nicety on top of working channels: if it fails, the
        // channels still work — say so plainly instead of failing silently.
        repository.ensureDriveFolder()
            .onSuccess {
                _message.value = "Storage channels are ready — " +
                    "find them in the TGDrive folder in Telegram."
            }
            .onFailure {
                _message.value = "Storage channels are ready, but the TGDrive " +
                    "folder could not be created: ${it.message}. Create it " +
                    "manually in Telegram: Settings → Chat Folders → " +
                    "Create folder → add the five TGDrive channels."
            }
        return true
    }

    /** Create the five category channels on first login (and re-validate later). */
    fun setupChannelsIfNeeded() {
        viewModelScope.launch {
            ensureAllChannels()
        }
    }

    /** Set up channels from a button (Upload screen) — same check, on demand. */
    fun setupChannelsNow() {
        viewModelScope.launch { ensureAllChannels() }
    }

    /**
     * Pre-flight for one upload: API keys → logged in → channel exists.
     * Returns the channel id, or null after showing the exact missing piece
     * (so the upload never fails silently deep inside the repository).
     */
    private suspend fun preflightUpload(category: String): Long? {
        if (settings.apiIdValue().isEmpty() || settings.apiHashValue().isEmpty()) {
            val text = "API keys missing — set api_id and api_hash in Settings first."
            _message.value = text
            _lastUploadResult.value = text
            return null
        }
        if (telegram.authState.value != AuthState.Ready) {
            val text = "Log in with your phone number first — Telegram is not connected."
            _message.value = text
            _lastUploadResult.value = text
            return null
        }
        return repository.ensureChannel(category).getOrElse {
            val text = "Storage channel could not be set up: ${it.message}"
            _message.value = text
            _lastUploadResult.value = text
            null
        }
    }

    fun setPickedFile(picked: PickedFile?) {
        _pickedFile.value = picked
    }

    fun uploadPicked(category: String) {
        val picked = _pickedFile.value ?: return
        viewModelScope.launch {
            // Pre-flight: keys → login → channel. Blocks with a clear
            // message instead of failing silently later.
            preflightUpload(category) ?: return@launch
            val encrypt = settings.encryptionEnabled.first() && crypto.unlocked.value
            val cached = try {
                repository.copyUriToCache(picked.uri, picked.name)
            } catch (e: Exception) {
                val text = "Could not read file: ${e.message}"
                _message.value = text
                _lastUploadResult.value = text
                return@launch
            }
            _uploadProgress.value = 0L to cached.length()
            _lastUploadResult.value = null
            uploadJob = launch {
                // Stall watchdog: if TDLib sends no upload progress for
                // 5 minutes, the connection is dead — fail loudly instead
                // of showing "Uploading…" forever with nothing arriving.
                val watchdog = launch {
                    while (true) {
                        kotlinx.coroutines.delay(60_000)
                        if (telegram.uploadStalled(5 * 60_000L)) {
                            val text = "Upload stalled — no data sent for 5 minutes. " +
                                "Check your connection and try again."
                            _message.value = text
                            _lastUploadResult.value = text
                            _uploadProgress.value = null
                            uploadJob?.cancel()
                            break
                        }
                    }
                }
                try {
                    runCatching {
                        repository.uploadFile(
                            cached, picked.name, category, picked.mimeType, encrypt
                        ) { sent, total -> _uploadProgress.value = sent to total }
                    }.onSuccess { outcome ->
                        _uploadProgress.value = null
                        _pickedFile.value = null
                        // Stream upload: the temp cache copy is deleted now that
                        // the file is on Telegram. Nothing stays on the device.
                        cached.delete()
                        when (outcome) {
                            is UploadOutcome.Uploaded -> {
                                val text = "Uploaded to " +
                                    "${com.dev.alamin.tgdrive.app.data.Category.channelTitle(category)}" +
                                    " — ${formatSize(cached.length())}."
                                _message.value = "${picked.name} uploaded."
                                _lastUploadResult.value = text
                            }
                            is UploadOutcome.AlreadyExists -> {
                                val text = "Already in your drive — upload skipped " +
                                    "(same file)."
                                _message.value = text
                                _lastUploadResult.value = text
                            }
                        }
                    }.onFailure { e ->
                        _uploadProgress.value = null
                        if (e !is kotlinx.coroutines.CancellationException) {
                            // Failed upload: drop the temp copy too.
                            cached.delete()
                            val text = "Upload failed: ${e.message}"
                            _message.value = text
                            _lastUploadResult.value = text
                        }
                        // Paused (cancelled): keep the temp copy so Resume works.
                    }
                } finally {
                    watchdog.cancel()
                }
            }
        }
    }

    /** Pause the running upload. TDLib resumes the same file from its cached parts. */
    fun pauseUpload() {
        uploadJob?.cancel()
        _message.value = "Upload paused. Resume it from the Uploads list."
    }

    fun resumeUpload(upload: UploadEntity) {
        viewModelScope.launch {
            // Same pre-flight as a fresh upload: keys → login → channel.
            preflightUpload(upload.category) ?: return@launch
            _uploadProgress.value = 0L to upload.size
            _lastUploadResult.value = null
            runCatching {
                repository.resumeUpload(upload) { sent, total ->
                    _uploadProgress.value = sent to total
                }
            }.onSuccess { outcome ->
                _uploadProgress.value = null
                when (outcome) {
                    is UploadOutcome.Uploaded -> {
                        _message.value = "${upload.name} uploaded."
                        _lastUploadResult.value = "Uploaded to " +
                            "${com.dev.alamin.tgdrive.app.data.Category.channelTitle(upload.category)}."
                    }
                    is UploadOutcome.AlreadyExists -> {
                        val text = "Already in your drive — upload skipped (same file)."
                        _message.value = text
                        _lastUploadResult.value = text
                    }
                }
            }.onFailure { e ->
                _uploadProgress.value = null
                if (e !is kotlinx.coroutines.CancellationException) {
                    val text = "Resume failed: ${e.message}"
                    _message.value = text
                    _lastUploadResult.value = text
                }
            }
        }
    }

    fun downloadFile(file: DriveFileEntity, onReady: (File) -> Unit) {
        viewModelScope.launch {
            if (file.encrypted && !crypto.unlocked.value) {
                _message.value = "Enter your encryption passphrase first (Settings)."
                return@launch
            }
            _downloadProgress.value = 0L to file.size
            runCatching {
                repository.downloadFile(
                    file,
                    File(getApplication<Application>().getExternalFilesDir(null), "TGDrive")
                ) { downloaded, total -> _downloadProgress.value = downloaded to total }
            }.onSuccess { local ->
                _downloadProgress.value = null
                onReady(local)
            }.onFailure { e ->
                _downloadProgress.value = null
                _message.value = "Download failed: ${e.message}"
            }
        }
    }

    fun shareLink(file: DriveFileEntity) {
        viewModelScope.launch {
            repository.shareLink(file)
                .onSuccess { _message.value = "LINK::$it" }
                .onFailure {
                    _message.value = "No share link for this file. " +
                        "Private-channel links only open for this account."
                }
        }
    }

    fun moveToTrash(file: DriveFileEntity) {
        viewModelScope.launch {
            repository.moveToTrash(file)
            _message.value = "${file.name} moved to Trash (kept 30 days)."
        }
    }

    fun restoreFromTrash(file: DriveFileEntity) {
        viewModelScope.launch {
            repository.restoreFromTrash(file)
            _message.value = "${file.name} restored."
        }
    }

    fun deletePermanently(file: DriveFileEntity) {
        viewModelScope.launch {
            repository.deletePermanently(file)
            _message.value = "${file.name} deleted permanently."
        }
    }

    fun setAutoBackup(enabled: Boolean) {
        viewModelScope.launch {
            settings.setAutoBackup(enabled)
            val context = getApplication<Application>()
            if (enabled) AutoBackupWorker.schedule(context)
            else AutoBackupWorker.cancel(context)
            _message.value = if (enabled) {
                "Auto backup on — new photos and videos will upload when online."
            } else {
                "Auto backup off."
            }
        }
    }

    fun setEncryptionEnabled(enabled: Boolean, passphrase: String) {
        viewModelScope.launch {
            if (enabled) {
                val salt = crypto.newSalt()
                val hash = crypto.hashPassphrase(passphrase, salt)
                settings.savePassphrase(
                    crypto.encodeBase64(hash),
                    crypto.encodeBase64(salt)
                )
                settings.setEncryptionEnabled(true)
                crypto.verifyPassphrase(
                    passphrase,
                    crypto.encodeBase64(hash),
                    crypto.encodeBase64(salt)
                )
                _message.value = "Encryption on. Keep your passphrase safe — " +
                    "without it, encrypted files cannot be opened again."
            } else {
                settings.setEncryptionEnabled(false)
                crypto.lock()
                _message.value = "Encryption off. New uploads will not be encrypted."
            }
        }
    }

    fun unlockEncryption(passphrase: String) {
        viewModelScope.launch {
            val ok = crypto.verifyPassphrase(
                passphrase,
                settings.passphraseHash(),
                settings.passphraseSalt()
            )
            _message.value = if (ok) "Encryption unlocked for this session."
            else "Wrong passphrase."
        }
    }

    fun setWebEnabled(enabled: Boolean) {
        viewModelScope.launch {
            var token = settings.webTokenValue()
            if (token.isEmpty()) {
                token = java.util.UUID.randomUUID().toString().replace("-", "").take(12)
                settings.saveWebToken(token)
            }
            settings.setWebEnabled(enabled)
            container.applyWebAccess(enabled, token)
            val url = container.webServer?.lanUrl()
            _message.value = if (enabled) {
                if (url != null) "Web access on: $url" else "Web access on — connect to Wi-Fi to see the address."
            } else {
                "Web access off."
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            telegram.logout()
            settings.clearCredentials()
            crypto.lock()
            _message.value = "Logged out. Your files stay in the Telegram channels."
        }
    }
}
