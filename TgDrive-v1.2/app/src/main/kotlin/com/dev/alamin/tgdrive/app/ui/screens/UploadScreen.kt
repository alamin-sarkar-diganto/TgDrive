package com.dev.alamin.tgdrive.app.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.dev.alamin.tgdrive.app.data.Category
import com.dev.alamin.tgdrive.app.data.telegram.AuthState
import com.dev.alamin.tgdrive.app.data.telegram.SmartCategory
import com.dev.alamin.tgdrive.app.ui.PickedFile
import com.dev.alamin.tgdrive.app.ui.TgDriveViewModel
import com.dev.alamin.tgdrive.app.ui.components.formatDate
import com.dev.alamin.tgdrive.app.ui.components.formatSize
import com.dev.alamin.tgdrive.app.ui.theme.spacing

@Composable
fun UploadScreen(viewModel: TgDriveViewModel) {
    val spacing = MaterialTheme.spacing
    val context = LocalContext.current
    val picked by viewModel.pickedFile.collectAsState()
    val progress by viewModel.uploadProgress.collectAsState()
    val activeUploads by viewModel.activeUploads.collectAsState()
    val encryptionEnabled by viewModel.encryptionEnabled.collectAsState()
    val cryptoUnlocked by viewModel.cryptoUnlocked.collectAsState()
    val authState by viewModel.authState.collectAsState()
    val apiId by viewModel.apiId.collectAsState()
    val apiHash by viewModel.apiHash.collectAsState()
    val channelsReady by viewModel.channelsReady.collectAsState()
    val lastUploadResult by viewModel.lastUploadResult.collectAsState()
    var category by remember { mutableStateOf(Category.DOCUMENTS) }

    // Upload is blocked until every piece is in place; the card below says
    // exactly which piece is missing instead of failing silently later.
    val blockReason: String? = when {
        apiId.isEmpty() || apiHash.isEmpty() ->
            "API keys missing — set api_id and api_hash in Settings first."
        authState != AuthState.Ready ->
            "Telegram is not logged in — log in with your phone number first."
        !channelsReady ->
            "Storage channels are not ready yet — set them up below."
        else -> null
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        handlePickedUri(context, uri, viewModel) { suggestion ->
            category = suggestion.category
        }
    }

    // System photo picker (Photos / Google Photos): photos and videos,
    // including cloud-backed Google Photos items. The picked file streams
    // through a temp cache copy and is deleted after upload — nothing is
    // saved permanently on the device.
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        handlePickedUri(context, uri, viewModel) { suggestion ->
            category = suggestion.category
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        item {
            Text(
                text = "Upload a file",
                style = MaterialTheme.typography.headlineSmall
            )
        }

        if (blockReason != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(spacing.md)) {
                        Text(
                            text = "Upload is blocked",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = blockReason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        if (!channelsReady && apiId.isNotEmpty() &&
                            apiHash.isNotEmpty() && authState == AuthState.Ready
                        ) {
                            Spacer(Modifier.height(spacing.sm))
                            Button(onClick = { viewModel.setupChannelsNow() }) {
                                Text("Set up channels now")
                            }
                        }
                    }
                }
            }
        }

        if (lastUploadResult != null) {
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = lastUploadResult!!,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(spacing.md)
                    )
                }
            }
        }

        item {
            Button(
                onClick = {
                    photoPicker.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageAndVideo
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Choose photo or video (Gallery)")
            }
        }

        item {
            OutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Choose any file")
            }
        }

        item {
            Text(
                text = "Stream upload: a file picked from the Gallery (even a " +
                    "Google Photos cloud photo) is streamed through a temp " +
                    "copy and deleted right after upload — it never stays on " +
                    "this phone. The bytes still pass through the phone, so " +
                    "it uses mobile data / Wi-Fi like a download + upload.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val file = picked
        if (file != null) {
            item {
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(spacing.md)) {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${formatSize(file.size)} · ${file.mimeType}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (file.suggestion.isScreenshot) {
                            Spacer(Modifier.height(spacing.xs))
                            Text(
                                text = "Looks like a screenshot — suggested: Photos.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = "Category",
                            style = MaterialTheme.typography.titleSmall
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            modifier = Modifier.padding(top = spacing.xs)
                        ) {
                            for (chip in Category.ALL) {
                                item {
                                    FilterChip(
                                        selected = category == chip,
                                        onClick = { category = chip },
                                        label = { Text(chip) }
                                    )
                                }
                            }
                        }
                        if (encryptionEnabled) {
                            Spacer(Modifier.height(spacing.sm))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null
                                )
                                Text(
                                    text = if (cryptoUnlocked) {
                                        " Will be encrypted before upload."
                                    } else {
                                        " Encryption is on — unlock it in Settings first."
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.md))
                        Button(
                            onClick = { viewModel.uploadPicked(category) },
                            enabled = progress == null && blockReason == null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Upload to $category")
                        }
                    }
                }
            }
        }

        if (progress != null) {
            val (sent, total) = progress!!
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(spacing.md)) {
                        Text(
                            text = "Uploading… ${formatSize(sent)} / ${formatSize(total)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(spacing.sm))
                        LinearProgressIndicator(
                            progress = {
                                if (total > 0) sent.toFloat() / total.toFloat() else 0f
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(spacing.sm))
                        OutlinedButton(
                            onClick = { viewModel.pauseUpload() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Pause,
                                contentDescription = null
                            )
                            Text(" Pause")
                        }
                    }
                }
            }
        }

        val paused = activeUploads.filter { it.status == "PAUSED" }
        if (paused.isNotEmpty()) {
            item {
                Text(
                    text = "Paused uploads",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(paused, key = { it.id }) { upload ->
                Card(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(spacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = upload.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1
                            )
                            Text(
                                text = "${upload.category} · ${formatSize(upload.size)} · " +
                                    formatDate(upload.createdAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = { viewModel.resumeUpload(upload) }) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null
                            )
                            Text("Resume")
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Files over 2 GB are split into parts automatically and " +
                    "joined again on download. A file you already uploaded is " +
                    "not uploaded twice — it is linked to the existing copy.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Shared by both pickers: read name / size / mime from a content URI. */
private fun handlePickedUri(
    context: Context,
    uri: Uri,
    viewModel: TgDriveViewModel,
    onSuggestion: (SmartCategory.Suggestion) -> Unit
) {
    val resolver = context.contentResolver
    var name = "file"
    var size = 0L
    var mime = "application/octet-stream"
    resolver.query(uri, null, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nameCol >= 0) name = cursor.getString(nameCol) ?: name
            if (sizeCol >= 0) size = cursor.getLong(sizeCol)
        }
    }
    mime = resolver.getType(uri) ?: mime
    val suggestion = SmartCategory.suggest(name, mime)
    onSuggestion(suggestion)
    viewModel.setPickedFile(PickedFile(uri, name, mime, size, suggestion))
}
