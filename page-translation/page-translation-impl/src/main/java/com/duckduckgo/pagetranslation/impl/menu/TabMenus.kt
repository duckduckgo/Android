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

package com.duckduckgo.pagetranslation.impl.menu

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/**
 * Tracks the translation menu of every attached tab and which one is on screen. The menu and its dot are tab level.
 */
interface TabMenus {
    /**
     * The row of the visible tab, [TranslationMenuViewState.Hidden] when no tab is visible.
     */
    val visibleViewState: StateFlow<TranslationMenuViewState>

    /**
     * The row of the tab, [TranslationMenuViewState.Hidden] while no tab is attached for [tabId].
     *
     * @param tabId the id of the tab to observe.
     */
    fun viewState(tabId: String): Flow<TranslationMenuViewState>

    /**
     * Tracks [tab] under [tabId], replacing any tab already attached for that id. It does not make the tab visible.
     *
     * @param tabId the id the tab is tracked under.
     * @param tab the tab's translation menu.
     */
    fun attach(tabId: String, tab: TabMenu)

    /**
     * Stops tracking [tab] and clears it as the visible tab if it is. The tracking is only removed if [tab] is still
     * the one attached for [tabId], so a tab detaching late cannot remove the tab that replaced it.
     *
     * @param tabId the id the tab was attached under, or null if it never was, in which case only the visible tab is cleared.
     * @param tab the tab's translation menu.
     */
    fun detach(tabId: String?, tab: TabMenu)

    /**
     * Makes [tab] the visible one.
     *
     * @param tab the tab's translation menu.
     */
    fun show(tab: TabMenu)

    /**
     * Does nothing unless [tab] is still the visible one, so a tab hiding late cannot clear the tab that replaced it.
     *
     * @param tab the tab's translation menu.
     */
    fun hide(tab: TabMenu)

    /**
     * Clears the dot the visible tab shows for translation [id], doing nothing if the tab has translated again since.
     *
     * @param id the translation the closed menu showed the dot for.
     */
    fun acknowledgeTranslation(id: Long)

    /**
     * Forwards a tap on the row to the visible tab, doing nothing when no tab is visible.
     */
    fun onRowTapped()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealTabMenus @Inject constructor(
    @AppCoroutineScope appScope: CoroutineScope,
) : TabMenus {

    private val tabs = MutableStateFlow<Map<String, TabMenu>>(emptyMap())
    private val visible = MutableStateFlow<TabMenu?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    override val visibleViewState: StateFlow<TranslationMenuViewState> = visible
        .flatMapLatest { it?.viewState ?: flowOf(TranslationMenuViewState.Hidden) }
        .distinctUntilChanged()
        .stateIn(appScope, SharingStarted.Eagerly, TranslationMenuViewState.Hidden)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun viewState(tabId: String): Flow<TranslationMenuViewState> = tabs
        .map { it[tabId] }
        .distinctUntilChanged()
        .flatMapLatest { it?.viewState ?: flowOf(TranslationMenuViewState.Hidden) }
        .distinctUntilChanged()

    override fun attach(tabId: String, tab: TabMenu) {
        tabs.update { it + (tabId to tab) }
    }

    override fun detach(tabId: String?, tab: TabMenu) {
        if (tabId != null) tabs.update { if (it[tabId] === tab) it - tabId else it }
        hide(tab)
    }

    override fun show(tab: TabMenu) {
        visible.value = tab
    }

    override fun hide(tab: TabMenu) {
        visible.compareAndSet(tab, null)
    }

    override fun acknowledgeTranslation(id: Long) {
        visible.value?.acknowledgeTranslation(id)
    }

    override fun onRowTapped() {
        visible.value?.onRowTapped()
    }
}
