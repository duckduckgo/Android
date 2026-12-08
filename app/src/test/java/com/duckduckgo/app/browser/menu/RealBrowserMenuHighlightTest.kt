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

import app.cash.turbine.test
import com.duckduckgo.common.utils.plugins.PluginPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealBrowserMenuHighlightTest {

    private val appFlow = MutableStateFlow(false)
    private val tabFlows = mapOf("A" to MutableStateFlow(false), "B" to MutableStateFlow(false))

    // App-wide, Browser mode only: ignores the tab id
    private val appPlugin = object : BrowserMenuHighlightPlugin {
        override fun isHighlighted(tabId: String, mode: BrowserViewMode): Flow<Boolean> =
            if (mode == BrowserViewMode.Browser) appFlow else flowOf(false)
    }

    // Per-tab, every mode except CustomTab: false without a tab
    private val tabPlugin = object : BrowserMenuHighlightPlugin {
        override fun isHighlighted(tabId: String, mode: BrowserViewMode): Flow<Boolean> =
            if (mode == BrowserViewMode.CustomTab) flowOf(false) else tabFlows[tabId] ?: flowOf(false)
    }

    private val silentPlugin = object : BrowserMenuHighlightPlugin {
        override fun isHighlighted(tabId: String, mode: BrowserViewMode): Flow<Boolean> = flowOf(false)
    }

    @Test
    fun `when no plugins then highlight is false`() = runTest {
        createTestee(emptyList()).shouldShowHighlight("A", BrowserViewMode.Browser).test {
            assertFalse(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when tab A is highlighted then tab A shows the dot and tab B does not`() = runTest {
        val testee = createTestee(listOf(tabPlugin))
        tabFlows.getValue("A").value = true

        val tabA = latest(testee.shouldShowHighlight("A", BrowserViewMode.Browser))
        val tabB = latest(testee.shouldShowHighlight("B", BrowserViewMode.Browser))

        assertEquals(true, tabA.value)
        assertEquals(false, tabB.value)
    }

    @Test
    fun `when tab highlights flip then each tab follows its own`() = runTest {
        val testee = createTestee(listOf(tabPlugin))
        tabFlows.getValue("A").value = true
        val tabA = latest(testee.shouldShowHighlight("A", BrowserViewMode.Browser))
        val tabB = latest(testee.shouldShowHighlight("B", BrowserViewMode.Browser))

        tabFlows.getValue("A").value = false
        tabFlows.getValue("B").value = true

        assertEquals(false, tabA.value)
        assertEquals(true, tabB.value)
    }

    @Test
    fun `when an app highlight is on then every tab shows the dot`() = runTest {
        val testee = createTestee(listOf(appPlugin))
        appFlow.value = true

        listOf("A", "B", "C").forEach { tabId ->
            testee.shouldShowHighlight(tabId, BrowserViewMode.Browser).test {
                assertTrue(tabId.toString(), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `when a plugin never highlights then it does not contribute`() = runTest {
        val testee = createTestee(listOf(silentPlugin))

        testee.shouldShowHighlight("A", BrowserViewMode.Browser).test {
            assertFalse(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when app and tab plugins are mixed then the dot is the or of the app and own tab`() = runTest {
        val testee = createTestee(listOf(appPlugin, tabPlugin, silentPlugin))

        testee.shouldShowHighlight("B", BrowserViewMode.Browser).test {
            assertFalse(awaitItem())
            tabFlows.getValue("A").value = true
            expectNoEvents()
            tabFlows.getValue("B").value = true
            assertTrue(awaitItem())
            tabFlows.getValue("B").value = false
            assertFalse(awaitItem())
            appFlow.value = true
            assertTrue(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when the mode excludes a plugin then its highlight is not shown`() = runTest {
        val testee = createTestee(listOf(appPlugin, tabPlugin))
        appFlow.value = true
        tabFlows.getValue("A").value = true

        testee.shouldShowHighlight("A", BrowserViewMode.NewTab).test {
            assertTrue(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        testee.shouldShowHighlight("A", BrowserViewMode.CustomTab).test {
            assertFalse(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when only a browser-only app plugin is on and mode is NewTab then the dot is not shown`() = runTest {
        val testee = createTestee(listOf(appPlugin))
        appFlow.value = true

        testee.shouldShowHighlight("A", BrowserViewMode.NewTab).test {
            assertFalse(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when a fresh aggregate instance is created then it holds no acknowledgement state`() = runTest {
        appFlow.value = true
        repeat(2) {
            createTestee(listOf(appPlugin)).shouldShowHighlight("A", BrowserViewMode.Browser).test {
                assertTrue(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    private fun TestScope.latest(flow: Flow<Boolean>): StateFlow<Boolean?> =
        flow.stateIn(backgroundScope + UnconfinedTestDispatcher(testScheduler), SharingStarted.Eagerly, null)

    private fun createTestee(plugins: List<BrowserMenuHighlightPlugin>): RealBrowserMenuHighlight {
        val pluginPoint = object : PluginPoint<BrowserMenuHighlightPlugin> {
            override fun getPlugins(): Collection<BrowserMenuHighlightPlugin> = plugins
        }
        return RealBrowserMenuHighlight(plugins = pluginPoint)
    }
}
