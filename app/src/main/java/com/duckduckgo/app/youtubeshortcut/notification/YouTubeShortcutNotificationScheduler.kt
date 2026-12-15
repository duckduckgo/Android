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

import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.LifecycleOwner
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.notification.YouTubeShortcutNotificationWorker
import com.duckduckgo.app.onboarding.store.AppStage
import com.duckduckgo.app.onboarding.store.UserStageStore
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutExperimentManager
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
@SingleIn(AppScope::class)
class YouTubeShortcutNotificationScheduler @Inject constructor(
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val userStageStore: UserStageStore,
    private val experimentManager: YouTubeShortcutExperimentManager,
    private val workManager: WorkManager,
    private val notificationManager: NotificationManagerCompat,
    private val dispatcherProvider: DispatcherProvider,
) : MainProcessLifecycleObserver {

    override fun onCreate(owner: LifecycleOwner) {
        appCoroutineScope.launch(dispatcherProvider.io()) {
            if (userStageStore.getUserAppStage() != AppStage.NEW) return@launch
            userStageStore.userAppStageFlow().firstOrNull { it != AppStage.NEW } ?: return@launch

            if (!experimentManager.isTreatment()) return@launch
            if (!notificationManager.areNotificationsEnabled()) return@launch

            val request = OneTimeWorkRequestBuilder<YouTubeShortcutNotificationWorker>()
                .setInitialDelay(DELAY_IN_DAYS, TimeUnit.DAYS)
                .build()
            workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }

    companion object {
        private const val DELAY_IN_DAYS = 1L
        const val WORK_NAME = "com.duckduckgo.notification.youtubeshortcut"
    }
}
