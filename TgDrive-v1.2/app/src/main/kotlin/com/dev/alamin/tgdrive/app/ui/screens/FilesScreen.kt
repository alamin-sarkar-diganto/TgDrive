package com.dev.alamin.tgdrive.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.dev.alamin.tgdrive.app.data.Category
import com.dev.alamin.tgdrive.app.data.db.DriveFileEntity
import com.dev.alamin.tgdrive.app.data.device.DeviceMedia
import com.dev.alamin.tgdrive.app.data.device.LocalMediaItem
import com.dev.alamin.tgdrive.app.ui.TgDriveViewModel
import com.dev.alamin.tgdrive.app.ui.components.ChannelChip
import com.dev.alamin.tgdrive.app.ui.components.DocTile
import com.dev.alamin.tgdrive.app.ui.components.FileThumb
import com.dev.alamin.tgdrive.app.ui.components.categoryIcon
import com.dev.alamin.tgdrive.app.ui.components.formatDate
import com.dev.alamin.tgdrive.app.ui.components.formatSize
import com.dev.alamin.tgdrive.app.ui.components.shimmer
import com.dev.alamin.tgdrive.app.ui.theme.spacing
import java.io.File
import kotlinx.coroutines.launch

private val GALLERY_CHIPS =
    listOf("All", "Backed Up", "Not Backed Up", "Photos", "Videos", "Apps", "Documents")

private fun roomCategoryFor(chip: String): String = when (chip) {
    "Photos" -> Category.PHOTOS
    "Videos" -> Category.VIDEOS
    "Apps" -> Category.APKS
    "Documents" -> Category.DOCUMENTS
    else -> "All"
}

private fun LocalMediaItem.matchesChip(chip: String): Boolean = when (chip) {
    "Photos" -> kind == LocalMediaItem.Kind.PHOTO
    "Videos" -> kind == LocalMediaItem.Kind.VIDEO
    "Apps" -> kind == LocalMediaItem.Kind.APK
    "Documents" -> kind == LocalMediaItem.Kind.DOCUMENT
    else -> true
}

private fun mediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

/**
 * Gallery browser: backed-up files (Telegram channels) and the device's own
 * photos/videos/apps/documents side by side, so every item is visible with
 * a thumbnail and its backup state. Pull down to refresh the device list.
 * Tapping a local photo opens a full preview; tapping a local video plays
 * it; tapping a backed-up item opens its details.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    viewModel: TgDriveViewModel,
    initialCategory: String,
    onOpenFile: (Long) -> Unit
) {
    val spacing = MaterialTheme.spacing
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var chip by remember {
        mutableStateOf(if (initialCategory in GALLERY_CHIPS) initialCategory else "All")
    }
    val backedUp by viewModel.searchFiles(query, roomCategoryFor(chip))
        .collectAsState(initial = emptyList())

    var localMedia by remember { mutableStateOf<List<LocalMediaItem>>(emptyList()) }
    var localLoading by remember { mutableStateOf(false) }
    var hasPermission by remember {
        mutableStateOf(
            mediaPermissions().all {
                ContextCompat.checkSelfPermission(context, it) ==
                    PackageManager.PERMISSION_GRANTED
            }
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        hasPermission = granted.values.any { it }
    }

    fun loadLocal() {
        if (!hasPermission) return
        scope.launch {
            localLoading = true
            localMedia = DeviceMedia.listLocalMedia(context)
            localLoading = false
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(mediaPermissions())
        } else {
            loadLocal()
        }
    }
    LaunchedEffect(hasPermission) {
        if (hasPermission && localMedia.isEmpty()) loadLocal()
    }

    var refreshing by remember { mutableStateOf(false) }
    var previewItem by remember { mutableStateOf<LocalMediaItem?>(null) }

    val q = query.trim().lowercase()
    val backedUpShown = backedUp.filter {
        chip != "Not Backed Up" && (q.isEmpty() || it.name.lowercase().contains(q))
    }
    val localShown = localMedia.filter { item ->
        item.matchesChip(chip) &&
            (q.isEmpty() || item.name.lowercase().contains(q)) &&
            when (chip) {
                "Backed Up" -> false
                "Not Backed Up" -> !DeviceMedia.isBackedUp(item, backedUp)
                else -> true
            }
    }
    val mediaShown = (backedUpShown.filter {
        it.category == Category.PHOTOS || it.category == Category.VIDEOS
    } to localShown.filter { it.isPhoto || it.isVideo })
    val docShown = (backedUpShown.filter {
        it.category != Category.PHOTOS && it.category != Category.VIDEOS
    } to localShown.filter { !it.isPhoto && !it.isVideo })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(spacing.md)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search files") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            modifier = Modifier.padding(top = spacing.sm, bottom = spacing.sm)
        ) {
            lazyRowItems(GALLERY_CHIPS) { item ->
                FilterChip(
                    selected = chip == item,
                    onClick = { chip = item },
                    label = { Text(item) }
                )
            }
        }

        if (!hasPermission && (chip == "All" || chip == "Not Backed Up" ||
                chip == "Photos" || chip == "Videos")
        ) {
            Card(
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.sm)
            ) {
                Column(Modifier.padding(spacing.md)) {
                    Text(
                        text = "Device gallery needs media permission.",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Backed-up files still show below. Allow media " +
                            "access to see photos and videos on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { permissionLauncher.launch(mediaPermissions()) },
                        modifier = Modifier.padding(top = spacing.sm)
                    ) { Text("Allow media access") }
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                refreshing = true
                scope.launch {
                    if (hasPermission) localMedia = DeviceMedia.listLocalMedia(context)
                    refreshing = false
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
            if (backedUpShown.isEmpty() && localShown.isEmpty() && !localLoading) {
                Text(
                    text = if (query.isEmpty()) {
                        "Nothing here yet."
                    } else {
                        "No files match \"$query\"."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = spacing.md)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (localLoading && localShown.isEmpty() && backedUpShown.isEmpty()) {
                        items(9) {
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .shimmer()
                            )
                        }
                    }

                    // Photos & videos grid.
                    val backedUpMedia = mediaShown.first
                    val localMediaItems = mediaShown.second
                    if (backedUpMedia.isNotEmpty() || localMediaItems.isNotEmpty()) {
                        item(span = { GridItemSpan(3) }) {
                            Text(
                                text = "Photos & videos",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = spacing.sm)
                            )
                        }
                        items(backedUpMedia, key = { "b${it.id}" }) { file ->
                            val thumb by produceState<File?>(
                                initialValue = null, file.id
                            ) {
                                value = viewModel.thumbnails.backedUpThumb(file)
                            }
                            FileThumb(
                                imageModel = thumb,
                                fallbackIcon = categoryIcon(file.category),
                                showPlay = file.category == Category.VIDEOS,
                                badge = file.name
                                    .substringAfterLast('.', "")
                                    .uppercase().take(4),
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clickable { onOpenFile(file.id) }
                            )
                        }
                        items(localMediaItems, key = { "l${it.uri}" }) { item ->
                            val frame by produceState<File?>(
                                initialValue = null, item.uri
                            ) {
                                value = if (item.isVideo) {
                                    viewModel.thumbnails.localVideoFrame(
                                        item.uri,
                                        "${item.uri.hashCode()}_${item.size}"
                                    )
                                } else {
                                    null
                                }
                            }
                            FileThumb(
                                imageModel = if (item.isPhoto) item.uri else frame,
                                fallbackIcon = categoryIcon(
                                    if (item.isVideo) Category.VIDEOS else Category.PHOTOS
                                ),
                                showPlay = item.isVideo,
                                badge = if (DeviceMedia.isBackedUp(item, backedUp)) {
                                    "Saved"
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clickable {
                                        if (item.isPhoto) {
                                            previewItem = item
                                        } else {
                                            playLocalVideo(context, item)
                                        }
                                    }
                            )
                        }
                    }

                    // Apps & documents list.
                    val backedUpDocs = docShown.first
                    val localDocs = docShown.second
                    if (backedUpDocs.isNotEmpty() || localDocs.isNotEmpty()) {
                        item(span = { GridItemSpan(3) }) {
                            Text(
                                text = "Apps & documents",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = spacing.sm)
                            )
                        }
                        items(backedUpDocs, key = { "d${it.id}" }) { file ->
                            FileRow(file = file, onClick = { onOpenFile(file.id) })
                        }
                        items(localDocs, key = { "dl${it.uri}" }) { item ->
                            LocalDocRow(
                                item = item,
                                backedUp = backedUp,
                                viewModel = viewModel
                            ) {
                                playLocalVideo(context, item)
                            }
                        }
                    }
                }
            }
        }
    }

    val preview = previewItem
    if (preview != null) {
        Dialog(
            onDismissRequest = { previewItem = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.md)
            ) {
                AsyncImage(
                    model = preview.uri,
                    contentDescription = preview.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = { previewItem = null },
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close preview",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = preview.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

private fun playLocalVideo(context: android.content.Context, item: LocalMediaItem) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(item.uri, item.mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Open with"))
    }
}

@Composable
fun FileRow(file: DriveFileEntity, onClick: () -> Unit) {
    val spacing = MaterialTheme.spacing
    Card(
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DocTile(
                extension = file.name.substringAfterLast('.', "").ifEmpty { "FILE" },
                modifier = Modifier.size(48.dp)
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = spacing.md)
            ) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1
                )
                Text(
                    text = "${file.category} · ${formatSize(file.size)} · " +
                        formatDate(file.createdAt) +
                        if (file.version > 1) " · v${file.version}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (file.channelTitle.isNotEmpty()) {
                    Box(Modifier.padding(top = spacing.xs)) {
                        ChannelChip(channelTitle = file.channelTitle)
                    }
                }
            }
            if (file.encrypted) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Encrypted",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LocalDocRow(
    item: LocalMediaItem,
    backedUp: List<DriveFileEntity>,
    viewModel: TgDriveViewModel,
    onClick: () -> Unit
) {
    val spacing = MaterialTheme.spacing
    val isSaved = DeviceMedia.isBackedUp(item, backedUp)
    val ext = item.name.substringAfterLast('.', "").ifEmpty { "FILE" }
    // Real preview when one can be made: APK icon (real path only) or the
    // PDF first page; otherwise the extension tile.
    val previewFile by produceState<File?>(
        initialValue = null, item.uri
    ) {
        value = when {
            item.kind == LocalMediaItem.Kind.APK -> viewModel.thumbnails.localApkIcon(
                item.uri, "${item.uri.hashCode()}_${item.size}"
            )
            item.mimeType == "application/pdf" -> viewModel.thumbnails.localPdfFirstPage(
                item.uri, "${item.uri.hashCode()}_${item.size}"
            )
            else -> null
        }
    }
    Card(
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (previewFile != null) {
                FileThumb(
                    imageModel = previewFile,
                    modifier = Modifier.size(48.dp),
                    corner = 12.dp
                )
            } else {
                DocTile(extension = ext, modifier = Modifier.size(48.dp))
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = spacing.md)
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1
                )
                Text(
                    text = "${formatSize(item.size)} · ${formatDate(item.dateAdded)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (isSaved) {
                        "Backed up — already in your drive"
                    } else {
                        "On this device — not backed up"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSaved) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}
