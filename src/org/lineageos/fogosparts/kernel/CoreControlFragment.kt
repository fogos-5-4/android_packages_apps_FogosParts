/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.materialswitch.MaterialSwitch
import org.lineageos.fogosparts.R

/**
 * SM6375 Core Control:
 * - Little Cluster: CPU 0-5 (Core 0 stays permanently online)
 * - Big Cluster: CPU 6-7
 */
class CoreControlFragment : Fragment() {

    private data class CoreBinding(
        val coreId: Int,
        val row: View,
        val statusView: TextView,
        val switchView: MaterialSwitch,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val bindings = mutableListOf<CoreBinding>()
    private var isUpdatingUi = false

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshAllCores()
            handler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_core_control, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val littleContainer = view.findViewById<LinearLayout>(R.id.core_little_container)
        val bigContainer = view.findViewById<LinearLayout>(R.id.core_big_container)
        val inflater = LayoutInflater.from(requireContext())

        bindings.clear()
        populateCluster(inflater, littleContainer, KernelControlUtils.Cluster.LITTLE.cores)
        populateCluster(inflater, bigContainer, KernelControlUtils.Cluster.BIG.cores)
    }

    override fun onResume() {
        super.onResume()
        refreshAllCores()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun populateCluster(
        inflater: LayoutInflater,
        container: LinearLayout,
        cores: IntRange,
    ) {
        val list = cores.toList()
        val dp = resources.displayMetrics.density
        list.forEachIndexed { idx, coreId ->
            val row = inflater.inflate(R.layout.item_core_row, container, false)
            val bgRes = when {
                list.size == 1 -> R.drawable.bg_card_single
                idx == 0 -> R.drawable.bg_card_top
                idx == list.lastIndex -> R.drawable.bg_card_bottom
                else -> R.drawable.bg_card_middle
            }
            row.setBackgroundResource(bgRes)
            if (idx > 0) {
                (row.layoutParams as? LinearLayout.LayoutParams)?.topMargin = (2 * dp).toInt()
            }

            val titleView = row.findViewById<TextView>(R.id.core_title)
            val statusView = row.findViewById<TextView>(R.id.core_status)
            val switchView = row.findViewById<MaterialSwitch>(R.id.core_switch)

            titleView.text = getString(R.string.core_name_fmt, coreId)

            if (coreId == 0) {
                row.alpha = 0.55f
                row.isClickable = false
                switchView.isEnabled = false
                switchView.isChecked = true
                statusView.text = getString(R.string.core_always_online)
            } else {
                row.setOnClickListener { switchView.isChecked = !switchView.isChecked }
                switchView.setOnCheckedChangeListener { _, checked ->
                    if (isUpdatingUi) return@setOnCheckedChangeListener
                    switchView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    val ok = KernelControlUtils.setCoreOnline(requireContext(), coreId, checked)
                    if (!ok) {
                        Toast.makeText(requireContext(), R.string.kernel_write_failed, Toast.LENGTH_SHORT).show()
                    }
                    isUpdatingUi = true
                    refreshCore(CoreBinding(coreId, row, statusView, switchView))
                    isUpdatingUi = false
                }
            }

            container.addView(row)
            bindings.add(CoreBinding(coreId, row, statusView, switchView))
        }
    }

    private fun refreshAllCores() {
        isUpdatingUi = true
        for (binding in bindings) {
            refreshCore(binding)
        }
        isUpdatingUi = false
    }

    private fun refreshCore(binding: CoreBinding) {
        if (binding.coreId == 0) {
            val freq = KernelControlUtils.getCoreFreqKhz(0)
            binding.statusView.text = if (freq != null) {
                "${getString(R.string.core_always_online)} \u2022 ${KernelControlUtils.formatFreqKhz(freq)}"
            } else {
                getString(R.string.core_always_online)
            }
            binding.switchView.isChecked = true
            return
        }
        val online = KernelControlUtils.isCoreOnline(binding.coreId)
        binding.switchView.isChecked = online
        binding.statusView.text = if (online) {
            val freq = KernelControlUtils.getCoreFreqKhz(binding.coreId)
            if (freq != null) {
                getString(R.string.core_online_freq_fmt, KernelControlUtils.formatFreqKhz(freq))
            } else {
                getString(R.string.core_online)
            }
        } else {
            getString(R.string.core_offline)
        }
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 1200L
    }
}
