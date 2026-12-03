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

package com.duckduckgo.app.browser.webview

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock

class RealWebViewLegacyMessagingTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val feature = FakeFeatureToggleFactory.create(WebViewLegacyMessagingFeature::class.java)

    private val testee = RealWebViewLegacyMessaging(feature, coroutineRule.testDispatcherProvider, coroutineRule.testScope)

    @Test
    fun whenFlagIsNotEnabledThenLegacyMessagingIsOff() {
        feature.self().setRawStoredState(State(enable = false))

        assertFalse(testee.isEnabled())
    }

    @Test
    fun whenFlagIsEnabledThenLegacyMessagingIsOn() {
        feature.self().setRawStoredState(State(enable = true))

        assertTrue(testee.isEnabled())
    }

    @Test
    fun whenFlagChangesAfterProcessStartThenTheStartupValueIsKept() {
        feature.self().setRawStoredState(State(enable = true))
        testee.onCreate(mock<LifecycleOwner>())
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        feature.self().setRawStoredState(State(enable = false))

        assertTrue(testee.isEnabled())
    }

    @Test
    fun whenFlagIsNotSetThenLegacyMessagingDefaultsToOff() {
        assertFalse(testee.isEnabled())
    }
}
