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

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.app.browser.SSLErrorType.NONE
import com.duckduckgo.app.browser.WebViewErrorResponse
import com.duckduckgo.app.browser.omnibar.Omnibar.ViewMode
import com.duckduckgo.app.browser.viewstate.BrowserViewState
import com.duckduckgo.app.browser.viewstate.HighlightableButton
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.appbuildconfig.api.BuildFlavor
import com.duckduckgo.browser.ui.browsermenu.BrowserMenuViewState
import com.duckduckgo.browser.ui.browsermenu.PageContextHeaderState
import com.duckduckgo.browser.ui.browsermenu.VpnMenuState
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.downloads.api.NewDownloadState
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.settings.api.promo.SettingsPromoMenu
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class RealBrowserMenuViewStateFactoryTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    @Suppress("unused")
    var instantTaskExecutorRule = InstantTaskExecutorRule()

    @Mock
    private var duckAiFeatureStateMock: DuckAiFeatureState = mock()
    private val popupMenuShortcutFlow = MutableStateFlow(false)
    private val voiceChatEntryFlow = MutableStateFlow(false)
    private val newDownloadState: NewDownloadState = mock()
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector = mock()
    private val appBuildConfig: AppBuildConfig = mock()
    private val settingsPromoMenu = object : SettingsPromoMenu {
        var settingsDot = false
        override fun showSettingsDot(): Boolean = settingsDot
        override fun onMenuOpened(mode: BrowserViewMode) = Unit
    }

    private lateinit var testee: RealBrowserMenuViewStateFactory

    @Before
    fun setup() {
        whenever(duckAiFeatureStateMock.showPopupMenuShortcut).thenReturn(popupMenuShortcutFlow)
        whenever(duckAiFeatureStateMock.showVoiceChatEntry).thenReturn(voiceChatEntryFlow)
        testee = RealBrowserMenuViewStateFactory(duckAiFeatureStateMock, newDownloadState, duckDuckGoUrlDetector, appBuildConfig, settingsPromoMenu)
    }

    @Test
    fun `when creating menu in custom tab mode we return the proper state`() = runTest {
        val browserViewState = BrowserViewState(
            canGoBack = false,
            canGoForward = false,
            canSharePage = true,
            canChangeBrowsingMode = true,
            isDesktopBrowsingMode = false,
            canChangePrivacyProtection = false,
            isPrivacyProtectionDisabled = false,
        )
        val omnibarViewMode = ViewMode.CustomTab(toolbarColor = 100, title = "example")

        val result = testee.create(
            omnibarViewMode = omnibarViewMode,
            viewState = browserViewState,
            customTabsMode = true,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )
        val viewState = result as BrowserMenuViewState.CustomTabs

        assertFalse(viewState.canGoBack)
        assertFalse(viewState.canGoForward)
        assertTrue(viewState.canSharePage)
        assertTrue(viewState.canChangeBrowsingMode)
        assertFalse(viewState.isDesktopBrowsingMode)
        assertFalse(viewState.canChangePrivacyProtection)
        assertFalse(viewState.isPrivacyProtectionDisabled)
    }

    @Test
    fun `when creating menu in duck ai mode we return the proper state`() = runTest {
        val browserViewState = BrowserViewState(
            canPrintPage = false,
            canReportSite = false,
            showAutofill = true,
        )

        val omnibarViewMode = ViewMode.DuckAI

        val result = testee.create(
            omnibarViewMode = omnibarViewMode,
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )
        val viewState = result as BrowserMenuViewState.DuckAi

        assertFalse(viewState.canPrintPage)
        assertFalse(viewState.canPrintPage)
        assertTrue(viewState.showAutofill)
    }

    @Test
    fun `when creating menu in duck ai mode then vpn menu state is passed through`() = runTest {
        val vpnMenuState = VpnMenuState.Subscribed(isVpnEnabled = true)
        val browserViewState = BrowserViewState(vpnMenuState = vpnMenuState)

        val result = testee.create(
            omnibarViewMode = ViewMode.DuckAI,
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )

        assertEquals(vpnMenuState, (result as BrowserMenuViewState.DuckAi).vpnMenuState)
    }

    @Test
    fun `when creating menu in error mode we return the proper state`() = runTest {
        val browserViewState = BrowserViewState(
            showDuckChatOption = true,
            vpnMenuState = VpnMenuState.Hidden,
            showAutofill = true,
        )

        val omnibarViewMode = ViewMode.Error

        val result = testee.create(
            omnibarViewMode = omnibarViewMode,
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )
        val viewState = result as BrowserMenuViewState.NewTabPage

        assertTrue(viewState.showDuckChatOption)
        assertTrue(viewState.showAutofill)
        assertTrue(viewState.vpnMenuState == VpnMenuState.Hidden)
    }

    @Test
    fun `when creating menu in ssl warning mode we return the proper state`() = runTest {
        val browserViewState = BrowserViewState(
            showDuckChatOption = true,
            vpnMenuState = VpnMenuState.Hidden,
            showAutofill = true,
        )

        val omnibarViewMode = ViewMode.SSLWarning

        val result = testee.create(
            omnibarViewMode = omnibarViewMode,
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )
        val viewState = result as BrowserMenuViewState.NewTabPage

        assertTrue(viewState.showDuckChatOption)
        assertTrue(viewState.showAutofill)
        assertTrue(viewState.vpnMenuState == VpnMenuState.Hidden)
    }

    @Test
    fun `when creating menu in new tab mode we return the proper state`() = runTest {
        val browserViewState = BrowserViewState(
            showDuckChatOption = true,
            vpnMenuState = VpnMenuState.Hidden,
            showAutofill = true,
        )

        val omnibarViewMode = ViewMode.NewTab

        val result = testee.create(
            omnibarViewMode = omnibarViewMode,
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )
        val viewState = result as BrowserMenuViewState.NewTabPage

        assertTrue(viewState.showDuckChatOption)
        assertTrue(viewState.showAutofill)
        assertTrue(viewState.vpnMenuState == VpnMenuState.Hidden)
    }

    @Test
    fun `when creating menu in new tab mode then fire menu item follows the fire button`() = runTest {
        val visible = testee.create(ViewMode.NewTab, BrowserViewState(fireButton = HighlightableButton.Visible()), false, "", null, null, null)
        val gone = testee.create(ViewMode.NewTab, BrowserViewState(fireButton = HighlightableButton.Gone), false, "", null, null, null)

        assertTrue((visible as BrowserMenuViewState.NewTabPage).showFireMenuItem)
        assertFalse((gone as BrowserMenuViewState.NewTabPage).showFireMenuItem)
    }

    @Test
    fun `when creating menu in malicious site mode we return the proper state`() = runTest {
        val browserViewState = BrowserViewState(
            showDuckChatOption = true,
            vpnMenuState = VpnMenuState.Hidden,
            showAutofill = true,
        )

        val omnibarViewMode = ViewMode.MaliciousSiteWarning

        val result = testee.create(
            omnibarViewMode = omnibarViewMode,
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )
        val viewState = result as BrowserMenuViewState.NewTabPage

        assertTrue(viewState.showDuckChatOption)
        assertTrue(viewState.showAutofill)
        assertTrue(viewState.vpnMenuState == VpnMenuState.Hidden)
    }

    @Test
    fun `when creating menu in browser mode with fullscreen disabled we return the proper state`() = runTest {
        val browserViewState = BrowserViewState(
            canGoBack = true,
            canGoForward = true,
            showDuckChatOption = true,
            canSharePage = true,
            showSelectDefaultBrowserMenuItem = false,
            canSaveSite = true,
            bookmark = null,
            canFireproofSite = true,
            isFireproofWebsite = true,
            isEmailSignedIn = true,
            canChangeBrowsingMode = true,
            isDesktopBrowsingMode = true,
            previousAppLink = null,
            canFindInPage = true,
            addToHomeVisible = true,
            addToHomeEnabled = true,
            canChangePrivacyProtection = true,
            isPrivacyProtectionDisabled = true,
            canReportSite = true,
            showAutofill = true,
            sslError = NONE,
            canPrintPage = true,
        )

        val initialUrl = "https://example.com/page"
        val omnibarViewMode = ViewMode.Browser(initialUrl)

        val result = testee.create(
            omnibarViewMode = omnibarViewMode,
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )
        val viewState = result as BrowserMenuViewState.Browser

        assertTrue(viewState.canGoBack)
        assertTrue(viewState.canGoForward)
        assertTrue(viewState.showDuckChatOption)
        assertTrue(viewState.canSharePage)
        assertFalse(viewState.showSelectDefaultBrowserMenuItem)
        assertTrue(viewState.canSaveSite)
        assertFalse(viewState.isBookmark)
        assertTrue(viewState.canFireproofSite)
        assertTrue(viewState.isFireproofWebsite)
        assertTrue(viewState.isEmailSignedIn)
        assertTrue(viewState.canChangeBrowsingMode)
        assertTrue(viewState.isDesktopBrowsingMode)
        assertFalse(viewState.hasPreviousAppLink)
        assertTrue(viewState.canFindInPage)
        assertTrue(viewState.addToHomeVisible)
        assertTrue(viewState.canChangePrivacyProtection)
        assertTrue(viewState.isPrivacyProtectionDisabled)
        assertTrue(viewState.canReportSite)
        assertTrue(viewState.showAutofill)
        assertFalse(viewState.isSSLError)
        assertTrue(viewState.canPrintPage)
    }

    @Test
    fun `when creating menu in browser mode with fullscreen eanbled we return the proper state`() = runTest {
        val browserViewState = BrowserViewState(
            canGoBack = true,
            canGoForward = true,
            showDuckChatOption = true,
            canSharePage = true,
            showSelectDefaultBrowserMenuItem = false,
            canSaveSite = true,
            bookmark = null,
            canFireproofSite = true,
            isFireproofWebsite = true,
            isEmailSignedIn = true,
            canChangeBrowsingMode = true,
            isDesktopBrowsingMode = true,
            previousAppLink = null,
            canFindInPage = true,
            addToHomeVisible = true,
            addToHomeEnabled = true,
            canChangePrivacyProtection = true,
            isPrivacyProtectionDisabled = true,
            canReportSite = true,
            showAutofill = true,
            sslError = NONE,
            canPrintPage = true,
        )

        val initialUrl = "https://example.com/page"
        val omnibarViewMode = ViewMode.Browser(initialUrl)

        val result = testee.create(
            omnibarViewMode = omnibarViewMode,
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )
        val viewState = result as BrowserMenuViewState.Browser

        assertTrue(viewState.canGoBack)
        assertTrue(viewState.canGoForward)
        assertTrue(viewState.showDuckChatOption)
        assertTrue(viewState.canSharePage)
        assertFalse(viewState.showSelectDefaultBrowserMenuItem)
        assertTrue(viewState.canSaveSite)
        assertFalse(viewState.isBookmark)
        assertTrue(viewState.canFireproofSite)
        assertTrue(viewState.isFireproofWebsite)
        assertTrue(viewState.isEmailSignedIn)
        assertTrue(viewState.canChangeBrowsingMode)
        assertTrue(viewState.isDesktopBrowsingMode)
        assertFalse(viewState.hasPreviousAppLink)
        assertTrue(viewState.canFindInPage)
        assertTrue(viewState.addToHomeVisible)
        assertTrue(viewState.canChangePrivacyProtection)
        assertTrue(viewState.isPrivacyProtectionDisabled)
        assertTrue(viewState.canReportSite)
        assertTrue(viewState.showAutofill)
        assertFalse(viewState.isSSLError)
        assertTrue(viewState.canPrintPage)
    }

    @Test
    fun `when popup menu shortcut is enabled then Duck ai section is shown across browser, new tab and duck ai modes`() = runTest {
        popupMenuShortcutFlow.emit(true)
        val browserViewState = BrowserViewState()

        val browser = testee.create(ViewMode.Browser("https://example.com"), browserViewState, false, "", null, null, null)
        val newTab = testee.create(ViewMode.NewTab, browserViewState, false, "", null, null, null)
        val duckAi = testee.create(ViewMode.DuckAI, browserViewState, false, "", null, null, null)

        assertTrue((browser as BrowserMenuViewState.Browser).showDuckAiSection)
        assertTrue((newTab as BrowserMenuViewState.NewTabPage).showDuckAiSection)
        assertTrue((duckAi as BrowserMenuViewState.DuckAi).showDuckAiSection)
    }

    @Test
    fun `when popup menu shortcut is disabled then Duck ai section is hidden`() = runTest {
        popupMenuShortcutFlow.emit(false)

        val result = testee.create(ViewMode.Browser("https://example.com"), BrowserViewState(), false, "", null, null, null)

        assertFalse((result as BrowserMenuViewState.Browser).showDuckAiSection)
    }

    @Test
    fun `when voice chat entry is enabled then voice chat option is shown across browser, new tab and duck ai modes`() = runTest {
        voiceChatEntryFlow.emit(true)
        val browserViewState = BrowserViewState()

        val browser = testee.create(ViewMode.Browser("https://example.com"), browserViewState, false, "", null, null, null)
        val newTab = testee.create(ViewMode.NewTab, browserViewState, false, "", null, null, null)
        val duckAi = testee.create(ViewMode.DuckAI, browserViewState, false, "", null, null, null)

        assertTrue((browser as BrowserMenuViewState.Browser).showDuckChatVoiceOption)
        assertTrue((newTab as BrowserMenuViewState.NewTabPage).showDuckChatVoiceOption)
        assertTrue((duckAi as BrowserMenuViewState.DuckAi).showDuckChatVoiceOption)
    }

    @Test
    fun `when chat history available then duck ai mode propagates showDuckChatHistoryOption`() = runTest {
        val result = testee.create(
            omnibarViewMode = ViewMode.DuckAI,
            viewState = BrowserViewState(showDuckChatHistoryOption = true),
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )

        assertTrue((result as BrowserMenuViewState.DuckAi).showDuckChatHistoryOption)
    }

    @Test
    fun `when an inline PDF is showing then canFindInPage is hidden even if the underlying state allows it`() = runTest {
        val browserViewState = BrowserViewState(
            canFindInPage = true,
            currentPdfCachedUri = mock(),
        )

        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://example.com/doc.pdf"),
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )

        assertFalse((result as BrowserMenuViewState.Browser).canFindInPage)
    }

    @Test
    fun `when no inline PDF is showing then canFindInPage propagates from the underlying state`() = runTest {
        val browserViewState = BrowserViewState(
            canFindInPage = true,
            currentPdfCachedUri = null,
        )

        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://example.com/page"),
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )

        assertTrue((result as BrowserMenuViewState.Browser).canFindInPage)
    }

    @Test
    fun `when an inline PDF is showing then canChangeBrowsingMode is hidden even if the underlying state allows it`() = runTest {
        val browserViewState = BrowserViewState(
            canChangeBrowsingMode = true,
            currentPdfCachedUri = mock(),
        )

        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://example.com/doc.pdf"),
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )

        assertFalse((result as BrowserMenuViewState.Browser).canChangeBrowsingMode)
    }

    @Test
    fun `when no inline PDF is showing then canChangeBrowsingMode propagates from the underlying state`() = runTest {
        val browserViewState = BrowserViewState(
            canChangeBrowsingMode = true,
            currentPdfCachedUri = null,
        )

        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://example.com/page"),
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )

        assertTrue((result as BrowserMenuViewState.Browser).canChangeBrowsingMode)
    }

    @Test
    fun `when site has url and title then page context header is Visible`() = runTest {
        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://www.example.com/"),
            viewState = BrowserViewState(),
            customTabsMode = false,
            tabId = "TAB_ID",
            title = "Example Site",
            shortUrl = "example.com",
            omnibarText = null,
        )
        val header = (result as BrowserMenuViewState.Browser).pageContextHeader

        assertTrue(header is PageContextHeaderState.Visible)
        val visible = header as PageContextHeaderState.Visible
        assertEquals("TAB_ID", visible.tabId)
        assertEquals("example.com", visible.shortUrl)
        assertEquals("Example Site", visible.title)
        assertNull(visible.serpLogoUrl)
    }

    @Test
    fun `when serpLogoUrl is provided then page context header contains it`() = runTest {
        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://www.example.com/"),
            viewState = BrowserViewState(),
            customTabsMode = false,
            tabId = "TAB_ID",
            title = "Example Site",
            shortUrl = "example.com",
            omnibarText = null,
            serpLogoUrl = "https://duckduckgo.com/logo.png",
        )
        val header = (result as BrowserMenuViewState.Browser).pageContextHeader

        assertTrue(header is PageContextHeaderState.Visible)
        val visible = header as PageContextHeaderState.Visible
        assertEquals("https://duckduckgo.com/logo.png", visible.serpLogoUrl)
    }

    @Test
    fun `when site has url and null title then page context header is Visible with null title`() = runTest {
        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://www.example.com/"),
            viewState = BrowserViewState(),
            customTabsMode = false,
            tabId = "TAB_ID",
            title = null,
            shortUrl = "example.com",
            omnibarText = null,
        )
        val header = (result as BrowserMenuViewState.Browser).pageContextHeader

        assertTrue(header is PageContextHeaderState.Visible)
        assertNull((header as PageContextHeaderState.Visible).title)
    }

    @Test
    fun `when no site then page context header is Hidden`() = runTest {
        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://www.example.com/"),
            viewState = BrowserViewState(),
            customTabsMode = false,
            tabId = "TAB_ID",
            title = null,
            shortUrl = null,
            omnibarText = null,
        )
        val header = (result as BrowserMenuViewState.Browser).pageContextHeader

        assertEquals(PageContextHeaderState.Hidden, header)
    }

    @Test
    fun `when site is duck ai url then page context header is DuckAi`() = runTest {
        val result = testee.create(
            omnibarViewMode = ViewMode.DuckAI,
            viewState = BrowserViewState(),
            customTabsMode = false,
            tabId = "TAB_ID",
            title = "Duck.ai Chat",
            shortUrl = null,
            omnibarText = null,
        )
        val header = (result as BrowserMenuViewState.DuckAi).pageContextHeader

        assertTrue(header is PageContextHeaderState.DuckAi)
        assertEquals("TAB_ID", (header as PageContextHeaderState.DuckAi).tabId)
    }

    @Test
    fun `when site has error then page context header is Error`() = runTest {
        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://www.example.com/"),
            viewState = BrowserViewState(browserError = WebViewErrorResponse.BAD_URL),
            customTabsMode = false,
            tabId = "TAB_ID",
            title = null,
            shortUrl = "example.com",
            omnibarText = null,
        )
        val header = (result as BrowserMenuViewState.Browser).pageContextHeader

        assertTrue(header is PageContextHeaderState.Error)
        assertEquals("example.com", (header as PageContextHeaderState.Error).shortUrl)
    }

    @Test
    fun `when browser page is a duckduckgo search results page then privacy protection and report site items are hidden`() = runTest {
        val serpUrl = "https://duckduckgo.com/?q=cats"
        whenever(duckDuckGoUrlDetector.isDuckDuckGoUrl(serpUrl)).thenReturn(true)
        val browserViewState = BrowserViewState(
            canChangePrivacyProtection = true,
            isPrivacyProtectionDisabled = false,
            canReportSite = true,
        )

        val result = testee.create(
            omnibarViewMode = ViewMode.Browser(serpUrl),
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
            siteUrl = serpUrl,
        )
        val viewState = result as BrowserMenuViewState.Browser

        assertFalse(viewState.canChangePrivacyProtection)
        assertFalse(viewState.canReportSite)
    }

    @Test
    fun `when browser page is a non-search duckduckgo page then privacy protection and report site items are hidden`() = runTest {
        val ddgUrl = "https://duckduckgo.com/about"
        whenever(duckDuckGoUrlDetector.isDuckDuckGoUrl(ddgUrl)).thenReturn(true)
        val browserViewState = BrowserViewState(
            canChangePrivacyProtection = true,
            isPrivacyProtectionDisabled = false,
            canReportSite = true,
        )

        val result = testee.create(
            omnibarViewMode = ViewMode.Browser(ddgUrl),
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
            siteUrl = ddgUrl,
        )
        val viewState = result as BrowserMenuViewState.Browser

        assertFalse(viewState.canChangePrivacyProtection)
        assertFalse(viewState.canReportSite)
    }

    @Test
    fun `when browser page is not a duckduckgo page then privacy protection and report site items propagate`() = runTest {
        val siteUrl = "https://example.com/page"
        whenever(duckDuckGoUrlDetector.isDuckDuckGoUrl(siteUrl)).thenReturn(false)
        val browserViewState = BrowserViewState(
            canChangePrivacyProtection = true,
            isPrivacyProtectionDisabled = false,
            canReportSite = true,
        )

        val result = testee.create(
            omnibarViewMode = ViewMode.Browser(siteUrl),
            viewState = browserViewState,
            customTabsMode = false,
            tabId = "",
            title = null,
            shortUrl = null,
            omnibarText = null,
            siteUrl = siteUrl,
        )
        val viewState = result as BrowserMenuViewState.Browser

        assertTrue(viewState.canChangePrivacyProtection)
        assertTrue(viewState.canReportSite)
    }

    @Test
    fun `when error with no site but omnibarText then page context header is Error with omnibarText`() = runTest {
        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://broken-site.com/"),
            viewState = BrowserViewState(browserError = WebViewErrorResponse.BAD_URL),
            customTabsMode = false,
            tabId = "TAB_ID",
            title = null,
            shortUrl = null,
            omnibarText = "broken-site.com",
        )
        val header = (result as BrowserMenuViewState.Browser).pageContextHeader

        assertTrue(header is PageContextHeaderState.Error)
        assertEquals("broken-site.com", (header as PageContextHeaderState.Error).shortUrl)
    }

    @Test
    fun `when there are new downloads then the menu carries their count`() = runTest {
        whenever(newDownloadState.newDownloadCount()).thenReturn(3)

        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://example.com"),
            viewState = BrowserViewState(),
            customTabsMode = false,
            tabId = "tabId",
            title = "title",
            shortUrl = "example.com",
            omnibarText = "https://example.com",
        )

        assertEquals(3, (result as BrowserMenuViewState.Browser).newDownloadCount)
    }

    @Test
    fun `when there are no new downloads then the menu count is zero`() = runTest {
        whenever(newDownloadState.newDownloadCount()).thenReturn(0)

        val result = testee.create(
            omnibarViewMode = ViewMode.Browser("https://example.com"),
            viewState = BrowserViewState(),
            customTabsMode = false,
            tabId = "tabId",
            title = "title",
            shortUrl = "example.com",
            omnibarText = "https://example.com",
        )

        assertEquals(0, (result as BrowserMenuViewState.Browser).newDownloadCount)
    }

    @Test
    fun `when internal build then browser menu shows internal feedback`() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(BuildFlavor.INTERNAL)

        assertTrue((createMenu(ViewMode.Browser("https://example.com")) as BrowserMenuViewState.Browser).showInternalFeedback)
    }

    @Test
    fun `when not internal build then browser menu hides internal feedback`() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(BuildFlavor.PLAY)

        assertFalse((createMenu(ViewMode.Browser("https://example.com")) as BrowserMenuViewState.Browser).showInternalFeedback)
    }

    @Test
    fun `when internal build then new tab page menu shows internal feedback`() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(BuildFlavor.INTERNAL)

        assertTrue((createMenu(ViewMode.NewTab) as BrowserMenuViewState.NewTabPage).showInternalFeedback)
    }

    @Test
    fun `when not internal build then new tab page menu hides internal feedback`() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(BuildFlavor.PLAY)

        assertFalse((createMenu(ViewMode.NewTab) as BrowserMenuViewState.NewTabPage).showInternalFeedback)
    }

    @Test
    fun `when the settings promo shows its settings dot then browser, new tab and duck ai menus carry it`() = runTest {
        settingsPromoMenu.settingsDot = true

        assertTrue((createMenu(ViewMode.Browser("https://example.com")) as BrowserMenuViewState.Browser).showSettingsDot)
        assertTrue((createMenu(ViewMode.NewTab) as BrowserMenuViewState.NewTabPage).showSettingsDot)
        assertTrue((createMenu(ViewMode.DuckAI) as BrowserMenuViewState.DuckAi).showSettingsDot)
    }

    @Test
    fun `when the settings promo hides its settings dot then no menu carries it`() = runTest {
        settingsPromoMenu.settingsDot = false

        assertFalse((createMenu(ViewMode.Browser("https://example.com")) as BrowserMenuViewState.Browser).showSettingsDot)
        assertFalse((createMenu(ViewMode.NewTab) as BrowserMenuViewState.NewTabPage).showSettingsDot)
        assertFalse((createMenu(ViewMode.DuckAI) as BrowserMenuViewState.DuckAi).showSettingsDot)
    }

    private fun createMenu(omnibarViewMode: ViewMode): BrowserMenuViewState = testee.create(
        omnibarViewMode = omnibarViewMode,
        viewState = BrowserViewState(),
        customTabsMode = false,
        tabId = "tabId",
        title = "title",
        shortUrl = "example.com",
        omnibarText = "https://example.com",
    )
}
