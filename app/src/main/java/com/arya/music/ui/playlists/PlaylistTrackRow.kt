package com.arya.music.ui.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arya.music.data.Track
import com.arya.music.ui.theme.Accent
import com.arya.music.ui.theme.Muted
import com.arya.music.ui.theme.Panel
import com.arya.music.ui.components.AlbumArtwork

@Composable
fun PlaylistTrackRow(
    track: Track,
    isCurrent: Boolean,
    isEditing: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
    onQueue: () -> Unit = {},
    allowRemove: Boolean = true,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onSelect: () -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val dragThreshold = with(density) { 58.dp.toPx() }
    val removeThreshold = with(density) { 72.dp.toPx() }
    val scope = rememberCoroutineScope()
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnRemove by rememberUpdatedState(onRemove)
    val latestOnQueue by rememberUpdatedState(onQueue)
    var verticalOffset by remember(track.id) { mutableFloatStateOf(0f) }
    var horizontalOffset by remember(track.id) { mutableFloatStateOf(0f) }

    Row(
        Modifier.fillMaxWidth()
            .background(if (isSelected) Accent.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(12.dp))
            .combinedClickable(onClick = { if (isSelectionMode) onSelect() else onPlay() }, onLongClick = onSelect)
            .graphicsLayer { translationY = verticalOffset; translationX = horizontalOffset }
            .pointerInput(track.id, isEditing) {
                if (isEditing) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { verticalOffset = 0f },
                        onDrag = { change, amount ->
                            change.consume()
                            verticalOffset += amount.y
                            if (verticalOffset >= dragThreshold) { latestOnMove(1); verticalOffset -= dragThreshold }
                            else if (verticalOffset <= -dragThreshold) { latestOnMove(-1); verticalOffset += dragThreshold }
                        },
                        onDragEnd = { scope.launch { Animatable(verticalOffset).animateTo(0f, spring()) { verticalOffset = value } } },
                        onDragCancel = { scope.launch { Animatable(verticalOffset).animateTo(0f, spring()) { verticalOffset = value } } }
                    )
                }
            }
            .pointerInput(track.id, allowRemove, isEditing) {
                if (!isEditing) detectHorizontalDragGestures(
                    onDragStart = { horizontalOffset = 0f },
                    onHorizontalDrag = { change, amount -> change.consume(); horizontalOffset += amount },
                    onDragEnd = {
                        val distance = horizontalOffset
                        when {
                            distance > dragThreshold -> latestOnQueue()
                            allowRemove && distance < -removeThreshold -> {
                                scope.launch {
                                    Animatable(horizontalOffset).animateTo(-size.width.toFloat(), spring()) { horizontalOffset = value }
                                    latestOnRemove()
                                }
                            }
                        }
                        if (distance >= -removeThreshold || !allowRemove) {
                            scope.launch { Animatable(horizontalOffset).animateTo(0f, spring()) { horizontalOffset = value } }
                        }
                    },
                    onDragCancel = { scope.launch { Animatable(horizontalOffset).animateTo(0f, spring()) { horizontalOffset = value } } }
                )
            }
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isEditing) Text("⠿", color = Accent, modifier = Modifier.padding(end = 10.dp))
        AlbumArtwork(context, track.artworkUri, Modifier.size(44.dp), fallbackAudioUri = track.uri)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, color = if (isCurrent) Accent else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Muted, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    HorizontalDivider(color = Panel)
}
