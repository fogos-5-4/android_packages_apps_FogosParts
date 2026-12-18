/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.android.settingslib.widget.theme.R as ThemeR
import org.lineageos.fogosparts.R

class ProfilesFragment : Fragment() {

    private data class ModeTab(
        val mode: Int,
        val container: View,
        val pill: FrameLayout,
        val icon: ImageView,
        val label: TextView,
    )

    private lateinit var tabs: List<ModeTab>
    private lateinit var infoTitle: TextView
    private lateinit var infoDesc: TextView
    private lateinit var infoIcon: ImageView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_profiles, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        infoTitle = view.findViewById(R.id.profile_info_title)
        infoDesc = view.findViewById(R.id.profile_info_desc)
        infoIcon = view.findViewById(R.id.profile_info_icon)

        tabs = listOf(
            ModeTab(
                mode = ProfileControlUtils.MODE_DISABLED,
                container = view.findViewById(R.id.profile_tab_disabled),
                pill = view.findViewById(R.id.profile_pill_disabled),
                icon = view.findViewById(R.id.profile_icon_disabled),
                label = view.findViewById(R.id.profile_label_disabled),
            ),
            ModeTab(
                mode = ProfileControlUtils.MODE_BATTERY,
                container = view.findViewById(R.id.profile_tab_battery),
                pill = view.findViewById(R.id.profile_pill_battery),
                icon = view.findViewById(R.id.profile_icon_battery),
                label = view.findViewById(R.id.profile_label_battery),
            ),
            ModeTab(
                mode = ProfileControlUtils.MODE_BALANCED,
                container = view.findViewById(R.id.profile_tab_balanced),
                pill = view.findViewById(R.id.profile_pill_balanced),
                icon = view.findViewById(R.id.profile_icon_balanced),
                label = view.findViewById(R.id.profile_label_balanced),
            ),
            ModeTab(
                mode = ProfileControlUtils.MODE_PERFORMANCE,
                container = view.findViewById(R.id.profile_tab_performance),
                pill = view.findViewById(R.id.profile_pill_performance),
                icon = view.findViewById(R.id.profile_icon_performance),
                label = view.findViewById(R.id.profile_label_performance),
            ),
        )

        tabs.forEach { tab ->
            tab.container.setOnClickListener {
                tab.pill.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                ProfileControlUtils.setMode(requireContext(), tab.mode)
                updateUi(tab.mode)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateUi(ProfileControlUtils.getMode(requireContext()))
    }

    private fun updateUi(activeMode: Int) {
        val ctx = requireContext()
        val onPrimary = ContextCompat.getColor(ctx, ThemeR.color.settingslib_materialColorOnPrimary)
        val onSurface = ContextCompat.getColor(ctx, ThemeR.color.settingslib_materialColorOnSurface)
        val onSurfaceVar = ContextCompat.getColor(ctx, ThemeR.color.settingslib_materialColorOnSurfaceVariant)

        tabs.forEach { tab ->
            val selected = tab.mode == activeMode
            tab.pill.setBackgroundResource(
                if (selected) R.drawable.bg_preset_pill_selected else R.drawable.bg_preset_track
            )
            tab.icon.imageTintList = ColorStateList.valueOf(if (selected) onPrimary else onSurfaceVar)
            tab.label.setTextColor(if (selected) onSurface else onSurfaceVar)
        }

        infoTitle.setText(ProfileControlUtils.getTitleRes(activeMode))
        infoDesc.setText(ProfileControlUtils.getDescRes(activeMode))
        infoIcon.setImageResource(
            when (activeMode) {
                ProfileControlUtils.MODE_BATTERY -> R.drawable.ic_battery_leaf
                ProfileControlUtils.MODE_BALANCED -> R.drawable.ic_speed
                ProfileControlUtils.MODE_PERFORMANCE -> R.drawable.ic_bolt
                else -> R.drawable.ic_info
            }
        )
    }
}
