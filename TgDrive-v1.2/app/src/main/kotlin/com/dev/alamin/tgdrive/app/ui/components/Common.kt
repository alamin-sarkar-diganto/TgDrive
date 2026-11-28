package com.dev.alamin.tgdrive.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector
import com.dev.alamin.tgdrive.app.data.Category
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}

fun formatDate(millis: Long): String =
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(millis))

fun categoryIcon(category: String): ImageVector = when (category) {
    Category.PHOTOS -> Icons.Filled.PhotoLibrary
    Category.VIDEOS -> Icons.Filled.VideoLibrary
    Category.MUSIC -> Icons.Filled.Audiotrack
    Category.APKS -> Icons.Filled.Android
    Category.DOCUMENTS -> Icons.Filled.Description
    else -> Icons.Filled.InsertDriveFile
}

fun categoryDescription(category: String): String = when (category) {
    Category.PHOTOS -> "Photos"
    Category.VIDEOS -> "Videos"
    Category.MUSIC -> "Music"
    Category.APKS -> "APK files"
    Category.DOCUMENTS -> "Documents"
    else -> "Files"
}
