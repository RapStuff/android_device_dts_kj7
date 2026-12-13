/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.controller

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import com.rapli.dtssound.backend.DtsConfig
import com.rapli.dtssound.backend.DtsContentMode
import com.rapli.dtssound.backend.DtsStereoMode

data class DtsUserPreset(
    val name: String,
    val contentMode: DtsContentMode,
    val stereoMode: DtsStereoMode,
    val bassBoost: Boolean,
    val trebleBoost: Boolean,
    val dialogBoost: Boolean,
    val geqEnabled: Boolean,
    val geqBandsDb: List<Int>,
) {
    fun toConfig(): DtsConfig = DtsConfig(
        contentMode = contentMode,
        stereoMode = stereoMode,
        bassBoost = bassBoost,
        trebleBoost = trebleBoost,
        dialogBoost = dialogBoost,
        geqEnabled = geqEnabled,
        geqBandsDb = geqBandsDb.take(5).let { if (it.size == 5) it else List(5) { 0 } },
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("contentMode", contentMode.nativeId)
        put("stereoMode", stereoMode.nativeId)
        put("bassBoost", bassBoost)
        put("trebleBoost", trebleBoost)
        put("dialogBoost", dialogBoost)
        put("geqEnabled", geqEnabled)
        put("geqBandsDb", JSONArray(geqBandsDb))
    }

    companion object {
        fun fromConfig(name: String, config: DtsConfig): DtsUserPreset = DtsUserPreset(
            name = name.trim().take(80),
            contentMode = config.contentMode,
            stereoMode = config.stereoMode,
            bassBoost = config.bassBoost,
            trebleBoost = config.trebleBoost,
            dialogBoost = config.dialogBoost,
            geqEnabled = config.geqEnabled,
            geqBandsDb = config.geqBandsDb.toList(),
        )

        fun fromJson(obj: JSONObject): DtsUserPreset? {
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) return null
            val bandsArr = obj.optJSONArray("geqBandsDb")
            val bands = if (bandsArr != null && bandsArr.length() == 5) {
                List(5) { idx -> bandsArr.optInt(idx, 0).coerceIn(-12, 12) }
            } else {
                List(5) { 0 }
            }
            return DtsUserPreset(
                name = name.take(80),
                contentMode = DtsContentMode.fromNativeId(obj.optInt("contentMode", DtsContentMode.MUSIC.nativeId)),
                stereoMode = DtsStereoMode.fromNativeId(obj.optInt("stereoMode", DtsStereoMode.TRADITIONAL.nativeId)),
                bassBoost = obj.optBoolean("bassBoost", false),
                trebleBoost = obj.optBoolean("trebleBoost", false),
                dialogBoost = obj.optBoolean("dialogBoost", false),
                geqEnabled = obj.optBoolean("geqEnabled", false),
                geqBandsDb = bands,
            )
        }
    }
}

class DtsPresetManager(context: Context) {
    private val prefs: SharedPreferences =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadPresets(): List<DtsUserPreset> {
        val raw = prefs.getString(KEY_PRESETS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { DtsUserPreset.fromJson(it) }?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePresets(presets: List<DtsUserPreset>) {
        val arr = JSONArray()
        presets.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_PRESETS, arr.toString()).apply()
    }

    fun upsertPreset(preset: DtsUserPreset): List<DtsUserPreset> {
        val current = loadPresets().toMutableList()
        val existingIdx = current.indexOfFirst { it.name.equals(preset.name, ignoreCase = true) }
        if (existingIdx >= 0) {
            current[existingIdx] = preset
        } else {
            current.add(0, preset)
        }
        savePresets(current)
        return current
    }

    fun deletePresets(toDelete: List<DtsUserPreset>): List<DtsUserPreset> {
        val names = toDelete.map { it.name }.toSet()
        val updated = loadPresets().filterNot { it.name in names }
        savePresets(updated)
        if (startupPresetName in names) {
            startupPresetName = ""
        }
        return updated
    }

    var startupPresetName: String
        get() = prefs.getString(KEY_STARTUP_PRESET, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_STARTUP_PRESET, value).apply()

    fun importFromUri(context: Context, uri: Uri): List<DtsUserPreset> {
        val text = context.contentResolver.openInputStream(uri)?.use {
            it.bufferedReader().readText()
        } ?: error("Cannot read preset file.")
        val trimmed = text.trim()
        val imported = if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { DtsUserPreset.fromJson(it) }?.let { add(it) }
                }
            }
        } else {
            listOfNotNull(DtsUserPreset.fromJson(JSONObject(trimmed)))
        }
        require(imported.isNotEmpty()) { "No valid DTS preset found in file." }
        var list = loadPresets()
        imported.forEach { list = upsertPreset(it) }
        return list
    }

    fun exportToUri(context: Context, uri: Uri, preset: DtsUserPreset) {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(preset.toJson().toString(2).toByteArray(Charsets.UTF_8))
        } ?: error("Cannot write preset file.")
    }

    companion object {
        private const val PREFS_NAME = "dts_user_presets"
        private const val KEY_PRESETS = "presets_json"
        private const val KEY_STARTUP_PRESET = "startup_preset_name"
    }
}
