package com.bitchord.player

data class AudioMeta(
    val sampleRate: Int?,
    val bitDepth: Int?,
    val codec: String,
    /** Duration in seconds. */
    val duration: Double,
)
