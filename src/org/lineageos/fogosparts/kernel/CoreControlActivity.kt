/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import androidx.fragment.app.Fragment
import org.lineageos.fogosparts.BasePartsActivity

class CoreControlActivity : BasePartsActivity() {
    override val fragmentTag: String = "core_control"
    override fun createFragment(): Fragment = CoreControlFragment()
}
