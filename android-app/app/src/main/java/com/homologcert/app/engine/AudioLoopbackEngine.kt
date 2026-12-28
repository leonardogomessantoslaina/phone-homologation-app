package com.homologcert.app.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.log10
import kotlin.math.sqrt

data class AudioLoopbackResult(
    val success: Boolean,
    val noiseFloorDb: Double,
    val signalPeakDb: Double,
    val snrDb: Double,
    val message: String
)

class AudioLoopbackEngine(private val context: Context) {

    suspend fun runAcousticLoopbackTest(): AudioLoopbackResult = withContext(Dispatchers.IO) {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            return@withContext AudioLoopbackResult(
                success = false,
                noiseFloorDb = -90.0,
                signalPeakDb = -90.0,
                snrDb = 0.0,
                message = "Permissão RECORD_AUDIO não concedida."
            )
        }

        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        var recorder: AudioRecord? = null
        var toneGen: ToneGenerator? = null
        try {
            recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                return@withContext AudioLoopbackResult(false, -90.0, -90.0, 0.0, "Falha ao inicializar microfone.")
            }

            recorder.startRecording()
            val buffer = ShortArray(minBuf / 2)

            // 1. Medir piso de ruído ambiente (300 ms)
            val ambientDb = measureRmsDb(recorder, buffer, 300)

            // 2. Emitir tom calibrado pelo alto-falante e medir captação (700 ms)
            toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 95)
            toneGen.startTone(ToneGenerator.TONE_DTMF_9, 750)
            delay(100)
            val signalDb = measureRmsDb(recorder, buffer, 550)
            toneGen.stopTone()

            val snr = (signalDb - ambientDb).coerceAtLeast(0.0)
            val passed = signalDb > -45.0 && snr >= 6.0
            val msg = if (passed) {
                "Loopback OK: sinal %.1f dBFS (SNR +%.1f dB)".format(signalDb, snr)
            } else {
                "Captação fraca: sinal %.1f dBFS | ruído %.1f dBFS (SNR %.1f dB)".format(signalDb, ambientDb, snr)
            }
            AudioLoopbackResult(passed, ambientDb, signalDb, snr, msg)
        } catch (e: Exception) {
            AudioLoopbackResult(false, -90.0, -90.0, 0.0, "Erro no loopback: ${e.message}")
        } finally {
            try { toneGen?.release() } catch (_: Exception) {}
            try {
                recorder?.stop()
                recorder?.release()
            } catch (_: Exception) {}
        }
    }

    private fun measureRmsDb(recorder: AudioRecord, buffer: ShortArray, durationMs: Long): Double {
        val endTime = System.currentTimeMillis() + durationMs
        var sumSq = 0.0
        var totalSamples = 0L
        while (System.currentTimeMillis() < endTime) {
            val read = recorder.read(buffer, 0, buffer.size)
            if (read > 0) {
                for (i in 0 until read) {
                    val v = buffer[i].toDouble()
                    sumSq += v * v
                }
                totalSamples += read
            }
        }
        if (totalSamples == 0L) return -90.0
        val rms = sqrt(sumSq / totalSamples)
        return if (rms < 1.0) -90.0 else (20.0 * log10(rms / 32767.0))
    }
}
