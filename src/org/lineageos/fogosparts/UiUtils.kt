/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts

import android.view.HapticFeedbackConstants
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.android.settingslib.widget.preference.slider.R as SliderR
import com.android.settingslib.widget.theme.R as ThemeR
import com.google.android.material.slider.Slider

/**
 * Shared Material 3 Expressive UI helpers for MotoParts screens.
 */
object UiUtils {

    /**
     * Configures a Material [Slider] to match SettingsLib's Expressive slider geometry
     * (thick segmented track, vertical pill thumb, track gap, and optional tick dots).
     */
    fun configureExpressiveSlider(slider: Slider, showTicks: Boolean) {
        val res = slider.resources
        slider.trackHeight = res.getDimensionPixelSize(SliderR.dimen.settingslib_expressive_slider_track_height)
        slider.trackInsideCornerSize =
            res.getDimensionPixelSize(SliderR.dimen.settingslib_expressive_slider_track_inside_corner_size)
        slider.trackStopIndicatorSize =
            res.getDimensionPixelSize(SliderR.dimen.settingslib_expressive_slider_track_stop_indicator_size)
        slider.thumbWidth = res.getDimensionPixelSize(SliderR.dimen.settingslib_expressive_slider_thumb_width)
        slider.thumbHeight = res.getDimensionPixelSize(SliderR.dimen.settingslib_expressive_slider_thumb_height)
        slider.thumbElevation =
            res.getDimensionPixelSize(SliderR.dimen.settingslib_expressive_slider_thumb_elevation).toFloat()
        slider.thumbStrokeWidth =
            res.getDimensionPixelSize(SliderR.dimen.settingslib_expressive_slider_thumb_stroke_width).toFloat()
        slider.thumbTrackGapSize =
            res.getDimensionPixelSize(SliderR.dimen.settingslib_expressive_slider_thumb_track_gap_size)
        val tickRadius = res.getDimensionPixelSize(SliderR.dimen.settingslib_expressive_slider_tick_radius)
        slider.tickActiveRadius = tickRadius
        slider.tickInactiveRadius = tickRadius
        slider.isTickVisible = showTicks
    }

    fun performTickHaptic(slider: Slider) {
        slider.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /**
     * Updates a row of segmented preset pill [TextView]s, highlighting [selectedView] if non-null.
     */
    fun updatePresetPills(views: List<TextView>, selectedView: TextView?) {
        val ctx = views.firstOrNull()?.context ?: return
        val onPrimary = ContextCompat.getColor(ctx, ThemeR.color.settingslib_materialColorOnPrimary)
        val onSurfaceVariant = ContextCompat.getColor(ctx, ThemeR.color.settingslib_materialColorOnSurfaceVariant)
        for (view in views) {
            val isSelected = view === selectedView
            if (isSelected) {
                view.setBackgroundResource(R.drawable.bg_preset_pill_selected)
                view.setTextColor(onPrimary)
            } else {
                view.background = null
                view.setTextColor(onSurfaceVariant)
            }
        }
    }
}
