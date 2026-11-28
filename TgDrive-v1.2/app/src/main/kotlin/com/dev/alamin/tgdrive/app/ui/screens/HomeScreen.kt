package com.dev.alamin.tgdrive.app.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.dev.alamin.tgdrive.app.data.Category
import com.dev.alamin.tgdrive.app.ui.TgDriveViewModel
import com.dev.alamin.tgdrive.app.ui.components.ChannelChip
import com.dev.alamin.tgdrive.app.ui.components.FileThumb
import com.dev.alamin.tgdrive.app.ui.components.StorageRing
import com.dev.alamin.tgdrive.app.ui.components.categoryDescription
import com.dev.alamin.tgdrive.app.ui.components.categoryIcon
import com.dev.alamin.tgdrive.app.ui.components.formatDate
import com.dev.alamin.tgdrive.app.ui.components.formatSize
import com.dev.alamin.tgdrive.app.ui.theme.spacing
import java.io.File

/**
 * Premium Home: glassy storage hero with a category-mix ring, category
 * cards with cover thumbnails, and recent files with thumbnails + the
 * channel each file is saved in.
 */
@Composable
fun HomeScreen(
    viewModel: TgDriveViewModel,
    onOpenCategory: (String) -> Unit,
    onOpenFile: (Long) -> Unit,
    onUpload: () -> Unit
) {
    val spacing = MaterialTheme.spacing
    val totalSize by viewModel.totalSize.collectAsState()
    val totalCount by viewModel.totalCount.collectAsState()
    val counts by viewModel.countByCategory.collectAsState(initial = emptyList())
    val sizes by viewModel.sizeByCategory.collectAsState(initial = emptyList())
    val files by viewModel.allFiles.collectAsState()
    val encryptionEnabled by viewModel.encryptionEnabled.collectAsState()

    // Spring entrance for the hero card.
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val heroScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.96f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "heroScale"
    )
    val heroAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "heroAlpha"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = heroScale
                        scaleY = heroScale
                        alpha = heroAlpha
                    }
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Your drive",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = "$totalCount files stored on Telegram",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Unlimited storage — your own private channels",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (encryptionEnabled) {
                            Spacer(Modifier.height(spacing.xs))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = " Encryption is on",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    StorageRing(
                        sizesByCategory = sizes.associate { it.category to it.s },
                        totalSize = totalSize,
                        modifier = Modifier.size(96.dp)
                    )
                }
            }
        }

        item {
            Text(
                text = "Categories",
                style = MaterialTheme.typography.titleMedium
            )
        }

        item {
            val cells = Category.ALL + "Upload"
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                for (row in cells.chunked(2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        for (cell in row) {
                            if (cell == "Upload") {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primary
                                    ),
                                    shape = MaterialTheme.shapes.extraLarge,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onUpload() }
                                ) {
                                    Column(Modifier.padding(spacing.md)) {
                                        Icon(
                                            imageVector = Icons.Filled.CloudUpload,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Spacer(Modifier.height(spacing.sm))
                                        Text(
                                            text = "Upload",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Text(
                                            text = "Add a file",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                            } else {
                                val count =
                                    counts.firstOrNull { it.category == cell }?.c ?: 0
                                val cover = files.firstOrNull { it.category == cell }
                                Card(
                                    shape = MaterialTheme.shapes.extraLarge,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onOpenCategory(cell) }
                                ) {
                                    Column(Modifier.padding(spacing.md)) {
                                        if (cover != null) {
                                            val thumb by produceState<File?>(
                                                initialValue = null, cover.id
                                            ) {
                                                value = viewModel.thumbnails
                                                    .backedUpThumb(cover)
                                            }
                                            FileThumb(
                                                imageModel = thumb,
                                                fallbackIcon = categoryIcon(cell),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(84.dp)
                                            )
                                            Spacer(Modifier.height(spacing.sm))
                                        } else {
                                            Icon(
                                                imageVector = categoryIcon(cell),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(28.dp)
                                            )
                                            Spacer(Modifier.height(spacing.sm))
                                        }
                                        Text(
                                            text = cell,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "$count ${categoryDescription(cell).lowercase()}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item {
            Text(
                text = "Recent files",
                style = MaterialTheme.typography.titleMedium
            )
        }

        if (files.isEmpty()) {
            item {
                Text(
                    text = "Nothing here yet. Upload your first file and it will " +
                        "be stored in its Telegram channel.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(files.take(5)) { file ->
                Card(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenFile(file.id) }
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
                            modifier = Modifier.size(56.dp),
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
                                text = "${formatSize(file.size)} · ${formatDate(file.createdAt)}",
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
        }
    }
}
