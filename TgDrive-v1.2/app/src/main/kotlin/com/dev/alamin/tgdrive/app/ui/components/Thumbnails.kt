package com.dev.alamin.tgdrive.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.dev.alamin.tgdrive.app.data.Category

/**
 * Shimmer placeholder: a soft moving sheen on surfaceContainerHigh.
 * Used while a thumbnail is loading or a list is being read.
 */
fun Modifier.shimmer(): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerX"
    )
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val sheen = MaterialTheme.colorScheme.surfaceContainerHighest
    background(
        brush = Brush.linearGradient(
            colors = listOf(base, sheen, base),
            start = Offset(x * 600f - 300f, 0f),
            end = Offset(x * 600f + 300f, 0f)
        )
    )
}

/**
 * One thumbnail tile: a real image when [imageModel] is available
 * (content URI, cached thumb file), otherwise a type icon + badge.
 * [badge] is the extension / type label (MP4, APK, PDF…).
 * [showPlay] overlays a play triangle for videos.
 */
@Composable
fun FileThumb(
    imageModel: Any?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    fallbackIcon: ImageVector = Icons.Filled.InsertDriveFile,
    badge: String? = null,
    showPlay: Boolean = false,
    corner: Dp = 12.dp
) {
    val shape = RoundedCornerShape(corner)
    var loading by remember { mutableStateOf(imageModel != null) }
    var failed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = shape
            )
            .then(if (loading) Modifier.shimmer() else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (imageModel != null && !failed) {
            AsyncImage(
                model = imageModel,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onLoading = { loading = true },
                onSuccess = { loading = false },
                onError = {
                    loading = false
                    failed = true
                }
            )
        }
        if (imageModel == null || failed) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }
        if (showPlay) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Play video",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        if (badge != null) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/** Big extension tile for documents in list rows, e.g. "PDF". */
@Composable
fun DocTile(
    extension: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(12.dp)
        ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = extension.uppercase().take(4),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

/** "Saved in: TGDrive Videos" pill, shown on file cards and in details. */
@Composable
fun ChannelChip(channelTitle: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = " Saved in: $channelTitle",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

/**
 * Storage ring: one arc segment per category, sized by its share of the
 * total stored bytes. Telegram storage is unlimited, so the ring shows the
 * mix, not a limit — the centre shows the total size.
 */
@Composable
fun StorageRing(
    sizesByCategory: Map<String, Long>,
    totalSize: Long,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val segmentColors = mapOf(
        Category.PHOTOS to scheme.primary,
        Category.VIDEOS to scheme.secondary,
        Category.DOCUMENTS to scheme.tertiary,
        Category.MUSIC to scheme.outline,
        Category.APKS to scheme.onSurfaceVariant
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            if (totalSize <= 0L) {
                drawArc(
                    color = scheme.surfaceContainerHighest,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            } else {
                var start = -90f
                for (category in Category.ALL) {
                    val share = (sizesByCategory[category] ?: 0L).toFloat() / totalSize
                    if (share <= 0f) continue
                    drawArc(
                        color = segmentColors[category] ?: scheme.primary,
                        startAngle = start,
                        sweepAngle = share * 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    start += share * 360f
                }
            }
        }
        Text(
            text = formatSize(totalSize),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
