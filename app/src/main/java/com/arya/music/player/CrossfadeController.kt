package com.arya.music.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI

/**
 * Mixes the current and next local track using a second ExoPlayer.
 *
 * The temporary player starts the next item while the session player is still
 * playing the current item. The handoff is deliberately completed slightly
 * before the current item ends so the session player's automatic transition
 * cannot race the crossfade controller and restart the next item at position 0.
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
    private val handoffSafetyMs = 250L
    private val handoffBlendDurationMs = 220L

    private var sourceIndex = C.INDEX_UNSET
    private var targetIndex = C.INDEX_UNSET
    private var targetMediaId: String? = null
    private var fadeStartPosition = 0L
    private var fadeDurationMs = 0L
    private var isPreparing = false
    private var isFading = false
    private var isHandoff = false
    private var handoffBlendStarted = false
    private var handoffBlendStartMs = 0L
    private var released = false

    private val handoffListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isHandoff && playbackState == Player.STATE_READY) {
                startHandoffBlend()
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (released) return
            update()
            // Keep fades smooth, but avoid waking the main thread 50 times per
            // second while crossfade is idle or only preparing the next track.
            val nextDelayMs = when {
                isFading || isHandoff -> 20L
                isPreparing -> 100L
                else -> 500L
            }
            handler.postDelayed(this, nextDelayMs)
        }
    }

    init {
        primary.addListener(handoffListener)
        handler.post(tick)
    }

    private fun update() {
        if (isHandoff) {
            updateHandoffBlend()
            return
        }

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
            if (!isTargetStillNext() || primary.playbackState != Player.STATE_READY) {
                cancelFade()
                return
            }

            val remaining = primary.duration - primary.currentPosition
            if (remaining <= handoffSafetyMs) {
                // Too late to guarantee a clean overlap. Let the normal player
                // transition happen rather than risk restarting the next item.
                cancelFade()
                return
            }

            if (secondary.playbackState == Player.STATE_READY &&
                remaining <= configuredDuration
            ) {
                beginFade(configuredDuration)
            }
            return
        }

        if (!primary.isPlaying || primary.playbackState != Player.STATE_READY) return

        val currentIndex = primary.currentMediaItemIndex
        val nextIndex = primary.nextMediaItemIndex
        val trackDuration = primary.duration

        if (currentIndex == C.INDEX_UNSET || nextIndex == C.INDEX_UNSET ||
            nextIndex == currentIndex || trackDuration <= 0L
        ) return

        val remaining = trackDuration - primary.currentPosition
        // Prepare early so local-file decoding is ready before the fade window.
        if (remaining <= configuredDuration + 3_000L && remaining > handoffSafetyMs) {
            prepareNext(currentIndex, nextIndex)
        }
    }

    private fun prepareNext(currentIndex: Int, nextIndex: Int) {
        if (nextIndex !in 0 until primary.mediaItemCount) return

        sourceIndex = currentIndex
        targetIndex = nextIndex
        targetMediaId = primary.getMediaItemAt(nextIndex).mediaId
        isPreparing = true
        secondary.volume = 0f
        secondary.setMediaItem(primary.getMediaItemAt(nextIndex))
        secondary.prepare()
    }

    private fun beginFade(configuredDuration: Long) {
        if (!isPreparing || !isTargetStillNext()) {
            cancelFade()
            return
        }

        val remaining = (primary.duration - primary.currentPosition).coerceAtLeast(0L)
        // Finish the overlap before the primary reaches its natural end. This
        // safety margin prevents ExoPlayer's automatic transition from racing
        // the explicit seek/handoff below.
        fadeDurationMs = minOf(configuredDuration, remaining - handoffSafetyMs)
        if (fadeDurationMs <= 0L || secondary.playbackState != Player.STATE_READY) {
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
        if (!isTargetStillNext()) {
            cancelFade()
            return
        }

        // Keep both players in step through buffering and user pause/resume.
        if (!primary.isPlaying) {
            if (secondary.isPlaying) secondary.pause()
            return
        }
        if (!secondary.isPlaying) secondary.play()

        val elapsed = (primary.currentPosition - fadeStartPosition).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / fadeDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)

        // Equal-power curves avoid a perceived loudness dip in the middle.
        primary.volume = cos(progress * PI / 2.0).toFloat()
        secondary.volume = sin(progress * PI / 2.0).toFloat()

        if (progress >= 1f) finishFade()
    }

    private fun finishFade() {
        if (!isFading || !isTargetStillNext()) {
            cancelFade()
            return
        }

        val nextIndex = targetIndex
        val nextPosition = secondary.currentPosition.coerceAtLeast(0L)

        // Keep the already-playing secondary stream audible while the session
        // player seeks and becomes ready. Stopping it here creates the brief
        // silence ("blink") heard at the track boundary.
        primary.pause()
        primary.volume = 0f
        isFading = false
        isPreparing = false
        isHandoff = true
        handoffBlendStarted = false
        handoffBlendStartMs = 0L

        primary.seekTo(nextIndex, nextPosition)
        if (primary.playbackState == Player.STATE_READY) {
            startHandoffBlend()
        }
    }

    private fun startHandoffBlend() {
        if (!isHandoff || handoffBlendStarted ||
            primary.playbackState != Player.STATE_READY
        ) return

        handoffBlendStarted = true
        handoffBlendStartMs = SystemClock.elapsedRealtime()
        primary.volume = 0f
        primary.play()
    }

    private fun updateHandoffBlend() {
        if (!handoffBlendStarted) return

        if (primary.playbackState != Player.STATE_READY) {
            if (primary.isPlaying) primary.pause()
            return
        }
        if (!primary.isPlaying) primary.play()

        val elapsed = (SystemClock.elapsedRealtime() - handoffBlendStartMs).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / handoffBlendDurationMs).coerceIn(0f, 1f)

        // Cross-transfer volume instead of cutting the temporary player off
        // before the session player has actually taken over.
        primary.volume = sin(progress * PI / 2.0).toFloat()
        secondary.volume = cos(progress * PI / 2.0).toFloat()

        if (progress >= 1f) completeHandoff()
    }

    private fun completeHandoff() {
        secondary.volume = 0f
        secondary.pause()
        secondary.clearMediaItems()
        primary.volume = 1f
        isHandoff = false
        handoffBlendStarted = false
        handoffBlendStartMs = 0L
        resetIndices()
    }

    private fun cancelFade() {
        isPreparing = false
        isFading = false
        isHandoff = false
        handoffBlendStarted = false
        handoffBlendStartMs = 0L
        secondary.volume = 0f
        secondary.pause()
        secondary.clearMediaItems()
        primary.volume = 1f
        resetIndices()
    }

    private fun isTargetStillNext(): Boolean {
        if (primary.currentMediaItemIndex != sourceIndex ||
            primary.nextMediaItemIndex != targetIndex ||
            targetIndex !in 0 until primary.mediaItemCount
        ) return false

        return primary.getMediaItemAt(targetIndex).mediaId == targetMediaId
    }

    private fun resetIndices() {
        sourceIndex = C.INDEX_UNSET
        targetIndex = C.INDEX_UNSET
        targetMediaId = null
        fadeStartPosition = 0L
        fadeDurationMs = 0L
    }

    fun release() {
        if (released) return
        released = true
        handler.removeCallbacks(tick)
        primary.removeListener(handoffListener)
        secondary.release()
        primary.volume = 1f
    }
}
