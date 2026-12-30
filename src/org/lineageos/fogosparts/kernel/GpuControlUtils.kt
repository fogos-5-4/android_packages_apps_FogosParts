/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.content.Context
import android.provider.Settings
import java.io.File
import java.util.Locale
import org.lineageos.fogosparts.FileUtils

/**
 * Axion-style Adreno 619 (5900000.qcom,kgsl-3d0) GPU controller.
 *
 * Mirrors AxionAOSP's AxKernelManager backend:
 * - Single source of truth: writes directly to devfreq/min_freq, devfreq/max_freq,
 *   devfreq/governor, and bus_split (no conflicting min_clock_mhz / max_clock_mhz double-writes).
 * - Coordinated min/max clamping: raising min above max pushes max up first; lowering max below
 *   min pulls min down first. Setting min < max sets a scaling range; min == max locks one clock.
 * - Automatic boot persistence via Settings.Secure (values stored in kHz, written in Hz).
 * - Automatic PowerHAL / libperfmgr lock management via persist.sys.motoparts.lock.<NodeName>.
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
    private const val NODE_GOV = "$KGSL_DIR/devfreq/governor"
    private const val NODE_AVAIL_GOVS = "$KGSL_DIR/devfreq/available_governors"
    private const val NODE_BUS_SPLIT = "$KGSL_DIR/bus_split"

    // Exact Axion Settings.Secure keys (frequencies persisted in kHz).
    private const val SETTING_GPU_MIN_FREQ_KHZ = "axion_gpu_min_freq"
    private const val SETTING_GPU_MAX_FREQ_KHZ = "axion_gpu_max_freq"
    private const val SETTING_GPU_GOV = "axion_gpu_governor"
    private const val SETTING_GPU_BUS_SPLIT = "axion_gpu_bus_split"

    private const val POWERHAL_NODE_MIN = "GPUMinFreq"
    private const val POWERHAL_NODE_MAX = "GPUMaxFreq"
    private const val POWERHAL_NODE_BUS_SPLIT = "GPUBusSplit"

    private const val THERMAL_ZONE_MAX_INDEX = 49
    private var cachedGpuTempPath: String? = null
    private var gpuTempZoneSearched = false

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
        val tempC = readGpuTempC()
        val thermalLevel = FileUtils.readOneLine(NODE_THERMAL_PWRLEVEL)?.trim()?.toIntOrNull() ?: 0
        return LiveStatus(model, freqMhz, loadPct, tempC, thermalLevel)
    }

    /**
     * Reads GPU temperature in Celsius. On SM6375/Blair, /sys/class/kgsl/kgsl-3d0/temp returns 0
     * because qcom,tzone-names is missing on the KGSL DT node, so fall back to probing
     * /sys/class/thermal/thermal_zoneN for gpuss-0 / gpuss-1 (SELinux search-only safe).
     */
    private fun readGpuTempC(): Float {
        val kgslRaw = FileUtils.readOneLine(NODE_TEMP)?.trim()?.toFloatOrNull() ?: 0f
        if (kgslRaw > 0f) {
            return normalizeTempC(kgslRaw)
        }
        val zonePath = getOrResolveGpuTempZone() ?: return 0f
        val zoneRaw = FileUtils.readOneLine(zonePath)?.trim()?.toFloatOrNull() ?: return 0f
        return if (zoneRaw > 0f) normalizeTempC(zoneRaw) else 0f
    }

    private fun normalizeTempC(rawTemp: Float): Float {
        return when {
            rawTemp > 1000f -> rawTemp / 1000f
            rawTemp > 200f -> rawTemp / 10f
            else -> rawTemp
        }.coerceIn(0f, 120f)
    }

    private fun getOrResolveGpuTempZone(): String? {
        if (gpuTempZoneSearched) return cachedGpuTempPath
        gpuTempZoneSearched = true
        var fallbackSocPath: String? = null
        for (i in 0..THERMAL_ZONE_MAX_INDEX) {
            val base = "/sys/class/thermal/thermal_zone$i"
            val typeFile = File("$base/type")
            if (!typeFile.exists()) continue
            val tempPath = "$base/temp"
            if (!File(tempPath).exists()) continue
            val type = FileUtils.readOneLine(typeFile.path)?.trim()?.lowercase(Locale.US) ?: continue
            if (type.contains("gpuss") || type.contains("gpu")) {
                cachedGpuTempPath = tempPath
                return tempPath
            }
            if (fallbackSocPath == null && (type.contains("soc") || type.contains("tsens"))) {
                fallbackSocPath = tempPath
            }
        }
        cachedGpuTempPath = fallbackSocPath
        return fallbackSocPath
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
        val raw = FileUtils.readOneLine(NODE_DEVFREQ_AVAIL_FREQS)
            ?: FileUtils.readOneLine(NODE_AVAIL_FREQS)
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

    private fun coerceFreqHz(freqHz: Long): Long {
        val freqs = getAvailableFrequenciesHz()
        return freqs.minByOrNull { kotlin.math.abs(it - freqHz) } ?: freqHz
    }

    fun getMinFreqHz(): Long {
        val freqs = getAvailableFrequenciesHz()
        val devfreqMin = FileUtils.readOneLine(NODE_MIN_FREQ)?.trim()?.toLongOrNull() ?: 0L
        if (devfreqMin <= 0L) return freqs.first()
        return freqs.minByOrNull { kotlin.math.abs(it - devfreqMin) }
            ?.takeIf { kotlin.math.abs(it - devfreqMin) <= 1_000_000L }
            ?: devfreqMin
    }

    fun getMaxFreqHz(): Long {
        val freqs = getAvailableFrequenciesHz()
        val devfreqMax = FileUtils.readOneLine(NODE_MAX_FREQ)?.trim()?.toLongOrNull()
            ?.takeIf { it > 0L } ?: return freqs.last()
        return freqs.minByOrNull { kotlin.math.abs(it - devfreqMax) }
            ?.takeIf { kotlin.math.abs(it - devfreqMax) <= 1_000_000L }
            ?: devfreqMax
    }

    fun getGovernor(): String {
        return FileUtils.readOneLine(NODE_GOV)?.trim()?.takeIf { it.isNotEmpty() }
            ?: "msm-adreno-tz"
    }

    fun isBusSplitEnabled(): Boolean {
        return FileUtils.readOneLine(NODE_BUS_SPLIT)?.trim() != "0"
    }

    private fun putSecureInt(context: Context, key: String, value: Int) {
        runCatching { Settings.Secure.putInt(context.contentResolver, key, value) }
    }

    private fun getSecureInt(context: Context, key: String, default: Int): Int {
        return runCatching { Settings.Secure.getInt(context.contentResolver, key, default) }
            .getOrDefault(default)
    }

    private fun putSecureString(context: Context, key: String, value: String?) {
        runCatching { Settings.Secure.putString(context.contentResolver, key, value) }
    }

    private fun getSecureString(context: Context, key: String): String? {
        return runCatching { Settings.Secure.getString(context.contentResolver, key) }.getOrNull()
    }

    fun getConfiguredMinFreqHz(context: Context): Long {
        val savedKhz = getSecureInt(context, SETTING_GPU_MIN_FREQ_KHZ, Int.MIN_VALUE)
        return if (savedKhz != Int.MIN_VALUE) coerceFreqHz(savedKhz * 1000L) else getMinFreqHz()
    }

    fun getConfiguredMaxFreqHz(context: Context): Long {
        val savedKhz = getSecureInt(context, SETTING_GPU_MAX_FREQ_KHZ, Int.MIN_VALUE)
        return if (savedKhz != Int.MIN_VALUE) coerceFreqHz(savedKhz * 1000L) else getMaxFreqHz()
    }

    fun isGpuManual(context: Context): Boolean {
        return getSecureInt(context, SETTING_GPU_MIN_FREQ_KHZ, Int.MIN_VALUE) != Int.MIN_VALUE ||
            getSecureInt(context, SETTING_GPU_MAX_FREQ_KHZ, Int.MIN_VALUE) != Int.MIN_VALUE ||
            !getSecureString(context, SETTING_GPU_GOV).isNullOrBlank() ||
            hasCustomBusSplit(context)
    }

    private fun applyNodeFreqHz(
        context: Context,
        isMin: Boolean,
        freqHz: Long,
        lockPowerHal: Boolean = true,
    ): Boolean {
        val path = if (isMin) NODE_MIN_FREQ else NODE_MAX_FREQ
        val lockNode = if (isMin) POWERHAL_NODE_MIN else POWERHAL_NODE_MAX
        val settingKey = if (isMin) SETTING_GPU_MIN_FREQ_KHZ else SETTING_GPU_MAX_FREQ_KHZ

        // Lock PowerHAL whenever the user explicitly sets a frequency (even hardware min/max),
        // so boosts never bounce devfreq/min_freq away from the user's chosen value.
        KernelControlUtils.setPowerHalLock(lockNode, lockPowerHal)
        val ok = FileUtils.writeLine(path, freqHz.toString())
        if (ok) {
            putSecureInt(context, settingKey, (freqHz / 1000L).toInt())
        } else if (lockPowerHal) {
            KernelControlUtils.setPowerHalLock(lockNode, false)
        }
        return ok
    }

    fun setMinFreqHz(context: Context, freqHz: Long): Boolean {
        val resolved = coerceFreqHz(freqHz)
        val curMax = getConfiguredMaxFreqHz(context)
        if (resolved > curMax) {
            if (!applyNodeFreqHz(context, isMin = false, freqHz = resolved)) return false
        }
        return applyNodeFreqHz(context, isMin = true, freqHz = resolved)
    }

    fun setMaxFreqHz(context: Context, freqHz: Long): Boolean {
        val resolved = coerceFreqHz(freqHz)
        val curMin = getConfiguredMinFreqHz(context)
        if (resolved < curMin) {
            if (!applyNodeFreqHz(context, isMin = true, freqHz = resolved)) return false
        }
        return applyNodeFreqHz(context, isMin = false, freqHz = resolved)
    }

    fun hasCustomMinFreq(context: Context): Boolean =
        getSecureInt(context, SETTING_GPU_MIN_FREQ_KHZ, Int.MIN_VALUE) != Int.MIN_VALUE

    fun hasCustomMaxFreq(context: Context): Boolean =
        getSecureInt(context, SETTING_GPU_MAX_FREQ_KHZ, Int.MIN_VALUE) != Int.MIN_VALUE

    fun hasCustomBusSplit(context: Context): Boolean =
        getSecureInt(context, SETTING_GPU_BUS_SPLIT, Int.MIN_VALUE) != Int.MIN_VALUE

    fun resetMinFreqToDefault(context: Context): Boolean {
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
        val ok = FileUtils.writeLine(NODE_MIN_FREQ, getAvailableFrequenciesHz().first().toString())
        putSecureString(context, SETTING_GPU_MIN_FREQ_KHZ, null)
        return ok
    }

    fun resetMaxFreqToDefault(context: Context): Boolean {
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
        val ok = FileUtils.writeLine(NODE_MAX_FREQ, getAvailableFrequenciesHz().last().toString())
        putSecureString(context, SETTING_GPU_MAX_FREQ_KHZ, null)
        return ok
    }

    fun resetBusSplitToDefault(context: Context): Boolean {
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, false)
        val ok = FileUtils.writeLine(NODE_BUS_SPLIT, "1")
        putSecureString(context, SETTING_GPU_BUS_SPLIT, null)
        return ok
    }

    fun setGovernor(context: Context, governor: String): Boolean {
        val ok = FileUtils.writeLine(NODE_GOV, governor)
        if (ok) {
            putSecureString(context, SETTING_GPU_GOV, governor)
        }
        return ok
    }

    fun setBusSplit(context: Context, enabled: Boolean): Boolean {
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, true)
        val ok = FileUtils.writeLine(NODE_BUS_SPLIT, if (enabled) "1" else "0")
        if (ok) {
            putSecureInt(context, SETTING_GPU_BUS_SPLIT, if (enabled) 1 else 0)
        } else {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, false)
        }
        return ok
    }

    fun resetToDefaults(context: Context) {
        val freqs = getAvailableFrequenciesHz()
        val govs = getAvailableGovernors()
        val defaultGov =
            if ("msm-adreno-tz" in govs) "msm-adreno-tz"
            else (govs.firstOrNull() ?: "msm-adreno-tz")
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
        KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, false)
        FileUtils.writeLine(NODE_MAX_FREQ, freqs.last().toString())
        FileUtils.writeLine(NODE_MIN_FREQ, freqs.first().toString())
        FileUtils.writeLine(NODE_GOV, defaultGov)
        FileUtils.writeLine(NODE_BUS_SPLIT, "1")
        putSecureString(context, SETTING_GPU_MIN_FREQ_KHZ, null)
        putSecureString(context, SETTING_GPU_MAX_FREQ_KHZ, null)
        putSecureString(context, SETTING_GPU_GOV, null)
        putSecureString(context, SETTING_GPU_BUS_SPLIT, null)
    }

    /**
     * Always restores persisted Settings.Secure GPU limits, governor, and bus_split on boot
     * (matching Axion's AxKernelManagerService behavior).
     */
    fun restoreOnBoot(context: Context) {
        val freqs = getAvailableFrequenciesHz()
        val savedMinKhz = getSecureInt(context, SETTING_GPU_MIN_FREQ_KHZ, Int.MIN_VALUE)
        val savedMaxKhz = getSecureInt(context, SETTING_GPU_MAX_FREQ_KHZ, Int.MIN_VALUE)
        val savedGov = getSecureString(context, SETTING_GPU_GOV)
        val savedBusSplit = getSecureInt(context, SETTING_GPU_BUS_SPLIT, Int.MIN_VALUE)

        val hasMin = savedMinKhz != Int.MIN_VALUE
        val hasMax = savedMaxKhz != Int.MIN_VALUE
        if (hasMin || hasMax) {
            val targetMin = if (hasMin) coerceFreqHz(savedMinKhz * 1000L) else freqs.first()
            val targetMax = if (hasMax) coerceFreqHz(savedMaxKhz * 1000L) else freqs.last()
            val finalMax = if (targetMax < targetMin) targetMin else targetMax

            val curMax = getMaxFreqHz()
            if (targetMin > curMax) {
                if (hasMax) {
                    applyNodeFreqHz(context, isMin = false, freqHz = finalMax)
                } else {
                    KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
                }
                if (hasMin) {
                    applyNodeFreqHz(context, isMin = true, freqHz = targetMin)
                } else {
                    KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
                }
            } else {
                if (hasMin) {
                    applyNodeFreqHz(context, isMin = true, freqHz = targetMin)
                } else {
                    KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
                }
                if (hasMax) {
                    applyNodeFreqHz(context, isMin = false, freqHz = finalMax)
                } else {
                    KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
                }
            }
        } else {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MAX, false)
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_MIN, false)
        }

        if (!savedGov.isNullOrBlank()) {
            FileUtils.writeLine(NODE_GOV, savedGov)
        }
        if (savedBusSplit != Int.MIN_VALUE) {
            setBusSplit(context, savedBusSplit != 0)
        } else {
            KernelControlUtils.setPowerHalLock(POWERHAL_NODE_BUS_SPLIT, false)
        }
    }

    fun formatFreqMhz(freqHz: Long): String {
        return String.format(Locale.US, "%d MHz", freqHz / 1_000_000L)
    }
}
