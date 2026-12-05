package com.arya.music.ui.playlists

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import com.arya.music.data.Track
import com.arya.music.ui.theme.Accent
import com.arya.music.ui.theme.Ink
import com.arya.music.ui.theme.Muted
import com.arya.music.ui.theme.Panel
import com.arya.music.data.libraryGroupKey
import com.arya.music.ui.components.AlbumArtwork
import com.arya.music.ui.components.SmoothSeekBar
import com.arya.music.ui.components.QueueTrackRow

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
