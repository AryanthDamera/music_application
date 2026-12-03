# Arya Music

Offline-first Android local music player built with Kotlin, Jetpack Compose and AndroidX Media3.

## Included in this foundation build
- Scan device audio through MediaStore with runtime permission handling.
- Play local audio using Media3 ExoPlayer.
- Search by track title, artist and album.
- Browse albums with artwork and browse artist collections.
- Manage playlists: create, rename, delete, and choose which playlist receives a track.
- Manage the playback queue: play a queued track, reorder tracks, remove tracks, and clear the queue.
- Previous, play/pause, next and seek controls.
- Upcoming queue display, remove queued tracks, and swipe right on a track to enqueue it.
- Favorites persisted locally.
- Create playlists and persist playlist membership locally. Add tracks to a selected playlist.
- Dark Compose UI.

## Current limitations
This is a first development foundation, not a finished Spotify replacement. Background playback service, MediaSession, notification/lock-screen controls, full Now Playing screen, album artwork, robust playlist management, audio focus, shuffle/repeat, gapless playback, equalizer, sleep timer, backup/restore and automated tests remain to be implemented.

The source has not yet been built or tested on a physical Android device. Build and device verification are required before treating these features as complete.
