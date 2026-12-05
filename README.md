# Arya Music

Offline-first Android local music player built with Kotlin, Jetpack Compose and AndroidX Media3.

## Included in this foundation build
- Scan device audio through MediaStore with runtime permission handling.
- Play local audio using Media3 ExoPlayer.
- Search by track title, artist and album.
- Browse albums with artwork and browse artist collections.
- Manage playlists: create, rename, delete, open playlist details, remove individual tracks, and long-press/drag to reorder tracks.
- Open dedicated album and artist detail pages, play the full collection, and queue or favorite individual tracks.
- Manage the playback queue: shows upcoming tracks only, long-press and drag with live movement and animated reordering, swipe left with animated dismissal, tap to play, and clear upcoming tracks.
- Toggle shuffle directly from the queue panel; shuffle state is shared with the Now Playing screen.
- Persist the queue locally and restore its tracks after reopening the app; a fresh install starts empty, and playing a single library track does not fill the queue with the entire library.
- Swipe right on a library track to append it to the end of the queue.
- Previous, play/pause, next and seek controls.
- Upcoming queue display with drag-to-reorder and swipe-left removal.
- Favorites persisted locally.
- Create playlists and persist playlist membership locally. Add tracks to a selected playlist.
- Dark Compose UI.

## UI/UX updates\n- Spotify-inspired bottom navigation for Home, Albums, Artists, Liked songs and Playlists.
- Refined home header and spacing with safe drawing insets.
- Mini-player displays the current track's album artwork and remains directly above bottom navigation.
\n## Project structure

See [ARCHITECTURE.md](ARCHITECTURE.md) for the package responsibilities and current refactor boundaries. The code is separated into `data`, `player`, and `ui` packages, with dedicated subpackages for library, player screens, playlists, reusable components, and theme.

## Current limitations
This is an active development build, not a finished Spotify replacement. Remaining work includes equalizer, sleep timer, backup/restore, accessibility polish, automated tests and performance verification.

The latest source changes have been committed to the development branch but have not yet been Gradle-built or verified on a physical Android device.