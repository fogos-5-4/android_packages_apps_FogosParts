/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import androidx.fragment.app.Fragment
import org.lineageos.fogosparts.BasePartsActivity

class KernelManagerActivity : BasePartsActivity() {
    override val fragmentTag: String = "kernel_manager"
    override fun createFragment(): Fragment = KernelManagerFragment()
}
