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

package com.duckduckgo.app.browser.menu

import android.content.SharedPreferences
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.downloads.api.NewDownloadState
import com.duckduckgo.settings.api.promo.SettingsPromoMenu
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class RealBrowserMenuAcknowledgementTest {

    private val scheduler = TestCoroutineScheduler()
    private val dispatcher = StandardTestDispatcher(scheduler)
    private val newDownloadCountFlow = MutableStateFlow(0)
    private val downloads = DownloadMenuHighlightPlugin(
        newDownloadState = mock<NewDownloadState>().also { whenever(it.newDownloadCountFlow).thenReturn(newDownloadCountFlow) },
        sharedPreferencesProvider = object : SharedPreferencesProvider {
            private val preferences = InMemorySharedPreferences()
            override fun getSharedPreferences(name: String, multiprocess: Boolean, migrate: Boolean) = preferences
            override fun getEncryptedSharedPreferences(name: String, multiprocess: Boolean) = preferences
            override suspend fun getMigratedEncryptedSharedPreferences(name: String) = preferences
            override suspend fun getMigratedEncryptedSharedPreferences(origin: SharedPreferences, name: String) = preferences
        },
        appCoroutineScope = CoroutineScope(dispatcher),
        dispatcherProvider = object : DispatcherProvider {
            override fun io() = dispatcher
        },
    )
    private val promo = FakeSettingsPromo()
    private val testee = RealBrowserMenuAcknowledgement(downloads, promo)
    private val highlight = RealBrowserMenuHighlight(
        object : PluginPoint<BrowserMenuHighlightPlugin> {
            override fun getPlugins(): Collection<BrowserMenuHighlightPlugin> = listOf(downloads, promo)
        },
    )

    @Test
    fun `when the menu is viewed then the settings promo is told the mode every time`() {
        BrowserViewMode.entries.forEach { testee.onBrowserMenuViewed(it) }

        assertEquals(BrowserViewMode.entries, promo.openedModes)
    }

    @Test
    fun `when the promo dot clears while a download is unseen then the menu button stays highlighted`() = runTest {
        scheduler.advanceUntilIdle()
        newDownloadCountFlow.value = 1
        downloads.onFileDownloaded()
        promo.menuButtonDot.value = true
        assertTrue(highlight.shouldShowHighlight("A", BrowserViewMode.Browser).first())

        promo.menuButtonDot.value = false

        assertTrue(highlight.shouldShowHighlight("A", BrowserViewMode.Browser).first())
    }

    private class FakeSettingsPromo : SettingsPromoMenu, BrowserMenuHighlightPlugin {
        val openedModes = mutableListOf<BrowserViewMode>()
        val menuButtonDot = MutableStateFlow(false)

        override fun showSettingsDot(): Boolean = false

        override fun onMenuOpened(mode: BrowserViewMode) {
            openedModes += mode
        }

        override fun isHighlighted(tabId: String, mode: BrowserViewMode): Flow<Boolean> =
            if (mode == BrowserViewMode.Browser) menuButtonDot else flowOf(false)
    }
}
