/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.android.settingslib.widget.theme.R as ThemeR
import kotlin.math.sin

/**
 * Dual-series live scrolling line graph showing clock speed and temperature
 * with smooth cubic Bezier curves, translucent gradient fills, and pulsing endpoint dots.
 */
class LiveTelemetryGraphView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    private val clockColor = ContextCompat.getColor(context, ThemeR.color.settingslib_materialColorPrimary)
    private val tempColor = ContextCompat.getColor(context, ThemeR.color.settingslib_materialColorError)
    private val gridBaseColor = ContextCompat.getColor(context, ThemeR.color.settingslib_materialColorOnSurface)

    private val clockSamples = ArrayDeque<Float>(MAX_SAMPLES)
    private val tempSamples = ArrayDeque<Float>(MAX_SAMPLES)

    private var clockMin = 0f
    private var clockMax = 1000f
    private var tempMin = 20f
    private var tempMax = 85f

    private var pulsePhase = 0f
    private var pulseAnimator: ValueAnimator? = null

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = withAlpha(gridBaseColor, 0.08f)
        pathEffect = DashPathEffect(floatArrayOf(dp(4f), dp(4f)), 0f)
    }

    private val clockLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.4f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = clockColor
    }

    private val tempLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = tempColor
    }

    private val clockFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val tempFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val linePath = Path()
    private val fillPath = Path()
    private val gridPath = Path()

    private var cachedHeight = -1

    fun setClockRange(min: Float, max: Float) {
        clockMin = min
        clockMax = if (max > min) max else min + 1f
        invalidate()
    }

    fun setTempRange(min: Float, max: Float) {
        tempMin = min
        tempMax = if (max > min) max else min + 1f
        invalidate()
    }

    fun pushSample(clockValue: Float, tempC: Float) {
        if (clockSamples.size >= MAX_SAMPLES) clockSamples.removeFirst()
        if (tempSamples.size >= MAX_SAMPLES) tempSamples.removeFirst()
        clockSamples.addLast(clockValue)
        tempSamples.addLast(tempC)
        invalidate()
    }

    fun setSeries(clocks: List<Float>, temps: List<Float>) {
        clockSamples.clear()
        tempSamples.clear()
        clocks.takeLast(MAX_SAMPLES).forEach { clockSamples.addLast(it) }
        temps.takeLast(MAX_SAMPLES).forEach { tempSamples.addLast(it) }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startPulse()
    }

    override fun onDetachedFromWindow() {
        stopPulse()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow) {
            startPulse()
        } else {
            stopPulse()
        }
    }

    private fun startPulse() {
        if (pulseAnimator?.isRunning == true) return
        pulseAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
            duration = 1600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                pulsePhase = anim.animatedValue as Float
                if (clockSamples.isNotEmpty()) invalidate()
            }
            start()
        }
    }

    private fun stopPulse() {
        pulseAnimator?.cancel()
        pulseAnimator = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateGradients(h)
    }

    private fun updateGradients(h: Int) {
        if (h <= 0 || h == cachedHeight) return
        cachedHeight = h
        clockFillPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            withAlpha(clockColor, 0.28f),
            withAlpha(clockColor, 0.0f),
            Shader.TileMode.CLAMP,
        )
        tempFillPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            withAlpha(tempColor, 0.20f),
            withAlpha(tempColor, 0.0f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padTop = dp(10f)
        val padBottom = dp(10f)
        val padEnd = dp(8f)
        val usableW = (w - padEnd).coerceAtLeast(1f)
        val usableH = (h - padTop - padBottom).coerceAtLeast(1f)
        val bottomY = h - padBottom

        // Draw subtle dashed horizontal grid lines (25%, 50%, 75%)
        for (i in 1..3) {
            val y = padTop + usableH * (i / 4f)
            gridPath.reset()
            gridPath.moveTo(0f, y)
            gridPath.lineTo(usableW, y)
            canvas.drawPath(gridPath, gridPaint)
        }

        // Temperature behind clock speed for crisp foreground contrast
        if (tempSamples.isNotEmpty()) {
            val dynamicMax = maxOf(tempMax, (tempSamples.maxOrNull() ?: tempMax) + 4f)
            val dynamicMin = minOf(tempMin, (tempSamples.minOrNull() ?: tempMin) - 2f)
            drawSeries(
                canvas = canvas,
                samples = tempSamples,
                minVal = dynamicMin,
                maxVal = dynamicMax,
                usableW = usableW,
                padTop = padTop,
                usableH = usableH,
                bottomY = bottomY,
                linePaint = tempLinePaint,
                fillPaint = tempFillPaint,
                color = tempColor,
                pulseOffset = 1.2f,
            )
        }

        if (clockSamples.isNotEmpty()) {
            drawSeries(
                canvas = canvas,
                samples = clockSamples,
                minVal = clockMin,
                maxVal = clockMax,
                usableW = usableW,
                padTop = padTop,
                usableH = usableH,
                bottomY = bottomY,
                linePaint = clockLinePaint,
                fillPaint = clockFillPaint,
                color = clockColor,
                pulseOffset = 0f,
            )
        }
    }

    private fun drawSeries(
        canvas: Canvas,
        samples: ArrayDeque<Float>,
        minVal: Float,
        maxVal: Float,
        usableW: Float,
        padTop: Float,
        usableH: Float,
        bottomY: Float,
        linePaint: Paint,
        fillPaint: Paint,
        color: Int,
        pulseOffset: Float,
    ) {
        val count = samples.size
        val span = (maxVal - minVal).coerceAtLeast(1f)
        val stepX = usableW / (MAX_SAMPLES - 1).coerceAtLeast(1)
        val startOffset = (MAX_SAMPLES - count) * stepX

        fun xAt(i: Int): Float = startOffset + i * stepX
        fun yAt(v: Float): Float {
            val norm = ((v - minVal) / span).coerceIn(0f, 1f)
            return padTop + (1f - norm) * usableH
        }

        if (count == 1) {
            val y = yAt(samples.first())
            linePath.reset()
            linePath.moveTo(0f, y)
            linePath.lineTo(usableW, y)
            canvas.drawPath(linePath, linePaint)

            fillPath.reset()
            fillPath.moveTo(0f, y)
            fillPath.lineTo(usableW, y)
            fillPath.lineTo(usableW, bottomY)
            fillPath.lineTo(0f, bottomY)
            fillPath.close()
            canvas.drawPath(fillPath, fillPaint)

            drawEndpoint(canvas, usableW, y, color, pulseOffset)
            return
        }

        linePath.reset()
        fillPath.reset()

        val firstX = xAt(0)
        val firstY = yAt(samples[0])
        linePath.moveTo(firstX, firstY)
        fillPath.moveTo(firstX, firstY)

        for (i in 1 until count) {
            val prevX = xAt(i - 1)
            val prevY = yAt(samples[i - 1])
            val curX = xAt(i)
            val curY = yAt(samples[i])
            val cx = (prevX + curX) * 0.5f
            linePath.cubicTo(cx, prevY, cx, curY, curX, curY)
            fillPath.cubicTo(cx, prevY, cx, curY, curX, curY)
        }

        val lastX = xAt(count - 1)
        val lastY = yAt(samples[count - 1])

        fillPath.lineTo(lastX, bottomY)
        fillPath.lineTo(firstX, bottomY)
        fillPath.close()

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(linePath, linePaint)
        drawEndpoint(canvas, lastX, lastY, color, pulseOffset)
    }

    private fun drawEndpoint(canvas: Canvas, x: Float, y: Float, color: Int, pulseOffset: Float) {
        val wave = (sin((pulsePhase + pulseOffset).toDouble()).toFloat() + 1f) * 0.5f
        val haloRadius = dp(5f + wave * 3.5f)
        haloPaint.color = withAlpha(color, 0.28f - wave * 0.14f)
        canvas.drawCircle(x, y, haloRadius, haloPaint)

        dotPaint.color = color
        canvas.drawCircle(x, y, dp(3.4f), dotPaint)
    }

    private fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    companion object {
        const val MAX_SAMPLES = 30
    }
}
