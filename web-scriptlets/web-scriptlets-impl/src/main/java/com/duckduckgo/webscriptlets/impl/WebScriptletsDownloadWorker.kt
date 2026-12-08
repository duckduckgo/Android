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

package com.duckduckgo.webscriptlets.impl

import android.content.Context
import androidx.lifecycle.LifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.codegen.annotations.ContributesWorker
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@ContributesWorker(AppScope::class)
class WebScriptletsDownloadWorker(
    context: Context,
    workerParameters: WorkerParameters,
) : CoroutineWorker(context, workerParameters) {

    @Inject
    lateinit var updater: WebScriptletsUpdater

    @Inject
    lateinit var feature: WebScriptletsFeature

    @Inject
    lateinit var dispatchers: DispatcherProvider

    private val bundleAdapter by lazy { buildBundleAdapter() }

    override suspend fun doWork(): Result = withContext(dispatchers.io()) {
        if (!feature.self().isEnabled()) {
            return@withContext Result.success()
        }
        val bundleJson = inputData.getString(KEY_BUNDLE) ?: return@withContext Result.failure()
        val bundle = runCatching { bundleAdapter.fromJson(bundleJson) }
            .onFailure { logcat(WARN) { "WebScriptletsDownloadWorker: failed to parse input: ${it.asLog()}" } }
            .getOrNull()
            ?: return@withContext Result.failure()

        when (updater.update(bundle)) {
            WebScriptletsUpdateResult.Success -> Result.success()
            WebScriptletsUpdateResult.Retry -> Result.retry()
        }
    }

    companion object {
        const val KEY_BUNDLE = "bundle"
    }
}

@ContributesIntoSet(scope = AppScope::class, binding = binding<MainProcessLifecycleObserver>())
@SingleIn(AppScope::class)
class WebScriptletsDownloadWorkerScheduler @Inject constructor(
    private val workManager: WorkManager,
    private val configProvider: WebScriptletsConfigProvider,
    private val feature: WebScriptletsFeature,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : MainProcessLifecycleObserver {

    private val bundleAdapter by lazy { buildBundleAdapter() }

    override fun onCreate(owner: LifecycleOwner) {
        appScope.launch(dispatchers.io()) {
            // Only the bundle goes to the worker, so rule changes don't start a download and the input stays within
            // WorkManager's size limit however many rules there are.
            combine(
                feature.self().enabled(),
                configProvider.settings.map { it?.bundle() }.distinctUntilChanged(),
            ) { enabled, bundle ->
                bundle?.takeIf { enabled }
            }.filterNotNull().collect { bundle ->
                enqueue(bundle)
            }
        }
    }

    private fun enqueue(bundle: WebScriptletsBundle) {
        val request = OneTimeWorkRequestBuilder<WebScriptletsDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_INITIAL_SECONDS, TimeUnit.SECONDS)
            .setInputData(workDataOf(WebScriptletsDownloadWorker.KEY_BUNDLE to bundleAdapter.toJson(bundle)))
            .build()
        workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        const val WORK_NAME = "WebScriptletsDownloadWorker"
        private const val BACKOFF_INITIAL_SECONDS = 30L
    }
}

private fun buildBundleAdapter(): JsonAdapter<WebScriptletsBundle> =
    Moshi.Builder().add(KotlinJsonAdapterFactory()).build().adapter(WebScriptletsBundle::class.java)
