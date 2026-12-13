package com.bitchord.player.audio

import com.bitchord.player.PlaybackPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaybackController {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val mutablePosition = MutableStateFlow(PlaybackPosition(0, 0, false))
    val playbackPositionFlow: StateFlow<PlaybackPosition> = mutablePosition.asStateFlow()
    private var decoder: RustDecoder? = null
    private var sink: AaudioSink? = null
    private var job: Job? = null
    @Volatile private var paused = false

    @Synchronized fun play(path: String) {
        if (job?.isActive == true) { resume(); return }
        job = scope.launch {
            val d = RustDecoder(path).also { it.requireOpen() }
            val s = AaudioSink()
            require(d.sampleRate > 0 && s.start(d.sampleRate, 2)) { "AAudio output could not start" }
            synchronized(this@PlaybackController) { decoder = d; sink = s; paused = false }
            val pcm = ShortArray(4096 * 2)
            var frames = 0L
            try {
                while (true) {
                    while (paused) kotlinx.coroutines.delay(20)
                    val count = d.decodeChunk(pcm, 4096)
                    if (count <= 0) break
                    var written = 0
                    while (written < count) {
                        while (paused) kotlinx.coroutines.delay(20)
                        val n = s.write(pcm.copyOfRange(written * 2, count * 2), count - written)
                        check(n > 0) { "AAudio write failed: $n" }
                        written += n
                        frames += n
                        mutablePosition.value = PlaybackPosition(frames, d.sampleRate, true)
                    }
                }
            } finally {
                s.close(); d.close()
                synchronized(this@PlaybackController) { sink = null; decoder = null; paused = false }
                mutablePosition.value = mutablePosition.value.copy(isPlaying = false)
            }
        }
    }

    @Synchronized fun pause() {
        paused = true
        sink?.pause()
        mutablePosition.value = mutablePosition.value.copy(isPlaying = false)
    }

    @Synchronized fun resume() { paused = false }

    @Synchronized fun stop() {
        job?.cancel()
        sink?.close()
        decoder?.close()
        sink = null; decoder = null; paused = false
        mutablePosition.value = mutablePosition.value.copy(framesDecoded = 0, isPlaying = false)
    }
}
