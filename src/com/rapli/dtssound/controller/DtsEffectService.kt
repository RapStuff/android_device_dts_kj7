/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.controller

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.rapli.dtssound.R
import com.rapli.dtssound.ui.DtsMainActivity

/**
 * Persistent foreground/background service listening to output route and playback events
 * and delegating all DTS effect ownership to DtsController.
 */
class DtsEffectService : Service() {

    private val controller by lazy { DtsController.getInstance(applicationContext) }
    private val audioManager by lazy { getSystemService(AudioManager::class.java)!! }
    private val handler = Handler(Looper.getMainLooper())
    private var isForegroundActive = false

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
        ensureChannel()
        if (DtsPreferences(applicationContext).enabled) {
            promoteToForeground()
        }
        controller.initialize()
        audioManager.registerAudioDeviceCallback(deviceCallback, handler)
        audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val isSyncAction = intent?.action == ACTION_SYNC_FOREGROUND
        val shouldBeForeground = if (isSyncAction) {
            intent?.getBooleanExtra(EXTRA_ENABLED, false) == true
        } else {
            DtsPreferences(applicationContext).enabled
        }
        if (shouldBeForeground) {
            promoteToForeground()
        } else {
            demoteFromForeground()
        }
        if (!isSyncAction) {
            controller.initialize()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (DtsPreferences(applicationContext).enabled) {
            promoteToForeground()
        }
    }

    override fun onDestroy() {
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun promoteToForeground() {
        runCatching {
            ensureChannel()
            val notification = buildNotification()
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
            isForegroundActive = true
        }.onFailure { err ->
            Log.w(TAG, "Unable to promote DtsEffectService to foreground: ${err.message}")
        }
    }

    private fun demoteFromForeground() {
        if (!isForegroundActive) return
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundActive = false
        }.onFailure { err ->
            Log.w(TAG, "Unable to demote DtsEffectService: ${err.message}")
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.dts_app_name),
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, DtsMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.dts_app_name))
            .setContentText(getString(R.string.dts_status_on))
            .setSmallIcon(R.drawable.ic_dts_qs)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "DtsEffectService"
        private const val CHANNEL_ID = "dts_audio_engine"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_SYNC_FOREGROUND = "com.rapli.dtssound.ACTION_SYNC_FOREGROUND"
        private const val EXTRA_ENABLED = "extra_enabled"

        fun start(context: Context) {
            val enabled = DtsPreferences(context).enabled
            val intent = Intent(context, DtsEffectService::class.java)
            runCatching {
                if (enabled) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { err ->
                Log.w(TAG, "start failed: ${err.message}")
            }
        }

        fun syncForegroundState(context: Context, enabled: Boolean) {
            val intent = Intent(context, DtsEffectService::class.java).apply {
                action = ACTION_SYNC_FOREGROUND
                putExtra(EXTRA_ENABLED, enabled)
            }
            runCatching {
                if (enabled) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { err ->
                Log.w(TAG, "syncForegroundState($enabled) failed: ${err.message}")
            }
        }
    }
}
