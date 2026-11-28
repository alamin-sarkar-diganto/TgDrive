package com.dev.alamin.tgdrive.app.data.device

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.dev.alamin.tgdrive.app.data.db.DriveFileEntity

/** One file that lives on the device (MediaStore), backed up or not. */
data class LocalMediaItem(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val size: Long,
    val dateAdded: Long,
    val kind: Kind
) {
    enum class Kind { PHOTO, VIDEO, APK, DOCUMENT }

    val isPhoto: Boolean get() = kind == Kind.PHOTO
    val isVideo: Boolean get() = kind == Kind.VIDEO
}

/**
 * Reads the device's own photos, videos and downloads from MediaStore —
 * this is the "Not Backed Up" side of the gallery. Needs
 * READ_MEDIA_IMAGES / READ_MEDIA_VIDEO (Android 13+) or
 * READ_EXTERNAL_STORAGE (older) granted; without them the queries return
 * only this app's own files.
 *
 * Honest platform limit: on Android 13+ the Downloads collection only
 * exposes non-media files the app itself created, so APKs/documents from
 * other apps may not appear here — photos and videos always do.
 * Backed-up APKs/documents still show from the Room index.
 */
object DeviceMedia {

    suspend fun listLocalMedia(context: Context): List<LocalMediaItem> {
        val out = mutableListOf<LocalMediaItem>()
        val resolver = context.contentResolver
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED
        )
        val sort = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        for ((collection, kind) in listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI to LocalMediaItem.Kind.PHOTO,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI to LocalMediaItem.Kind.VIDEO
        )) {
            runCatching {
                resolver.query(collection, projection, null, null, sort)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val mimeCol =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val dateCol =
                        cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    while (cursor.moveToNext()) {
                        out.add(
                            LocalMediaItem(
                                uri = ContentUris.withAppendedId(
                                    collection, cursor.getLong(idCol)
                                ),
                                name = cursor.getString(nameCol) ?: "file",
                                mimeType = cursor.getString(mimeCol)
                                    ?: "application/octet-stream",
                                size = cursor.getLong(sizeCol),
                                dateAdded = cursor.getLong(dateCol) * 1000L,
                                kind = kind
                            )
                        )
                    }
                }
            }
        }

        // Downloads: APKs and documents (non-media files).
        runCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, null, null, sort
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol =
                    cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                while (cursor.moveToNext()) {
                    val mime = cursor.getString(mimeCol) ?: "application/octet-stream"
                    if (mime.startsWith("image/") || mime.startsWith("video/")) continue
                    val name = cursor.getString(nameCol) ?: "file"
                    val kind = if (name.lowercase().endsWith(".apk") ||
                        mime == "application/vnd.android.package-archive"
                    ) {
                        LocalMediaItem.Kind.APK
                    } else {
                        LocalMediaItem.Kind.DOCUMENT
                    }
                    out.add(
                        LocalMediaItem(
                            uri = ContentUris.withAppendedId(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                cursor.getLong(idCol)
                            ),
                            name = name,
                            mimeType = mime,
                            size = cursor.getLong(sizeCol),
                            dateAdded = cursor.getLong(dateCol) * 1000L,
                            kind = kind
                        )
                    )
                }
            }
        }

        return out.sortedByDescending { it.dateAdded }
    }

    /**
     * "Backed up" match for a local item. Name + size matching — not a
     * content hash, so a same-name same-size file could match by mistake;
     * the real dedup on upload still uses SHA-256.
     */
    fun isBackedUp(item: LocalMediaItem, backedUp: List<DriveFileEntity>): Boolean =
        backedUp.any { it.name == item.name && it.size == item.size }
}
