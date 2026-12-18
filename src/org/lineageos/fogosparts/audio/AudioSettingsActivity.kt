/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.audio

import org.lineageos.fogosparts.BasePartsActivity

/**
 * Activity hosting the Audio & Acoustics (ViPER4Android FX + Clear Speaker) settings screen.
 */
class AudioSettingsActivity : BasePartsActivity() {
    override val fragmentTag: String = "audio_settings"
    override fun createFragment() = AudioSettingsFragment()
}
