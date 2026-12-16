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

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.AppInstallTimeProvider
import com.duckduckgo.promptscoordinator.api.ModalEvaluator.EvaluationResult
import com.duckduckgo.settings.impl.promo.SettingsPromoState.Showing
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsPromoModalEvaluatorTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val pluginPoint = FakePluginPoint()
    private val promo = FakePromo()

    private val engine by lazy {
        RealSettingsPromoEngine(
            plugins = pluginPoint,
            store = SettingsPromoStore(
                PreferenceDataStoreFactory.create(
                    scope = coroutineRule.testScope,
                    produceFile = { File(tempFolder.root, "settings_promo_test.preferences_pb") },
                ),
            ),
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

    private val evaluator by lazy { SettingsPromoModalEvaluator(engine) }

    @Test
    fun whenNoPromoIsLiveAndOneIsEligibleThenItStartsAndReportsModalShown() = runTest {
        pluginPoint.plugins = listOf(promo)

        assertEquals(EvaluationResult.ModalShown, evaluator.evaluate())

        assertSame(promo, (engine.state.value as Showing).promo)
    }

    @Test
    fun whenAPromoIsAlreadyLiveThenItSkipsAndThePromoStaysLive() = runTest {
        pluginPoint.plugins = listOf(promo)
        evaluator.evaluate()

        assertEquals(EvaluationResult.Skipped, evaluator.evaluate())

        assertSame(promo, (engine.state.value as Showing).promo)
    }

    @Test
    fun whenNothingIsEligibleThenItSkips() = runTest {
        pluginPoint.plugins = listOf(promo)
        promo.candidate = false

        assertEquals(EvaluationResult.Skipped, evaluator.evaluate())

        assertEquals(SettingsPromoState.None, engine.state.value)
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val INSTALLED_AT = 1_000_000_000_000L
    }
}
