/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.power

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import java.util.Locale
import org.lineageos.fogosparts.R
import org.lineageos.fogosparts.UiUtils

/**
 * Material 3 Expressive Battery & Charging screen:
 * - Live battery telemetry hero card (level, status, current mA, power W, temperature C)
 * - Charging Current Limit slider (500-4000 mA for Moto G34) + inline system-default reset
 * - 3 Quick Presets: Slow (1500 mA), Turbo (4000 mA / 20W), Default (system-controlled)
 * - Thermal Ceiling slider (36-48 C) + inline system-default reset
 * - Bypass Charging switch
 */
class BatterySettingsFragment : Fragment() {

    private val handler = Handler(Looper.getMainLooper())
    private var isUpdatingUi = false

    private lateinit var heroBatteryIcon: ImageView
    private lateinit var heroStatusText: TextView
    private lateinit var heroTargetText: TextView
    private lateinit var heroCurrentValue: TextView
    private lateinit var heroPowerValue: TextView
    private lateinit var heroTempValue: TextView

    private lateinit var currentLimitPill: TextView
    private lateinit var currentLimitSummary: TextView
    private lateinit var currentLimitSlider: Slider
    private lateinit var btnResetCurrentLimit: ImageButton

    private lateinit var presetSlow: TextView
    private lateinit var presetTurbo: TextView
    private lateinit var presetDefault: TextView
    private lateinit var presetViews: List<TextView>

    private lateinit var chargeLimitCard: View
    private lateinit var chargeLimitHeader: View
    private lateinit var chargeLimitPill: TextView
    private lateinit var chargeLimitSummary: TextView
    private lateinit var chargeLimitSlider: Slider
    private lateinit var chargeLimitSwitch: MaterialSwitch

    private lateinit var thermalCeilingPill: TextView
    private lateinit var thermalCeilingSummary: TextView
    private lateinit var thermalCeilingSlider: Slider
    private lateinit var btnResetThermalCeiling: ImageButton

    private lateinit var bypassCard: View
    private lateinit var bypassSummary: TextView
    private lateinit var bypassSwitch: MaterialSwitch

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshTelemetryAndStates()
            handler.postDelayed(this, TELEMETRY_REFRESH_MS)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_battery_settings, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        heroBatteryIcon = view.findViewById(R.id.hero_battery_icon)
        heroStatusText = view.findViewById(R.id.hero_status_text)
        heroTargetText = view.findViewById(R.id.hero_target_text)
        heroCurrentValue = view.findViewById(R.id.hero_current_value)
        heroPowerValue = view.findViewById(R.id.hero_power_value)
        heroTempValue = view.findViewById(R.id.hero_temp_value)

        currentLimitPill = view.findViewById(R.id.current_limit_pill)
        currentLimitSummary = view.findViewById(R.id.current_limit_summary)
        currentLimitSlider = view.findViewById(R.id.current_limit_slider)
        btnResetCurrentLimit = view.findViewById(R.id.btn_reset_current_limit)

        presetSlow = view.findViewById(R.id.preset_slow)
        presetTurbo = view.findViewById(R.id.preset_turbo)
        presetDefault = view.findViewById(R.id.preset_default)
        presetViews = listOf(presetSlow, presetTurbo, presetDefault)

        chargeLimitCard = view.findViewById(R.id.charge_limit_card)
        chargeLimitHeader = view.findViewById(R.id.charge_limit_header)
        chargeLimitPill = view.findViewById(R.id.charge_limit_pill)
        chargeLimitSummary = view.findViewById(R.id.charge_limit_summary)
        chargeLimitSlider = view.findViewById(R.id.charge_limit_slider)
        chargeLimitSwitch = view.findViewById(R.id.charge_limit_switch)

        thermalCeilingPill = view.findViewById(R.id.thermal_ceiling_pill)
        thermalCeilingSummary = view.findViewById(R.id.thermal_ceiling_summary)
        thermalCeilingSlider = view.findViewById(R.id.thermal_ceiling_slider)
        btnResetThermalCeiling = view.findViewById(R.id.btn_reset_thermal_ceiling)

        bypassCard = view.findViewById(R.id.bypass_card)
        bypassSummary = view.findViewById(R.id.bypass_status_summary)
        bypassSwitch = view.findViewById(R.id.bypass_switch)

        UiUtils.configureExpressiveSlider(currentLimitSlider, showTicks = true)
        UiUtils.configureExpressiveSlider(chargeLimitSlider, showTicks = false)
        UiUtils.configureExpressiveSlider(thermalCeilingSlider, showTicks = true)

        if (!BatteryControlUtils.isChargeLimitSupported()) {
            chargeLimitCard.visibility = View.GONE
        }

        setupListeners()
        syncControlsFromState()
    }

    override fun onResume() {
        super.onResume()
        syncControlsFromState()
        handler.removeCallbacks(refreshRunnable)
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun setupListeners() {
        currentLimitSlider.addOnChangeListener { slider, value, fromUser ->
            if (!fromUser || isUpdatingUi) return@addOnChangeListener
            UiUtils.performTickHaptic(slider)
            val limitMa = value.toInt()
            if (!BatteryControlUtils.setCurrentLimitMa(requireContext(), limitMa)) {
                Toast.makeText(
                    requireContext(),
                    R.string.bypass_charging_write_failed,
                    Toast.LENGTH_SHORT
                ).show()
            }
            updateCurrentLimitUi(limitMa)
            refreshHeroTarget()
        }

        btnResetCurrentLimit.setOnClickListener {
            applyCurrentLimitPreset(BatteryControlUtils.SYSTEM_DEFAULT)
        }

        presetSlow.setOnClickListener {
            applyCurrentLimitPreset(BatteryControlUtils.PRESET_SLOW_MA)
        }
        presetTurbo.setOnClickListener {
            applyCurrentLimitPreset(BatteryControlUtils.PRESET_TURBO_MA)
        }
        presetDefault.setOnClickListener {
            applyCurrentLimitPreset(BatteryControlUtils.SYSTEM_DEFAULT)
        }

        chargeLimitHeader.setOnClickListener {
            chargeLimitSwitch.toggle()
        }

        chargeLimitSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            val ok = BatteryControlUtils.setChargeLimitEnabled(requireContext(), isChecked)
            if (!ok) {
                isUpdatingUi = true
                chargeLimitSwitch.isChecked = !isChecked
                isUpdatingUi = false
                Toast.makeText(
                    requireContext(),
                    R.string.bypass_charging_write_failed,
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                val telemetry = BatteryControlUtils.readTelemetry(requireContext())
                updateChargeLimitUi(
                    isChecked,
                    BatteryControlUtils.getChargeLimitPercent(requireContext()),
                    telemetry
                )
                refreshHeroTarget()
            }
        }

        chargeLimitSlider.addOnChangeListener { slider, value, fromUser ->
            if (!fromUser || isUpdatingUi) return@addOnChangeListener
            UiUtils.performTickHaptic(slider)
            updateChargeLimitUi(
                true,
                value.toInt(),
                BatteryControlUtils.readTelemetry(requireContext())
            )
        }

        chargeLimitSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}

            override fun onStopTrackingTouch(slider: Slider) {
                val limitPercent = slider.value.toInt()
                if (!BatteryControlUtils.setChargeLimitPercent(requireContext(), limitPercent)) {
                    Toast.makeText(
                        requireContext(),
                        R.string.bypass_charging_write_failed,
                        Toast.LENGTH_SHORT
                    ).show()
                }
                val telemetry = BatteryControlUtils.readTelemetry(requireContext())
                updateChargeLimitUi(
                    BatteryControlUtils.isChargeLimitEnabled(requireContext()),
                    BatteryControlUtils.getChargeLimitPercent(requireContext()),
                    telemetry
                )
                refreshHeroTarget()
            }
        })

        thermalCeilingSlider.addOnChangeListener { slider, value, fromUser ->
            if (!fromUser || isUpdatingUi) return@addOnChangeListener
            UiUtils.performTickHaptic(slider)
            val ceilingC = value.toInt()
            BatteryControlUtils.setThermalCeilingC(requireContext(), ceilingC)
            updateThermalCeilingUi(ceilingC)
            refreshHeroTarget()
        }

        btnResetThermalCeiling.setOnClickListener {
            BatteryControlUtils.setThermalCeilingC(requireContext(), BatteryControlUtils.SYSTEM_DEFAULT)
            updateThermalCeilingUi(BatteryControlUtils.SYSTEM_DEFAULT)
            refreshHeroTarget()
        }

        bypassCard.setOnClickListener {
            bypassSwitch.toggle()
        }

        bypassSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            val targetMode = if (isChecked) {
                BypassChargingUtils.MODE_BYPASS
            } else {
                BypassChargingUtils.MODE_NORMAL
            }
            val ok = BypassChargingUtils.setMode(requireContext(), targetMode)
            if (!ok) {
                isUpdatingUi = true
                bypassSwitch.isChecked = !isChecked
                isUpdatingUi = false
                Toast.makeText(
                    requireContext(),
                    R.string.bypass_charging_write_failed,
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                updateBypassUi(targetMode)
                refreshTelemetryAndStates()
            }
        }
    }

    private fun applyCurrentLimitPreset(limitMa: Int) {
        if (!BatteryControlUtils.setCurrentLimitMa(requireContext(), limitMa)) {
            Toast.makeText(
                requireContext(),
                R.string.bypass_charging_write_failed,
                Toast.LENGTH_SHORT
            ).show()
        }
        updateCurrentLimitUi(limitMa)
        refreshHeroTarget()
    }

    private fun syncControlsFromState() {
        val ctx = context ?: return
        val telemetry = BatteryControlUtils.readTelemetry(ctx)
        updateCurrentLimitUi(BatteryControlUtils.getCurrentLimitMa(ctx))
        updateChargeLimitUi(
            BatteryControlUtils.isChargeLimitEnabled(ctx),
            BatteryControlUtils.getChargeLimitPercent(ctx),
            telemetry
        )
        updateThermalCeilingUi(BatteryControlUtils.getThermalCeilingC(ctx))
        updateBypassUi(BypassChargingUtils.getMode(ctx))
        refreshTelemetryAndStates()
    }

    private fun updateChargeLimitUi(enabled: Boolean, limitPercent: Int, telemetry: BatteryTelemetry) {
        isUpdatingUi = true
        chargeLimitSwitch.isChecked = enabled
        chargeLimitSlider.value = limitPercent.toFloat()
        chargeLimitSlider.isEnabled = enabled
        if (!enabled) {
            chargeLimitPill.setText(R.string.motoparts_pill_off)
            chargeLimitSummary.setText(R.string.charge_limit_summary_off)
            chargeLimitSlider.alpha = 0.55f
        } else {
            val resumePercent = (limitPercent - BatteryControlUtils.CHARGE_LIMIT_HYSTERESIS_PERCENT)
                .coerceAtLeast(1)
            chargeLimitPill.text = getString(R.string.charge_limit_pill_percent, limitPercent)
            chargeLimitSummary.text = if (telemetry.isPlugged && telemetry.capacityPercent >= limitPercent) {
                getString(R.string.charge_limit_summary_reached, limitPercent, resumePercent)
            } else {
                getString(R.string.charge_limit_summary_active, limitPercent, resumePercent)
            }
            chargeLimitSlider.alpha = 1.0f
        }
        isUpdatingUi = false
    }

    private fun updateCurrentLimitUi(limitMa: Int) {
        isUpdatingUi = true
        val isSystem = limitMa == BatteryControlUtils.SYSTEM_DEFAULT
        if (isSystem) {
            currentLimitPill.setText(R.string.charging_pill_system)
            currentLimitSummary.setText(R.string.charging_current_limit_summary_system)
            val liveMa = BatteryControlUtils.readHardwareCurrentMaxMa()
                ?.coerceIn(BatteryControlUtils.MIN_CURRENT_MA, BatteryControlUtils.MAX_CURRENT_MA)
                ?: BatteryControlUtils.MAX_CURRENT_MA
            val snapped = snapValue(
                liveMa,
                BatteryControlUtils.MIN_CURRENT_MA,
                BatteryControlUtils.MAX_CURRENT_MA,
                BatteryControlUtils.STEP_CURRENT_MA
            )
            currentLimitSlider.value = snapped.toFloat()
            currentLimitSlider.alpha = 0.72f
            btnResetCurrentLimit.alpha = 0.4f
            btnResetCurrentLimit.isEnabled = false
            UiUtils.updatePresetPills(presetViews, presetDefault)
        } else {
            currentLimitPill.text = getString(R.string.charging_current_limit_pill_ma, limitMa)
            currentLimitSummary.setText(R.string.charging_current_limit_summary_manual)
            currentLimitSlider.value = limitMa.toFloat()
            currentLimitSlider.alpha = 1.0f
            btnResetCurrentLimit.alpha = 1.0f
            btnResetCurrentLimit.isEnabled = true
            val activePreset = when (limitMa) {
                BatteryControlUtils.PRESET_SLOW_MA -> presetSlow
                BatteryControlUtils.PRESET_TURBO_MA -> presetTurbo
                else -> null
            }
            UiUtils.updatePresetPills(presetViews, activePreset)
        }
        isUpdatingUi = false
    }

    private fun updateThermalCeilingUi(ceilingC: Int) {
        isUpdatingUi = true
        val isSystem = ceilingC == BatteryControlUtils.SYSTEM_DEFAULT
        if (isSystem) {
            thermalCeilingPill.setText(R.string.charging_pill_system)
            thermalCeilingSummary.setText(R.string.thermal_ceiling_summary_system)
            thermalCeilingSlider.value = DEFAULT_DISPLAY_THERMAL_C.toFloat()
            thermalCeilingSlider.alpha = 0.72f
            btnResetThermalCeiling.alpha = 0.4f
            btnResetThermalCeiling.isEnabled = false
        } else {
            thermalCeilingPill.text = getString(R.string.thermal_ceiling_pill_c, ceilingC)
            thermalCeilingSummary.text = if (ThermalCeilingMonitor.isThrottling()) {
                getString(R.string.thermal_ceiling_summary_throttling, ceilingC)
            } else {
                getString(
                    R.string.thermal_ceiling_summary_active,
                    ceilingC,
                    ceilingC - BatteryControlUtils.THERMAL_HYSTERESIS_C
                )
            }
            thermalCeilingSlider.value = ceilingC.toFloat()
            thermalCeilingSlider.alpha = 1.0f
            btnResetThermalCeiling.alpha = 1.0f
            btnResetThermalCeiling.isEnabled = true
        }
        isUpdatingUi = false
    }

    private fun updateBypassUi(mode: Int) {
        isUpdatingUi = true
        val isBypass = mode == BypassChargingUtils.MODE_BYPASS
        bypassSwitch.isChecked = isBypass
        bypassSummary.setText(
            if (isBypass) R.string.bypass_charging_switch_on else R.string.bypass_charging_switch_off
        )
        isUpdatingUi = false
    }

    private fun refreshTelemetryAndStates() {
        val ctx = context ?: return
        val telemetry = BatteryControlUtils.readTelemetry(ctx)
        val isBypass = BypassChargingUtils.getMode(ctx) == BypassChargingUtils.MODE_BYPASS
        val isCharging = !isBypass && telemetry.status.equals("Charging", ignoreCase = true)
        heroBatteryIcon.setImageResource(
            if (isCharging) R.drawable.ic_battery_charging else R.drawable.ic_battery_normal
        )
        val statusLabel = if (isBypass && telemetry.isPlugged) {
            getString(R.string.battery_status_bypass)
        } else {
            telemetry.status
        }
        heroStatusText.text = getString(
            R.string.battery_status_format,
            telemetry.capacityPercent,
            statusLabel
        )
        heroCurrentValue.text = getString(R.string.battery_stat_current_value, telemetry.currentMa)
        heroPowerValue.text = String.format(Locale.US, "%.1f W", telemetry.powerWatts)
        heroTempValue.text = String.format(Locale.US, "%.1f\u00b0C", telemetry.tempCelsius)
        refreshHeroTarget()

        // Keep charge limit and thermal throttling subtitles accurate while open
        val chargeLimitEnabled = BatteryControlUtils.isChargeLimitEnabled(ctx)
        if (chargeLimitEnabled && !chargeLimitSlider.isPressed) {
            updateChargeLimitUi(true, BatteryControlUtils.getChargeLimitPercent(ctx), telemetry)
        }
        val ceilingC = BatteryControlUtils.getThermalCeilingC(ctx)
        if (ceilingC != BatteryControlUtils.SYSTEM_DEFAULT) {
            updateThermalCeilingUi(ceilingC)
        }
    }

    private fun refreshHeroTarget() {
        val ctx = context ?: return
        val limitMa = BatteryControlUtils.getCurrentLimitMa(ctx)
        val ceilingC = BatteryControlUtils.getThermalCeilingC(ctx)

        val limitStr = if (limitMa == BatteryControlUtils.SYSTEM_DEFAULT) {
            getString(R.string.battery_target_limit_system)
        } else {
            String.format(Locale.US, "%.1fA limit", limitMa / 1000.0)
        }
        val capStr = if (!BatteryControlUtils.isChargeLimitEnabled(ctx)) {
            null
        } else {
            getString(R.string.battery_target_cap_percent, BatteryControlUtils.getChargeLimitPercent(ctx))
        }
        val thermalStr = if (ceilingC == BatteryControlUtils.SYSTEM_DEFAULT) {
            getString(R.string.battery_target_thermal_system)
        } else {
            getString(R.string.battery_target_thermal_c, ceilingC)
        }
        heroTargetText.text = listOfNotNull(limitStr, capStr, thermalStr).joinToString(" \u2022 ")
    }

    private fun snapValue(value: Int, min: Int, max: Int, step: Int): Int {
        val clamped = value.coerceIn(min, max)
        val steps = (clamped - min + step / 2) / step
        return (min + steps * step).coerceIn(min, max)
    }

    companion object {
        private const val TELEMETRY_REFRESH_MS = 1500L
        private const val DEFAULT_DISPLAY_THERMAL_C = 45
    }
}
