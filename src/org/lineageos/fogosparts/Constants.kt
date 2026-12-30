/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts

const val PREF_BYPASS_CHARGING_MODE = "bypass_charging_mode"

// Moto G34 (fogos) adaptive charging driver.
// Kernel semantics: "1" = charging enabled (normal), "0" = charging disabled (bypass).
const val BYPASS_CHARGING_NODE =
    "/sys/module/qpnp_adaptive_charge/parameters/charging_enabled"
const val CHARGE_UPPER_LIMIT_NODE =
    "/sys/module/qpnp_adaptive_charge/parameters/upper_limit"
const val CHARGE_LOWER_LIMIT_NODE =
    "/sys/module/qpnp_adaptive_charge/parameters/lower_limit"

// Moto G34 (fogos) mmi-smbcharger-iio battery power_supply nodes.
const val BATTERY_SYSFS_DIR = "/sys/class/power_supply/battery"
const val BATTERY_CURRENT_MAX_NODE = "$BATTERY_SYSFS_DIR/current_max"
const val BATTERY_CURRENT_NOW_NODE = "$BATTERY_SYSFS_DIR/current_now"
const val BATTERY_VOLTAGE_NOW_NODE = "$BATTERY_SYSFS_DIR/voltage_now"
const val BATTERY_TEMP_NODE = "$BATTERY_SYSFS_DIR/temp"
const val BATTERY_CAPACITY_NODE = "$BATTERY_SYSFS_DIR/capacity"
const val BATTERY_STATUS_NODE = "$BATTERY_SYSFS_DIR/status"

// SharedPreferences keys for battery charging current limit and thermal ceiling.
// -1 means managed by the system normally.
const val PREF_CHARGE_CURRENT_LIMIT_MA = "charge_current_limit_ma"
const val PREF_CHARGE_LIMIT_ENABLED = "charge_limit_enabled"
const val PREF_CHARGE_LIMIT_PERCENT = "charge_limit_percent"
const val PREF_THERMAL_CEILING_C = "thermal_ceiling_c"

// --- Picture control (KCAL) ---
// Exposed by the SDE display driver at /sys/devices/platform/kcal_ctrl.0/
// (kernel: techpack: display: sde: Introduce KCAL color control)
const val KCAL_DIR = "/sys/devices/platform/kcal_ctrl.0"

const val PREF_KCAL_ENABLED = "kcal_enabled"
const val PREF_KCAL_HUE = "kcal_hue"
const val PREF_KCAL_SAT = "kcal_sat"
const val PREF_KCAL_VAL = "kcal_val"
const val PREF_KCAL_CONT = "kcal_cont"
