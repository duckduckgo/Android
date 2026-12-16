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

package com.duckduckgo.duckchat.impl.responseready

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserMode.FIRE
import com.duckduckgo.browsermode.api.BrowserMode.REGULAR
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.store.impl.DuckAiChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class ResponseReadyTapHandlerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val launcherIntent = Intent("launcher")
    private val existingTabIntent = Intent("existing")
    private val newTabIntent = Intent("new")
    private val packageManager: PackageManager = mock()
    private val context: Context = mock()
    private val tabRepository: TabRepository = mock()
    private val chatStore: DuckAiChatStore = mock()
    private val fireTabRepository: TabRepository = mock()
    private val fireChatStore: DuckAiChatStore = mock()
    private val browserNav: BrowserNav = mock()
    private val duckChat: DuckChatInternal = mock {
        on { isDuckChatUrl(any()) } doAnswer { it.getArgument<Uri>(0).host == "duck.ai" }
    }
    private val pixels: DuckChatPixels = mock()

    private val testee = ResponseReadyTapHandler(
        tabRepository,
        fireTabRepository,
        chatStore,
        fireChatStore,
        browserNav,
        duckChat,
        pixels,
        coroutineRule.testDispatcherProvider,
    )

    @Before
    fun setUp() = runTest {
        whenever(context.packageName).thenReturn(PACKAGE_NAME)
        whenever(context.packageManager).thenReturn(packageManager)
        whenever(packageManager.getLaunchIntentForPackage(PACKAGE_NAME)).thenReturn(launcherIntent)
        whenever(browserNav.openExistingTab(context, TAB_ID)).thenReturn(existingTabIntent)
        whenever(duckChat.buildChatUrlWithoutAttribution(CHAT_ID)).thenReturn(CHAT_URL)
        whenever(browserNav.openInNewTab(context, CHAT_URL, mode = REGULAR)).thenReturn(newTabIntent)
        whenever(browserNav.openInNewTab(context, CHAT_URL, mode = FIRE)).thenReturn(newTabIntent)
    }

    @Test
    fun `when tab still shows the chat then opens the existing tab and reports it`() = runTest {
        givenTab(url = chatUrl(CHAT_ID))
        givenChatExists()

        assertSame(existingTabIntent, testee.destinationIntent(context, tap()))
        verify(pixels).reportResponseReadyNotificationTapped()
    }

    @Test
    fun `when tab showing the chat is being closed then opens a new tab`() = runTest {
        givenTab(url = chatUrl(CHAT_ID), deletable = true)
        givenChatExists()

        assertSame(newTabIntent, testee.destinationIntent(context, tap()))
    }

    @Test
    fun `when tab shows another chat then opens a new tab`() = runTest {
        givenTab(url = chatUrl("other-chat"))
        givenChatExists()

        assertSame(newTabIntent, testee.destinationIntent(context, tap()))
    }

    @Test
    fun `when tab shows a new chat with no ID then opens a new tab`() = runTest {
        givenTab(url = "https://duck.ai/chat?duckai=5")
        givenChatExists()

        assertSame(newTabIntent, testee.destinationIntent(context, tap()))
    }

    @Test
    fun `when tab navigated away from Duck AI then opens a new tab`() = runTest {
        givenTab(url = "https://example.com/?chatID=$CHAT_ID")
        givenChatExists()

        assertSame(newTabIntent, testee.destinationIntent(context, tap()))
    }

    @Test
    fun `when tab is gone then opens a new tab and reports it`() = runTest {
        givenChatExists()

        assertSame(newTabIntent, testee.destinationIntent(context, tap()))
        verify(pixels).reportResponseReadyNotificationTapped()
    }

    @Test
    fun `when chat is gone then opens the app and reports it`() = runTest {
        assertSame(launcherIntent, testee.destinationIntent(context, tap()))
        verify(pixels).reportResponseReadyNotificationTapped()
        verifyNoInteractions(browserNav)
    }

    @Test
    fun `when chat is gone but tab still shows it then opens the existing tab`() = runTest {
        givenTab(url = chatUrl(CHAT_ID))

        assertSame(existingTabIntent, testee.destinationIntent(context, tap()))
    }

    @Test
    fun `when Fire tab still shows the chat then opens the existing tab`() = runTest {
        whenever(fireTabRepository.getTab(TAB_ID)).thenReturn(TabEntity(tabId = TAB_ID, url = chatUrl(CHAT_ID)))

        assertSame(existingTabIntent, testee.destinationIntent(context, tap(FIRE.name)))
    }

    @Test
    fun `when Fire chat is no longer in the tab then opens it in a new Fire tab`() = runTest {
        whenever(fireChatStore.getChatById(CHAT_ID)).thenReturn(chat())

        assertSame(newTabIntent, testee.destinationIntent(context, tap(FIRE.name)))
        verify(browserNav).openInNewTab(context, CHAT_URL, mode = FIRE)
    }

    @Test
    fun `when Fire chat exists only in Regular mode then opens the app`() = runTest {
        givenChatExists()

        assertSame(launcherIntent, testee.destinationIntent(context, tap(FIRE.name)))
    }

    @Test
    fun `when tap has no tab ID then opens the chat in a new tab`() = runTest {
        givenChatExists()

        assertSame(newTabIntent, testee.destinationIntent(context, tap().apply { removeExtra(ResponseReadyTapActivity.TAB_ID_EXTRA) }))
        verify(pixels).reportResponseReadyNotificationTapped()
    }

    @Test
    fun `when tap carries an unknown mode then opens the app without routing and reports it`() = runTest {
        val destination = testee.destinationIntent(context, tap(browserMode = "UNKNOWN"))

        assertSame(launcherIntent, destination)
        verify(pixels).reportResponseReadyNotificationTapped()
        verifyNoInteractions(tabRepository, fireTabRepository, browserNav)
    }

    private suspend fun givenTab(url: String?, deletable: Boolean = false) {
        whenever(tabRepository.getTab(TAB_ID)).thenReturn(TabEntity(tabId = TAB_ID, url = url, deletable = deletable))
    }

    private suspend fun givenChatExists() {
        whenever(chatStore.getChatById(CHAT_ID)).thenReturn(chat())
    }

    private fun chat() = DuckAiChat(chatId = CHAT_ID, title = "", model = "", lastEdit = "", pinned = false)

    private fun chatUrl(chatId: String) = "https://duck.ai/chat?chatID=$chatId&duckai=5"

    private fun tap(browserMode: String = REGULAR.name): Intent =
        ResponseReadyTapActivity.intent(context, TAB_ID, CHAT_ID, BrowserMode.REGULAR, tag = "tag")
            .putExtra(ResponseReadyTapActivity.BROWSER_MODE_EXTRA, browserMode)

    private companion object {
        const val PACKAGE_NAME = "com.duckduckgo.test"
        const val TAB_ID = "tab"
        const val CHAT_ID = "chat"
        const val CHAT_URL = "https://duck.ai/?chatID=chat"
    }
}
