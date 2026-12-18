/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.power

import androidx.fragment.app.Fragment
import org.lineageos.fogosparts.BasePartsActivity

class BypassChargingActivity : BasePartsActivity() {
    override val fragmentTag: String = "BypassChargingActivity"
    override fun createFragment(): Fragment = BatterySettingsFragment()
}
