package com.arya.music.data

import android.net.Uri

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val duration: Long,
    val uri: Uri,
    val artworkUri: Uri?,
    val albumId: Long = -1L,
    val artistId: Long = -1L
)
