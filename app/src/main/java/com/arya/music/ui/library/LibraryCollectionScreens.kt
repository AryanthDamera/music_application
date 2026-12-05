package com.arya.music.ui.library

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.arya.music.data.Track
import com.arya.music.data.albumGroupKey
import com.arya.music.data.artistNames
import com.arya.music.data.artistNameKey
import com.arya.music.ui.components.AlbumArtwork
import com.arya.music.ui.theme.Accent
import com.arya.music.ui.theme.Ink
import com.arya.music.ui.theme.Muted
import com.arya.music.ui.theme.Panel

@Composable
fun AlbumLibraryScreen(
    context: Context,
    tracks: List<Track>,
    modifier: Modifier = Modifier,
    onAlbumSelected: (Track) -> Unit,
    onPlayAlbum: (List<Track>) -> Unit
) {
    Text("Browse albums", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.dp))
    val albums = tracks
        .groupBy(::albumGroupKey)
        .values
        .map { groupedTracks -> (groupedTracks.first().album.trim().ifBlank { "Unknown album" }) to groupedTracks }
        .sortedBy { it.first.lowercase() }
    LazyColumn(modifier) {
        itemsIndexed(albums, key = { _, item -> albumGroupKey(item.second.first()) }) { _, item ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp)
                    .background(Panel, RoundedCornerShape(16.dp))
                    .clickable { onAlbumSelected(item.second.first()) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumArtwork(context, item.second.firstOrNull()?.artworkUri, Modifier.size(58.dp), fallbackAudioUri = item.second.firstOrNull()?.uri)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.first, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${item.second.firstOrNull()?.artist ?: "Unknown artist"} · ${item.second.size} tracks", color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                Text("▶", color = Accent, modifier = Modifier.clickable { onPlayAlbum(item.second) }.padding(10.dp))
            }
        }
    }
}

@Composable
fun ArtistLibraryScreen(
    tracks: List<Track>,
    modifier: Modifier = Modifier,
    onArtistSelected: (String, Track) -> Unit,
    onPlayArtist: (List<Track>) -> Unit
) {
    Text("Browse artists", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.dp))
    val artists = tracks
        .flatMap { track -> artistNames(track).map { artistNameKey(it) to (it to track) } }
        .groupBy({ it.first }, { it.second })
        .values
        .mapNotNull { entries ->
            val name = entries.firstOrNull()?.first ?: return@mapNotNull null
            val artistTracks = entries.map { it.second }.distinctBy { it.id }
            Triple(name, artistTracks, artistNameKey(name))
        }
        .sortedBy { it.first.lowercase() }

    LazyColumn(modifier) {
        itemsIndexed(artists, key = { _, item -> item.third }) { _, item ->
            val (artistName, artistTracks) = item
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp)
                    .background(Panel, RoundedCornerShape(16.dp))
                    .clickable { artistTracks.firstOrNull()?.let { onArtistSelected(artistName, it) } }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(54.dp).background(Ink, RoundedCornerShape(27.dp)), contentAlignment = Alignment.Center) {
                    Text("♫", color = Accent, style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(artistName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${artistTracks.size} tracks", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                Text("▶", color = Accent, modifier = Modifier.clickable { onPlayArtist(artistTracks) }.padding(10.dp))
            }
        }
    }
}
