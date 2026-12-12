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

package com.duckduckgo.sync.impl.ui.pairing.read

import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.sync.impl.SyncFeature
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock

class RealQrCodeTabFeatureTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private val syncFeature = FakeFeatureToggleFactory.create(
        SyncFeature::class.java,
        ioDispatcher = coroutineTestRule.testDispatcher,
    )

    private val testee = RealQrCodeTabFeature(syncFeature, coroutineTestRule.testScope)

    @Test
    fun whenFlagNotSetRemotelyThenFeatureIsEnabled() {
        syncFeature.self().setRawStoredState(State(enable = true))

        testee.onCreate(mock())

        assertTrue(testee.isEnabled)
    }

    @Test
    fun whenFlagDisabledRemotelyThenFeatureIsDisabled() {
        syncFeature.self().setRawStoredState(State(enable = true))
        syncFeature.pairingQrCodeTab().setRawStoredState(State(enable = false))

        testee.onCreate(mock())

        assertFalse(testee.isEnabled)
    }

    @Test
    fun whenFlagEnabledThenFeatureIsEnabledAfterProcessCreated() {
        syncFeature.self().setRawStoredState(State(enable = true))
        syncFeature.pairingQrCodeTab().setRawStoredState(State(enable = true))

        testee.onCreate(mock())

        assertTrue(testee.isEnabled)
    }

    @Test
    fun whenProcessNotCreatedYetThenFeatureIsDisabled() {
        syncFeature.self().setRawStoredState(State(enable = true))
        syncFeature.pairingQrCodeTab().setRawStoredState(State(enable = true))

        assertFalse(testee.isEnabled)
    }

    @Test
    fun whenFlagDisabledWhileRunningThenFeatureBecomesDisabled() {
        syncFeature.self().setRawStoredState(State(enable = true))
        testee.onCreate(mock())
        assertTrue(testee.isEnabled)

        syncFeature.pairingQrCodeTab().setRawStoredState(State(enable = false))

        assertFalse(testee.isEnabled)
    }
}
