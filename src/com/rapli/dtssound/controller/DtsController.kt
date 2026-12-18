/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.controller

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.service.quicksettings.TileService
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.rapli.dtssound.backend.DtsAdapterRegistry
import com.rapli.dtssound.backend.DtsAudioDeviceMapper
import com.rapli.dtssound.backend.DtsBackendAdapter
import com.rapli.dtssound.backend.DtsCapabilities
import com.rapli.dtssound.backend.DtsConfig
import com.rapli.dtssound.backend.DtsContentMode
import com.rapli.dtssound.backend.DtsEffectException
import com.rapli.dtssound.backend.DtsEngineDescriptor
import com.rapli.dtssound.backend.DtsEqPreset
import com.rapli.dtssound.backend.DtsStereoMode
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single serialized owner of the DTS audio effect lifecycle.
 *
 * Guarantees that when user preference is OFF, no session-0 AudioEffect instance
 * is kept attached to AudioFlinger.
 */
class DtsController private constructor(private val appContext: Context) {

    private val audioManager = appContext.getSystemService(AudioManager::class.java)!!
    private val prefs = DtsPreferences(appContext)
    private val serialDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "DtsControllerThread")
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + serialDispatcher)

    private var adapter: DtsBackendAdapter? = null
    private var descriptor: DtsEngineDescriptor? = null
    private var capabilities: DtsCapabilities? = null
    private var initialized = false
    private val configSyncScheduled = AtomicBoolean(false)

    @Volatile
    private var lastSyncedForeground: Boolean? = null

    private val _uiState = MutableStateFlow(
        DtsUiState(
            userEnabled = prefs.enabled,
            effectiveState = if (prefs.enabled) DtsEffectiveState.STARTING else DtsEffectiveState.OFF,
            config = prefs.loadConfig(),
            eqPreset = DtsEqPreset.matchPreset(prefs.loadConfig().geqBandsDb),
        ),
    )
    val uiState: StateFlow<DtsUiState> = _uiState.asStateFlow()

    fun initialize() {
        scope.launch {
            if (!initialized) {
                discoverInternal()
                applyStartupPresetIfConfigured()
                initialized = true
            }
            reconcileWithIntent(forceReattach = false)
        }
    }

    private fun applyStartupPresetIfConfigured() {
        val presetManager = DtsPresetManager(appContext)
        val startupName = presetManager.startupPresetName
        if (startupName.isEmpty()) return
        val preset = presetManager.loadPresets().firstOrNull { it.name == startupName } ?: return
        val config = preset.toConfig()
        prefs.saveConfig(config)
        updateState {
            copy(
                config = config,
                eqPreset = DtsEqPreset.matchPreset(config.geqBandsDb),
                activePresetName = preset.name,
                lastError = null,
            )
        }
    }

    fun setEnabled(enabled: Boolean) {
        prefs.enabled = enabled
        updateState {
            copy(
                userEnabled = enabled,
                effectiveState = if (enabled) DtsEffectiveState.STARTING else DtsEffectiveState.STOPPING,
                lastError = null,
            )
        }
        syncForegroundIfChanged(enabled)
        scope.launch {
            ensureDiscovered()
            reconcileWithIntent(forceReattach = enabled)
        }
    }

    fun setContentMode(mode: DtsContentMode) = updateConfig { it.copy(contentMode = mode) }

    fun setStereoMode(mode: DtsStereoMode) = updateConfig { it.copy(stereoMode = mode) }

    fun setBassBoost(enabled: Boolean) = updateConfig { it.copy(bassBoost = enabled) }

    fun setTrebleBoost(enabled: Boolean) = updateConfig { it.copy(trebleBoost = enabled) }

    fun setDialogBoost(enabled: Boolean) = updateConfig { it.copy(dialogBoost = enabled) }

    fun setGeqEnabled(enabled: Boolean) = updateConfig { it.copy(geqEnabled = enabled) }

    fun setGeqBand(index: Int, db: Int) {
        if (index !in 0..4) return
        val clamped = db.coerceIn(-12, 12)
        updateConfig { cfg ->
            val updated = cfg.geqBandsDb.toMutableList().apply { this[index] = clamped }
            cfg.copy(geqEnabled = true, geqBandsDb = updated)
        }
    }

    fun applyEqPreset(preset: DtsEqPreset) {
        if (preset == DtsEqPreset.CUSTOM) return
        updateConfig { cfg ->
            cfg.copy(geqEnabled = true, geqBandsDb = preset.bandsDb)
        }
    }

    fun resetEq() {
        updateConfig { cfg ->
            cfg.copy(geqBandsDb = DtsEqPreset.FLAT.bandsDb)
        }
    }

    fun applyConfigPreset(config: DtsConfig, presetName: String) {
        prefs.saveConfig(config)
        updateState {
            copy(
                config = config,
                eqPreset = DtsEqPreset.matchPreset(config.geqBandsDb),
                activePresetName = presetName,
                lastError = null,
            )
        }
        scheduleConfigSync()
    }

    fun refreshEngine() {
        scope.launch {
            discoverInternal()
            initialized = true
            reconcileWithIntent(forceReattach = false)
        }
    }

    fun clearError() {
        updateState { copy(lastError = null) }
    }

    fun onAudioRouteChanged() {
        scope.launch {
            ensureDiscovered()
            val resolved = resolveCurrentRoute()
            val current = _uiState.value
            val routeChanged = resolved.route != current.activeRoute ||
                resolved.deviceMask != current.activeDeviceMask

            updateState {
                copy(
                    activeRoute = resolved.route,
                    activeDeviceMask = resolved.deviceMask,
                    activeDeviceName = resolved.deviceName,
                )
            }
            if (routeChanged || !current.userEnabled) {
                reconcileWithIntent(forceReattach = false)
            }
        }
    }

    fun onPlaybackStarted() {
        scope.launch {
            val state = _uiState.value
            if (!state.userEnabled) return@launch
            ensureDiscovered()
            val caps = capabilities ?: return@launch
            val resolved = resolveCurrentRoute()
            if (!caps.isRouteSupported(resolved.route)) return@launch

            val activeAdapter = adapter ?: return@launch
            if (!activeAdapter.isHandleAlive()) {
                Log.w(TAG, "Session-0 DTS handle lost; re-attaching on playback")
                reconcileWithIntent(forceReattach = true)
            }
        }
    }

    private fun updateConfig(transform: (DtsConfig) -> DtsConfig) {
        var updatedConfig: DtsConfig? = null
        _uiState.update { current ->
            val next = transform(current.config)
            updatedConfig = next
            current.copy(
                config = next,
                eqPreset = DtsEqPreset.matchPreset(next.geqBandsDb),
                activePresetName = "",
                lastError = null,
            )
        }
        updatedConfig?.let { prefs.saveConfig(it) }
        scheduleConfigSync()
    }

    private fun scheduleConfigSync() {
        if (!configSyncScheduled.compareAndSet(false, true)) return
        scope.launch {
            while (true) {
                configSyncScheduled.set(false)
                ensureDiscovered()
                val caps = capabilities
                val activeAdapter = adapter
                val state = _uiState.value
                val latestConfig = state.config
                if (state.userEnabled && caps != null && activeAdapter != null &&
                    caps.isRouteSupported(state.activeRoute)
                ) {
                    try {
                        if (!activeAdapter.isHandleAlive()) {
                            reconcileWithIntent(forceReattach = true)
                        } else {
                            activeAdapter.applyConfig(caps, state.activeRoute, latestConfig)
                            val prevRb = state.readback
                            val needsReadback = prevRb == null ||
                                prevRb.contentModeId != latestConfig.contentMode.nativeId ||
                                prevRb.stereoModeId != latestConfig.stereoMode.nativeId ||
                                prevRb.geqEnabled != latestConfig.geqEnabled
                            val rb = if (needsReadback) {
                                activeAdapter.readbackState(state.activeRoute)
                            } else {
                                prevRb
                            }
                            updateState { copy(readback = rb, effectiveState = DtsEffectiveState.ON) }
                        }
                    } catch (e: DtsEffectException) {
                        if (e.isDeadObject) {
                            reconcileWithIntent(forceReattach = true)
                        } else {
                            Log.e(TAG, "applyConfig failed", e)
                            updateState { copy(effectiveState = DtsEffectiveState.ERROR, lastError = e.message) }
                        }
                    } catch (t: Throwable) {
                        Log.e(TAG, "applyConfig failed", t)
                        updateState { copy(effectiveState = DtsEffectiveState.ERROR, lastError = t.message) }
                    }
                }
                if (!configSyncScheduled.get()) break
            }
        }
    }

    private fun ensureDiscovered() {
        if (!initialized) {
            discoverInternal()
            initialized = true
        }
    }

    private fun discoverInternal() {
        val selected = DtsAdapterRegistry.selectAdapter()
        if (selected == null) {
            adapter = null
            descriptor = null
            capabilities = null
            updateState {
                copy(
                    effectiveState = DtsEffectiveState.UNSUPPORTED,
                    capabilities = null,
                    readback = null,
                )
            }
            return
        }
        val (foundAdapter, foundDescriptor) = selected
        adapter = foundAdapter
        descriptor = foundDescriptor
        val caps = foundAdapter.probeCapabilities(foundDescriptor)
        capabilities = caps
        val resolved = resolveCurrentRoute()
        updateState {
            copy(
                capabilities = caps,
                activeRoute = resolved.route,
                activeDeviceMask = resolved.deviceMask,
                activeDeviceName = resolved.deviceName,
            )
        }
    }

    private fun reconcileWithIntent(forceReattach: Boolean) {
        val caps = capabilities
        val desc = descriptor
        val activeAdapter = adapter
        if (caps == null || desc == null || activeAdapter == null) {
            updateState {
                copy(
                    effectiveState = DtsEffectiveState.UNSUPPORTED,
                    readback = null,
                )
            }
            requestTileUpdate()
            return
        }

        val resolved = resolveCurrentRoute()
        val userWantsOn = prefs.enabled

        if (!userWantsOn) {
            activeAdapter.detachCleanOff()
            syncForegroundIfChanged(false)
            updateState {
                copy(
                    userEnabled = false,
                    effectiveState = DtsEffectiveState.OFF,
                    activeRoute = resolved.route,
                    activeDeviceMask = resolved.deviceMask,
                    activeDeviceName = resolved.deviceName,
                    readback = null,
                    lastError = null,
                )
            }
            requestTileUpdate()
            return
        }

        if (!caps.licenseValid) {
            activeAdapter.detachCleanOff()
            updateState {
                copy(
                    userEnabled = true,
                    effectiveState = DtsEffectiveState.ERROR,
                    activeRoute = resolved.route,
                    activeDeviceMask = resolved.deviceMask,
                    activeDeviceName = resolved.deviceName,
                    readback = null,
                    lastError = "DTS license validation failed",
                )
            }
            requestTileUpdate()
            return
        }

        if (!caps.isRouteSupported(resolved.route)) {
            // Keep audio path untouched when current route is disabled by customer.cfg
            activeAdapter.detachCleanOff()
            updateState {
                copy(
                    userEnabled = true,
                    effectiveState = DtsEffectiveState.BYPASSED_ROUTE,
                    activeRoute = resolved.route,
                    activeDeviceMask = resolved.deviceMask,
                    activeDeviceName = resolved.deviceName,
                    readback = null,
                    lastError = null,
                )
            }
            requestTileUpdate()
            return
        }

        try {
            val config = _uiState.value.config
            val readback = if (!forceReattach && activeAdapter.isHandleAlive()) {
                activeAdapter.updateOutputDevice(resolved.deviceMask)
                activeAdapter.applyConfig(caps, resolved.route, config)
                activeAdapter.readbackState(resolved.route)
            } else {
                activeAdapter.attachProcessing(
                    descriptor = desc,
                    capabilities = caps,
                    deviceMask = resolved.deviceMask,
                    route = resolved.route,
                    config = config,
                )
            }
            updateState {
                copy(
                    userEnabled = true,
                    effectiveState = DtsEffectiveState.ON,
                    activeRoute = resolved.route,
                    activeDeviceMask = resolved.deviceMask,
                    activeDeviceName = resolved.deviceName,
                    readback = readback,
                    lastError = null,
                )
            }
            syncForegroundIfChanged(true)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to attach/reconcile DTS processing", t)
            activeAdapter.detachCleanOff()
            updateState {
                copy(
                    userEnabled = true,
                    effectiveState = DtsEffectiveState.ERROR,
                    activeRoute = resolved.route,
                    activeDeviceMask = resolved.deviceMask,
                    activeDeviceName = resolved.deviceName,
                    readback = null,
                    lastError = t.message ?: "DTS attach failed",
                )
            }
        }
        requestTileUpdate()
    }

    private fun syncForegroundIfChanged(enabled: Boolean) {
        if (lastSyncedForeground == enabled) return
        lastSyncedForeground = enabled
        DtsEffectService.syncForegroundState(appContext, enabled)
    }

    private fun resolveCurrentRoute() =
        DtsAudioDeviceMapper.resolve(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS))

    private inline fun updateState(block: DtsUiState.() -> DtsUiState) {
        _uiState.update(block)
    }

    private fun requestTileUpdate() {
        runCatching {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, DtsTileService::class.java),
            )
        }
    }

    companion object {
        private const val TAG = "DtsController"

        @Volatile
        private var instance: DtsController? = null

        fun getInstance(context: Context): DtsController =
            instance ?: synchronized(this) {
                instance ?: DtsController(context.applicationContext).also { instance = it }
            }
    }
}
