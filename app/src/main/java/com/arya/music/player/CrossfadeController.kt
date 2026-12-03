package com.arya.music.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * Mixes the current and next local track using a second ExoPlayer.
 *
 * The session player remains the primary player. At the end of the fade it is
 * advanced to the secondary player's exact position, keeping MediaSession and
 * MediaController commands attached to the same player instance.
 */
class CrossfadeController(
    context: Context,
    private val primary: ExoPlayer
) {
    private val preferences = context.applicationContext
        .getSharedPreferences("arya_music", Context.MODE_PRIVATE)
    private val secondary = ExoPlayer.Builder(context.applicationContext).build().apply {
        setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, false)
        volume = 0f
        repeatMode = Player.REPEAT_MODE_OFF
        shuffleModeEnabled = false
    }
    private val handler = Handler(Looper.getMainLooper())

    private var sourceIndex = Player.INDEX_UNSET
    private var targetIndex = Player.INDEX_UNSET
    private var fadeStartPosition = 0L
    private var fadeDurationMs = 0L
    private var isPreparing = false
    private var isFading = false
    private var released = false

    private val tick = object : Runnable {
        override fun run() {
            if (released) return
            update()
            handler.postDelayed(this, 40L)
        }
    }

    init {
        handler.post(tick)
    }

    private fun update() {
        val enabled = preferences.getBoolean("crossfade_enabled", false)
        val configuredDuration = preferences
            .getInt("crossfade_duration_seconds", 5)
            .coerceIn(1, 12) * 1_000L

        if (!enabled) {
            if (isPreparing || isFading) cancelFade()
            return
        }

        if (isFading) {
            updateFade()
            return
        }

        if (isPreparing) {
            if (primary.currentMediaItemIndex != sourceIndex ||
                primary.nextMediaItemIndex != targetIndex ||
                primary.currentPosition >= primary.duration.coerceAtLeast(0L)
            ) {
                cancelFade()
                return
            }
            if (secondary.playbackState == Player.STATE_READY) beginFade(configuredDuration)
            return
        }

        if (!primary.isPlaying || primary.playbackState != Player.STATE_READY) return
        val currentIndex = primary.currentMediaItemIndex
        val nextIndex = primary.nextMediaItemIndex
        val trackDuration = primary.duration
        if (currentIndex == Player.INDEX_UNSET || nextIndex == Player.INDEX_UNSET ||
            nextIndex == currentIndex || trackDuration <= 0L
        ) return

        val remaining = trackDuration - primary.currentPosition
        if (remaining <= configuredDuration && remaining > 250L) {
            prepareNext(currentIndex, nextIndex)
        }
    }

    private fun prepareNext(currentIndex: Int, nextIndex: Int) {
        if (nextIndex !in 0 until primary.mediaItemCount) return
        sourceIndex = currentIndex
        targetIndex = nextIndex
        isPreparing = true
        secondary.volume = 0f
        secondary.setMediaItem(primary.getMediaItemAt(nextIndex))
        secondary.prepare()
    }

    private fun beginFade(configuredDuration: Long) {
        if (!isPreparing || primary.currentMediaItemIndex != sourceIndex ||
            primary.nextMediaItemIndex != targetIndex
        ) {
            cancelFade()
            return
        }

        val remaining = (primary.duration - primary.currentPosition).coerceAtLeast(0L)
        fadeDurationMs = minOf(configuredDuration, remaining)
        if (fadeDurationMs <= 0L) {
            cancelFade()
            return
        }

        fadeStartPosition = primary.currentPosition
        isPreparing = false
        isFading = true
        secondary.volume = 0f
        secondary.play()
    }

    private fun updateFade() {
        if (primary.currentMediaItemIndex != sourceIndex ||
            primary.nextMediaItemIndex != targetIndex
        ) {
            cancelFade()
            return
        }

        if (!primary.isPlaying) {
            secondary.pause()
            return
        }
        if (!secondary.isPlaying) secondary.play()

        val elapsed = (primary.currentPosition - fadeStartPosition).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / fadeDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
        primary.volume = 1f - progress
        secondary.volume = progress

        if (progress >= 1f) finishFade()
    }

    private fun finishFade() {
        val nextPosition = secondary.currentPosition.coerceAtLeast(0L)
        val nextIndex = targetIndex

        // Mute the temporary player before handing its playback position back
        // to the session player, avoiding two copies of the same track playing.
        secondary.volume = 0f
        secondary.pause()
        isFading = false
        isPreparing = false
        primary.volume = 0f
        primary.seekTo(nextIndex, nextPosition)
        primary.play()
        primary.volume = 1f
        secondary.clearMediaItems()
        resetIndices()
    }

    private fun cancelFade() {
        isPreparing = false
        isFading = false
        secondary.volume = 0f
        secondary.pause()
        secondary.clearMediaItems()
        primary.volume = 1f
        resetIndices()
    }

    private fun resetIndices() {
        sourceIndex = Player.INDEX_UNSET
        targetIndex = Player.INDEX_UNSET
        fadeStartPosition = 0L
        fadeDurationMs = 0L
    }

    fun release() {
        if (released) return
        released = true
        handler.removeCallbacks(tick)
        secondary.release()
        primary.volume = 1f
    }
}
