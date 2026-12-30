/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import java.util.Locale
import org.lineageos.fogosparts.R
import org.lineageos.fogosparts.UiUtils

/**
 * Axion-style Adreno 619 GPU Manager:
 * - Live GPU status hero card (model, live Clock & Temp graph, Freq / Load / Temp / Thermal tiles)
 * - GPU Minimum / Maximum Frequency sliders + GPU governor radio dialog
 * - System / Manual indicator pill (System = PowerHAL manages automatically)
 * - Bus Split toggle + Reset to defaults button (unlocks PowerHAL and clears Settings.Secure)
 *
 * Sliders always show the user's configured target from Settings.Secure (never overwritten by
 * periodic live polling). Only the live graph and stat tiles update every 1.2s.
 */
class GpuManagerFragment : Fragment() {

    private val handler = Handler(Looper.getMainLooper())
    private var isUpdatingUi = false

    private lateinit var gpuFreqsHz: List<Long>
    private lateinit var modelText: TextView
    private lateinit var telemetryGraph: LiveTelemetryGraphView
    private lateinit var graphClockText: TextView
    private lateinit var graphTempText: TextView
    private lateinit var statFreq: TextView
    private lateinit var statLoad: TextView
    private lateinit var statTemp: TextView
    private lateinit var statThermal: TextView

    private lateinit var modePill: TextView
    private lateinit var minValue: TextView
    private lateinit var minSlider: Slider
    private lateinit var minFloor: TextView
    private lateinit var minCeil: TextView
    private lateinit var maxValue: TextView
    private lateinit var maxSlider: Slider
    private lateinit var maxFloor: TextView
    private lateinit var maxCeil: TextView
    private lateinit var govRow: View
    private lateinit var govValue: TextView

    private lateinit var summaryBusSplit: TextView
    private lateinit var btnBusSplitDefault: ImageButton
    private lateinit var busSplitSwitch: MaterialSwitch

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshLiveTelemetry()
            handler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_gpu_manager, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        gpuFreqsHz = GpuControlUtils.getAvailableFrequenciesHz()

        modelText = view.findViewById(R.id.gpu_model_text)
        telemetryGraph = view.findViewById(R.id.gpu_telemetry_graph)
        graphClockText = view.findViewById(R.id.gpu_graph_clock_text)
        graphTempText = view.findViewById(R.id.gpu_graph_temp_text)
        statFreq = view.findViewById(R.id.gpu_stat_freq_value)
        statLoad = view.findViewById(R.id.gpu_stat_load_value)
        statTemp = view.findViewById(R.id.gpu_stat_temp_value)
        statThermal = view.findViewById(R.id.gpu_stat_thermal_value)

        modePill = view.findViewById(R.id.pill_gpu_mode)
        minValue = view.findViewById(R.id.value_gpu_min_freq)
        minSlider = view.findViewById(R.id.slider_gpu_min_freq)
        minFloor = view.findViewById(R.id.label_gpu_min_floor)
        minCeil = view.findViewById(R.id.label_gpu_min_ceil)
        maxValue = view.findViewById(R.id.value_gpu_max_freq)
        maxSlider = view.findViewById(R.id.slider_gpu_max_freq)
        maxFloor = view.findViewById(R.id.label_gpu_max_floor)
        maxCeil = view.findViewById(R.id.label_gpu_max_ceil)
        govRow = view.findViewById(R.id.row_gpu_governor)
        govValue = view.findViewById(R.id.value_gpu_governor)

        summaryBusSplit = view.findViewById(R.id.summary_gpu_bus_split)
        btnBusSplitDefault = view.findViewById(R.id.btn_gpu_bus_split_default)
        busSplitSwitch = view.findViewById(R.id.switch_gpu_bus_split)

        val minMhz = (gpuFreqsHz.first() / 1_000_000L).toFloat()
        val maxMhz = (gpuFreqsHz.last() / 1_000_000L).toFloat()
        telemetryGraph.setClockRange(minMhz, maxMhz)
        telemetryGraph.setTempRange(25f, 85f)

        val floorText = GpuControlUtils.formatFreqMhz(gpuFreqsHz.first())
        val ceilText = GpuControlUtils.formatFreqMhz(gpuFreqsHz.last())
        minFloor.text = floorText
        minCeil.text = ceilText
        maxFloor.text = floorText
        maxCeil.text = ceilText

        configureDiscreteSlider(minSlider, gpuFreqsHz.size)
        configureDiscreteSlider(maxSlider, gpuFreqsHz.size)

        minSlider.addOnChangeListener { slider, value, fromUser ->
            if (!fromUser || isUpdatingUi) return@addOnChangeListener
            UiUtils.performTickHaptic(slider)
            val idx = value.toInt().coerceIn(0, gpuFreqsHz.lastIndex)
            minValue.text = GpuControlUtils.formatFreqMhz(gpuFreqsHz[idx])
        }
        minSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                val idx = slider.value.toInt().coerceIn(0, gpuFreqsHz.lastIndex)
                val ok = GpuControlUtils.setMinFreqHz(requireContext(), gpuFreqsHz[idx])
                if (!ok) {
                    Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                syncGpuControls()
            }
        })

        maxSlider.addOnChangeListener { slider, value, fromUser ->
            if (!fromUser || isUpdatingUi) return@addOnChangeListener
            UiUtils.performTickHaptic(slider)
            val idx = value.toInt().coerceIn(0, gpuFreqsHz.lastIndex)
            maxValue.text = GpuControlUtils.formatFreqMhz(gpuFreqsHz[idx])
        }
        maxSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                val idx = slider.value.toInt().coerceIn(0, gpuFreqsHz.lastIndex)
                val ok = GpuControlUtils.setMaxFreqHz(requireContext(), gpuFreqsHz[idx])
                if (!ok) {
                    Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                syncGpuControls()
            }
        })

        govRow.setOnClickListener { showGovernorPicker() }

        btnBusSplitDefault.setOnClickListener { btn ->
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            GpuControlUtils.resetBusSplitToDefault(requireContext())
            syncGpuControls()
        }

        view.findViewById<View>(R.id.row_gpu_bus_split).setOnClickListener {
            busSplitSwitch.toggle()
        }
        busSplitSwitch.setOnCheckedChangeListener { _, checked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            busSplitSwitch.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val ok = GpuControlUtils.setBusSplit(requireContext(), checked)
            if (!ok) {
                Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
            }
            syncGpuControls()
        }

        view.findViewById<MaterialButton>(R.id.btn_gpu_reset).setOnClickListener { btn ->
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            GpuControlUtils.resetToDefaults(requireContext())
            syncGpuControls()
            refreshLiveTelemetry()
            Toast.makeText(requireContext(), R.string.gpu_reset_done, Toast.LENGTH_SHORT).show()
        }

        syncGpuControls()
        refreshLiveTelemetry()
    }

    override fun onResume() {
        super.onResume()
        syncGpuControls()
        refreshLiveTelemetry()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun configureDiscreteSlider(slider: Slider, count: Int) {
        UiUtils.configureExpressiveSlider(slider, showTicks = false)
        val maxIdx = (count - 1).coerceAtLeast(1)
        slider.valueFrom = 0f
        slider.valueTo = maxIdx.toFloat()
        slider.stepSize = 1f
        slider.isEnabled = count > 1
    }

    private fun syncGpuControls() {
        val ctx = context ?: return
        val minHz = GpuControlUtils.getConfiguredMinFreqHz(ctx)
        val maxHz = GpuControlUtils.getConfiguredMaxFreqHz(ctx)
        val minIdx = nearestIndex(gpuFreqsHz, minHz)
        val maxIdx = nearestIndex(gpuFreqsHz, maxHz)
        val isManual = GpuControlUtils.isGpuManual(ctx)

        val busSplitOn = GpuControlUtils.isBusSplitEnabled()
        val busSplitLocked = GpuControlUtils.hasCustomBusSplit(ctx)
        summaryBusSplit.setText(
            when {
                !busSplitLocked -> R.string.gpu_bus_split_summary_default
                busSplitOn -> R.string.gpu_bus_split_summary_on
                else -> R.string.gpu_bus_split_summary_off
            },
        )
        btnBusSplitDefault.visibility = if (busSplitLocked) View.VISIBLE else View.GONE

        isUpdatingUi = true
        minSlider.value = minIdx.toFloat()
        maxSlider.value = maxIdx.toFloat()
        minValue.text = GpuControlUtils.formatFreqMhz(gpuFreqsHz[minIdx])
        maxValue.text = GpuControlUtils.formatFreqMhz(gpuFreqsHz[maxIdx])
        govValue.text = GpuControlUtils.getGovernor()
        modePill.setText(if (isManual) R.string.kernel_mode_manual else R.string.kernel_mode_system)
        busSplitSwitch.isChecked = busSplitOn
        isUpdatingUi = false
    }

    private fun refreshLiveTelemetry() {
        if (context == null) return
        val status = GpuControlUtils.getLiveStatus()
        modelText.text = status.model
        statFreq.text = String.format(Locale.US, "%d MHz", status.freqMhz)
        statLoad.text = String.format(Locale.US, "%d%%", status.loadPct)
        statTemp.text = String.format(Locale.US, "%.1f \u00b0C", status.tempC)
        statThermal.text = getString(R.string.gpu_stat_thermal_fmt, status.thermalLevel)
        graphClockText.text = String.format(Locale.US, "%s \u2022 %d MHz", getString(R.string.graph_clock_label), status.freqMhz)
        graphTempText.text = if (status.tempC > 0f) {
            String.format(Locale.US, "%s \u2022 %.1f \u00b0C", getString(R.string.graph_temp_label), status.tempC)
        } else {
            "${getString(R.string.graph_temp_label)} \u2022 -- \u00b0C"
        }
        telemetryGraph.pushSample(status.freqMhz.toFloat(), status.tempC)
    }

    private fun showGovernorPicker() {
        val govs = GpuControlUtils.getAvailableGovernors()
        val current = GpuControlUtils.getGovernor()
        val checkedIdx = govs.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.gpu_governor)
            .setSingleChoiceItems(govs.toTypedArray(), checkedIdx) { dialog, which ->
                val ok = GpuControlUtils.setGovernor(requireContext(), govs[which])
                if (!ok) {
                    Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                syncGpuControls()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun nearestIndex(list: List<Long>, target: Long): Int {
        if (list.isEmpty()) return 0
        var best = 0
        var bestDiff = kotlin.math.abs(list[0] - target)
        for (i in 1 until list.size) {
            val diff = kotlin.math.abs(list[i] - target)
            if (diff < bestDiff) {
                bestDiff = diff
                best = i
            }
        }
        return best
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 1200L
    }
}
