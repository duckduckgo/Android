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

package com.duckduckgo.duckchat.impl.responseready

import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.os.bundleOf
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.utils.sha256
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import javax.inject.Inject

/** Tells the user that a Duck.ai response they left is ready, and withdraws that notice when it no longer applies. */
interface DuckAiResponseReadyNotifier {
    /**
     * [tabId] is the tab the response was left in. It may be closed already, or close before the user taps, so it is only a hint.
     * [chatId] identifies the response. [browserMode] is the mode of the chat, so [cancelAll] can withdraw one mode's notifications.
     */
    suspend fun notifyReady(tabId: String, chatId: String, browserMode: BrowserMode)
    suspend fun cancel(chatId: String)

    /** A null [browserMode] cancels the notifications of every mode. */
    suspend fun cancelAll(browserMode: BrowserMode?)
}

/**
 * Posts one notification per chat: every notification shares [NOTIFICATION_ID] and is told apart by a tag derived from its chat ID,
 * so a newer response in the same chat replaces the older notification.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<DuckAiResponseReadyNotifier>())
class DuckAiResponseReadyNotifierImpl @Inject constructor(
    private val context: Context,
    private val pixels: Lazy<DuckChatPixels>,
) : DuckAiResponseReadyNotifier {

    private val notificationManager: NotificationManager
        get() = context.getSystemService(NotificationManager::class.java)

    // POST_NOTIFICATIONS is checked below, but lint doesn't recognize that check here.
    @SuppressLint("MissingPermission")
    override suspend fun notifyReady(tabId: String, chatId: String, browserMode: BrowserMode) {
        val compatManager = NotificationManagerCompat.from(context)
        if (!compatManager.areNotificationsEnabled()) return
        if (ActivityCompat.checkSelfPermission(context, POST_NOTIFICATIONS) != PERMISSION_GRANTED) return
        createChannelIfMissing()
        if (notificationManager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) return

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle(context.getString(R.string.duckAiResponseReadyNotificationTitle))
            .setSmallIcon(com.duckduckgo.mobile.android.R.drawable.notification_logo)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(tapPendingIntent(tabId, chatId, browserMode))
            .addExtras(bundleOf(EXTRA_BROWSER_MODE to browserMode.name))
            .build()
        compatManager.notify(tagFor(chatId), NOTIFICATION_ID, notification)
        pixels.value.reportResponseReadyNotificationPosted()
    }

    override suspend fun cancel(chatId: String) {
        notificationManager.cancel(tagFor(chatId), NOTIFICATION_ID)
    }

    override suspend fun cancelAll(browserMode: BrowserMode?) {
        notificationManager.activeNotifications
            .filter { it.id == NOTIFICATION_ID }
            .filter { browserMode == null || it.notification.extras.getString(EXTRA_BROWSER_MODE) == browserMode.name }
            .forEach { notificationManager.cancel(it.tag, NOTIFICATION_ID) }
    }

    private fun createChannelIfMissing() {
        if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.duckAiResponseReadyNotificationChannelName),
            NotificationManager.IMPORTANCE_HIGH,
        )
        notificationManager.createNotificationChannel(channel)
    }

    // FLAG_UPDATE_CURRENT: a newer response in the same chat may come from another tab, so its tab ID replaces the older one.
    private fun tapPendingIntent(tabId: String, chatId: String, browserMode: BrowserMode): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        ResponseReadyTapActivity.intent(context, tabId, chatId, browserMode, tagFor(chatId)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal companion object {
        const val NOTIFICATION_ID = 9201
        const val CHANNEL_ID = "duck_ai_response_ready"
        const val EXTRA_BROWSER_MODE = "com.duckduckgo.duckchat.responseready.BROWSER_MODE"

        // Apps with notification access can read tags, so the tag must not reveal the chat ID. Stable across restarts, so a cancel
        // after a process restart still finds the notification.
        fun tagFor(chatId: String): String = chatId.sha256
    }
}
