/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.content.Context
import android.os.SystemProperties
import androidx.preference.PreferenceManager
import java.io.File
import java.util.Locale
import org.lineageos.fogosparts.FileUtils

/**
 * SM6375 (Moto G34 / fogos) CPU cluster frequency, governor, and core hotplug controller.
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
        val powerHalMinNode: String,
        val powerHalMaxNode: String,
    ) {
        LITTLE(
            id = "little",
            policyDir = "/sys/devices/system/cpu/cpufreq/policy0",
            fallbackDir = "/sys/devices/system/cpu/cpu0/cpufreq",
            cores = 0..5,
            powerHalMinNode = "CPULittleClusterMinFreq",
            powerHalMaxNode = "CPULittleClusterMaxFreq",
        ),
        BIG(
            id = "big",
            policyDir = "/sys/devices/system/cpu/cpufreq/policy6",
            fallbackDir = "/sys/devices/system/cpu/cpu6/cpufreq",
            cores = 6..7,
            powerHalMinNode = "CPUBigClusterMinFreq",
            powerHalMaxNode = "CPUBigClusterMaxFreq",
        ),
    }

    const val TOTAL_CORES = 8
    private const val THERMAL_ZONE_MAX_INDEX = 49
    private val cachedCpuTempPaths = HashMap<Cluster, String?>()

    private const val NODE_MSM_PERF_MIN = "/sys/kernel/msm_performance/parameters/cpu_min_freq"
    private const val NODE_MSM_PERF_MAX = "/sys/kernel/msm_performance/parameters/cpu_max_freq"
    private const val MSM_PERF_MAX_UNBOUNDED = 2_147_483_647
    private const val POWERHAL_LOCK_PROP_PREFIX = "persist.sys.motoparts.lock."

    const val PREF_CPU_APPLY_ON_BOOT = "kernel_cpu_apply_on_boot"
    private const val PREF_MIN_FREQ_PREFIX = "kernel_min_freq_"
    private const val PREF_MAX_FREQ_PREFIX = "kernel_max_freq_"
    private const val PREF_GOV_PREFIX = "kernel_gov_"
    private const val PREF_CORE_ONLINE_PREFIX = "kernel_core_online_"

    fun setPowerHalLock(nodeName: String, locked: Boolean) {
        runCatching {
            SystemProperties.set("$POWERHAL_LOCK_PROP_PREFIX$nodeName", if (locked) "true" else "false")
        }
    }

    fun isPowerHalLocked(nodeName: String): Boolean {
        return runCatching {
            SystemProperties.getBoolean("$POWERHAL_LOCK_PROP_PREFIX$nodeName", false)
        }.getOrDefault(false)
    }

    private fun readMsmPerfFreq(path: String, coreId: Int): Int? {
        val raw = FileUtils.readOneLine(path)?.trim() ?: return null
        val prefix = "$coreId:"
        for (token in raw.split(Regex("\\s+"))) {
            if (token.startsWith(prefix)) {
                return token.substring(prefix.length).toIntOrNull()
            }
        }
        return null
    }

    private fun writeMsmPerfClusterFreq(path: String, cluster: Cluster, value: Int): Boolean {
        val payload = cluster.cores.joinToString(" ") { "$it:$value" }
        return FileUtils.writeLine(path, payload)
    }

    private val FALLBACK_LITTLE_FREQS = listOf(
        576000, 691200, 940800, 1113600, 1305600, 1516800, 1651200, 1804800,
    )
    private val FALLBACK_BIG_FREQS = listOf(
        691200, 940800, 1190400, 1401600, 1651200, 1804800, 2016000, 2208000,
    )
    private val FALLBACK_GOVERNORS = listOf("walt", "schedutil", "performance", "powersave")

    private fun resolveDir(cluster: Cluster): String {
        return if (File(cluster.policyDir).exists()) cluster.policyDir else cluster.fallbackDir
    }

    private fun node(cluster: Cluster, file: String): String = "${resolveDir(cluster)}/$file"

    fun isClusterAvailable(cluster: Cluster): Boolean = File(node(cluster, "scaling_min_freq")).exists()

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
        val raw = FileUtils.readOneLine(node(cluster, "scaling_available_frequencies"))
        val parsed = raw?.trim()
            ?.split(Regex("\\s+"))
            ?.mapNotNull { it.toIntOrNull() }
            ?.distinct()
            ?.sorted()
            .orEmpty()
        return if (parsed.isNotEmpty()) {
            parsed
        } else {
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
        val msmMin = readMsmPerfFreq(NODE_MSM_PERF_MIN, cluster.cores.first)
        if (msmMin != null && msmMin > 0) return msmMin
        val hw = FileUtils.readOneLine(node(cluster, "scaling_min_freq"))?.trim()?.toIntOrNull()
        if (hw != null) return hw
        return FileUtils.readOneLine(node(cluster, "cpuinfo_min_freq"))?.trim()?.toIntOrNull()
            ?: getAvailableFrequencies(cluster).first()
    }

    fun getMaxFreq(cluster: Cluster): Int {
        val hw = FileUtils.readOneLine(node(cluster, "scaling_max_freq"))?.trim()?.toIntOrNull()
            ?: FileUtils.readOneLine(node(cluster, "cpuinfo_max_freq"))?.trim()?.toIntOrNull()
            ?: getAvailableFrequencies(cluster).last()
        val msmMax = readMsmPerfFreq(NODE_MSM_PERF_MAX, cluster.cores.first)
        if (msmMax != null && msmMax in 1 until MSM_PERF_MAX_UNBOUNDED) {
            return minOf(msmMax, hw)
        }
        return hw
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
        return FileUtils.readOneLine(node(cluster, "scaling_governor"))?.trim()?.takeIf { it.isNotEmpty() }
            ?: "walt"
    }

    fun setMinFreq(context: Context, cluster: Cluster, freqKhz: Int): Boolean {
        val curMax = getMaxFreq(cluster)
        if (freqKhz > curMax) {
            setMaxFreq(context, cluster, freqKhz)
        }
        setPowerHalLock(cluster.powerHalMinNode, true)
        val qosOk = writeMsmPerfClusterFreq(NODE_MSM_PERF_MIN, cluster, freqKhz)
        val sysfsOk = FileUtils.writeLine(node(cluster, "scaling_min_freq"), freqKhz.toString())
        val ok = qosOk || sysfsOk
        if (ok) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putInt("$PREF_MIN_FREQ_PREFIX${cluster.id}", freqKhz)
                .apply()
        } else {
            setPowerHalLock(cluster.powerHalMinNode, false)
        }
        return ok
    }

    fun setMaxFreq(context: Context, cluster: Cluster, freqKhz: Int): Boolean {
        val curMin = getMinFreq(cluster)
        if (freqKhz < curMin) {
            setMinFreq(context, cluster, freqKhz)
        }
        setPowerHalLock(cluster.powerHalMaxNode, true)
        val qosOk = writeMsmPerfClusterFreq(NODE_MSM_PERF_MAX, cluster, freqKhz)
        val sysfsOk = FileUtils.writeLine(node(cluster, "scaling_max_freq"), freqKhz.toString())
        val ok = qosOk || sysfsOk
        if (ok) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putInt("$PREF_MAX_FREQ_PREFIX${cluster.id}", freqKhz)
                .apply()
        } else {
            setPowerHalLock(cluster.powerHalMaxNode, false)
        }
        return ok
    }

    fun hasCustomMinFreq(context: Context, cluster: Cluster): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .contains("$PREF_MIN_FREQ_PREFIX${cluster.id}")

    fun hasCustomMaxFreq(context: Context, cluster: Cluster): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .contains("$PREF_MAX_FREQ_PREFIX${cluster.id}")

    fun resetMinFreqToDefault(context: Context, cluster: Cluster): Boolean {
        val hwMin = getHardwareMinFreq(cluster)
        val curMax = getMaxFreq(cluster)
        if (hwMin > curMax) {
            resetMaxFreqToDefault(context, cluster)
        }
        writeMsmPerfClusterFreq(NODE_MSM_PERF_MIN, cluster, 0)
        val ok = FileUtils.writeLine(node(cluster, "scaling_min_freq"), hwMin.toString())
        setPowerHalLock(cluster.powerHalMinNode, false)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .remove("$PREF_MIN_FREQ_PREFIX${cluster.id}")
            .apply()
        return ok
    }

    fun resetMaxFreqToDefault(context: Context, cluster: Cluster): Boolean {
        val hwMax = getHardwareMaxFreq(cluster)
        writeMsmPerfClusterFreq(NODE_MSM_PERF_MAX, cluster, MSM_PERF_MAX_UNBOUNDED)
        val ok = FileUtils.writeLine(node(cluster, "scaling_max_freq"), hwMax.toString())
        setPowerHalLock(cluster.powerHalMaxNode, false)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .remove("$PREF_MAX_FREQ_PREFIX${cluster.id}")
            .apply()
        return ok
    }

    fun setGovernor(context: Context, cluster: Cluster, governor: String): Boolean {
        val ok = FileUtils.writeLine(node(cluster, "scaling_governor"), governor)
        if (ok) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString("$PREF_GOV_PREFIX${cluster.id}", governor)
                .apply()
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
        val ok = FileUtils.writeLine("/sys/devices/system/cpu/cpu$core/online", if (online) "1" else "0")
        if (ok) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putBoolean("$PREF_CORE_ONLINE_PREFIX$core", online)
                .apply()
        }
        return ok
    }

    fun getOnlineCoreCount(): Int = (0 until TOTAL_CORES).count { isCoreOnline(it) }

    fun getCoreFreqKhz(core: Int): Int? {
        if (!isCoreOnline(core)) return null
        return FileUtils.readOneLine("/sys/devices/system/cpu/cpu$core/cpufreq/scaling_cur_freq")
            ?.trim()?.toIntOrNull()
    }

    fun isApplyOnBoot(context: Context): Boolean {
        return PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(PREF_CPU_APPLY_ON_BOOT, false)
    }

    fun setApplyOnBoot(context: Context, enabled: Boolean) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val editor = prefs.edit().putBoolean(PREF_CPU_APPLY_ON_BOOT, enabled)
        if (enabled) {
            for (cluster in Cluster.entries) {
                editor.putString("$PREF_GOV_PREFIX${cluster.id}", getGovernor(cluster))
            }
            for (core in 1 until TOTAL_CORES) {
                editor.putBoolean("$PREF_CORE_ONLINE_PREFIX$core", isCoreOnline(core))
            }
        }
        editor.apply()
    }

    fun resetToDefaults(context: Context) {
        val editor = PreferenceManager.getDefaultSharedPreferences(context).edit()
        for (core in 1 until TOTAL_CORES) {
            FileUtils.writeLine("/sys/devices/system/cpu/cpu$core/online", "1")
            editor.remove("$PREF_CORE_ONLINE_PREFIX$core")
        }
        for (cluster in Cluster.entries) {
            val hwMin = getHardwareMinFreq(cluster)
            val hwMax = getHardwareMaxFreq(cluster)
            val availGovs = getAvailableGovernors(cluster)
            val defaultGov = when {
                "walt" in availGovs -> "walt"
                "schedutil" in availGovs -> "schedutil"
                else -> availGovs.firstOrNull() ?: "walt"
            }
            writeMsmPerfClusterFreq(NODE_MSM_PERF_MAX, cluster, MSM_PERF_MAX_UNBOUNDED)
            writeMsmPerfClusterFreq(NODE_MSM_PERF_MIN, cluster, 0)
            FileUtils.writeLine(node(cluster, "scaling_max_freq"), hwMax.toString())
            FileUtils.writeLine(node(cluster, "scaling_min_freq"), hwMin.toString())
            FileUtils.writeLine(node(cluster, "scaling_governor"), defaultGov)
            setPowerHalLock(cluster.powerHalMaxNode, false)
            setPowerHalLock(cluster.powerHalMinNode, false)
            editor.remove("$PREF_MIN_FREQ_PREFIX${cluster.id}")
            editor.remove("$PREF_MAX_FREQ_PREFIX${cluster.id}")
            editor.remove("$PREF_GOV_PREFIX${cluster.id}")
        }
        editor.apply()
    }

    fun restoreOnBoot(context: Context) {
        if (!isApplyOnBoot(context)) {
            for (cluster in Cluster.entries) {
                setPowerHalLock(cluster.powerHalMaxNode, false)
                setPowerHalLock(cluster.powerHalMinNode, false)
            }
            return
        }
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        for (core in 1 until TOTAL_CORES) {
            val online = prefs.getBoolean("$PREF_CORE_ONLINE_PREFIX$core", true)
            FileUtils.writeLine("/sys/devices/system/cpu/cpu$core/online", if (online) "1" else "0")
        }
        for (cluster in Cluster.entries) {
            val max = prefs.getInt("$PREF_MAX_FREQ_PREFIX${cluster.id}", -1)
            val min = prefs.getInt("$PREF_MIN_FREQ_PREFIX${cluster.id}", -1)
            val gov = prefs.getString("$PREF_GOV_PREFIX${cluster.id}", null)
            if (max > 0) {
                setMaxFreq(context, cluster, max)
            } else {
                setPowerHalLock(cluster.powerHalMaxNode, false)
            }
            if (min > 0) {
                setMinFreq(context, cluster, min)
            } else {
                setPowerHalLock(cluster.powerHalMinNode, false)
            }
            if (!gov.isNullOrBlank()) FileUtils.writeLine(node(cluster, "scaling_governor"), gov)
        }
    }

    fun formatFreqKhz(freqKhz: Int): String {
        return if (freqKhz >= 1_000_000) {
            String.format(Locale.US, "%.2f GHz", freqKhz / 1_000_000f)
        } else {
            String.format(Locale.US, "%d MHz", freqKhz / 1000)
        }
    }
}
