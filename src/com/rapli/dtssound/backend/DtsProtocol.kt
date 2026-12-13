/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.backend

import android.media.AudioDeviceInfo
import java.util.UUID

/**
 * Verified route identifiers matching libdtsaudio.so `_dtsDevice` and DtsAudio.apk `k1/n0`.
 */
enum class DtsRoute(val nativeId: Int, val defaultDeviceMask: Int) {
    SPEAKER(nativeId = 0, defaultDeviceMask = 0x00000002),
    LINE_OUT(nativeId = 1, defaultDeviceMask = 0x00000008),
    BLUETOOTH(nativeId = 2, defaultDeviceMask = 0x00000080),
    USB(nativeId = 3, defaultDeviceMask = 0x04000000),
}

/**
 * Verified content mode IDs from libdtsaudio.so `.rodata` (0x662c + 0x154a8) and `0xdd` switch.
 * Mode 2 (`off`) is rejected by `0xdd` and only applied internally on `SET_ENABLED(0)`.
 */
enum class DtsContentMode(val nativeId: Int) {
    MUSIC(3),
    MOVIE(4),
    GAME(5);

    companion object {
        fun fromNativeId(id: Int): DtsContentMode =
            entries.firstOrNull { it.nativeId == id } ?: MUSIC
    }
}

/**
 * Verified stereo mode IDs from DtsAudio.apk `l1/m` and `k1/l`.
 */
enum class DtsStereoMode(val nativeId: Int) {
    FRONT(1),
    WIDE(2),
    TRADITIONAL(3);

    companion object {
        fun fromNativeId(id: Int): DtsStereoMode =
            entries.firstOrNull { it.nativeId == id } ?: TRADITIONAL
    }
}

enum class DtsEqPreset(val bandsDb: List<Int>) {
    FLAT(listOf(0, 0, 0, 0, 0)),
    VOCAL(listOf(-2, 1, 4, 3, 1)),
    BASS(listOf(6, 3, 0, 1, 2)),
    CLEAR(listOf(1, 0, 2, 4, 5)),
    CUSTOM(listOf(0, 0, 0, 0, 0));

    companion object {
        fun matchPreset(bands: List<Int>): DtsEqPreset =
            listOf(FLAT, VOCAL, BASS, CLEAR).firstOrNull { it.bandsDb == bands } ?: CUSTOM
    }
}

data class DtsEngineDescriptor(
    val familyName: String,
    val typeUuid: UUID,
    val implUuid: UUID,
    val name: String,
    val implementor: String,
)

data class DtsCapabilities(
    val familyName: String,
    val descriptor: DtsEngineDescriptor,
    val versionsSummary: String = "",
    val productType: Int = 2,
    val licenseValid: Boolean = true,
    val speakerEnabled: Boolean = true,
    val lineOutEnabled: Boolean = true,
    val bluetoothEnabled: Boolean = false,
    val usbEnabled: Boolean = false,
    val geq5Supported: Boolean = true,
    val bassBoostSupported: Boolean = true,
    val trebleBoostSupported: Boolean = true,
    val dialogBoostSupported: Boolean = true,
    val rawCustomerCfg: String = "",
) {
    fun isRouteSupported(route: DtsRoute): Boolean = when (route) {
        DtsRoute.SPEAKER -> speakerEnabled
        DtsRoute.LINE_OUT -> lineOutEnabled
        DtsRoute.BLUETOOTH -> bluetoothEnabled
        DtsRoute.USB -> usbEnabled
    }
}

data class DtsConfig(
    val contentMode: DtsContentMode = DtsContentMode.MUSIC,
    val stereoMode: DtsStereoMode = DtsStereoMode.TRADITIONAL,
    val bassBoost: Boolean = false,
    val trebleBoost: Boolean = false,
    val dialogBoost: Boolean = false,
    val geqEnabled: Boolean = false,
    val geqBandsDb: List<Int> = List(5) { 0 },
)

data class DtsRuntimeReadback(
    val hpxEnabled: Boolean,
    val bypassEnabled: Boolean,
    val contentModeId: Int,
    val stereoModeId: Int,
    val geqEnabled: Boolean,
)

data class ResolvedAudioRoute(
    val route: DtsRoute,
    val deviceMask: Int,
    val deviceName: String,
)

object DtsAudioDeviceMapper {
    private val PRIORITY = listOf(
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_AUX_LINE,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
    )

    fun resolve(devices: Array<AudioDeviceInfo>): ResolvedAudioRoute {
        for (type in PRIORITY) {
            val match = devices.firstOrNull { it.type == type } ?: continue
            return when (type) {
                AudioDeviceInfo.TYPE_USB_HEADSET ->
                    ResolvedAudioRoute(DtsRoute.USB, 0x04000000, match.productName?.toString().orEmpty())
                AudioDeviceInfo.TYPE_USB_DEVICE ->
                    ResolvedAudioRoute(DtsRoute.USB, 0x00004000, match.productName?.toString().orEmpty())
                AudioDeviceInfo.TYPE_USB_ACCESSORY ->
                    ResolvedAudioRoute(DtsRoute.USB, 0x00002000, match.productName?.toString().orEmpty())
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES ->
                    ResolvedAudioRoute(DtsRoute.LINE_OUT, 0x00000008, match.productName?.toString().orEmpty())
                AudioDeviceInfo.TYPE_WIRED_HEADSET ->
                    ResolvedAudioRoute(DtsRoute.LINE_OUT, 0x00000004, match.productName?.toString().orEmpty())
                AudioDeviceInfo.TYPE_LINE_ANALOG ->
                    ResolvedAudioRoute(DtsRoute.LINE_OUT, 0x00020000, match.productName?.toString().orEmpty())
                AudioDeviceInfo.TYPE_AUX_LINE ->
                    ResolvedAudioRoute(DtsRoute.LINE_OUT, 0x00200000, match.productName?.toString().orEmpty())
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER ->
                    ResolvedAudioRoute(DtsRoute.BLUETOOTH, 0x00000080, match.productName?.toString().orEmpty())
                else ->
                    ResolvedAudioRoute(DtsRoute.SPEAKER, 0x00000002, match.productName?.toString().orEmpty())
            }
        }
        return ResolvedAudioRoute(DtsRoute.SPEAKER, DtsRoute.SPEAKER.defaultDeviceMask, "")
    }
}

object DtsEagleV2Params {
    val DEFAULT_TYPE_UUID: UUID = UUID.fromString("1d4033c0-8557-11df-9f2d-0002a5d5c51b")
    val IMPL_UUID: UUID = UUID.fromString("146edfc0-7ed2-11e4-80eb-0002a5d5c51b")

    const val SESSION_CONTROL_ONLY = -22
    const val SESSION_OUTPUT_MIX = 0

    const val GET_ENABLED = 0
    const val SET_ENABLED = 1
    const val GET_VERSIONS = 4
    const val SET_GEQ_ENABLED = 5
    const val GET_GEQ_ENABLED = 6
    const val GET_DTS_LICENSE_IS_VALID = 12
    const val GET_CUSTOMER_CFG = 15

    const val GET_STEREO_MODE_V2 = 200
    const val SET_STEREO_MODE_V2 = 201
    const val SET_BASSBOOST_ENABLE_V2 = 210
    const val GET_BASSBOOST_ENABLE_V2 = 211
    const val SET_TREBLEBOOST_ENABLE_V2 = 212
    const val GET_TREBLEBOOST_ENABLE_V2 = 213
    const val SET_DIALOGBOOST_ENABLE_V2 = 214
    const val GET_DIALOGBOOST_ENABLE_V2 = 215
    const val SET_GEQ_5BAND_GAIN_ALL_V2 = 218
    const val GET_GEQ_5BAND_GAIN_ALL_V2 = 219
    const val SET_CONTENT_MODE_V2 = 221
    const val GET_CONTENT_MODE_V2 = 222

    const val SET_OUTPUT_DEVICE = 0x1005
    const val DTS_EAGLE_BYPASS = 0x1006
    const val GET_PRODUCT_TYPE = 0x1007

    const val STRING_LEN_QUERY_MAGIC = 0x0a0b0b0a
    const val Q12_MIN = 0x2d5
    const val Q12_MAX = 0x5a14
    const val Q12_UNITY = 4096
}
