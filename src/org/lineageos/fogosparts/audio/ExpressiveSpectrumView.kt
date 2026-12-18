/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.audio

import android.animation.TimeAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.util.AttributeSet
import android.view.View
import org.lineageos.fogosparts.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin

/**
 * Material 3 Expressive rounded capsule spectrum analyzer.
 * Uses Android's Visualizer FFT when available and permitted, and falls back smoothly
 * to playback-reactive or Clear Speaker acoustic sweep visualization otherwise.
 */
class ExpressiveSpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val barCount = 24
    private val currentHeights = FloatArray(barCount) { 0.14f }
    private val targetHeights = FloatArray(barCount) { 0.14f }
    private val barRect = RectF()

    private var visualizer: Visualizer? = null
    private var hasLiveFftSignal = false
    private var lastFftTimestampMs = 0L

    private var clearSpeakerActive = false
    private var clearSpeakerHz = 0
    private var clearSpeakerEnergy = 0f
    private var viperEnabled = false

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var animPhase = 0f

    private val primaryBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.settingslib_materialColorPrimary)
        style = Paint.Style.FILL
    }
    private val tertiaryBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.settingslib_materialColorTertiary)
        style = Paint.Style.FILL
    }
    private val mutedBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.settingslib_materialColorOnPrimaryContainer)
        alpha = 64
        style = Paint.Style.FILL
    }

    private val animator = TimeAnimator().apply {
        setTimeListener { _, _, deltaTime ->
            val dt = (deltaTime.coerceIn(1L, 50L)) / 1000f
            stepFrame(dt)
            invalidate()
        }
    }

    fun start() {
        tryAttachVisualizer()
        if (!animator.isStarted) {
            animator.start()
        }
    }

    fun stop() {
        if (animator.isStarted) {
            animator.cancel()
        }
        releaseVisualizer()
    }

    fun refreshVisualizerBinding() {
        releaseVisualizer()
        tryAttachVisualizer()
    }

    fun setViperActive(enabled: Boolean) {
        viperEnabled = enabled
    }

    fun setClearSpeakerState(active: Boolean, hz: Int, energy: Float) {
        clearSpeakerActive = active
        clearSpeakerHz = hz
        clearSpeakerEnergy = energy
    }

    private fun tryAttachVisualizer() {
        if (visualizer != null) return
        try {
            val v = Visualizer(0)
            v.enabled = false
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = range[0].coerceAtLeast(128)
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int,
                    ) = Unit

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int,
                    ) {
                        if (fft != null && fft.size >= 4) {
                            processFft(fft)
                        }
                    }
                },
                Visualizer.getMaxCaptureRate() / 2,
                false,
                true,
            )
            v.enabled = true
            visualizer = v
        } catch (_: Throwable) {
            releaseVisualizer()
        }
    }

    private fun releaseVisualizer() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Throwable) {
        } finally {
            visualizer = null
            hasLiveFftSignal = false
        }
    }

    private fun processFft(fft: ByteArray) {
        val binCount = fft.size / 2
        if (binCount < 4) return

        var maxObserved = 0f
        for (bar in 0 until barCount) {
            val startFrac = bar.toFloat() / barCount
            val endFrac = (bar + 1).toFloat() / barCount
            // Map bars logarithmically so bass, mids, and highs each occupy clean visual space
            val startBin = (Math.pow(binCount.toDouble(), startFrac.toDouble())).toInt().coerceIn(1, binCount - 1)
            val endBin = (Math.pow(binCount.toDouble(), endFrac.toDouble())).toInt().coerceIn(startBin, binCount - 1)

            var magSum = 0f
            var count = 0
            for (k in startBin..endBin) {
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                magSum += hypot(re, im)
                count++
            }
            val avgMag = if (count > 0) magSum / count else 0f
            val normalized = (ln(1f + avgMag * 0.45f) / 4.2f).coerceIn(0.08f, 1f)
            targetHeights[bar] = normalized
            maxObserved = maxOf(maxObserved, normalized)
        }
        if (maxObserved > 0.14f) {
            hasLiveFftSignal = true
            lastFftTimestampMs = System.currentTimeMillis()
        }
    }

    private fun stepFrame(dt: Float) {
        animPhase += dt
        val fftFresh = hasLiveFftSignal && (System.currentTimeMillis() - lastFftTimestampMs < 400L)

        if (clearSpeakerActive) {
            val centerBar = ((clearSpeakerHz - 140) / 140f * barCount).coerceIn(2f, (barCount - 3).toFloat())
            for (i in 0 until barCount) {
                val dist = abs(i - centerBar)
                val resonant = kotlin.math.exp((-dist * dist / 14f).toDouble()).toFloat()
                val wave = 0.20f + resonant * clearSpeakerEnergy * 0.78f +
                    0.08f * abs(sin(animPhase * 12f + i * 0.6f))
                targetHeights[i] = wave.coerceIn(0.12f, 1f)
            }
        } else if (!fftFresh) {
            val musicPlaying = audioManager?.isMusicActive == true
            val amp = when {
                musicPlaying && viperEnabled -> 0.78f
                musicPlaying -> 0.56f
                viperEnabled -> 0.26f
                else -> 0.16f
            }
            val speed = if (musicPlaying) 5.5f else 1.8f
            for (i in 0 until barCount) {
                val shape = 0.45f +
                    0.35f * sin(animPhase * speed + i * 0.48f) +
                    0.20f * sin(animPhase * speed * 1.6f - i * 0.85f)
                val raw = 0.12f + amp * ((shape + 1f) * 0.5f).coerceIn(0f, 1f)
                targetHeights[i] = raw.coerceIn(0.10f, 0.96f)
            }
        }

        for (i in 0 until barCount) {
            val diff = targetHeights[i] - currentHeights[i]
            val rate = if (diff > 0f) 0.36f else 0.16f
            currentHeights[i] = (currentHeights[i] + diff * rate).coerceIn(0.08f, 1f)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = (width - paddingLeft - paddingRight).toFloat()
        val h = (height - paddingTop - paddingBottom).toFloat()
        if (w <= 0f || h <= 0f) return

        val slotW = w / barCount
        val barW = slotW * 0.56f
        val radius = barW / 2f
        val centerY = paddingTop + h / 2f

        for (i in 0 until barCount) {
            val level = currentHeights[i]
            val barH = maxOf(barW, h * level)
            val left = paddingLeft + i * slotW + (slotW - barW) / 2f
            val top = centerY - barH / 2f
            barRect.set(left, top, left + barW, top + barH)

            val paint = when {
                level < 0.20f -> mutedBarPaint
                clearSpeakerActive || (i % 5 == 2 && level > 0.55f) -> tertiaryBarPaint
                else -> primaryBarPaint
            }
            canvas.drawRoundRect(barRect, radius, radius, paint)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        start()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }
}
