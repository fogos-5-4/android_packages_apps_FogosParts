/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Generates a 30-second high-excursion acoustic sweep/pulse waveform to dislodge
 * trapped water droplets and debris from speaker grilles.
 */
class ClearSpeakerController(private val context: Context) {

    interface Listener {
        fun onProgress(remainingSeconds: Int, progress: Float, currentHz: Int, pulseEnergy: Float)
        fun onStateChanged(running: Boolean)
    }

    companion object {
        const val DURATION_SECONDS = 30
        private const val SAMPLE_RATE = 48000
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(AudioManager::class.java)

    @Volatile
    private var running = false
    private var workerThread: Thread? = null
    private var previousVolume = -1
    private var listener: Listener? = null

    fun setListener(l: Listener?) {
        listener = l
    }

    fun isRunning(): Boolean = running

    fun start() {
        if (running) return
        running = true
        boostSpeakerVolume()
        listener?.onStateChanged(true)

        val thread = Thread {
            val totalSamples = SAMPLE_RATE * DURATION_SECONDS
            val chunkSamples = SAMPLE_RATE / 20 // 50ms chunks for responsive UI updates
            val pcm = ShortArray(chunkSamples)
            val minBufBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBufBytes, chunkSamples * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            var phase = 0.0
            var elapsedSamples = 0
            try {
                track.play()
                while (running && elapsedSamples < totalSamples) {
                    val samplesThisChunk = minOf(chunkSamples, totalSamples - elapsedSamples)
                    var lastHz = 165
                    var chunkPeak = 0f

                    for (i in 0 until samplesThisChunk) {
                        val tSec = (elapsedSamples + i).toDouble() / SAMPLE_RATE
                        // Triangle sweep between 165 Hz and 265 Hz over a 3s cycle
                        val sweepPos = abs((tSec % 3.0) / 1.5 - 1.0)
                        val freq = 165.0 + 100.0 * (1.0 - sweepPos)
                        lastHz = freq.toInt()

                        // Rhythmic high-excursion pressure pulse (0.68s active / 0.12s recovery)
                        val cycle = tSec % 0.80
                        val envelope = when {
                            cycle < 0.02 -> cycle / 0.02
                            cycle < 0.66 -> 1.0
                            cycle < 0.68 -> (0.68 - cycle) / 0.02
                            else -> 0.0
                        }

                        phase += 2.0 * PI * freq / SAMPLE_RATE
                        if (phase > 2.0 * PI * 1000.0) {
                            phase -= 2.0 * PI * 1000.0
                        }
                        val wave = (0.78 * sin(phase) + 0.22 * sin(2.0 * phase)) * envelope
                        val sample = (wave * Short.MAX_VALUE * 0.92).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                        pcm[i] = sample
                        chunkPeak = maxOf(chunkPeak, abs(wave).toFloat())
                    }

                    track.write(pcm, 0, samplesThisChunk)
                    elapsedSamples += samplesThisChunk

                    val progress = (elapsedSamples.toFloat() / totalSamples).coerceIn(0f, 1f)
                    val remaining = ((totalSamples - elapsedSamples) / SAMPLE_RATE.toFloat()).let {
                        kotlin.math.ceil(it.toDouble()).toInt().coerceIn(0, DURATION_SECONDS)
                    }
                    mainHandler.post {
                        if (running) {
                            listener?.onProgress(remaining, progress, lastHz, chunkPeak.coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                try {
                    track.pause()
                    track.flush()
                    track.release()
                } catch (_: Throwable) {
                }
                mainHandler.post { finishCleanup() }
            }
        }
        workerThread = thread
        thread.start()
    }

    fun stop() {
        if (!running) return
        running = false
        workerThread?.interrupt()
    }

    private fun finishCleanup() {
        running = false
        workerThread = null
        restoreSpeakerVolume()
        listener?.onProgress(DURATION_SECONDS, 0f, 0, 0f)
        listener?.onStateChanged(false)
    }

    private fun boostSpeakerVolume() {
        val am = audioManager ?: return
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        previousVolume = curVol
        val target = (maxVol * 0.9f).toInt().coerceIn(1, maxVol)
        if (curVol < target) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
    }

    private fun restoreSpeakerVolume() {
        val am = audioManager ?: return
        if (previousVolume >= 0) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, previousVolume, 0)
            previousVolume = -1
        }
    }
}
