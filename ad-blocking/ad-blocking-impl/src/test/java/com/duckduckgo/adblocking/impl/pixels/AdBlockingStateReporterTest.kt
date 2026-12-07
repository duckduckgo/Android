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

package com.duckduckgo.adblocking.impl.pixels

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_STATE_DAILY
import com.duckduckgo.adblocking.impl.domain.AdBlockingState
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipFeature
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipMode
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipUserPreferences
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class AdBlockingStateReporterTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val statusChecker: AdBlockingStatusChecker = mock()
    private val pixel: Pixel = mock()
    private val owner: LifecycleOwner = mock()

    private val preferences: SegmentSkipUserPreferences = mock()
    private val feature = FakeFeatureToggleFactory.create(SegmentSkipFeature::class.java, ioDispatcher = coroutineRule.testDispatcher)
    private val reporter = AdBlockingStateReporter(statusChecker, pixel, preferences, feature, coroutineRule.testScope)

    @org.junit.Before
    fun setup() {
        feature.self().setRawStoredState(Toggle.State(remoteEnableState = true))
        feature.mvpEnabled().setRawStoredState(Toggle.State(remoteEnableState = true))
        whenever(preferences.modeFlow()).thenReturn(flowOf(SegmentSkipMode.OFF))
        whenever(preferences.storedConsentFlow()).thenReturn(flowOf(false))
    }

    @Test
    fun whenGateClosedThenSavedSkipIsReportedOff() {
        feature.mvpEnabled().setRawStoredState(Toggle.State(remoteEnableState = false))
        whenever(preferences.modeFlow()).thenReturn(flowOf(SegmentSkipMode.ALWAYS_SKIP))
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.Default))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "off",
                "is_enabled" to "true",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenOnlySoftLaunchEnabledThenSavedSkipIsReported() {
        feature.mvpEnabled().setRawStoredState(Toggle.State(remoteEnableState = false))
        feature.softLaunchEnabled().setRawStoredState(Toggle.State(remoteEnableState = true))
        whenever(preferences.modeFlow()).thenReturn(flowOf(SegmentSkipMode.ALWAYS_SKIP))
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.Default))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "skip",
                "is_enabled" to "true",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenGateOpenThenSavedSkipIsReported() {
        whenever(preferences.modeFlow()).thenReturn(flowOf(SegmentSkipMode.ALWAYS_SKIP))
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.Default))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "skip",
                "is_enabled" to "true",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenCanInjectAndEnabledWithPixelConsentThenBothParamsTrue() {
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.WithPixelConsent))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "off",
                "is_enabled" to "true",
                "user_opted_in" to "true",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenCanInjectByDefaultThenIsEnabledTrueButAnalyticsFalse() {
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.Default))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "off",
                "is_enabled" to "true",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenEnabledWithoutPixelConsentThenIsEnabledTrueButAnalyticsFalse() {
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.WithoutPixelConsent))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "off",
                "is_enabled" to "true",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenUserOptedInButRemoteConfigGatesInjectionThenIsEnabledFalseButAnalyticsTrue() {
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(false))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.WithPixelConsent))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "off",
                "is_enabled" to "false",
                "user_opted_in" to "true",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenDisabledThenBothParamsFalse() {
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(false))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Disabled.Permanent))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "off",
                "is_enabled" to "false",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenGateOpenAndSkipWithStoredConsentThenAnalyticsEnabled() {
        whenever(preferences.modeFlow()).thenReturn(flowOf(SegmentSkipMode.ALWAYS_SKIP))
        whenever(preferences.storedConsentFlow()).thenReturn(flowOf(true))
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.Default))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "skip",
                "is_enabled" to "true",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "true",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenGateClosedAndStoredConsentThenAnalyticsDisabled() {
        feature.mvpEnabled().setRawStoredState(Toggle.State(remoteEnableState = false))
        feature.softLaunchEnabled().setRawStoredState(Toggle.State(remoteEnableState = false))
        whenever(preferences.modeFlow()).thenReturn(flowOf(SegmentSkipMode.ALWAYS_SKIP))
        whenever(preferences.storedConsentFlow()).thenReturn(flowOf(true))
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.Default))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "off",
                "is_enabled" to "true",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenOnlySoftLaunchEnabledAndStoredConsentThenAnalyticsEnabled() {
        feature.mvpEnabled().setRawStoredState(Toggle.State(remoteEnableState = false))
        feature.softLaunchEnabled().setRawStoredState(Toggle.State(remoteEnableState = true))
        whenever(preferences.modeFlow()).thenReturn(flowOf(SegmentSkipMode.ALWAYS_SKIP))
        whenever(preferences.storedConsentFlow()).thenReturn(flowOf(true))
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.Default))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "skip",
                "is_enabled" to "true",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "true",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenGateOpenAndAskWithoutStoredConsentThenAnalyticsDisabled() {
        whenever(preferences.modeFlow()).thenReturn(flowOf(SegmentSkipMode.ALWAYS_ASK))
        whenever(preferences.storedConsentFlow()).thenReturn(flowOf(false))
        whenever(statusChecker.observeCanInject()).thenReturn(flowOf(true))
        whenever(statusChecker.observeState()).thenReturn(flowOf(AdBlockingState.Enabled.Default))

        reporter.onResume(owner)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verify(pixel).fire(
            AD_BLOCKING_STATE_DAILY,
            parameters = mapOf(
                "segment_skip_status" to "ask",
                "is_enabled" to "true",
                "user_opted_in" to "false",
                "segment_skip_analytics_enabled" to "false",
            ),
            type = Pixel.PixelType.Daily(),
        )
    }
}
