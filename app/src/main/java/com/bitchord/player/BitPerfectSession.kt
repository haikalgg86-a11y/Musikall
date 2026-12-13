package com.bitchord.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build

enum class OutputNegotiation {
    BIT_PERFECT_REQUESTED,
    SYSTEM_MIXER_FALLBACK,
    LEGACY_OUTPUT_FALLBACK,
    NO_USB_DEVICE,
}

data class NegotiationResult(
    val output: OutputNegotiation,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
)

class BitPerfectSession(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val mediaAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    /** Call for every track change; the playback stream must use the returned format and same USB device. */
    fun onTrackChanged(
        device: AudioDeviceInfo?,
        meta: AudioMeta,
        capabilities: DacCapabilities? = null,
    ): NegotiationResult {
        if (device == null || !device.isSink || device.type != AudioDeviceInfo.TYPE_USB_DEVICE && device.type != AudioDeviceInfo.TYPE_USB_HEADSET) {
            return NegotiationResult(OutputNegotiation.NO_USB_DEVICE)
        }
        if (Build.VERSION.SDK_INT < 34) return NegotiationResult(OutputNegotiation.LEGACY_OUTPUT_FALLBACK)
        if ((capabilities?.sampleRates?.isNotEmpty() == true && meta.sampleRate?.let { it !in capabilities.sampleRates } != false) ||
            (capabilities?.bitDepths?.isNotEmpty() == true && meta.bitDepth?.let { it !in capabilities.bitDepths } != false)
        ) return fallback(device)

        val encoding = when (meta.bitDepth) {
            8 -> AudioFormat.ENCODING_PCM_8BIT
            16 -> AudioFormat.ENCODING_PCM_16BIT
            24 -> AudioFormat.ENCODING_PCM_24BIT_PACKED
            32 -> AudioFormat.ENCODING_PCM_32BIT
            else -> return fallback(device)
        }
        val rate = meta.sampleRate ?: return fallback(device)
        val candidate = runCatching {
            audioManager.getSupportedMixerAttributes(device).firstOrNull { attrs ->
                attrs.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                    attrs.format.sampleRate == rate &&
                    attrs.format.encoding == encoding &&
                    attrs.format.channelCount >= 2
            }
        }.getOrNull() ?: return fallback(device)

        val accepted = runCatching {
            audioManager.setPreferredMixerAttributes(mediaAttributes, device, candidate)
        }.getOrDefault(false)
        return if (accepted) NegotiationResult(OutputNegotiation.BIT_PERFECT_REQUESTED, rate, meta.bitDepth)
        else fallback(device)
    }

    private fun fallback(device: AudioDeviceInfo): NegotiationResult {
        if (Build.VERSION.SDK_INT >= 34) runCatching {
            audioManager.clearPreferredMixerAttributes(mediaAttributes, device)
        }
        return NegotiationResult(OutputNegotiation.SYSTEM_MIXER_FALLBACK)
    }
}
