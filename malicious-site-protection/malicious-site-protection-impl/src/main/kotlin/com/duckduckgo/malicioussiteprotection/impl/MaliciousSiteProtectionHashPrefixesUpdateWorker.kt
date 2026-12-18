/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.malicioussiteprotection.impl

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.duckduckgo.codegen.annotations.ContributesWorker
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.SCAM
import com.duckduckgo.malicioussiteprotection.impl.data.MaliciousSiteRepository
import kotlinx.coroutines.withContext
import javax.inject.Inject

@ContributesWorker(AppScope::class)
class MaliciousSiteProtectionHashPrefixesUpdateWorker(
    context: Context,
    workerParameters: WorkerParameters,
) : CoroutineWorker(context, workerParameters) {
    @Inject
    lateinit var maliciousSiteRepository: MaliciousSiteRepository

    @Inject
    lateinit var dispatcherProvider: DispatcherProvider

    @Inject
    lateinit var maliciousSiteProtectionFeature: MaliciousSiteProtectionRCFeature

    override suspend fun doWork(): Result {
        return withContext(dispatcherProvider.io()) {
            val settings = maliciousSiteProtectionFeature.readUpdateSettings() ?: return@withContext Result.success()
            val feeds = inputData.getStringArray(FEED_TYPES)
                ?.mapNotNull { Feed.fromString(it) }
                ?.filterNot { it == SCAM && !settings.scamProtection }
                ?.toTypedArray() ?: return@withContext Result.failure()

            if (feeds.isEmpty()) return@withContext Result.success()
            return@withContext if (maliciousSiteRepository.loadHashPrefixes(*feeds).isSuccess) {
                Result.success()
            } else {
                Result.retry()
            }
        }
    }
}
