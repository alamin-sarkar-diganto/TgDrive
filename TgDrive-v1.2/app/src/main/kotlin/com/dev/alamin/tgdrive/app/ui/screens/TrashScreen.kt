package com.dev.alamin.tgdrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dev.alamin.tgdrive.app.data.db.DriveFileEntity
import com.dev.alamin.tgdrive.app.ui.TgDriveViewModel
import com.dev.alamin.tgdrive.app.ui.components.FileThumb
import com.dev.alamin.tgdrive.app.ui.components.categoryIcon
import com.dev.alamin.tgdrive.app.ui.components.formatDate
import com.dev.alamin.tgdrive.app.ui.components.formatSize
import com.dev.alamin.tgdrive.app.ui.theme.spacing
import java.io.File

/** Trash: 30 days to restore, then permanent deletion. */
@Composable
fun TrashScreen(viewModel: TgDriveViewModel) {
    val spacing = MaterialTheme.spacing
    val trashed by viewModel.trashedFiles.collectAsState()
    var confirmDelete by remember { mutableStateOf<DriveFileEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(spacing.md)
    ) {
        Text(
            text = "Trash",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "Files are kept here for 30 days, then deleted permanently.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = spacing.xs, bottom = spacing.md)
        )

        if (trashed.isEmpty()) {
            Text(
                text = "Trash is empty.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                items(trashed, key = { it.id }) { file ->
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
                            val thumb by produceState<File?>(
                                initialValue = null, file.id
                            ) {
                                value = viewModel.thumbnails.backedUpThumb(file)
                            }
                            FileThumb(
                                imageModel = thumb,
                                fallbackIcon = categoryIcon(file.category),
                                modifier = Modifier.size(48.dp),
                                corner = 12.dp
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
                                    text = "${formatSize(file.size)} · deleted " +
                                        formatDate(file.trashedAt ?: file.createdAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(onClick = { viewModel.restoreFromTrash(file) }) {
                                Icon(
                                    imageVector = Icons.Filled.RestoreFromTrash,
                                    contentDescription = null
                                )
                                Text("Restore")
                            }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = spacing.md,
                                    end = spacing.md,
                                    bottom = spacing.md
                                )
                        ) {
                            OutlinedButton(
                                onClick = { confirmDelete = file },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteForever,
                                    contentDescription = null
                                )
                                Text(" Delete permanently")
                            }
                        }
                    }
                }
            }
        }
    }

    val target = confirmDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete permanently?") },
            text = {
                Text(
                    "This removes ${target.name} from Telegram and from this " +
                        "device. It cannot be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    viewModel.deletePermanently(target)
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            }
        )
    }
}
