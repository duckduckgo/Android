/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.duckchat.impl.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.android.AndroidInjection
import com.duckduckgo.di.scopes.ServiceScope
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service that keeps the process alive and signals to Android that microphone access
 * is intentionally used while Duck.ai voice mode is active in the background.
 */
@InjectWith(scope = ServiceScope::class)
class DuckChatVoiceMicrophoneService : Service() {

    @Inject
    lateinit var appBuildConfig: AppBuildConfig

    @Inject
    lateinit var browserNav: BrowserNav

    @Inject
    lateinit var duckChatPixels: DuckChatPixels

    @Inject
    lateinit var dispatcherProvider: DispatcherProvider

    @Inject
    @AppCoroutineScope
    lateinit var appCoroutineScope: CoroutineScope

    private val openChatUpdate = ConflatedJob()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AndroidInjection.inject(this)
        createNotificationChannel()
        duckChatPixels.reportVoiceServiceStarted()
    }

    override fun onDestroy() {
        openChatUpdate.cancel()
        // The Open chat update can land after stopService removed the foreground notification, leaving a plain one behind.
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        duckChatPixels.reportVoiceServiceKilled()
        super.onDestroy()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val tabId = intent?.getStringExtra(EXTRA_TAB_ID)?.takeIf { it.isNotBlank() }
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(tabId, openChatPendingIntent = null),
                if (appBuildConfig.sdkInt >= 30) {
                    FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                },
            )
        } catch (_: Exception) {
            duckChatPixels.reportVoiceServiceStartFailed()
            stopSelf()
            return START_NOT_STICKY
        }
        openChatUpdate.cancel()
        // Building the Open chat intent suspends and startForeground can't wait, so the action comes in a later update.
        if (tabId != null) {
            openChatUpdate += appCoroutineScope.launch(dispatcherProvider.main()) {
                val notification = buildNotification(tabId, openChatPendingIntent(tabId))
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
            }
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(tabId: String?, openChatPendingIntent: PendingIntent?): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.duckAiVoiceNotificationTitle))
            .setContentText(getString(R.string.duckAiVoiceNotificationMessage))
            .setSmallIcon(com.duckduckgo.mobile.android.R.drawable.notification_logo)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        builder.setContentIntent(openChatPendingIntent ?: fallbackLaunchPendingIntent())
        if (tabId != null) {
            openChatPendingIntent?.let {
                builder.addAction(0, getString(R.string.duckAiVoiceNotificationActionOpenChat), it)
            }
            builder.addAction(0, getString(R.string.duckAiVoiceNotificationActionEndSession), endSessionPendingIntent(tabId))
        }
        return builder.build()
    }

    private suspend fun openChatPendingIntent(tabId: String): PendingIntent {
        val intent = browserNav.openExistingTab(this, tabId).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            // Consumed by BrowserActivity to fire a pixel on cold/warm resume from a notification tap.
            putExtra(LAUNCH_FROM_NOTIFICATION_PIXEL_NAME_EXTRA, DuckChatPixelName.DUCK_CHAT_VOICE_NOTIFICATION_OPEN_CHAT_TAPPED.pixelName)
        }
        return PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_CHAT,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun endSessionPendingIntent(tabId: String): PendingIntent {
        val intent = DuckChatVoiceNotificationActionReceiver.endSessionIntent(this, tabId)
        return PendingIntent.getBroadcast(
            this,
            REQUEST_CODE_END_SESSION,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun fallbackLaunchPendingIntent(): PendingIntent? {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        } ?: return null
        return PendingIntent.getActivity(this, REQUEST_CODE_FALLBACK, launchIntent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.duckAiVoiceNotificationChannelName),
            NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    companion object {
        private const val NOTIFICATION_ID = 9100
        private const val CHANNEL_ID = "duck_ai_voice_microphone"
        private const val REQUEST_CODE_OPEN_CHAT = 1
        private const val REQUEST_CODE_END_SESSION = 2
        private const val REQUEST_CODE_FALLBACK = 3
        private const val EXTRA_TAB_ID = "EXTRA_TAB_ID"

        // Must match BrowserActivity.LAUNCH_FROM_NOTIFICATION_PIXEL_NAME — :app reads this extra to fire a pixel on resume.
        private const val LAUNCH_FROM_NOTIFICATION_PIXEL_NAME_EXTRA = "LAUNCH_FROM_NOTIFICATION_PIXEL_NAME"

        fun start(context: Context, tabId: String) {
            val intent = Intent(context, DuckChatVoiceMicrophoneService::class.java).apply {
                putExtra(EXTRA_TAB_ID, tabId)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DuckChatVoiceMicrophoneService::class.java))
        }
    }
}
