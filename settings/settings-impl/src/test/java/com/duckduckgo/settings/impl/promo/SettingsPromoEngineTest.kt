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
import com.duckduckgo.app.onboarding.OnboardingFlowChecker
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.AppInstallTimeProvider
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.plugins.ActivePluginPoint
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams
import com.duckduckgo.settings.api.promo.SettingsPromoId
import com.duckduckgo.settings.api.promo.SettingsPromoPlugin
import com.duckduckgo.settings.impl.promo.SettingsPromoState.None
import com.duckduckgo.settings.impl.promo.SettingsPromoState.Paused
import com.duckduckgo.settings.impl.promo.SettingsPromoState.Showing
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.mock
import java.io.File
import java.time.LocalDateTime

class SettingsPromoEngineTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val clock = FakeClock(now = INSTALLED_AT + 10 * DAY)
    private val installTime = object : AppInstallTimeProvider {
        override fun firstInstallTimeMillis(): Long = INSTALLED_AT
        override fun lastUpdateTimeMillis(): Long = INSTALLED_AT
    }
    private val onboarding = FakeOnboarding()
    private val pluginPoint = FakePluginPoint()
    private val promo = FakePromo()

    private val dataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { File(tempFolder.root, "settings_promo_test.preferences_pb") },
        )
    }

    private val engine by lazy { newEngine() }

    private fun newEngine() = RealSettingsPromoEngine(
        plugins = pluginPoint,
        store = SettingsPromoStore(dataStore),
        onboarding = onboarding,
        installTime = installTime,
        clock = clock,
        appScope = coroutineRule.testScope,
        dispatchers = coroutineRule.testDispatcherProvider,
    )

    @Test
    fun whenTwoPromosAreEligibleThenTheHigherPriorityOneStarts() = runTest {
        val lowPriority = FakePromo(priority = 5)
        val highPriority = FakePromo(priority = 1)
        pluginPoint.plugins = listOf(lowPriority, highPriority)

        assertTrue(engine.tryStart())

        assertSame(highPriority, (engine.state.value as Showing).promo)
    }

    @Test
    fun whenNotACandidateThenNothingStartsUntilItBecomesOne() = runTest {
        pluginPoint.plugins = listOf(promo)
        promo.candidate = false

        assertFalse(engine.tryStart())
        assertEquals(None, engine.state.value)

        promo.candidate = true
        assertTrue(engine.tryStart())
        assertTrue(engine.state.value is Showing)
    }

    @Test
    fun whenStartedPromoStopsBeingACandidateThenItEndsForGood() = runTest {
        startPromo()

        promo.candidate = false
        engine.refresh()
        assertEquals(None, engine.state.value)

        promo.candidate = true
        clock.now += 2 * DAY
        engine.refresh()
        assertEquals(None, engine.state.value)
        assertFalse(engine.tryStart())
    }

    @Test
    fun whenOnboardingIsNotCompleteThenNothingStarts() = runTest {
        pluginPoint.plugins = listOf(promo)
        onboarding.complete = false

        assertFalse(engine.tryStart())
        assertEquals(None, engine.state.value)
    }

    @Test
    fun whenInstalledTwoDaysAgoThenNothingStarts() = runTest {
        pluginPoint.plugins = listOf(promo)
        clock.now = INSTALLED_AT + 2 * DAY

        assertFalse(engine.tryStart())
    }

    @Test
    fun whenInstalledExactlyThreeDaysAgoThenItStarts() = runTest {
        pluginPoint.plugins = listOf(promo)
        clock.now = INSTALLED_AT + 3 * DAY

        assertTrue(engine.tryStart())
    }

    @Test
    fun whenAPromoIsLiveThenNothingElseStartsAndItKeepsShowing() = runTest {
        startPromo()

        assertFalse(engine.tryStart())
        assertTrue(engine.state.value is Showing)
    }

    @Test
    fun whenStartedThenEveryMenuSurfaceShows() = runTest {
        startPromo()

        val state = engine.state.value as Showing
        assertSame(promo, state.promo)
        assertTrue(state.showMenuButtonDot)
        assertTrue(state.showSettingsDot)
    }

    @Test
    fun whenSevenDaysPassSinceStartThenThePromoExpires() = runTest {
        startPromo()

        clock.now += 7 * DAY - 1
        engine.refresh()
        assertTrue(engine.state.value is Showing)

        clock.now += 1
        engine.refresh()
        assertEquals(None, engine.state.value)
        assertFalse(engine.tryStart())
    }

    @Test
    fun whenThreeSettingsVisitsAreRecordedThenTheThirdStillShowsAndTheNextVisitExpiresIt() = runTest {
        startPromo()

        repeat(3) { engine.recordSettingsVisit() }
        engine.refresh()
        assertTrue(engine.state.value is Showing)

        engine.recordSettingsVisit()
        assertEquals(None, engine.state.value)
        assertFalse(engine.tryStart())
    }

    @Test
    fun whenSettingsIsVisitedThenOnlyTheSettingsDotClears() = runTest {
        startPromo()

        engine.recordSettingsVisit()

        val state = engine.state.value as Showing
        assertFalse(state.showSettingsDot)
        assertTrue(state.showMenuButtonDot)
    }

    @Test
    fun whenMenuButtonDotIsClearedThenOnlyTheMenuButtonDotClears() = runTest {
        startPromo()

        engine.clearMenuButtonDot()

        val state = engine.state.value as Showing
        assertFalse(state.showMenuButtonDot)
        assertTrue(state.showSettingsDot)
    }

    @Test
    fun whenSubToggleIsTurnedOffThenThePromoIsPausedAndKeepsTheSlot() = runTest {
        startPromo()

        pluginPoint.plugins = emptyList()
        engine.refresh()

        assertEquals(Paused(SettingsPromoId.SKIP_SPONSORED_CONTENT), engine.state.value)
        assertFalse(engine.tryStart())
    }

    @Test
    fun whenPausedThenSettingsVisitsAndMenuOpensUseNothingUp() = runTest {
        startPromo()
        pluginPoint.plugins = emptyList()

        repeat(5) { engine.recordSettingsVisit() }
        engine.clearMenuButtonDot()

        pluginPoint.plugins = listOf(promo)
        engine.refresh()
        val state = engine.state.value as Showing
        assertTrue(state.showMenuButtonDot)
        assertTrue(state.showSettingsDot)
        repeat(3) { engine.recordSettingsVisit() }
        assertTrue(engine.state.value is Showing)
    }

    @Test
    fun whenSubToggleComesBackOnDayFiveThenThePromoShowsAgain() = runTest {
        startPromo()
        pluginPoint.plugins = emptyList()
        engine.refresh()

        clock.now += 5 * DAY
        pluginPoint.plugins = listOf(promo)
        engine.refresh()

        assertTrue(engine.state.value is Showing)
    }

    @Test
    fun whenSubToggleComesBackOnDayEightThenThePromoHasExpired() = runTest {
        startPromo()
        pluginPoint.plugins = emptyList()
        engine.refresh()

        clock.now += 8 * DAY
        pluginPoint.plugins = listOf(promo)
        engine.refresh()

        assertEquals(None, engine.state.value)
        assertFalse(engine.tryStart())
    }

    @Test
    fun whenPausedPastExpiryThenTheNextRefreshEndsIt() = runTest {
        startPromo()
        pluginPoint.plugins = emptyList()
        engine.refresh()

        clock.now += 8 * DAY
        engine.refresh()

        assertEquals(None, engine.state.value)
        pluginPoint.plugins = listOf(promo)
        assertFalse(engine.tryStart())
    }

    @Test
    fun whenParentToggleIsOffThenNothingStarts() = runTest {
        pluginPoint.plugins = emptyList()

        assertFalse(engine.tryStart())
        assertEquals(None, engine.state.value)
    }

    @Test
    fun whenActedOnThenEverySurfaceDisappearsForGood() = runTest {
        startPromo()

        engine.end(SettingsPromoId.SKIP_SPONSORED_CONTENT, EndReason.ACTED_ON)

        assertEquals(None, engine.state.value)
        clock.now += 2 * DAY
        assertFalse(engine.tryStart())
    }

    @Test
    fun whenDismissedThenEverySurfaceDisappearsForGood() = runTest {
        startPromo()

        engine.end(SettingsPromoId.SKIP_SPONSORED_CONTENT, EndReason.DISMISSED)

        assertEquals(None, engine.state.value)
        clock.now += 2 * DAY
        assertFalse(engine.tryStart())
    }

    @Test
    fun whenFreshEngineOverSameStoreThenLivePromoAndItsProgressAreRestoredBeforeAnyForeground() = runTest {
        startPromo()
        engine.clearMenuButtonDot()
        engine.recordSettingsVisit()
        engine.recordSettingsVisit()

        val restored = newEngine()
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        val state = restored.state.value as Showing
        assertSame(promo, state.promo)
        assertFalse(state.showMenuButtonDot)
        assertFalse(state.showSettingsDot)
        restored.recordSettingsVisit()
        assertTrue(restored.state.value is Showing)
        restored.recordSettingsVisit()
        assertEquals(None, restored.state.value)
    }

    @Test
    fun whenFreshEngineOverSameStoreThenEndedPromoStaysEnded() = runTest {
        startPromo()
        engine.end(SettingsPromoId.SKIP_SPONSORED_CONTENT, EndReason.DISMISSED)
        clock.now += 2 * DAY

        val restored = newEngine()
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        assertEquals(None, restored.state.value)
        assertFalse(restored.tryStart())
    }

    @Test
    fun whenSubToggleTurnsOffInBackgroundThenNextForegroundMarksItPaused() = runTest {
        startPromo()

        pluginPoint.plugins = emptyList()
        engine.onStart(mock())
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        assertEquals(Paused(SettingsPromoId.SKIP_SPONSORED_CONTENT), engine.state.value)
    }

    private suspend fun startPromo() {
        pluginPoint.plugins = listOf(promo)
        assertTrue(engine.tryStart())
    }

    private class FakeClock(var now: Long) : CurrentTimeProvider {
        override fun elapsedRealtime(): Long = now
        override fun currentTimeMillis(): Long = now
        override fun localDateTimeNow(): LocalDateTime = throw UnsupportedOperationException()
    }

    private class FakeOnboarding(var complete: Boolean = true) : OnboardingFlowChecker {
        override suspend fun isOnboardingComplete(): Boolean = complete
    }

    private class FakePluginPoint(var plugins: List<SettingsPromoPlugin> = emptyList()) : ActivePluginPoint<SettingsPromoPlugin> {
        override suspend fun getPlugins(): Collection<SettingsPromoPlugin> = plugins
    }

    private class FakePromo(
        override val priority: Int = 0,
        var candidate: Boolean = true,
    ) : SettingsPromoPlugin {
        override val id = SettingsPromoId.SKIP_SPONSORED_CONTENT
        override val title = 1
        override val subtitle: Int? = null
        override val action = 2
        override val illustration = 3
        override suspend fun isCandidate(): Boolean = candidate
        override fun landingParams(): ActivityParams = object : ActivityParams {}
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val INSTALLED_AT = 1_000_000_000_000L
    }
}
