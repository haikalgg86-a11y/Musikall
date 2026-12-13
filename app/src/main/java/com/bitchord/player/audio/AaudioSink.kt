package com.bitchord.player.audio

class AaudioSink : AutoCloseable {
    private var handle = 0L
    @Synchronized fun start(sampleRate: Int, channels: Int = 2): Boolean {
        close()
        handle = nativeStart(sampleRate, channels)
        return handle != 0L
    }
    @Synchronized fun write(buffer: ShortArray, frames: Int, timeoutMs: Int = 1000): Int =
        if (handle == 0L || frames <= 0 || buffer.size < frames * 2) -1 else nativeWrite(handle, buffer, frames, timeoutMs)
    @Synchronized fun pause(): Int = if (handle == 0L) -1 else nativePause(handle)
    @Synchronized fun flush(): Int = if (handle == 0L) -1 else nativeFlush(handle)
    @Synchronized override fun close() { if (handle != 0L) { nativeStop(handle); handle = 0 } }
    private external fun nativeStart(rate: Int, channels: Int): Long
    private external fun nativeWrite(handle: Long, buffer: ShortArray, frames: Int, timeoutMs: Int): Int
    private external fun nativePause(handle: Long): Int
    private external fun nativeFlush(handle: Long): Int
    private external fun nativeStop(handle: Long): Int
}
