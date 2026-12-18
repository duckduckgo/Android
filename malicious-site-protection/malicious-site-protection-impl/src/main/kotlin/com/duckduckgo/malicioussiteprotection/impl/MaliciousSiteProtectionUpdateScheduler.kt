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

package com.duckduckgo.malicioussiteprotection.impl

import androidx.lifecycle.LifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.MALWARE
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.PHISHING
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.SCAM
import com.duckduckgo.privacy.config.api.PrivacyConfigCallbackPlugin
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.logcat
import java.util.concurrent.TimeUnit
import javax.inject.Inject

internal const val FEED_TYPES = "type"

@ContributesIntoSet(AppScope::class, binding = binding<PrivacyConfigCallbackPlugin>())
@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
@SingleIn(AppScope::class)
class MaliciousSiteProtectionUpdateScheduler @Inject constructor(
    private val workManager: WorkManager,
    private val feature: MaliciousSiteProtectionRCFeature,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : PrivacyConfigCallbackPlugin, MainProcessLifecycleObserver {
    private val mutex = Mutex()

    override fun onCreate(owner: LifecycleOwner) = refresh()

    override fun onPrivacyConfigDownloaded() = refresh()

    private fun refresh() {
        appScope.launch(dispatchers.io()) {
            mutex.withLock {
                val settings = feature.readUpdateSettings()
                val scam = settings?.takeIf { it.scamProtection }
                reconcile<MaliciousSiteProtectionFiltersUpdateWorker>(FILTERS, settings?.filterIntervalMinutes, PHISHING, MALWARE)
                reconcile<MaliciousSiteProtectionFiltersUpdateWorker>(SCAM_FILTERS, scam?.filterIntervalMinutes, SCAM)
                reconcile<MaliciousSiteProtectionHashPrefixesUpdateWorker>(PREFIXES, settings?.hashPrefixIntervalMinutes, PHISHING, MALWARE)
                reconcile<MaliciousSiteProtectionHashPrefixesUpdateWorker>(SCAM_PREFIXES, scam?.hashPrefixIntervalMinutes, SCAM)
            }
        }
    }

    private suspend inline fun <reified W : ListenableWorker> reconcile(name: String, intervalMinutes: Long?, vararg feeds: Feed) {
        try {
            val work = workManager.getWorkInfosForUniqueWorkFlow(name).firstOrNull() ?: return
            val current = work.firstOrNull { !it.state.isFinished }
            if (intervalMinutes == null) {
                if (current != null) workManager.cancelUniqueWork(name).await()
                return
            }

            val interval = TimeUnit.MINUTES.toMillis(intervalMinutes).coerceAtLeast(PeriodicWorkRequest.MIN_PERIODIC_INTERVAL_MILLIS)
            val types = feeds.map { it.name }.toTypedArray()
            // WorkInfo does not expose input data. Older requests can lack the required feeds.
            val feedTag = "feeds-v1:${types.joinToString()}"
            if (current?.periodicityInfo?.repeatIntervalMillis == interval && feedTag in current.tags) return

            val request = PeriodicWorkRequestBuilder<W>(interval, TimeUnit.MILLISECONDS)
                .addTag(name)
                .addTag(feedTag)
                .setInputData(workDataOf(FEED_TYPES to types))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            val policy = if (current == null) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE
            workManager.enqueueUniquePeriodicWork(name, policy, request).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            logcat { "Could not schedule malicious site protection updates" }
        }
    }

    private companion object {
        const val FILTERS = "MALICIOUS_SITE_PROTECTION_FILTERS_UPDATE_WORKER_TAG"
        const val SCAM_FILTERS = "MALICIOUS_SITE_PROTECTION_FILTERS_UPDATE_WORKER_SCAM_TAG"
        const val PREFIXES = "MALICIOUS_SITE_PROTECTION_HASH_PREFIXES_UPDATE_WORKER_TAG"
        const val SCAM_PREFIXES = "MALICIOUS_SITE_PROTECTION_HASH_PREFIXES_UPDATE_WORKER_SCAM_TAG"
    }
}
