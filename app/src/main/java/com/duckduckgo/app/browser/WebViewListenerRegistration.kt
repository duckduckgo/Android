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

package com.duckduckgo.app.browser

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/**
 * Adding a WebMessageListener to a live page can crash the WebView, so page loads wait for the registration jobs.
 */
class WebViewListenerRegistration {

    private var jobs: List<Job> = emptyList()

    fun track(vararg jobs: Job) {
        this.jobs = jobs.toList()
    }

    suspend fun awaitRegistered() {
        jobs.joinAll()
    }

    fun whenRegistered(
        scope: CoroutineScope,
        block: () -> Unit,
    ) {
        val pending = jobs.filterNot { it.isCompleted }
        if (pending.isEmpty()) {
            block()
            return
        }
        scope.launch {
            pending.joinAll()
            block()
        }
    }
}
