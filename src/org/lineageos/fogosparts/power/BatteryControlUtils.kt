/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.power

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.preference.PreferenceManager
import kotlin.math.abs
import kotlin.math.roundToInt
import org.lineageos.fogosparts.BATTERY_CAPACITY_NODE
import org.lineageos.fogosparts.BATTERY_CURRENT_MAX_NODE
import org.lineageos.fogosparts.BATTERY_CURRENT_NOW_NODE
import org.lineageos.fogosparts.BATTERY_STATUS_NODE
import org.lineageos.fogosparts.BATTERY_TEMP_NODE
import org.lineageos.fogosparts.BATTERY_VOLTAGE_NOW_NODE
import org.lineageos.fogosparts.CHARGE_LOWER_LIMIT_NODE
import org.lineageos.fogosparts.CHARGE_UPPER_LIMIT_NODE
import org.lineageos.fogosparts.FileUtils
import org.lineageos.fogosparts.PREF_CHARGE_CURRENT_LIMIT_MA
import org.lineageos.fogosparts.PREF_CHARGE_LIMIT_ENABLED
import org.lineageos.fogosparts.PREF_CHARGE_LIMIT_PERCENT
import org.lineageos.fogosparts.PREF_THERMAL_CEILING_C

data class BatteryTelemetry(
    val capacityPercent: Int,
    val status: String,
    val currentMa: Int,
    val powerWatts: Double,
    val tempCelsius: Double,
    val isPlugged: Boolean,
)

/**
 * Hardware control and telemetry helper for Moto G34 (fogos) battery and charging.
 *
 * Uses /sys/class/power_supply/battery/current_max (mmi-smbcharger-iio POWER_SUPPLY_PROP_CURRENT_MAX):
 * - Positive uA values vote on FCC via MMI_VOTER while preserving hardware/JEITA safety limits.
 * - -1 clears the MMI_VOTER vote so the system controls charging current normally.
 */
object BatteryControlUtils {

    const val SYSTEM_DEFAULT = -1

    // Moto G34 (fogos) max fast-charge current from fogos-charger.dtsi (qcom,fcc-max-ua = 4000000)
    const val MIN_CURRENT_MA = 500
    const val MAX_CURRENT_MA = 4000
    const val STEP_CURRENT_MA = 250

    // Presets tailored to Moto G34 (20W TurboPower max)
    const val PRESET_SLOW_MA = 1500
    const val PRESET_TURBO_MA = 4000

    // Thermal ceiling range in Celsius (2 C hysteresis for resume)
    const val MIN_THERMAL_C = 36
    const val MAX_THERMAL_C = 48
    const val THERMAL_HYSTERESIS_C = 2
    const val THERMAL_THROTTLE_MA = 1000

    // Battery percentage charging limit (qpnp_adaptive_charge upper_limit / lower_limit)
    const val MIN_CHARGE_LIMIT_PERCENT = 50
    const val MAX_CHARGE_LIMIT_PERCENT = 100
    const val DEFAULT_CHARGE_LIMIT_PERCENT = 80
    const val CHARGE_LIMIT_HYSTERESIS_PERCENT = 5

    fun isChargeLimitSupported(): Boolean =
        FileUtils.fileExists(CHARGE_UPPER_LIMIT_NODE) && FileUtils.fileExists(CHARGE_LOWER_LIMIT_NODE)

    fun isChargeLimitEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(PREF_CHARGE_LIMIT_ENABLED, false)

    fun getChargeLimitPercent(context: Context): Int {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val saved = prefs.getInt(PREF_CHARGE_LIMIT_PERCENT, DEFAULT_CHARGE_LIMIT_PERCENT)
        val normalized = if (saved < 0) DEFAULT_CHARGE_LIMIT_PERCENT else saved
        return normalized.coerceIn(MIN_CHARGE_LIMIT_PERCENT, MAX_CHARGE_LIMIT_PERCENT)
    }

    fun setChargeLimitEnabled(context: Context, enabled: Boolean): Boolean {
        val target = if (enabled) getChargeLimitPercent(context) else SYSTEM_DEFAULT
        val ok = applyChargeLimit(target)
        if (ok) {
            PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putBoolean(PREF_CHARGE_LIMIT_ENABLED, enabled)
                .apply()
        }
        return ok
    }

    fun setChargeLimitPercent(context: Context, limitPercent: Int): Boolean {
        val normalized = limitPercent.coerceIn(MIN_CHARGE_LIMIT_PERCENT, MAX_CHARGE_LIMIT_PERCENT)
        val enabled = isChargeLimitEnabled(context)
        if (enabled && !applyChargeLimit(normalized)) {
            return false
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putInt(PREF_CHARGE_LIMIT_PERCENT, normalized)
            .apply()
        return true
    }

    fun applyChargeLimit(limitPercent: Int): Boolean {
        if (!isChargeLimitSupported()) return false
        if (limitPercent == SYSTEM_DEFAULT) {
            // Clear lower_limit first so the kernel accepts upper_limit = -1.
            val okLower = FileUtils.writeLine(CHARGE_LOWER_LIMIT_NODE, "-1")
            val okUpper = FileUtils.writeLine(CHARGE_UPPER_LIMIT_NODE, "-1")
            return okLower && okUpper
        }
        val upper = limitPercent.coerceIn(MIN_CHARGE_LIMIT_PERCENT, MAX_CHARGE_LIMIT_PERCENT)
        val lower = (upper - CHARGE_LIMIT_HYSTERESIS_PERCENT).coerceAtLeast(1)
        // Clear lower_limit first so lowering upper_limit below the previous lower_limit works.
        if (!FileUtils.writeLine(CHARGE_LOWER_LIMIT_NODE, "-1")) return false
        if (!FileUtils.writeLine(CHARGE_UPPER_LIMIT_NODE, upper.toString())) return false
        return FileUtils.writeLine(CHARGE_LOWER_LIMIT_NODE, lower.toString())
    }

    fun isCurrentLimitSupported(): Boolean = FileUtils.fileExists(BATTERY_CURRENT_MAX_NODE)

    fun getCurrentLimitMa(context: Context): Int {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val saved = prefs.getInt(PREF_CHARGE_CURRENT_LIMIT_MA, SYSTEM_DEFAULT)
        return if (saved == SYSTEM_DEFAULT) SYSTEM_DEFAULT else clampCurrentMa(saved)
    }

    fun setCurrentLimitMa(context: Context, limitMa: Int): Boolean {
        val normalized = if (limitMa < 0) SYSTEM_DEFAULT else clampCurrentMa(limitMa)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putInt(PREF_CHARGE_CURRENT_LIMIT_MA, normalized)
            .apply()
        return applyEffectiveCurrentLimit(context, ThermalCeilingMonitor.isThrottling())
    }

    fun getThermalCeilingC(context: Context): Int {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val saved = prefs.getInt(PREF_THERMAL_CEILING_C, SYSTEM_DEFAULT)
        return if (saved == SYSTEM_DEFAULT) SYSTEM_DEFAULT else saved.coerceIn(MIN_THERMAL_C, MAX_THERMAL_C)
    }

    fun setThermalCeilingC(context: Context, ceilingC: Int) {
        val normalized = if (ceilingC < 0) SYSTEM_DEFAULT else ceilingC.coerceIn(MIN_THERMAL_C, MAX_THERMAL_C)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putInt(PREF_THERMAL_CEILING_C, normalized)
            .apply()
        ThermalCeilingMonitor.syncState(context)
    }

    fun applyEffectiveCurrentLimit(context: Context, thermalThrottled: Boolean): Boolean {
        val userLimit = getCurrentLimitMa(context)
        val effectiveMa = when {
            thermalThrottled && userLimit != SYSTEM_DEFAULT -> minOf(userLimit, THERMAL_THROTTLE_MA)
            thermalThrottled -> THERMAL_THROTTLE_MA
            else -> userLimit
        }
        val kernelValue = if (effectiveMa < 0) "-1" else (effectiveMa * 1000).toString()
        return FileUtils.writeLine(BATTERY_CURRENT_MAX_NODE, kernelValue)
    }

    fun readHardwareCurrentMaxMa(): Int? {
        val ua = FileUtils.readOneLine(BATTERY_CURRENT_MAX_NODE)?.trim()?.toIntOrNull() ?: return null
        return if (ua > 0) ua / 1000 else null
    }

    fun readBatteryTempDeciC(context: Context): Int? {
        val sysfs = FileUtils.readOneLine(BATTERY_TEMP_NODE)?.trim()?.toIntOrNull()
        if (sysfs != null) return sysfs
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it >= 0 }
    }

    fun readTelemetry(context: Context): BatteryTelemetry {
        val stickyIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = context.getSystemService(BatteryManager::class.java)

        val capacity = FileUtils.readOneLine(BATTERY_CAPACITY_NODE)?.trim()?.toIntOrNull()
            ?: bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
            ?: stickyIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
            ?: 0

        val status = FileUtils.readOneLine(BATTERY_STATUS_NODE)?.trim()?.takeIf { it.isNotEmpty() }
            ?: when (stickyIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
                BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                BatteryManager.BATTERY_STATUS_FULL -> "Full"
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
                else -> "Discharging"
            }

        val currentNowUa = FileUtils.readOneLine(BATTERY_CURRENT_NOW_NODE)?.trim()?.toLongOrNull()
            ?: bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            ?: 0L
        val currentMa = (abs(currentNowUa) / 1000L).toInt()

        val voltageNowUv = FileUtils.readOneLine(BATTERY_VOLTAGE_NOW_NODE)?.trim()?.toLongOrNull()
            ?: ((stickyIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0).toLong() * 1000L)
        val powerWatts = (abs(currentNowUa) / 1_000_000.0) * (voltageNowUv / 1_000_000.0)

        val tempDeciC = readBatteryTempDeciC(context) ?: 0
        val tempC = tempDeciC / 10.0

        val plugged = (stickyIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0

        return BatteryTelemetry(
            capacityPercent = capacity.coerceIn(0, 100),
            status = status,
            currentMa = currentMa,
            powerWatts = powerWatts,
            tempCelsius = tempC,
            isPlugged = plugged,
        )
    }

    fun restoreOnBoot(context: Context) {
        val userLimit = getCurrentLimitMa(context)
        if (userLimit != SYSTEM_DEFAULT) {
            applyEffectiveCurrentLimit(context, thermalThrottled = false)
        }
        if (isChargeLimitEnabled(context)) {
            applyChargeLimit(getChargeLimitPercent(context))
        }
        ThermalCeilingMonitor.syncState(context)
    }

    private fun clampCurrentMa(valueMa: Int): Int {
        val clamped = valueMa.coerceIn(MIN_CURRENT_MA, MAX_CURRENT_MA)
        val steps = ((clamped - MIN_CURRENT_MA).toFloat() / STEP_CURRENT_MA).roundToInt()
        return (MIN_CURRENT_MA + steps * STEP_CURRENT_MA).coerceIn(MIN_CURRENT_MA, MAX_CURRENT_MA)
    }
}
