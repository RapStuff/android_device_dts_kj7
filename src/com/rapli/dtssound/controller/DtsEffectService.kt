/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.controller

import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Persistent background service listening to output route and playback events
 * and delegating all DTS effect ownership to DtsController.
 */
class DtsEffectService : Service() {

    private val controller by lazy { DtsController.getInstance(applicationContext) }
    private val audioManager by lazy { getSystemService(AudioManager::class.java)!! }
    private val handler = Handler(Looper.getMainLooper())

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            controller.onAudioRouteChanged()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            controller.onAudioRouteChanged()
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
            val active = configs.any {
                it.playerState == AudioPlaybackConfiguration.PLAYER_STATE_STARTED
            }
            if (active) {
                controller.onPlaybackStarted()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        controller.initialize()
        audioManager.registerAudioDeviceCallback(deviceCallback, handler)
        audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        controller.initialize()
        return START_STICKY
    }

    override fun onDestroy() {
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(context: Context) {
            runCatching {
                context.startService(Intent(context, DtsEffectService::class.java))
            }
        }
    }
}
