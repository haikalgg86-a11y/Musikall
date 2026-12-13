package com.bitchord.player

import android.hardware.usb.UsbDevice
import android.os.Handler
import android.os.Looper

enum class BitPerfectStatus { ACTIVE, FALLBACK, UNVERIFIED }

/** Runtime ports are supplied by the playback engine when it is wired in. */
interface RecoveryDecoder {
    fun pause()
    fun setTargetSampleRate(sampleRate: Int)
    fun seekTo(positionMs: Long)
    fun play()
    fun stop()
}

interface RecoveryBuffer { fun flush() }
interface RecoverySink { fun release() }
fun interface SpeakerSinkFactory { fun open(sampleRate: Int): RecoverySink }

class AudioOutputRecovery(
    private val decoder: RecoveryDecoder,
    private val buffer: RecoveryBuffer,
    private val activeUsbDevice: () -> UsbDevice?,
    private val usbSink: () -> RecoverySink?,
    private val speakerSinkFactory: SpeakerSinkFactory,
    private val positionMs: () -> Long,
    private val updateStatus: (BitPerfectStatus) -> Unit,
    private val stopUiPlayback: () -> Unit,
    private val toast: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recovering = false
    @Volatile private var activeSpeakerSink: RecoverySink? = null

    @Synchronized
    fun onUsbDetached(device: UsbDevice) {
        if (recovering || activeUsbDevice() != device) return
        recovering = true
        updateStatus(BitPerfectStatus.FALLBACK)
        val lastPosition = positionMs()
        Thread {
            val recovered = runCatching {
                decoder.pause()
                buffer.flush()
                usbSink()?.release()
                val speaker = speakerSinkFactory.open(48_000)
                decoder.setTargetSampleRate(48_000)
                decoder.seekTo(lastPosition)
                decoder.play()
                speaker
            }
            main.post {
                recovering = false
                if (recovered.isSuccess) updateStatus(BitPerfectStatus.FALLBACK)
                else {
                    activeSpeakerSink?.release()
                    activeSpeakerSink = null
                    updateStatus(BitPerfectStatus.UNVERIFIED)
                    stopUiPlayback()
                    toast("Gagal menginisialisasi output speaker; playback dihentikan")
                }
            }
            if (recovered.isSuccess) activeSpeakerSink = recovered.getOrNull()
        }.start()
    }
}
