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

package com.duckduckgo.app.browser.menu

import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.app.browser.SSLErrorType.NONE
import com.duckduckgo.app.browser.WebViewErrorResponse.OMITTED
import com.duckduckgo.app.browser.omnibar.Omnibar
import com.duckduckgo.app.browser.viewstate.BrowserViewState
import com.duckduckgo.app.browser.viewstate.HighlightableButton
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.appbuildconfig.api.isInternalBuild
import com.duckduckgo.browser.ui.browsermenu.BrowserMenuViewState
import com.duckduckgo.browser.ui.browsermenu.PageContextHeaderState
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.downloads.api.NewDownloadState
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.settings.api.promo.SettingsPromoMenu
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import javax.inject.Inject

interface BrowserMenuViewStateFactory {
    fun create(
        omnibarViewMode: Omnibar.ViewMode,
        viewState: BrowserViewState,
        customTabsMode: Boolean,
        tabId: String,
        title: String?,
        shortUrl: String?,
        omnibarText: String?,
        serpLogoUrl: String? = null,
        siteUrl: String? = null,
    ): BrowserMenuViewState
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class RealBrowserMenuViewStateFactory @Inject constructor(
    private val duckAiFeatureState: DuckAiFeatureState,
    private val newDownloadState: NewDownloadState,
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector,
    private val appBuildConfig: AppBuildConfig,
    private val settingsPromoMenu: SettingsPromoMenu,
) : BrowserMenuViewStateFactory {
    override fun create(
        omnibarViewMode: Omnibar.ViewMode,
        viewState: BrowserViewState,
        customTabsMode: Boolean,
        tabId: String,
        title: String?,
        shortUrl: String?,
        omnibarText: String?,
        serpLogoUrl: String?,
        siteUrl: String?,
    ): BrowserMenuViewState {
        return if (customTabsMode) {
            createCustomTabsViewState(viewState, title, tabId, shortUrl, omnibarText, siteUrl)
        } else {
            when (omnibarViewMode) {
                Omnibar.ViewMode.NewTab -> createNewTabPageViewState(viewState)
                Omnibar.ViewMode.DuckAI -> createDuckAiViewState(viewState, title, tabId)
                Omnibar.ViewMode.Error -> createNewTabPageViewState(viewState)
                Omnibar.ViewMode.SSLWarning -> createNewTabPageViewState(viewState)
                Omnibar.ViewMode.MaliciousSiteWarning -> createNewTabPageViewState(viewState)
                else -> createBrowserViewState(viewState, title, tabId, shortUrl, omnibarText, serpLogoUrl, siteUrl)
            }
        }
    }

    private fun createCustomTabsViewState(
        browserViewState: BrowserViewState,
        title: String?,
        tabId: String,
        shortUrl: String?,
        omnibarText: String?,
        siteUrl: String?,
    ): BrowserMenuViewState.CustomTabs {
        return BrowserMenuViewState.CustomTabs(
            canGoBack = browserViewState.canGoBack,
            canGoForward = browserViewState.canGoForward,
            canSharePage = browserViewState.canSharePage,
            canChangeBrowsingMode = browserViewState.canChangeBrowsingMode,
            isDesktopBrowsingMode = browserViewState.isDesktopBrowsingMode,
            canChangePrivacyProtection = browserViewState.canChangePrivacyProtection,
            isPrivacyProtectionDisabled = browserViewState.isPrivacyProtectionDisabled,
            pageContextHeader = createBrowserHeaderContextState(browserViewState, title, tabId, shortUrl, omnibarText, siteUrl = siteUrl),
        )
    }

    private fun createNewTabPageViewState(
        browserViewState: BrowserViewState,
    ): BrowserMenuViewState.NewTabPage {
        return BrowserMenuViewState.NewTabPage(
            showDuckChatOption = browserViewState.showDuckChatOption,
            showDuckChatHistoryOption = browserViewState.showDuckChatHistoryOption,
            showDuckAiSection = duckAiFeatureState.showPopupMenuShortcut.value,
            showDuckChatVoiceOption = duckAiFeatureState.showVoiceChatEntry.value,
            vpnMenuState = browserViewState.vpnMenuState,
            isEmailSignedIn = browserViewState.isEmailSignedIn,
            showAutofill = browserViewState.showAutofill,
            showFireMenuItem = browserViewState.fireButton is HighlightableButton.Visible,
            newDownloadCount = newDownloadState.newDownloadCount(),
            showSettingsDot = settingsPromoMenu.showSettingsDot(),
            canGoForward = browserViewState.canGoForward,
            showInternalFeedback = appBuildConfig.isInternalBuild(),
        )
    }

    private fun createDuckAiViewState(
        browserViewState: BrowserViewState,
        title: String?,
        tabId: String,
    ): BrowserMenuViewState.DuckAi {
        return BrowserMenuViewState.DuckAi(
            canPrintPage = browserViewState.canPrintPage,
            showAutofill = browserViewState.showAutofill,
            newDownloadCount = newDownloadState.newDownloadCount(),
            showSettingsDot = settingsPromoMenu.showSettingsDot(),
            showDuckChatHistoryOption = browserViewState.showDuckChatHistoryOption,
            showDuckAiSection = duckAiFeatureState.showPopupMenuShortcut.value,
            showDuckChatVoiceOption = duckAiFeatureState.showVoiceChatEntry.value,
            vpnMenuState = browserViewState.vpnMenuState,
            pageContextHeader = PageContextHeaderState.DuckAi(title = title, tabId = tabId),
        )
    }

    private fun createBrowserViewState(
        browserViewState: BrowserViewState,
        title: String?,
        tabId: String,
        shortUrl: String?,
        omnibarText: String?,
        serpLogoUrl: String? = null,
        siteUrl: String? = null,
    ): BrowserMenuViewState.Browser {
        val isDuckDuckGoPage = siteUrl?.let { duckDuckGoUrlDetector.isDuckDuckGoUrl(it) } ?: false
        return BrowserMenuViewState.Browser(
            canGoBack = browserViewState.canGoBack,
            canGoForward = browserViewState.canGoForward,
            showDuckChatOption = browserViewState.showDuckChatOption,
            showDuckChatHistoryOption = browserViewState.showDuckChatHistoryOption,
            showDuckAiSection = duckAiFeatureState.showPopupMenuShortcut.value,
            showDuckChatVoiceOption = duckAiFeatureState.showVoiceChatEntry.value,
            canSharePage = browserViewState.canSharePage,
            showSelectDefaultBrowserMenuItem = browserViewState.showSelectDefaultBrowserMenuItem,
            canSaveSite = browserViewState.canSaveSite,
            isBookmark = browserViewState.bookmark != null,
            vpnMenuState = browserViewState.vpnMenuState,
            canFireproofSite = browserViewState.canFireproofSite,
            isFireproofWebsite = browserViewState.isFireproofWebsite,
            showFireMenuItem = browserViewState.fireButton is HighlightableButton.Visible,
            newDownloadCount = newDownloadState.newDownloadCount(),
            showSettingsDot = settingsPromoMenu.showSettingsDot(),
            isEmailSignedIn = browserViewState.isEmailSignedIn,
            canChangeBrowsingMode = browserViewState.canChangeBrowsingMode && browserViewState.currentPdfCachedUri == null,
            isDesktopBrowsingMode = browserViewState.isDesktopBrowsingMode,
            hasPreviousAppLink = browserViewState.previousAppLink != null,
            canFindInPage = browserViewState.canFindInPage && browserViewState.currentPdfCachedUri == null,
            addToHomeVisible = browserViewState.addToHomeVisible,
            addToHomeEnabled = browserViewState.addToHomeEnabled,
            canChangePrivacyProtection = browserViewState.canChangePrivacyProtection && !isDuckDuckGoPage,
            isPrivacyProtectionDisabled = browserViewState.isPrivacyProtectionDisabled,
            canReportSite = browserViewState.canReportSite && !isDuckDuckGoPage,
            showAutofill = browserViewState.showAutofill,
            isSSLError = browserViewState.sslError != NONE,
            canPrintPage = browserViewState.canPrintPage,
            showDownloadPdfMenuItem = browserViewState.currentPdfCachedUri != null,
            showInternalFeedback = appBuildConfig.isInternalBuild(),
            pageContextHeader = createBrowserHeaderContextState(browserViewState, title, tabId, shortUrl, omnibarText, serpLogoUrl, siteUrl),
        )
    }

    private fun createBrowserHeaderContextState(
        viewState: BrowserViewState,
        title: String?,
        tabId: String,
        shortUrl: String?,
        omnibarText: String?,
        serpLogoUrl: String? = null,
        siteUrl: String? = null,
    ): PageContextHeaderState {
        val isErrorMode = viewState.browserError != OMITTED
        return if (shortUrl != null) {
            if (isErrorMode) {
                PageContextHeaderState.Error(shortUrl)
            } else {
                PageContextHeaderState.Visible(
                    title = title,
                    shortUrl = shortUrl,
                    tabId = tabId,
                    serpLogoUrl = serpLogoUrl,
                    isDuckDuckGo = siteUrl?.let { duckDuckGoUrlDetector.isDuckDuckGoUrl(it) } ?: false,
                )
            }
        } else if (isErrorMode && omnibarText != null) {
            PageContextHeaderState.Error(omnibarText)
        } else {
            PageContextHeaderState.Hidden
        }
    }
}
