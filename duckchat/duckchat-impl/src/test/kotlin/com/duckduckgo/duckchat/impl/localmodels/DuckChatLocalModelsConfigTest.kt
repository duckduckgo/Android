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

package com.duckduckgo.duckchat.impl.localmodels

import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class DuckChatLocalModelsConfigTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)

    private val testee = DuckChatLocalModelsConfig(
        duckChatFeature = duckChatFeature,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
    )

    @Test
    fun whenLocalModelsOffThenSettingsAreNull() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = false, settings = SETTINGS))

        testee.settings.test {
            assertNull(awaitItem())
        }
    }

    @Test
    fun whenLocalModelsOnWithoutSettingsThenSettingsAreEmptyJson() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))

        testee.settings.test {
            assertEquals("{}", awaitItem())
        }
    }

    @Test
    fun whenConfigDownloadedThenNewSettingsAreEmitted() = runTest {
        duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true))

        testee.settings.test {
            assertEquals("{}", awaitItem())

            duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = true, settings = SETTINGS))
            testee.onPrivacyConfigDownloaded()
            assertEquals(SETTINGS, awaitItem())

            duckChatFeature.localModels().setRawStoredState(Toggle.State(enable = false, settings = SETTINGS))
            testee.onPrivacyConfigDownloaded()
            assertNull(awaitItem())
        }
    }

    private companion object {
        const val SETTINGS = """{"runtimes":["aicore"]}"""
    }
}
