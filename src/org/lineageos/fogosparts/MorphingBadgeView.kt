/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import com.android.settingslib.widget.theme.R as ThemeR
import com.google.android.material.shape.MaterialShapes
import kotlin.math.min

/**
 * Material 3 Expressive badge background that smoothly morphs between
 * expressive shapes (Cookie -> Arch -> Pill -> Clover -> Flower -> Cookie9).
 */
@SuppressLint("RestrictedApi")
class MorphingBadgeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rawPath = Path()
    private val drawPath = Path()
    private val transformMatrix = Matrix()

    private val morphs: List<Morph> by lazy {
        val shapes = listOf(
            normalizeShape(MaterialShapes.COOKIE_12),
            normalizeShape(MaterialShapes.ARCH),
            normalizeShape(MaterialShapes.PILL),
            normalizeShape(MaterialShapes.CLOVER_4),
            normalizeShape(MaterialShapes.FLOWER),
            normalizeShape(MaterialShapes.COOKIE_9),
        )
        shapes.indices.map { i ->
            Morph(shapes[i], shapes[(i + 1) % shapes.size])
        }
    }

    private var morphFraction = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 12000L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.RESTART
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { anim ->
            morphFraction = anim.animatedValue as Float
            invalidate()
        }
    }

    init {
        val defaultColor = ContextCompat.getColor(context, ThemeR.color.settingslib_materialColorPrimary)
        if (attrs != null) {
            val ta = context.obtainStyledAttributes(attrs, R.styleable.MorphingBadgeView)
            paint.color = ta.getColor(R.styleable.MorphingBadgeView_badgeColor, defaultColor)
            ta.recycle()
        } else {
            paint.color = defaultColor
        }
    }

    fun setBadgeColor(@ColorInt color: Int) {
        paint.color = color
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimationIfVisible()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator.cancel()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow) {
            startAnimationIfVisible()
        } else {
            animator.pause()
        }
    }

    private fun startAnimationIfVisible() {
        if (visibility != VISIBLE) return
        if (animator.isPaused) {
            animator.resume()
        } else if (!animator.isStarted) {
            animator.start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val total = morphs.size
        val scaled = morphFraction * total
        val index = scaled.toInt().coerceIn(0, total - 1)
        val localProgress = (scaled - index).coerceIn(0f, 1f)

        // Smooth step inside each segment so every shape dwells briefly before morphing
        val easedProgress = smoothStep(localProgress)

        rawPath.rewind()
        morphs[index].toPath(easedProgress, rawPath)

        val halfSize = min(w, h) * 0.48f
        transformMatrix.reset()
        transformMatrix.setScale(halfSize, halfSize)
        transformMatrix.postTranslate(w / 2f, h / 2f)

        drawPath.set(rawPath)
        drawPath.transform(transformMatrix)
        canvas.drawPath(drawPath, paint)
    }

    private fun smoothStep(t: Float): Float {
        // 25% dwell on shape, 75% smooth morph to next shape
        val adjusted = ((t - 0.15f) / 0.70f).coerceIn(0f, 1f)
        return adjusted * adjusted * (3f - 2f * adjusted)
    }

    private fun normalizeShape(shape: RoundedPolygon): RoundedPolygon {
        return MaterialShapes.normalize(shape, true, UNIT_BOUNDS)
    }

    companion object {
        private val UNIT_BOUNDS = RectF(-1f, -1f, 1f, 1f)
    }
}
