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

package com.duckduckgo.adblocking.impl.segmentskip.promo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.adblocking.impl.segmentskip.RealSegmentSkipUserPreferences
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipFeature
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class SkipSponsoredContentSettingsPromoPluginTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val dataStore: DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            scope = coroutineRule.testScope,
            produceFile = { context.preferencesDataStoreFile("skip_sponsored_content_promo_test") },
        )

    private val feature = FakeFeatureToggleFactory.create(SegmentSkipFeature::class.java)
    private val preferences = RealSegmentSkipUserPreferences(dataStore, coroutineRule.testScope, feature)
    private val testee = SkipSponsoredContentSettingsPromoPlugin(feature, preferences)

    @Test
    fun whenNeitherMvpNorSoftLaunchThenNotCandidate() = runTest {
        setFlags(mvp = false, softLaunch = false)

        assertFalse(testee.isCandidate())
    }

    @Test
    fun whenSoftLaunchAndNoStoredModeThenCandidate() = runTest {
        setFlags(mvp = false, softLaunch = true)

        assertTrue(testee.isCandidate())
    }

    @Test
    fun whenSoftLaunchAndUserChoseOffThenNotCandidate() = runTest {
        setFlags(mvp = false, softLaunch = true)
        preferences.setMode(SegmentSkipMode.OFF)

        assertFalse(testee.isCandidate())
    }

    @Test
    fun whenSoftLaunchAndUserChoseAnOnModeThenNotCandidate() = runTest {
        setFlags(mvp = false, softLaunch = true)
        for (mode in listOf(SegmentSkipMode.ALWAYS_ASK, SegmentSkipMode.ALWAYS_SKIP)) {
            preferences.setMode(mode)

            assertFalse(testee.isCandidate())
        }
    }

    @Test
    fun whenMvpAndNoStoredModeThenNotCandidate() = runTest {
        setFlags(mvp = true, softLaunch = false)

        assertFalse(testee.isCandidate())
    }

    @Test
    fun whenReadFailsThenNotCandidateEvenThoughModeReportsOff() = runTest {
        setFlags(mvp = false, softLaunch = true)
        val failingStore: DataStore<Preferences> = mock()
        whenever(failingStore.data).thenReturn(flow { throw IOException() })
        val failingPreferences = RealSegmentSkipUserPreferences(failingStore, coroutineRule.testScope, feature)
        val plugin = SkipSponsoredContentSettingsPromoPlugin(feature, failingPreferences)

        assertEquals(SegmentSkipMode.OFF, failingPreferences.modeFlow().first())
        assertFalse(plugin.isCandidate())
    }

    private fun setFlags(mvp: Boolean, softLaunch: Boolean) {
        feature.mvpEnabled().setRawStoredState(Toggle.State(remoteEnableState = mvp))
        feature.softLaunchEnabled().setRawStoredState(Toggle.State(remoteEnableState = softLaunch))
    }
}
