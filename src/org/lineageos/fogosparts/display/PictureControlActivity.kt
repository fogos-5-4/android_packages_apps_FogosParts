/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.display

import androidx.fragment.app.Fragment
import org.lineageos.fogosparts.BasePartsActivity

class PictureControlActivity : BasePartsActivity() {
    override val fragmentTag: String = "PictureControlActivity"
    override fun createFragment(): Fragment = DisplaySettingsFragment()
}
