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
    context: Context,
    track: Track,
    playing: Boolean,
    position: Long,
    duration: Long,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    queueTracks: List<Track>,
    queueKeys: List<Long>,
    queueVisible: Boolean,
    onBack: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    isFavorite: Boolean,
    onFavorite: () -> Unit,
    onQueue: () -> Unit,
    onPlayQueued: (Long) -> Unit,
    onRemoveQueued: (Long) -> Unit,
    onMoveQueued: (Long, Int) -> Unit,
    onClearQueue: () -> Unit
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    var verticalDrag by remember { mutableFloatStateOf(0f) }
    val dismissThreshold = with(LocalDensity.current) { 120.dp.toPx() }

    LaunchedEffect(queueVisible) {
        if (queueVisible) {
            kotlinx.coroutines.yield()
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    val swipeDownConnection = remember(scrollState, dismissThreshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (scrollState.value == 0 && available.y > 0f) {
                    verticalDrag = (verticalDrag + available.y).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                // If the user reverses direction during a pull-down, cancel the pending dismiss.
                if (verticalDrag > 0f && available.y < 0f) {
                    val previous = verticalDrag
                    verticalDrag = (verticalDrag + available.y).coerceAtLeast(0f)
                    return Offset(0f, verticalDrag - previous)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val dragAtRelease = verticalDrag
                if (dragAtRelease > 0f) {
                    if (dragAtRelease >= dismissThreshold) {
                        verticalDrag = 0f
                        onBack()
                    } else {
                        Animatable(dragAtRelease).animateTo(
                            0f,
                            spring(dampingRatio = 0.78f, stiffness = 420f)
                        ) { verticalDrag = value }
                        verticalDrag = 0f
                    }
                }
                return Velocity.Zero
            }
        }
    }

    Column(
        Modifier.fillMaxSize()
            .background(Ink)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .nestedScroll(swipeDownConnection)
            .graphicsLayer { translationY = verticalDrag }
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("⌄", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.clickable { onBack() }.padding(8.dp))
            Spacer(Modifier.weight(1f))
            Text("NOW PLAYING", color = Muted, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(40.dp))
        }
        Spacer(Modifier.height(24.dp))
        AlbumArtwork(context, track.artworkUri, Modifier.fillMaxWidth().aspectRatio(1f), fallbackAudioUri = track.uri)
        Spacer(Modifier.height(28.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(track.title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = Muted, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.album, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(if (isFavorite) "♥" else "♡", color = if (isFavorite) Accent else Muted,
                style = MaterialTheme.typography.headlineMedium, modifier = Modifier.clickable { onFavorite() }.padding(10.dp))
        }
        Spacer(Modifier.height(18.dp))
        SmoothSeekBar(position = position, duration = duration, onSeek = onSeek)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(position), color = Muted, style = MaterialTheme.typography.labelSmall)
            Text(formatTime(duration), color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("⤨", color = if (shuffleEnabled) Accent else Muted, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.clickable { onShuffle() }.padding(6.dp))
            Text("|◀", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.clickable { onPrevious() }.padding(6.dp))
            Box(Modifier.size(68.dp).background(Accent, RoundedCornerShape(50)).clickable { onToggle() }, contentAlignment = Alignment.Center) {
                Text(if (playing) "Ⅱ" else "▶", color = Ink, style = MaterialTheme.typography.headlineLarge)
            }
            Text("▶|", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.clickable { onNext() }.padding(6.dp))
            Text(if (repeatMode == Player.REPEAT_MODE_ONE) "↻¹" else "↻",
                color = if (repeatMode != Player.REPEAT_MODE_OFF) Accent else Muted,
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.clickable { onRepeat() }.padding(6.dp))
            Text("☷", color = Accent, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.clickable { onQueue() }.padding(6.dp))
        }

        if (queueVisible) {
            Spacer(Modifier.height(30.dp))
            HorizontalDivider(color = Panel)
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Queue", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Up next · ${queueTracks.size} tracks", color = Muted, style = MaterialTheme.typography.labelMedium)
                }
                Text(if (shuffleEnabled) "Shuffle on" else "Shuffle", color = if (shuffleEnabled) Accent else Muted,
                    modifier = Modifier.clickable { onShuffle() }.padding(8.dp))
                Text("Clear", color = Muted, modifier = Modifier.clickable { onClearQueue() }.padding(8.dp))
            }
            if (queueTracks.isEmpty()) {
                Text("Your queue is empty. Add songs from your library to see them here.", color = Muted,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp))
            } else {
                queueTracks.forEachIndexed { index, queuedTrack ->
                    val itemKey = queueKeys.getOrNull(index) ?: -1L
                    key(itemKey) {
                        QueueTrackRow(
                            itemKey = itemKey,
                            position = index,
                            track = queuedTrack,
                            isCurrent = false,
                            onPlay = { if (itemKey >= 0L) onPlayQueued(itemKey) },
                            onRemove = { if (itemKey >= 0L) onRemoveQueued(itemKey) },
                            onMove = { direction -> if (itemKey >= 0L) onMoveQueued(itemKey, direction) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        } else {
            Spacer(Modifier.height(28.dp))
        }
    }
}
