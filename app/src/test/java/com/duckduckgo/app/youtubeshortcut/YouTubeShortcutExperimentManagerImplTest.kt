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

package com.duckduckgo.app.youtubeshortcut

import android.annotation.SuppressLint
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutToggles.YouTubeShortcutCohorts
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@SuppressLint("DenyListedApi")
class YouTubeShortcutExperimentManagerImplTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val toggles: YouTubeShortcutToggles = FakeFeatureToggleFactory.create(YouTubeShortcutToggles::class.java)

    private val testee = YouTubeShortcutExperimentManagerImpl(
        toggles = toggles,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
    )

    @Test
    fun `when kill switch is off then user is not enrolled`() = runTest {
        givenKillSwitch(enabled = false)
        givenCohortWins(YouTubeShortcutCohorts.TREATMENT)

        testee.enroll()

        assertFalse(toggles.youTubeShortcutPromptExperiment().isEnrolled())
        assertFalse(testee.isTreatment())
    }

    @Test
    fun `when treatment cohort wins then user is in treatment`() = runTest {
        givenKillSwitch(enabled = true)
        givenCohortWins(YouTubeShortcutCohorts.TREATMENT)

        testee.enroll()

        assertTrue(testee.isTreatment())
    }

    @Test
    fun `when control cohort wins then user is not in treatment`() = runTest {
        givenKillSwitch(enabled = true)
        givenCohortWins(YouTubeShortcutCohorts.CONTROL)

        testee.enroll()

        assertTrue(toggles.youTubeShortcutPromptExperiment().isEnrolledAndEnabled(YouTubeShortcutCohorts.CONTROL))
        assertFalse(testee.isTreatment())
    }

    @Test
    fun `when never enrolled then user is not in treatment`() = runTest {
        givenKillSwitch(enabled = true)
        givenCohortWins(YouTubeShortcutCohorts.TREATMENT)

        assertFalse(testee.isTreatment())
        assertFalse(toggles.youTubeShortcutPromptExperiment().isEnrolled())
    }

    @Test
    fun `when kill switch is turned off after enrolling in treatment then user is no longer in treatment`() = runTest {
        givenKillSwitch(enabled = true)
        givenCohortWins(YouTubeShortcutCohorts.TREATMENT)
        testee.enroll()

        givenKillSwitch(enabled = false)

        assertFalse(testee.isTreatment())
    }

    private fun givenKillSwitch(enabled: Boolean) {
        toggles.self().setRawStoredState(Toggle.State(enable = enabled))
    }

    private fun givenCohortWins(winner: YouTubeShortcutCohorts) {
        toggles.youTubeShortcutPromptExperiment().setRawStoredState(
            Toggle.State(
                remoteEnableState = true,
                enable = true,
                cohorts = YouTubeShortcutCohorts.entries.map {
                    Toggle.State.Cohort(name = it.cohortName, weight = if (it == winner) 1 else 0)
                },
            ),
        )
    }
}
