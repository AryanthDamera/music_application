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
    onQueue: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit,
    onSeek: (Long) -> Unit, onOpen: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(22.dp))
            .clickable { onOpen() }
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumArtwork(
                context,
                track.artworkUri,
                Modifier.size(44.dp).background(Ink, RoundedCornerShape(5.dp)),
                fallbackAudioUri = track.uri
            )
            Spacer(Modifier.width(10.dp))
            Column(
                Modifier.weight(1f).clickable { onOpen() },
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    track.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    track.artist,
                    color = Muted,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "◀|",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.clickable { onPrevious() }.padding(horizontal = 5.dp, vertical = 8.dp)
                )
                Text(
                    if (playing) "Ⅱ" else "▶",
                    color = Accent,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.clickable { onToggle() }.padding(horizontal = 7.dp, vertical = 8.dp)
                )
                Text(
                    "|▶",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.clickable { onNext() }.padding(horizontal = 5.dp, vertical = 8.dp)
                )
                Text(
                    "☷",
                    color = Accent,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.clickable { onQueue() }.padding(start = 7.dp, end = 2.dp, top = 8.dp, bottom = 8.dp)
                )
            }
        }

        Spacer(Modifier.height(2.dp))
        SmoothSeekBar(
            position = position,
            duration = duration,
            onSeek = onSeek,
            modifier = Modifier.fillMaxWidth().height(15.dp)
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 0.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                formatTime(position),
                color = Muted,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium
            )
            Text(
                formatTime(duration),
                color = Muted,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium
            )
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
    onMoveQueued: (Long, Int) -> Unit, onClearQueue: () -> Unit,
    sourceTitle: String = "Your library"
) {
    val scrollState = rememberScrollState()
    var verticalDrag by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val dismissThreshold = with(density) { 112.dp.toPx() }
    val dismissDistance = with(density) { 760.dp.toPx() }

    // Only take over downward movement when the page is already at its top.
    // This avoids competing with the page's own vertical scrolling.
    val swipeDownConnection = remember(scrollState, dismissThreshold, dismissDistance, onBack) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && scrollState.value == 0) {
                    val delta = available.y * 0.88f
                    verticalDrag = (verticalDrag + delta).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                if (verticalDrag > 0f && available.y < 0f) {
                    val consumed = minOf(verticalDrag, -available.y)
                    verticalDrag -= consumed
                    return Offset(0f, -consumed)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val drag = verticalDrag
                if (drag > 0f) {
                    val shouldDismiss = drag >= dismissThreshold ||
                        (available.y > 1250f && drag >= dismissThreshold * 0.2f)
                    val animation = Animatable(drag)
                    if (shouldDismiss) {
                        animation.animateTo(
                            dismissDistance,
                            animationSpec = androidx.compose.animation.core.tween(
                                durationMillis = 210,
                                easing = androidx.compose.animation.core.FastOutSlowInEasing
                            )
                        ) { verticalDrag = value }
                        verticalDrag = 0f
                        onBack()
                    } else {
                        animation.animateTo(
                            0f,
                            animationSpec = spring(
                                dampingRatio = 0.82f,
                                stiffness = 360f
                            )
                        ) { verticalDrag = value }
                        verticalDrag = 0f
                    }
                }
                return Velocity.Zero
            }
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(Ink)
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
                    Text(if (sourceTitle == "Your library") "PLAYING FROM" else "PLAYING FROM PLAYLIST",
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                    Text(sourceTitle, color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(38.dp))
            }

            Spacer(Modifier.height(48.dp))
            Box(
                Modifier.size(artworkSize).background(
                    androidx.compose.ui.graphics.Color(0xFF85849B), RoundedCornerShape(9.dp)
                ),
                contentAlignment = Alignment.Center
            ) {
                AlbumArtwork(context, track.artworkUri, Modifier.fillMaxSize(), fallbackAudioUri = track.uri)
            }

            Spacer(Modifier.height(64.dp))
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

            Spacer(Modifier.height(30.dp))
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

            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "☷",
                    color = if (queueVisible) androidx.compose.ui.graphics.Color.White
                        else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.clickable { onQueue() }.padding(horizontal = 8.dp, vertical = 6.dp)
                )
                Text(
                    "Queue",
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clickable { onQueue() }.padding(end = 4.dp, top = 6.dp, bottom = 6.dp)
                )
            }

            Spacer(Modifier.height(22.dp))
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
