package com.arya.music.ui.player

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
import com.arya.music.ui.components.formatTime
import com.arya.music.ui.components.AlbumArtwork
import com.arya.music.ui.components.SmoothSeekBar
import com.arya.music.ui.components.QueueTrackRow
@Composable
fun MiniPlayer(
    context: Context, track: Track, playing: Boolean, position: Long, duration: Long,
    onQueue: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit, onOpen: () -> Unit
) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).clickable { onOpen() }.padding(horizontal = 12.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AlbumArtwork(context, track.artworkUri, Modifier.size(44.dp).background(Ink, RoundedCornerShape(10.dp)), fallbackAudioUri = track.uri)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            Text("|◀", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.clickable { onPrevious() }.padding(6.dp))
            Text(if (playing) "Ⅱ" else "▶", color = Accent, modifier = Modifier.clickable { onToggle() }.padding(8.dp))
            Text("▶|", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.clickable { onNext() }.padding(6.dp))
            Text("☷", color = Accent, modifier = Modifier.clickable { onQueue() }.padding(6.dp))
        }
        SmoothSeekBar(
            position = position,
            duration = duration,
            onSeek = onSeek,
            modifier = Modifier.height(22.dp)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(position), color = Muted, style = MaterialTheme.typography.labelSmall)
            Text(formatTime(duration), color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun NowPlayingScreen(
    context: Context, track: Track, playing: Boolean, position: Long, duration: Long,
    shuffleEnabled: Boolean, repeatMode: Int, queueTracks: List<Track>, queueKeys: List<Long>,
    queueVisible: Boolean, onBack: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit,
    onPrevious: () -> Unit, onSeek: (Long) -> Unit, onShuffle: () -> Unit, onRepeat: () -> Unit,
    isFavorite: Boolean, onFavorite: () -> Unit, onQueue: () -> Unit,
    onPlayQueued: (Long) -> Unit, onRemoveQueued: (Long) -> Unit,
    onMoveQueued: (Long, Int) -> Unit, onClearQueue: () -> Unit
) {
    val scrollState = rememberScrollState()
    var verticalDrag by remember { mutableFloatStateOf(0f) }
    var menuExpanded by remember { mutableStateOf(false) }
    val dismissThreshold = with(LocalDensity.current) { 120.dp.toPx() }

    val swipeDownConnection = remember(scrollState, dismissThreshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (scrollState.value == 0 && available.y > 0f) {
                    verticalDrag = (verticalDrag + available.y).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                if (verticalDrag > 0f && available.y < 0f) {
                    val old = verticalDrag
                    verticalDrag = (verticalDrag + available.y).coerceAtLeast(0f)
                    return Offset(0f, verticalDrag - old)
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                val drag = verticalDrag
                if (drag > 0f) {
                    if (drag >= dismissThreshold) {
                        verticalDrag = 0f
                        onBack()
                    } else {
                        Animatable(drag).animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f)) {
                            verticalDrag = value
                        }
                        verticalDrag = 0f
                    }
                }
                return Velocity.Zero
            }
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        androidx.compose.ui.graphics.Color(0xFF77758F),
                        androidx.compose.ui.graphics.Color(0xFF55548B),
                        androidx.compose.ui.graphics.Color(0xFF30377F)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .nestedScroll(swipeDownConnection)
            .graphicsLayer { translationY = verticalDrag }
    ) {
        val artworkSize = minOf(maxWidth - 48.dp, maxHeight * 0.43f).coerceAtLeast(220.dp)
        Column(
            Modifier.fillMaxSize().verticalScroll(scrollState).padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("⌄", color = androidx.compose.ui.graphics.Color.White,
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.clickable { onBack() }.padding(end = 14.dp))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (queueVisible) "UP NEXT" else "NOW PLAYING",
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                    Text(track.title, color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    Text("⋮", color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.clickable { menuExpanded = true }.padding(start = 14.dp))
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(if (queueVisible) "Hide queue" else "Show queue") },
                            onClick = { menuExpanded = false; onQueue() }
                        )
                        DropdownMenuItem(
                            text = { Text("Close player") },
                            onClick = { menuExpanded = false; onBack() }
                        )
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            Box(
                Modifier.size(artworkSize).background(
                    androidx.compose.ui.graphics.Color(0xFF85849B), RoundedCornerShape(9.dp)
                ),
                contentAlignment = Alignment.Center
            ) {
                AlbumArtwork(context, track.artworkUri, Modifier.fillMaxSize(), fallbackAudioUri = track.uri)
            }

            Spacer(Modifier.height(56.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track.title, color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(if (isFavorite) "♥" else "♡", color = androidx.compose.ui.graphics.Color.White,
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.clickable { onFavorite() }.padding(start = 12.dp))
            }

            Spacer(Modifier.height(18.dp))
            SmoothSeekBar(position = position, duration = duration, onSeek = onSeek,
                modifier = Modifier.fillMaxWidth().height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(position), color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.labelSmall)
                Text(formatTime(duration), color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.labelSmall)
            }

            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("⤨", color = if (shuffleEnabled) androidx.compose.ui.graphics.Color.White
                    else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.58f),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.clickable { onShuffle() }.padding(4.dp))
                Text("|◀", color = androidx.compose.ui.graphics.Color.White,
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.clickable { onPrevious() }.padding(4.dp))
                Box(Modifier.size(68.dp).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(50))
                    .clickable { onToggle() }, contentAlignment = Alignment.Center) {
                    Text(if (playing) "Ⅱ" else "▶", color = androidx.compose.ui.graphics.Color(0xFF41427F),
                        style = MaterialTheme.typography.headlineLarge)
                }
                Text("▶|", color = androidx.compose.ui.graphics.Color.White,
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.clickable { onNext() }.padding(4.dp))
                Text(if (repeatMode == Player.REPEAT_MODE_ONE) "↻¹" else "↻",
                    color = if (repeatMode != Player.REPEAT_MODE_OFF) androidx.compose.ui.graphics.Color.White
                    else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.58f),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.clickable { onRepeat() }.padding(4.dp))
            }

            Spacer(Modifier.height(34.dp))
            if (queueVisible) {
                HorizontalDivider(color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.18f))
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Queue", color = androidx.compose.ui.graphics.Color.White,
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Up next · ${queueTracks.size} tracks",
                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    Text("Clear", color = androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.clickable { onClearQueue() }.padding(8.dp))
                }
                if (queueTracks.isEmpty()) {
                    Text("Your queue is empty. Add songs from your library to see them here.",
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp))
                } else {
                    queueTracks.forEachIndexed { index, queuedTrack ->
                        val itemKey = queueKeys.getOrNull(index) ?: -1L
                        key(itemKey) {
                            QueueTrackRow(
                                itemKey = itemKey, position = index, track = queuedTrack, isCurrent = false,
                                onPlay = { if (itemKey >= 0L) onPlayQueued(itemKey) },
                                onRemove = { if (itemKey >= 0L) onRemoveQueued(itemKey) },
                                onMove = { direction -> if (itemKey >= 0L) onMoveQueued(itemKey, direction) }
                            )
                        }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth()
                        .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.13f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    Text("LYRICS", color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.88f),
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    Text("Lyrics aren't available for this track.",
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.68f),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
