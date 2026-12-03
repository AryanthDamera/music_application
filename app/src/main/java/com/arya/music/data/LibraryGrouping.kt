package com.arya.music.data

import java.util.Locale

fun libraryGroupKey(value: String): String =
    value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT).ifBlank { "unknown" }

/** Stable album identity; title-only grouping incorrectly merges albums by different artists. */
fun albumGroupKey(track: Track): String =
    if (track.albumId > 0L) "album:${track.albumId}"
    else "album:${libraryGroupKey(track.album)}|artist:${libraryGroupKey(track.artist)}"

/** Prefer MediaStore artist IDs, with a normalized name fallback for incomplete metadata. */
fun artistGroupKey(track: Track): String =
    if (track.artistId > 0L) "artist:${track.artistId}"
    else "artist:${libraryGroupKey(track.artist)}"
