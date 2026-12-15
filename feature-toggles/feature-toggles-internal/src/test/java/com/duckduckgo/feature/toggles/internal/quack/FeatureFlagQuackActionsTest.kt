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

package com.duckduckgo.feature.toggles.internal.quack

import com.duckduckgo.feature.toggles.api.FakeToggleStore
import com.duckduckgo.feature.toggles.api.FeatureToggles
import com.duckduckgo.feature.toggles.api.FeatureTogglesInventory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue
import com.duckduckgo.feature.toggles.api.Toggle.DefaultValue
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.quack.QuackAction
import com.duckduckgo.quack.QuackAction.Outcome
import com.duckduckgo.quack.QuackAction.Output
import com.duckduckgo.quack.args
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureFlagQuackActionsTest {

    private val feature = FeatureToggles.Builder(
        FakeToggleStore(),
        featureName = "testFeature",
        appVersionProvider = { APP_VERSION },
    ).build().create(TestFeature::class.java)

    private val flags = FeatureFlags(
        lazyOf(
            setOf(
                object : FeatureTogglesInventory {
                    override suspend fun getAll(): List<Toggle> = listOf(feature.self(), feature.fooFeature())
                },
            ),
        ),
    )

    @Test
    fun whenEnablingDisabledFlagThenFlagIsEnabled() = runTest {
        val outcome = EnableFeatureFlagQuackAction(flags).runWithName("testFeature.fooFeature")

        assertTrue(outcome is Outcome.Ok)
        assertTrue(feature.fooFeature().isEnabled())
    }

    @Test
    fun whenDisablingEnabledFlagThenFlagIsDisabled() = runTest {
        feature.self().setRawStoredState(State(enable = true))

        val outcome = DisableFeatureFlagQuackAction(flags).runWithName("testFeature")

        assertTrue(outcome is Outcome.Ok)
        assertFalse(feature.self().isEnabled())
    }

    @Test
    fun whenTogglingFlagThenStateFlips() = runTest {
        val action = ToggleFeatureFlagQuackAction(flags)

        assertTrue(action.runWithName("testFeature.fooFeature") is Outcome.Ok)
        assertTrue(feature.fooFeature().isEnabled())

        assertTrue(action.runWithName("testFeature.fooFeature") is Outcome.Ok)
        assertFalse(feature.fooFeature().isEnabled())
    }

    @Test
    fun whenFlagIsUnknownThenError() = runTest {
        val outcome = EnableFeatureFlagQuackAction(flags).runWithName("missingFeature")

        assertTrue(outcome is Outcome.Error)
    }

    @Test
    fun whenFlagCannotBeEnabledThenError() = runTest {
        feature.fooFeature().setRawStoredState(State(minSupportedVersion = APP_VERSION + 1))

        val outcome = EnableFeatureFlagQuackAction(flags).runWithName("testFeature.fooFeature")

        assertTrue(outcome is Outcome.Error)
        assertFalse(feature.fooFeature().isEnabled())
    }

    @Test
    fun namesContainParentAndSubFeatures() {
        assertEquals(listOf("testFeature", "testFeature.fooFeature"), flags.names)
    }

    private suspend fun QuackAction.runWithName(name: String): Outcome {
        @Suppress("UNCHECKED_CAST")
        val nameParam = params.single() as QuackAction.Param<String>
        return run(args().with(nameParam, name), NoOpOutput)
    }

    private object NoOpOutput : Output {
        override suspend fun log(message: String, data: String?) = Unit
    }

    interface TestFeature {
        @DefaultValue(DefaultFeatureValue.FALSE)
        fun self(): Toggle

        @DefaultValue(DefaultFeatureValue.FALSE)
        fun fooFeature(): Toggle
    }

    private companion object {
        const val APP_VERSION = 10
    }
}
