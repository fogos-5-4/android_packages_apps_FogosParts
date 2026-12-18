/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.android.settingslib.widget.theme.R as ThemeR
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Locale
import org.lineageos.fogosparts.R

class KernelManagerFragment : Fragment() {

    private val handler = Handler(Looper.getMainLooper())
    private var selectedCluster = KernelControlUtils.Cluster.LITTLE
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
    private lateinit var liveFreqPill: TextView
    private lateinit var pillLittle: FrameLayout
    private lateinit var pillBig: FrameLayout
    private lateinit var iconLittle: ImageView
    private lateinit var iconBig: ImageView
    private lateinit var labelLittle: TextView
    private lateinit var labelBig: TextView

    private lateinit var valueMinFreq: TextView
    private lateinit var valueMaxFreq: TextView
    private lateinit var valueGovernor: TextView
    private lateinit var valueCoreControl: TextView
    private lateinit var bootCard: View
    private lateinit var bootSwitch: MaterialSwitch

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshValues()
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
        liveFreqPill = view.findViewById(R.id.kernel_cluster_live_pill)
        pillLittle = view.findViewById(R.id.cluster_pill_little)
        pillBig = view.findViewById(R.id.cluster_pill_big)
        iconLittle = view.findViewById(R.id.cluster_icon_little)
        iconBig = view.findViewById(R.id.cluster_icon_big)
        labelLittle = view.findViewById(R.id.cluster_label_little)
        labelBig = view.findViewById(R.id.cluster_label_big)

        valueMinFreq = view.findViewById(R.id.value_min_freq)
        valueMaxFreq = view.findViewById(R.id.value_max_freq)
        valueGovernor = view.findViewById(R.id.value_governor)
        valueCoreControl = view.findViewById(R.id.value_core_control)
        bootCard = view.findViewById(R.id.kernel_boot_card)
        bootSwitch = view.findViewById(R.id.kernel_boot_switch)

        view.findViewById<View>(R.id.cluster_tab_little).setOnClickListener {
            selectCluster(KernelControlUtils.Cluster.LITTLE)
        }
        view.findViewById<View>(R.id.cluster_tab_big).setOnClickListener {
            selectCluster(KernelControlUtils.Cluster.BIG)
        }

        view.findViewById<View>(R.id.row_min_freq).setOnClickListener { showFrequencyPicker(isMin = true) }
        view.findViewById<View>(R.id.row_max_freq).setOnClickListener { showFrequencyPicker(isMin = false) }
        view.findViewById<View>(R.id.row_governor).setOnClickListener { showGovernorPicker() }
        view.findViewById<View>(R.id.row_core_control).setOnClickListener {
            startActivity(Intent(requireContext(), CoreControlActivity::class.java))
        }

        bootCard.setOnClickListener { bootSwitch.isChecked = !bootSwitch.isChecked }
        bootSwitch.setOnCheckedChangeListener { _, checked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            bootSwitch.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            KernelControlUtils.setApplyOnBoot(requireContext(), checked)
        }

        view.findViewById<MaterialButton>(R.id.btn_kernel_reset).setOnClickListener { btn ->
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            KernelControlUtils.resetToDefaults(requireContext())
            refreshValues()
            Toast.makeText(requireContext(), R.string.kernel_reset_done, Toast.LENGTH_SHORT).show()
        }

        updateClusterTabs()
        syncGraphRangeAndSeries()
        refreshValues()
    }

    override fun onResume() {
        super.onResume()
        refreshValues()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun selectCluster(cluster: KernelControlUtils.Cluster) {
        if (selectedCluster == cluster) return
        selectedCluster = cluster
        pillLittle.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        updateClusterTabs()
        syncGraphRangeAndSeries()
        refreshValues()
    }

    private fun syncGraphRangeAndSeries() {
        val hwMin = KernelControlUtils.getHardwareMinFreq(selectedCluster).toFloat()
        val hwMax = KernelControlUtils.getHardwareMaxFreq(selectedCluster).toFloat()
        telemetryGraph.setClockRange(hwMin, hwMax)
        telemetryGraph.setTempRange(25f, 85f)
        telemetryGraph.setSeries(
            clockHistory.getValue(selectedCluster),
            tempHistory.getValue(selectedCluster),
        )
    }

    private fun updateClusterTabs() {
        val ctx = requireContext()
        val onPrimary = ContextCompat.getColor(ctx, ThemeR.color.settingslib_materialColorOnPrimary)
        val onSurface = ContextCompat.getColor(ctx, ThemeR.color.settingslib_materialColorOnSurface)
        val onSurfaceVar = ContextCompat.getColor(ctx, ThemeR.color.settingslib_materialColorOnSurfaceVariant)

        val littleSelected = selectedCluster == KernelControlUtils.Cluster.LITTLE
        pillLittle.setBackgroundResource(
            if (littleSelected) R.drawable.bg_preset_pill_selected else R.drawable.bg_preset_track
        )
        pillBig.setBackgroundResource(
            if (!littleSelected) R.drawable.bg_preset_pill_selected else R.drawable.bg_preset_track
        )
        iconLittle.imageTintList = ColorStateList.valueOf(if (littleSelected) onPrimary else onSurfaceVar)
        iconBig.imageTintList = ColorStateList.valueOf(if (!littleSelected) onPrimary else onSurfaceVar)
        labelLittle.setTextColor(if (littleSelected) onSurface else onSurfaceVar)
        labelBig.setTextColor(if (!littleSelected) onSurface else onSurfaceVar)
    }

    private fun refreshValues() {
        val ctx = context ?: return
        val curFreq = KernelControlUtils.getCurrentFreq(selectedCluster)
        val curTemp = KernelControlUtils.getCpuTempC(selectedCluster)
        val minFreq = KernelControlUtils.getMinFreq(selectedCluster)
        val maxFreq = KernelControlUtils.getMaxFreq(selectedCluster)
        val gov = KernelControlUtils.getGovernor(selectedCluster)
        val onlineCores = KernelControlUtils.getOnlineCoreCount()

        val freqText = KernelControlUtils.formatFreqKhz(curFreq)
        liveFreqPill.text = freqText
        graphClockText.text = "${getString(R.string.graph_clock_label)} \u2022 $freqText"
        graphTempText.text = if (curTemp > 0f) {
            String.format(Locale.US, "%s \u2022 %.1f \u00b0C", getString(R.string.graph_temp_label), curTemp)
        } else {
            "${getString(R.string.graph_temp_label)} \u2022 -- \u00b0C"
        }

        // Sample both clusters so switching tabs shows live history immediately
        for (cluster in KernelControlUtils.Cluster.values()) {
            val f = if (cluster == selectedCluster) curFreq else KernelControlUtils.getCurrentFreq(cluster)
            val t = if (cluster == selectedCluster) curTemp else KernelControlUtils.getCpuTempC(cluster)
            val cBuf = clockHistory.getValue(cluster)
            val tBuf = tempHistory.getValue(cluster)
            if (cBuf.size >= LiveTelemetryGraphView.MAX_SAMPLES) cBuf.removeAt(0)
            if (tBuf.size >= LiveTelemetryGraphView.MAX_SAMPLES) tBuf.removeAt(0)
            cBuf.add(f.toFloat())
            tBuf.add(t)
        }
        telemetryGraph.pushSample(curFreq.toFloat(), curTemp)

        valueMinFreq.text = KernelControlUtils.formatFreqKhz(minFreq)
        valueMaxFreq.text = KernelControlUtils.formatFreqKhz(maxFreq)
        valueGovernor.text = gov
        valueCoreControl.text = getString(
            R.string.kernel_cores_online_fmt,
            onlineCores,
            KernelControlUtils.TOTAL_CORES,
        )

        isUpdatingUi = true
        bootSwitch.isChecked = KernelControlUtils.isApplyOnBoot(ctx)
        isUpdatingUi = false
    }

    private fun showFrequencyPicker(isMin: Boolean) {
        val ctx = requireContext()
        val freqs = KernelControlUtils.getAvailableFrequencies(selectedCluster)
        val hwDefault = if (isMin) {
            KernelControlUtils.getHardwareMinFreq(selectedCluster)
        } else {
            KernelControlUtils.getHardwareMaxFreq(selectedCluster)
        }
        val current = if (isMin) {
            KernelControlUtils.getMinFreq(selectedCluster)
        } else {
            KernelControlUtils.getMaxFreq(selectedCluster)
        }
        val isCustom = if (isMin) {
            KernelControlUtils.hasCustomMinFreq(ctx, selectedCluster)
        } else {
            KernelControlUtils.hasCustomMaxFreq(ctx, selectedCluster)
        }

        val defaultLabel = getString(
            R.string.kernel_default_freq_fmt,
            KernelControlUtils.formatFreqKhz(hwDefault),
        )
        val labels = (listOf(defaultLabel) + freqs.map { KernelControlUtils.formatFreqKhz(it) }).toTypedArray()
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
                        KernelControlUtils.resetMinFreqToDefault(ctx, selectedCluster)
                    } else {
                        KernelControlUtils.resetMaxFreqToDefault(ctx, selectedCluster)
                    }
                } else {
                    val chosen = freqs[which - 1]
                    if (isMin) {
                        KernelControlUtils.setMinFreq(ctx, selectedCluster, chosen)
                    } else {
                        KernelControlUtils.setMaxFreq(ctx, selectedCluster, chosen)
                    }
                }
                if (!ok) {
                    Toast.makeText(ctx, R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                refreshValues()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showGovernorPicker() {
        val govs = KernelControlUtils.getAvailableGovernors(selectedCluster)
        val current = KernelControlUtils.getGovernor(selectedCluster)
        val labels = govs.toTypedArray()
        val checkedIdx = govs.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.kernel_select_governor)
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                val ok = KernelControlUtils.setGovernor(requireContext(), selectedCluster, govs[which])
                if (!ok) {
                    Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                }
                refreshValues()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 1200L
    }
}
