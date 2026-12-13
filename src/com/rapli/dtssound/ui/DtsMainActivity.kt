/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.ui

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rapli.dtssound.ui.theme.DtsTheme
import com.rapli.dtssound.ui.theme.ThemeController

class DtsMainActivity : ComponentActivity() {
    private val viewModel: DtsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        window.decorView.isForceDarkAllowed = false
        super.onCreate(savedInstanceState)

        val launchedFromSettings =
            intent?.action == "com.android.settings.action.IA_SETTINGS" ||
                intent?.action == "android.service.quicksettings.action.QS_TILE_PREFERENCES"

        setContent {
            val context = LocalContext.current
            val prefs = remember {
                context.getSharedPreferences(ThemeController.PREFS_NAME, Context.MODE_PRIVATE)
            }
            var appSettings by remember {
                mutableStateOf(ThemeController.getAppSettings(context))
            }

            DisposableEffect(prefs) {
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                    appSettings = ThemeController.getAppSettings(context)
                }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                onDispose {
                    prefs.unregisterOnSharedPreferenceChangeListener(listener)
                }
            }

            val density = LocalDensity.current
            val customDensity = remember(density, appSettings.dpiScale) {
                Density(
                    density = density.density * appSettings.dpiScale,
                    fontScale = density.fontScale,
                )
            }

            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val presets by viewModel.presets.collectAsStateWithLifecycle()
            val startupPresetName by viewModel.startupPresetName.collectAsStateWithLifecycle()
            val uiError by viewModel.uiError.collectAsStateWithLifecycle()

            DtsTheme(appSettings = appSettings) {
                CompositionLocalProvider(LocalDensity provides customDensity) {
                    DtsSoundScreen(
                        state = uiState,
                        presets = presets,
                        startupPresetName = startupPresetName,
                        uiError = uiError,
                        appSettings = appSettings,
                        showBackButton = launchedFromSettings,
                        onNavigateBack = { finish() },
                        onUpdateAppSettings = { updated -> appSettings = updated },
                        onToggleEnabled = viewModel::onToggleEnabled,
                        onSelectContentMode = viewModel::onSelectContentMode,
                        onSelectStereoMode = viewModel::onSelectStereoMode,
                        onToggleBassBoost = viewModel::onToggleBassBoost,
                        onToggleTrebleBoost = viewModel::onToggleTrebleBoost,
                        onToggleDialogBoost = viewModel::onToggleDialogBoost,
                        onToggleGeq = viewModel::onToggleGeq,
                        onChangeGeqBand = viewModel::onChangeGeqBand,
                        onSelectEqPreset = viewModel::onSelectEqPreset,
                        onResetEq = viewModel::onResetEq,
                        onSavePreset = viewModel::saveCurrentAsPreset,
                        onApplyUserPreset = viewModel::applyUserPreset,
                        onDeleteUserPresets = viewModel::deleteUserPresets,
                        onImportPresetUri = viewModel::importPresetFromUri,
                        onPrepareExport = viewModel::prepareExport,
                        onExportPreparedPreset = viewModel::exportPreparedPreset,
                        onUpdateStartupPreset = viewModel::setStartupPresetName,
                        onRefreshEngine = viewModel::onRefresh,
                        onClearError = viewModel::onClearError,
                        onReportError = viewModel::showError,
                    )
                }
            }
        }
    }
}
