package com.example.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.model.RadioStation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Lightweight synthesized PCM AudioTrack controller for Car Horn & Garot City Radio.
 */
class WorldAudioEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var hornJob: Job? = null
    private var radioJob: Job? = null
    private var currentStation: RadioStation = RadioStation.OFF

    fun playHornBurst() {
        if (hornJob?.isActive == true) return
        hornJob = scope.launch {
            val sampleRate = 22050
            val durationSamples = (sampleRate * 0.28f).toInt()
            val pcm = ShortArray(durationSamples)
            for (i in 0 until durationSamples) {
                val t = i.toFloat() / sampleRate
                val env = if (i < 400) i / 400f else if (i > durationSamples - 600) (durationSamples - i) / 600f else 1f
                val sig = 0.5f * sin(2.0 * PI * 370.0 * t) + 0.5f * sin(2.0 * PI * 466.16 * t)
                pcm[i] = (sig * env * 9000.0).toInt().coerceIn(-32767, 32767).toShort()
            }
            playPcmOnce(sampleRate, pcm)
        }
    }

    fun setRadioStation(station: RadioStation) {
        if (currentStation == station) return
        currentStation = station
        radioJob?.cancel()
        if (station == RadioStation.OFF) return

        radioJob = scope.launch {
            val sampleRate = 22050
            val stepSamples = sampleRate / 4 // 120 BPM 16th-ish pulse
            val bufferSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(stepSamples * 2)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            val notes = when (station) {
                RadioStation.GAROT_FM -> doubleArrayOf(146.83, 174.61, 220.00, 196.00, 146.83, 261.63, 220.00, 174.61)
                RadioStation.MANSION_BEATS -> doubleArrayOf(130.81, 164.81, 196.00, 246.94, 196.00, 164.81, 146.83, 196.00)
                RadioStation.HIGHWAY_SYNTH -> doubleArrayOf(110.00, 220.00, 164.81, 220.00, 130.81, 261.63, 196.00, 220.00)
                RadioStation.GAROT_NEWS -> doubleArrayOf(293.66, 0.0, 329.63, 0.0, 261.63, 0.0, 293.66, 0.0)
                RadioStation.OFF -> doubleArrayOf(0.0)
            }

            try {
                track.play()
                val buf = ShortArray(stepSamples)
                var stepIdx = 0
                var phase = 0.0
                while (isActive) {
                    val freq = notes[stepIdx % notes.size]
                    for (i in buf.indices) {
                        if (freq > 0.0) {
                            val env = 1.0 - (i.toDouble() / buf.size) * 0.65
                            phase += 2.0 * PI * freq / sampleRate
                            val s = sin(phase) * 0.65 + sin(phase * 2.0) * 0.25
                            buf[i] = (s * env * 3600.0).toInt().coerceIn(-32767, 32767).toShort()
                        } else {
                            buf[i] = 0
                        }
                    }
                    track.write(buf, 0, buf.size)
                    stepIdx++
                }
            } catch (_: Throwable) {
            } finally {
                runCatching {
                    track.stop()
                    track.release()
                }
            }
        }
    }

    private fun playPcmOnce(sampleRate: Int, pcm: ShortArray) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(pcm.size * 2)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return

        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep((pcm.size * 1000L) / sampleRate + 30L)
        } catch (_: Throwable) {
        } finally {
            runCatching {
                track.stop()
                track.release()
            }
        }
    }

    fun release() {
        hornJob?.cancel()
        radioJob?.cancel()
        scope.cancel()
    }
}
