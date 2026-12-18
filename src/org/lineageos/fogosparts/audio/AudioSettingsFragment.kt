/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.audio

import android.Manifest
import android.app.AlertDialog
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.slider.Slider
import org.lineageos.fogosparts.R
import org.lineageos.fogosparts.UiUtils
import kotlin.math.roundToInt

/**
 * Material 3 Expressive Audio & Acoustics screen featuring live spectrum bars,
 * full ViPER4Android FX controls, and Clear Speaker ultrasonic/resonant water ejection.
 */
class AudioSettingsFragment : Fragment() {

    private lateinit var prefs: SharedPreferences

    private lateinit var heroStatusText: TextView
    private lateinit var heroSummaryText: TextView
    private lateinit var spectrumModePill: TextView
    private lateinit var spectrumView: ExpressiveSpectrumView

    private lateinit var masterCard: View
    private lateinit var masterSummary: TextView
    private lateinit var masterSwitch: MaterialSwitch

    private lateinit var modulesContainer: LinearLayout

    private lateinit var clearSpeakerSummary: TextView
    private lateinit var clearSpeakerButton: TextView
    private lateinit var clearSpeakerProgress: LinearProgressIndicator
    private lateinit var clearSpeakerController: ClearSpeakerController

    private var isUpdatingUi = false
    private val moduleGroups = mutableListOf<View>()

    private val requestMicPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            spectrumView.refreshVisualizerBinding()
        }
        updateHeroStatus()
    }

    private val pickIrsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@registerForActivityResult
        val imported = ViperAudioController.importIrs(requireContext(), uri)
        Toast.makeText(
            requireContext(),
            imported?.let { getString(R.string.motoparts_audio_irs_imported, it) }
                ?: getString(R.string.motoparts_audio_import_failed),
            Toast.LENGTH_SHORT,
        ).show()
        rebuildModuleCards()
    }

    private val pickVdcLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@registerForActivityResult
        val imported = ViperAudioController.importVdc(requireContext(), uri)
        Toast.makeText(
            requireContext(),
            imported?.let { getString(R.string.motoparts_audio_vdc_imported, it) }
                ?: getString(R.string.motoparts_audio_import_failed),
            Toast.LENGTH_SHORT,
        ).show()
        rebuildModuleCards()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_audio_settings, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        clearSpeakerController = ClearSpeakerController(requireContext())

        heroStatusText = view.findViewById(R.id.audio_hero_status_text)
        heroSummaryText = view.findViewById(R.id.audio_hero_summary_text)
        spectrumModePill = view.findViewById(R.id.audio_spectrum_mode_pill)
        spectrumView = view.findViewById(R.id.audio_spectrum_view)

        masterCard = view.findViewById(R.id.viper_master_card)
        masterSummary = view.findViewById(R.id.viper_master_summary)
        masterSwitch = view.findViewById(R.id.viper_master_switch)

        modulesContainer = view.findViewById(R.id.viper_modules_container)

        clearSpeakerSummary = view.findViewById(R.id.clear_speaker_summary)
        clearSpeakerButton = view.findViewById(R.id.clear_speaker_button)
        clearSpeakerProgress = view.findViewById(R.id.clear_speaker_progress)

        setupHeroAndMaster(view)
        rebuildModuleCards()
        setupClearSpeaker()
        updateHeroStatus()
    }

    override fun onResume() {
        super.onResume()
        spectrumView.start()
        updateHeroStatus()
    }

    override fun onPause() {
        super.onPause()
        clearSpeakerController.stop()
        spectrumView.stop()
    }

    private fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    private fun setupHeroAndMaster(root: View) {
        root.findViewById<View>(R.id.audio_spectrum_tile).setOnClickListener {
            if (!hasAudioPermission()) {
                requestMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        val masterEnabled = prefs.getBoolean(ViperAudioController.KEY_MASTER_ENABLE, false)
        isUpdatingUi = true
        masterSwitch.isChecked = masterEnabled
        isUpdatingUi = false

        masterCard.setOnClickListener {
            if (masterSwitch.isEnabled) {
                masterSwitch.isChecked = !masterSwitch.isChecked
            } else {
                android.widget.Toast.makeText(
                    requireContext(),
                    R.string.motoparts_audio_driver_missing,
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }

        masterSwitch.setOnCheckedChangeListener { _, checked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            masterSwitch.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            prefs.edit().putBoolean(ViperAudioController.KEY_MASTER_ENABLE, checked).apply()
            ViperAudioController.applyAllFromPrefs(requireContext())
            updateHeroStatus()
            updateModuleCardsEnabledState()
        }
    }

    private fun updateHeroStatus() {
        val driverOk = ViperAudioController.isDriverAvailable()
        val masterEnabled = prefs.getBoolean(ViperAudioController.KEY_MASTER_ENABLE, false)
        spectrumView.setViperActive(masterEnabled && driverOk)

        spectrumModePill.text = if (hasAudioPermission()) {
            getString(R.string.motoparts_audio_spectrum_live)
        } else {
            getString(R.string.motoparts_audio_spectrum_tap_fft)
        }

        if (!driverOk) {
            heroStatusText.text = getString(R.string.motoparts_audio_title)
            heroSummaryText.text = getString(R.string.motoparts_audio_driver_missing)
            masterSummary.text = getString(R.string.motoparts_audio_driver_missing)
            masterSwitch.isEnabled = false
        } else if (masterEnabled) {
            heroStatusText.text = getString(R.string.motoparts_audio_hero_active)
            heroSummaryText.text = getString(R.string.motoparts_audio_summary_on)
            masterSummary.text = getString(R.string.motoparts_audio_viper_master_on)
            masterSwitch.isEnabled = true
        } else {
            heroStatusText.text = getString(R.string.motoparts_audio_title)
            heroSummaryText.text = getString(R.string.motoparts_audio_summary_off)
            masterSummary.text = getString(R.string.motoparts_audio_viper_master_off)
            masterSwitch.isEnabled = true
        }
    }

    private fun updateModuleCardsEnabledState() {
        val enabled = prefs.getBoolean(ViperAudioController.KEY_MASTER_ENABLE, false)
        val alpha = if (enabled) 1.0f else 0.52f
        moduleGroups.forEach { card ->
            card.alpha = alpha
        }
    }

    private fun rebuildModuleCards() {
        val inflater = LayoutInflater.from(requireContext())
        modulesContainer.removeAllViews()
        moduleGroups.clear()

        // 1. Master Limiter
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_viper,
            title = getString(R.string.motoparts_v4a_limiter_title),
            summary = {
                val vol = ViperPresets.OUTPUT_VOLUME_LABELS[
                    prefs.getInt(ViperAudioController.KEY_OUTPUT_GAIN, 11)
                        .coerceIn(0, ViperPresets.OUTPUT_VOLUME_LABELS.lastIndex)
                ]
                val lim = ViperPresets.OUTPUT_DB_LABELS[
                    prefs.getInt(ViperAudioController.KEY_OUTPUT_LIMITER, 5)
                        .coerceIn(0, ViperPresets.OUTPUT_DB_LABELS.lastIndex)
                ]
                "$vol dB gain • $lim dB limit"
            },
            switchKey = null,
            expandedByDefault = false,
            onSwitchChanged = null,
        ) { body, updateHeader ->
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_output_gain),
                key = ViperAudioController.KEY_OUTPUT_GAIN,
                defaultVal = 11,
                max = ViperPresets.OUTPUT_VOLUME_LABELS.lastIndex,
                formatter = { "${ViperPresets.OUTPUT_VOLUME_LABELS[it]} dB" },
            ) {
                ViperAudioController.applyLimiter(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_channel_pan),
                key = ViperAudioController.KEY_OUTPUT_PAN,
                defaultVal = 50,
                max = 100,
                formatter = {
                    val delta = (it - 50) * 2
                    when {
                        delta == 0 -> "Center"
                        delta < 0 -> "L ${-delta}%"
                        else -> "R $delta%"
                    }
                },
            ) {
                ViperAudioController.applyLimiter(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_limiter_threshold),
                key = ViperAudioController.KEY_OUTPUT_LIMITER,
                defaultVal = 5,
                max = ViperPresets.OUTPUT_DB_LABELS.lastIndex,
                formatter = { "${ViperPresets.OUTPUT_DB_LABELS[it]} dB" },
            ) {
                ViperAudioController.applyLimiter(prefs)
                updateHeader()
            }
        }

        // 2. FIR Equalizer (10 bands + 56 presets)
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_equalizer,
            title = getString(R.string.motoparts_v4a_fir_eq_title),
            summary = {
                val presetName = prefs.getString(ViperAudioController.KEY_FIR_EQ_PRESET, "Flat") ?: "Flat"
                if (prefs.getBoolean(ViperAudioController.KEY_FIR_EQ_ENABLE, false)) {
                    "Enabled • $presetName"
                } else {
                    "Off • $presetName"
                }
            },
            switchKey = ViperAudioController.KEY_FIR_EQ_ENABLE,
            onSwitchChanged = { ViperAudioController.applyFirEq(prefs) },
        ) { body, updateHeader ->
            val currentBands = ViperPresets.parseEqValues(
                prefs.getString(ViperAudioController.KEY_FIR_EQ_BANDS, "") ?: ""
            )
            val eqSliders = mutableListOf<Pair<Slider, TextView>>()

            fun applyPreset(name: String, csv: String) {
                val parsed = ViperPresets.parseEqValues(csv)
                for (i in 0 until 10) {
                    currentBands[i] = parsed[i]
                }
                prefs.edit()
                    .putString(ViperAudioController.KEY_FIR_EQ_PRESET, name)
                    .putString(ViperAudioController.KEY_FIR_EQ_BANDS, ViperPresets.formatEqValues(currentBands))
                    .apply()
                ViperAudioController.applyFirEq(prefs)
                isUpdatingUi = true
                eqSliders.forEachIndexed { idx, (slider, pill) ->
                    val clamped = currentBands[idx].coerceIn(-12.0f, 12.0f)
                    slider.value = clamped
                    pill.text = formatEqDb(clamped)
                }
                isUpdatingUi = false
                updateHeader()
            }

            addThreePills(
                inflater, body,
                title = getString(R.string.motoparts_v4a_eq_quick_presets),
                options = listOf("Flat", "Bass booster", "Vocal clarity"),
                initialSelection = when (prefs.getString(ViperAudioController.KEY_FIR_EQ_PRESET, "Flat")) {
                    "Bass booster" -> 1
                    "Vocal clarity" -> 2
                    "Flat" -> 0
                    else -> -1
                },
            ) { idx ->
                val targetName = listOf("Flat", "Bass booster", "Vocal clarity")[idx]
                val preset = ViperPresets.EQ_PRESETS.first { it.name == targetName }
                applyPreset(preset.name, preset.gainsCsv)
            }

            addActionPillButton(
                body,
                label = getString(
                    R.string.motoparts_v4a_eq_browse_all,
                    prefs.getString(ViperAudioController.KEY_FIR_EQ_PRESET, "Flat") ?: "Flat",
                ),
            ) { btn ->
                val names = ViperPresets.EQ_PRESETS.map { it.name }.toTypedArray()
                val cur = names.indexOf(prefs.getString(ViperAudioController.KEY_FIR_EQ_PRESET, "Flat"))
                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.motoparts_v4a_eq_all_presets_title)
                    .setSingleChoiceItems(names, cur) { dialog, which ->
                        val picked = ViperPresets.EQ_PRESETS[which]
                        applyPreset(picked.name, picked.gainsCsv)
                        btn.text = getString(R.string.motoparts_v4a_eq_browse_all, picked.name)
                        dialog.dismiss()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }

            for (bandIdx in 0 until 10) {
                val sliderView = inflater.inflate(R.layout.item_audio_slider, body, false)
                val lbl = sliderView.findViewById<TextView>(R.id.slider_label)
                val pill = sliderView.findViewById<TextView>(R.id.slider_value_pill)
                val reset = sliderView.findViewById<ImageButton>(R.id.slider_reset_btn)
                val slider = sliderView.findViewById<Slider>(R.id.slider_control)

                lbl.text = ViperPresets.EQ_BAND_LABELS[bandIdx]
                UiUtils.configureExpressiveSlider(slider, showTicks = false)
                slider.stepSize = 0f
                slider.valueFrom = -12.0f
                slider.valueTo = 12.0f
                val initialBand = currentBands[bandIdx].coerceIn(-12.0f, 12.0f)
                slider.value = initialBand
                pill.text = formatEqDb(initialBand)
                eqSliders.add(slider to pill)

                slider.addOnChangeListener { _, value, fromUser ->
                    if (isUpdatingUi || !fromUser) return@addOnChangeListener
                    UiUtils.performTickHaptic(slider)
                    val rounded = (value * 10f).roundToInt() / 10f
                    currentBands[bandIdx] = rounded
                    pill.text = formatEqDb(rounded)
                    prefs.edit()
                        .putString(ViperAudioController.KEY_FIR_EQ_PRESET, "Custom")
                        .putString(ViperAudioController.KEY_FIR_EQ_BANDS, ViperPresets.formatEqValues(currentBands))
                        .apply()
                    ViperAudioController.applyFirEq(prefs)
                    updateHeader()
                }
                reset.setOnClickListener {
                    UiUtils.performTickHaptic(slider)
                    currentBands[bandIdx] = 0f
                    slider.value = 0f
                    pill.text = formatEqDb(0f)
                    prefs.edit()
                        .putString(ViperAudioController.KEY_FIR_EQ_PRESET, "Custom")
                        .putString(ViperAudioController.KEY_FIR_EQ_BANDS, ViperPresets.formatEqValues(currentBands))
                        .apply()
                    ViperAudioController.applyFirEq(prefs)
                    updateHeader()
                }
                body.addView(sliderView)
            }
        }

        // 3. ViPER Bass
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_bass,
            title = getString(R.string.motoparts_v4a_vbass_title),
            summary = {
                val mode = ViperPresets.VBASS_MODES[prefs.getInt(ViperAudioController.KEY_VBASS_MODE, 0).coerceIn(0, 2)]
                val freq = prefs.getInt(ViperAudioController.KEY_VBASS_FREQ, 70)
                val boost = ViperPresets.VBASS_BOOST_DB[
                    prefs.getInt(ViperAudioController.KEY_VBASS_GAIN, 0).coerceIn(0, ViperPresets.VBASS_BOOST_DB.lastIndex)
                ]
                if (prefs.getBoolean(ViperAudioController.KEY_VBASS_ENABLE, false)) {
                    "$mode • $freq Hz • +$boost dB"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_VBASS_ENABLE,
            onSwitchChanged = { ViperAudioController.applyViperBass(prefs) },
        ) { body, updateHeader ->
            addThreePills(
                inflater, body,
                title = getString(R.string.motoparts_v4a_vbass_mode),
                options = ViperPresets.VBASS_MODES.toList(),
                initialSelection = prefs.getInt(ViperAudioController.KEY_VBASS_MODE, 0),
            ) { mode ->
                prefs.edit().putInt(ViperAudioController.KEY_VBASS_MODE, mode).apply()
                ViperAudioController.applyViperBass(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_vbass_freq),
                key = ViperAudioController.KEY_VBASS_FREQ,
                defaultVal = 70,
                min = 15,
                max = 150,
                formatter = { "$it Hz" },
            ) {
                ViperAudioController.applyViperBass(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_vbass_gain),
                key = ViperAudioController.KEY_VBASS_GAIN,
                defaultVal = 0,
                max = ViperPresets.VBASS_BOOST_DB.lastIndex,
                formatter = { "+${ViperPresets.VBASS_BOOST_DB[it]} dB" },
            ) {
                ViperAudioController.applyViperBass(prefs)
                updateHeader()
            }
        }

        // 4. ViPER Clarity
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_viper,
            title = getString(R.string.motoparts_v4a_vclarity_title),
            summary = {
                val mode = ViperPresets.VCLARITY_MODES[prefs.getInt(ViperAudioController.KEY_VCLARITY_MODE, 0).coerceIn(0, 2)]
                val boost = ViperPresets.VCLARITY_BOOST_DB[
                    prefs.getInt(ViperAudioController.KEY_VCLARITY_GAIN, 1).coerceIn(0, ViperPresets.VCLARITY_BOOST_DB.lastIndex)
                ]
                if (prefs.getBoolean(ViperAudioController.KEY_VCLARITY_ENABLE, false)) {
                    "$mode • +$boost dB"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_VCLARITY_ENABLE,
            onSwitchChanged = { ViperAudioController.applyViperClarity(prefs) },
        ) { body, updateHeader ->
            addThreePills(
                inflater, body,
                title = getString(R.string.motoparts_v4a_vclarity_mode),
                options = ViperPresets.VCLARITY_MODES.toList(),
                initialSelection = prefs.getInt(ViperAudioController.KEY_VCLARITY_MODE, 0),
            ) { mode ->
                prefs.edit().putInt(ViperAudioController.KEY_VCLARITY_MODE, mode).apply()
                ViperAudioController.applyViperClarity(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_vclarity_gain),
                key = ViperAudioController.KEY_VCLARITY_GAIN,
                defaultVal = 1,
                max = ViperPresets.VCLARITY_BOOST_DB.lastIndex,
                formatter = { "+${ViperPresets.VCLARITY_BOOST_DB[it]} dB" },
            ) {
                ViperAudioController.applyViperClarity(prefs)
                updateHeader()
            }
        }

        // 5. Spectrum Extension (VSE)
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_viper,
            title = getString(R.string.motoparts_v4a_vse_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_VSE_ENABLE, false)) {
                    "Strength ${prefs.getInt(ViperAudioController.KEY_VSE_STRENGTH, 10)}%"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_VSE_ENABLE,
            onSwitchChanged = { ViperAudioController.applyVse(prefs) },
        ) { body, updateHeader ->
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_strength),
                key = ViperAudioController.KEY_VSE_STRENGTH,
                defaultVal = 10,
                max = 100,
                formatter = { "$it%" },
            ) {
                ViperAudioController.applyVse(prefs)
                updateHeader()
            }
        }

        // 6. Convolver (.irs / .wav)
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_viper,
            title = getString(R.string.motoparts_v4a_convolver_title),
            summary = {
                val kernel = prefs.getString(ViperAudioController.KEY_CONVOLVER_NAME, null)
                    ?: getString(R.string.motoparts_v4a_no_file_selected)
                if (prefs.getBoolean(ViperAudioController.KEY_CONVOLVER_ENABLE, false)) kernel
                else "${getString(R.string.motoparts_v4a_module_off)} • $kernel"
            },
            switchKey = ViperAudioController.KEY_CONVOLVER_ENABLE,
            onSwitchChanged = { ViperAudioController.applyConvolver(requireContext(), prefs) },
        ) { body, updateHeader ->
            val currentKernel = prefs.getString(ViperAudioController.KEY_CONVOLVER_NAME, null)
            val btnLabel = if (currentKernel != null) {
                getString(R.string.motoparts_v4a_import_irs_current, currentKernel)
            } else {
                getString(R.string.motoparts_v4a_import_irs)
            }
            addActionPillButton(body, btnLabel) {
                pickIrsLauncher.launch(arrayOf("audio/*", "*/*"))
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_cross_channel),
                key = ViperAudioController.KEY_CONVOLVER_CROSS_CHANNEL,
                defaultVal = 0,
                max = 100,
                formatter = { "$it%" },
            ) {
                ViperAudioController.applyConvolver(requireContext(), prefs)
                updateHeader()
            }
        }

        // 7. ViPER-DDC (.vdc)
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_motoparts_audio,
            title = getString(R.string.motoparts_v4a_ddc_title),
            summary = {
                val ddcName = prefs.getString(ViperAudioController.KEY_DDC_NAME, null)
                    ?: getString(R.string.motoparts_v4a_no_file_selected)
                if (prefs.getBoolean(ViperAudioController.KEY_DDC_ENABLE, false)) ddcName
                else "${getString(R.string.motoparts_v4a_module_off)} • $ddcName"
            },
            switchKey = ViperAudioController.KEY_DDC_ENABLE,
            onSwitchChanged = { ViperAudioController.applyDdc(prefs) },
        ) { body, _ ->
            val currentDdc = prefs.getString(ViperAudioController.KEY_DDC_NAME, null)
            val btnLabel = if (currentDdc != null) {
                getString(R.string.motoparts_v4a_import_vdc_current, currentDdc)
            } else {
                getString(R.string.motoparts_v4a_import_vdc)
            }
            addActionPillButton(body, btnLabel) {
                pickVdcLauncher.launch(arrayOf("*/*"))
            }
        }

        // 8. Field Surround
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_surround,
            title = getString(R.string.motoparts_v4a_field_surround_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_FIELD_SURROUND_ENABLE, false)) {
                    "Width ${prefs.getInt(ViperAudioController.KEY_FIELD_SURROUND_STRENGTH, 0)} • Mid ${prefs.getInt(ViperAudioController.KEY_FIELD_SURROUND_MID, 5)}"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_FIELD_SURROUND_ENABLE,
            onSwitchChanged = { ViperAudioController.applyFieldSurround(prefs) },
        ) { body, updateHeader ->
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_surround_strength),
                key = ViperAudioController.KEY_FIELD_SURROUND_STRENGTH,
                defaultVal = 0,
                max = 8,
                formatter = { "Level ${it + 1}" },
            ) {
                ViperAudioController.applyFieldSurround(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_mid_image),
                key = ViperAudioController.KEY_FIELD_SURROUND_MID,
                defaultVal = 5,
                max = 10,
                formatter = { "Level ${it + 1}" },
            ) {
                ViperAudioController.applyFieldSurround(prefs)
                updateHeader()
            }
        }

        // 9. Differential Surround
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_surround,
            title = getString(R.string.motoparts_v4a_diff_surround_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_DIFF_SURROUND_ENABLE, false)) {
                    "${prefs.getInt(ViperAudioController.KEY_DIFF_SURROUND_DELAY, 4) + 1} ms delay"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_DIFF_SURROUND_ENABLE,
            onSwitchChanged = { ViperAudioController.applyDiffSurround(prefs) },
        ) { body, updateHeader ->
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_delay),
                key = ViperAudioController.KEY_DIFF_SURROUND_DELAY,
                defaultVal = 4,
                max = 19,
                formatter = { "${it + 1} ms" },
            ) {
                ViperAudioController.applyDiffSurround(prefs)
                updateHeader()
            }
        }

        // 10. Reverberation
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_surround,
            title = getString(R.string.motoparts_v4a_reverb_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_REVERB_ENABLE, false)) {
                    val room = ViperPresets.REVERB_ROOM_SIZE_SQM[
                        prefs.getInt(ViperAudioController.KEY_REVERB_ROOM_SIZE, 0).coerceIn(0, 10)
                    ]
                    "$room m² • Wet ${prefs.getInt(ViperAudioController.KEY_REVERB_WET, 0)}%"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_REVERB_ENABLE,
            onSwitchChanged = { ViperAudioController.applyReverb(prefs) },
        ) { body, updateHeader ->
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_reverb_room_size),
                key = ViperAudioController.KEY_REVERB_ROOM_SIZE,
                defaultVal = 0,
                max = 10,
                formatter = { "${ViperPresets.REVERB_ROOM_SIZE_SQM[it]} m²" },
            ) {
                ViperAudioController.applyReverb(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_reverb_width),
                key = ViperAudioController.KEY_REVERB_ROOM_WIDTH,
                defaultVal = 0,
                max = 10,
                formatter = { "${ViperPresets.REVERB_ROOM_WIDTH_M[it]} m" },
            ) {
                ViperAudioController.applyReverb(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_reverb_damp),
                key = ViperAudioController.KEY_REVERB_DAMP,
                defaultVal = 0,
                max = 100,
                formatter = { "$it%" },
            ) {
                ViperAudioController.applyReverb(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_reverb_wet),
                key = ViperAudioController.KEY_REVERB_WET,
                defaultVal = 0,
                max = 100,
                formatter = { "$it%" },
            ) {
                ViperAudioController.applyReverb(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_reverb_dry),
                key = ViperAudioController.KEY_REVERB_DRY,
                defaultVal = 50,
                max = 100,
                formatter = { "$it%" },
            ) {
                ViperAudioController.applyReverb(prefs)
                updateHeader()
            }
        }

        // 11. Dynamic System
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_bass,
            title = getString(R.string.motoparts_v4a_dynamic_system_title),
            summary = {
                val dev = ViperPresets.DYNAMIC_SYSTEM_DEVICES[
                    prefs.getInt(ViperAudioController.KEY_DYNAMIC_SYSTEM_INDEX, 4)
                        .coerceIn(0, ViperPresets.DYNAMIC_SYSTEM_DEVICES.lastIndex)
                ].name
                if (prefs.getBoolean(ViperAudioController.KEY_DYNAMIC_SYSTEM_ENABLE, false)) {
                    "$dev • ${prefs.getInt(ViperAudioController.KEY_DYNAMIC_SYSTEM_STRENGTH, 0)}%"
                } else {
                    "${getString(R.string.motoparts_v4a_module_off)} • $dev"
                }
            },
            switchKey = ViperAudioController.KEY_DYNAMIC_SYSTEM_ENABLE,
            onSwitchChanged = { ViperAudioController.applyDynamicSystem(prefs) },
        ) { body, updateHeader ->
            val currentIdx = prefs.getInt(ViperAudioController.KEY_DYNAMIC_SYSTEM_INDEX, 4)
                .coerceIn(0, ViperPresets.DYNAMIC_SYSTEM_DEVICES.lastIndex)
            addActionPillButton(
                body,
                getString(R.string.motoparts_v4a_device_type, ViperPresets.DYNAMIC_SYSTEM_DEVICES[currentIdx].name),
            ) { btn ->
                val names = ViperPresets.DYNAMIC_SYSTEM_DEVICES.map { it.name }.toTypedArray()
                val cur = prefs.getInt(ViperAudioController.KEY_DYNAMIC_SYSTEM_INDEX, 4)
                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.motoparts_v4a_device_type_dialog)
                    .setSingleChoiceItems(names, cur) { dialog, which ->
                        prefs.edit().putInt(ViperAudioController.KEY_DYNAMIC_SYSTEM_INDEX, which).apply()
                        ViperAudioController.applyDynamicSystem(prefs)
                        btn.text = getString(R.string.motoparts_v4a_device_type, names[which])
                        updateHeader()
                        dialog.dismiss()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_dynamic_bass),
                key = ViperAudioController.KEY_DYNAMIC_SYSTEM_STRENGTH,
                defaultVal = 0,
                max = 100,
                formatter = { "$it%" },
            ) {
                ViperAudioController.applyDynamicSystem(prefs)
                updateHeader()
            }
        }

        // 12. Playback Gain Control
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_viper,
            title = getString(R.string.motoparts_v4a_playback_gain_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_PLAYBACK_GAIN_ENABLE, false)) {
                    val ratio = ViperPresets.PLAYBACK_GAIN_RATIOS[
                        prefs.getInt(ViperAudioController.KEY_PLAYBACK_GAIN_RATIO, 1).coerceIn(0, 2)
                    ]
                    val maxG = ViperPresets.MULTI_FACTOR_LABELS[
                        prefs.getInt(ViperAudioController.KEY_PLAYBACK_GAIN_MAX, 3).coerceIn(0, 10)
                    ]
                    "$ratio • $maxG max"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_PLAYBACK_GAIN_ENABLE,
            onSwitchChanged = { ViperAudioController.applyPlaybackGain(prefs) },
        ) { body, updateHeader ->
            addThreePills(
                inflater, body,
                title = getString(R.string.motoparts_v4a_playback_ratio),
                options = ViperPresets.PLAYBACK_GAIN_RATIOS.toList(),
                initialSelection = prefs.getInt(ViperAudioController.KEY_PLAYBACK_GAIN_RATIO, 1),
            ) { ratio ->
                prefs.edit().putInt(ViperAudioController.KEY_PLAYBACK_GAIN_RATIO, ratio).apply()
                ViperAudioController.applyPlaybackGain(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_max_gain_scaler),
                key = ViperAudioController.KEY_PLAYBACK_GAIN_MAX,
                defaultVal = 3,
                max = ViperPresets.MULTI_FACTOR_LABELS.lastIndex,
                formatter = { ViperPresets.MULTI_FACTOR_LABELS[it] },
            ) {
                ViperAudioController.applyPlaybackGain(prefs)
                updateHeader()
            }
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_max_output),
                key = ViperAudioController.KEY_PLAYBACK_GAIN_THRESHOLD,
                defaultVal = 5,
                max = ViperPresets.OUTPUT_DB_LABELS.lastIndex,
                formatter = { "${ViperPresets.OUTPUT_DB_LABELS[it]} dB" },
            ) {
                ViperAudioController.applyPlaybackGain(prefs)
                updateHeader()
            }
        }

        // 13. FET Compressor
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_equalizer,
            title = getString(R.string.motoparts_v4a_fet_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_FET_ENABLE, false)) {
                    "Threshold ${prefs.getInt(ViperAudioController.KEY_FET_THRESHOLD, 100)}%"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_FET_ENABLE,
            onSwitchChanged = { ViperAudioController.applyFet(prefs) },
        ) { body, updateHeader ->
            val fetParams = listOf(
                Triple(R.string.motoparts_v4a_fet_threshold, ViperAudioController.KEY_FET_THRESHOLD, 100),
                Triple(R.string.motoparts_v4a_fet_ratio, ViperAudioController.KEY_FET_RATIO, 100),
                Triple(R.string.motoparts_v4a_fet_knee, ViperAudioController.KEY_FET_KNEE, 100),
                Triple(R.string.motoparts_v4a_fet_gain, ViperAudioController.KEY_FET_GAIN, 100),
                Triple(R.string.motoparts_v4a_fet_attack, ViperAudioController.KEY_FET_ATTACK, 20),
                Triple(R.string.motoparts_v4a_fet_release, ViperAudioController.KEY_FET_RELEASE, 50),
            )
            fetParams.forEach { (titleRes, key, defVal) ->
                addDiscreteSlider(
                    inflater, body,
                    label = getString(titleRes),
                    key = key,
                    defaultVal = defVal,
                    max = 100,
                    formatter = { "$it%" },
                ) {
                    ViperAudioController.applyFet(prefs)
                    updateHeader()
                }
            }
        }

        // 14. ViPER Headphone Surround (VHS+)
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_motoparts_audio,
            title = getString(R.string.motoparts_v4a_vhs_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_VHS_ENABLE, false)) {
                    "Quality level ${prefs.getInt(ViperAudioController.KEY_VHS_QUALITY, 0) + 1}"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_VHS_ENABLE,
            onSwitchChanged = { ViperAudioController.applyVhs(prefs) },
        ) { body, updateHeader ->
            addDiscreteSlider(
                inflater, body,
                label = getString(R.string.motoparts_v4a_vhs_quality),
                key = ViperAudioController.KEY_VHS_QUALITY,
                defaultVal = 0,
                max = 4,
                formatter = { "Level ${it + 1}" },
            ) {
                ViperAudioController.applyVhs(prefs)
                updateHeader()
            }
        }

        // 15. Tube Simulator (6N1J)
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_viper,
            title = getString(R.string.motoparts_v4a_tube_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_TUBE_ENABLE, false)) {
                    getString(R.string.motoparts_v4a_tube_on)
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_TUBE_ENABLE,
            onSwitchChanged = { ViperAudioController.applyTube(prefs) },
            bodyBuilder = null,
        )

        // 16. Auditory System Protection (Cure Tech+)
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_motoparts_audio,
            title = getString(R.string.motoparts_v4a_cure_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_CURE_ENABLE, false)) {
                    "${ViperPresets.CURE_LEVELS[prefs.getInt(ViperAudioController.KEY_CURE_LEVEL, 0).coerceIn(0, 2)]} binaural"
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_CURE_ENABLE,
            onSwitchChanged = { ViperAudioController.applyCure(prefs) },
        ) { body, updateHeader ->
            addThreePills(
                inflater, body,
                title = getString(R.string.motoparts_v4a_binaural_level),
                options = ViperPresets.CURE_LEVELS.toList(),
                initialSelection = prefs.getInt(ViperAudioController.KEY_CURE_LEVEL, 0),
            ) { lvl ->
                prefs.edit().putInt(ViperAudioController.KEY_CURE_LEVEL, lvl).apply()
                ViperAudioController.applyCure(prefs)
                updateHeader()
            }
        }

        // 17. AnalogX
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_viper,
            title = getString(R.string.motoparts_v4a_analogx_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_ANALOGX_ENABLE, false)) {
                    ViperPresets.ANALOGX_LEVELS[prefs.getInt(ViperAudioController.KEY_ANALOGX_LEVEL, 0).coerceIn(0, 2)]
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_ANALOGX_ENABLE,
            onSwitchChanged = { ViperAudioController.applyAnalogX(prefs) },
        ) { body, updateHeader ->
            addThreePills(
                inflater, body,
                title = getString(R.string.motoparts_v4a_analogx_level),
                options = ViperPresets.ANALOGX_LEVELS.toList(),
                initialSelection = prefs.getInt(ViperAudioController.KEY_ANALOGX_LEVEL, 0),
            ) { lvl ->
                prefs.edit().putInt(ViperAudioController.KEY_ANALOGX_LEVEL, lvl).apply()
                ViperAudioController.applyAnalogX(prefs)
                updateHeader()
            }
        }

        // 18. Speaker Optimization (Bottom card)
        addModuleCard(
            inflater = inflater,
            iconRes = R.drawable.ic_audio_speaker,
            title = getString(R.string.motoparts_v4a_speaker_opt_title),
            summary = {
                if (prefs.getBoolean(ViperAudioController.KEY_SPEAKER_OPT_ENABLE, false)) {
                    getString(R.string.motoparts_v4a_speaker_opt_on)
                } else {
                    getString(R.string.motoparts_v4a_module_off)
                }
            },
            switchKey = ViperAudioController.KEY_SPEAKER_OPT_ENABLE,
            onSwitchChanged = { ViperAudioController.applySpeakerOpt(prefs) },
            bodyBuilder = null,
        )

        // Apply grouped Material 3 Expressive backgrounds + spacing
        val dp2 = (resources.displayMetrics.density * 2f).roundToInt()
        moduleGroups.forEachIndexed { idx, card ->
            card.setBackgroundResource(
                when {
                    moduleGroups.size == 1 -> R.drawable.bg_card_single
                    idx == 0 -> R.drawable.bg_card_top
                    idx == moduleGroups.lastIndex -> R.drawable.bg_card_bottom
                    else -> R.drawable.bg_card_middle
                }
            )
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            if (idx < moduleGroups.lastIndex) {
                lp.bottomMargin = dp2
            }
            card.layoutParams = lp
        }
        updateModuleCardsEnabledState()
    }

    private fun addModuleCard(
        inflater: LayoutInflater,
        @DrawableRes iconRes: Int,
        title: String,
        summary: () -> String,
        switchKey: String?,
        expandedByDefault: Boolean = false,
        onSwitchChanged: ((Boolean) -> Unit)?,
        bodyBuilder: ((body: LinearLayout, updateHeader: () -> Unit) -> Unit)?,
    ) {
        val card = inflater.inflate(R.layout.item_viper_module_card, modulesContainer, false)
        val header = card.findViewById<View>(R.id.module_header)
        val icon = card.findViewById<ImageView>(R.id.module_icon)
        val titleView = card.findViewById<TextView>(R.id.module_title)
        val summaryView = card.findViewById<TextView>(R.id.module_summary)
        val chevron = card.findViewById<ImageView>(R.id.module_chevron)
        val toggle = card.findViewById<MaterialSwitch>(R.id.module_switch)
        val body = card.findViewById<LinearLayout>(R.id.module_body)

        icon.setImageResource(iconRes)
        titleView.text = title
        val updateHeader = { summaryView.text = summary() }
        updateHeader()

        if (switchKey != null) {
            toggle.visibility = View.VISIBLE
            isUpdatingUi = true
            toggle.isChecked = prefs.getBoolean(switchKey, false)
            isUpdatingUi = false
            toggle.setOnCheckedChangeListener { _, checked ->
                if (isUpdatingUi) return@setOnCheckedChangeListener
                toggle.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                prefs.edit().putBoolean(switchKey, checked).apply()
                onSwitchChanged?.invoke(checked)
                updateHeader()
            }
        } else {
            toggle.visibility = View.GONE
        }

        if (bodyBuilder != null) {
            bodyBuilder(body, updateHeader)
            chevron.visibility = View.VISIBLE
            var expanded = expandedByDefault
            body.visibility = if (expanded) View.VISIBLE else View.GONE
            chevron.rotation = if (expanded) 180f else 0f
            header.setOnClickListener {
                expanded = !expanded
                body.visibility = if (expanded) View.VISIBLE else View.GONE
                chevron.animate().rotation(if (expanded) 180f else 0f).setDuration(180).start()
            }
        } else {
            chevron.visibility = View.GONE
            if (switchKey != null) {
                header.setOnClickListener { toggle.isChecked = !toggle.isChecked }
            }
        }

        modulesContainer.addView(card)
        moduleGroups.add(card)
    }

    private fun addDiscreteSlider(
        inflater: LayoutInflater,
        container: LinearLayout,
        label: String,
        key: String,
        defaultVal: Int,
        min: Int = 0,
        max: Int,
        formatter: (Int) -> String,
        onChanged: () -> Unit,
    ) {
        val row = inflater.inflate(R.layout.item_audio_slider, container, false)
        val labelView = row.findViewById<TextView>(R.id.slider_label)
        val pill = row.findViewById<TextView>(R.id.slider_value_pill)
        val resetBtn = row.findViewById<ImageButton>(R.id.slider_reset_btn)
        val slider = row.findViewById<Slider>(R.id.slider_control)

        labelView.text = label
        UiUtils.configureExpressiveSlider(slider, showTicks = false)
        if (max.toFloat() > slider.valueTo) {
            slider.valueTo = max.toFloat()
            slider.valueFrom = min.toFloat()
        } else {
            slider.valueFrom = min.toFloat()
            slider.valueTo = max.toFloat()
        }

        val current = prefs.getInt(key, defaultVal).coerceIn(min, max)
        slider.value = current.toFloat()
        slider.stepSize = 1f
        pill.text = formatter(current)

        slider.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            UiUtils.performTickHaptic(slider)
            val intVal = value.roundToInt().coerceIn(min, max)
            pill.text = formatter(intVal)
            prefs.edit().putInt(key, intVal).apply()
            onChanged()
        }

        resetBtn.setOnClickListener {
            UiUtils.performTickHaptic(slider)
            slider.value = defaultVal.toFloat()
            pill.text = formatter(defaultVal)
            prefs.edit().putInt(key, defaultVal).apply()
            onChanged()
        }

        container.addView(row)
    }

    private fun addThreePills(
        inflater: LayoutInflater,
        container: LinearLayout,
        title: String,
        options: List<String>,
        initialSelection: Int,
        onSelected: (Int) -> Unit,
    ) {
        val row = inflater.inflate(R.layout.item_audio_presets, container, false)
        row.findViewById<TextView>(R.id.preset_group_label).text = title
        val pills = listOf(
            row.findViewById<TextView>(R.id.preset_opt_0),
            row.findViewById<TextView>(R.id.preset_opt_1),
            row.findViewById<TextView>(R.id.preset_opt_2),
        )
        pills.forEachIndexed { idx, tv ->
            tv.text = options.getOrElse(idx) { "" }
            tv.setOnClickListener {
                UiUtils.updatePresetPills(pills, tv)
                onSelected(idx)
            }
        }
        UiUtils.updatePresetPills(pills, pills.getOrNull(initialSelection))
        container.addView(row)
    }

    private fun addActionPillButton(
        container: LinearLayout,
        label: String,
        onClick: (TextView) -> Unit,
    ) {
        val dp = resources.displayMetrics.density
        val tv = TextView(requireContext()).apply {
            text = label
            setBackgroundResource(R.drawable.bg_value_pill)
            setTextColor(requireContext().getColor(R.color.settingslib_materialColorOnPrimaryContainer))
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding((14 * dp).roundToInt(), (10 * dp).roundToInt(), (14 * dp).roundToInt(), (10 * dp).roundToInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = (6 * dp).roundToInt()
                bottomMargin = (4 * dp).roundToInt()
            }
        }
        tv.setOnClickListener { onClick(tv) }
        container.addView(tv)
    }

    private fun setupClearSpeaker() {
        clearSpeakerController.setListener(object : ClearSpeakerController.Listener {
            override fun onProgress(remainingSeconds: Int, progress: Float, currentHz: Int, pulseEnergy: Float) {
                if (!isAdded) return
                clearSpeakerProgress.progress = (progress * 100f).roundToInt()
                clearSpeakerSummary.text = getString(
                    R.string.motoparts_audio_clear_speaker_running,
                    remainingSeconds,
                    currentHz,
                )
                spectrumView.setClearSpeakerState(true, currentHz, pulseEnergy)
            }

            override fun onStateChanged(running: Boolean) {
                if (!isAdded) return
                clearSpeakerProgress.visibility = if (running) View.VISIBLE else View.GONE
                clearSpeakerButton.text = getString(
                    if (running) R.string.motoparts_audio_clear_speaker_stop
                    else R.string.motoparts_audio_clear_speaker_start
                )
                if (!running) {
                    clearSpeakerProgress.progress = 0
                    clearSpeakerSummary.text = getString(R.string.motoparts_audio_clear_speaker_idle)
                    spectrumView.setClearSpeakerState(false, 0, 0f)
                }
            }
        })

        clearSpeakerButton.setOnClickListener {
            if (clearSpeakerController.isRunning()) {
                clearSpeakerController.stop()
            } else {
                clearSpeakerController.start()
            }
        }
    }

    private fun formatEqDb(db: Float): String {
        val sign = if (db > 0f) "+" else ""
        return "$sign%.1f dB".format(java.util.Locale.US, db)
    }
}
