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
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.AppInstallTimeProvider
import com.duckduckgo.settings.api.promo.SettingsPromoId.SKIP_SPONSORED_CONTENT
import com.duckduckgo.settings.api.promo.SettingsPromoSurface
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RealSettingsPromoBadgeTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val pluginPoint = FakePluginPoint()

    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { File(tempFolder.root, "settings_promo_badge_test.preferences_pb") },
        )
    }

    private val store by lazy { SettingsPromoStore(dataStore) }

    private val engine by lazy {
        RealSettingsPromoEngine(
            plugins = pluginPoint,
            store = store,
            onboarding = FakeOnboarding(),
            installTime = object : AppInstallTimeProvider {
                override fun firstInstallTimeMillis(): Long = INSTALLED_AT
                override fun lastUpdateTimeMillis(): Long = INSTALLED_AT
            },
            clock = FakeClock(now = INSTALLED_AT + 10 * DAY),
            appScope = coroutineRule.testScope,
            dispatchers = coroutineRule.testDispatcherProvider,
        )
    }

    private val testee by lazy {
        RealSettingsPromoBadge(
            engine = engine,
            appScope = coroutineRule.testScope,
            dispatchers = coroutineRule.testDispatcherProvider,
        )
    }

    @Test
    fun whenTheLivePromoUsesTheBadgeThenItsBadgeShows() = runTest {
        startPromo(FakePromo(surface = SettingsPromoSurface.BADGE))

        assertTrue(testee.showBadge(SKIP_SPONSORED_CONTENT).first())
    }

    @Test
    fun whenTheLivePromoUsesTheBannerThenNoBadgeShows() = runTest {
        startPromo(FakePromo(surface = SettingsPromoSurface.BANNER))

        assertFalse(testee.showBadge(SKIP_SPONSORED_CONTENT).first())
    }

    @Test
    fun whenNoPromoIsLiveThenNoBadgeShows() = runTest {
        pluginPoint.plugins = listOf(FakePromo(surface = SettingsPromoSurface.BADGE))
        engine.refresh()

        assertFalse(testee.showBadge(SKIP_SPONSORED_CONTENT).first())
    }

    @Test
    fun whenTheBadgedRowIsTappedThenThePromoEndsAsActedOnAndTheBadgeHides() = runTest {
        startPromo(FakePromo(surface = SettingsPromoSurface.BADGE))

        testee.onBadgedRowTapped(SKIP_SPONSORED_CONTENT)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        assertEquals(EndReason.ACTED_ON, (store.records()[SKIP_SPONSORED_CONTENT] as? PromoRecord.Ended)?.reason)
        assertFalse(testee.showBadge(SKIP_SPONSORED_CONTENT).first())
    }

    @Test
    fun whenTheBadgePromoIsPausedThenNoBadgeShows() = runTest {
        startPromo(FakePromo(surface = SettingsPromoSurface.BADGE))

        pluginPoint.plugins = emptyList()
        engine.refresh()

        assertFalse(testee.showBadge(SKIP_SPONSORED_CONTENT).first())
    }

    private suspend fun startPromo(promo: FakePromo) {
        pluginPoint.plugins = listOf(promo)
        assertTrue(engine.tryStart())
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val INSTALLED_AT = 1_000_000_000_000L
    }
}
