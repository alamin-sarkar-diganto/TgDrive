package com.dev.alamin.tgdrive.app.data.telegram

import com.dev.alamin.tgdrive.app.data.Category

/**
 * Smart auto-category: classifies a picked file by MIME type and extension,
 * so the upload screen can suggest the right category. The user can always
 * override the suggestion before uploading.
 *
 * Screenshots are photos too, but they are detected by name/path so the UI
 * can say so ("Screenshot" tag) — they still go to Photos.
 */
object SmartCategory {

    data class Suggestion(val category: String, val isScreenshot: Boolean)

    fun suggest(fileName: String, mimeType: String): Suggestion {
        val lowerName = fileName.lowercase()
        val lowerMime = mimeType.lowercase()
        val extension = lowerName.substringAfterLast('.', "")
        val isScreenshot = lowerName.contains("screenshot") ||
            lowerName.contains("screen_shot") ||
            lowerName.startsWith("screenshot_")

        val category = when {
            lowerMime.startsWith("image/") || extension in IMAGE_EXT -> Category.PHOTOS
            lowerMime.startsWith("video/") || extension in VIDEO_EXT -> Category.VIDEOS
            lowerMime.startsWith("audio/") || extension in AUDIO_EXT -> Category.MUSIC
            extension == "apk" || lowerMime == "application/vnd.android.package-archive" ->
                Category.APKS
            else -> Category.DOCUMENTS
        }
        return Suggestion(category, isScreenshot)
    }

    private val IMAGE_EXT = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg", "tiff"
    )
    private val VIDEO_EXT = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "3gp", "flv", "wmv"
    )
    private val AUDIO_EXT = setOf(
        "mp3", "flac", "wav", "ogg", "m4a", "aac", "opus"
    )
}
