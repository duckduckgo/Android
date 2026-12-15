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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.browsermode.api.BrowserMode.FIRE
import com.duckduckgo.browsermode.api.BrowserMode.REGULAR
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyTapDestination.CHAT_MISSING
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyTapDestination.EXISTING_TAB
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyTapDestination.NEW_TAB
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class ResponseReadyTapHandlerTest {

    private val launcherIntent = Intent("launcher")
    private val packageManager: PackageManager = mock()
    private val context: Context = mock()
    private val router: ResponseReadyTapRouter = mock()
    private val browserNav: BrowserNav = mock()
    private val duckChat: DuckChatInternal = mock()
    private val pixels: DuckChatPixels = mock()

    private val testee = ResponseReadyTapHandler(router, browserNav, duckChat, pixels)

    @Before
    fun setUp() {
        whenever(context.packageName).thenReturn(PACKAGE_NAME)
        whenever(context.packageManager).thenReturn(packageManager)
        whenever(packageManager.getLaunchIntentForPackage(PACKAGE_NAME)).thenReturn(launcherIntent)
    }

    @Test
    fun whenTabStillShowsTheChatThenOpensTheExistingTabAndReportsIt() = runTest {
        val existingTabIntent = Intent("existing")
        whenever(router.destination(TAB_ID, CHAT_ID, REGULAR)).thenReturn(EXISTING_TAB)
        whenever(browserNav.openExistingTab(context, TAB_ID)).thenReturn(existingTabIntent)

        assertSame(existingTabIntent, testee.destinationIntent(context, tap()))
        verify(pixels).reportResponseReadyNotificationTapped(EXISTING_TAB)
    }

    @Test
    fun whenChatIsNoLongerInTheTabThenOpensItInANewTabInTheNotificationsModeAndReportsIt() = runTest {
        val newTabIntent = Intent("new")
        whenever(router.destination(TAB_ID, CHAT_ID, FIRE)).thenReturn(NEW_TAB)
        whenever(duckChat.buildChatUrlWithoutAttribution(CHAT_ID)).thenReturn(CHAT_URL)
        whenever(browserNav.openInNewTab(context, CHAT_URL, mode = FIRE)).thenReturn(newTabIntent)

        assertSame(newTabIntent, testee.destinationIntent(context, tap(browserMode = FIRE.name)))
        verify(pixels).reportResponseReadyNotificationTapped(NEW_TAB)
    }

    @Test
    fun whenChatIsMissingThenOpensTheAppAndReportsIt() = runTest {
        whenever(router.destination(TAB_ID, CHAT_ID, REGULAR)).thenReturn(CHAT_MISSING)

        assertSame(launcherIntent, testee.destinationIntent(context, tap()))
        verify(pixels).reportResponseReadyNotificationTapped(CHAT_MISSING)
        verifyNoInteractions(browserNav)
    }

    @Test
    fun whenTapCarriesAnUnknownModeThenOpensTheAppWithoutRoutingOrReporting() = runTest {
        assertSame(launcherIntent, testee.destinationIntent(context, tap(browserMode = "UNKNOWN")))
        verifyNoInteractions(router, pixels, browserNav)
    }

    private fun tap(browserMode: String = REGULAR.name): Intent =
        ResponseReadyTapActivity.intent(context, TAB_ID, CHAT_ID, REGULAR, tag = "tag")
            .putExtra(ResponseReadyTapActivity.BROWSER_MODE_EXTRA, browserMode)

    private companion object {
        const val PACKAGE_NAME = "com.duckduckgo.test"
        const val TAB_ID = "tab-1"
        const val CHAT_ID = "chat-1"
        const val CHAT_URL = "https://duck.ai/?chatID=chat-1"
    }
}
