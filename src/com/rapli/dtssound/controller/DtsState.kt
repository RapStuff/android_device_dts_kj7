/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.controller

import com.rapli.dtssound.backend.DtsCapabilities
import com.rapli.dtssound.backend.DtsConfig
import com.rapli.dtssound.backend.DtsEqPreset
import com.rapli.dtssound.backend.DtsRoute
import com.rapli.dtssound.backend.DtsRuntimeReadback

enum class DtsEffectiveState {
    OFF,
    STARTING,
    ON,
    STOPPING,
    BYPASSED_ROUTE,
    UNSUPPORTED,
    ERROR,
}

data class DtsUiState(
    val userEnabled: Boolean = false,
    val effectiveState: DtsEffectiveState = DtsEffectiveState.OFF,
    val activeRoute: DtsRoute = DtsRoute.SPEAKER,
    val activeDeviceMask: Int = DtsRoute.SPEAKER.defaultDeviceMask,
    val activeDeviceName: String = "",
    val config: DtsConfig = DtsConfig(),
    val eqPreset: DtsEqPreset = DtsEqPreset.FLAT,
    val activePresetName: String = "",
    val capabilities: DtsCapabilities? = null,
    val readback: DtsRuntimeReadback? = null,
    val lastError: String? = null,
) {
    val isInteractiveOn: Boolean
        get() = userEnabled && effectiveState != DtsEffectiveState.UNSUPPORTED
}
