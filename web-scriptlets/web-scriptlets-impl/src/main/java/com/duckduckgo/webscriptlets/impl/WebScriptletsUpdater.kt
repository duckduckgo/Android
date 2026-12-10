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

import com.duckduckgo.adblocking.api.scriptlet.ScriptletDownloader
import com.duckduckgo.adblocking.api.scriptlet.ScriptletSignatureValidator
import com.duckduckgo.adblocking.api.scriptlet.ScriptletValidationResult
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import logcat.LogPriority.WARN
import logcat.logcat
import javax.inject.Inject

sealed interface WebScriptletsUpdateResult {
    data object Success : WebScriptletsUpdateResult
    data object Retry : WebScriptletsUpdateResult
}

interface WebScriptletsUpdater {
    suspend fun update(bundle: WebScriptletsBundle): WebScriptletsUpdateResult
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealWebScriptletsUpdater @Inject constructor(
    private val repository: WebScriptletsRepository,
    private val downloader: ScriptletDownloader,
    private val validator: ScriptletSignatureValidator,
) : WebScriptletsUpdater {

    override suspend fun update(bundle: WebScriptletsBundle): WebScriptletsUpdateResult {
        if (bundle.version == repository.getStoredVersion()) {
            logcat { "WebScriptlets: version matches stored, skipping" }
            return WebScriptletsUpdateResult.Success
        }

        val allowedScriptlets = bundle.scriptlets.filterKeys { it in ALLOWED_SCRIPTLET_FILES }

        val downloaded = try {
            coroutineScope {
                allowedScriptlets.map { (name, entry) ->
                    async {
                        val bytes = downloader.download(entry.url).getOrElse {
                            logcat(WARN) { "WebScriptlets: download failed for $name: ${it.message}" }
                            throw ScriptletFailure()
                        }

                        when (val validationResult = validator.validate(bytes, entry.signature)) {
                            ScriptletValidationResult.Valid -> if (bytes.isEmpty()) {
                                logcat { "WebScriptlets: skipping empty scriptlet $name" }
                                null
                            } else {
                                name to bytes
                            }
                            is ScriptletValidationResult.Invalid -> {
                                logcat(WARN) { "WebScriptlets: validation failed for $name: $validationResult" }
                                throw ScriptletFailure()
                            }
                        }
                    }
                }.awaitAll().filterNotNull().toMap()
            }
        } catch (failure: ScriptletFailure) {
            return WebScriptletsUpdateResult.Retry
        }

        try {
            repository.storeScriptlets(bundle.version, downloaded)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            logcat(WARN) { "WebScriptlets: storing scriptlets failed: ${e.message}" }
            return WebScriptletsUpdateResult.Retry
        }
        return WebScriptletsUpdateResult.Success
    }

    private class ScriptletFailure : RuntimeException()
}
