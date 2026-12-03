package com.arya.music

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

private val Ink = androidx.compose.ui.graphics.Color(0xFF090B0A)
private val Panel = androidx.compose.ui.graphics.Color(0xFF171B18)
private val Accent = androidx.compose.ui.graphics.Color(0xFFB7F36B)
private val Muted = androidx.compose.ui.graphics.Color(0xFF9AA39A)

data class Track(val id: Long, val title: String, val artist: String, val album: String, val duration: Long, val uri: Uri, val artworkUri: Uri?)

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
    val tracks = remember { mutableStateListOf<Track>() }
    val queue = remember { mutableStateListOf<Track>() }
    val queueKeys = remember { mutableStateListOf<Long>() }
    var nextQueueKey by remember { mutableLongStateOf(1L) }
    val favorites = remember { mutableStateListOf<Long>() }
    val playlists = remember { mutableStateListOf<Pair<String, MutableList<Long>>>() }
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
    var trackToAdd by remember { mutableStateOf<Track?>(null) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var selectedPlaylist by remember { mutableStateOf<String?>(null) }
    var selectedAlbum by remember { mutableStateOf<String?>(null) }
    var selectedArtist by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            tracks.clear()
            tracks.addAll(scanAudio(context))
            val prefs = context.getSharedPreferences("arya_music", Context.MODE_PRIVATE)
            favorites.clear()
            favorites.addAll((prefs.getString("favorites", "") ?: "").split(",").mapNotNull(String::toLongOrNull))
            playlists.clear()
            val saved = JSONArray(prefs.getString("playlists", "[]") ?: "[]")
            for (i in 0 until saved.length()) {
                val item = saved.getJSONObject(i)
                val ids = mutableListOf<Long>()
                val array = item.optJSONArray("ids") ?: JSONArray()
                for (j in 0 until array.length()) ids.add(array.optLong(j))
                playlists.add(item.optString("name") to ids)
            }

            // Restore the last saved queue. On a fresh install this list is empty.
            val savedQueueIds = (prefs.getString("queue_ids", "") ?: "")
                .split(",").mapNotNull(String::toLongOrNull)
            val trackById = tracks.associateBy { it.id }
            val restoredQueue = if (player.mediaItemCount > 0) {
                (0 until player.mediaItemCount).mapNotNull { index ->
                    val item = player.getMediaItemAt(index)
                    val mediaId = item.mediaId.toLongOrNull()
                    mediaId?.let(trackById::get)
                        ?: item.requestMetadata.mediaUri?.let { uri ->
                            tracks.firstOrNull { it.uri == uri }
                        }
                }
            } else {
                savedQueueIds.mapNotNull(trackById::get)
            }
            queue.clear()
            queue.addAll(restoredQueue)
            queueKeys.clear()
            restoredQueue.forEach { queueKeys.add(nextQueueKey++) }

            if (player.mediaItemCount == 0 && restoredQueue.isNotEmpty()) {
                val restoreIndex = prefs.getInt("queue_index", 0).coerceIn(0, restoredQueue.lastIndex)
                val restorePosition = prefs.getLong("queue_position", 0L).coerceAtLeast(0L)
                player.setMediaItems(restoredQueue.map { track ->
                    MediaItem.Builder()
                        .setMediaId(track.id.toString())
                        .setUri(track.uri)
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).setArtworkUri(track.artworkUri).build())
                        .build()
                }, restoreIndex, restorePosition)
                player.prepare()
            }
            currentTrack = restoredQueue.getOrNull(player.currentMediaItemIndex.coerceAtLeast(0))
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { shuffleEnabled = shuffleModeEnabled }
            override fun onRepeatModeChanged(newRepeatMode: Int) { repeatMode = newRepeatMode }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentTrack = queue.getOrNull(player.currentMediaItemIndex)
                context.getSharedPreferences("arya_music", Context.MODE_PRIVATE).edit()
                    .putInt("queue_index", player.currentMediaItemIndex.coerceAtLeast(0))
                    .putLong("queue_position", player.currentPosition.coerceAtLeast(0L))
                    .apply()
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
            delay(400)
        }
    }

    fun saveFavorites() {
        context.getSharedPreferences("arya_music", Context.MODE_PRIVATE).edit()
            .putString("favorites", favorites.joinToString(",")).apply()
    }

    fun savePlaylists() {
        val data = JSONArray()
        playlists.forEach { (name, ids) ->
            data.put(JSONObject().put("name", name).put("ids", JSONArray(ids)))
        }
        context.getSharedPreferences("arya_music", Context.MODE_PRIVATE).edit()
            .putString("playlists", data.toString()).apply()
    }

    fun saveQueue() {
        context.getSharedPreferences("arya_music", Context.MODE_PRIVATE).edit()
            .putString("queue_ids", queue.joinToString(",") { it.id.toString() })
            .putInt("queue_index", player.currentMediaItemIndex.coerceAtLeast(0))
            .putLong("queue_position", player.currentPosition.coerceAtLeast(0L))
            .apply()
    }

    fun playTrack(track: Track, source: List<Track> = listOf(track)) {
        val selected = source.ifEmpty { listOf(track) }
        queue.clear()
        queueKeys.clear()
        selected.forEach { item -> queue.add(item); queueKeys.add(nextQueueKey++) }
        val start = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        player.setMediaItems(queue.map { trackItem ->
            MediaItem.Builder()
                .setMediaId(trackItem.id.toString())
                .setUri(trackItem.uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(trackItem.title).setArtist(trackItem.artist).setAlbumTitle(trackItem.album).setArtworkUri(trackItem.artworkUri).build())
                .build()
        }, start, 0L)
        player.prepare()
        player.play()
        currentTrack = track
        saveQueue()
        showQueue = false
    }

    fun mediaItemFor(track: Track): MediaItem =
        MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).setArtworkUri(track.artworkUri).build())
            .build()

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
        if (currentIndex >= 0 && index <= currentIndex) return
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

    val visibleTracks = (if (tab == "Favorites") tracks.filter { it.id in favorites } else tracks)
        .filter { search.isBlank() || it.title.contains(search, true) || it.artist.contains(search, true) || it.album.contains(search, true) }
        .let { if (reverseSort) it.reversed() else it }
    val queueStartIndex = (player.currentMediaItemIndex + 1).coerceIn(0, queue.size)
    val upcomingQueue = queue.drop(queueStartIndex)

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
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ARYA MUSIC", color = Accent, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge)
                    Text(
                        when (tab) {
                            "Albums" -> "Your albums"
                            "Artists" -> "Your artists"
                            "Favorites" -> "Your liked songs"
                            "Playlists", "Playlist detail" -> "Your playlists"
                            else -> "Your music, offline"
                        },
                        color = Muted,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Text("♫", color = Accent, style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text("Search songs, artists, albums…", color = Muted) },
                shape = RoundedCornerShape(18.dp)
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (reverseSort) "Sort: Z–A" else "Sort: A–Z",
                    color = Muted,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.clickable { reverseSort = !reverseSort }.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (!hasPermission) {
                Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Arya Music needs access to audio files.", color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRequestPermission) { Text("Grant audio access") }
                }
            } else if (tab == "Playlists") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Your playlists", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("+ New", color = Accent, modifier = Modifier.clickable { createPlaylist = true }.padding(8.dp))
                }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(playlists) { _, playlist ->
                        Row(
                            Modifier.fillMaxWidth()
                                .padding(vertical = 5.dp)
                                .background(Panel, RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(48.dp).background(Ink, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) { Text("♫", color = Accent, style = MaterialTheme.typography.headlineSmall) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f).clickable {
                                selectedPlaylist = playlist.first
                                tab = "Playlist detail"
                            }) {
                                Text(playlist.first, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${playlist.second.size} songs", color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("✎", color = Accent, modifier = Modifier.clickable { renameTarget = playlist.first; renameText = playlist.first }.padding(8.dp))
                            Text("×", color = Muted, modifier = Modifier.clickable { deleteTarget = playlist.first }.padding(8.dp))
                        }
                    }
                }
            } else if (tab == "Playlist detail" && selectedPlaylist != null) {
                val playlistIndex = playlists.indexOfFirst { it.first == selectedPlaylist }
                val playlistTracks = playlists.getOrNull(playlistIndex)?.second?.mapNotNull { id -> tracks.find { it.id == id } } ?: emptyList()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("‹ Back", color = Accent, modifier = Modifier.clickable { selectedPlaylist = null; tab = "Playlists" }.padding(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(selectedPlaylist!!, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${playlistTracks.size} songs", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("Play", color = Accent, modifier = Modifier.clickable { playlistTracks.firstOrNull()?.let { playTrack(it, playlistTracks) } }.padding(8.dp))
                }
                Text("Hold and drag to reorder · swipe left to remove", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 6.dp))
                if (playlistTracks.isEmpty()) {
                    Text("This playlist is empty. Add songs from your library using the ⋮ action.", color = Muted, modifier = Modifier.padding(vertical = 18.dp))
                }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(playlistTracks, key = { _, track -> track.id }) { _, track ->
                        PlaylistTrackRow(
                            track = track,
                            isCurrent = currentTrack?.id == track.id,
                            onPlay = { playTrack(track, playlistTracks) },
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
                val albumTracks = tracks.filter { libraryGroupKey(it.album) == libraryGroupKey(selectedAlbum.orEmpty()) }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("‹ Back", color = Accent, modifier = Modifier.clickable { selectedAlbum = null; tab = "Albums" }.padding(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(selectedAlbum!!, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${albumTracks.size} tracks", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("Play", color = Accent, modifier = Modifier.clickable { albumTracks.firstOrNull()?.let { playTrack(it, albumTracks) } }.padding(8.dp))
                }
                AlbumArtwork(context, albumTracks.firstOrNull()?.artworkUri, Modifier.fillMaxWidth().height(170.dp))
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(albumTracks, key = { _, track -> track.id }) { _, track ->
                        TrackRow(track, currentTrack?.id == track.id, track.id in favorites,
                            onClick = { playTrack(track, albumTracks) },
                            onFavorite = { if (track.id in favorites) favorites.remove(track.id) else favorites.add(track.id); saveFavorites() },
                            onQueue = { enqueue(track) }, onPlaylist = { trackToAdd = track })
                    }
                }
            } else if (tab == "Artist detail" && selectedArtist != null) {
                val artistTracks = tracks.filter { libraryGroupKey(it.artist) == libraryGroupKey(selectedArtist.orEmpty()) }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("‹ Back", color = Accent, modifier = Modifier.clickable { selectedArtist = null; tab = "Artists" }.padding(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(selectedArtist!!, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${artistTracks.size} tracks", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("Play", color = Accent, modifier = Modifier.clickable { artistTracks.firstOrNull()?.let { playTrack(it, artistTracks) } }.padding(8.dp))
                }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(artistTracks, key = { _, track -> track.id }) { _, track ->
                        TrackRow(track, currentTrack?.id == track.id, track.id in favorites,
                            onClick = { playTrack(track, artistTracks) },
                            onFavorite = { if (track.id in favorites) favorites.remove(track.id) else favorites.add(track.id); saveFavorites() },
                            onQueue = { enqueue(track) }, onPlaylist = { trackToAdd = track })
                    }
                }
            } else if (tab == "Albums") {
                Text("Browse albums", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.dp))
                val albums = tracks
                    .groupBy { libraryGroupKey(it.album) }
                    .values
                    .map { groupedTracks -> (groupedTracks.first().album.trim().ifBlank { "Unknown album" }) to groupedTracks }
                    .sortedBy { it.first.lowercase(Locale.ROOT) }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(albums, key = { _, item -> libraryGroupKey(item.first) }) { _, item ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 5.dp)
                                .background(Panel, RoundedCornerShape(16.dp))
                                .clickable { selectedAlbum = item.first; tab = "Album detail" }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtwork(context, item.second.firstOrNull()?.artworkUri, Modifier.size(58.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.first, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${item.second.firstOrNull()?.artist ?: "Unknown artist"} · ${item.second.size} tracks", color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                            Text("▶", color = Accent, modifier = Modifier.clickable { item.second.firstOrNull()?.let { playTrack(it, item.second) } }.padding(10.dp))
                        }
                    }
                }
            } else if (tab == "Artists") {
                Text("Browse artists", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.dp))
                val artists = tracks
                    .groupBy { libraryGroupKey(it.artist) }
                    .values
                    .map { groupedTracks -> (groupedTracks.first().artist.trim().ifBlank { "Unknown artist" }) to groupedTracks }
                    .sortedBy { it.first.lowercase(Locale.ROOT) }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(artists, key = { _, item -> libraryGroupKey(item.first) }) { _, item ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 5.dp)
                                .background(Panel, RoundedCornerShape(16.dp))
                                .clickable { selectedArtist = item.first; tab = "Artist detail" }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(54.dp).background(Ink, RoundedCornerShape(27.dp)), contentAlignment = Alignment.Center) {
                                Text("♫", color = Accent, style = MaterialTheme.typography.titleLarge)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.first, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${item.second.size} tracks", color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("▶", color = Accent, modifier = Modifier.clickable { item.second.firstOrNull()?.let { playTrack(it, item.second) } }.padding(10.dp))
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (tab == "Favorites") "Liked songs" else "Your library", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${visibleTracks.size} tracks", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                if (visibleTracks.isEmpty()) {
                    Text(if (tracks.isEmpty()) "No audio files found on this device." else "No matching songs.", color = Muted, modifier = Modifier.padding(top = 28.dp))
                }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(visibleTracks, key = { _, track -> track.id }) { _, track ->
                        TrackRow(track, currentTrack?.id == track.id, track.id in favorites,
                            onClick = { playTrack(track, listOf(track)) },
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
                containerColor = Panel,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                modifier = Modifier.padding(top = 8.dp)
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
                            if (destination != "Artists") selectedArtist = null
                        },
                        icon = { Text(symbol, style = MaterialTheme.typography.titleLarge) },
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
                        var horizontalSwipe = 0f
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, dragAmount ->
                                horizontalSwipe += dragAmount
                                change.consume()
                            },
                            onDragEnd = {
                                if (kotlin.math.abs(horizontalSwipe) >= 48.dp.toPx()) {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                }
                                horizontalSwipe = 0f
                            },
                            onDragCancel = { horizontalSwipe = 0f }
                        )
                    }
            )
        }
    }

    if (showNowPlaying && currentTrack != null) {
        Dialog(
            onDismissRequest = { showNowPlaying = false; showQueue = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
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
                    queueKeys = queueKeys.drop(queueStartIndex),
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
                            val destination = (liveIndex + direction).coerceIn(queueStartIndex, queue.lastIndex)
                            moveQueueItem(liveIndex, destination)
                        }
                    },
                    onClearQueue = {
                        val currentIndex = player.currentMediaItemIndex
                        if (currentIndex >= 0) {
                            player.removeMediaItems(currentIndex + 1, player.mediaItemCount)
                            while (queue.size > currentIndex + 1) {
                                queue.removeAt(queue.lastIndex)
                                queueKeys.removeAt(queueKeys.lastIndex)
                            }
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

@Composable
private fun QueueTrackRow(
    itemKey: Long,
    track: Track,
    modifier: Modifier = Modifier,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit
) {
    val density = LocalDensity.current
    val dragThreshold = with(density) { 58.dp.toPx() }
    val horizontalRemoveThreshold = with(density) { 72.dp.toPx() }
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnRemove by rememberUpdatedState(onRemove)
    val scope = rememberCoroutineScope()
    var verticalOffset by remember(itemKey) { mutableFloatStateOf(0f) }
    var horizontalOffset by remember(itemKey) { mutableFloatStateOf(0f) }
    var isDragging by remember(itemKey) { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = verticalOffset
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
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("⠿", color = Muted, modifier = Modifier.padding(end = 10.dp))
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
private fun PlaylistTrackRow(
    track: Track,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit
) {
    val density = LocalDensity.current
    val dragThreshold = with(density) { 58.dp.toPx() }
    val removeThreshold = with(density) { 72.dp.toPx() }
    val scope = rememberCoroutineScope()
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnRemove by rememberUpdatedState(onRemove)
    var verticalOffset by remember(track.id) { mutableFloatStateOf(0f) }
    var horizontalOffset by remember(track.id) { mutableFloatStateOf(0f) }

    Row(
        Modifier.fillMaxWidth()
            .graphicsLayer { translationY = verticalOffset; translationX = horizontalOffset }
            .pointerInput(track.id) {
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
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onDragStart = { horizontalOffset = 0f },
                    onHorizontalDrag = { change, amount -> change.consume(); horizontalOffset += amount },
                    onDragEnd = {
                        if (horizontalOffset < -removeThreshold) {
                            scope.launch {
                                Animatable(horizontalOffset).animateTo(-size.width.toFloat(), spring()) { horizontalOffset = value }
                                latestOnRemove()
                            }
                        } else {
                            scope.launch { Animatable(horizontalOffset).animateTo(0f, spring()) { horizontalOffset = value } }
                        }
                    },
                    onDragCancel = { scope.launch { Animatable(horizontalOffset).animateTo(0f, spring()) { horizontalOffset = value } } }
                )
            }
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("⠿", color = Muted, modifier = Modifier.padding(end = 10.dp))
        Column(Modifier.weight(1f).clickable(onClick = onPlay)) {
            Text(track.title, color = if (isCurrent) Accent else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Muted, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("×", color = Muted, modifier = Modifier.clickable(onClick = onRemove).padding(10.dp))
    }
    HorizontalDivider(color = Panel)
}

@Composable
private fun TrackRow(
    track: Track, isCurrent: Boolean, isFavorite: Boolean,
    onClick: () -> Unit, onFavorite: () -> Unit, onQueue: () -> Unit, onPlaylist: () -> Unit
) {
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
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(46.dp).background(Panel, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Text("♫", color = if (isCurrent) Accent else Muted, style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, color = if (isCurrent) Accent else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = Muted, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(if (isFavorite) "♥" else "♡", color = if (isFavorite) Accent else Muted,
                modifier = Modifier.clickable { onFavorite() }.padding(8.dp))
            Text("＋", color = Accent, modifier = Modifier.clickable { onQueue() }.padding(7.dp))
            Text("⋮", color = Muted, modifier = Modifier.clickable { onPlaylist() }.padding(5.dp))
        }
        HorizontalDivider(color = Panel)
    }
}

@Composable
private fun MiniPlayer(
    context: Context, track: Track, playing: Boolean, position: Long, duration: Long,
    onQueue: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onSeek: (Long) -> Unit, onOpen: () -> Unit
) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).clickable { onOpen() }.padding(horizontal = 12.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AlbumArtwork(context, track.artworkUri, Modifier.size(44.dp).background(Ink, RoundedCornerShape(10.dp)))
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
private fun NowPlayingScreen(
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
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (verticalDrag > 0f) {
                    if (verticalDrag >= dismissThreshold) {
                        onBack()
                    } else {
                        Animatable(verticalDrag).animateTo(
                            0f,
                            spring(dampingRatio = 0.78f, stiffness = 420f)
                        ) { verticalDrag = value }
                    }
                }
                return Velocity.Zero
            }
        }
    }

    Column(
        Modifier.fillMaxSize()
            .background(Ink)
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
        AlbumArtwork(context, track.artworkUri, Modifier.fillMaxWidth().aspectRatio(1f))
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
                    QueueTrackRow(
                        itemKey = itemKey,
                        track = queuedTrack,
                        isCurrent = false,
                        onPlay = { if (itemKey >= 0L) onPlayQueued(itemKey) },
                        onRemove = { if (itemKey >= 0L) onRemoveQueued(itemKey) },
                        onMove = { direction -> if (itemKey >= 0L) onMoveQueued(itemKey, direction) }
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        } else {
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SmoothSeekBar(
    position: Long,
    duration: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var sliderPosition by remember { mutableFloatStateOf(position.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var pendingSeek by remember { mutableStateOf<Long?>(null) }
    val maxPosition = duration.coerceAtLeast(1L).toFloat()

    LaunchedEffect(position, isDragging, pendingSeek, maxPosition) {
        if (!isDragging) {
            val target = pendingSeek
            if (target == null || abs(position - target) <= 1_500L) {
                sliderPosition = position.coerceIn(0L, duration.coerceAtLeast(0L)).toFloat()
                pendingSeek = null
            } else {
                // Give the player time to apply the seek before correcting the thumb.
                delay(900)
                if (!isDragging) {
                    sliderPosition = position.coerceIn(0L, duration.coerceAtLeast(0L)).toFloat()
                    pendingSeek = null
                }
            }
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

@Composable
private fun AlbumArtwork(context: Context, uri: Uri?, modifier: Modifier = Modifier) {
    var artwork by remember(uri) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(uri) {
        artwork = if (uri == null) null else withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            }.getOrNull()
        }
    }
    Box(modifier.background(Panel, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
        if (artwork != null) Image(bitmap = artwork!!, contentDescription = "Album artwork", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text("♫", color = Accent, style = MaterialTheme.typography.displayLarge)
    }
}

private fun scanAudio(context: Context): List<Track> {
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID)
    val result = mutableListOf<Track>()
    try {
        context.contentResolver.query(collection, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { cursor: Cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                result.add(Track(id, cursor.getString(titleCol) ?: "Unknown title",
                    cursor.getString(artistCol)?.takeUnless { it == "<unknown>" } ?: "Unknown artist",
                    cursor.getString(albumCol) ?: "Unknown album", cursor.getLong(durationCol),
                    ContentUris.withAppendedId(collection, id), cursor.getLong(albumIdCol).takeIf { it > 0L }?.let { Uri.parse("content://media/external/audio/albumart/$it") }))
            }
        }
    } catch (_: Exception) { return emptyList() }
    return result
}

private fun libraryGroupKey(value: String): String =
    value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT).ifBlank { "unknown" }

private fun formatTime(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60)
}
