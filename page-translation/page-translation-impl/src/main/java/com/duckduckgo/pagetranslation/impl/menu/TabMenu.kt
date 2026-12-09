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

import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import com.duckduckgo.pagetranslation.impl.pixels.TranslationEntry
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

/**
 * The translation row of one tab. It is tracked by [TabMenus] while attached, and as the visible tab while it is on screen.
 */
@SingleIn(FragmentScope::class)
class TabMenu @Inject constructor(
    private val tabTranslation: TabTranslation,
    private val tabMenus: TabMenus,
    private val resolver: TranslationMenuViewStateResolver,
) {
    private val content = MutableStateFlow(TabContent.Other)
    private var visible = false
    private var tabId: String? = null

    private val snapshot: Flow<TabTranslationSnapshot> = combine(
        tabTranslation.offer,
        tabTranslation.state,
        tabTranslation.unseenTranslation,
        ::TabTranslationSnapshot,
    )

    val viewState: Flow<TranslationMenuViewState> = combine(content, snapshot, resolver::resolve).distinctUntilChanged()

    private fun current(): TranslationMenuViewState = resolver.resolve(
        content.value,
        TabTranslationSnapshot(tabTranslation.offer.value, tabTranslation.state.value, tabTranslation.unseenTranslation.value),
    )

    fun onTabStateChanged(isVisible: Boolean, content: TabContent) {
        this.content.value = content
        visible = isVisible
        if (isVisible) tabMenus.show(this) else tabMenus.hide(this)
    }

    fun onAttached(tabId: String) {
        this.tabId = tabId
        tabMenus.attach(tabId, this)
        if (visible) tabMenus.show(this)
    }

    fun onDetached() {
        tabMenus.detach(tabId, this)
    }

    fun onMenuOpened(): (() -> Unit)? {
        val state = current() as? TranslationMenuViewState.ShowOriginal ?: return null
        if (!state.showDot) return null

        val id = tabTranslation.unseenTranslation.value ?: return null
        return { tabTranslation.acknowledgeTranslation(id) }
    }

    fun onRowTapped() {
        when (val viewState = current()) {
            is TranslationMenuViewState.Translate -> {
                val offer = tabTranslation.offer.value
                if (viewState.enabled && offer is TranslationOffer.Translate) tabTranslation.translate(offer.pair, TranslationEntry.Menu)
            }
            is TranslationMenuViewState.ShowOriginal -> tabTranslation.showOriginal()
            TranslationMenuViewState.InProgress, TranslationMenuViewState.Hidden -> Unit
        }
    }
}
