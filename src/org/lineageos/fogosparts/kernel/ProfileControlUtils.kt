/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.content.Context
import androidx.preference.PreferenceManager
import java.io.File
import org.lineageos.fogosparts.FileUtils
import org.lineageos.fogosparts.R

/**
 * Kernel performance & power profiles for SM6375 (Moto G34 / fogos).
 * Writes native KProfiles kp_mode if compiled in the kernel, and applies
 * device-tuned CPU/GPU scaling & bus-split profiles on stock SM6375 kernels.
 */
object ProfileControlUtils {

    const val MODE_DISABLED = 0
    const val MODE_BATTERY = 1
    const val MODE_BALANCED = 2
    const val MODE_PERFORMANCE = 3

    const val PREF_PROFILE_MODE = "kernel_profile_mode"

    private val KP_NODES = listOf(
        "/sys/module/kprofiles/parameters/kp_mode",
        "/sys/kernel/kprofiles/kp_mode",
    )

    private fun findKProfilesNode(): String? = KP_NODES.firstOrNull { File(it).exists() }

    fun getMode(context: Context): Int {
        val kpNode = findKProfilesNode()
        if (kpNode != null) {
            val hwMode = FileUtils.readOneLine(kpNode)?.trim()?.toIntOrNull()
            if (hwMode in MODE_DISABLED..MODE_PERFORMANCE) return hwMode!!
        }
        return PreferenceManager.getDefaultSharedPreferences(context)
            .getInt(PREF_PROFILE_MODE, MODE_DISABLED)
            .coerceIn(MODE_DISABLED, MODE_PERFORMANCE)
    }

    fun setMode(context: Context, mode: Int) {
        val clamped = mode.coerceIn(MODE_DISABLED, MODE_PERFORMANCE)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putInt(PREF_PROFILE_MODE, clamped)
            .apply()

        findKProfilesNode()?.let { node ->
            FileUtils.writeLine(node, clamped.toString())
        }

        applyHardwareProfile(context, clamped)
    }

    fun cycleMode(context: Context): Int {
        val next = (getMode(context) + 1) % 4
        setMode(context, next)
        return next
    }

    fun restoreOnBoot(context: Context) {
        val saved = PreferenceManager.getDefaultSharedPreferences(context)
            .getInt(PREF_PROFILE_MODE, MODE_DISABLED)
            .coerceIn(MODE_DISABLED, MODE_PERFORMANCE)
        if (saved != MODE_DISABLED) {
            findKProfilesNode()?.let { FileUtils.writeLine(it, saved.toString()) }
            applyHardwareProfile(context, saved)
        }
    }

    private fun applyHardwareProfile(context: Context, mode: Int) {
        when (mode) {
            MODE_DISABLED -> {
                KernelControlUtils.resetToDefaults(context)
                GpuControlUtils.resetToDefaults(context)
            }
            MODE_BATTERY -> {
                applyCpuClusterRatio(
                    context = context,
                    cluster = KernelControlUtils.Cluster.LITTLE,
                    minIdxRatio = 0f,
                    maxIdxRatio = 0.65f,
                    preferredGovs = listOf("walt", "schedutil", "powersave"),
                )
                applyCpuClusterRatio(
                    context = context,
                    cluster = KernelControlUtils.Cluster.BIG,
                    minIdxRatio = 0f,
                    maxIdxRatio = 0.55f,
                    preferredGovs = listOf("walt", "schedutil", "powersave"),
                )
                val gpuFreqs = GpuControlUtils.getAvailableFrequenciesHz()
                val gpuMaxIdx = ((gpuFreqs.lastIndex) * 0.55f).toInt().coerceIn(0, gpuFreqs.lastIndex)
                val gpuGovs = GpuControlUtils.getAvailableGovernors()
                val gov = when {
                    "msm-adreno-tz" in gpuGovs -> "msm-adreno-tz"
                    "powersave" in gpuGovs -> "powersave"
                    else -> gpuGovs.first()
                }
                GpuControlUtils.resetMinFreqToDefault(context)
                GpuControlUtils.setMaxFreqHz(context, gpuFreqs[gpuMaxIdx])
                GpuControlUtils.setGovernor(context, gov)
                GpuControlUtils.setBusSplit(context, true)
            }
            MODE_BALANCED -> {
                KernelControlUtils.resetToDefaults(context)
                GpuControlUtils.resetToDefaults(context)
            }
            MODE_PERFORMANCE -> {
                for (core in 1 until KernelControlUtils.TOTAL_CORES) {
                    KernelControlUtils.setCoreOnline(context, core, true)
                }
                applyCpuClusterRatio(
                    context = context,
                    cluster = KernelControlUtils.Cluster.LITTLE,
                    minIdxRatio = 0.25f,
                    maxIdxRatio = 1f,
                    preferredGovs = listOf("walt", "schedutil", "performance"),
                )
                applyCpuClusterRatio(
                    context = context,
                    cluster = KernelControlUtils.Cluster.BIG,
                    minIdxRatio = 0.25f,
                    maxIdxRatio = 1f,
                    preferredGovs = listOf("walt", "schedutil", "performance"),
                )
                val gpuFreqs = GpuControlUtils.getAvailableFrequenciesHz()
                val gpuMinIdx = (gpuFreqs.lastIndex * 0.35f).toInt().coerceIn(0, gpuFreqs.lastIndex)
                val gpuGovs = GpuControlUtils.getAvailableGovernors()
                val gov = when {
                    "msm-adreno-tz" in gpuGovs -> "msm-adreno-tz"
                    "performance" in gpuGovs -> "performance"
                    else -> gpuGovs.first()
                }
                GpuControlUtils.setMaxFreqHz(context, gpuFreqs.last())
                GpuControlUtils.setMinFreqHz(context, gpuFreqs[gpuMinIdx])
                GpuControlUtils.setGovernor(context, gov)
                // PowerHAL disables bus_split during high performance boosts on SM6375
                GpuControlUtils.setBusSplit(context, false)
            }
        }
    }

    private fun applyCpuClusterRatio(
        context: Context,
        cluster: KernelControlUtils.Cluster,
        minIdxRatio: Float,
        maxIdxRatio: Float,
        preferredGovs: List<String>,
    ) {
        val freqs = KernelControlUtils.getAvailableFrequencies(cluster)
        val minIdx = (freqs.lastIndex * minIdxRatio).toInt().coerceIn(0, freqs.lastIndex)
        val maxIdx = (freqs.lastIndex * maxIdxRatio).toInt().coerceIn(minIdx, freqs.lastIndex)
        val availGovs = KernelControlUtils.getAvailableGovernors(cluster)
        val gov = preferredGovs.firstOrNull { it in availGovs } ?: availGovs.first()

        KernelControlUtils.setMaxFreq(context, cluster, freqs[maxIdx])
        KernelControlUtils.setMinFreq(context, cluster, freqs[minIdx])
        KernelControlUtils.setGovernor(context, cluster, gov)
    }

    fun getTitleRes(mode: Int): Int = when (mode) {
        MODE_BATTERY -> R.string.profile_battery_title
        MODE_BALANCED -> R.string.profile_balanced_title
        MODE_PERFORMANCE -> R.string.profile_performance_title
        else -> R.string.profile_disabled_title
    }

    fun getDescRes(mode: Int): Int = when (mode) {
        MODE_BATTERY -> R.string.profile_battery_desc
        MODE_BALANCED -> R.string.profile_balanced_desc
        MODE_PERFORMANCE -> R.string.profile_performance_desc
        else -> R.string.profile_disabled_desc
    }
}
