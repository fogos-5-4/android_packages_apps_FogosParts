/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts

import android.os.Bundle
import com.android.settingslib.widget.SettingsBasePreferenceFragment

/**
 * Top-level MotoParts preference fragment hosting device control sections.
 */
class MotoPartsFragment : SettingsBasePreferenceFragment() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.motoparts_settings, rootKey)
    }
}
