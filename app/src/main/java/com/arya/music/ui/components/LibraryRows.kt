package com.arya.music.ui.components

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.unit.Velocity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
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
@Composable
fun QueueTrackRow(
    itemKey: Long,
    position: Int,
    track: Track,
    modifier: Modifier = Modifier,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var rowHeightPx by remember(itemKey) { mutableIntStateOf(with(density) { 60.dp.roundToPx() }) }
    val dragThreshold = rowHeightPx.coerceAtLeast(1).toFloat()
    val horizontalRemoveThreshold = with(density) { 72.dp.toPx() }
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnRemove by rememberUpdatedState(onRemove)
    val scope = rememberCoroutineScope()
    var verticalOffset by remember(itemKey) { mutableFloatStateOf(0f) }
    var horizontalOffset by remember(itemKey) { mutableFloatStateOf(0f) }
    var isDragging by remember(itemKey) { mutableStateOf(false) }
    val positionOffset = remember(itemKey) { Animatable(0f) }
    var previousPosition by remember(itemKey) { mutableIntStateOf(position) }

    LaunchedEffect(position) {
        val oldPosition = previousPosition
        previousPosition = position
        if (oldPosition != position && !isDragging) {
            positionOffset.snapTo((oldPosition - position) * rowHeightPx.toFloat())
            positionOffset.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 240, easing = LinearOutSlowInEasing)
            )
        }
    }

    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = verticalOffset + positionOffset.value
                translationX = horizontalOffset
                shadowElevation = if (isDragging) 12f else 0f
            }
            .zIndex(if (isDragging) 1f else 0f)
            .pointerInput(itemKey) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { isDragging = true; verticalOffset = 0f },
                    onDrag = { change, amount ->
                        change.consume()
                        verticalOffset += amount.y
                        // Keep the drag offset continuous. Process only one row crossing
                        // per pointer event so a large touch delta cannot trigger several
                        // reorder callbacks in the same frame and make the row jump ahead.
                        if (verticalOffset >= dragThreshold) {
                            latestOnMove(1)
                            verticalOffset -= dragThreshold
                        } else if (verticalOffset <= -dragThreshold) {
                            latestOnMove(-1)
                            verticalOffset += dragThreshold
                        }
                    },
                    onDragEnd = {
                        isDragging = false
                        scope.launch {
                            Animatable(verticalOffset).animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 420f)) {
                                verticalOffset = value
                            }
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        scope.launch {
                            Animatable(verticalOffset).animateTo(0f, spring()) { verticalOffset = value }
                        }
                    }
                )
            }
            .pointerInput(itemKey) {
                detectHorizontalDragGestures(
                    onDragStart = { horizontalOffset = 0f },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        horizontalOffset += amount
                    },
                    onDragEnd = {
                        if (horizontalOffset < -horizontalRemoveThreshold) {
                            scope.launch {
                                Animatable(horizontalOffset).animateTo(-size.width.toFloat(), spring(dampingRatio = 0.82f, stiffness = 500f)) {
                                    horizontalOffset = value
                                }
                                latestOnRemove()
                            }
                        } else {
                            scope.launch {
                                Animatable(horizontalOffset).animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 420f)) {
                                    horizontalOffset = value
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            Animatable(horizontalOffset).animateTo(0f, spring()) { horizontalOffset = value }
                        }
                    }
                )
            }
            // Measure the complete row including its vertical padding. Measuring
            // after padding returned only the 44dp content height, while Lazy/Column
            // positions rows using content plus padding; that mismatch caused early
            // reorder thresholds and made the dragged row jump ahead of the finger.
            .onSizeChanged { rowHeightPx = it.height }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("⠿", color = Muted, modifier = Modifier.padding(end = 10.dp))
        AlbumArtwork(context, track.artworkUri, Modifier.size(44.dp), fallbackAudioUri = track.uri)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).clickable(onClick = onPlay)) {
            Text(track.title, color = if (isCurrent) Accent else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Muted, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (isCurrent) "♫" else "≡", color = if (isCurrent) Accent else Muted,
            modifier = Modifier.padding(horizontal = 8.dp))
    }
    HorizontalDivider(color = Panel)
}

@Composable

fun TrackRow(
    track: Track, isCurrent: Boolean, isFavorite: Boolean,
    onClick: () -> Unit, onFavorite: () -> Unit, onQueue: () -> Unit, onPlaylist: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val swipeThreshold = with(density) { 72.dp.toPx() }
    val scope = rememberCoroutineScope()
    val latestOnQueue by rememberUpdatedState(onQueue)
    val latestOnPlaylist by rememberUpdatedState(onPlaylist)
    var dragDistance by remember(track.id) { mutableFloatStateOf(0f) }
    var horizontalOffset by remember(track.id) { mutableFloatStateOf(0f) }

    Column {
        Row(
            Modifier.fillMaxWidth()
                .graphicsLayer { translationX = horizontalOffset }
                .pointerInput(track.id) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragDistance = 0f
                            horizontalOffset = 0f
                        },
                        onHorizontalDrag = { change, delta ->
                            change.consume()
                            dragDistance += delta
                            horizontalOffset = dragDistance
                        },
                        onDragEnd = {
                            val distance = dragDistance
                            dragDistance = 0f
                            if (distance > swipeThreshold || distance < -swipeThreshold) {
                                // A swipe is an action gesture, not a dismiss gesture:
                                // perform the action and return the row to its original position.
                                if (distance > 0f) latestOnQueue() else latestOnPlaylist()
                            }
                            scope.launch {
                                Animatable(horizontalOffset).animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)
                                ) { horizontalOffset = value }
                            }
                        },
                        onDragCancel = {
                            dragDistance = 0f
                            scope.launch {
                                Animatable(horizontalOffset).animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)
                                ) { horizontalOffset = value }
                            }
                        }
                    )
                }
                .clickable(onClick = onClick)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumArtwork(context, track.artworkUri, Modifier.size(42.dp), fallbackAudioUri = track.uri)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, color = if (isCurrent) Accent else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = Muted, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FavoriteHeart(
                isFavorite = isFavorite,
                onClick = onFavorite,
                modifier = Modifier.padding(horizontal = 1.dp),
                likedColor = Accent,
                unlikedColor = Muted,
                touchSize = 38.dp
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Accent.copy(alpha = 0.10f), CircleShape)
                    .border(1.dp, Accent.copy(alpha = 0.24f), CircleShape)
                    .clickable(onClick = onQueue)
                    .semantics { contentDescription = "Add to queue" },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(15.dp)) {
                    val stroke = 1.8.dp.toPx()
                    drawLine(
                        color = Accent,
                        start = Offset(size.width / 2f, 1.dp.toPx()),
                        end = Offset(size.width / 2f, size.height - 1.dp.toPx()),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Accent,
                        start = Offset(1.dp.toPx(), size.height / 2f),
                        end = Offset(size.width - 1.dp.toPx(), size.height / 2f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onPlaylist)
                    .semantics { contentDescription = "More track options" },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(18.dp)) {
                    val dotRadius = 2.1.dp.toPx()
                    val centerX = size.width / 2f
                    val spacing = 5.5.dp.toPx()
                    drawCircle(color = Muted, radius = dotRadius, center = Offset(centerX, size.height / 2f - spacing))
                    drawCircle(color = Muted, radius = dotRadius, center = Offset(centerX, size.height / 2f))
                    drawCircle(color = Muted, radius = dotRadius, center = Offset(centerX, size.height / 2f + spacing))
                }
            }
        }
        HorizontalDivider(color = Panel)
    }
}

@Composable

fun SmoothSeekBar(
    position: Long,
    duration: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false
) {
    var sliderPosition by remember { mutableFloatStateOf(position.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var pendingSeek by remember { mutableStateOf<Long?>(null) }
    val maxPosition = duration.coerceAtLeast(1L).toFloat()

    // The screen-level player state is intentionally sampled infrequently so it
    // cannot cause the entire library list to recompose. Animate this control locally.
    LaunchedEffect(position, isDragging, isPlaying, pendingSeek) {
        if (!isDragging) {
            val target = pendingSeek
            if (target != null) {
                if (abs(position - target) <= 1_500L) pendingSeek = null
            } else if (!isPlaying || abs(position - sliderPosition.toLong()) > 2_500L) {
                sliderPosition = position.coerceIn(0L, duration.coerceAtLeast(0L)).toFloat()
            }
        }
    }

    LaunchedEffect(pendingSeek) {
        val target = pendingSeek ?: return@LaunchedEffect
        delay(1_800L)
        if (pendingSeek == target) {
            sliderPosition = position.coerceIn(0L, duration.coerceAtLeast(0L)).toFloat()
            pendingSeek = null
        }
    }

    LaunchedEffect(isPlaying, isDragging, duration) {
        while (isPlaying && !isDragging) {
            delay(33L)
            sliderPosition = (sliderPosition + 33f).coerceAtMost(duration.coerceAtLeast(0L).toFloat())
        }
    }

    Slider(
        value = sliderPosition.coerceIn(0f, maxPosition),
        onValueChange = { value ->
            isDragging = true
            sliderPosition = value
        },
        onValueChangeFinished = {
            val target = sliderPosition.toLong().coerceIn(0L, duration.coerceAtLeast(0L))
            pendingSeek = target
            onSeek(target)
            isDragging = false
        },
        valueRange = 0f..maxPosition,
        modifier = modifier
    )
}

private val artworkBitmapCache = object : LruCache<String, Bitmap>(12 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
}

private fun decodeSampledArtwork(openStream: () -> java.io.InputStream?): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { openStream()?.use { BitmapFactory.decodeStream(it, null, bounds) } }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 256) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return runCatching {
        openStream()?.use { BitmapFactory.decodeStream(it, null, options) }
    }.getOrNull()
}

private fun decodeEmbeddedArtwork(context: Context, audioUri: Uri): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, audioUri)
        val bytes = retriever.embeddedPicture ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 256) sampleSize *= 2
        BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize }
        )
    } catch (_: Exception) {
        null
    } finally {
        retriever.release()
    }
}

@Composable
fun AlbumArtwork(
    context: Context,
    uri: Uri?,
    modifier: Modifier = Modifier,
    fallbackAudioUri: Uri? = null
) {
    var artwork by remember(uri, fallbackAudioUri) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    LaunchedEffect(uri, fallbackAudioUri) {
        val cacheKey = uri?.toString() ?: fallbackAudioUri?.toString()
        artwork = withContext(Dispatchers.IO) {
            val cached = cacheKey?.let(artworkBitmapCache::get)
            val bitmap = cached ?: run {
                val fromAlbumUri = uri?.let { artworkUri ->
                    decodeSampledArtwork {
                        context.contentResolver.openInputStream(artworkUri)
                    }
                }
                val decoded = fromAlbumUri ?: fallbackAudioUri?.let { audioUri ->
                    decodeEmbeddedArtwork(context, audioUri)
                }
                if (decoded != null && cacheKey != null) {
                    artworkBitmapCache.put(cacheKey, decoded)
                }
                decoded
            }
            bitmap?.asImageBitmap()
        }
    }
    Box(modifier.background(Panel, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        if (artwork != null) {
            Image(
                bitmap = artwork!!,
                contentDescription = "Album artwork",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Text("♫", color = Accent, style = MaterialTheme.typography.titleLarge)
        }
    }
}
