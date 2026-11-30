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

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.app.browser.addtohome.AddToHomeCapabilityDetector
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class RealYouTubeShortcutPromptTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val experimentManager: YouTubeShortcutExperimentManager = mock()
    private val duckPlayer: DuckPlayer = mock()
    private val addToHomeCapabilityDetector: AddToHomeCapabilityDetector = mock()
    private val sharedPreferencesProvider: SharedPreferencesProvider = mock()

    private val testee = RealYouTubeShortcutPrompt(
        experimentManager = experimentManager,
        duckPlayer = duckPlayer,
        addToHomeCapabilityDetector = addToHomeCapabilityDetector,
        sharedPreferencesProvider = sharedPreferencesProvider,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
    )

    @Before
    fun setup() {
        whenever(sharedPreferencesProvider.getSharedPreferences(any(), any(), any())).thenReturn(InMemorySharedPreferences())
        whenever(duckPlayer.isYouTubeUrl(any())).thenAnswer { (it.arguments[0] as Uri).host == "m.youtube.com" }
    }

    @Test
    fun `when treatment user visits youtube for the first time then prompt is claimed`() = runTest {
        givenTreatment(true)
        givenAddToHomeSupported(true)

        assertTrue(testee.claimPromptFor(YOUTUBE_URL))
        assertTrue(testee.hasPromptBeenShown())
    }

    @Test
    fun `when prompt was already claimed then it is not claimed again`() = runTest {
        givenTreatment(true)
        givenAddToHomeSupported(true)
        testee.claimPromptFor(YOUTUBE_URL)

        assertFalse(testee.claimPromptFor(YOUTUBE_URL))
    }

    @Test
    fun `when url is not youtube then prompt is not claimed`() = runTest {
        givenTreatment(true)
        givenAddToHomeSupported(true)

        assertFalse(testee.claimPromptFor("https://example.com"))
        assertFalse(testee.hasPromptBeenShown())
    }

    @Test
    fun `when user is not in treatment then prompt is not claimed`() = runTest {
        givenTreatment(false)
        givenAddToHomeSupported(true)

        assertFalse(testee.claimPromptFor(YOUTUBE_URL))
        assertFalse(testee.hasPromptBeenShown())
    }

    @Test
    fun `when launcher cannot pin shortcuts then prompt is not claimed`() = runTest {
        givenTreatment(true)
        givenAddToHomeSupported(false)

        assertFalse(testee.claimPromptFor(YOUTUBE_URL))
        assertFalse(testee.hasPromptBeenShown())
    }

    private suspend fun givenTreatment(isTreatment: Boolean) {
        whenever(experimentManager.isTreatment()).thenReturn(isTreatment)
    }

    private fun givenAddToHomeSupported(supported: Boolean) {
        whenever(addToHomeCapabilityDetector.isAddToHomeSupported()).thenReturn(supported)
    }

    companion object {
        private const val YOUTUBE_URL = "https://m.youtube.com/watch?v=abc"
    }
}
