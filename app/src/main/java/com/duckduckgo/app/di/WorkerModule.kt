/*
 * Copyright (c) 2019 DuckDuckGo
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

package com.duckduckgo.app.di

import android.content.Context
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import com.duckduckgo.app.job.OrphanedJobCleaner
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.common.utils.plugins.worker.WorkerInjectorPlugin
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

@BindingContainer
@ContributesTo(AppScope::class)
object WorkerModule {

    @Provides
    @SingleIn(AppScope::class)
    fun workManager(
        context: Context,
        workerFactory: WorkerFactory,
        orphanedJobCleaner: OrphanedJobCleaner,
    ): WorkManager {
        val config = workManagerConfiguration(workerFactory, orphanedJobCleaner)
        WorkManager.initialize(context, config)
        return WorkManager.getInstance(context)
    }

    internal fun workManagerConfiguration(
        workerFactory: WorkerFactory,
        orphanedJobCleaner: OrphanedJobCleaner,
    ): Configuration = Configuration.Builder()
        .setWorkerFactory(workerFactory)
        .setSchedulingExceptionHandler { orphanedJobCleaner.onJobLimitExceeded() }
        .build()

    @Provides
    @SingleIn(AppScope::class)
    fun workerFactory(
        workerInjectorPluginPoint: PluginPoint<WorkerInjectorPlugin>,
    ): WorkerFactory {
        return InjectingWorkerFactory(workerInjectorPluginPoint)
    }
}
