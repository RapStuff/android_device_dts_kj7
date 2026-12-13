/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.controller

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.rapli.dtssound.R
import com.rapli.dtssound.backend.DtsContentMode

class SummaryProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: return Bundle.EMPTY
        val controller = DtsController.getInstance(ctx)
        val ui = controller.uiState.value
        val summary = when (ui.effectiveState) {
            DtsEffectiveState.UNSUPPORTED -> ctx.getString(R.string.dts_status_unavailable)
            DtsEffectiveState.BYPASSED_ROUTE -> ctx.getString(R.string.dts_status_bypassed)
            DtsEffectiveState.ERROR -> ctx.getString(R.string.dts_status_error)
            DtsEffectiveState.OFF,
            DtsEffectiveState.STOPPING -> ctx.getString(R.string.dts_status_off)
            DtsEffectiveState.ON,
            DtsEffectiveState.STARTING -> {
                val modeName = when (ui.config.contentMode) {
                    DtsContentMode.MUSIC -> ctx.getString(R.string.dts_mode_music)
                    DtsContentMode.MOVIE -> ctx.getString(R.string.dts_mode_movie)
                    DtsContentMode.GAME -> ctx.getString(R.string.dts_mode_game)
                }
                ctx.getString(R.string.dts_summary_on_format, modeName)
            }
        }
        return Bundle().apply { putString(KEY_SUMMARY, summary) }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        private const val KEY_SUMMARY = "com.android.settings.summary"
    }
}
