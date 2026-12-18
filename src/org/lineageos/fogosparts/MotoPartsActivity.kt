/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts

import androidx.fragment.app.Fragment

/**
 * Top-level MotoParts settings activity exposed in Android Settings.
 */
class MotoPartsActivity : BasePartsActivity() {
    override val fragmentTag: String = "MotoPartsActivity"
    override fun createFragment(): Fragment = MotoPartsFragment()
}
