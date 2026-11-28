package com.dev.alamin.tgdrive.app.data.thumb

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.graphics.drawable.toBitmap
import com.dev.alamin.tgdrive.app.data.db.DriveFileEntity
import com.dev.alamin.tgdrive.app.data.telegram.TelegramClient
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Thumbnails for everything in the gallery — backed-up and not-backed-up.
 * Every generated thumbnail is cached once under cacheDir/thumbs so lists
 * never re-download or re-render the same thumb.
 *
 * Sources, in order:
 * - Backed-up photo/video: Telegram's minithumbnail bytes (no download) or
 *   the TDLib document thumbnail (one small download).
 * - Local photo: the content URI itself (Coil loads it directly — no copy).
 * - Local video: one frame via MediaMetadataRetriever, cached as JPEG.
 * - Local APK: the app icon via PackageManager, only when a real file
 *   path is available; content URIs without a path fall back to the APK tile.
 * - Local PDF: first page via PdfRenderer, cached as JPEG.
 * - Other documents: no bitmap — the UI shows a file-type tile instead.
 */
class ThumbnailProvider(
    private val context: Context,
    private val telegram: TelegramClient
) {
    private val thumbDir = File(context.cacheDir, "thumbs").apply { mkdirs() }

    private fun cached(key: String): File = File(thumbDir, "$key.jpg")

    private fun saveBitmap(bitmap: Bitmap, dest: File): File {
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        return dest
    }

    /** Thumbnail for a backed-up file, or null when Telegram has none. */
    suspend fun backedUpThumb(file: DriveFileEntity): File? = withContext(Dispatchers.IO) {
        val dest = cached("td_${file.id}")
        if (dest.exists()) return@withContext dest
        runCatching {
            val ref = telegram.resolveMessageThumb(file.channelId, file.messageId)
                ?: return@runCatching null
            // Minithumbnail bytes first: no download at all.
            val mini = ref.miniBytes
            if (mini != null) {
                val bitmap = BitmapFactory.decodeByteArray(mini, 0, mini.size)
                    ?: return@runCatching null
                return@withContext saveBitmap(bitmap, dest)
            }
            val tdId = ref.tdFileId ?: return@runCatching null
            val tmp = File(thumbDir, "tmp_${file.id}")
            telegram.downloadFile(tdId, tmp) { _, _ -> }.getOrThrow()
            if (!tmp.exists() || tmp.length() == 0L) return@runCatching null
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
            dest
        }.getOrNull()
    }

    /** One video frame from a local video URI, cached. Null on failure. */
    suspend fun localVideoFrame(uri: Uri, key: String): File? =
        withContext(Dispatchers.IO) {
            val dest = cached("vid_$key")
            if (dest.exists()) return@withContext dest
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val frame = retriever.getFrameAtTime(
                        1_000_000,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    ) ?: return@runCatching null
                    saveBitmap(frame, dest)
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
        }

    /** First page of a local PDF, cached. Null on failure. */
    suspend fun localPdfFirstPage(uri: Uri, key: String): File? =
        withContext(Dispatchers.IO) {
            val dest = cached("pdf_$key")
            if (dest.exists()) return@withContext dest
            runCatching {
                val pfd: ParcelFileDescriptor =
                    context.contentResolver.openFileDescriptor(uri, "r")
                        ?: return@runCatching null
                pfd.use {
                    val renderer = PdfRenderer(it)
                    try {
                        if (renderer.pageCount == 0) return@runCatching null
                        val page = renderer.openPage(0)
                        try {
                            val bitmap = Bitmap.createBitmap(
                                page.width * 2,
                                page.height * 2,
                                Bitmap.Config.ARGB_8888
                            )
                            page.render(
                                bitmap, null, null,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )
                            saveBitmap(bitmap, dest)
                        } finally {
                            page.close()
                        }
                    } finally {
                        renderer.close()
                    }
                }
            }.getOrNull()
        }

    /**
     * APK icon, only when the URI has a real file path (file:// or a
     * /storage path). SAF content URIs have no path, so those fall back to
     * the APK tile instead of copying the whole APK just for its icon.
     */
    suspend fun localApkIcon(uri: Uri, key: String): File? =
        withContext(Dispatchers.IO) {
            val dest = cached("apk_$key")
            if (dest.exists()) return@withContext dest
            runCatching {
                val path = uri.path ?: return@runCatching null
                val apkFile = File(path)
                if (!apkFile.exists()) return@runCatching null
                val pm = context.packageManager
                val info = if (Build.VERSION.SDK_INT >= 33) {
                    pm.getPackageArchiveInfo(
                        path, PackageManager.PackageInfoFlags.of(0)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(path, 0)
                } ?: return@runCatching null
                val appInfo = info.applicationInfo ?: return@runCatching null
                appInfo.sourceDir = path
                appInfo.publicSourceDir = path
                val drawable = appInfo.loadIcon(pm)
                saveBitmap(drawable.toBitmap(192, 192), dest)
            }.getOrNull()
        }
}
