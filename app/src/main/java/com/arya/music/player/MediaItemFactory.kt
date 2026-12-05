package com.arya.music.player

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.arya.music.data.Track

fun mediaItemFor(track: Track): MediaItem =
    MediaItem.Builder()
        .setMediaId(track.id.toString())
        .setUri(track.uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .setArtworkUri(track.artworkUri)
                .build()
        )
        .build()
