/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.display

import androidx.fragment.app.Fragment
import org.lineageos.fogosparts.BasePartsActivity

/**
 * Activity for MotoParts Display options.
 */
class DisplaySettingsActivity : BasePartsActivity() {
    override val fragmentTag: String = "DisplaySettingsActivity"
    override fun createFragment(): Fragment = DisplaySettingsFragment()
}
