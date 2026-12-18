/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import java.util.Locale
import org.lineageos.fogosparts.audio.AudioSettingsActivity
import org.lineageos.fogosparts.audio.ViperAudioController
import org.lineageos.fogosparts.display.DisplaySettingsActivity
import org.lineageos.fogosparts.kernel.GpuControlUtils
import org.lineageos.fogosparts.kernel.GpuManagerActivity
import org.lineageos.fogosparts.kernel.KernelControlUtils
import org.lineageos.fogosparts.kernel.KernelManagerActivity
import org.lineageos.fogosparts.kernel.ProfileControlUtils
import org.lineageos.fogosparts.kernel.ProfilesActivity
import org.lineageos.fogosparts.power.BatteryControlUtils
import org.lineageos.fogosparts.power.BatterySettingsActivity
import org.lineageos.fogosparts.power.BypassChargingUtils

/**
 * Top-level MotoParts Material 3 Expressive hub fragment linking to all tuning sections.
 */
class MotoPartsFragment : Fragment() {

    private lateinit var heroDeviceTitle: TextView
    private lateinit var heroStatBattery: TextView
    private lateinit var heroStatCpu: TextView
    private lateinit var heroStatProfile: TextView

    private lateinit var summaryBattery: TextView
    private lateinit var summaryDisplay: TextView
    private lateinit var summaryAudio: TextView
    private lateinit var summaryKernel: TextView
    private lateinit var summaryGpu: TextView
    private lateinit var summaryProfiles: TextView

    private lateinit var pillBattery: TextView
    private lateinit var pillDisplay: TextView
    private lateinit var pillAudio: TextView
    private lateinit var pillGpu: TextView
    private lateinit var pillProfiles: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_motoparts, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        heroDeviceTitle = view.findViewById(R.id.hub_device_title)
        heroStatBattery = view.findViewById(R.id.hub_stat_battery)
        heroStatCpu = view.findViewById(R.id.hub_stat_cpu)
        heroStatProfile = view.findViewById(R.id.hub_stat_profile)

        summaryBattery = view.findViewById(R.id.summary_hub_battery)
        summaryDisplay = view.findViewById(R.id.summary_hub_display)
        summaryAudio = view.findViewById(R.id.summary_hub_audio)
        summaryKernel = view.findViewById(R.id.summary_hub_kernel)
        summaryGpu = view.findViewById(R.id.summary_hub_gpu)
        summaryProfiles = view.findViewById(R.id.summary_hub_profiles)

        pillBattery = view.findViewById(R.id.pill_hub_battery)
        pillDisplay = view.findViewById(R.id.pill_hub_display)
        pillAudio = view.findViewById(R.id.pill_hub_audio)
        pillGpu = view.findViewById(R.id.pill_hub_gpu)
        pillProfiles = view.findViewById(R.id.pill_hub_profiles)

        if (!Build.MODEL.isNullOrBlank()) {
            heroDeviceTitle.text = Build.MODEL
        }

        bindLaunchCard(view, R.id.card_hub_battery, BatterySettingsActivity::class.java)
        bindLaunchCard(view, R.id.card_hub_display, DisplaySettingsActivity::class.java)
        bindLaunchCard(view, R.id.card_hub_audio, AudioSettingsActivity::class.java)
        bindLaunchCard(view, R.id.card_hub_kernel, KernelManagerActivity::class.java)
        bindLaunchCard(view, R.id.card_hub_gpu, GpuManagerActivity::class.java)
        bindLaunchCard(view, R.id.card_hub_profiles, ProfilesActivity::class.java)
    }

    private fun bindLaunchCard(root: View, id: Int, target: Class<*>) {
        root.findViewById<View>(id).setOnClickListener { card ->
            card.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            startActivity(Intent(requireContext(), target))
        }
    }

    override fun onResume() {
        super.onResume()
        val ctx = requireContext()

        val capacity = FileUtils.readOneLine(BATTERY_CAPACITY_NODE)?.trim()?.toIntOrNull()
        val isBypass = BypassChargingUtils.getMode(ctx) == BypassChargingUtils.MODE_BYPASS
        val limitMa = BatteryControlUtils.getCurrentLimitMa(ctx)
        heroStatBattery.text = when {
            isBypass -> getString(R.string.motoparts_pill_bypass)
            capacity != null -> "$capacity%"
            else -> "--%"
        }
        pillBattery.text = when {
            isBypass -> getString(R.string.motoparts_pill_bypass)
            limitMa != BatteryControlUtils.SYSTEM_DEFAULT ->
                String.format(Locale.US, "%.1fA", limitMa / 1000f)
            capacity != null -> "$capacity%"
            else -> getString(R.string.motoparts_pill_on)
        }
        summaryBattery.text = when {
            isBypass -> getString(R.string.bypass_charging_switch_on)
            limitMa != BatteryControlUtils.SYSTEM_DEFAULT ->
                getString(R.string.charging_current_limit_pill_ma, limitMa)
            else -> getString(R.string.motoparts_battery_summary)
        }

        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val kcalEnabled = prefs.getBoolean(PREF_KCAL_ENABLED, true)
        summaryDisplay.setText(
            if (kcalEnabled) R.string.motoparts_display_summary else R.string.kcal_enable_off
        )
        pillDisplay.setText(if (kcalEnabled) R.string.motoparts_pill_on else R.string.motoparts_pill_off)

        val v4aOn = ViperAudioController.isMasterEnabled(ctx)
        summaryAudio.setText(
            if (v4aOn) R.string.motoparts_audio_summary_on else R.string.motoparts_audio_summary_off
        )
        pillAudio.setText(if (v4aOn) R.string.motoparts_pill_on else R.string.motoparts_pill_off)

        val littleMaxKhz = KernelControlUtils.getMaxFreq(KernelControlUtils.Cluster.LITTLE)
        val bigMaxKhz = KernelControlUtils.getMaxFreq(KernelControlUtils.Cluster.BIG)
        val littleMax = KernelControlUtils.formatFreqKhz(littleMaxKhz)
        val bigMax = KernelControlUtils.formatFreqKhz(bigMaxKhz)
        val littleGov = KernelControlUtils.getGovernor(KernelControlUtils.Cluster.LITTLE)
        val onlineCount = KernelControlUtils.getOnlineCoreCount()
        heroStatCpu.text = String.format(Locale.US, "%.1f GHz", bigMaxKhz / 1_000_000f)
        summaryKernel.text = "$littleMax / $bigMax \u2022 $littleGov \u2022 " +
            getString(R.string.kernel_cores_online_fmt, onlineCount, KernelControlUtils.TOTAL_CORES)

        val gpuMax = GpuControlUtils.formatFreqMhz(GpuControlUtils.getMaxFreqHz())
        val gpuGov = GpuControlUtils.getGovernor()
        summaryGpu.text = gpuGov
        pillGpu.text = gpuMax

        val profileTitle = getString(ProfileControlUtils.getTitleRes(ProfileControlUtils.getMode(ctx)))
        heroStatProfile.text = profileTitle
        summaryProfiles.setText(R.string.motoparts_profiles_summary)
        pillProfiles.text = profileTitle
    }
}
