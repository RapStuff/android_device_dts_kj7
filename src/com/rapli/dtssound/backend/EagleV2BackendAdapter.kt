/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.backend

import android.media.audiofx.AudioEffect
import android.util.Log

/**
 * Adapter for DTS Eagle V2 (`libdtsaudio.so`, UUID `146edfc0-7ed2-11e4-80eb-0002a5d5c51b`).
 *
 * Uses `sessionId = -22` strictly for one-shot capability probing and `sessionId = 0`
 * for real audio-thread processing. On OFF, sets HPX=0, bypass=1, disables and releases
 * the session-0 instance so Eagle + DTSLimiterF32 do not remain in the playback path.
 */
class EagleV2BackendAdapter : DtsBackendAdapter {

    override val familyName: String = "DTS Eagle V2"

    private var processingHandle: DtsAudioEffect? = null
    private var lastDeviceMask: Int = DtsRoute.SPEAKER.defaultDeviceMask
    private var lastAppliedRoute: DtsRoute? = null
    private var lastAppliedConfig: DtsConfig? = null

    override fun discover(): DtsEngineDescriptor? {
        val effects = runCatching { AudioEffect.queryEffects() }.getOrNull() ?: return null
        val match = effects.firstOrNull { it.uuid == DtsEagleV2Params.IMPL_UUID } ?: return null
        return DtsEngineDescriptor(
            familyName = familyName,
            typeUuid = match.type ?: DtsEagleV2Params.DEFAULT_TYPE_UUID,
            implUuid = match.uuid,
            name = match.name ?: "DTS Audio",
            implementor = match.implementor ?: "Xperi Corp",
        )
    }

    override fun probeCapabilities(descriptor: DtsEngineDescriptor): DtsCapabilities {
        var control: DtsAudioEffect? = null
        return try {
            control = runCatching {
                DtsAudioEffect(
                    typeUuid = descriptor.typeUuid,
                    implUuid = descriptor.implUuid,
                    priority = 0,
                    audioSession = DtsEagleV2Params.SESSION_CONTROL_ONLY,
                )
            }.getOrElse {
                // Standard AOSP AudioFlinger rejects negative sessionId (-22);
                // use a transient disabled session-0 instance and release immediately.
                DtsAudioEffect(
                    typeUuid = descriptor.typeUuid,
                    implUuid = descriptor.implUuid,
                    priority = 0,
                    audioSession = DtsEagleV2Params.SESSION_OUTPUT_MIX,
                )
            }
            val versions = runCatching { control.getStringParam(DtsEagleV2Params.GET_VERSIONS) }.getOrDefault("")
            val licenseCode = runCatching { control.getIntParam(DtsEagleV2Params.GET_DTS_LICENSE_IS_VALID) }.getOrDefault(0)
            val productType = runCatching { control.getIntParam(DtsEagleV2Params.GET_PRODUCT_TYPE) }.getOrDefault(2)
            val cfg = runCatching { control.getStringParam(DtsEagleV2Params.GET_CUSTOMER_CFG) }.getOrDefault("")
            val map = parseCustomerCfg(cfg)

            DtsCapabilities(
                familyName = familyName,
                descriptor = descriptor,
                versionsSummary = versions,
                productType = productType,
                licenseValid = licenseCode == 0,
                speakerEnabled = !(map["disable_route_int_speaker"] ?: false),
                lineOutEnabled = !(map["disable_route_line_out"] ?: false),
                bluetoothEnabled = !(map["disable_route_bluetooth"] ?: true),
                usbEnabled = !(map["disable_route_usb"] ?: true),
                geq5Supported = !(map["disable_geq_5"] ?: false),
                bassBoostSupported = !(map["disable_bass_level"] ?: false),
                trebleBoostSupported = !(map["disable_treble_level"] ?: false),
                dialogBoostSupported = !(map["disable_dialog_level"] ?: false),
                rawCustomerCfg = cfg,
            )
        } catch (e: Throwable) {
            Log.w(TAG, "probeCapabilities fallback to descriptor defaults: ${e.message}")
            DtsCapabilities(familyName = familyName, descriptor = descriptor, licenseValid = false)
        } finally {
            runCatching { control?.release() }
        }
    }

    override fun attachProcessing(
        descriptor: DtsEngineDescriptor,
        capabilities: DtsCapabilities,
        deviceMask: Int,
        route: DtsRoute,
        config: DtsConfig,
    ): DtsRuntimeReadback {
        detachCleanOff()

        val effect = DtsAudioEffect(
            typeUuid = descriptor.typeUuid,
            implUuid = descriptor.implUuid,
            priority = 0,
            audioSession = DtsEagleV2Params.SESSION_OUTPUT_MIX,
        )
        try {
            lastDeviceMask = deviceMask
            lastAppliedRoute = null
            lastAppliedConfig = null
            effect.setIntParam(DtsEagleV2Params.SET_OUTPUT_DEVICE, deviceMask)
            applyConfigInternal(effect, capabilities, route, config, forceAll = true)
            effect.setIntParam(DtsEagleV2Params.DTS_EAGLE_BYPASS, 0)
            effect.setIntParam(DtsEagleV2Params.SET_ENABLED, 1)
            effect.setFrameworkEnabled(true)

            processingHandle = effect
            return readbackInternal(effect, route)
        } catch (t: Throwable) {
            runCatching { effect.setFrameworkEnabled(false) }
            runCatching { effect.release() }
            processingHandle = null
            throw t
        }
    }

    override fun updateOutputDevice(deviceMask: Int) {
        val effect = processingHandle ?: return
        if (lastDeviceMask != deviceMask) {
            lastDeviceMask = deviceMask
            effect.setIntParam(DtsEagleV2Params.SET_OUTPUT_DEVICE, deviceMask)
        }
    }

    override fun applyConfig(capabilities: DtsCapabilities, route: DtsRoute, config: DtsConfig) {
        val effect = processingHandle ?: return
        applyConfigInternal(effect, capabilities, route, config, forceAll = false)
    }

    override fun readbackState(route: DtsRoute): DtsRuntimeReadback? {
        val effect = processingHandle ?: return null
        return readbackInternal(effect, route)
    }

    override fun isHandleAlive(): Boolean {
        val effect = processingHandle ?: return false
        return runCatching {
            effect.getIntParam(DtsEagleV2Params.GET_ENABLED)
            true
        }.getOrDefault(false)
    }

    override fun detachCleanOff() {
        val effect = processingHandle ?: return
        processingHandle = null
        lastAppliedRoute = null
        lastAppliedConfig = null
        runCatching { effect.setIntParam(DtsEagleV2Params.SET_ENABLED, 0) }
        runCatching { effect.setIntParam(DtsEagleV2Params.DTS_EAGLE_BYPASS, 1) }
        runCatching { effect.setFrameworkEnabled(false) }
        runCatching { effect.release() }
    }

    private fun applyConfigInternal(
        effect: DtsAudioEffect,
        capabilities: DtsCapabilities,
        route: DtsRoute,
        config: DtsConfig,
        forceAll: Boolean,
    ) {
        val prev = if (forceAll || lastAppliedRoute != route) null else lastAppliedConfig
        val modeId = config.contentMode.nativeId
        val modeChanged = prev == null || prev.contentMode != config.contentMode

        if (modeChanged) {
            effect.setIntParam(DtsEagleV2Params.SET_CONTENT_MODE_V2, modeId)
        }
        if (modeChanged || prev?.stereoMode != config.stereoMode) {
            effect.setIntArrayParam(
                DtsEagleV2Params.SET_STEREO_MODE_V2,
                intArrayOf(route.nativeId, modeId, config.stereoMode.nativeId),
            )
        }

        if (capabilities.productType == 2) {
            if (capabilities.bassBoostSupported && (modeChanged || prev?.bassBoost != config.bassBoost)) {
                effect.setIntArrayParam(
                    DtsEagleV2Params.SET_BASSBOOST_ENABLE_V2,
                    intArrayOf(route.nativeId, modeId, if (config.bassBoost) 1 else 0),
                )
            }
            if (capabilities.trebleBoostSupported && (modeChanged || prev?.trebleBoost != config.trebleBoost)) {
                effect.setIntArrayParam(
                    DtsEagleV2Params.SET_TREBLEBOOST_ENABLE_V2,
                    intArrayOf(route.nativeId, modeId, if (config.trebleBoost) 1 else 0),
                )
            }
            if (capabilities.dialogBoostSupported && (modeChanged || prev?.dialogBoost != config.dialogBoost)) {
                effect.setIntArrayParam(
                    DtsEagleV2Params.SET_DIALOGBOOST_ENABLE_V2,
                    intArrayOf(route.nativeId, modeId, if (config.dialogBoost) 1 else 0),
                )
            }
        }

        if (capabilities.geq5Supported) {
            if (prev == null || prev.geqEnabled != config.geqEnabled) {
                effect.setIntParam(DtsEagleV2Params.SET_GEQ_ENABLED, if (config.geqEnabled) 1 else 0)
            }
            if (config.geqEnabled && config.geqBandsDb.size == 5 &&
                (prev == null || !prev.geqEnabled || prev.geqBandsDb != config.geqBandsDb)
            ) {
                val q12Gains = config.geqBandsDb.map { DtsAudioEffect.dbToQ12(it) }.toIntArray()
                effect.setIntArrayParam(DtsEagleV2Params.SET_GEQ_5BAND_GAIN_ALL_V2, q12Gains)
            }
        }

        lastAppliedRoute = route
        lastAppliedConfig = config
    }

    private fun readbackInternal(effect: DtsAudioEffect, route: DtsRoute): DtsRuntimeReadback {
        val hpx = runCatching { effect.getIntParam(DtsEagleV2Params.GET_ENABLED) == 1 }.getOrDefault(false)
        val bypass = runCatching { effect.getIntParam(DtsEagleV2Params.DTS_EAGLE_BYPASS) == 1 }.getOrDefault(false)
        val mode = runCatching { effect.getIntParam(DtsEagleV2Params.GET_CONTENT_MODE_V2) }.getOrDefault(DtsContentMode.MUSIC.nativeId)
        val stereo = runCatching {
            effect.getIntParam(DtsEagleV2Params.GET_STEREO_MODE_V2, route.nativeId, mode)
        }.getOrDefault(DtsStereoMode.TRADITIONAL.nativeId)
        val geq = runCatching { effect.getIntParam(DtsEagleV2Params.GET_GEQ_ENABLED) == 1 }.getOrDefault(false)
        return DtsRuntimeReadback(
            hpxEnabled = hpx,
            bypassEnabled = bypass,
            contentModeId = mode,
            stereoModeId = stereo,
            geqEnabled = geq,
        )
    }

    private fun parseCustomerCfg(cfg: String): Map<String, Boolean> {
        if (cfg.isBlank()) return emptyMap()
        val result = mutableMapOf<String, Boolean>()
        cfg.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val idx = line.indexOf('=')
            if (idx <= 0) return@forEach
            val key = line.substring(0, idx).trim()
            val value = line.substring(idx + 1).trim()
            if (value.equals("true", ignoreCase = true)) {
                result[key] = true
            } else if (value.equals("false", ignoreCase = true)) {
                result[key] = false
            }
        }
        return result
    }

    companion object {
        private const val TAG = "EagleV2BackendAdapter"
    }
}
