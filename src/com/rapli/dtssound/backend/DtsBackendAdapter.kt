/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.backend

/**
 * Abstraction for Transsion DTS audio engine families so new engine protocols
 * can be added without modifying controller or UI layers.
 */
interface DtsBackendAdapter {
    val familyName: String

    fun discover(): DtsEngineDescriptor?

    fun probeCapabilities(descriptor: DtsEngineDescriptor): DtsCapabilities

    fun attachProcessing(
        descriptor: DtsEngineDescriptor,
        capabilities: DtsCapabilities,
        deviceMask: Int,
        route: DtsRoute,
        config: DtsConfig,
    ): DtsRuntimeReadback

    fun updateOutputDevice(deviceMask: Int)

    fun applyConfig(capabilities: DtsCapabilities, route: DtsRoute, config: DtsConfig)

    fun readbackState(route: DtsRoute): DtsRuntimeReadback?

    fun isHandleAlive(): Boolean

    fun detachCleanOff()
}

object DtsAdapterRegistry {
    private val factories: List<() -> DtsBackendAdapter> = listOf(
        { EagleV2BackendAdapter() },
    )

    fun selectAdapter(): Pair<DtsBackendAdapter, DtsEngineDescriptor>? {
        for (factory in factories) {
            val adapter = factory()
            val descriptor = adapter.discover()
            if (descriptor != null) {
                return adapter to descriptor
            }
        }
        return null
    }
}
