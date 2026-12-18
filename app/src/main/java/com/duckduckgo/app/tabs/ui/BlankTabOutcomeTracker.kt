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

package com.duckduckgo.app.tabs.ui

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browser.api.BrowserLifecycleObserver
import com.duckduckgo.browser.api.wideevents.BrowserInteractionsPlugin
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.newtabpage.api.interactions.HatchInteractionsPlugin
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

interface BlankTabOutcomeTracker {
    fun onBlankTabSelected(tabId: String, browserMode: BrowserMode)
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<BlankTabOutcomeTracker>())
@ContributesIntoSet(AppScope::class, binding = binding<BrowserInteractionsPlugin>())
@ContributesIntoSet(AppScope::class, binding = binding<HatchInteractionsPlugin>())
@ContributesIntoSet(AppScope::class, binding = binding<BrowserLifecycleObserver>())
class RealBlankTabOutcomeTracker @Inject constructor(
    private val pixel: Pixel,
    private val tabRepositoryProvider: BrowserModeDataProvider<TabRepository>,
    private val browserModeStateHolder: BrowserModeStateHolder,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : BlankTabOutcomeTracker, BrowserInteractionsPlugin, HatchInteractionsPlugin, BrowserLifecycleObserver {

    private class Armed(val browserMode: BrowserMode, val leftWatcher: Job)

    private val armed = AtomicReference<Armed?>(null)

    override fun onBlankTabSelected(tabId: String, browserMode: BrowserMode) {
        val leftWatcher = appCoroutineScope.launch {
            combine(tabRepositoryProvider.forMode(browserMode).flowSelectedTab, browserModeStateHolder.currentMode) { tab, mode ->
                tab?.tabId == tabId && mode == browserMode
            }.dropWhile { onArmedTab -> !onArmedTab }
                .first { onArmedTab -> !onArmedTab }
            report(Outcome.LEFT)
        }
        armed.getAndSet(Armed(browserMode, leftWatcher))?.leftWatcher?.cancel()
    }

    override fun onSearchSubmitted() = report(Outcome.SEARCH)
    override fun onUrlSubmitted() = report(Outcome.URL)
    override fun onAiPromptSubmitted(source: String?) = report(Outcome.DUCK_AI)
    override fun onChatSelected() = report(Outcome.DUCK_AI)
    override fun onFavoriteSelected() = report(Outcome.FAVORITE)
    override fun onTabSwitcherSelected() = report(Outcome.LEFT)
    override fun onClose() = report(Outcome.LEFT)

    private fun report(outcome: Outcome) {
        val current = armed.getAndSet(null) ?: return
        current.leftWatcher.cancel()
        pixel.fire(
            AppPixelName.TAB_MANAGER_BLANK_TAB_OUTCOME,
            mapOf(
                Pixel.PixelParameter.BROWSER_MODE to current.browserMode.name.lowercase(),
                PARAM_OUTCOME to outcome.pixelValue,
            ),
        )
    }

    private enum class Outcome(val pixelValue: String) {
        SEARCH("search"),
        URL("url"),
        DUCK_AI("duck_ai"),
        FAVORITE("favorite"),
        LEFT("left"),
    }

    private companion object {
        const val PARAM_OUTCOME = "outcome"
    }
}
