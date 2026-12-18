/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts

import android.os.Bundle
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import org.lineageos.fogosparts.audio.ViperAudioController
import org.lineageos.fogosparts.kernel.GpuControlUtils
import org.lineageos.fogosparts.kernel.KernelControlUtils
import org.lineageos.fogosparts.kernel.ProfileControlUtils
import org.lineageos.fogosparts.power.BatteryControlUtils
import org.lineageos.fogosparts.power.BypassChargingUtils

/**
 * Top-level MotoParts preference fragment showing Battery and Display sections.
 */
class MotoPartsFragment : SettingsBasePreferenceFragment() {

    private var batteryPref: Preference? = null
    private var displayPref: Preference? = null
    private var audioPref: Preference? = null
    private var kernelPref: Preference? = null
    private var gpuPref: Preference? = null
    private var profilesPref: Preference? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.motoparts_settings, rootKey)
        batteryPref = findPreference("motoparts_battery")
        displayPref = findPreference("motoparts_display")
        audioPref = findPreference("motoparts_audio")
        kernelPref = findPreference("motoparts_kernel")
        gpuPref = findPreference("motoparts_gpu")
        profilesPref = findPreference("motoparts_profiles")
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

        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val kcalEnabled = prefs.getBoolean(PREF_KCAL_ENABLED, true)
        displayPref?.setSummary(
            if (kcalEnabled) R.string.motoparts_display_summary else R.string.kcal_enable_off
        )

        val v4aOn = ViperAudioController.isMasterEnabled(ctx)
        audioPref?.setSummary(
            if (v4aOn) R.string.motoparts_audio_summary_on else R.string.motoparts_audio_summary_off
        )

        val littleMax = KernelControlUtils.formatFreqKhz(
            KernelControlUtils.getMaxFreq(KernelControlUtils.Cluster.LITTLE)
        )
        val bigMax = KernelControlUtils.formatFreqKhz(
            KernelControlUtils.getMaxFreq(KernelControlUtils.Cluster.BIG)
        )
        val littleGov = KernelControlUtils.getGovernor(KernelControlUtils.Cluster.LITTLE)
        val onlineCount = KernelControlUtils.getOnlineCoreCount()
        kernelPref?.summary = "$littleMax / $bigMax \u2022 $littleGov \u2022 " +
            getString(R.string.kernel_cores_online_fmt, onlineCount, KernelControlUtils.TOTAL_CORES)

        val gpuMax = GpuControlUtils.formatFreqMhz(GpuControlUtils.getMaxFreqHz())
        val gpuGov = GpuControlUtils.getGovernor()
        gpuPref?.summary = "$gpuMax \u2022 $gpuGov"

        val profileTitle = getString(ProfileControlUtils.getTitleRes(ProfileControlUtils.getMode(ctx)))
        profilesPref?.summary = profileTitle
    }
}
