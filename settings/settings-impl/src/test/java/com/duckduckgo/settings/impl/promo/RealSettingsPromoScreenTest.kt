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

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.duckduckgo.app.browser.menu.BrowserViewMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.AppInstallTimeProvider
import com.duckduckgo.settings.api.promo.SettingsPromoId
import com.duckduckgo.settings.api.promo.SettingsPromoSurface
import com.duckduckgo.settings.impl.serpsettings.fakes.FakeGlobalActivityStarter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.mock
import java.io.File

class RealSettingsPromoScreenTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val pluginPoint = FakePluginPoint()
    private val promo = FakePromo()
    private val activityStarter = FakeGlobalActivityStarter()
    private val context: Context = mock()

    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { File(tempFolder.root, "settings_promo_test.preferences_pb") },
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
        RealSettingsPromoScreen(
            engine = engine,
            globalActivityStarter = activityStarter,
            appScope = coroutineRule.testScope,
            dispatchers = coroutineRule.testDispatcherProvider,
        )
    }

    private val menu by lazy {
        SettingsPromoMenuHighlightPlugin(
            engine = engine,
            appScope = coroutineRule.testScope,
            dispatchers = coroutineRule.testDispatcherProvider,
        )
    }

    @Test
    fun whenANewVisitStartsWithALiveBannerPromoThenOneImpressionIsRecordedAndTheBannerShows() = runTest {
        startPromo(promo)

        visitSettings()

        assertEquals(1, impressions())
        assertSame(promo, testee.banner.first())
    }

    @Test
    fun whenSettingsIsRecreatedOnTheSameVisitThenNoSecondImpressionIsRecorded() = runTest {
        startPromo(promo)
        visitSettings()

        resumeSettings()

        assertEquals(1, impressions())
        assertSame(promo, testee.banner.first())
    }

    @Test
    fun whenThePromoIsPausedThenTheBannerIsHiddenAndAVisitRecordsNoImpression() = runTest {
        startPromo(promo)
        pause()

        visitSettings()

        assertNull(testee.banner.first())
        assertEquals(0, impressions())
    }

    @Test
    fun whenTheLivePromoUsesTheBadgeThenNoBannerShowsButTheVisitCountsAnImpression() = runTest {
        val badgePromo = FakePromo(surface = SettingsPromoSurface.BADGE)
        startPromo(badgePromo)

        visitSettings()

        assertNull(testee.banner.first())
        assertEquals(1, impressions())
    }

    @Test
    fun whenTheBannerActionIsTappedThenThePromoEndsAsActedOnAndItsLandingScreenStarts() = runTest {
        startPromo(promo)
        visitSettings()

        tapAction()

        assertEquals(EndReason.ACTED_ON, endReason())
        assertEquals(listOf(promo.landing), activityStarter.startedActivities)
    }

    @Test
    fun whenTheBannerIsClosedThenThePromoEndsAsDismissedAndNothingStarts() = runTest {
        startPromo(promo)
        visitSettings()

        testee.onBannerClosed(promo)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        assertEquals(EndReason.DISMISSED, endReason())
        assertNull(testee.banner.first())
        assertTrue(activityStarter.startedActivities.isEmpty())
    }

    @Test
    fun whenSettingsIsVisitedWithNoLivePromoThenNothingIsRecorded() = runTest {
        pluginPoint.plugins = listOf(promo)

        visitSettings()

        assertEquals(PromoRecord.NotStarted, store.records()[SettingsPromoId.SKIP_SPONSORED_CONTENT])
        assertNull(testee.banner.first())
    }

    @Test
    fun whenThePromoIsPausedWhileSettingsIsOpenThenTheBannerHidesOnResumeWithNoExtraImpression() = runTest {
        startPromo(promo)
        visitSettings()
        assertSame(promo, testee.banner.first())

        pluginPoint.plugins = emptyList()
        resumeSettings()

        assertNull(testee.banner.first())
        assertEquals(1, impressions())
    }

    @Test
    fun whenBackFromTheLandingScreenThenTheBannerIsGoneAndBothMenuDotsAreCleared() = runTest {
        startPromo(promo)
        assertTrue(menu.isHighlighted("A", BrowserViewMode.Browser).first())
        visitSettings()

        tapAction()
        resumeSettings()

        assertNull(testee.banner.first())
        assertFalse(menu.isHighlighted("A", BrowserViewMode.Browser).first())
        assertFalse(menu.showSettingsDot())
    }

    private suspend fun startPromo(promo: FakePromo) {
        pluginPoint.plugins = listOf(promo)
        assertTrue(engine.tryStart())
    }

    private suspend fun pause() {
        pluginPoint.plugins = emptyList()
        engine.refresh()
    }

    private fun visitSettings() {
        testee.onSettingsVisitStarted()
        coroutineRule.testScope.testScheduler.advanceUntilIdle()
    }

    private fun resumeSettings() {
        testee.onSettingsResumed()
        coroutineRule.testScope.testScheduler.advanceUntilIdle()
    }

    private fun tapAction() {
        testee.onBannerAction(context, promo)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()
    }

    private suspend fun impressions(): Int =
        (store.records()[SettingsPromoId.SKIP_SPONSORED_CONTENT] as PromoRecord.Live).impressions

    private suspend fun endReason(): EndReason? =
        (store.records()[SettingsPromoId.SKIP_SPONSORED_CONTENT] as? PromoRecord.Ended)?.reason

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val INSTALLED_AT = 1_000_000_000_000L
    }
}
