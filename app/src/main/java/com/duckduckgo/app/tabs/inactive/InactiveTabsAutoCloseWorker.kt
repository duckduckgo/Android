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

package com.duckduckgo.app.tabs.inactive

import android.content.Context
import androidx.lifecycle.LifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.codegen.annotations.ContributesWorker
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.firstOrNull
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@ContributesWorker(AppScope::class)
class InactiveTabsAutoCloseWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {

    @Inject
    lateinit var policy: InactiveTabsPolicy

    @Inject
    lateinit var settingsStore: InactiveTabsSettingsStore

    @Inject
    @RegularMode
    lateinit var tabRepository: TabRepository

    @Inject
    lateinit var timeProvider: CurrentTimeProvider

    @Inject
    lateinit var pixel: Pixel

    override suspend fun doWork(): Result {
        val closeAfterDays = settingsStore.closeThreshold.firstOrNull()?.days ?: return Result.success()
        if (policy.inactiveCutoff() == null) return Result.success()

        val closedTabIds = tabRepository.deleteTabsLastUsedBefore(timeProvider.localDateTimeNow().minusDays(closeAfterDays.toLong()))
        if (closedTabIds.isNotEmpty()) {
            pixel.fireInactiveTabs(
                InactiveTabsPixelName.AUTOCLOSED,
                mapOf(InactiveTabsPixelParameter.COUNT_BUCKET to affectedTabsBucket(closedTabIds.size)),
            )
        }
        return Result.success()
    }
}

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
class InactiveTabsAutoCloseScheduler @Inject constructor(
    private val workManager: WorkManager,
) : MainProcessLifecycleObserver {

    override fun onCreate(owner: LifecycleOwner) {
        val request = PeriodicWorkRequestBuilder<InactiveTabsAutoCloseWorker>(1, TimeUnit.DAYS)
            .addTag(WORK_NAME)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private companion object {
        const val WORK_NAME = "INACTIVE_TABS_AUTO_CLOSE_WORKER"
    }
}
