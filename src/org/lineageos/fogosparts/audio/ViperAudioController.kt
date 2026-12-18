/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.preference.PreferenceManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.UUID
import java.util.zip.CRC32
import kotlin.math.roundToInt

/**
 * Controls the native libv4a_re.so ViPER4Android FX audio effect on global session 0.
 */
object ViperAudioController {

    private const val TAG = "FogosPartsV4A"

    private val UUID_EFFECT_TYPE_NULL: UUID = UUID.fromString("ec7178ec-e5e1-4432-a3f4-4657e6795210")
    private val UUID_V4A: UUID = UUID.fromString("90380da3-8536-4744-a6a3-5731970e640f")

    // SharedPreferences keys (all stored under default shared preferences)
    const val KEY_MASTER_ENABLE = "v4a_master_enable"
    const val KEY_OUTPUT_GAIN = "v4a_gate_output_volume"          // 0..21 (default 11 = 0.0 dB)
    const val KEY_OUTPUT_PAN = "v4a_gate_channel_pan"             // 0..100 (default 50 = center)
    const val KEY_OUTPUT_LIMITER = "v4a_gate_limiter"             // 0..5 (default 5 = 0.0 dB)

    const val KEY_FIR_EQ_ENABLE = "v4a_fir_eq_enable"
    const val KEY_FIR_EQ_PRESET = "v4a_fir_eq_preset"
    const val KEY_FIR_EQ_BANDS = "v4a_fir_eq_bands"               // semicolon floats

    const val KEY_VBASS_ENABLE = "v4a_bass_enable"
    const val KEY_VBASS_MODE = "v4a_bass_mode"                    // 0..2
    const val KEY_VBASS_FREQ = "v4a_bass_frequency"               // 15..150 Hz (default 70)
    const val KEY_VBASS_GAIN = "v4a_bass_gain"                    // 0..11 (default 0 = 3.5 dB)

    const val KEY_VCLARITY_ENABLE = "v4a_clarity_enable"
    const val KEY_VCLARITY_MODE = "v4a_clarity_mode"              // 0..2
    const val KEY_VCLARITY_GAIN = "v4a_clarity_gain"              // 0..9 (default 1 = 3.5 dB)

    const val KEY_VSE_ENABLE = "v4a_vse_enable"
    const val KEY_VSE_STRENGTH = "v4a_vse_strength"               // 0..100 (default 10)

    const val KEY_FIELD_SURROUND_ENABLE = "v4a_field_surround_enable"
    const val KEY_FIELD_SURROUND_STRENGTH = "v4a_field_surround_strength" // 0..8
    const val KEY_FIELD_SURROUND_MID = "v4a_field_surround_mid"   // 0..10 (default 5)

    const val KEY_DIFF_SURROUND_ENABLE = "v4a_diff_surround_enable"
    const val KEY_DIFF_SURROUND_DELAY = "v4a_diff_surround_delay" // 0..19 -> 1..20 ms (default 4 = 5ms)

    const val KEY_REVERB_ENABLE = "v4a_reverb_enable"
    const val KEY_REVERB_ROOM_SIZE = "v4a_reverb_room_size"       // 0..10
    const val KEY_REVERB_ROOM_WIDTH = "v4a_reverb_room_width"     // 0..10
    const val KEY_REVERB_DAMP = "v4a_reverb_damp"                 // 0..100
    const val KEY_REVERB_WET = "v4a_reverb_wet"                   // 0..100
    const val KEY_REVERB_DRY = "v4a_reverb_dry"                   // 0..100 (default 50)

    const val KEY_DYNAMIC_SYSTEM_ENABLE = "v4a_dynamic_system_enable"
    const val KEY_DYNAMIC_SYSTEM_INDEX = "v4a_dynamic_system_index" // 0..102 (default 4 = Common earphone V2)
    const val KEY_DYNAMIC_SYSTEM_STRENGTH = "v4a_dynamic_system_strength" // 0..100

    const val KEY_PLAYBACK_GAIN_ENABLE = "v4a_playback_gain_enable"
    const val KEY_PLAYBACK_GAIN_RATIO = "v4a_playback_gain_ratio" // 0..2 (default 1 = Moderate)
    const val KEY_PLAYBACK_GAIN_MAX = "v4a_playback_gain_max"     // 0..10 (default 3 = 4x)
    const val KEY_PLAYBACK_GAIN_THRESHOLD = "v4a_playback_gain_threshold" // 0..5 (default 5 = 0dB)

    const val KEY_FET_ENABLE = "v4a_fet_enable"
    const val KEY_FET_THRESHOLD = "v4a_fet_threshold"           // 0..100
    const val KEY_FET_RATIO = "v4a_fet_ratio"                   // 0..100
    const val KEY_FET_KNEE = "v4a_fet_knee"                     // 0..100
    const val KEY_FET_AUTO_KNEE = "v4a_fet_auto_knee"           // bool
    const val KEY_FET_GAIN = "v4a_fet_gain"                     // 0..100
    const val KEY_FET_AUTO_GAIN = "v4a_fet_auto_gain"           // bool
    const val KEY_FET_ATTACK = "v4a_fet_attack"                 // 0..100
    const val KEY_FET_AUTO_ATTACK = "v4a_fet_auto_attack"       // bool
    const val KEY_FET_RELEASE = "v4a_fet_release"               // 0..100
    const val KEY_FET_AUTO_RELEASE = "v4a_fet_auto_release"     // bool
    const val KEY_FET_NO_CLIP = "v4a_fet_no_clip"               // bool

    const val KEY_CONVOLVER_ENABLE = "v4a_convolver_enable"
    const val KEY_CONVOLVER_NAME = "v4a_convolver_name"
    const val KEY_CONVOLVER_FILE = "v4a_convolver_file"
    const val KEY_CONVOLVER_CROSS_CHANNEL = "v4a_convolver_cross_channel" // 0..100

    const val KEY_DDC_ENABLE = "v4a_ddc_enable"
    const val KEY_DDC_NAME = "v4a_ddc_name"
    const val KEY_DDC_COEFFS = "v4a_ddc_coeffs"

    const val KEY_TUBE_ENABLE = "v4a_tube_enable"

    const val KEY_CURE_ENABLE = "v4a_cure_enable"
    const val KEY_CURE_LEVEL = "v4a_cure_level"                   // 0..2

    const val KEY_ANALOGX_ENABLE = "v4a_analogx_enable"
    const val KEY_ANALOGX_LEVEL = "v4a_analogx_level"             // 0..2

    const val KEY_SPEAKER_OPT_ENABLE = "v4a_speaker_opt_enable"

    const val KEY_VHS_ENABLE = "v4a_vhs_enable"
    const val KEY_VHS_QUALITY = "v4a_vhs_quality"                 // 0..4

    // Native libv4a_re.so command IDs
    private const val PARAM_DRIVER_ENABLE = 0x00009002
    private const val PARAM_CONVOLVER_ENABLE = 0x00010002
    private const val PARAM_CONVOLVER_PREPARE = 0x00010004
    private const val PARAM_CONVOLVER_CHUNK = 0x00010005
    private const val PARAM_CONVOLVER_COMMIT = 0x00010006
    private const val PARAM_CONVOLVER_CROSS_CHANNEL = 0x00010007
    private const val PARAM_VHS_ENABLE = 0x00010008
    private const val PARAM_VHS_QUALITY = 0x00010009
    private const val PARAM_DDC_ENABLE = 0x0001000a
    private const val PARAM_DDC_COEFFS = 0x0001000b
    private const val PARAM_VSE_ENABLE = 0x0001000c
    private const val PARAM_VSE_REFERENCE = 0x0001000d
    private const val PARAM_VSE_STRENGTH = 0x0001000e
    private const val PARAM_FIR_EQ_ENABLE = 0x0001000f
    private const val PARAM_FIR_EQ_BAND = 0x00010010
    private const val PARAM_FIELD_SURROUND_ENABLE = 0x00010011
    private const val PARAM_FIELD_SURROUND_MID = 0x00010013
    private const val PARAM_FIELD_SURROUND_STRENGTH = 0x00010014
    private const val PARAM_DIFF_SURROUND_ENABLE = 0x00010015
    private const val PARAM_DIFF_SURROUND_DELAY = 0x00010016
    private const val PARAM_REVERB_ENABLE = 0x00010017
    private const val PARAM_REVERB_ROOM_SIZE = 0x00010018
    private const val PARAM_REVERB_ROOM_WIDTH = 0x00010019
    private const val PARAM_REVERB_DAMP = 0x0001001a
    private const val PARAM_REVERB_WET = 0x0001001b
    private const val PARAM_REVERB_DRY = 0x0001001c
    private const val PARAM_PLAYBACK_GAIN_ENABLE = 0x0001001d
    private const val PARAM_PLAYBACK_GAIN_RATIO = 0x0001001e
    private const val PARAM_PLAYBACK_GAIN_THRESHOLD = 0x0001001f
    private const val PARAM_PLAYBACK_GAIN_MAX_SCALER = 0x00010020
    private const val PARAM_DYNAMIC_SYSTEM_ENABLE = 0x00010021
    private const val PARAM_DYNAMIC_SYSTEM_XCOEFF = 0x00010022
    private const val PARAM_DYNAMIC_SYSTEM_YCOEFF = 0x00010023
    private const val PARAM_DYNAMIC_SYSTEM_GAIN = 0x00010024
    private const val PARAM_DYNAMIC_SYSTEM_BASS = 0x00010025
    private const val PARAM_VBASS_ENABLE = 0x00010026
    private const val PARAM_VBASS_MODE = 0x00010027
    private const val PARAM_VBASS_FREQUENCY = 0x00010028
    private const val PARAM_VBASS_GAIN = 0x00010029
    private const val PARAM_VCLARITY_ENABLE = 0x0001002a
    private const val PARAM_VCLARITY_MODE = 0x0001002b
    private const val PARAM_VCLARITY_GAIN = 0x0001002c
    private const val PARAM_CURE_ENABLE = 0x0001002d
    private const val PARAM_CURE_LEVEL = 0x0001002e
    private const val PARAM_TUBE_ENABLE = 0x0001002f
    private const val PARAM_ANALOGX_ENABLE = 0x00010030
    private const val PARAM_ANALOGX_MODE = 0x00010031
    private const val PARAM_GATE_OUTPUT_VOLUME = 0x00010032
    private const val PARAM_GATE_CHANNEL_PAN = 0x00010033
    private const val PARAM_GATE_LIMITER = 0x00010034
    private const val PARAM_SPEAKER_OPT_ENABLE = 0x00010043
    private const val PARAM_FET_ENABLE = 0x0001004a
    private const val PARAM_FET_THRESHOLD = 0x0001004b
    private const val PARAM_FET_RATIO = 0x0001004c
    private const val PARAM_FET_KNEE = 0x0001004d
    private const val PARAM_FET_AUTO_KNEE = 0x0001004e
    private const val PARAM_FET_GAIN = 0x0001004f
    private const val PARAM_FET_AUTO_GAIN = 0x00010050
    private const val PARAM_FET_ATTACK = 0x00010051
    private const val PARAM_FET_AUTO_ATTACK = 0x00010052
    private const val PARAM_FET_RELEASE = 0x00010053
    private const val PARAM_FET_AUTO_RELEASE = 0x00010054
    private const val PARAM_FET_KNEE_MULTI = 0x00010055
    private const val PARAM_FET_MAX_ATTACK = 0x00010056
    private const val PARAM_FET_MAX_RELEASE = 0x00010057
    private const val PARAM_FET_CREST = 0x00010058
    private const val PARAM_FET_ADAPT = 0x00010059
    private const val PARAM_FET_NO_CLIP = 0x0001005a

    private var effectCtor: Constructor<AudioEffect>? = null
    private var setParamMethod: Method? = null
    private var sessionEffect: AudioEffect? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    init {
        try {
            effectCtor = AudioEffect::class.java.getConstructor(
                UUID::class.java,
                UUID::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            setParamMethod = AudioEffect::class.java.getMethod(
                "setParameter",
                ByteArray::class.java,
                ByteArray::class.java,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to reflect AudioEffect hidden APIs", t)
        }
    }

    fun isDriverAvailable(): Boolean {
        return try {
            AudioEffect.queryEffects()?.any { it.uuid == UUID_V4A } == true
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to query audio effects", t)
            false
        }
    }

    @Synchronized
    private fun getOrCreateEffect(): AudioEffect? {
        sessionEffect?.let { existing ->
            return try {
                if (existing.hasControl()) existing
                else {
                    existing.release()
                    createEffect().also { sessionEffect = it }
                }
            } catch (_: Throwable) {
                createEffect().also { sessionEffect = it }
            }
        }
        return createEffect().also { sessionEffect = it }
    }

    private fun createEffect(): AudioEffect? {
        if (!isDriverAvailable()) return null
        return try {
            effectCtor?.newInstance(UUID_EFFECT_TYPE_NULL, UUID_V4A, 100, 0)?.also { effect ->
                effect.setControlStatusListener { _, controlGranted ->
                    Log.d(TAG, "AudioEffect control changed: hasControl=$controlGranted")
                }
                effect.setEnableStatusListener { _, enabled ->
                    Log.d(TAG, "AudioEffect enable changed: enabled=$enabled")
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to instantiate ViPER4Android AudioEffect on session 0", t)
            null
        }
    }

    @Synchronized
    fun release() {
        try {
            sessionEffect?.release()
        } catch (_: Throwable) {
        } finally {
            sessionEffect = null
        }
    }

    fun isMasterEnabled(context: Context): Boolean {
        return PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(KEY_MASTER_ENABLE, false)
    }

    fun restoreOnBoot(context: Context) {
        applyAllFromPrefs(context)
    }

    @Synchronized
    fun applyAllFromPrefs(context: Context) {
        val effect = getOrCreateEffect() ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val masterEnabled = prefs.getBoolean(KEY_MASTER_ENABLE, false)

        try {
            applyLimiter(effect, prefs)
            applyDdc(effect, prefs)
            applyVse(effect, prefs)
            applyFirEq(effect, prefs)
            applyFieldSurround(effect, prefs)
            applyDiffSurround(effect, prefs)
            applyReverb(effect, prefs)
            applyPlaybackGain(effect, prefs)
            applyDynamicSystem(effect, prefs)
            applyViperBass(effect, prefs)
            applyViperClarity(effect, prefs)
            applyCure(effect, prefs)
            applyTube(effect, prefs)
            applyAnalogX(effect, prefs)
            applyVhs(effect, prefs)
            applySpeakerOpt(effect, prefs)
            applyFet(effect, prefs)
            applyConvolver(context, effect, prefs)

            setBoolParam(effect, PARAM_DRIVER_ENABLE, masterEnabled)

            if (effect.hasControl()) {
                val enableRet = effect.setEnabled(masterEnabled)
                Log.i(TAG, "applyAllFromPrefs: master=$masterEnabled enabled=$enableRet")
                if (enableRet != AudioEffect.SUCCESS) {
                    Log.w(TAG, "effect.setEnabled($masterEnabled) returned error $enableRet")
                }
                if (masterEnabled) {
                    mainHandler.postDelayed({
                        try {
                            getOrCreateEffect()?.let { delayedEffect ->
                                if (delayedEffect.hasControl()) {
                                    applyTube(delayedEffect, prefs)
                                    applyDdc(delayedEffect, prefs)
                                }
                            }
                        } catch (_: Throwable) {
                        }
                    }, 20L)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error applying ViPER parameters", t)
        }
    }

    fun applyLimiter(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyLimiter(it, prefs) }
    }

    private fun applyLimiter(effect: AudioEffect, prefs: SharedPreferences) {
        val volIdx = prefs.getInt(KEY_OUTPUT_GAIN, 11).coerceIn(0, ViperPresets.OUTPUT_VOLUME_VALUES.lastIndex)
        val pan = prefs.getInt(KEY_OUTPUT_PAN, 50).coerceIn(0, 100)
        val limIdx = prefs.getInt(KEY_OUTPUT_LIMITER, 5).coerceIn(0, ViperPresets.OUTPUT_DB_VALUES.lastIndex)

        setIntParam(effect, PARAM_GATE_OUTPUT_VOLUME, ViperPresets.OUTPUT_VOLUME_VALUES[volIdx])
        setIntParam(effect, PARAM_GATE_CHANNEL_PAN, pan * 2 - 100)
        setIntParam(effect, PARAM_GATE_LIMITER, ViperPresets.OUTPUT_DB_VALUES[limIdx])
    }

    fun applyFirEq(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyFirEq(it, prefs) }
    }

    private fun applyFirEq(effect: AudioEffect, prefs: SharedPreferences) {
        val enabled = prefs.getBoolean(KEY_FIR_EQ_ENABLE, false)
        setBoolParam(effect, PARAM_FIR_EQ_ENABLE, enabled)
        val gains = ViperPresets.parseEqValues(prefs.getString(KEY_FIR_EQ_BANDS, "") ?: "")
        for (band in gains.indices) {
            val scaled = (gains[band] * 100f).roundToInt()
            setIntArrayParam(effect, PARAM_FIR_EQ_BAND, band, scaled)
        }
    }

    fun applyViperBass(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyViperBass(it, prefs) }
    }

    private fun applyViperBass(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_VBASS_ENABLE, prefs.getBoolean(KEY_VBASS_ENABLE, false))
        setIntParam(effect, PARAM_VBASS_MODE, prefs.getInt(KEY_VBASS_MODE, 0).coerceIn(0, 2))
        setIntParam(effect, PARAM_VBASS_FREQUENCY, prefs.getInt(KEY_VBASS_FREQ, 70).coerceIn(15, 150))
        val gainIdx = prefs.getInt(KEY_VBASS_GAIN, 0).coerceIn(0, ViperPresets.VBASS_BOOST_DB.lastIndex)
        setIntParam(effect, PARAM_VBASS_GAIN, gainIdx * 50 + 50)
    }

    fun applyViperClarity(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyViperClarity(it, prefs) }
    }

    private fun applyViperClarity(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_VCLARITY_ENABLE, prefs.getBoolean(KEY_VCLARITY_ENABLE, false))
        setIntParam(effect, PARAM_VCLARITY_MODE, prefs.getInt(KEY_VCLARITY_MODE, 0).coerceIn(0, 2))
        val gainIdx = prefs.getInt(KEY_VCLARITY_GAIN, 1).coerceIn(0, ViperPresets.VCLARITY_BOOST_DB.lastIndex)
        setIntParam(effect, PARAM_VCLARITY_GAIN, gainIdx * 50)
    }

    fun applyVse(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyVse(it, prefs) }
    }

    private fun applyVse(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_VSE_ENABLE, prefs.getBoolean(KEY_VSE_ENABLE, false))
        setIntParam(effect, PARAM_VSE_REFERENCE, 7600)
        val strength = prefs.getInt(KEY_VSE_STRENGTH, 10).coerceIn(0, 100)
        setIntParam(effect, PARAM_VSE_STRENGTH, (strength * 5.6).toInt())
    }

    fun applyFieldSurround(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyFieldSurround(it, prefs) }
    }

    private fun applyFieldSurround(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_FIELD_SURROUND_ENABLE, prefs.getBoolean(KEY_FIELD_SURROUND_ENABLE, false))
        val strength = prefs.getInt(KEY_FIELD_SURROUND_STRENGTH, 0).coerceIn(0, 8)
        val mid = prefs.getInt(KEY_FIELD_SURROUND_MID, 5).coerceIn(0, 10)
        setIntParam(effect, PARAM_FIELD_SURROUND_STRENGTH, strength * 75 + 200)
        setIntParam(effect, PARAM_FIELD_SURROUND_MID, mid * 10 + 100)
    }

    fun applyDiffSurround(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyDiffSurround(it, prefs) }
    }

    private fun applyDiffSurround(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_DIFF_SURROUND_ENABLE, prefs.getBoolean(KEY_DIFF_SURROUND_ENABLE, false))
        val delayIdx = prefs.getInt(KEY_DIFF_SURROUND_DELAY, 4).coerceIn(0, 19)
        setIntParam(effect, PARAM_DIFF_SURROUND_DELAY, (delayIdx + 1) * 100)
    }

    fun applyReverb(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyReverb(it, prefs) }
    }

    private fun applyReverb(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_REVERB_ENABLE, prefs.getBoolean(KEY_REVERB_ENABLE, false))
        setIntParam(effect, PARAM_REVERB_ROOM_SIZE, prefs.getInt(KEY_REVERB_ROOM_SIZE, 0).coerceIn(0, 10) * 10)
        setIntParam(effect, PARAM_REVERB_ROOM_WIDTH, prefs.getInt(KEY_REVERB_ROOM_WIDTH, 0).coerceIn(0, 10) * 10)
        setIntParam(effect, PARAM_REVERB_DAMP, prefs.getInt(KEY_REVERB_DAMP, 0).coerceIn(0, 100))
        setIntParam(effect, PARAM_REVERB_WET, prefs.getInt(KEY_REVERB_WET, 0).coerceIn(0, 100))
        setIntParam(effect, PARAM_REVERB_DRY, prefs.getInt(KEY_REVERB_DRY, 50).coerceIn(0, 100))
    }

    fun applyDynamicSystem(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyDynamicSystem(it, prefs) }
    }

    private fun applyDynamicSystem(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_DYNAMIC_SYSTEM_ENABLE, prefs.getBoolean(KEY_DYNAMIC_SYSTEM_ENABLE, false))
        val idx = prefs.getInt(KEY_DYNAMIC_SYSTEM_INDEX, 4).coerceIn(0, ViperPresets.DYNAMIC_SYSTEM_DEVICES.lastIndex)
        val nums = ViperPresets.DYNAMIC_SYSTEM_DEVICES[idx].coeffs.split(';').mapNotNull { it.toIntOrNull() }
        if (nums.size >= 6) {
            setIntArrayParam(effect, PARAM_DYNAMIC_SYSTEM_XCOEFF, nums[0], nums[1])
            setIntArrayParam(effect, PARAM_DYNAMIC_SYSTEM_YCOEFF, nums[2], nums[3])
            setIntArrayParam(effect, PARAM_DYNAMIC_SYSTEM_GAIN, nums[4], nums[5])
        }
        val bass = prefs.getInt(KEY_DYNAMIC_SYSTEM_STRENGTH, 0).coerceIn(0, 100)
        setIntParam(effect, PARAM_DYNAMIC_SYSTEM_BASS, bass * 20 + 100)
    }

    fun applyPlaybackGain(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyPlaybackGain(it, prefs) }
    }

    private fun applyPlaybackGain(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_PLAYBACK_GAIN_ENABLE, prefs.getBoolean(KEY_PLAYBACK_GAIN_ENABLE, false))
        val ratioIdx = prefs.getInt(KEY_PLAYBACK_GAIN_RATIO, 1).coerceIn(0, ViperPresets.PLAYBACK_GAIN_RATIO_VALUES.lastIndex)
        val maxIdx = prefs.getInt(KEY_PLAYBACK_GAIN_MAX, 3).coerceIn(0, ViperPresets.MULTI_FACTOR_VALUES.lastIndex)
        val threshIdx = prefs.getInt(KEY_PLAYBACK_GAIN_THRESHOLD, 5).coerceIn(0, ViperPresets.OUTPUT_DB_VALUES.lastIndex)
        setIntParam(effect, PARAM_PLAYBACK_GAIN_RATIO, ViperPresets.PLAYBACK_GAIN_RATIO_VALUES[ratioIdx])
        setIntParam(effect, PARAM_PLAYBACK_GAIN_MAX_SCALER, ViperPresets.MULTI_FACTOR_VALUES[maxIdx])
        setIntParam(effect, PARAM_PLAYBACK_GAIN_THRESHOLD, ViperPresets.OUTPUT_DB_VALUES[threshIdx])
    }

    fun applyFet(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyFet(it, prefs) }
    }

    private fun applyFet(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_FET_ENABLE, prefs.getBoolean(KEY_FET_ENABLE, false))
        setIntParam(effect, PARAM_FET_THRESHOLD, prefs.getInt(KEY_FET_THRESHOLD, 100))
        setIntParam(effect, PARAM_FET_RATIO, prefs.getInt(KEY_FET_RATIO, 100))
        setBoolParam(effect, PARAM_FET_AUTO_KNEE, prefs.getBoolean(KEY_FET_AUTO_KNEE, true))
        setIntParam(effect, PARAM_FET_KNEE, prefs.getInt(KEY_FET_KNEE, 100))
        setIntParam(effect, PARAM_FET_KNEE_MULTI, 0)
        setBoolParam(effect, PARAM_FET_AUTO_GAIN, prefs.getBoolean(KEY_FET_AUTO_GAIN, true))
        setIntParam(effect, PARAM_FET_GAIN, prefs.getInt(KEY_FET_GAIN, 100))
        setBoolParam(effect, PARAM_FET_AUTO_ATTACK, prefs.getBoolean(KEY_FET_AUTO_ATTACK, true))
        setIntParam(effect, PARAM_FET_ATTACK, prefs.getInt(KEY_FET_ATTACK, 20))
        setIntParam(effect, PARAM_FET_MAX_ATTACK, 80)
        setBoolParam(effect, PARAM_FET_AUTO_RELEASE, prefs.getBoolean(KEY_FET_AUTO_RELEASE, true))
        setIntParam(effect, PARAM_FET_RELEASE, prefs.getInt(KEY_FET_RELEASE, 50))
        setIntParam(effect, PARAM_FET_MAX_RELEASE, 80)
        setIntParam(effect, PARAM_FET_CREST, 20)
        setIntParam(effect, PARAM_FET_ADAPT, 50)
        setBoolParam(effect, PARAM_FET_NO_CLIP, prefs.getBoolean(KEY_FET_NO_CLIP, true))
    }

    fun applyTube(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyTube(it, prefs) }
    }

    private fun applyTube(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_TUBE_ENABLE, prefs.getBoolean(KEY_TUBE_ENABLE, false))
    }

    fun applyCure(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyCure(it, prefs) }
    }

    private fun applyCure(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_CURE_ENABLE, prefs.getBoolean(KEY_CURE_ENABLE, false))
        setIntParam(effect, PARAM_CURE_LEVEL, prefs.getInt(KEY_CURE_LEVEL, 0).coerceIn(0, 2))
    }

    fun applyAnalogX(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyAnalogX(it, prefs) }
    }

    private fun applyAnalogX(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_ANALOGX_ENABLE, prefs.getBoolean(KEY_ANALOGX_ENABLE, false))
        setIntParam(effect, PARAM_ANALOGX_MODE, prefs.getInt(KEY_ANALOGX_LEVEL, 0).coerceIn(0, 2))
    }

    fun applySpeakerOpt(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applySpeakerOpt(it, prefs) }
    }

    private fun applySpeakerOpt(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_SPEAKER_OPT_ENABLE, prefs.getBoolean(KEY_SPEAKER_OPT_ENABLE, false))
    }

    fun applyVhs(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyVhs(it, prefs) }
    }

    private fun applyVhs(effect: AudioEffect, prefs: SharedPreferences) {
        setBoolParam(effect, PARAM_VHS_ENABLE, prefs.getBoolean(KEY_VHS_ENABLE, false))
        setIntParam(effect, PARAM_VHS_QUALITY, prefs.getInt(KEY_VHS_QUALITY, 0).coerceIn(0, 4))
    }

    fun applyDdc(prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyDdc(it, prefs) }
    }

    private fun applyDdc(effect: AudioEffect, prefs: SharedPreferences) {
        val enabled = prefs.getBoolean(KEY_DDC_ENABLE, false)
        setBoolParam(effect, PARAM_DDC_ENABLE, enabled)
        if (!enabled) return
        val coeffsRaw = prefs.getString(KEY_DDC_COEFFS, null)
        val floats = parseVdcFloats(coeffsRaw)
        sendDdcFloats(effect, floats)
    }

    private fun sendDdcFloats(effect: AudioEffect, floats: FloatArray) {
        val pairs = floats.size / 2
        val buf = ByteBuffer.allocate(4 + floats.size * 4).order(ByteOrder.nativeOrder())
        buf.putInt(pairs)
        floats.forEach { buf.putFloat(it) }
        setBytesParam(effect, PARAM_DDC_COEFFS, buf.array())
    }

    fun applyConvolver(context: Context, prefs: SharedPreferences) {
        getOrCreateEffect()?.let { applyConvolver(context, it, prefs) }
    }

    private fun applyConvolver(context: Context, effect: AudioEffect, prefs: SharedPreferences) {
        val enabled = prefs.getBoolean(KEY_CONVOLVER_ENABLE, false)
        setBoolParam(effect, PARAM_CONVOLVER_ENABLE, enabled)
        setIntParam(effect, PARAM_CONVOLVER_CROSS_CHANNEL, prefs.getInt(KEY_CONVOLVER_CROSS_CHANNEL, 0).coerceIn(0, 100))
        if (!enabled) return
        val irFileName = prefs.getString(KEY_CONVOLVER_FILE, null) ?: return
        val file = File(context.filesDir, irFileName)
        if (!file.exists()) {
            setIntArrayParam(effect, PARAM_CONVOLVER_PREPARE, 0, 0, 1)
            return
        }
        val decoded = decodeWavToFloatPcm(file)
        if (decoded == null) {
            setIntArrayParam(effect, PARAM_CONVOLVER_PREPARE, 0, 0, 1)
            return
        }
        val (channels, floatBytes) = decoded
        sendConvolverKernel(effect, irFileName, channels, floatBytes)
    }

    private fun sendConvolverKernel(effect: AudioEffect, kernelName: String, channels: Int, floatBytes: ByteArray) {
        val sessionId = Random().nextInt()
        setIntArrayParam(effect, PARAM_CONVOLVER_PREPARE, sessionId, channels, 0)

        var offset = 0
        var remaining = floatBytes.size
        while (remaining > 0) {
            val chunkLen = minOf(8184, remaining)
            val floatCount = chunkLen / 4
            val pkt = ByteBuffer.allocate(8192).order(ByteOrder.nativeOrder())
            pkt.putInt(sessionId)
            pkt.putInt(floatCount)
            pkt.put(floatBytes, offset, chunkLen)
            setBytesParam(effect, PARAM_CONVOLVER_CHUNK, pkt.array())
            offset += chunkLen
            remaining -= chunkLen
        }

        val dataCrc = CRC32().apply { update(floatBytes) }.value.toInt()
        val nameCrc = CRC32().apply { update(kernelName.toByteArray(Charsets.UTF_8)) }.value.toInt()
        setIntArrayParam(effect, PARAM_CONVOLVER_COMMIT, sessionId, dataCrc, nameCrc)
    }

    fun importVdc(context: Context, uri: Uri): String? {
        return try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return null
            val coeffsLine = text.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("SR_48000:") || it.startsWith("SR_44100:") || it.contains(',') }
                ?: return null
            val payload = coeffsLine.substringAfter(':').trim()
            val floats = parseVdcFloats(payload)
            if (floats.size < 2) return null
            val name = uri.lastPathSegment?.substringAfterLast('/')?.removeSuffix(".vdc") ?: "Custom DDC"
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            prefs.edit()
                .putString(KEY_DDC_NAME, name)
                .putString(KEY_DDC_COEFFS, floats.joinToString(","))
                .putBoolean(KEY_DDC_ENABLE, true)
                .apply()
            applyDdc(prefs)
            name
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to import VDC", t)
            null
        }
    }

    fun importIrs(context: Context, uri: Uri): String? {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "custom_kernel.irs"
            val outFile = File(context.filesDir, "convolver_kernel.irs")
            outFile.writeBytes(bytes)
            if (decodeWavToFloatPcm(outFile) == null) {
                outFile.delete()
                return null
            }
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            prefs.edit()
                .putString(KEY_CONVOLVER_NAME, name)
                .putString(KEY_CONVOLVER_FILE, outFile.name)
                .putBoolean(KEY_CONVOLVER_ENABLE, true)
                .apply()
            applyConvolver(context, prefs)
            name
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to import IRS", t)
            null
        }
    }

    private fun parseVdcFloats(csv: String?): FloatArray {
        val parsed = csv?.split(',')
            ?.mapNotNull { it.trim().toFloatOrNull() }
            ?.toFloatArray()
        if (parsed != null && parsed.size >= 2 && parsed.size % 2 == 0) return parsed
        // Flat bypass filter (10 floats)
        return floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    }

    private fun decodeWavToFloatPcm(file: File): Pair<Int, ByteArray>? {
        return try {
            val data = file.readBytes()
            if (data.size < 44) return null
            val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val riff = ByteArray(4).also { buf.get(it) }
            if (String(riff) != "RIFF") return null
            buf.int // chunk size
            val wave = ByteArray(4).also { buf.get(it) }
            if (String(wave) != "WAVE") return null

            var channels = 2
            var bitsPerSample = 16
            var audioFormat = 1
            var pcmStart = -1
            var pcmSize = 0

            while (buf.remaining() >= 8) {
                val idBytes = ByteArray(4).also { buf.get(it) }
                val id = String(idBytes)
                val size = buf.int
                val nextPos = (buf.position() + size + (size and 1)).coerceAtMost(data.size)
                when (id) {
                    "fmt " -> if (size >= 16) {
                        audioFormat = buf.short.toInt() and 0xFFFF
                        channels = buf.short.toInt() and 0xFFFF
                        buf.int // sampleRate
                        buf.int // byteRate
                        buf.short // blockAlign
                        bitsPerSample = buf.short.toInt() and 0xFFFF
                    }
                    "data" -> {
                        pcmStart = buf.position()
                        pcmSize = minOf(size, buf.remaining())
                        break
                    }
                }
                buf.position(nextPos)
            }
            if (pcmStart < 0 || pcmSize <= 0 || channels <= 0) return null

            val out = ByteArrayOutputStream()
            val outBuf = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder())
            val src = ByteBuffer.wrap(data, pcmStart, pcmSize).order(ByteOrder.LITTLE_ENDIAN)

            when {
                audioFormat == 3 && bitsPerSample == 32 -> {
                    while (src.remaining() >= 4) {
                        outBuf.clear()
                        outBuf.putFloat(src.float)
                        out.write(outBuf.array())
                    }
                }
                audioFormat == 1 && bitsPerSample == 16 -> {
                    while (src.remaining() >= 2) {
                        outBuf.clear()
                        outBuf.putFloat(src.short / 32768f)
                        out.write(outBuf.array())
                    }
                }
                audioFormat == 1 && bitsPerSample == 24 -> {
                    while (src.remaining() >= 3) {
                        val b0 = src.get().toInt() and 0xFF
                        val b1 = src.get().toInt() and 0xFF
                        val b2 = src.get().toInt()
                        val sample = (b2 shl 16) or (b1 shl 8) or b0
                        outBuf.clear()
                        outBuf.putFloat(sample / 8388608f)
                        out.write(outBuf.array())
                    }
                }
                audioFormat == 1 && bitsPerSample == 32 -> {
                    while (src.remaining() >= 4) {
                        outBuf.clear()
                        outBuf.putFloat(src.int / 2147483648f)
                        out.write(outBuf.array())
                    }
                }
                else -> return null
            }
            Pair(channels, out.toByteArray())
        } catch (t: Throwable) {
            Log.w(TAG, "Invalid WAV/IRS file: ${file.name}", t)
            null
        }
    }

    private fun setBoolParam(effect: AudioEffect, paramId: Int, value: Boolean) {
        setIntParam(effect, paramId, if (value) 1 else 0)
    }

    private fun setIntParam(effect: AudioEffect, paramId: Int, value: Int) {
        setBytesParam(effect, paramId, intToBytes(value))
    }

    private fun setIntArrayParam(effect: AudioEffect, paramId: Int, vararg values: Int) {
        val buf = ByteBuffer.allocate(values.size * 4).order(ByteOrder.nativeOrder())
        values.forEach { buf.putInt(it) }
        setBytesParam(effect, paramId, buf.array())
    }

    private fun setBytesParam(effect: AudioEffect, paramId: Int, valueBytes: ByteArray) {
        try {
            if (!effect.hasControl()) {
                Log.w(TAG, "Skipping setParameter(0x${paramId.toString(16)}): lost control")
                return
            }
            val ret = setParamMethod?.invoke(effect, intToBytes(paramId), valueBytes) as? Int
            if (ret != null && ret != AudioEffect.SUCCESS) {
                Log.w(TAG, "setParameter(0x${paramId.toString(16)}) returned error $ret")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "setParameter(0x${paramId.toString(16)}) failed", t)
        }
    }

    private fun intToBytes(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.nativeOrder()).putInt(value).array()
}
