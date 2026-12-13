/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.rapli.dtssound.backend.DtsContentMode
import com.rapli.dtssound.backend.DtsEqPreset
import com.rapli.dtssound.backend.DtsStereoMode
import com.rapli.dtssound.controller.DtsController
import com.rapli.dtssound.controller.DtsEffectService
import com.rapli.dtssound.controller.DtsPresetManager
import com.rapli.dtssound.controller.DtsUiState
import com.rapli.dtssound.controller.DtsUserPreset

class DtsViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = DtsController.getInstance(application)
    private val presetManager = DtsPresetManager(application)

    val uiState: StateFlow<DtsUiState> = controller.uiState

    private val _presets = MutableStateFlow(presetManager.loadPresets())
    val presets: StateFlow<List<DtsUserPreset>> = _presets.asStateFlow()

    private val _startupPresetName = MutableStateFlow(presetManager.startupPresetName)
    val startupPresetName: StateFlow<String> = _startupPresetName.asStateFlow()

    private val _uiError = MutableStateFlow<String?>(null)
    val uiError: StateFlow<String?> = _uiError.asStateFlow()

    private var pendingExportPreset: DtsUserPreset? = null

    init {
        DtsEffectService.start(application)
        controller.initialize()
        val startupName = _startupPresetName.value
        if (startupName.isNotEmpty()) {
            _presets.value.firstOrNull { it.name == startupName }?.let { preset ->
                controller.applyConfigPreset(preset.toConfig(), preset.name)
            }
        }
    }

    fun onToggleEnabled(enabled: Boolean) = controller.setEnabled(enabled)
    fun onSelectContentMode(mode: DtsContentMode) = controller.setContentMode(mode)
    fun onSelectStereoMode(mode: DtsStereoMode) = controller.setStereoMode(mode)
    fun onToggleBassBoost(enabled: Boolean) = controller.setBassBoost(enabled)
    fun onToggleTrebleBoost(enabled: Boolean) = controller.setTrebleBoost(enabled)
    fun onToggleDialogBoost(enabled: Boolean) = controller.setDialogBoost(enabled)
    fun onToggleGeq(enabled: Boolean) = controller.setGeqEnabled(enabled)
    fun onChangeGeqBand(index: Int, db: Int) = controller.setGeqBand(index, db)
    fun onSelectEqPreset(preset: DtsEqPreset) = controller.applyEqPreset(preset)
    fun onResetEq() = controller.resetEq()
    fun onRefresh() = controller.refreshEngine()

    fun onClearError() {
        _uiError.value = null
        controller.clearError()
    }

    fun showError(message: String) {
        _uiError.value = message
    }

    fun saveCurrentAsPreset(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val preset = DtsUserPreset.fromConfig(trimmed, uiState.value.config)
        _presets.value = presetManager.upsertPreset(preset)
        controller.applyConfigPreset(preset.toConfig(), preset.name)
    }

    fun applyUserPreset(preset: DtsUserPreset) {
        controller.applyConfigPreset(preset.toConfig(), preset.name)
    }

    fun deleteUserPresets(toDelete: List<DtsUserPreset>) {
        _presets.value = presetManager.deletePresets(toDelete)
        _startupPresetName.value = presetManager.startupPresetName
    }

    fun setStartupPresetName(name: String) {
        presetManager.startupPresetName = name
        _startupPresetName.value = name
    }

    fun importPresetFromUri(context: Context, uri: Uri) {
        runCatching {
            _presets.value = presetManager.importFromUri(context, uri)
        }.onFailure { err ->
            showError(err.message ?: "Cannot import DTS preset.")
        }
    }

    fun prepareExport(preset: DtsUserPreset?): Boolean {
        pendingExportPreset = preset ?: DtsUserPreset.fromConfig("DTS_Custom", uiState.value.config)
        return true
    }

    fun exportPreparedPreset(context: Context, uri: Uri?) {
        val target = pendingExportPreset
        pendingExportPreset = null
        if (uri == null || target == null) return
        runCatching {
            presetManager.exportToUri(context, uri, target)
        }.onFailure { err ->
            showError(err.message ?: "Cannot export DTS preset.")
        }
    }
}
