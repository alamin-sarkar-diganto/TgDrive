package com.dev.alamin.tgdrive.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.produceState
import com.dev.alamin.tgdrive.app.ui.components.ChannelChip
import com.dev.alamin.tgdrive.app.ui.components.FileThumb
import com.dev.alamin.tgdrive.app.ui.components.categoryIcon
import java.io.File
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.dev.alamin.tgdrive.app.data.db.DriveFileEntity
import com.dev.alamin.tgdrive.app.ui.TgDriveViewModel
import com.dev.alamin.tgdrive.app.ui.components.formatDate
import com.dev.alamin.tgdrive.app.ui.components.formatSize
import com.dev.alamin.tgdrive.app.ui.theme.spacing

/**
 * One file: its details, its versions, download / share / trash actions.
 * A "LINK::" message from the ViewModel carries a share link; the screen
 * copies it and offers the Android share sheet.
 */
@Composable
fun FileDetailScreen(
    viewModel: TgDriveViewModel,
    fileId: Long,
    onBack: () -> Unit
) {
    val spacing = MaterialTheme.spacing
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var file by remember { mutableStateOf<DriveFileEntity?>(null) }
    var versions by remember { mutableStateOf<List<DriveFileEntity>>(emptyList()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingLink by remember { mutableStateOf<String?>(null) }
    val message by viewModel.message.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()

    LaunchedEffect(fileId) {
        val found = viewModel.getFile(fileId)
        file = found
        if (found != null) versions = viewModel.getVersions(found.groupId)
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        if (text.startsWith("LINK::")) {
            pendingLink = text.removePrefix("LINK::")
            viewModel.clearMessage()
        }
    }

    val current = file
    if (current == null) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(spacing.md)
        ) {
            Text("File not found.")
            Spacer(Modifier.height(spacing.md))
            OutlinedButton(onClick = onBack) { Text("Back") }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        item {
            val thumb by produceState<File?>(
                initialValue = null, current.id
            ) {
                value = viewModel.thumbnails.backedUpThumb(current)
            }
            FileThumb(
                imageModel = thumb,
                fallbackIcon = categoryIcon(current.category),
                contentDescription = current.name,
                badge = current.name.substringAfterLast('.', "").uppercase().take(4),
                showPlay = current.category == com.dev.alamin.tgdrive.app.data.Category.VIDEOS,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                corner = 28.dp
            )
        }

        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(spacing.md)) {
                    Text(
                        text = current.name,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text("${current.category} · ${formatSize(current.size)}")
                    Text("Uploaded ${formatDate(current.createdAt)}")
                    Text("Version ${current.version}")
                    if (current.channelTitle.isNotEmpty()) {
                        Spacer(Modifier.height(spacing.sm))
                        ChannelChip(channelTitle = current.channelTitle)
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "Private channel — only this Telegram " +
                                "account can open it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (current.chunkCount > 0) {
                        Text("Split into ${current.chunkCount} parts (over 2 GB)")
                    }
                    if (current.encrypted) {
                        Row {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null
                            )
                            Text(" Encrypted on this device before upload")
                        }
                    }
                }
            }
        }

        if (downloadProgress != null) {
            item {
                val (downloaded, total) = downloadProgress!!
                Text(
                    text = "Downloading… ${formatSize(downloaded)} / ${formatSize(total)}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        item {
            Button(
                onClick = {
                    viewModel.downloadFile(current) { local ->
                        val uri = FileProvider.getUriForFile(
                            context,
                            "com.dev.alamin.tgdrive.app.fileprovider",
                            local
                        )
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, current.mimeType)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(intent, "Open with")
                            )
                        }.onFailure {
                            viewModel.showMessage(
                                "Downloaded to TGDrive folder. No app opens this file type."
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudDownload,
                    contentDescription = null
                )
                Text(" Download and open")
            }
        }

        item {
            OutlinedButton(
                onClick = { viewModel.shareLink(current) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(imageVector = Icons.Filled.Share, contentDescription = null)
                Text(" Get share link")
            }
        }

        if (pendingLink != null) {
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(spacing.md)) {
                        Text(
                            text = pendingLink!!,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = "Private-channel links only open for this " +
                                "Telegram account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            OutlinedButton(onClick = {
                                clipboard.setText(AnnotatedString(pendingLink!!))
                                viewModel.showMessage("Link copied.")
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = null
                                )
                                Text("Copy")
                            }
                            OutlinedButton(onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, pendingLink!!)
                                }
                                context.startActivity(
                                    Intent.createChooser(intent, "Share link")
                                )
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = null
                                )
                                Text("Share")
                            }
                        }
                    }
                }
            }
        }

        if (versions.size > 1) {
            item {
                Text("Versions", style = MaterialTheme.typography.titleMedium)
            }
            items(versions) { version ->
                Card(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(spacing.md)) {
                        Text("v${version.version} · ${formatSize(version.size)}")
                        Text(
                            text = formatDate(version.createdAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            if (current.isTrashed) {
                Button(
                    onClick = {
                        viewModel.restoreFromTrash(current)
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.RestoreFromTrash,
                        contentDescription = null
                    )
                    Text(" Restore from Trash")
                }
            } else {
                OutlinedButton(
                    onClick = { viewModel.moveToTrash(current); onBack() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(imageVector = Icons.Filled.Delete, contentDescription = null)
                    Text(" Move to Trash")
                }
            }
        }

        item {
            OutlinedButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Delete permanently")
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete permanently?") },
            text = {
                Text(
                    "This removes ${current.name} from Telegram and from this " +
                        "device. It cannot be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deletePermanently(current)
                    onBack()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}
