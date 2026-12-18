/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.display

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import org.lineageos.fogosparts.PREF_KCAL_CONT
import org.lineageos.fogosparts.PREF_KCAL_ENABLED
import org.lineageos.fogosparts.PREF_KCAL_HUE
import org.lineageos.fogosparts.PREF_KCAL_SAT
import org.lineageos.fogosparts.PREF_KCAL_VAL
import org.lineageos.fogosparts.R
import org.lineageos.fogosparts.UiUtils

/**
 * Material 3 Expressive Display & Colour (KCAL) calibration screen.
 */
class DisplaySettingsFragment : Fragment() {

    private var isUpdatingUi = false

    private lateinit var heroStatusText: TextView
    private lateinit var heroSummaryText: TextView
    private lateinit var heroHue: TextView
    private lateinit var heroSat: TextView
    private lateinit var heroVal: TextView
    private lateinit var heroCont: TextView

    private lateinit var enableCard: View
    private lateinit var enableSummary: TextView
    private lateinit var enableSwitch: MaterialSwitch

    private lateinit var presetDefault: TextView
    private lateinit var presetVivid: TextView
    private lateinit var presetNatural: TextView
    private lateinit var presetViews: List<TextView>

    private lateinit var hueSlider: Slider
    private lateinit var satSlider: Slider
    private lateinit var valSlider: Slider
    private lateinit var contSlider: Slider

    private lateinit var huePill: TextView
    private lateinit var satPill: TextView
    private lateinit var valPill: TextView
    private lateinit var contPill: TextView

    private lateinit var btnResetHue: ImageButton
    private lateinit var btnResetSat: ImageButton
    private lateinit var btnResetVal: ImageButton
    private lateinit var btnResetCont: ImageButton

    private lateinit var tuningCards: List<View>

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_display_settings, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        heroStatusText = view.findViewById(R.id.kcal_hero_status_text)
        heroSummaryText = view.findViewById(R.id.kcal_hero_summary_text)
        heroHue = view.findViewById(R.id.kcal_hero_hue)
        heroSat = view.findViewById(R.id.kcal_hero_sat)
        heroVal = view.findViewById(R.id.kcal_hero_val)
        heroCont = view.findViewById(R.id.kcal_hero_cont)

        enableCard = view.findViewById(R.id.kcal_enable_card)
        enableSummary = view.findViewById(R.id.kcal_enable_summary)
        enableSwitch = view.findViewById(R.id.kcal_enable_switch)

        presetDefault = view.findViewById(R.id.kcal_preset_default)
        presetVivid = view.findViewById(R.id.kcal_preset_vivid)
        presetNatural = view.findViewById(R.id.kcal_preset_natural)
        presetViews = listOf(presetDefault, presetVivid, presetNatural)

        hueSlider = view.findViewById(R.id.kcal_hue_slider)
        satSlider = view.findViewById(R.id.kcal_sat_slider)
        valSlider = view.findViewById(R.id.kcal_val_slider)
        contSlider = view.findViewById(R.id.kcal_cont_slider)

        huePill = view.findViewById(R.id.kcal_hue_pill)
        satPill = view.findViewById(R.id.kcal_sat_pill)
        valPill = view.findViewById(R.id.kcal_val_pill)
        contPill = view.findViewById(R.id.kcal_cont_pill)

        btnResetHue = view.findViewById(R.id.btn_reset_hue)
        btnResetSat = view.findViewById(R.id.btn_reset_sat)
        btnResetVal = view.findViewById(R.id.btn_reset_val)
        btnResetCont = view.findViewById(R.id.btn_reset_cont)

        tuningCards = listOf(
            view.findViewById(R.id.kcal_card_hue),
            view.findViewById(R.id.kcal_card_sat),
            view.findViewById(R.id.kcal_card_val),
            view.findViewById(R.id.kcal_card_cont),
        )

        listOf(hueSlider, satSlider, valSlider, contSlider).forEach { slider ->
            UiUtils.configureExpressiveSlider(slider, showTicks = false)
        }

        setupListeners()
        syncFromPrefs()
    }

    override fun onResume() {
        super.onResume()
        syncFromPrefs()
    }

    private fun setupListeners() {
        enableCard.setOnClickListener {
            enableSwitch.toggle()
        }

        enableSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            val ok = KcalUtils.setEnabled(isChecked)
            if (!ok) {
                isUpdatingUi = true
                enableSwitch.isChecked = !isChecked
                isUpdatingUi = false
                showWriteError()
                return@setOnCheckedChangeListener
            }
            PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
                .putBoolean(PREF_KCAL_ENABLED, isChecked)
                .apply()
            syncFromPrefs()
        }

        presetDefault.setOnClickListener { applyPreset(hue = 0, sat = 0, intensity = 0, cont = 0) }
        presetVivid.setOnClickListener { applyPreset(hue = 0, sat = 25, intensity = 0, cont = 0) }
        presetNatural.setOnClickListener { applyPreset(hue = 0, sat = -15, intensity = 0, cont = 0) }

        bindKcalSlider(hueSlider, PREF_KCAL_HUE, KcalUtils::setHue)
        bindKcalSlider(satSlider, PREF_KCAL_SAT, KcalUtils::setSat)
        bindKcalSlider(valSlider, PREF_KCAL_VAL, KcalUtils::setVal)
        bindKcalSlider(contSlider, PREF_KCAL_CONT, KcalUtils::setCont)

        btnResetHue.setOnClickListener { resetSingleChannel(PREF_KCAL_HUE, KcalUtils::setHue) }
        btnResetSat.setOnClickListener { resetSingleChannel(PREF_KCAL_SAT, KcalUtils::setSat) }
        btnResetVal.setOnClickListener { resetSingleChannel(PREF_KCAL_VAL, KcalUtils::setVal) }
        btnResetCont.setOnClickListener { resetSingleChannel(PREF_KCAL_CONT, KcalUtils::setCont) }
    }

    private fun bindKcalSlider(
        slider: Slider,
        prefKey: String,
        writer: (Int) -> Boolean,
    ) {
        slider.addOnChangeListener { s, value, fromUser ->
            if (!fromUser || isUpdatingUi) return@addOnChangeListener
            val v = value.toInt()
            if (writer(v)) {
                PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
                    .putInt(prefKey, v)
                    .apply()
                syncFromPrefs()
            } else {
                showWriteError()
                syncFromPrefs()
            }
        }
    }

    private fun resetSingleChannel(prefKey: String, writer: (Int) -> Boolean) {
        if (writer(0)) {
            PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
                .putInt(prefKey, 0)
                .apply()
            syncFromPrefs()
        } else {
            showWriteError()
        }
    }

    private fun applyPreset(hue: Int, sat: Int, intensity: Int, cont: Int) {
        val ok = KcalUtils.setHue(hue) &&
            KcalUtils.setSat(sat) &&
            KcalUtils.setVal(intensity) &&
            KcalUtils.setCont(cont)
        if (!ok) {
            showWriteError()
            return
        }
        PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
            .putInt(PREF_KCAL_HUE, hue)
            .putInt(PREF_KCAL_SAT, sat)
            .putInt(PREF_KCAL_VAL, intensity)
            .putInt(PREF_KCAL_CONT, cont)
            .apply()
        syncFromPrefs()
    }

    private fun syncFromPrefs() {
        val ctx = context ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val enabled = prefs.getBoolean(PREF_KCAL_ENABLED, true)
        val hue = prefs.getInt(PREF_KCAL_HUE, 0).coerceIn(KcalUtils.HUE_UI_MIN, KcalUtils.HUE_UI_MAX)
        val sat = prefs.getInt(PREF_KCAL_SAT, 0).coerceIn(KcalUtils.SAT_UI_MIN, KcalUtils.SAT_UI_MAX)
        val intensity = prefs.getInt(PREF_KCAL_VAL, 0).coerceIn(KcalUtils.RED_UI_MIN, KcalUtils.RED_UI_MAX)
        val cont = prefs.getInt(PREF_KCAL_CONT, 0).coerceIn(KcalUtils.CONT_UI_MIN, KcalUtils.CONT_UI_MAX)

        isUpdatingUi = true

        enableSwitch.isChecked = enabled
        enableSummary.setText(if (enabled) R.string.kcal_enable_on else R.string.kcal_enable_off)

        val isNeutral = hue == 0 && sat == 0 && intensity == 0 && cont == 0
        heroStatusText.setText(if (enabled) R.string.kcal_hero_active else R.string.kcal_hero_disabled)
        heroSummaryText.setText(
            when {
                !enabled -> R.string.kcal_hero_summary_disabled
                isNeutral -> R.string.kcal_hero_summary_default
                else -> R.string.kcal_hero_summary_custom
            }
        )

        val hueFormatted = "${formatSigned(hue)}\u00b0"
        val satFormatted = formatSigned(sat)
        val valFormatted = formatSigned(intensity)
        val contFormatted = formatSigned(cont)

        heroHue.text = hueFormatted
        heroSat.text = satFormatted
        heroVal.text = valFormatted
        heroCont.text = contFormatted

        huePill.text = hueFormatted
        satPill.text = satFormatted
        valPill.text = valFormatted
        contPill.text = contFormatted

        hueSlider.value = hue.toFloat()
        satSlider.value = sat.toFloat()
        valSlider.value = intensity.toFloat()
        contSlider.value = cont.toFloat()

        btnResetHue.isEnabled = enabled && hue != 0
        btnResetHue.alpha = if (btnResetHue.isEnabled) 1.0f else 0.4f
        btnResetSat.isEnabled = enabled && sat != 0
        btnResetSat.alpha = if (btnResetSat.isEnabled) 1.0f else 0.4f
        btnResetVal.isEnabled = enabled && intensity != 0
        btnResetVal.alpha = if (btnResetVal.isEnabled) 1.0f else 0.4f
        btnResetCont.isEnabled = enabled && cont != 0
        btnResetCont.alpha = if (btnResetCont.isEnabled) 1.0f else 0.4f

        listOf(hueSlider, satSlider, valSlider, contSlider).forEach { it.isEnabled = enabled }
        tuningCards.forEach { it.alpha = if (enabled) 1.0f else 0.55f }

        val activePreset = when {
            hue == 0 && sat == 0 && intensity == 0 && cont == 0 -> presetDefault
            hue == 0 && sat == 25 && intensity == 0 && cont == 0 -> presetVivid
            hue == 0 && sat == -15 && intensity == 0 && cont == 0 -> presetNatural
            else -> null
        }
        UiUtils.updatePresetPills(presetViews, activePreset)

        isUpdatingUi = false
    }

    private fun formatSigned(value: Int): String = if (value > 0) "+$value" else value.toString()

    private fun showWriteError() {
        Toast.makeText(requireContext(), R.string.kcal_write_failed, Toast.LENGTH_SHORT).show()
    }
}
