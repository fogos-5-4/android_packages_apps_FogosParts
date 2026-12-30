/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.content.Context
import android.os.SystemProperties
import android.provider.Settings
import android.util.Log
import java.io.File
import java.util.Locale
import org.lineageos.fogosparts.FileUtils

/**
 * Axion-style CPU frequency, governor, and core hotplug controller for SM6375 (Moto G34 / fogos).
 *
 * Mirrors AxionAOSP's AxKernelManager backend:
 * - Single source of truth: writes directly to cpufreq scaling_min_freq / scaling_max_freq /
 *   scaling_governor (no conflicting msm_performance dual-writes).
 * - Coordinated min/max clamping: raising min above max pushes max up first; lowering max below
 *   min pulls min down first. Setting min < max sets a scaling range (not a fixed clock lock);
 *   setting min == max locks to that single frequency.
 * - Automatic boot persistence via Settings.Secure (always restored on boot).
 * - Automatic PowerHAL / libperfmgr lock management via persist.sys.motoparts.lock.<NodeName>:
 *   locks only while a node differs from its hardware default, and clears the lock when restored
 *   to hardware default.
 *
 * Topology from blair.dtsi:
 * - Cluster 0 (Little): CPU 0-5 (6x Kryo 660 Silver)
 * - Cluster 1 (Big): CPU 6-7 (2x Kryo 660 Gold)
 */
object KernelControlUtils {

    enum class Cluster(
        val id: String,
        val policyDir: String,
        val fallbackDir: String,
        val cores: IntRange,
        val minSettingKey: String,
        val maxSettingKey: String,
        val govSettingKey: String,
        val powerHalMinNode: String,
        val powerHalMaxNode: String,
    ) {
        LITTLE(
            id = "little",
            policyDir = "/sys/devices/system/cpu/cpufreq/policy0",
            fallbackDir = "/sys/devices/system/cpu/cpu0/cpufreq",
            cores = 0..5,
            minSettingKey = "axion_min_freq",
            maxSettingKey = "axion_max_freq",
            govSettingKey = "little_cpu_governor",
            powerHalMinNode = "CPULittleClusterMinFreq",
            powerHalMaxNode = "CPULittleClusterMaxFreq",
        ),
        BIG(
            id = "big",
            policyDir = "/sys/devices/system/cpu/cpufreq/policy6",
            fallbackDir = "/sys/devices/system/cpu/cpu6/cpufreq",
            cores = 6..7,
            minSettingKey = "axion_min_freq_big",
            maxSettingKey = "axion_max_freq_big",
            govSettingKey = "big_cpu_governor",
            powerHalMinNode = "CPUBigClusterMinFreq",
            powerHalMaxNode = "CPUBigClusterMaxFreq",
        ),
    }

    const val TOTAL_CORES = 8
    private const val THERMAL_ZONE_MAX_INDEX = 49
    private val cachedCpuTempPaths = HashMap<Cluster, String?>()

    // Legacy msm_performance nodes: never written for normal control; only cleared once on reset
    // or boot if an older build left a clamp behind.
    private const val NODE_MSM_PERF_MIN = "/sys/kernel/msm_performance/parameters/cpu_min_freq"
    private const val NODE_MSM_PERF_MAX = "/sys/kernel/msm_performance/parameters/cpu_max_freq"
    private const val MSM_PERF_MAX_UNBOUNDED = 2_147_483_647

    private const val TAG = "FogosParts/Kernel"
    private const val POWERHAL_LOCK_PROP_PREFIX = "persist.sys.motoparts.lock."
    private const val SETTING_CORE_ONLINE_PREFIX = "ax_core_online_"

    private val FALLBACK_LITTLE_FREQS = listOf(
        576000, 691200, 940800, 1113600, 1305600, 1516800, 1651200, 1804800,
    )
    private val FALLBACK_BIG_FREQS = listOf(
        691200, 940800, 1190400, 1401600, 1651200, 1804800, 2016000, 2208000,
    )
    private val FALLBACK_GOVERNORS = listOf("walt", "schedutil", "performance", "powersave")

    fun setPowerHalLock(nodeName: String, locked: Boolean) {
        val prop = "$POWERHAL_LOCK_PROP_PREFIX$nodeName"
        val value = if (locked) "true" else "false"
        runCatching {
            SystemProperties.set(prop, value)
        }.onFailure { e ->
            Log.e(TAG, "Failed to set $prop=$value", e)
        }
    }

    fun isPowerHalLocked(nodeName: String): Boolean {
        return runCatching {
            SystemProperties.getBoolean("$POWERHAL_LOCK_PROP_PREFIX$nodeName", false)
        }.getOrDefault(false)
    }

    private fun resolveDir(cluster: Cluster): String {
        return if (File(cluster.policyDir).exists()) cluster.policyDir else cluster.fallbackDir
    }

    private fun node(cluster: Cluster, file: String): String = "${resolveDir(cluster)}/$file"

    fun isClusterAvailable(cluster: Cluster): Boolean =
        File(node(cluster, "scaling_min_freq")).exists()

    /**
     * Reads CPU cluster temperature in Celsius by probing /sys/class/thermal/thermal_zoneN
     * directly (avoids directory listing under SELinux sysfs_thermal search-only policy).
     */
    fun getCpuTempC(cluster: Cluster): Float {
        val path = cachedCpuTempPaths.getOrPut(cluster) { resolveCpuTempZone(cluster) }
            ?: return 0f
        val raw = FileUtils.readOneLine(path)?.trim()?.toFloatOrNull() ?: return 0f
        return when {
            raw > 1000f -> raw / 1000f
            raw > 200f -> raw / 10f
            else -> raw
        }.coerceIn(0f, 120f)
    }

    private fun resolveCpuTempZone(cluster: Cluster): String? {
        val preferredTokens = if (cluster == Cluster.BIG) {
            listOf("cpu-1-", "cpuss-1", "cpu6", "cpu7")
        } else {
            listOf("cpu-0-", "cpuss-0", "cpu0", "cpu1")
        }
        var fallbackCpuPath: String? = null
        var fallbackSocPath: String? = null
        for (i in 0..THERMAL_ZONE_MAX_INDEX) {
            val base = "/sys/class/thermal/thermal_zone$i"
            val typeFile = File("$base/type")
            if (!typeFile.exists()) continue
            val tempPath = "$base/temp"
            if (!File(tempPath).exists()) continue
            val type = FileUtils.readOneLine(typeFile.path)?.trim()?.lowercase(Locale.US) ?: continue
            if (preferredTokens.any { type.contains(it) }) {
                return tempPath
            }
            if (fallbackCpuPath == null && (type.contains("cpuss") || type.startsWith("cpu"))) {
                fallbackCpuPath = tempPath
            }
            if (fallbackSocPath == null && (type.contains("soc") || type.contains("tsens"))) {
                fallbackSocPath = tempPath
            }
        }
        return fallbackCpuPath ?: fallbackSocPath
    }

    fun getAvailableFrequencies(cluster: Cluster): List<Int> {
        val base = FileUtils.readOneLine(node(cluster, "scaling_available_frequencies"))
            ?.trim()
            ?.split(Regex("\\s+"))
            ?.mapNotNull { it.toIntOrNull() }
            ?.filter { it > 0 }
            .orEmpty()
        val boost = FileUtils.readOneLine(node(cluster, "scaling_boost_frequencies"))
            ?.trim()
            ?.split(Regex("\\s+"))
            ?.mapNotNull { it.toIntOrNull() }
            ?.filter { it > 0 }
            .orEmpty()
        val merged = (base + boost).distinct().sorted()
        return merged.ifEmpty {
            if (cluster == Cluster.LITTLE) FALLBACK_LITTLE_FREQS else FALLBACK_BIG_FREQS
        }
    }

    fun getAvailableGovernors(cluster: Cluster): List<String> {
        val raw = FileUtils.readOneLine(node(cluster, "scaling_available_governors"))
        val parsed = raw?.trim()
            ?.split(Regex("\\s+"))
            ?.filter { it.isNotBlank() }
            ?.distinct()
            .orEmpty()
        return parsed.ifEmpty { FALLBACK_GOVERNORS }
    }

    fun getMinFreq(cluster: Cluster): Int {
        return FileUtils.readOneLine(node(cluster, "scaling_min_freq"))?.trim()?.toIntOrNull()
            ?: FileUtils.readOneLine(node(cluster, "cpuinfo_min_freq"))?.trim()?.toIntOrNull()
            ?: getAvailableFrequencies(cluster).first()
    }

    fun getMaxFreq(cluster: Cluster): Int {
        return FileUtils.readOneLine(node(cluster, "scaling_max_freq"))?.trim()?.toIntOrNull()
            ?: FileUtils.readOneLine(node(cluster, "cpuinfo_max_freq"))?.trim()?.toIntOrNull()
            ?: getAvailableFrequencies(cluster).last()
    }

    fun getCurrentFreq(cluster: Cluster): Int {
        return FileUtils.readOneLine(node(cluster, "scaling_cur_freq"))?.trim()?.toIntOrNull()
            ?: getMinFreq(cluster)
    }

    fun getHardwareMinFreq(cluster: Cluster): Int {
        return FileUtils.readOneLine(node(cluster, "cpuinfo_min_freq"))?.trim()?.toIntOrNull()
            ?: getAvailableFrequencies(cluster).first()
    }

    fun getHardwareMaxFreq(cluster: Cluster): Int {
        return FileUtils.readOneLine(node(cluster, "cpuinfo_max_freq"))?.trim()?.toIntOrNull()
            ?: getAvailableFrequencies(cluster).last()
    }

    fun getGovernor(cluster: Cluster): String {
        return FileUtils.readOneLine(node(cluster, "scaling_governor"))?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "schedutil"
    }

    private fun coerceFreq(cluster: Cluster, freqKhz: Int): Int {
        val freqs = getAvailableFrequencies(cluster)
        return freqs.minByOrNull { kotlin.math.abs(it - freqKhz) } ?: freqKhz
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

    fun getConfiguredMinFreq(context: Context, cluster: Cluster): Int {
        val saved = getSecureInt(context, cluster.minSettingKey, Int.MIN_VALUE)
        return if (saved != Int.MIN_VALUE) coerceFreq(cluster, saved) else getMinFreq(cluster)
    }

    fun getConfiguredMaxFreq(context: Context, cluster: Cluster): Int {
        val saved = getSecureInt(context, cluster.maxSettingKey, Int.MIN_VALUE)
        return if (saved != Int.MIN_VALUE) coerceFreq(cluster, saved) else getMaxFreq(cluster)
    }

    fun isClusterManual(context: Context, cluster: Cluster): Boolean {
        return getSecureInt(context, cluster.minSettingKey, Int.MIN_VALUE) != Int.MIN_VALUE ||
            getSecureInt(context, cluster.maxSettingKey, Int.MIN_VALUE) != Int.MIN_VALUE ||
            !getSecureString(context, cluster.govSettingKey).isNullOrBlank()
    }

    private fun applyNodeFreq(
        context: Context,
        cluster: Cluster,
        isMin: Boolean,
        freqKhz: Int,
        lockPowerHal: Boolean = true,
    ): Boolean {
        val path = node(cluster, if (isMin) "scaling_min_freq" else "scaling_max_freq")
        val lockNode = if (isMin) cluster.powerHalMinNode else cluster.powerHalMaxNode
        val settingKey = if (isMin) cluster.minSettingKey else cluster.maxSettingKey

        // Lock PowerHAL whenever the user explicitly sets a frequency (even hardware min/max),
        // so boosts never bounce scaling_min_freq away from the user's chosen value.
        setPowerHalLock(lockNode, lockPowerHal)
        val ok = FileUtils.writeLine(path, freqKhz.toString())
        if (ok) {
            putSecureInt(context, settingKey, freqKhz)
        } else if (lockPowerHal) {
            // Do not leave PowerHAL locked if the sysfs write failed.
            setPowerHalLock(lockNode, false)
        }
        return ok
    }

    fun setMinFreq(context: Context, cluster: Cluster, freqKhz: Int): Boolean {
        val resolved = coerceFreq(cluster, freqKhz)
        val curMax = getConfiguredMaxFreq(context, cluster)
        // Raise max first so the kernel accepts min == resolved when raising min above max.
        if (resolved > curMax) {
            if (!applyNodeFreq(context, cluster, isMin = false, freqKhz = resolved)) return false
        }
        return applyNodeFreq(context, cluster, isMin = true, freqKhz = resolved)
    }

    fun setMaxFreq(context: Context, cluster: Cluster, freqKhz: Int): Boolean {
        val resolved = coerceFreq(cluster, freqKhz)
        val curMin = getConfiguredMinFreq(context, cluster)
        // Lower min first so the kernel accepts max == resolved when lowering max below min.
        if (resolved < curMin) {
            if (!applyNodeFreq(context, cluster, isMin = true, freqKhz = resolved)) return false
        }
        return applyNodeFreq(context, cluster, isMin = false, freqKhz = resolved)
    }

    fun hasCustomMinFreq(context: Context, cluster: Cluster): Boolean =
        getSecureInt(context, cluster.minSettingKey, Int.MIN_VALUE) != Int.MIN_VALUE

    fun hasCustomMaxFreq(context: Context, cluster: Cluster): Boolean =
        getSecureInt(context, cluster.maxSettingKey, Int.MIN_VALUE) != Int.MIN_VALUE

    fun resetMinFreqToDefault(context: Context, cluster: Cluster): Boolean {
        val hwMin = getHardwareMinFreq(cluster)
        setPowerHalLock(cluster.powerHalMinNode, false)
        val ok = FileUtils.writeLine(node(cluster, "scaling_min_freq"), hwMin.toString())
        putSecureString(context, cluster.minSettingKey, null)
        return ok
    }

    fun resetMaxFreqToDefault(context: Context, cluster: Cluster): Boolean {
        val hwMax = getHardwareMaxFreq(cluster)
        setPowerHalLock(cluster.powerHalMaxNode, false)
        val ok = FileUtils.writeLine(node(cluster, "scaling_max_freq"), hwMax.toString())
        putSecureString(context, cluster.maxSettingKey, null)
        return ok
    }

    fun resetClusterToDefault(context: Context, cluster: Cluster) {
        clearLegacyMsmPerfCluster(cluster)
        val hwMin = getHardwareMinFreq(cluster)
        val hwMax = getHardwareMaxFreq(cluster)
        val availGovs = getAvailableGovernors(cluster)
        val defaultGov = when {
            "walt" in availGovs -> "walt"
            "schedutil" in availGovs -> "schedutil"
            else -> availGovs.firstOrNull() ?: "walt"
        }
        setPowerHalLock(cluster.powerHalMaxNode, false)
        setPowerHalLock(cluster.powerHalMinNode, false)
        FileUtils.writeLine(node(cluster, "scaling_max_freq"), hwMax.toString())
        FileUtils.writeLine(node(cluster, "scaling_min_freq"), hwMin.toString())
        FileUtils.writeLine(node(cluster, "scaling_governor"), defaultGov)
        putSecureString(context, cluster.minSettingKey, null)
        putSecureString(context, cluster.maxSettingKey, null)
        putSecureString(context, cluster.govSettingKey, null)
    }

    fun setGovernor(context: Context, cluster: Cluster, governor: String): Boolean {
        val ok = FileUtils.writeLine(node(cluster, "scaling_governor"), governor)
        if (ok) {
            putSecureString(context, cluster.govSettingKey, governor)
        }
        return ok
    }

    fun isCoreOnline(core: Int): Boolean {
        if (core == 0) return true
        val raw = FileUtils.readOneLine("/sys/devices/system/cpu/cpu$core/online")?.trim()
        return raw != "0"
    }

    fun setCoreOnline(context: Context, core: Int, online: Boolean): Boolean {
        if (core == 0) return false
        if (!online && core in Cluster.LITTLE.cores) {
            val otherLittleOnline = Cluster.LITTLE.cores.any { it != core && isCoreOnline(it) }
            if (!otherLittleOnline) return false
        }
        val ok = FileUtils.writeLine(
            "/sys/devices/system/cpu/cpu$core/online",
            if (online) "1" else "0",
        )
        if (ok) {
            putSecureInt(context, "$SETTING_CORE_ONLINE_PREFIX$core", if (online) 1 else 0)
        }
        return ok
    }

    fun getOnlineCoreCount(): Int = (0 until TOTAL_CORES).count { isCoreOnline(it) }

    fun getCoreFreqKhz(core: Int): Int? {
        if (!isCoreOnline(core)) return null
        return FileUtils.readOneLine("/sys/devices/system/cpu/cpu$core/cpufreq/scaling_cur_freq")
            ?.trim()?.toIntOrNull()
    }

    private fun clearLegacyMsmPerfCluster(cluster: Cluster) {
        if (File(NODE_MSM_PERF_MAX).exists()) {
            val maxPayload = cluster.cores.joinToString(" ") { "$it:$MSM_PERF_MAX_UNBOUNDED" }
            FileUtils.writeLine(NODE_MSM_PERF_MAX, maxPayload)
        }
        if (File(NODE_MSM_PERF_MIN).exists()) {
            val minPayload = cluster.cores.joinToString(" ") { "$it:0" }
            FileUtils.writeLine(NODE_MSM_PERF_MIN, minPayload)
        }
    }

    fun resetToDefaults(context: Context) {
        for (core in 1 until TOTAL_CORES) {
            FileUtils.writeLine("/sys/devices/system/cpu/cpu$core/online", "1")
            putSecureString(context, "$SETTING_CORE_ONLINE_PREFIX$core", null)
        }
        for (cluster in Cluster.entries) {
            resetClusterToDefault(context, cluster)
        }
    }

    /**
     * Always restores persisted Settings.Secure CPU limits, governors, and core online states
     * on boot (matching Axion's AxKernelManagerService behavior). Unset nodes stay unlocked so
     * PowerHAL manages them automatically.
     */
    fun restoreOnBoot(context: Context) {
        for (core in 1 until TOTAL_CORES) {
            val saved = getSecureInt(context, "$SETTING_CORE_ONLINE_PREFIX$core", 1)
            FileUtils.writeLine(
                "/sys/devices/system/cpu/cpu$core/online",
                if (saved != 0) "1" else "0",
            )
        }
        for (cluster in Cluster.entries) {
            clearLegacyMsmPerfCluster(cluster)
            val savedMin = getSecureInt(context, cluster.minSettingKey, Int.MIN_VALUE)
            val savedMax = getSecureInt(context, cluster.maxSettingKey, Int.MIN_VALUE)
            val savedGov = getSecureString(context, cluster.govSettingKey)

            val hasMin = savedMin != Int.MIN_VALUE
            val hasMax = savedMax != Int.MIN_VALUE
            if (hasMin || hasMax) {
                val hwMin = getHardwareMinFreq(cluster)
                val hwMax = getHardwareMaxFreq(cluster)
                val targetMin = if (hasMin) coerceFreq(cluster, savedMin) else hwMin
                val targetMax = if (hasMax) coerceFreq(cluster, savedMax) else hwMax
                val finalMax = if (targetMax < targetMin) targetMin else targetMax

                val curMax = getMaxFreq(cluster)
                if (targetMin > curMax) {
                    if (hasMax) {
                        applyNodeFreq(context, cluster, isMin = false, freqKhz = finalMax)
                    } else {
                        setPowerHalLock(cluster.powerHalMaxNode, false)
                    }
                    if (hasMin) {
                        applyNodeFreq(context, cluster, isMin = true, freqKhz = targetMin)
                    } else {
                        setPowerHalLock(cluster.powerHalMinNode, false)
                    }
                } else {
                    if (hasMin) {
                        applyNodeFreq(context, cluster, isMin = true, freqKhz = targetMin)
                    } else {
                        setPowerHalLock(cluster.powerHalMinNode, false)
                    }
                    if (hasMax) {
                        applyNodeFreq(context, cluster, isMin = false, freqKhz = finalMax)
                    } else {
                        setPowerHalLock(cluster.powerHalMaxNode, false)
                    }
                }
            } else {
                setPowerHalLock(cluster.powerHalMaxNode, false)
                setPowerHalLock(cluster.powerHalMinNode, false)
            }

            if (!savedGov.isNullOrBlank()) {
                FileUtils.writeLine(node(cluster, "scaling_governor"), savedGov)
            }
        }
    }

    fun formatFreqMhz(freqKhz: Int): String =
        String.format(Locale.US, "%d MHz", freqKhz / 1000)

    fun formatFreqKhz(freqKhz: Int): String {
        return if (freqKhz >= 1_000_000) {
            String.format(Locale.US, "%.2f GHz", freqKhz / 1_000_000f)
        } else {
            String.format(Locale.US, "%d MHz", freqKhz / 1000)
        }
    }
}
