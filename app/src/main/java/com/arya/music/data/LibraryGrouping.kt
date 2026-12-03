package com.arya.music.data

import java.util.Locale

fun libraryGroupKey(value: String): String =
    value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT).ifBlank { "unknown" }

/** Stable album identity; title-only grouping incorrectly merges albums by different artists. */
fun albumGroupKey(track: Track): String =
    if (track.albumId > 0L) "album:${track.albumId}"
    else "album:${libraryGroupKey(track.album)}|artist:${libraryGroupKey(track.artist)}"

/**
 * Split common collaboration credits into individual library artists.
 * The original Track.artist remains unchanged for song and Now Playing display.
 * Bare commas and ampersands are intentionally not split because they can be
 * part of a legitimate artist or band name.
 */
fun artistNames(track: Track): List<String> {
    val credit = track.artist.trim()
    if (credit.isBlank() || credit.equals("<unknown>", ignoreCase = true)) return listOf("Unknown artist")

    val separators = Regex(
        """(?i)\\s*(?:/|;|\\||\\bfeat(?:uring)?\\.?\\b|\\bft\\.?\\b|\\bwith\\b|\\bx\\b|\\bvs\\.?\\b)\\s*"""
    )
    return credit.split(separators)
        .map { it.trim().trim(',', '-', '–', '—') }
        .filter { it.isNotBlank() }
        .distinctBy(::libraryGroupKey)
        .ifEmpty { listOf(credit) }
}

fun artistNameKey(name: String): String = "artist:${libraryGroupKey(name)}"
