/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.controller

import android.content.Context
import android.content.SharedPreferences
import com.rapli.dtssound.backend.DtsConfig
import com.rapli.dtssound.backend.DtsContentMode
import com.rapli.dtssound.backend.DtsStereoMode

class DtsPreferences(context: Context) {
    private val prefs: SharedPreferences = run {
        val storageContext = context.createDeviceProtectedStorageContext()
        storageContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    fun loadConfig(): DtsConfig {
        val contentMode = DtsContentMode.fromNativeId(
            prefs.getInt(KEY_CONTENT_MODE, DtsContentMode.MUSIC.nativeId),
        )
        val stereoMode = DtsStereoMode.fromNativeId(
            prefs.getInt(KEY_STEREO_MODE, DtsStereoMode.TRADITIONAL.nativeId),
        )
        val bassBoost = prefs.getBoolean(KEY_BASS_BOOST, false)
        val trebleBoost = prefs.getBoolean(KEY_TREBLE_BOOST, false)
        val dialogBoost = prefs.getBoolean(KEY_DIALOG_BOOST, false)
        val geqEnabled = prefs.getBoolean(KEY_GEQ_ENABLED, false)
        val bandsRaw = prefs.getString(KEY_GEQ_BANDS, null)
        val bands = parseBands(bandsRaw)
        return DtsConfig(
            contentMode = contentMode,
            stereoMode = stereoMode,
            bassBoost = bassBoost,
            trebleBoost = trebleBoost,
            dialogBoost = dialogBoost,
            geqEnabled = geqEnabled,
            geqBandsDb = bands,
        )
    }

    fun saveConfig(config: DtsConfig) {
        prefs.edit()
            .putInt(KEY_CONTENT_MODE, config.contentMode.nativeId)
            .putInt(KEY_STEREO_MODE, config.stereoMode.nativeId)
            .putBoolean(KEY_BASS_BOOST, config.bassBoost)
            .putBoolean(KEY_TREBLE_BOOST, config.trebleBoost)
            .putBoolean(KEY_DIALOG_BOOST, config.dialogBoost)
            .putBoolean(KEY_GEQ_ENABLED, config.geqEnabled)
            .putString(KEY_GEQ_BANDS, config.geqBandsDb.joinToString(","))
            .apply()
    }

    private fun parseBands(raw: String?): List<Int> {
        if (raw.isNullOrBlank()) return List(5) { 0 }
        val parsed = raw.split(",").mapNotNull { it.trim().toIntOrNull()?.coerceIn(-12, 12) }
        return if (parsed.size == 5) parsed else List(5) { 0 }
    }

    companion object {
        private const val PREFS_NAME = "dts_sound_prefs"
        private const val KEY_ENABLED = "dts_enabled"
        private const val KEY_CONTENT_MODE = "dts_content_mode"
        private const val KEY_STEREO_MODE = "dts_stereo_mode"
        private const val KEY_BASS_BOOST = "dts_bass_boost"
        private const val KEY_TREBLE_BOOST = "dts_treble_boost"
        private const val KEY_DIALOG_BOOST = "dts_dialog_boost"
        private const val KEY_GEQ_ENABLED = "dts_geq_enabled"
        private const val KEY_GEQ_BANDS = "dts_geq_bands"
    }
}
