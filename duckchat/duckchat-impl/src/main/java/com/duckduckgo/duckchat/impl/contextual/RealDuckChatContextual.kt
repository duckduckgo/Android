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

package com.duckduckgo.duckchat.impl.contextual

import android.app.Activity
import android.content.ContextWrapper
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.findFragment
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.common.ui.menu.PopupMenu
import com.duckduckgo.common.ui.view.PopupMenuItemView
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.DuckChatContextual
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.DuckChatHistoryParams
import com.duckduckgo.duckchat.api.DuckChatHistorySource
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelPageType
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.store.DuckChatContextualDataStore
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionRepository
import com.duckduckgo.navigation.api.GlobalActivityStarter
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

@ContributesBinding(AppScope::class)
class RealDuckChatContextual @Inject constructor(
    private val duckChatInternal: DuckChatInternal,
    private val browserNav: BrowserNav,
    private val contextualDataStore: DuckChatContextualDataStore,
    private val sessionTimeoutProvider: DuckChatContextualSessionTimeoutProvider,
    private val timeProvider: DuckChatContextualTimeProvider,
    private val duckChatPixels: DuckChatPixels,
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector,
    private val contextualEntryPromptStore: ContextualEntryPromptStore,
    private val globalActivityStarter: GlobalActivityStarter,
    private val textSelectionRepository: TextSelectionRepository,
) : DuckChatContextual {

    override suspend fun launch(
        sourceTabId: String,
        sourceUrl: String?,
        anchor: View?,
        textSelection: String?,
        showChatSurface: () -> Unit,
    ) {
        // Every caller already gates on contextual mode, so this is a backstop. Falling back to
        // showChatSurface() would open the contextual sheet — the very thing the mode disables.
        if (!duckChatInternal.isDuckChatContextualModeEnabled()) return
        if (anchor == null) {
            showChatSurface()
            return
        }
        textSelection?.let { textSelectionRepository.add(sourceTabId, it, sourceUrl.orEmpty()) }
        val pageType = pageType(sourceUrl)
        if (hasChatInProgress(sourceTabId)) {
            // The sheet would reopen the existing chat for this tab, so skip the entry menu and open it directly.
            if (textSelection == null) duckChatPixels.reportContextualAddressBarMenuSkipped(pageType)
            showChatSurface()
            return
        }
        if (textSelectionRepository.selections(sourceTabId).value.isNotEmpty()) {
            showEntryDialog(anchor, sourceTabId, askAboutPage = false, showChatSurface)
            return
        }
        if (sourceUrl == null && !duckChatInternal.isContextualMenuAllChatsEnabled()) {
            // Nothing to ask about and no Chats entry, so a one-item menu would be worse than the
            // caller's own fallback (opening Duck.ai).
            showChatSurface()
            return
        }
        val serpQuery = sourceUrl
            ?.takeIf { duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(it) }
            ?.let { duckDuckGoUrlDetector.extractQuery(it) }
            ?.takeIf { it.isNotBlank() }
        showMenu(sourceTabId, anchor, sourceUrl, serpQuery, pageType, showChatSurface)
    }

    override fun askAboutPage(
        sourceTabId: String,
        anchor: View,
        showChatSurface: () -> Unit,
    ) {
        if (!duckChatInternal.isDuckChatContextualModeEnabled()) return
        textSelectionRepository.consume(sourceTabId)
        showEntryDialog(anchor, sourceTabId, askAboutPage = true, showChatSurface)
    }

    private fun pageType(sourceUrl: String?): DuckChatPixelPageType = when {
        sourceUrl.isNullOrBlank() -> DuckChatPixelPageType.NTP
        duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(sourceUrl) -> DuckChatPixelPageType.SERP
        else -> DuckChatPixelPageType.WEBSITE
    }

    private suspend fun hasChatInProgress(tabId: String): Boolean {
        if (contextualDataStore.getTabChatUrl(tabId).isNullOrBlank()) return false
        return shouldReuseStoredChatUrl(tabId)
    }

    private suspend fun shouldReuseStoredChatUrl(tabId: String): Boolean {
        val lastClosedTimestamp = contextualDataStore.getTabClosedTimestamp(tabId) ?: return true
        val timeoutMs = sessionTimeoutProvider.sessionTimeoutMillis()
        if (timeoutMs <= 0) return false
        return timeProvider.currentTimeMillis() - lastClosedTimestamp <= timeoutMs
    }

    override fun createChatSurface(tabId: String): Fragment {
        return DuckChatContextualWebViewFragment().apply {
            arguments = Bundle().apply {
                putString(DuckChatContextualWebViewFragment.KEY_DUCK_AI_CONTEXTUAL_TAB_ID, tabId)
            }
        }
    }

    private fun showMenu(
        sourceTabId: String,
        anchor: View,
        sourceUrl: String?,
        serpQuery: String?,
        pageType: DuckChatPixelPageType,
        onAskAboutPage: () -> Unit,
    ) {
        val activity = anchor.activity() ?: return
        val popup = PopupMenu(LayoutInflater.from(activity), R.layout.popup_contextual_chat_menu)
        val content = popup.contentView
        popup.onMenuItemClicked(content.findViewById(R.id.contextualChatMenuNewChat)) {
            duckChatPixels.reportContextualAddressBarMenuNewChatSelected(pageType)
            openNewChatTab(activity, sourceTabId, sourceUrl)
        }
        val askItem = content.findViewById<PopupMenuItemView>(R.id.contextualChatMenuAskAboutPage)
        if (sourceUrl == null) {
            // No page open (NTP or a blank tab), so there is nothing to ask about.
            askItem.gone()
        } else if (serpQuery != null) {
            askItem.setPrimaryText(activity.getString(R.string.duckChatContextualAskAboutSearch))
            popup.onMenuItemClicked(askItem) {
                duckChatPixels.reportContextualAddressBarMenuAskAboutSearchSelected()
                openSearchChatInSheet(sourceTabId, serpQuery, onAskAboutPage)
            }
        } else {
            popup.onMenuItemClicked(askItem) {
                duckChatPixels.reportContextualAddressBarMenuAskAboutPageSelected()
                textSelectionRepository.consume(sourceTabId)
                showEntryDialog(anchor, sourceTabId, askAboutPage = true, onAskAboutPage)
            }
        }
        if (duckChatInternal.isContextualMenuAllChatsEnabled()) {
            popup.onMenuItemClicked(content.findViewById(R.id.contextualChatMenuAllChats)) {
                duckChatPixels.reportContextualAddressBarMenuAllChatsSelected(pageType)
                globalActivityStarter.start(activity, DuckChatHistoryParams(DuckChatHistorySource.ADDRESS_BAR))
            }
        } else {
            content.findViewById<View>(R.id.contextualChatMenuAllChats).gone()
            content.findViewById<View>(R.id.contextualChatMenuAllChatsDivider).gone()
        }
        popup.showAnchoredView(activity, anchor.rootView, anchor)
        duckChatPixels.reportContextualAddressBarMenuShown(pageType)
    }

    private fun showEntryDialog(
        anchor: View,
        sourceTabId: String,
        askAboutPage: Boolean,
        onAskAboutPage: () -> Unit,
    ) {
        // Attach the dialog to the host fragment (the one owning the anchor) so it shares the host's
        // DuckChatContextualSharedViewModel — the same page-context plumbing the sheet uses.
        val hostFragment = runCatching { anchor.findFragment<Fragment>() }.getOrNull()
        val fragmentManager = hostFragment?.childFragmentManager
        if (fragmentManager == null || fragmentManager.isStateSaved) {
            // No fragment host to attach to; fall back to showing the sheet directly.
            onAskAboutPage()
            return
        }
        DuckChatContextualEntryDialog.newInstance(sourceTabId, askAboutPage)
            .show(fragmentManager, DuckChatContextualEntryDialog.TAG)
    }

    private fun openNewChatTab(activity: Activity, sourceTabId: String, sourceUrl: String?) {
        val url = duckChatInternal.getDuckChatUrl(query = "", autoPrompt = false)
        duckChatInternal.reportDuckChatEntry(DuckChatEntryPoint.ADDRESS_BAR_ICON, opensNewTab = sourceUrl != null, hasPrompt = false)
        browserNav.openInNewTab(activity, url, sourceTabId).also { activity.startActivity(it) }
    }

    private fun openSearchChatInSheet(
        sourceTabId: String,
        query: String,
        showChatSurface: () -> Unit,
    ) {
        // Park the search terms as the entry prompt (no page context — a SERP has none) so the sheet
        // opens straight into the chat and auto-submits them, mirroring the entry-dialog hand-off.
        contextualEntryPromptStore.store(
            ContextualEntryPrompt(
                tabId = sourceTabId,
                prompt = NativeInputPrompt(query, null, null, null, null, null),
                serializedPageContext = null,
            ),
        )
        showChatSurface()
    }

    private fun View.activity(): Activity? {
        var context = context
        while (context is ContextWrapper) {
            if (context is Activity) return context
            context = context.baseContext
        }
        return null
    }
}
