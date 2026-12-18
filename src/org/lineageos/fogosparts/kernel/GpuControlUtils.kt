/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.content.Context
import androidx.preference.PreferenceManager
import java.io.File
import java.util.Locale
import org.lineageos.fogosparts.FileUtils

/**
 * Adreno 619 (5900000.qcom,kgsl-3d0) GPU status, frequency scaling, governor & bus split control.
 */
object GpuControlUtils {

    private const val KGSL_DIR = "/sys/class/kgsl/kgsl-3d0"
    private const val NODE_MODEL = "$KGSL_DIR/gpu_model"
    private const val NODE_CUR_CLK = "$KGSL_DIR/gpuclk"
    private const val NODE_BUSY_PCT = "$KGSL_DIR/gpu_busy_percentage"
    private const val NODE_GPUBUSY = "$KGSL_DIR/gpubusy"
    private const val NODE_TEMP = "$KGSL_DIR/temp"
    private const val NODE_THERMAL_PWRLEVEL = "$KGSL_DIR/thermal_pwrlevel"
    private const val NODE_AVAIL_FREQS = "$KGSL_DIR/gpu_available_frequencies"
    private const val NODE_DEVFREQ_AVAIL_FREQS = "$KGSL_DIR/devfreq/available_frequencies"
    private const val NODE_DEVFREQ_CUR_FREQ = "$KGSL_DIR/devfreq/cur_freq"
    private const val NODE_MIN_FREQ = "$KGSL_DIR/devfreq/min_freq"
    private const val NODE_MAX_FREQ = "$KGSL_DIR/devfreq/max_freq"
    private const val NODE_MIN_CLK_MHZ = "$KGSL_DIR/min_clock_mhz"
    private const val NODE_MAX_CLK_MHZ = "$KGSL_DIR/max_clock_mhz"
    private const val NODE_GOV = "$KGSL_DIR/devfreq/governor"
    private const val NODE_AVAIL_GOVS = "$KGSL_DIR/devfreq/available_governors"
    private const val NODE_BUS_SPLIT = "$KGSL_DIR/bus_split"

    const val PREF_GPU_APPLY_ON_BOOT = "kernel_gpu_apply_on_boot"
    private const val PREF_GPU_MIN_FREQ_HZ = "kernel_gpu_min_freq_hz"
    private const val PREF_GPU_MAX_FREQ_HZ = "kernel_gpu_max_freq_hz"
    private const val PREF_GPU_GOV = "kernel_gpu_governor"
    private const val PREF_GPU_BUS_SPLIT = "kernel_gpu_bus_split"

    // Standard SM6375 / fogos-gpu.dtsi frequency ladder (Hz)
    private val FALLBACK_FREQS_HZ = listOf(
        266_000_000L,
        390_000_000L,
        490_000_000L,
        650_000_000L,
        770_000_000L,
        840_000_000L,
    )
    private val FALLBACK_GOVS = listOf("msm-adreno-tz", "performance", "powersave", "simple_ondemand")

    data class LiveStatus(
        val model: String,
        val freqMhz: Int,
        val loadPct: Int,
        val tempC: Float,
        val thermalLevel: Int,
    )

    fun isAvailable(): Boolean = File(KGSL_DIR).exists()

    fun getGpuModel(): String {
        return FileUtils.readOneLine(NODE_MODEL)?.trim()?.takeIf { it.isNotEmpty() } ?: "Adreno 619"
    }

    fun getLiveStatus(): LiveStatus {
        val model = getGpuModel()
        val freqHz = FileUtils.readOneLine(NODE_CUR_CLK)?.trim()?.toLongOrNull()
            ?: FileUtils.readOneLine(NODE_DEVFREQ_CUR_FREQ)?.trim()?.toLongOrNull()
            ?: getMinFreqHz()
        val freqMhz = (freqHz / 1_000_000L).toInt()

        val loadPct = readBusyPercentage()

        val rawTemp = FileUtils.readOneLine(NODE_TEMP)?.trim()?.toFloatOrNull() ?: 0f
        val tempC = when {
            rawTemp > 1000f -> rawTemp / 1000f
            rawTemp > 200f -> rawTemp / 10f
            else -> rawTemp
        }

        val thermalLevel = FileUtils.readOneLine(NODE_THERMAL_PWRLEVEL)?.trim()?.toIntOrNull() ?: 0
        return LiveStatus(model, freqMhz, loadPct, tempC, thermalLevel)
    }

    private fun readBusyPercentage(): Int {
        val pctRaw = FileUtils.readOneLine(NODE_BUSY_PCT)?.trim()
        if (!pctRaw.isNullOrEmpty()) {
            val num = pctRaw.replace("%", "").trim().toIntOrNull()
            if (num != null) return num.coerceIn(0, 100)
        }
        val busyRaw = FileUtils.readOneLine(NODE_GPUBUSY)?.trim()?.split(Regex("\\s+"))
        if (busyRaw != null && busyRaw.size >= 2) {
            val busy = busyRaw[0].toLongOrNull() ?: 0L
            val total = busyRaw[1].toLongOrNull() ?: 0L
            if (total > 0L) return ((busy * 100L) / total).toInt().coerceIn(0, 100)
        }
        return 0
    }

    fun getAvailableFrequenciesHz(): List<Long> {
        val raw = FileUtils.readOneLine(NODE_AVAIL_FREQS)
            ?: FileUtils.readOneLine(NODE_DEVFREQ_AVAIL_FREQS)
        val parsed = raw?.trim()
            ?.split(Regex("\\s+"))
            ?.mapNotNull { it.toLongOrNull() }
            ?.filter { it > 0L }
            ?.distinct()
            ?.sorted()
            .orEmpty()
        return parsed.ifEmpty { FALLBACK_FREQS_HZ }
    }

    fun getAvailableGovernors(): List<String> {
        val raw = FileUtils.readOneLine(NODE_AVAIL_GOVS)
        val parsed = raw?.trim()
            ?.split(Regex("\\s+"))
            ?.filter { it.isNotBlank() }
            ?.distinct()
            .orEmpty()
        return parsed.ifEmpty { FALLBACK_GOVS }
    }

    fun getMinFreqHz(): Long {
        val freqs = getAvailableFrequenciesHz()
        val devfreqMin = FileUtils.readOneLine(NODE_MIN_FREQ)?.trim()?.toLongOrNull() ?: 0L
        val mhzMin = (FileUtils.readOneLine(NODE_MIN_CLK_MHZ)?.trim()?.toLongOrNull() ?: 0L) * 1_000_000L
        val effective = maxOf(devfreqMin, mhzMin)
        if (effective <= 0L) return freqs.first()
        return freqs.minByOrNull { kotlin.math.abs(it - effective) }
            ?.takeIf { kotlin.math.abs(it - effective) <= 1_000_000L }
            ?: effective
    }

    fun getMaxFreqHz(): Long {
        val freqs = getAvailableFrequenciesHz()
        val devfreqMax = FileUtils.readOneLine(NODE_MAX_FREQ)?.trim()?.toLongOrNull()
            ?.takeIf { it > 0L } ?: Long.MAX_VALUE
        val mhzMax = FileUtils.readOneLine(NODE_MAX_CLK_MHZ)?.trim()?.toLongOrNull()
            ?.takeIf { it > 0L }?.let { it * 1_000_000L } ?: Long.MAX_VALUE
        val effective = minOf(devfreqMax, mhzMax)
        if (effective == Long.MAX_VALUE) return freqs.last()
        return freqs.minByOrNull { kotlin.math.abs(it - effective) }
            ?.takeIf { kotlin.math.abs(it - effective) <= 1_000_000L }
            ?: effective
    }

    fun getGovernor(): String {
        return FileUtils.readOneLine(NODE_GOV)?.trim()?.takeIf { it.isNotEmpty() } ?: "msm-adreno-tz"
    }

    fun isBusSplitEnabled(): Boolean {
        return FileUtils.readOneLine(NODE_BUS_SPLIT)?.trim() != "0"
    }

    private const val POWERHAL_NODE_MIN = "GPUMinFreq"
    private const val POWERHAL_NODE_MAX = "GPUMaxFreq"
    private const val POWERHAL_NODE_BUS_SPLIT = "GPUBusSplit"

    fun setMinFreqHz(context: Context, freqHz: Long): Boolean {
        val curMax = getMaxFreqHz()
        if (freqHz > curMax) {
            setMaxFreqHz(context, freqHz)
        }
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, true)
        val ok = writeGpuMin(freqHz)
        if (ok) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putLong(PREF_GPU_MIN_FREQ_HZ, freqHz)
                .apply()
        } else {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
        }
        return ok
    }

    fun setMaxFreqHz(context: Context, freqHz: Long): Boolean {
        val curMin = getMinFreqHz()
        if (freqHz < curMin) {
            setMinFreqHz(context, freqHz)
        }
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, true)
        val ok = writeGpuMax(freqHz)
        if (ok) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putLong(PREF_GPU_MAX_FREQ_HZ, freqHz)
                .apply()
        } else {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
        }
        return ok
    }

    fun hasCustomMinFreq(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).contains(PREF_GPU_MIN_FREQ_HZ)

    fun hasCustomMaxFreq(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).contains(PREF_GPU_MAX_FREQ_HZ)

    fun hasCustomBusSplit(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).contains(PREF_GPU_BUS_SPLIT)

    fun resetMinFreqToDefault(context: Context): Boolean {
        val freqs = getAvailableFrequenciesHz()
        val ok = writeGpuMin(freqs.first())
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .remove(PREF_GPU_MIN_FREQ_HZ)
            .apply()
        return ok
    }

    fun resetMaxFreqToDefault(context: Context): Boolean {
        val freqs = getAvailableFrequenciesHz()
        val ok = writeGpuMax(freqs.last())
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .remove(PREF_GPU_MAX_FREQ_HZ)
            .apply()
        return ok
    }

    fun resetBusSplitToDefault(context: Context): Boolean {
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, false)
        val ok = FileUtils.writeLine(NODE_BUS_SPLIT, "1")
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .remove(PREF_GPU_BUS_SPLIT)
            .apply()
        return ok
    }

    private fun writeGpuMin(freqHz: Long): Boolean {
        val devfreqOk = FileUtils.writeLine(NODE_MIN_FREQ, freqHz.toString())
        val clkOk = FileUtils.writeLine(NODE_MIN_CLK_MHZ, (freqHz / 1_000_000L).toString())
        return devfreqOk || clkOk
    }

    private fun writeGpuMax(freqHz: Long): Boolean {
        val devfreqOk = FileUtils.writeLine(NODE_MAX_FREQ, freqHz.toString())
        val clkOk = FileUtils.writeLine(NODE_MAX_CLK_MHZ, (freqHz / 1_000_000L).toString())
        return devfreqOk || clkOk
    }

    fun setGovernor(context: Context, governor: String): Boolean {
        val ok = FileUtils.writeLine(NODE_GOV, governor)
        if (ok) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString(PREF_GPU_GOV, governor)
                .apply()
        }
        return ok
    }

    fun setBusSplit(context: Context, enabled: Boolean): Boolean {
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, true)
        val ok = FileUtils.writeLine(NODE_BUS_SPLIT, if (enabled) "1" else "0")
        if (ok) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putBoolean(PREF_GPU_BUS_SPLIT, enabled)
                .apply()
        } else {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, false)
        }
        return ok
    }

    fun isApplyOnBoot(context: Context): Boolean {
        return PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(PREF_GPU_APPLY_ON_BOOT, false)
    }

    fun setApplyOnBoot(context: Context, enabled: Boolean) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val editor = prefs.edit().putBoolean(PREF_GPU_APPLY_ON_BOOT, enabled)
        if (enabled) {
            editor.putString(PREF_GPU_GOV, getGovernor())
        }
        editor.apply()
    }

    fun resetToDefaults(context: Context) {
        val freqs = getAvailableFrequenciesHz()
        val govs = getAvailableGovernors()
        val defaultGov = if ("msm-adreno-tz" in govs) "msm-adreno-tz" else (govs.firstOrNull() ?: "msm-adreno-tz")
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, false)
        writeGpuMax(freqs.last())
        writeGpuMin(freqs.first())
        FileUtils.writeLine(NODE_GOV, defaultGov)
        FileUtils.writeLine(NODE_BUS_SPLIT, "1")
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .remove(PREF_GPU_MIN_FREQ_HZ)
            .remove(PREF_GPU_MAX_FREQ_HZ)
            .remove(PREF_GPU_GOV)
            .remove(PREF_GPU_BUS_SPLIT)
            .apply()
    }

    fun restoreOnBoot(context: Context) {
        if (!isApplyOnBoot(context)) {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, false)
            return
        }
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val maxHz = prefs.getLong(PREF_GPU_MAX_FREQ_HZ, -1L)
        val minHz = prefs.getLong(PREF_GPU_MIN_FREQ_HZ, -1L)
        val gov = prefs.getString(PREF_GPU_GOV, null)
        if (maxHz > 0L) {
            setMaxFreqHz(context, maxHz)
        } else {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
        }
        if (minHz > 0L) {
            setMinFreqHz(context, minHz)
        } else {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
        }
        if (!gov.isNullOrBlank()) FileUtils.writeLine(NODE_GOV, gov)
        if (prefs.contains(PREF_GPU_BUS_SPLIT)) {
            setBusSplit(context, prefs.getBoolean(PREF_GPU_BUS_SPLIT, true))
        } else {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, false)
        }
    }

    fun formatFreqMhz(freqHz: Long): String {
        return String.format(Locale.US, "%d MHz", freqHz / 1_000_000L)
    }
}
