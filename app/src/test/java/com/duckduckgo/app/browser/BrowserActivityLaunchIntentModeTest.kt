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

import android.content.Intent
import android.view.View
import android.view.Window
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager2.widget.ViewPager2
import com.duckduckgo.app.browser.mode.ExternalUrl
import com.duckduckgo.app.browser.navigation.AppBrowserNav
import com.duckduckgo.app.browser.tabs.TabManager
import com.duckduckgo.app.browser.tabs.adapter.TabPagerAdapter
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionCoordinator
import com.duckduckgo.app.pixels.BrowserModeSwitchSource
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserMode.FIRE
import com.duckduckgo.browsermode.api.BrowserMode.REGULAR
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.DuckAiEntryCallback
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyBlocking
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/**
 * Runs BrowserActivity's real launch intent handling on a partial mock, as BrowserActivityNewTabTransitionTest does, to check which
 * browser mode an intent's tab opens in.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [28])
class BrowserActivityLaunchIntentModeTest {
    @get:Rule val coroutineRule = CoroutineTestRule()

    private val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
    private val host = controller.get()
    private val browser: BrowserActivity = mock(defaultAnswer = CALLS_REAL_METHODS)
    private val viewModel: BrowserViewModel = mock()
    private val tabManager: TabManager = mock {
        onBlocking { openNewTab(anyOrNull(), anyOrNull(), any()) } doReturn ADDED
    }
    private val tabRepositories = BrowserMode.entries.associateWith { mock<TabRepository>() }
    private val nav = AppBrowserNav(
        object : BrowserModeDataProvider<TabRepository> {
            override fun forMode(mode: BrowserMode) = tabRepositories.getValue(mode)
        },
    )
    private val duckAiEntryCallback: DuckAiEntryCallback = mock()
    private val coordinator: NewTabTransitionCoordinator = mock()
    private val adapter: TabPagerAdapter = mock {
        on { getTabIdAtPosition(any()) } doReturn SHOWN
    }

    init {
        doReturn(host.lifecycle).whenever(browser).lifecycle
        doReturn(mock<Window> { on { decorView } doReturn View(host) }).whenever(browser).window
        doReturn(mock<FragmentManager>()).whenever(browser).supportFragmentManager
        browser.swipingTabsFeature = mock { on { isEnabled } doReturn true }
        browser.tabManager = tabManager
        browser.duckAiEntryCallback = lazyOf(duckAiEntryCallback)
        browser.emailProtectionLinkVerifier = mock()
        browser.syncUrlIdentifier = mock()
        browser.duckChat = mock()
        browser.currentBrowserMode = REGULAR
        setField("viewModel\$delegate", lazyOf(viewModel))
        setField("newTabTransitionCoordinator\$delegate", lazyOf(coordinator))
        setField("externalLaunchTabIds", mutableSetOf<String>())
        setField("tabPager\$delegate", lazyOf(ViewPager2(host)))
        setField("tabPagerAdapter\$delegate", lazyOf(adapter))
    }

    @After
    fun tearDown() {
        if (host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) controller.pause()
        if (host.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) controller.stop()
        controller.destroy()
    }

    @Test
    fun `when existing tab is in current mode then it is selected without mode switch`() {
        givenTabIn(REGULAR)
        givenTabStillExists(true)

        launch(openExistingTab())

        verifyBlocking(tabManager) { switchToTab(TAB) }
        verify(viewModel, never()).switchToMode(any(), any())
        verify(duckAiEntryCallback).onLaunchIntentHandled()
    }

    @Test
    fun `when existing tab is in other mode then mode switches and intent waits for the recreated browser`() {
        givenTabIn(FIRE)
        whenever(viewModel.switchToMode(FIRE, BrowserModeSwitchSource.OPEN_TAB)).thenReturn(true)

        val intent = openExistingTab()

        launch(intent)

        verify(viewModel).switchToMode(FIRE, BrowserModeSwitchSource.OPEN_TAB)
        assertEquals(PendingModeSwitch(FIRE, PendingAction.ProcessIntent(intent), BrowserModeSwitchSource.OPEN_TAB), getField("pendingModeSwitch"))
        verifyBlocking(tabManager, never()) { switchToTab(any()) }
        verify(duckAiEntryCallback, never()).onLaunchIntentHandled()
    }

    @Test
    fun `when existing tab was deleted before the intent is handled then its URL opens in a new tab`() {
        givenTabIn(REGULAR)
        givenTabStillExists(false)
        givenFirstFrameHeldForIntent()

        launch(openExistingTab())

        verifyBlocking(tabManager) { openNewTab(URL, null, true) }
        verifyBlocking(tabManager, never()) { switchToTab(any()) }
        assertEquals("Landed(tabId=$ADDED)", getField("intentLanding").toString())
    }

    @Test
    fun `when no mode has the existing tab then nothing opens and intent is handled`() {
        givenTabIn(null)
        givenFirstFrameHeldForIntent()

        launch(openExistingTab())

        assertFirstFrameReleasedOnShownTab()

        verifyBlocking(tabManager, never()) { switchToTab(any()) }
        verifyBlocking(tabManager, never()) { openNewTab(anyOrNull(), anyOrNull(), any()) }
        verify(viewModel, never()).switchToMode(any(), any())
        verify(duckAiEntryCallback).onLaunchIntentHandled()
    }

    @Test
    fun `when existing tab is in an unavailable mode then nothing opens and intent is handled`() {
        givenTabIn(FIRE)
        whenever(viewModel.switchToMode(FIRE, BrowserModeSwitchSource.OPEN_TAB)).thenReturn(false)

        launch(openExistingTab())

        verifyBlocking(tabManager, never()) { switchToTab(any()) }
        verify(duckAiEntryCallback).onLaunchIntentHandled()
    }

    @Test
    fun `when new tab targets other mode then mode switches before the tab opens`() {
        browser.currentBrowserMode = FIRE
        whenever(viewModel.switchToMode(REGULAR, BrowserModeSwitchSource.OPEN_TAB)).thenReturn(true)

        launch(nav.openInNewTab(host, URL, mode = REGULAR))

        verify(viewModel).switchToMode(REGULAR, BrowserModeSwitchSource.OPEN_TAB)
        verifyBlocking(tabManager, never()) { openNewTab(anyOrNull(), anyOrNull(), any()) }
    }

    @Test
    fun `when new tab targets current mode then tab opens without mode switch`() {
        launch(nav.openInNewTab(host, URL, mode = REGULAR))

        verify(viewModel, never()).switchToMode(any(), any())
        verifyBlocking(tabManager) { openNewTab(anyOrNull(), anyOrNull(), any()) }
    }

    @Test
    fun `when new tab targets an unavailable mode then no tab opens and intent is handled`() {
        whenever(viewModel.switchToMode(FIRE, BrowserModeSwitchSource.OPEN_TAB)).thenReturn(false)
        givenFirstFrameHeldForIntent()

        launch(nav.openInNewTab(host, URL, mode = FIRE))

        assertFirstFrameReleasedOnShownTab()

        verifyBlocking(tabManager, never()) { openNewTab(anyOrNull(), anyOrNull(), any()) }
        verify(duckAiEntryCallback).onLaunchIntentHandled()
    }

    @Test
    fun `when new tab has no target mode then tab opens in current mode`() {
        browser.currentBrowserMode = FIRE

        launch(nav.openInNewTab(host, URL))

        verify(viewModel, never()).switchToMode(any(), any())
        verifyBlocking(tabManager) { openNewTab(anyOrNull(), anyOrNull(), any()) }
    }

    @Test
    fun `when Regular mode is required and switch is rejected then intent still runs in current mode`() {
        browser.currentBrowserMode = FIRE
        whenever(viewModel.switchToMode(REGULAR, BrowserModeSwitchSource.EXTERNAL_LAUNCH)).thenReturn(false)

        launch(BrowserActivity.intent(host, ExternalUrl, queryExtra = URL, interstitialScreen = true))

        verifyBlocking(tabManager) { openNewTab(anyOrNull(), anyOrNull(), any()) }
    }

    @Test
    fun `when restarted before an existing Regular tab is opened then its URL opens after the restart`() {
        givenTabIn(REGULAR)

        assertEquals(URL, BrowserActivity.restartQuery(openExistingTab()))
    }

    @Test
    fun `when restarted before a new Regular tab is opened then its URL opens after the restart`() {
        assertEquals(URL, BrowserActivity.restartQuery(nav.openInNewTab(host, URL, mode = REGULAR)))
    }

    @Test
    fun `when restarted before a Fire tab is opened then nothing opens after the restart`() {
        givenTabIn(FIRE)

        assertNull(BrowserActivity.restartQuery(openExistingTab()))
        assertNull(BrowserActivity.restartQuery(nav.openInNewTab(host, URL, mode = FIRE)))
    }

    @Test
    fun `when replayed intent targets a mode that is rejected then no tab opens and intent is handled`() {
        val intent = nav.openInNewTab(host, URL, mode = FIRE)
        whenever(viewModel.switchToMode(FIRE, BrowserModeSwitchSource.OPEN_TAB)).thenReturn(false)

        replay(PendingModeSwitch(FIRE, PendingAction.ProcessIntent(intent), BrowserModeSwitchSource.OPEN_TAB), intent)

        verifyBlocking(tabManager, never()) { openNewTab(anyOrNull(), anyOrNull(), any()) }
        verify(duckAiEntryCallback).onLaunchIntentHandled()
    }

    @Test
    fun `when replayed intent requires Regular mode and switch is rejected then intent still runs in current mode`() {
        browser.currentBrowserMode = FIRE
        val intent = BrowserActivity.intent(host, ExternalUrl, queryExtra = URL, interstitialScreen = true)
        whenever(viewModel.switchToMode(REGULAR, BrowserModeSwitchSource.EXTERNAL_LAUNCH)).thenReturn(false)

        replay(PendingModeSwitch(REGULAR, PendingAction.ProcessIntent(intent), BrowserModeSwitchSource.EXTERNAL_LAUNCH), intent)

        verifyBlocking(tabManager) { openNewTab(anyOrNull(), anyOrNull(), any()) }
    }

    private fun givenTabIn(mode: BrowserMode?) {
        mode?.let { tabRepositories.getValue(it).stub { onBlocking { getTab(TAB) } doReturn TabEntity(tabId = TAB, url = URL) } }
    }

    private fun givenTabStillExists(exists: Boolean) {
        viewModel.stub { onBlocking { hasTab(TAB) } doReturn exists }
    }

    // onNewIntent sets this while the first frame waits for the intent's tab.
    private fun givenFirstFrameHeldForIntent() {
        val processing = Class.forName("com.duckduckgo.app.browser.BrowserActivity\$IntentLanding\$Processing")
        setField("intentLanding", processing.getField("INSTANCE").get(null))
    }

    private fun assertFirstFrameReleasedOnShownTab() {
        assertEquals("Landed(tabId=$SHOWN)", getField("intentLanding").toString())
    }

    private fun openExistingTab(): Intent = runBlocking { nav.openExistingTab(host, TAB) }

    private fun launch(intent: Intent) {
        doReturn(intent).whenever(browser).intent
        BrowserActivity::class.java.getDeclaredMethod("launchNewSearchOrQuery", Intent::class.java).apply { isAccessible = true }
            .invoke(browser, intent)
    }

    private fun replay(pending: PendingModeSwitch, intent: Intent) {
        doReturn(intent).whenever(browser).intent
        BrowserActivity::class.java.getDeclaredMethod(
            "switchModeThen",
            BrowserMode::class.java,
            PendingAction::class.java,
            BrowserModeSwitchSource::class.java,
            Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }
            .invoke(browser, pending.targetMode, pending.action, pending.source, false)
    }

    private fun setField(name: String, value: Any?) {
        BrowserActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.set(browser, value)
    }

    private fun getField(name: String): Any? =
        BrowserActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.get(browser)

    private companion object {
        const val SHOWN = "shown"
        const val TAB = "tab"
        const val ADDED = "added"
        const val URL = "https://example.com"
    }
}
