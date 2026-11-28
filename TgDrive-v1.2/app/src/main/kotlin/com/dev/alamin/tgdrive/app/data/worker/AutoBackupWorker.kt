package com.dev.alamin.tgdrive.app.data.worker

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dev.alamin.tgdrive.app.TgDriveApplication
import com.dev.alamin.tgdrive.app.data.Category
import com.dev.alamin.tgdrive.app.data.telegram.AuthState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * Auto backup: every 15 minutes (WorkManager's minimum periodic interval)
 * look for photos and videos added to MediaStore since the last run and
 * upload them to their category channel. Only runs while auto backup is
 * switched on in Settings and the Telegram account is logged in.
 * Deduplication in the repository skips anything already uploaded.
 *
 * v1.2 — nothing fails silently any more. Every run writes a human-readable
 * status into Settings ("Last backup: …", shown in Settings): how many
 * files went up, or the exact reason it skipped/failed (not logged in,
 * channels not ready, first upload error). v1.1.5 swallowed every error
 * inside runCatching, so a broken backup looked identical to a working one.
 */
class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val UNIQUE_NAME = "tgdrive-autobackup"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }

    override suspend fun doWork(): Result {
        val container = (applicationContext as TgDriveApplication).container
        val settings = container.settings
        if (!settings.autoBackup.first()) {
            settings.saveLastBackupStatus("Off")
            return Result.success()
        }
        if (container.telegram.authState.first() != AuthState.Ready) {
            settings.saveLastBackupStatus("Skipped — Telegram is not logged in")
            return Result.success()
        }

        val time = SimpleDateFormat("HH:mm, dd MMM", Locale.getDefault())
            .format(Date(System.currentTimeMillis()))

        // Channels must exist (and be valid) before any file is attempted.
        for (category in Category.ALL) {
            val ensured = container.repository.ensureChannel(category)
            if (ensured.isFailure) {
                settings.saveLastBackupStatus(
                    "Failed — $category channel not ready: " +
                        "${ensured.exceptionOrNull()?.message}"
                )
                return Result.success()
            }
        }
        // Keep the channels inside the one TGDrive folder (best effort —
        // a folder failure must not block the backup itself).
        runCatching { container.repository.ensureDriveFolder() }

        val since = settings.lastBackupValue()
        val now = System.currentTimeMillis()
        val repo = container.repository
        var backedUp = 0
        var firstError: String? = null

        for ((collection, category) in listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Category.PHOTOS,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Category.VIDEOS
        )) {
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED
            )
            val selection = "${MediaStore.MediaColumns.DATE_ADDED} > ?"
            val args = arrayOf((since / 1000).toString())
            val cursor = applicationContext.contentResolver.query(
                collection, projection, selection, args,
                "${MediaStore.MediaColumns.DATE_ADDED} ASC"
            ) ?: continue
            cursor.use {
                val idCol = it.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = it.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                while (it.moveToNext()) {
                    val uri = ContentUris.withAppendedId(collection, it.getLong(idCol))
                    val name = it.getString(nameCol) ?: "file"
                    val mime = it.getString(mimeCol) ?: "application/octet-stream"
                    runCatching {
                        val cached = repo.copyUriToCache(uri, name)
                        try {
                            val encrypt = settings.encryptionEnabled.first() &&
                                container.crypto.unlocked.value
                            repo.uploadFile(cached, name, category, mime, encrypt) { _, _ -> }
                            backedUp++
                        } finally {
                            // Stream upload: temp cache copy is deleted after
                            // the upload, nothing stays on the device.
                            cached.delete()
                        }
                    }.onFailure { error ->
                        if (firstError == null) firstError = "$name: ${error.message}"
                    }
                }
            }
        }

        if (backedUp > 0 || since == 0L) {
            settings.saveLastBackup(now)
        }
        settings.saveLastBackupStatus(
            when {
                firstError != null ->
                    "$backedUp file(s) backed up, 1 failed ($firstError) · $time"
                backedUp > 0 -> "$backedUp file(s) backed up · $time"
                else -> "Checked — nothing new to back up · $time"
            }
        )
        return Result.success()
    }
}
