# Arya Music — Architecture

The application is being organized as a small layered Android app. `MainActivity` remains the composition root: it obtains the Media3 controller, owns screen-level state, and connects UI events to data/player operations. Feature implementation is moved into focused packages so the coordinator can continue shrinking without changing the playback experience all at once.

## Source layout

```
com.arya.music/
├── MainActivity.kt                 # Activity, app theme setup, screen coordinator
├── MusicPlaybackService.kt         # MediaSessionService lifecycle
├── data/
│   ├── Track.kt                    # Local audio domain model
│   ├── MediaStoreAudioRepository.kt# Device audio scanning
│   ├── LibraryPreferences.kt       # Favorites, playlists, queue persistence
│   └── LibraryGrouping.kt          # Normalized album/artist grouping keys
├── player/
│   └── MediaItemFactory.kt         # Track -> Media3 MediaItem mapping
└── ui/
    ├── theme/
    │   └── AppColors.kt            # Shared app palette
    ├── components/
    │   ├── LibraryRows.kt          # Track/queue rows, seek bar, artwork
    │   └── TimeFormatter.kt        # Playback time formatting
    ├── library/
    │   └── LibraryCollectionScreens.kt # Album and artist collection lists
    ├── player/
    │   └── PlayerScreens.kt        # Mini-player and Now Playing/queue UI
    └── playlists/
        └── PlaylistTrackRow.kt     # Playlist track row and gestures
```

## Responsibilities and boundaries

- **data** contains the Track model, MediaStore access, grouping normalization, and SharedPreferences serialization. UI composables should not query MediaStore or encode preference JSON.
- **player** contains Media3 mapping and playback-facing code. The service owns the long-lived ExoPlayer/MediaSession instance; the activity connects through a MediaController.
- **ui/library** renders album and artist collections and reports user actions through callbacks. It does not own playback state.
- **ui/player** renders Now Playing and mini-player controls. Playback actions are callbacks supplied by the screen coordinator.
- **ui/playlists** contains playlist-specific row UI. Playlist state and dialog orchestration are still coordinated by MainActivity and can be extracted in a later pass.
- **ui/components** contains reusable rows, artwork, seek bar, and formatting.
- **ui/theme** contains shared visual tokens.

## Current refactor boundary

This is a structural refactor, not a rewrite of playback behavior. The current MainActivity still coordinates screen navigation, playlist dialogs, queue mutations, and MediaController events. Those are intentionally left in place for this pass to reduce the risk of breaking working playback. The next refactor can introduce a dedicated playback controller/ViewModel and extract playlist/detail screen coordinators behind the existing callbacks.

## Verification

The refactor has been committed to `feature/arya-music-foundation`. A Gradle build and physical-device regression test are still required before treating this architecture change as verified.
