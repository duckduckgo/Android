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
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.responseready.DuckAiResponseReadyNotifierImpl.Companion.CHANNEL_ID
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationPermission.Ask
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Whether the app can post response-ready notifications, and what to ask the user for when it can't. */
interface ResponseReadyNotificationPermission {
    /**
     * True when the POST_NOTIFICATIONS permission is granted, app notifications are on and the response-ready channel is not turned
     * off. Below Android 13 the permission is always granted. A channel that doesn't exist yet counts as on, because the notifier
     * creates it on first use.
     */
    suspend fun canPost(): Boolean

    /**
     * What to ask the user for so that [canPost] becomes true. [Ask.None] when it already is.
     * [shouldShowRationale] is `shouldShowRequestPermissionRationale(POST_NOTIFICATIONS)`, false below Android 13.
     */
    suspend fun whatToAsk(shouldShowRationale: Boolean): Ask

    sealed interface Ask {
        data object None : Ask

        data object PermissionPrompt : Ask

        /** [intent] opens the system screen where the user can turn on what [canPost] needs. */
        data class SystemSettings(val intent: Intent) : Ask
    }
}

@ContributesBinding(AppScope::class)
class ResponseReadyNotificationPermissionImpl @Inject constructor(
    private val context: Context,
    private val notificationManager: NotificationManagerCompat,
    private val dispatchers: DispatcherProvider,
) : ResponseReadyNotificationPermission {

    override suspend fun canPost(): Boolean = withContext(dispatchers.io()) {
        hasPermission() && notificationManager.areNotificationsEnabled() && !isChannelOff()
    }

    override suspend fun whatToAsk(shouldShowRationale: Boolean): Ask = withContext(dispatchers.io()) {
        when {
            canPost() -> Ask.None
            hasPermission() -> Ask.SystemSettings(settingsIntent())
            shouldShowRationale -> Ask.PermissionPrompt
            // Without a rationale, the prompt was never shown or is blocked after two refusals. Android does not tell them apart.
            // Onboarding already asks, so the prompt is likely blocked. System settings work in both cases.
            else -> Ask.SystemSettings(settingsIntent())
        }
    }

    private fun settingsIntent(): Intent {
        val onlyChannelOff = hasPermission() && notificationManager.areNotificationsEnabled() && isChannelOff()
        val intent = if (onlyChannelOff) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }
        return intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

    private fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, POST_NOTIFICATIONS) == PERMISSION_GRANTED

    private fun isChannelOff(): Boolean =
        notificationManager.getNotificationChannelCompat(CHANNEL_ID)?.importance == NotificationManagerCompat.IMPORTANCE_NONE
}
