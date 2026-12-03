# Arya Music

Offline-first Android local music player built with Kotlin, Jetpack Compose and AndroidX Media3.

## Included in this foundation build
- Scan device audio through MediaStore with runtime permission handling.
- Play local audio using Media3 ExoPlayer.
- Search by track title, artist and album.
- Browse albums with artwork and browse artist collections.
- Manage playlists: create, rename, delete, open playlist details, remove individual tracks, and long-press/drag to reorder tracks.
- Open dedicated album and artist detail pages, play the full collection, and queue or favorite individual tracks.
- Manage the playback queue: long-press and drag tracks vertically to reorder, swipe left to remove, tap to play, and clear the queue.
- Swipe right on a library track to append it to the end of the queue.
- Previous, play/pause, next and seek controls.
- Upcoming queue display with drag-to-reorder and swipe-left removal.
- Favorites persisted locally.
- Create playlists and persist playlist membership locally. Add tracks to a selected playlist.
- Dark Compose UI.

## Current limitations
This is an active development build, not a finished Spotify replacement. Remaining work includes equalizer, sleep timer, backup/restore, accessibility polish, automated tests and performance verification.

The latest source changes have been committed to the development branch but have not yet been Gradle-built or verified on a physical Android device.