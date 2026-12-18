/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts

import android.os.Bundle
import androidx.fragment.app.Fragment
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R

/**
 * Base activity hosting a single settings fragment inside a collapsing toolbar layout.
 */
abstract class BasePartsActivity : CollapsingToolbarBaseActivity() {

    protected abstract val fragmentTag: String

    protected abstract fun createFragment(): Fragment

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (supportFragmentManager.findFragmentByTag(fragmentTag) == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.content_frame, createFragment(), fragmentTag)
                .commit()
        }
    }
}
