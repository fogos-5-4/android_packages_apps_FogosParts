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
import java.util.Locale
import org.lineageos.fogosparts.R

class GpuManagerFragment : Fragment() {

    private val handler = Handler(Looper.getMainLooper())
    private var isUpdatingUi = false

    private lateinit var modelText: TextView
    private lateinit var telemetryGraph: LiveTelemetryGraphView
    private lateinit var graphClockText: TextView
    private lateinit var graphTempText: TextView
    private lateinit var statFreq: TextView
    private lateinit var statLoad: TextView
    private lateinit var statTemp: TextView
    private lateinit var statThermal: TextView

    private lateinit var valueMinFreq: TextView
    private lateinit var valueMaxFreq: TextView
    private lateinit var valueGovernor: TextView
    private lateinit var summaryBusSplit: TextView
    private lateinit var btnBusSplitDefault: ImageButton
    private lateinit var busSplitSwitch: MaterialSwitch
    private lateinit var bootSwitch: MaterialSwitch

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshStatusAndSettings()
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

        modelText = view.findViewById(R.id.gpu_model_text)
        telemetryGraph = view.findViewById(R.id.gpu_telemetry_graph)
        graphClockText = view.findViewById(R.id.gpu_graph_clock_text)
        graphTempText = view.findViewById(R.id.gpu_graph_temp_text)
        statFreq = view.findViewById(R.id.gpu_stat_freq_value)

        val freqs = GpuControlUtils.getAvailableFrequenciesHz()
        val minMhz = (freqs.first() / 1_000_000L).toFloat()
        val maxMhz = (freqs.last() / 1_000_000L).toFloat()
        telemetryGraph.setClockRange(minMhz, maxMhz)
        telemetryGraph.setTempRange(25f, 85f)
        statLoad = view.findViewById(R.id.gpu_stat_load_value)
        statTemp = view.findViewById(R.id.gpu_stat_temp_value)
        statThermal = view.findViewById(R.id.gpu_stat_thermal_value)

        valueMinFreq = view.findViewById(R.id.value_gpu_min_freq)
        valueMaxFreq = view.findViewById(R.id.value_gpu_max_freq)
        valueGovernor = view.findViewById(R.id.value_gpu_governor)
        summaryBusSplit = view.findViewById(R.id.summary_gpu_bus_split)
        btnBusSplitDefault = view.findViewById(R.id.btn_gpu_bus_split_default)
        busSplitSwitch = view.findViewById(R.id.switch_gpu_bus_split)
        bootSwitch = view.findViewById(R.id.gpu_boot_switch)

        btnBusSplitDefault.setOnClickListener { btn ->
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            GpuControlUtils.resetBusSplitToDefault(requireContext())
            refreshStatusAndSettings()
        }

        view.findViewById<View>(R.id.row_gpu_min_freq).setOnClickListener { showFrequencyPicker(isMin = true) }
        view.findViewById<View>(R.id.row_gpu_max_freq).setOnClickListener { showFrequencyPicker(isMin = false) }
        view.findViewById<View>(R.id.row_gpu_governor).setOnClickListener { showGovernorPicker() }

        view.findViewById<View>(R.id.row_gpu_bus_split).setOnClickListener {
            busSplitSwitch.isChecked = !busSplitSwitch.isChecked
        }
        busSplitSwitch.setOnCheckedChangeListener { _, checked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            busSplitSwitch.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val ok = GpuControlUtils.setBusSplit(requireContext(), checked)
            if (!ok) {
                Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
            }
            refreshStatusAndSettings()
        }

        view.findViewById<View>(R.id.gpu_boot_card).setOnClickListener {
            bootSwitch.isChecked = !bootSwitch.isChecked
        }
        bootSwitch.setOnCheckedChangeListener { _, checked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            bootSwitch.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            GpuControlUtils.setApplyOnBoot(requireContext(), checked)
        }

        view.findViewById<MaterialButton>(R.id.btn_gpu_reset).setOnClickListener { btn ->
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            GpuControlUtils.resetToDefaults(requireContext())
            refreshStatusAndSettings()
            Toast.makeText(requireContext(), R.string.gpu_reset_done, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatusAndSettings()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun refreshStatusAndSettings() {
        val ctx = context ?: return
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

        valueMinFreq.text = GpuControlUtils.formatFreqMhz(GpuControlUtils.getMinFreqHz())
        valueMaxFreq.text = GpuControlUtils.formatFreqMhz(GpuControlUtils.getMaxFreqHz())
        valueGovernor.text = GpuControlUtils.getGovernor()

        val busSplitOn = GpuControlUtils.isBusSplitEnabled()
        val busSplitLocked = GpuControlUtils.hasCustomBusSplit(ctx)
        summaryBusSplit.setText(
            when {
                !busSplitLocked -> R.string.gpu_bus_split_summary_default
                busSplitOn -> R.string.gpu_bus_split_summary_on
                else -> R.string.gpu_bus_split_summary_off
            }
        )
        btnBusSplitDefault.visibility = if (busSplitLocked) View.VISIBLE else View.GONE

        isUpdatingUi = true
        busSplitSwitch.isChecked = busSplitOn
        bootSwitch.isChecked = GpuControlUtils.isApplyOnBoot(ctx)
        isUpdatingUi = false
    }

    private fun showFrequencyPicker(isMin: Boolean) {
        val ctx = requireContext()
        val freqs = GpuControlUtils.getAvailableFrequenciesHz()
        val hwDefault = if (isMin) freqs.first() else freqs.last()
        val current = if (isMin) GpuControlUtils.getMinFreqHz() else GpuControlUtils.getMaxFreqHz()
        val isCustom = if (isMin) {
            GpuControlUtils.hasCustomMinFreq(ctx)
        } else {
            GpuControlUtils.hasCustomMaxFreq(ctx)
        }

        val defaultLabel = getString(
            R.string.kernel_default_freq_fmt,
            GpuControlUtils.formatFreqMhz(hwDefault),
        )
        val labels = (listOf(defaultLabel) + freqs.map { GpuControlUtils.formatFreqMhz(it) }).toTypedArray()
        val checkedIdx = if (!isCustom && current == hwDefault) {
            0
        } else {
            freqs.indexOf(current).let { if (it >= 0) it + 1 else 0 }
        }

        AlertDialog.Builder(ctx)
            .setTitle(if (isMin) R.string.kernel_select_min_freq else R.string.kernel_select_max_freq)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                val ok = if (which == 0) {
                    if (isMin) {
                        GpuControlUtils.resetMinFreqToDefault(ctx)
                    } else {
                        GpuControlUtils.resetMaxFreqToDefault(ctx)
                    }
                } else {
                    val chosen = freqs[which - 1]
                    if (isMin) {
                        GpuControlUtils.setMinFreqHz(ctx, chosen)
                    } else {
                        GpuControlUtils.setMaxFreqHz(ctx, chosen)
                    }
                }
                if (!ok) {
                    Toast.makeText(ctx, R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                refreshStatusAndSettings()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showGovernorPicker() {
        val govs = GpuControlUtils.getAvailableGovernors()
        val current = GpuControlUtils.getGovernor()
        val labels = govs.toTypedArray()
        val checkedIdx = govs.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.kernel_select_governor)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                val ok = GpuControlUtils.setGovernor(requireContext(), govs[which])
                if (!ok) {
                    Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                refreshStatusAndSettings()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 1200L
    }
}
