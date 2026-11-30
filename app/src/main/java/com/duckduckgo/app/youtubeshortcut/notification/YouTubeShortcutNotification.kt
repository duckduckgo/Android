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

package com.duckduckgo.app.youtubeshortcut.notification

import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.duckduckgo.app.browser.BrowserActivity
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.mode.YouTubeShortcutNotificationLaunch
import com.duckduckgo.app.notification.NotificationRegistrar
import com.duckduckgo.app.notification.db.NotificationDao
import com.duckduckgo.app.notification.model.NotificationSpec
import com.duckduckgo.app.notification.model.SchedulableNotification
import com.duckduckgo.app.notification.model.SchedulableNotificationPlugin
import com.duckduckgo.app.youtubeshortcut.RealYouTubeShortcutPrompt.Companion.SHORTCUT_URL
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutExperimentManager
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutPrompt
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import javax.inject.Inject

class YouTubeShortcutNotification @Inject constructor(
    private val context: Context,
    private val notificationDao: NotificationDao,
    private val experimentManager: YouTubeShortcutExperimentManager,
    private val youTubeShortcutPrompt: YouTubeShortcutPrompt,
) : SchedulableNotification {

    override val id = "com.duckduckgo.youtubeshortcut"

    override suspend fun canShow(): Boolean =
        !notificationDao.exists(id) &&
            experimentManager.isTreatment() &&
            !youTubeShortcutPrompt.hasPromptBeenShown()

    override suspend fun buildSpecification(): NotificationSpec = YouTubeShortcutNotificationSpecification(context)
}

class YouTubeShortcutNotificationSpecification(context: Context) : NotificationSpec {
    override val channel = NotificationRegistrar.ChannelType.TUTORIALS
    override val systemId = NotificationRegistrar.NotificationId.YouTubeShortcut
    override val name = "YouTube shortcut"
    override val icon = com.duckduckgo.mobile.android.R.drawable.notification_logo
    override val title: String = context.getString(R.string.youTubeShortcutNotificationTitle)
    override val description: String = context.getString(R.string.youTubeShortcutNotificationDescription)
    override val launchButton: String? = null
    override val closeButton: String? = null
    override val pixelSuffix = "youtube_shortcut"
    override val autoCancel = true
    override val bundle: Bundle = Bundle()
    override val color: Int = context.getColorFromAttr(com.duckduckgo.mobile.android.R.attr.daxColorAccentBlue)
}

@ContributesIntoSet(AppScope::class)
class YouTubeShortcutNotificationPlugin @Inject constructor(
    private val context: Context,
    private val schedulableNotification: YouTubeShortcutNotification,
) : SchedulableNotificationPlugin {

    override fun getSchedulableNotification(): SchedulableNotification = schedulableNotification

    override fun onNotificationCancelled() = Unit

    override fun onNotificationShown() = Unit

    override fun getSpecification(): NotificationSpec = YouTubeShortcutNotificationSpecification(context)

    override suspend fun getLaunchIntent(): Intent =
        BrowserActivity.intent(
            context,
            launchSource = YouTubeShortcutNotificationLaunch,
            queryExtra = SHORTCUT_URL,
            interstitialScreen = true,
        )
}
