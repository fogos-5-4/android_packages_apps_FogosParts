/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import java.util.Locale
import org.lineageos.fogosparts.R
import org.lineageos.fogosparts.UiUtils

/**
 * Axion-style CPU Kernel Manager for SM6375 (Moto G34 / fogos):
 * - Live scrolling Clock & Temperature graph with CPU (0-5) / CPU (6, 7) tabs
 * - CPU (0-5) and CPU (6, 7): Minimum/Maximum Frequency sliders + CPU governor radio dialog
 * - System / Manual indicator pill per cluster (System = PowerHAL manages automatically)
 * - Core Control link + Reset to defaults button (unlocks PowerHAL and clears Settings.Secure)
 *
 * Sliders always show the user's configured target from Settings.Secure (never overwritten by
 * periodic live polling). Only the live graph and clock/temp text update every 1.2s.
 */
class KernelManagerFragment : Fragment() {

    private data class CpuClusterViews(
        val cluster: KernelControlUtils.Cluster,
        val freqs: List<Int>,
        val modePill: TextView,
        val minValue: TextView,
        val minSlider: Slider,
        val minFloor: TextView,
        val minCeil: TextView,
        val maxValue: TextView,
        val maxSlider: Slider,
        val maxFloor: TextView,
        val maxCeil: TextView,
        val govRow: View,
        val govValue: TextView,
    )

    private val handler = Handler(Looper.getMainLooper())
    private var graphCluster = KernelControlUtils.Cluster.LITTLE
    private var isUpdatingUi = false

    private val clockHistory = mapOf(
        KernelControlUtils.Cluster.LITTLE to ArrayList<Float>(),
        KernelControlUtils.Cluster.BIG to ArrayList<Float>(),
    )
    private val tempHistory = mapOf(
        KernelControlUtils.Cluster.LITTLE to ArrayList<Float>(),
        KernelControlUtils.Cluster.BIG to ArrayList<Float>(),
    )

    private lateinit var telemetryGraph: LiveTelemetryGraphView
    private lateinit var graphClockText: TextView
    private lateinit var graphTempText: TextView
    private lateinit var graphTabLittle: TextView
    private lateinit var graphTabBig: TextView
    private lateinit var graphTabs: List<TextView>

    private lateinit var littleViews: CpuClusterViews
    private lateinit var bigViews: CpuClusterViews
    private lateinit var valueCoreControl: TextView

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
    ): View = inflater.inflate(R.layout.fragment_kernel_manager, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        telemetryGraph = view.findViewById(R.id.cpu_telemetry_graph)
        graphClockText = view.findViewById(R.id.cpu_graph_clock_text)
        graphTempText = view.findViewById(R.id.cpu_graph_temp_text)
        graphTabLittle = view.findViewById(R.id.graph_tab_little)
        graphTabBig = view.findViewById(R.id.graph_tab_big)
        graphTabs = listOf(graphTabLittle, graphTabBig)

        littleViews = CpuClusterViews(
            cluster = KernelControlUtils.Cluster.LITTLE,
            freqs = KernelControlUtils.getAvailableFrequencies(KernelControlUtils.Cluster.LITTLE),
            modePill = view.findViewById(R.id.pill_little_mode),
            minValue = view.findViewById(R.id.value_little_min_freq),
            minSlider = view.findViewById(R.id.slider_little_min_freq),
            minFloor = view.findViewById(R.id.label_little_min_floor),
            minCeil = view.findViewById(R.id.label_little_min_ceil),
            maxValue = view.findViewById(R.id.value_little_max_freq),
            maxSlider = view.findViewById(R.id.slider_little_max_freq),
            maxFloor = view.findViewById(R.id.label_little_max_floor),
            maxCeil = view.findViewById(R.id.label_little_max_ceil),
            govRow = view.findViewById(R.id.row_little_governor),
            govValue = view.findViewById(R.id.value_little_governor),
        )
        bigViews = CpuClusterViews(
            cluster = KernelControlUtils.Cluster.BIG,
            freqs = KernelControlUtils.getAvailableFrequencies(KernelControlUtils.Cluster.BIG),
            modePill = view.findViewById(R.id.pill_big_mode),
            minValue = view.findViewById(R.id.value_big_min_freq),
            minSlider = view.findViewById(R.id.slider_big_min_freq),
            minFloor = view.findViewById(R.id.label_big_min_floor),
            minCeil = view.findViewById(R.id.label_big_min_ceil),
            maxValue = view.findViewById(R.id.value_big_max_freq),
            maxSlider = view.findViewById(R.id.slider_big_max_freq),
            maxFloor = view.findViewById(R.id.label_big_max_floor),
            maxCeil = view.findViewById(R.id.label_big_max_ceil),
            govRow = view.findViewById(R.id.row_big_governor),
            govValue = view.findViewById(R.id.value_big_governor),
        )
        valueCoreControl = view.findViewById(R.id.value_core_control)

        configureCpuCluster(littleViews)
        configureCpuCluster(bigViews)

        graphTabLittle.setOnClickListener { selectGraphCluster(KernelControlUtils.Cluster.LITTLE) }
        graphTabBig.setOnClickListener { selectGraphCluster(KernelControlUtils.Cluster.BIG) }

        view.findViewById<View>(R.id.row_core_control).setOnClickListener {
            startActivity(Intent(requireContext(), CoreControlActivity::class.java))
        }

        view.findViewById<MaterialButton>(R.id.btn_kernel_reset).setOnClickListener { btn ->
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            KernelControlUtils.resetToDefaults(requireContext())
            syncAllControls()
            refreshLiveTelemetry()
            Toast.makeText(requireContext(), R.string.kernel_reset_done, Toast.LENGTH_SHORT).show()
        }

        updateGraphTabs()
        syncGraphRangeAndSeries()
        syncAllControls()
        refreshLiveTelemetry()
    }

    override fun onResume() {
        super.onResume()
        syncAllControls()
        refreshLiveTelemetry()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun selectGraphCluster(cluster: KernelControlUtils.Cluster) {
        if (graphCluster == cluster) return
        graphCluster = cluster
        telemetryGraph.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        updateGraphTabs()
        syncGraphRangeAndSeries()
        refreshLiveTelemetry()
    }

    private fun updateGraphTabs() {
        val activeTab = if (graphCluster == KernelControlUtils.Cluster.LITTLE) {
            graphTabLittle
        } else {
            graphTabBig
        }
        UiUtils.updatePresetPills(graphTabs, activeTab)
    }

    private fun syncGraphRangeAndSeries() {
        telemetryGraph.setClockRange(
            KernelControlUtils.getHardwareMinFreq(graphCluster).toFloat(),
            KernelControlUtils.getHardwareMaxFreq(graphCluster).toFloat(),
        )
        telemetryGraph.setTempRange(25f, 85f)
        telemetryGraph.setSeries(
            clockHistory.getValue(graphCluster),
            tempHistory.getValue(graphCluster),
        )
    }

    private fun configureDiscreteSlider(slider: Slider, count: Int) {
        UiUtils.configureExpressiveSlider(slider, showTicks = false)
        val maxIdx = (count - 1).coerceAtLeast(1)
        slider.valueFrom = 0f
        slider.valueTo = maxIdx.toFloat()
        slider.stepSize = 1f
        slider.isEnabled = count > 1
    }

    private fun configureCpuCluster(views: CpuClusterViews) {
        val freqs = views.freqs
        val floorText = KernelControlUtils.formatFreqMhz(freqs.first())
        val ceilText = KernelControlUtils.formatFreqMhz(freqs.last())
        views.minFloor.text = floorText
        views.minCeil.text = ceilText
        views.maxFloor.text = floorText
        views.maxCeil.text = ceilText

        configureDiscreteSlider(views.minSlider, freqs.size)
        configureDiscreteSlider(views.maxSlider, freqs.size)

        views.minSlider.addOnChangeListener { slider, value, fromUser ->
            if (!fromUser || isUpdatingUi) return@addOnChangeListener
            UiUtils.performTickHaptic(slider)
            val idx = value.toInt().coerceIn(0, freqs.lastIndex)
            views.minValue.text = KernelControlUtils.formatFreqMhz(freqs[idx])
        }
        views.minSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                val idx = slider.value.toInt().coerceIn(0, freqs.lastIndex)
                val ok = KernelControlUtils.setMinFreq(requireContext(), views.cluster, freqs[idx])
                if (!ok) {
                    Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                syncCpuClusterUi(views)
            }
        })

        views.maxSlider.addOnChangeListener { slider, value, fromUser ->
            if (!fromUser || isUpdatingUi) return@addOnChangeListener
            UiUtils.performTickHaptic(slider)
            val idx = value.toInt().coerceIn(0, freqs.lastIndex)
            views.maxValue.text = KernelControlUtils.formatFreqMhz(freqs[idx])
        }
        views.maxSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                val idx = slider.value.toInt().coerceIn(0, freqs.lastIndex)
                val ok = KernelControlUtils.setMaxFreq(requireContext(), views.cluster, freqs[idx])
                if (!ok) {
                    Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                syncCpuClusterUi(views)
            }
        })

        views.govRow.setOnClickListener { showCpuGovernorPicker(views) }
    }

    private fun syncAllControls() {
        syncCpuClusterUi(littleViews)
        syncCpuClusterUi(bigViews)
        valueCoreControl.text = getString(
            R.string.kernel_cores_online_fmt,
            KernelControlUtils.getOnlineCoreCount(),
            KernelControlUtils.TOTAL_CORES,
        )
    }

    private fun syncCpuClusterUi(views: CpuClusterViews) {
        val ctx = context ?: return
        val freqs = views.freqs
        val minFreq = KernelControlUtils.getConfiguredMinFreq(ctx, views.cluster)
        val maxFreq = KernelControlUtils.getConfiguredMaxFreq(ctx, views.cluster)
        val minIdx = nearestIndex(freqs, minFreq)
        val maxIdx = nearestIndex(freqs, maxFreq)
        val isManual = KernelControlUtils.isClusterManual(ctx, views.cluster)

        isUpdatingUi = true
        views.minSlider.value = minIdx.toFloat()
        views.maxSlider.value = maxIdx.toFloat()
        views.minValue.text = KernelControlUtils.formatFreqMhz(freqs[minIdx])
        views.maxValue.text = KernelControlUtils.formatFreqMhz(freqs[maxIdx])
        views.govValue.text = KernelControlUtils.getGovernor(views.cluster)
        views.modePill.setText(if (isManual) R.string.kernel_mode_manual else R.string.kernel_mode_system)
        isUpdatingUi = false
    }

    private fun refreshLiveTelemetry() {
        if (context == null) return

        val littleFreq = KernelControlUtils.getCurrentFreq(KernelControlUtils.Cluster.LITTLE)
        val littleTemp = KernelControlUtils.getCpuTempC(KernelControlUtils.Cluster.LITTLE)
        val bigFreq = KernelControlUtils.getCurrentFreq(KernelControlUtils.Cluster.BIG)
        val bigTemp = KernelControlUtils.getCpuTempC(KernelControlUtils.Cluster.BIG)

        appendSample(KernelControlUtils.Cluster.LITTLE, littleFreq.toFloat(), littleTemp)
        appendSample(KernelControlUtils.Cluster.BIG, bigFreq.toFloat(), bigTemp)

        val (activeFreq, activeTemp) = if (graphCluster == KernelControlUtils.Cluster.LITTLE) {
            littleFreq to littleTemp
        } else {
            bigFreq to bigTemp
        }
        val freqText = KernelControlUtils.formatFreqMhz(activeFreq)
        graphClockText.text = "${getString(R.string.graph_clock_label)} \u2022 $freqText"
        graphTempText.text = if (activeTemp > 0f) {
            String.format(Locale.US, "%s \u2022 %.1f \u00b0C", getString(R.string.graph_temp_label), activeTemp)
        } else {
            "${getString(R.string.graph_temp_label)} \u2022 -- \u00b0C"
        }
        telemetryGraph.pushSample(activeFreq.toFloat(), activeTemp)

        valueCoreControl.text = getString(
            R.string.kernel_cores_online_fmt,
            KernelControlUtils.getOnlineCoreCount(),
            KernelControlUtils.TOTAL_CORES,
        )
    }

    private fun appendSample(cluster: KernelControlUtils.Cluster, clock: Float, temp: Float) {
        val cBuf = clockHistory.getValue(cluster)
        val tBuf = tempHistory.getValue(cluster)
        if (cBuf.size >= LiveTelemetryGraphView.MAX_SAMPLES) cBuf.removeAt(0)
        if (tBuf.size >= LiveTelemetryGraphView.MAX_SAMPLES) tBuf.removeAt(0)
        cBuf.add(clock)
        tBuf.add(temp)
    }

    private fun showCpuGovernorPicker(views: CpuClusterViews) {
        val govs = KernelControlUtils.getAvailableGovernors(views.cluster)
        val current = KernelControlUtils.getGovernor(views.cluster)
        val checkedIdx = govs.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.kernel_governor)
            .setSingleChoiceItems(govs.toTypedArray(), checkedIdx) { dialog, which ->
                val ok = KernelControlUtils.setGovernor(requireContext(), views.cluster, govs[which])
                if (!ok) {
                    Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                syncCpuClusterUi(views)
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun nearestIndex(list: List<Int>, target: Int): Int {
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
