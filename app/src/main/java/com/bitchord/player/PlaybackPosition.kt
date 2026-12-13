package com.bitchord.player

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaybackPosition(val framesDecoded: Long, val sampleRate: Int, val isPlaying: Boolean) {
    val elapsedMs: Long get() = if (sampleRate > 0) framesDecoded * 1_000 / sampleRate else 0
}

/** JNI-facing position state; native decoder callbacks should call emitDecodedPosition. */
class PlaybackPositionState {
    private val mutable = MutableStateFlow(PlaybackPosition(0, 0, false))
    val playbackPositionFlow: StateFlow<PlaybackPosition> = mutable.asStateFlow()
    private var lastEmitAt = 0L

    @Synchronized
    fun emitDecodedPosition(framesDecoded: Long, sampleRate: Int, isPlaying: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!isPlaying || now - lastEmitAt >= 100) {
            mutable.value = PlaybackPosition(framesDecoded, sampleRate, isPlaying)
            lastEmitAt = now
        }
    }

    /** Seek updates observers immediately; the playback engine must implement the matching decoder reset. */
    @Synchronized
    fun emitSeekPosition(positionMs: Long, sampleRate: Int, isPlaying: Boolean) {
        mutable.value = PlaybackPosition(positionMs.coerceAtLeast(0) * sampleRate / 1_000, sampleRate, isPlaying)
        lastEmitAt = SystemClock.elapsedRealtime()
    }
}
