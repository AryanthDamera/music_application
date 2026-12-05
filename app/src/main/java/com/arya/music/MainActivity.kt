package com.arya.music

import com.arya.music.data.LibraryPreferences
import com.arya.music.data.Track
import com.arya.music.data.scanAudio
import com.arya.music.data.albumGroupKey
import com.arya.music.data.artistNames
import com.arya.music.data.artistNameKey
import com.arya.music.ui.theme.Ink
import com.arya.music.ui.theme.Panel
import com.arya.music.ui.theme.Accent
import com.arya.music.ui.theme.Muted
import com.arya.music.ui.components.QueueTrackRow
import com.arya.music.ui.components.TrackRow
import com.arya.music.ui.components.SmoothSeekBar
import com.arya.music.ui.components.AlbumArtwork
import com.arya.music.ui.components.formatTime
import com.arya.music.ui.player.MiniPlayer
import com.arya.music.ui.player.NowPlayingScreen
import com.arya.music.ui.playlists.PlaylistTrackRow
import com.arya.music.ui.settings.SettingsScreen
import com.arya.music.ui.library.AlbumLibraryScreen
import com.arya.music.ui.library.ArtistLibraryScreen
import com.arya.music.player.mediaItemFor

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
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.unit.sp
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
import kotlin.math.hypot



@Composable
private fun PlayActionButton(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50.dp),
        color = Accent.copy(alpha = 0.14f),
        contentColor = Accent
    ) {
        Text(
            "▶",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
        )
    }
}

class MainActivity : ComponentActivity() {
    private var mediaController: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var hasAudioPermission = false

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasAudioPermission = granted
        showMusicUi(granted)
        if (granted) requestNotificationPermission()
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val permission = audioPermission()
        hasAudioPermission = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

        val sessionToken = SessionToken(this, ComponentName(this, MusicPlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, sessionToken).buildAsync().also { future ->
            future.addListener({
                mediaController = future.get()
                showMusicUi(hasAudioPermission)
            }, ContextCompat.getMainExecutor(this))
        }

        if (!hasAudioPermission) permissionLauncher.launch(permission)
        else requestNotificationPermission()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun showMusicUi(granted: Boolean) {
        val activePlayer = mediaController ?: return
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, onPrimary = Ink, background = Ink, surface = Panel)) {
                AryaMusicScreen(this, activePlayer, granted) { permissionLauncher.launch(audioPermission()) }
            }
        }
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        super.onDestroy()
    }
}

@Composable
private fun AryaMusicScreen(context: Context, player: Player, hasPermission: Boolean, onRequestPermission: () -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    val screenScope = rememberCoroutineScope()
    var snackbarJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val libraryPreferences = remember(context) { LibraryPreferences(context) }
    val tracks = remember { mutableStateListOf<Track>() }
    val queue = remember { mutableStateListOf<Track>() }
    val queueKeys = remember { mutableStateListOf<Long>() }
    var nextQueueKey by remember { mutableLongStateOf(1L) }
    val favorites = remember { mutableStateListOf<Long>() }
    val playlists = remember { mutableStateListOf<Pair<String, MutableList<Long>>>() }
    val customTrackOrders = remember { mutableStateMapOf<String, List<Long>>() }
    var currentTrack by remember { mutableStateOf<Track?>(null) }
    var playing by remember { mutableStateOf(player.isPlaying) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var search by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("Songs") }
    var showQueue by remember { mutableStateOf(false) }
    var createPlaylist by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var reverseSort by remember { mutableStateOf(false) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var shuffleEnabled by remember { mutableStateOf(player.shuffleModeEnabled) }
    var repeatMode by remember { mutableIntStateOf(player.repeatMode) }
    var crossfadeEnabled by remember { mutableStateOf(libraryPreferences.loadCrossfadeEnabled()) }
    var crossfadeDurationSeconds by remember { mutableIntStateOf(libraryPreferences.loadCrossfadeDurationSeconds()) }
    var trackToAdd by remember { mutableStateOf<Track?>(null) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    val selectedPlaylistNames = remember { mutableStateListOf<String>() }
    var showDeleteSelectedPlaylists by remember { mutableStateOf(false) }
    var selectedPlaylist by remember { mutableStateOf<String?>(null) }
    var isEditingPlaylist by remember { mutableStateOf(false) }
    val selectedPlaylistTrackIds = remember { mutableStateListOf<Long>() }
    var showDeleteSelectedPlaylistTracks by remember { mutableStateOf(false) }
    var isEditingCollection by remember { mutableStateOf(false) }
    var selectedAlbum by remember { mutableStateOf<Track?>(null) }
    var selectedArtistName by remember { mutableStateOf<String?>(null) }

    // Handle Android/system back navigation for nested library pages before
    // allowing the Activity to finish. The full-screen player has highest priority.
    BackHandler(
        enabled = showNowPlaying || tab in setOf("Settings", "Artist detail", "Album detail", "Playlist detail")
    ) {
        when {
            showNowPlaying -> {
                showNowPlaying = false
                showQueue = false
            }
            tab == "Settings" -> {
                // Android system Back from Settings should return to the main library,
                // not finish the Activity and close the app.
                tab = "Songs"
            }
            tab == "Artist detail" -> {
                selectedArtistName = null
                isEditingCollection = false
                tab = "Artists"
            }
            tab == "Album detail" -> {
                selectedAlbum = null
                isEditingCollection = false
                tab = "Albums"
            }
            tab == "Playlist detail" -> {
                selectedPlaylist = null
                isEditingPlaylist = false
                tab = "Playlists"
            }
        }
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            player.shuffleModeEnabled = libraryPreferences.loadShuffleEnabled()
            player.repeatMode = libraryPreferences.loadRepeatMode()
            tracks.clear()
            tracks.addAll(scanAudio(context))
            favorites.clear()
            favorites.addAll(libraryPreferences.loadFavorites())
            playlists.clear()
            playlists.addAll(libraryPreferences.loadPlaylists())
            customTrackOrders.clear()
            customTrackOrders.putAll(libraryPreferences.loadCustomTrackOrders())

            // Restore the last saved queue. On a fresh install this list is empty.
            val savedQueueIds = libraryPreferences.loadQueueIds()
            // Build lookup maps once so queue restoration does not scan the full
            // library for every media item when a saved queue contains many tracks.
            val trackById = tracks.associateBy { it.id }
            val trackByUri = tracks.associateBy { it.uri }
            val activeMediaId = player.currentMediaItem?.mediaId?.toLongOrNull()
            val wasPlayingBeforeRepair = player.isPlaying
            val restoredQueue = if (player.mediaItemCount > 0) {
                (0 until player.mediaItemCount).mapNotNull { index ->
                    val item = player.getMediaItemAt(index)
                    val mediaId = item.mediaId.toLongOrNull()
                    mediaId?.let(trackById::get)
                        ?: item.requestMetadata.mediaUri?.let(trackByUri::get)
                }
            } else {
                savedQueueIds.mapNotNull(trackById::get)
            }
            queue.clear()
            queue.addAll(restoredQueue)
            queueKeys.clear()
            restoredQueue.forEach { queueKeys.add(nextQueueKey++) }

            if (player.mediaItemCount == 0 && restoredQueue.isNotEmpty()) {
                val restoreIndex = libraryPreferences.loadQueueIndex().coerceIn(0, restoredQueue.lastIndex)
                val restorePosition = libraryPreferences.loadQueuePosition().coerceAtLeast(0L)
                player.setMediaItems(restoredQueue.map(::mediaItemFor), restoreIndex, restorePosition)
                player.prepare()
            } else if (player.mediaItemCount > 0 && restoredQueue.isNotEmpty() &&
                restoredQueue.size != player.mediaItemCount
            ) {
                // Drop files removed from the device without leaving the UI queue out of sync
                // with the Media3 timeline. Preserve the active track when it still exists.
                val repairedIndex = restoredQueue.indexOfFirst { it.id == activeMediaId }
                    .takeIf { it >= 0 } ?: 0
                val repairedPosition = if (restoredQueue.any { it.id == activeMediaId }) {
                    player.currentPosition.coerceAtLeast(0L)
                } else 0L
                player.setMediaItems(restoredQueue.map(::mediaItemFor), repairedIndex, repairedPosition)
                player.prepare()
                if (wasPlayingBeforeRepair) player.play()
            }
            currentTrack = if (player.currentMediaItemIndex >= 0) restoredQueue.getOrNull(player.currentMediaItemIndex) else null
            if (restoredQueue.isNotEmpty()) {
                libraryPreferences.saveQueue(queue.map { it.id }, player.currentMediaItemIndex, player.currentPosition)
            }
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
                if (!isPlaying && player.mediaItemCount > 0) {
                    libraryPreferences.saveQueuePosition(player.currentMediaItemIndex, player.currentPosition)
                }
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                shuffleEnabled = shuffleModeEnabled
                libraryPreferences.savePlaybackModes(shuffleModeEnabled, player.repeatMode)
            }
            override fun onRepeatModeChanged(newRepeatMode: Int) {
                repeatMode = newRepeatMode
                libraryPreferences.savePlaybackModes(player.shuffleModeEnabled, newRepeatMode)
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentTrack = queue.getOrNull(player.currentMediaItemIndex)
                libraryPreferences.saveQueue(queue.map { it.id }, player.currentMediaItemIndex, player.currentPosition)
            }
            override fun onPlaybackStateChanged(playbackState: Int) { duration = player.duration.coerceAtLeast(0L) }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            // Persist progress while playback advances. The pause listener above
            // saves the final position, so idle playback does not cause periodic disk writes.
            if (player.isPlaying && player.mediaItemCount > 0) {
                libraryPreferences.saveQueuePosition(player.currentMediaItemIndex, player.currentPosition)
            }
            delay(2_000)
        }
    }

    fun saveFavorites() {
        libraryPreferences.saveFavorites(favorites)
    }

    fun savePlaylists() {
        libraryPreferences.savePlaylists(playlists)
    }

    fun saveQueue() {
        libraryPreferences.saveQueue(queue.map { it.id }, player.currentMediaItemIndex, player.currentPosition)
    }

    fun playTrack(track: Track, source: List<Track> = listOf(track)) {
        val selected = source.ifEmpty { listOf(track) }
        queue.clear()
        queueKeys.clear()
        selected.forEach { item -> queue.add(item); queueKeys.add(nextQueueKey++) }
        val start = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        player.setMediaItems(queue.map(::mediaItemFor), start, 0L)
        player.prepare()
        player.play()
        currentTrack = track
        saveQueue()
        showQueue = false
    }

    // Selecting an individual library song starts it immediately but keeps the
    // existing queue. If it is already queued, jump to that entry; otherwise
    // insert it directly after the current song so the existing upcoming tracks
    // remain in their original order.
    fun playLibraryTrackKeepingQueue(track: Track) {
        if (player.mediaItemCount == 0 || queue.isEmpty()) {
            playTrack(track, listOf(track))
            return
        }

        val currentIndex = player.currentMediaItemIndex
        if (currentIndex !in queue.indices) {
            playTrack(track, listOf(track))
            return
        }

        val queuedIndex = queue.indexOfFirst { it.id == track.id }
        val targetIndex = if (queuedIndex >= 0) {
            queuedIndex
        } else {
            val insertAt = (currentIndex + 1).coerceAtMost(queue.size)
            queue.add(insertAt, track)
            queueKeys.add(insertAt, nextQueueKey++)
            player.addMediaItem(insertAt, mediaItemFor(track))
            insertAt
        }

        player.seekTo(targetIndex, 0L)
        player.play()
        currentTrack = track
        saveQueue()
        showQueue = false
    }

    // Library additions go to the end of the queue, like a conventional "Add to queue" action.
    fun enqueue(track: Track) {
        if (player.mediaItemCount == 0) {
            playTrack(track, listOf(track))
        } else {
            queue.add(track)
            queueKeys.add(nextQueueKey++)
            player.addMediaItem(player.mediaItemCount, mediaItemFor(track))
            saveQueue()
            snackbarJob?.cancel()
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarJob = screenScope.launch {
                snackbarHostState.showSnackbar(
                    message = "Added to queue",
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        if (from == to || from !in queue.indices || to !in queue.indices || from >= player.mediaItemCount || to >= player.mediaItemCount) return
        player.moveMediaItem(from, to)
        val moved = queue.removeAt(from)
        queue.add(to, moved)
        val movedKey = queueKeys.removeAt(from)
        queueKeys.add(to, movedKey)
        saveQueue()
    }

    fun removeQueueItem(index: Int) {
        // The queue screen only removes upcoming items. Resolve and validate the
        // live index immediately before touching ExoPlayer to avoid stale swipe callbacks.
        val currentIndex = player.currentMediaItemIndex
        if (index !in queue.indices || index !in 0 until player.mediaItemCount) return
        if (currentIndex >= 0 && index == currentIndex) return
        if (queue.size != player.mediaItemCount || queueKeys.size != queue.size) return

        runCatching {
            player.removeMediaItem(index)
            queue.removeAt(index)
            queueKeys.removeAt(index)
            if (queue.isEmpty()) {
                currentTrack = null
                playing = false
                position = 0L
                duration = 0L
            }
            saveQueue()
        }
    }

    // Library filtering is derived from library/search state only. Playback position
    // updates every two seconds, so keeping this calculation in derivedStateOf avoids
    // filtering and sorting the entire library on unrelated playback recompositions.
    val visibleTracks by remember {
        derivedStateOf {
            (if (tab == "Favorites") tracks.filter { it.id in favorites } else tracks.toList())
                .filter { search.isBlank() || it.title.contains(search, true) ||
                    it.artist.contains(search, true) || it.album.contains(search, true) }
                .let { if (reverseSort) it.reversed() else it }
        }
    }
    // Recalculate from Media3's live timeline whenever needed. Dragging can trigger
    // several reorder operations before Compose has recomposed the screen.
    fun calculateUpcomingIndices(): List<Int> = buildList {
        val timeline = player.currentTimeline
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex in queue.indices) {
            val visited = mutableSetOf(currentIndex)
            var nextIndex = timeline.getNextWindowIndex(currentIndex, player.repeatMode, player.shuffleModeEnabled)
            while (nextIndex != -1 && nextIndex in queue.indices && visited.add(nextIndex)) {
                add(nextIndex)
                nextIndex = timeline.getNextWindowIndex(nextIndex, player.repeatMode, player.shuffleModeEnabled)
            }
        }
    }
    val upcomingIndices = calculateUpcomingIndices()
    val upcomingQueue = upcomingIndices.mapNotNull { queue.getOrNull(it) }
    val upcomingQueueKeys = upcomingIndices.mapNotNull { queueKeys.getOrNull(it) }
    val scrimAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (showNowPlaying && currentTrack != null) 0.58f else 0f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 280),
        label = "playerBackgroundFade"
    )

    Surface(Modifier.fillMaxSize(), color = Ink) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 18.dp)
        ) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Naa Paata", color = Accent, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge)
                    Text(
                        when (tab) {
                            "Albums" -> "ALBUMS"
                            "Artists" -> "ARTISTS"
                            "Favorites" -> "YOUR LIKED MUSIC"
                            "Playlists", "Playlist detail" -> "YOUR PLAYLISTS"
                            "Settings" -> "PLAYBACK & PREFERENCES"
                            else -> "YOUR MUSIC, OFFLINE"
                        },
                        color = Muted,
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 1.1f.sp
                    )
                }
                Surface(
                    onClick = { tab = "Settings" },
                    shape = RoundedCornerShape(14.dp),
                    color = Panel
                ) {
                    Text("⚙", color = Accent, style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            if (tab != "Settings") {
                OutlinedTextField(
                    value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, placeholder = { Text("Search songs, artists, albums…", color = Muted) },
                    shape = RoundedCornerShape(18.dp)
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        when (tab) {
                            "Favorites" -> "LIKED SONGS"
                            "Albums" -> "YOUR ALBUMS"
                            "Artists" -> "YOUR ARTISTS"
                            "Playlists" -> "YOUR PLAYLISTS"
                            else -> "ALL TRACKS"
                        },
                        color = Muted,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2f.sp
                    )
                    Text(
                        if (reverseSort) "Z–A  ↕" else "A–Z  ↕",
                        color = Accent,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.clickable { reverseSort = !reverseSort }
                            .background(Panel, RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            if (tab == "Settings") {
                SettingsScreen(
                    crossfadeEnabled = crossfadeEnabled,
                    crossfadeDurationSeconds = crossfadeDurationSeconds,
                    onCrossfadeEnabledChange = { enabled ->
                        crossfadeEnabled = enabled
                        libraryPreferences.saveCrossfadeSettings(enabled, crossfadeDurationSeconds)
                    },
                    onCrossfadeDurationChange = { seconds ->
                        crossfadeDurationSeconds = seconds
                        libraryPreferences.saveCrossfadeSettings(crossfadeEnabled, seconds)
                    },
                    modifier = Modifier.weight(1f)
                )
            } else if (!hasPermission) {
                Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Arya Music needs access to audio files.", color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRequestPermission) { Text("Grant audio access") }
                }
            } else if (tab == "Playlists") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Your playlists", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (selectedPlaylistNames.isNotEmpty()) {
                        Text("🗑", color = Accent, style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.clickable { showDeleteSelectedPlaylists = true }.padding(horizontal = 12.dp))
                    }
                    Text("+ New", color = Accent, modifier = Modifier.clickable { createPlaylist = true }.padding(8.dp))
                }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(playlists) { _, playlist ->
                        Row(
                            Modifier.fillMaxWidth()
                                .padding(vertical = 5.dp)
                                .background(if (playlist.first in selectedPlaylistNames) Accent.copy(alpha = 0.12f) else Panel, RoundedCornerShape(16.dp))
                                .combinedClickable(
                                    onClick = {
                                        if (selectedPlaylistNames.isNotEmpty()) {
                                            if (playlist.first in selectedPlaylistNames) selectedPlaylistNames.remove(playlist.first)
                                            else selectedPlaylistNames.add(playlist.first)
                                        } else {
                                            selectedPlaylist = playlist.first
                                            tab = "Playlist detail"
                                        }
                                    },
                                    onLongClick = {
                                        if (playlist.first in selectedPlaylistNames) selectedPlaylistNames.remove(playlist.first)
                                        else selectedPlaylistNames.add(playlist.first)
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(48.dp).background(Ink, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) { Text("♫", color = Accent, style = MaterialTheme.typography.headlineSmall) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(playlist.first, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${playlist.second.size} songs", color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("✎", color = Accent, modifier = Modifier.clickable { renameTarget = playlist.first; renameText = playlist.first }.padding(8.dp))
                        }
                    }
                }
            } else if (tab == "Playlist detail" && selectedPlaylist != null) {
                val playlistIndex = playlists.indexOfFirst { it.first == selectedPlaylist }
                val playlistTracks = playlists.getOrNull(playlistIndex)?.second?.mapNotNull { id -> tracks.find { it.id == id } } ?: emptyList()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("‹ Back", color = Accent, modifier = Modifier.clickable { selectedPlaylist = null; isEditingPlaylist = false; selectedPlaylistTrackIds.clear(); tab = "Playlists" }.padding(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(selectedPlaylist!!, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${playlistTracks.size} songs", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    if (selectedPlaylistTrackIds.isNotEmpty()) {
                        Text("🗑", color = Accent, style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.clickable { showDeleteSelectedPlaylistTracks = true }.padding(horizontal = 10.dp))
                    } else {
                        PlayActionButton { playlistTracks.firstOrNull()?.let { playTrack(it, playlistTracks) } }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isEditingPlaylist) "Done" else "Edit",
                        color = Accent,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier
                            .background(Panel, RoundedCornerShape(50.dp))
                            .clickable { isEditingPlaylist = !isEditingPlaylist }
                            .padding(horizontal = 13.dp, vertical = 9.dp)
                    )
                }
                Text(
                    when {
                        selectedPlaylistTrackIds.isNotEmpty() -> "${selectedPlaylistTrackIds.size} selected · tap songs to select more"
                        isEditingPlaylist -> "Hold and drag songs to set your order"
                        else -> "Long press songs to select and delete"
                    },
                    color = Muted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                if (playlistTracks.isEmpty()) {
                    Text("This playlist is empty. Add songs from your library using the ⋮ action.", color = Muted, modifier = Modifier.padding(vertical = 18.dp))
                }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(playlistTracks, key = { _, track -> track.id }) { _, track ->
                        PlaylistTrackRow(
                            track = track,
                            isCurrent = currentTrack?.id == track.id,
                            isEditing = isEditingPlaylist,
                            isSelectionMode = selectedPlaylistTrackIds.isNotEmpty(),
                            isSelected = track.id in selectedPlaylistTrackIds,
                            onSelect = {
                                if (track.id in selectedPlaylistTrackIds) selectedPlaylistTrackIds.remove(track.id)
                                else selectedPlaylistTrackIds.add(track.id)
                            },
                            onPlay = { playLibraryTrackKeepingQueue(track) },
                            onQueue = { enqueue(track) },
                            onRemove = {
                                val pIndex = playlists.indexOfFirst { it.first == selectedPlaylist }
                                if (pIndex >= 0) {
                                    val updated = playlists[pIndex].second.toMutableList()
                                    updated.remove(track.id)
                                    playlists[pIndex] = playlists[pIndex].first to updated
                                    savePlaylists()
                                }
                            },
                            onMove = { direction ->
                                val pIndex = playlists.indexOfFirst { it.first == selectedPlaylist }
                                if (pIndex >= 0) {
                                    val updated = playlists[pIndex].second.toMutableList()
                                    val from = updated.indexOf(track.id)
                                    val to = (from + direction).coerceIn(0, updated.lastIndex)
                                    if (from >= 0 && from != to) {
                                        val moved = updated.removeAt(from)
                                        updated.add(to, moved)
                                        playlists[pIndex] = playlists[pIndex].first to updated
                                        savePlaylists()
                                    }
                                }
                            }
                        )
                    }
                }
            } else if (tab == "Album detail" && selectedAlbum != null) {
                val orderKey = "album:${albumGroupKey(selectedAlbum!!)}"
                val sourceTracks = tracks.filter { albumGroupKey(it) == albumGroupKey(selectedAlbum!!) }
                val savedOrder = customTrackOrders[orderKey].orEmpty()
                val albumTracks = sourceTracks.sortedBy { track -> savedOrder.indexOf(track.id).let { if (it < 0) Int.MAX_VALUE else it } }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("‹ Back", color = Accent, modifier = Modifier.clickable { selectedAlbum = null; isEditingCollection = false; tab = "Albums" }.padding(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(selectedAlbum!!.album, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${albumTracks.size} tracks", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    PlayActionButton { albumTracks.firstOrNull()?.let { playTrack(it, albumTracks) } }
                    Spacer(Modifier.width(8.dp))
                    Text(if (isEditingCollection) "Done" else "Edit", color = Accent,
                        modifier = Modifier.background(Panel, RoundedCornerShape(50.dp))
                            .clickable { isEditingCollection = !isEditingCollection }
                            .padding(horizontal = 13.dp, vertical = 9.dp))
                }
                Text(if (isEditingCollection) "Hold and drag tracks to set your order" else "Tap Edit to manually reorder tracks",
                    color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 6.dp))
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(albumTracks, key = { _, track -> track.id }) { _, track ->
                        if (isEditingCollection) {
                            PlaylistTrackRow(track, currentTrack?.id == track.id, true,
                                onPlay = { playLibraryTrackKeepingQueue(track) },
                                onRemove = {}, onMove = { direction ->
                                    val updated = albumTracks.toMutableList()
                                    val from = updated.indexOfFirst { it.id == track.id }
                                    val to = (from + direction).coerceIn(0, updated.lastIndex)
                                    if (from >= 0 && from != to) {
                                        val moved = updated.removeAt(from)
                                        updated.add(to, moved)
                                        customTrackOrders[orderKey] = updated.map { it.id }
                                        libraryPreferences.saveCustomTrackOrders(customTrackOrders.toMap())
                                    }
                                }, allowRemove = false)
                        } else {
                            TrackRow(track, currentTrack?.id == track.id, track.id in favorites,
                                onClick = { playLibraryTrackKeepingQueue(track) },
                                onFavorite = { if (track.id in favorites) favorites.remove(track.id) else favorites.add(track.id); saveFavorites() },
                                onQueue = { enqueue(track) }, onPlaylist = { trackToAdd = track })
                        }
                    }
                }
            } else if (tab == "Artist detail" && selectedArtistName != null) {
                val orderKey = "artist:${artistNameKey(selectedArtistName!!)}"
                val sourceTracks = tracks.filter { track -> artistNames(track).any { artistNameKey(it) == artistNameKey(selectedArtistName!!) } }
                val savedOrder = customTrackOrders[orderKey].orEmpty()
                val artistTracks = sourceTracks.sortedBy { track -> savedOrder.indexOf(track.id).let { if (it < 0) Int.MAX_VALUE else it } }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("‹ Back", color = Accent, modifier = Modifier.clickable { selectedArtistName = null; isEditingCollection = false; tab = "Artists" }.padding(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(selectedArtistName!!, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${artistTracks.size} tracks", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    PlayActionButton { artistTracks.firstOrNull()?.let { playTrack(it, artistTracks) } }
                    Spacer(Modifier.width(8.dp))
                    Text(if (isEditingCollection) "Done" else "Edit", color = Accent,
                        modifier = Modifier.background(Panel, RoundedCornerShape(50.dp))
                            .clickable { isEditingCollection = !isEditingCollection }
                            .padding(horizontal = 13.dp, vertical = 9.dp))
                }
                Text(if (isEditingCollection) "Hold and drag tracks to set your order" else "Tap Edit to manually reorder tracks",
                    color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 6.dp))
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(artistTracks, key = { _, track -> track.id }) { _, track ->
                        if (isEditingCollection) {
                            PlaylistTrackRow(track, currentTrack?.id == track.id, true,
                                onPlay = { playLibraryTrackKeepingQueue(track) },
                                onRemove = {}, onMove = { direction ->
                                    val updated = artistTracks.toMutableList()
                                    val from = updated.indexOfFirst { it.id == track.id }
                                    val to = (from + direction).coerceIn(0, updated.lastIndex)
                                    if (from >= 0 && from != to) {
                                        val moved = updated.removeAt(from)
                                        updated.add(to, moved)
                                        customTrackOrders[orderKey] = updated.map { it.id }
                                        libraryPreferences.saveCustomTrackOrders(customTrackOrders.toMap())
                                    }
                                }, allowRemove = false)
                        } else {
                            TrackRow(track, currentTrack?.id == track.id, track.id in favorites,
                                onClick = { playLibraryTrackKeepingQueue(track) },
                                onFavorite = { if (track.id in favorites) favorites.remove(track.id) else favorites.add(track.id); saveFavorites() },
                                onQueue = { enqueue(track) }, onPlaylist = { trackToAdd = track })
                        }
                    }
                }
            } else if (tab == "Albums") {
                AlbumLibraryScreen(
                    context = context,
                    tracks = tracks,
                    modifier = Modifier.weight(1f),
                    onAlbumSelected = { selectedAlbum = it; tab = "Album detail" },
                    onPlayAlbum = { albumTracks -> albumTracks.firstOrNull()?.let { playTrack(it, albumTracks) } }
                )
            } else if (tab == "Artists") {
                ArtistLibraryScreen(
                    tracks = tracks,
                    modifier = Modifier.weight(1f),
                    onArtistSelected = { artistName, _ -> selectedArtistName = artistName; tab = "Artist detail" },
                    onPlayArtist = { artistTracks -> artistTracks.firstOrNull()?.let { playTrack(it, artistTracks) } }
                )
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (tab == "Favorites") "Liked songs" else "Your library",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    Text("${visibleTracks.size} tracks", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                if (visibleTracks.isEmpty()) {
                    Text(if (tracks.isEmpty()) "No audio files found on this device." else "No matching songs.", color = Muted, modifier = Modifier.padding(top = 28.dp))
                }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(visibleTracks, key = { _, track -> track.id }) { _, track ->
                        TrackRow(track, currentTrack?.id == track.id, track.id in favorites,
                            onClick = { playLibraryTrackKeepingQueue(track) },
                            onFavorite = {
                                if (track.id in favorites) favorites.remove(track.id) else favorites.add(track.id)
                                saveFavorites()
                            },
                            onQueue = { enqueue(track) },
                            onPlaylist = { trackToAdd = track })
                    }
                }
            }

            currentTrack?.let { track ->
                MiniPlayer(context, track, playing, position, duration,
                    onQueue = { showNowPlaying = true; showQueue = true },
                    onToggle = { if (player.isPlaying) player.pause() else player.play() },
                    onNext = { player.seekToNextMediaItem() },
                    onPrevious = { player.seekToPreviousMediaItem() },
                    onSeek = { player.seekTo(it) }, onOpen = { showNowPlaying = true })
            }
            NavigationBar(
                containerColor = Ink,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                modifier = Modifier.padding(top = 3.dp)
            ) {
                val destinations = listOf(
                    Triple("Songs", "⌂", "Home"),
                    Triple("Albums", "▦", "Albums"),
                    Triple("Artists", "♬", "Artists"),
                    Triple("Favorites", "♥", "Liked"),
                    Triple("Playlists", "☷", "Playlists")
                )
                destinations.forEach { (destination, symbol, label) ->
                    val selected = tab == destination ||
                        (destination == "Playlists" && tab == "Playlist detail") ||
                        (destination == "Albums" && tab == "Album detail") ||
                        (destination == "Artists" && tab == "Artist detail")
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            tab = destination
                            if (destination != "Playlists") selectedPlaylist = null
                            if (destination != "Albums") selectedAlbum = null
                            if (destination != "Artists") selectedArtistName = null
                        },
                        icon = {
                            Text(
                                text = symbol + if (destination == "Favorites") "\uFE0E" else "",
                                color = if (destination == "Favorites") Accent else if (selected) Accent else Muted,
                                style = MaterialTheme.typography.titleLarge
                            )
                        },
                        label = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Accent,
                            selectedTextColor = Accent,
                            indicatorColor = Ink,
                            unselectedIconColor = Muted,
                            unselectedTextColor = Muted
                        )
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 88.dp)
                    .pointerInput(snackbarHostState.currentSnackbarData) {
                        var totalX = 0f
                        var totalY = 0f
                        detectDragGestures(
                            onDragStart = { totalX = 0f; totalY = 0f },
                            onDrag = { change, dragAmount ->
                                totalX += dragAmount.x
                                totalY += dragAmount.y
                                change.consume()
                            },
                            onDragEnd = {
                                if (hypot(totalX.toDouble(), totalY.toDouble()) >= 48.dp.toPx().toDouble()) {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                }
                                totalX = 0f
                                totalY = 0f
                            },
                            onDragCancel = { totalX = 0f; totalY = 0f }
                        )
                    }
            )

            if (scrimAlpha > 0.01f) {
                Box(
                    Modifier.fillMaxSize()
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = scrimAlpha))
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showNowPlaying && currentTrack != null,
                enter = androidx.compose.animation.fadeIn(
                    animationSpec = androidx.compose.animation.core.tween(260)
                ) + androidx.compose.animation.slideInVertically(
                    initialOffsetY = { fullHeight -> fullHeight },
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = 320,
                        easing = androidx.compose.animation.core.FastOutSlowInEasing
                    )
                ) + androidx.compose.animation.scaleIn(
                    initialScale = 0.88f,
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f),
                    animationSpec = androidx.compose.animation.core.tween(320)
                ),
                // The swipe gesture already moves the player down. A second
                // slide/scale exit here made the page appear to close twice.
                // Fade only; the gesture owns the downward movement.
                exit = androidx.compose.animation.fadeOut(
                    animationSpec = androidx.compose.animation.core.tween(180)
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Surface(Modifier.fillMaxSize(), color = Ink) {
                    NowPlayingScreen(
                        context = context,
                        track = currentTrack!!,
                        playing = playing,
                        position = position,
                        duration = duration,
                        shuffleEnabled = shuffleEnabled,
                        repeatMode = repeatMode,
                        queueTracks = upcomingQueue,
                        queueKeys = upcomingQueueKeys,
                        queueVisible = showQueue,
                        onBack = { showNowPlaying = false; showQueue = false },
                        onToggle = { if (player.isPlaying) player.pause() else player.play() },
                        onNext = { player.seekToNextMediaItem() },
                        onPrevious = { player.seekToPreviousMediaItem() },
                        onSeek = { player.seekTo(it) },
                        onShuffle = { player.shuffleModeEnabled = !player.shuffleModeEnabled },
                        onRepeat = { player.repeatMode = when (player.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF } },
                        isFavorite = currentTrack!!.id in favorites,
                        onFavorite = { if (currentTrack!!.id in favorites) favorites.remove(currentTrack!!.id) else favorites.add(currentTrack!!.id); saveFavorites() },
                        onQueue = { showQueue = !showQueue },
                        onPlayQueued = { itemKey ->
                            val liveIndex = queueKeys.indexOf(itemKey)
                            if (liveIndex >= 0 && liveIndex < player.mediaItemCount) {
                                player.seekToDefaultPosition(liveIndex)
                                player.play()
                            }
                        },
                        onRemoveQueued = { itemKey ->
                            val liveIndex = queueKeys.indexOf(itemKey)
                            if (liveIndex >= 0 && liveIndex != player.currentMediaItemIndex) removeQueueItem(liveIndex)
                        },
                        onMoveQueued = { itemKey, direction ->
                            val liveIndex = queueKeys.indexOf(itemKey)
                            if (liveIndex >= 0) {
                                // Do not use the composition's possibly stale order here: after
                                // each move, ask the player for its current next-item traversal.
                                val liveUpcoming = calculateUpcomingIndices()
                                val visiblePosition = liveUpcoming.indexOf(liveIndex)
                                val destination = liveUpcoming.getOrNull(visiblePosition + direction)
                                if (destination != null) moveQueueItem(liveIndex, destination)
                            }
                        },
                        sourceTitle = selectedPlaylist ?: "Your library",
                        onClearQueue = {
                            val currentIndex = player.currentMediaItemIndex
                            if (currentIndex in queue.indices) {
                                val activeTrack = queue[currentIndex]
                                val activeKey = queueKeys.getOrNull(currentIndex) ?: nextQueueKey++
                                // Remove items before the active one first (shifting it to index 0),
                                // then remove everything after it. This works with shuffled order too.
                                if (currentIndex > 0) player.removeMediaItems(0, currentIndex)
                                if (player.mediaItemCount > 1) player.removeMediaItems(1, player.mediaItemCount)
                                queue.clear()
                                queue.add(activeTrack)
                                queueKeys.clear()
                                queueKeys.add(activeKey)
                                currentTrack = activeTrack
                            } else {
                                player.clearMediaItems()
                                queue.clear()
                                queueKeys.clear()
                                currentTrack = null
                            }
                            saveQueue()
                        }
                    )
                }
            }
        }
    }

    if (trackToAdd != null) {
        AlertDialog(
            onDismissRequest = { trackToAdd = null },
            title = { Text("Add to playlist") },
            text = {
                if (playlists.isEmpty()) Text("Create a playlist first.")
                else Column {
                    playlists.forEach { playlist ->
                        Text(playlist.first, color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth().clickable {
                                val chosen = trackToAdd!!
                                if (chosen.id !in playlist.second) {
                                    val pIndex = playlists.indexOfFirst { it.first == playlist.first }
                                    if (pIndex >= 0) playlists[pIndex] = playlist.first to (playlist.second + chosen.id).toMutableList()
                                }
                                savePlaylists()
                                trackToAdd = null
                            }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { trackToAdd = null; if (playlists.isEmpty()) createPlaylist = true }) { Text(if (playlists.isEmpty()) "Create playlist" else "Cancel") } }
        )
    }

    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename playlist") },
            text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val index = playlists.indexOfFirst { it.first == renameTarget }
                    val name = renameText.trim()
                    if (index >= 0 && name.isNotEmpty() && playlists.none { it.first.equals(name, true) && it.first != renameTarget }) {
                        playlists[index] = name to playlists[index].second
                        if (selectedPlaylist == renameTarget) selectedPlaylist = name
                        savePlaylists()
                    }
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    if (showDeleteSelectedPlaylistTracks) {
        AlertDialog(
            onDismissRequest = { showDeleteSelectedPlaylistTracks = false },
            title = { Text("Remove selected songs?") },
            text = { Text("Remove ${selectedPlaylistTrackIds.size} selected song(s) from this playlist? Your music files will not be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    val pIndex = playlists.indexOfFirst { it.first == selectedPlaylist }
                    if (pIndex >= 0) {
                        val updated = playlists[pIndex].second.filterNot { it in selectedPlaylistTrackIds }.toMutableList()
                        playlists[pIndex] = playlists[pIndex].first to updated
                        savePlaylists()
                    }
                    selectedPlaylistTrackIds.clear()
                    showDeleteSelectedPlaylistTracks = false
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { showDeleteSelectedPlaylistTracks = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteSelectedPlaylists) {
        AlertDialog(
            onDismissRequest = { showDeleteSelectedPlaylists = false },
            title = { Text("Delete selected playlists?") },
            text = { Text("Delete ${selectedPlaylistNames.size} selected playlist(s)? The music files will remain on your device.") },
            confirmButton = {
                TextButton(onClick = {
                    playlists.removeAll { it.first in selectedPlaylistNames }
                    if (selectedPlaylist != null && selectedPlaylist in selectedPlaylistNames) {
                        selectedPlaylist = null
                        tab = "Playlists"
                    }
                    selectedPlaylistNames.clear()
                    savePlaylists()
                    showDeleteSelectedPlaylists = false
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteSelectedPlaylists = false }) { Text("Cancel") } }
        )
    }

    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete playlist?") },
            text = { Text("This deletes the playlist only. Your music files remain untouched.") },
            confirmButton = {
                TextButton(onClick = { playlists.removeAll { it.first == deleteTarget }; if (selectedPlaylist == deleteTarget) { selectedPlaylist = null; tab = "Playlists" }; savePlaylists(); deleteTarget = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }

    if (createPlaylist) {
        AlertDialog(
            onDismissRequest = { createPlaylist = false },
            title = { Text("Create playlist") },
            text = { OutlinedTextField(value = playlistName, onValueChange = { playlistName = it }, label = { Text("Playlist name") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val name = playlistName.trim()
                    if (name.isNotEmpty() && playlists.none { it.first.equals(name, true) }) {
                        playlists.add(name to mutableListOf())
                        savePlaylists()
                    }
                    playlistName = ""
                    createPlaylist = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { createPlaylist = false }) { Text("Cancel") } }
        )
    }
}
