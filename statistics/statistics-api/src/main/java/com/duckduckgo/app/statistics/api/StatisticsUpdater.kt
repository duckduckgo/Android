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

package com.duckduckgo.app.statistics.api

interface StatisticsUpdater {
    fun initializeAtb()

    fun refreshAppRetentionAtb()

    /**
     * Refreshes the search retention ATB value.
     */
    fun refreshSearchRetentionAtb()

    /**
     * Refreshes the DuckAI retention ATB value.
     *
     * Also refreshes the search retention ATB value and notifies [AtbLifecyclePlugin.onSearchRetentionAtbRefreshed]
     * listeners, because a submitted prompt counts as a search.
     */
    fun refreshDuckAiRetentionAtb(metadata: Map<String, String?> = mapOf())
}
