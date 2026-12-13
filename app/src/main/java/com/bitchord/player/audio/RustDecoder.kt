package com.bitchord.player.audio

class RustDecoder(path: String) : AutoCloseable {
    private var handle: Long = nativeOpen(path)
    val sampleRate: Int get() = if (handle != 0L) nativeRate(handle) else 0
    val channels: Int get() = if (handle != 0L) nativeChannels(handle) else 0
    val totalFrames: Long get() = if (handle != 0L) nativeTotal(handle) else 0

    @Synchronized fun requireOpen() { check(handle != 0L) { "Could not open audio file" } }
    @Synchronized fun decodeChunk(out: ShortArray, maxFrames: Int): Int {
        if (handle == 0L || maxFrames <= 0 || out.size < maxFrames * 2) return -1
        return nativeRead(handle, out, maxFrames)
    }
    @Synchronized fun seekToFrame(frame: Long): Boolean = handle != 0L && nativeSeek(handle, frame.coerceAtLeast(0)) == 0
    @Synchronized override fun close() { if (handle != 0L) { nativeClose(handle); handle = 0 } }

    private external fun nativeOpen(path: String): Long
    private external fun nativeRate(handle: Long): Int
    private external fun nativeChannels(handle: Long): Int
    private external fun nativeTotal(handle: Long): Long
    private external fun nativeRead(handle: Long, out: ShortArray, frames: Int): Int
    private external fun nativeSeek(handle: Long, frame: Long): Int
    private external fun nativeClose(handle: Long)
    companion object { init { System.loadLibrary("aaudio_bridge") } }
}
