/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.controller

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.rapli.dtssound.R
import com.rapli.dtssound.backend.DtsContentMode

class DtsTileService : TileService() {

    private val controller by lazy { DtsController.getInstance(applicationContext) }

    override fun onStartListening() {
        super.onStartListening()
        controller.initialize()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val state = controller.uiState.value
        if (state.effectiveState == DtsEffectiveState.UNSUPPORTED) return
        controller.setEnabled(!state.userEnabled)
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val ui = controller.uiState.value
        when (ui.effectiveState) {
            DtsEffectiveState.UNSUPPORTED -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = getString(R.string.dts_status_unavailable)
            }
            DtsEffectiveState.BYPASSED_ROUTE -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.dts_status_bypassed)
            }
            DtsEffectiveState.ON,
            DtsEffectiveState.STARTING -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = when (ui.config.contentMode) {
                    DtsContentMode.MUSIC -> getString(R.string.dts_mode_music)
                    DtsContentMode.MOVIE -> getString(R.string.dts_mode_movie)
                    DtsContentMode.GAME -> getString(R.string.dts_mode_game)
                }
            }
            DtsEffectiveState.ERROR -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.dts_status_error)
            }
            DtsEffectiveState.OFF,
            DtsEffectiveState.STOPPING -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.dts_status_off)
            }
        }
        tile.updateTile()
    }
}
