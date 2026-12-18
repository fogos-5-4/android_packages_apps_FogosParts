/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts

import android.os.Bundle
import androidx.preference.Preference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import org.lineageos.fogosparts.power.BatteryControlUtils
import org.lineageos.fogosparts.power.BypassChargingUtils

/**
 * Top-level MotoParts preference fragment hosting device control sections.
 */
class MotoPartsFragment : SettingsBasePreferenceFragment() {

    private var batteryPref: Preference? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.motoparts_settings, rootKey)
        batteryPref = findPreference("motoparts_battery")
    }

    override fun onResume() {
        super.onResume()
        val ctx = requireContext()

        val isBypass = BypassChargingUtils.getMode(ctx) == BypassChargingUtils.MODE_BYPASS
        val limitMa = BatteryControlUtils.getCurrentLimitMa(ctx)
        batteryPref?.summary = when {
            isBypass -> getString(R.string.bypass_charging_switch_on)
            limitMa != BatteryControlUtils.SYSTEM_DEFAULT ->
                getString(R.string.charging_current_limit_pill_ma, limitMa)
            else -> getString(R.string.motoparts_battery_summary)
        }
    }
}
