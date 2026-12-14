package com.bitchord.player

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.File

class MainActivity : ComponentActivity() {
    external fun nativeEngineStatus(): String
    external fun nativeParseAudioMetadata(path: String): String

    private var track by mutableStateOf<TrackUi?>(null)
    private var dac by mutableStateOf<DacCapabilities?>(null)
    private var negotiation by mutableStateOf<NegotiationResult?>(null)
    private var pipelineOpen by mutableStateOf(false)
    private lateinit var usbDacManager: UsbDacManager
    private lateinit var bitPerfectSession: BitPerfectSession

    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenDocument(), ::onAudioSelected)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        System.loadLibrary("aaudio_bridge")
        bitPerfectSession = BitPerfectSession(this)
        usbDacManager = UsbDacManager(this) { capabilities ->
            runOnUiThread {
                dac = capabilities
                negotiation = when {
                    track == null -> null
                    capabilities == null -> NegotiationResult(OutputNegotiation.NO_USB_DEVICE)
                    else -> track?.let(::negotiate)
                }
            }
        }
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text("BitChord", style = MaterialTheme.typography.headlineMedium)
                        Text(dac?.let { "USB DAC: ${it.deviceName}" } ?: "USB DAC tidak terhubung")
                        Button(onClick = { audioPicker.launch(arrayOf("audio/*")) }) { Text("Pilih file audio") }
                        Text(track?.title ?: "Belum ada track", style = MaterialTheme.typography.titleLarge)
                        Text(track?.artist ?: "Pilih file lokal untuk melihat metadata")
                        Text(track?.let { "${it.meta.codec} · ${it.meta.bitDepth?.let { bits -> "${bits}-bit" } ?: "bit depth tidak diketahui"} · ${it.meta.sampleRate?.let { rate -> "${rate / 1000.0} kHz" } ?: "rate tidak diketahui"}" } ?: "")
                        Text(track?.let { "00:00 / ${it.meta.duration.asClock()}" } ?: "")
                        LinearProgressIndicator(progress = { 0f }, modifier = Modifier.fillMaxWidth())
                        Text("Belum ada audio yang diputar")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { pipelineOpen = true }, enabled = track != null) { Text("Audio Pipeline") }
                            Text(negotiation?.output?.label() ?: "Output belum dinegosiasikan")
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(nativeEngineStatus(), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (pipelineOpen) {
                val current = track
                val result = negotiation
                AlertDialog(
                    onDismissRequest = { pipelineOpen = false },
                    title = { Text("Audio Pipeline") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Track: ${current?.title ?: "—"}")
                            Text("Decoder: ${current?.meta?.codec ?: "Belum ada sumber"} (probe saja; belum decode playback)")
                            Text("Input: ${current?.meta?.sampleRate?.let { "$it Hz" } ?: "Tidak diketahui"} · ${current?.meta?.bitDepth?.let { "$it bit" } ?: "bit depth tidak diketahui"}")
                            Text("Resampler: ${if (result?.output == OutputNegotiation.BIT_PERFECT_REQUESTED) "None diminta; stream belum aktif" else "Belum ditentukan oleh playback engine"}")
                            Text("DSP: Belum ada pemrosesan playback")
                            Text("Output: ${result?.output?.label() ?: "Belum dinegosiasikan"}")
                            Text("DAC rates: ${dac?.sampleRates?.sorted()?.joinToString() ?: "—"}")
                            Text("DAC bit depths: ${dac?.bitDepths?.sorted()?.joinToString() ?: "—"}")
                        }
                    },
                    confirmButton = { TextButton(onClick = { pipelineOpen = false }) { Text("Tutup") } },
                )
            }
        }
    }

    override fun onStart() { super.onStart(); usbDacManager.start() }
    override fun onStop() { usbDacManager.stop(); super.onStop() }

    private fun onAudioSelected(uri: Uri?) {
        if (uri == null) return
        Thread {
            runCatching {
                val name = contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Audio file"
                val ext = name.substringAfterLast('.', "audio").filter(Char::isLetterOrDigit).take(8)
                val file = File(cacheDir, "track-${System.nanoTime()}.$ext")
                contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use(input::copyTo) }
                    ?: error("Tidak dapat membuka file")
                val json = JSONObject(nativeParseAudioMetadata(file.absolutePath))
                check(!json.has("error")) { json.optString("error") }
                TrackUi(name.substringBeforeLast('.', name), "Artis tidak diketahui", AudioMeta(
                    json.nullableInt("sampleRate"), json.nullableInt("bitDepth"), json.getString("codec"), json.getDouble("duration"),
                ), file)
            }.onSuccess { loaded -> runOnUiThread { track = loaded; negotiation = negotiate(loaded) } }
                .onFailure { error -> runOnUiThread { negotiation = null; android.widget.Toast.makeText(this, error.message ?: "Metadata gagal dibaca", android.widget.Toast.LENGTH_LONG).show() } }
        }.start()
    }

    private fun negotiate(track: TrackUi): NegotiationResult = bitPerfectSession.onTrackChanged(
        getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.isSink && (it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET) },
        track.meta, dac,
    )

    private data class TrackUi(val title: String, val artist: String, val meta: AudioMeta, val cachedFile: File)
}

private fun JSONObject.nullableInt(key: String): Int? = if (isNull(key) || !has(key)) null else getInt(key)
private fun Double.asClock(): String = "${toInt() / 60}:${(toInt() % 60).toString().padStart(2, '0')}"
private fun OutputNegotiation.label(): String = when (this) {
    OutputNegotiation.BIT_PERFECT_REQUESTED -> "Bit-perfect diminta"
    OutputNegotiation.SYSTEM_MIXER_FALLBACK -> "Fallback system mixer"
    OutputNegotiation.LEGACY_OUTPUT_FALLBACK -> "Fallback Android lama"
    OutputNegotiation.NO_USB_DEVICE -> "Speaker / tanpa USB DAC"
}
