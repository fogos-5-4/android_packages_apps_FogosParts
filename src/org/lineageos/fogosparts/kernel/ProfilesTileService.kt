/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.kernel

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings tile to cycle SM6375 Profiles:
 * Disabled -> Battery -> Balanced -> Performance
 */
class ProfilesTileService : TileService() {

    private fun updateTile(mode: Int) {
        qsTile?.let { tile ->
            tile.state = if (mode == ProfileControlUtils.MODE_DISABLED) {
                Tile.STATE_INACTIVE
            } else {
                Tile.STATE_ACTIVE
            }
            tile.subtitle = getString(ProfileControlUtils.getTitleRes(mode))
            tile.updateTile()
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTile(ProfileControlUtils.getMode(this))
    }

    override fun onClick() {
        super.onClick()
        val next = ProfileControlUtils.cycleMode(this)
        updateTile(next)
    }
}
