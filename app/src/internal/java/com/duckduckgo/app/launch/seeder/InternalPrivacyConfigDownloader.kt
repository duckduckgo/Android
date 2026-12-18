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

package com.duckduckgo.app.launch.seeder

import android.util.Log
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.privacy.config.impl.PrivacyConfigDownloader
import com.duckduckgo.privacy.config.impl.PrivacyConfigDownloader.ConfigDownloadResult
import com.duckduckgo.privacy.config.impl.PrivacyConfigDownloader.Failure
import com.duckduckgo.privacy.config.impl.RealPrivacyConfigDownloader
import com.duckduckgo.privacy.config.store.PrivacyConfigRepository
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, replaces = [RealPrivacyConfigDownloader::class])
class InternalPrivacyConfigDownloader @Inject constructor(
    private val delegate: Lazy<RealPrivacyConfigDownloader>,
    private val repository: PrivacyConfigRepository,
    @AppCoroutineScope private val scope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : PrivacyConfigDownloader {

    // The worker can finish before the launch intent reaches the seeder.
    private val firstDownload = CompletableDeferred<ConfigDownloadResult>()

    override suspend fun download(): ConfigDownloadResult {
        val result = delegate.value.download()
        firstDownload.complete(if (result is ConfigDownloadResult.Error) result.copy(error = null) else result)
        return result
    }

    fun reportFirstDownload() {
        scope.launch(dispatchers.io()) {
            val state = when (val result = firstDownload.await()) {
                is ConfigDownloadResult.Success -> {
                    // The persister can skip a write when the bundled config is already current or newer.
                    if (repository.get()?.version == result.version) "ready" else "persistenceFailed"
                }
                is ConfigDownloadResult.Error -> when (result.reason) {
                    Failure.TRANSIENT_REQUEST -> "transientRequestFailed"
                    Failure.REQUEST -> "requestFailed"
                    Failure.PERSISTENCE -> "persistenceFailed"
                }
            }
            Log.i("DdgTestSeeder", "privacyConfig=$state")
        }
    }
}
