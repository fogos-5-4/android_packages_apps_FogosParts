/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.display

import android.content.Context
import androidx.preference.PreferenceManager
import org.lineageos.fogosparts.FileUtils
import org.lineageos.fogosparts.KCAL_DIR
import org.lineageos.fogosparts.PREF_KCAL_CONT
import org.lineageos.fogosparts.PREF_KCAL_ENABLED
import org.lineageos.fogosparts.PREF_KCAL_HUE
import org.lineageos.fogosparts.PREF_KCAL_SAT
import org.lineageos.fogosparts.PREF_KCAL_VAL

object KcalUtils {

    // UI slider ranges (0 = neutral / the panel's normal output)
    const val HUE_UI_MIN = -180
    const val HUE_UI_MAX = 180
    const val SAT_UI_MIN = -100
    const val SAT_UI_MAX = 100
    const val CONT_UI_MIN = -100
    const val CONT_UI_MAX = 100
    // Intensity reduces display luminance smoothly via DSPP PCC RGB gain (256 down to 30)
    const val RED_UI_MIN = -100
    const val RED_UI_MAX = 0

    // Kernel ranges / defaults (from the display driver)
    private const val HUE_KMAX = 1536        // 0..1536 == 0..360 degrees
    private const val ADJ_KMIN = 128
    private const val ADJ_KMAX = 383
    private const val ADJ_KDEFAULT = 255
    private const val PCC_MIN = 30
    private const val PCC_DEFAULT = 256

    private fun node(name: String) = "$KCAL_DIR/$name"

    fun isSupported(): Boolean = FileUtils.fileExists(node("kcal_enable"))

    fun isEnabled(): Boolean =
        FileUtils.readOneLine(node("kcal_enable"))?.trim() == "1"

    fun setEnabled(enabled: Boolean): Boolean =
        FileUtils.writeLine(node("kcal_enable"), if (enabled) "1" else "0")

    // Hue: UI degrees (-180..180) -> kernel 0..1536 (0..360 deg; negatives wrap)
    fun setHue(uiDegrees: Int): Boolean {
        val deg = ((uiDegrees % 360) + 360) % 360
        return FileUtils.writeLine(node("kcal_hue"), (deg * HUE_KMAX / 360).toString())
    }

    private fun adjToKernel(ui: Int): Int =
        (ADJ_KDEFAULT + ui * (ADJ_KMAX - ADJ_KDEFAULT) / SAT_UI_MAX)
            .coerceIn(ADJ_KMIN, ADJ_KMAX)

    // Saturation: UI -100..100 -> kernel 128..383 (neutral 255)
    fun setSat(ui: Int): Boolean =
        FileUtils.writeLine(node("kcal_sat"), adjToKernel(ui).toString())

    // Intensity: UI -100..0 -> DSPP PCC RGB gain 30..256 (neutral 256) + kcal_val
    fun setVal(ui: Int): Boolean {
        val clamped = ui.coerceIn(RED_UI_MIN, RED_UI_MAX)
        val pccGain = (PCC_DEFAULT + clamped * (PCC_DEFAULT - PCC_MIN) / -RED_UI_MIN)
            .coerceIn(PCC_MIN, PCC_DEFAULT)
        val pccOk = FileUtils.writeLine(node("kcal"), "$pccGain $pccGain $pccGain")
        val hsicVal = (ADJ_KDEFAULT + clamped * (ADJ_KDEFAULT - ADJ_KMIN) / -RED_UI_MIN)
            .coerceIn(ADJ_KMIN, ADJ_KDEFAULT)
        val hsicOk = FileUtils.writeLine(node("kcal_val"), hsicVal.toString())
        return pccOk || hsicOk
    }

    // Contrast: UI -100..100 -> kernel 128..383 (neutral 255)
    fun setCont(ui: Int): Boolean =
        FileUtils.writeLine(node("kcal_cont"), adjToKernel(ui).toString())

    // Back to the driver defaults
    fun resetToDefaults(): Boolean {
        var ok = setHue(0)
        ok = setSat(0) && ok
        ok = setVal(0) && ok
        ok = setCont(0) && ok
        return ok
    }

    // Re-apply the saved state after boot (the driver resets to defaults on reboot)
    fun restoreOnBoot(context: Context) {
        if (!isSupported()) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        setEnabled(prefs.getBoolean(PREF_KCAL_ENABLED, true))
        setHue(prefs.getInt(PREF_KCAL_HUE, 0))
        setSat(prefs.getInt(PREF_KCAL_SAT, 0))
        setVal(prefs.getInt(PREF_KCAL_VAL, 0))
        setCont(prefs.getInt(PREF_KCAL_CONT, 0))
    }
}
