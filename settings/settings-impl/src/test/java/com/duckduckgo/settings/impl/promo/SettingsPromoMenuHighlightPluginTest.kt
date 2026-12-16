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

package com.duckduckgo.settings.impl.promo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.duckduckgo.app.browser.menu.BrowserViewMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.AppInstallTimeProvider
import com.duckduckgo.settings.api.promo.SettingsPromoId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsPromoMenuHighlightPluginTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val pluginPoint = FakePluginPoint()
    private val promo = FakePromo()

    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { File(tempFolder.root, "settings_promo_test.preferences_pb") },
        )
    }

    private val engine by lazy { newEngine() }
    private val testee by lazy { newMenu(engine) }

    @Test
    fun whenAPromoIsLiveThenTheMenuButtonDotShowsOnlyInBrowserAndNewTab() = runTest {
        startPromo()

        assertTrue(highlighted(BrowserViewMode.Browser))
        assertTrue(highlighted(BrowserViewMode.NewTab))
        assertFalse(highlighted(BrowserViewMode.CustomTab))
        assertFalse(highlighted(BrowserViewMode.DuckAi))
        assertFalse(highlighted(BrowserViewMode.Error))
    }

    @Test
    fun whenNoPromoIsLiveThenNeitherDotShows() = runTest {
        assertFalse(highlighted(BrowserViewMode.Browser))
        assertFalse(testee.showSettingsDot())
    }

    @Test
    fun whenTheMenuIsOpenedInDuckAiOrCustomTabThenTheMenuButtonDotStays() = runTest {
        startPromo()

        openMenu(BrowserViewMode.DuckAi)
        openMenu(BrowserViewMode.CustomTab)

        assertTrue(highlighted(BrowserViewMode.Browser))
    }

    @Test
    fun whenTheMenuIsOpenedInNewTabThenTheMenuButtonDotClearsForEveryTab() = runTest {
        startPromo()

        openMenu(BrowserViewMode.NewTab)

        listOf("A", "B").forEach { tabId ->
            assertFalse(testee.isHighlighted(tabId, BrowserViewMode.Browser).first())
            assertFalse(testee.isHighlighted(tabId, BrowserViewMode.NewTab).first())
        }
    }

    @Test
    fun whenTheMenuIsOpenedThenTheSettingsDotStaysAndThePromoIsNotEnded() = runTest {
        startPromo()

        openMenu(BrowserViewMode.Browser)

        assertTrue(testee.showSettingsDot())
        assertTrue(engine.state.value is SettingsPromoState.Showing)
    }

    @Test
    fun whenSettingsIsVisitedThenTheSettingsDotClears() = runTest {
        startPromo()

        engine.recordSettingsVisit()

        assertFalse(testee.showSettingsDot())
    }

    @Test
    fun whenThePromoEndsBeforeAnyMenuOpenThenBothDotsAreGone() = runTest {
        startPromo()

        engine.end(SettingsPromoId.SKIP_SPONSORED_CONTENT, EndReason.ACTED_ON)

        assertFalse(highlighted(BrowserViewMode.Browser))
        assertFalse(testee.showSettingsDot())
    }

    @Test
    fun whenPausedThenBothDotsHideAndAMenuOpenWhilePausedDoesNotUseUpTheMenuButtonDot() = runTest {
        startPromo()

        pluginPoint.plugins = emptyList()
        engine.refresh()
        assertFalse(highlighted(BrowserViewMode.Browser))
        assertFalse(testee.showSettingsDot())

        openMenu(BrowserViewMode.Browser)
        pluginPoint.plugins = listOf(promo)
        engine.refresh()

        assertTrue(highlighted(BrowserViewMode.Browser))
        assertTrue(testee.showSettingsDot())
    }

    @Test
    fun whenAFreshProcessHasALivePromoThenTheSettingsDotShowsWithoutStartingAgain() = runTest {
        startPromo()

        val restarted = newMenu(newEngine())
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        assertTrue(restarted.showSettingsDot())
        assertTrue(restarted.isHighlighted("A", BrowserViewMode.Browser).first())
    }

    private suspend fun startPromo() {
        pluginPoint.plugins = listOf(promo)
        assertTrue(engine.tryStart())
    }

    private suspend fun highlighted(mode: BrowserViewMode): Boolean = testee.isHighlighted("A", mode).first()

    private fun openMenu(mode: BrowserViewMode) {
        testee.onMenuOpened(mode)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()
    }

    private fun newMenu(engine: SettingsPromoEngine) = SettingsPromoMenuHighlightPlugin(
        engine = engine,
        appScope = coroutineRule.testScope,
        dispatchers = coroutineRule.testDispatcherProvider,
    )

    private fun newEngine() = RealSettingsPromoEngine(
        plugins = pluginPoint,
        store = SettingsPromoStore(dataStore),
        onboarding = FakeOnboarding(),
        installTime = object : AppInstallTimeProvider {
            override fun firstInstallTimeMillis(): Long = INSTALLED_AT
            override fun lastUpdateTimeMillis(): Long = INSTALLED_AT
        },
        clock = FakeClock(now = INSTALLED_AT + 10 * DAY),
        appScope = coroutineRule.testScope,
        dispatchers = coroutineRule.testDispatcherProvider,
    )

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val INSTALLED_AT = 1_000_000_000_000L
    }
}
