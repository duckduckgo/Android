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
package com.duckduckgo.pagetranslation.impl.banner

import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import com.duckduckgo.pagetranslation.impl.session.SessionState
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class BannerProgressSourceTest {

    private val pair = LanguagePair("es", "en")
    private val offers = MutableStateFlow<TranslationOffer>(TranslationOffer.Translate(pair, withBanner = true))
    private val sessionStates = MutableStateFlow<SessionState>(SessionState.Idle)
    private val silent = MutableStateFlow(false)

    private val tabTranslation: TabTranslation = mock {
        on { state } doReturn sessionStates
        on { offer } doReturn offers
        on { isSilent } doReturn silent
    }
    private val manifestStore: ModelsManifestStore = mock()
    private val testee = RealBannerProgressSource(tabTranslation, manifestStore)

    private fun TestScope.collected(): List<BannerPhase> {
        val phases = mutableListOf<BannerPhase>()
        testee.phase.onEach { phases += it }.launchIn(backgroundScope)
        runCurrent()
        return phases
    }

    private fun TestScope.collectedProgress(): List<Float> {
        val values = mutableListOf<Float>()
        testee.progress.onEach { values += it }.launchIn(backgroundScope)
        runCurrent()
        return values
    }

    private fun manifestWithSize(bytes: Long?) = runBlocking {
        val manifest = bytes?.let {
            ModelsManifest(
                schemaVersion = 1,
                baseUrl = "https://example.test",
                models = mapOf(pair.key to ModelsManifest.TranslationModel("es", "en", "1", "tiny", it, emptyMap())),
            )
        }
        whenever(manifestStore.readManifest()).thenReturn(manifest)
    }

    @Test
    fun whenNothingRunsThenIdle() = runTest {
        assertEquals(listOf<BannerPhase>(BannerPhase.Idle), collected())
    }

    @Test
    fun whenSessionIsDownloadingThenDownloadingWithManifestSize() = runTest {
        manifestWithSize(23_000_000)
        sessionStates.value = SessionState.Downloading(progress = 0f)

        assertEquals(listOf(BannerPhase.Downloading(pair, 23_000_000)), collected())
    }

    @Test
    fun whenManifestIsMissingThenDownloadingWithoutSize() = runTest {
        manifestWithSize(null)
        sessionStates.value = SessionState.Downloading(progress = 0f)

        assertEquals(listOf(BannerPhase.Downloading(pair, null)), collected())
    }

    @Test
    fun whenThereIsNoPairThenIdle() = runTest {
        offers.value = TranslationOffer.None
        sessionStates.value = SessionState.Translating(progress = 0.9f)

        assertEquals(listOf<BannerPhase>(BannerPhase.Idle), collected())
    }

    @Test
    fun whenTheTranslationIsSilentThenIdle() = runTest {
        silent.value = true
        sessionStates.value = SessionState.Translating(progress = 0.5f)

        assertEquals(listOf<BannerPhase>(BannerPhase.Idle), collected())
        assertEquals(listOf(0f), collectedProgress())
    }

    @Test
    fun whenTheOfferHasNoBannerThenProgressStillShows() = runTest {
        offers.value = TranslationOffer.Translate(pair, withBanner = false)
        sessionStates.value = SessionState.Translating(progress = 0.5f)

        assertEquals(listOf<BannerPhase>(BannerPhase.Translating(pair)), collected())
    }

    @Test
    fun whenDownloadHandsOverToTranslatingThenNeverIdle() = runTest {
        manifestWithSize(1)
        sessionStates.value = SessionState.Downloading(progress = 0f)
        val phases = collected()

        sessionStates.value = SessionState.Downloading(progress = 0.4f)
        runCurrent()
        sessionStates.value = SessionState.Translating(progress = 0.8f)
        runCurrent()
        sessionStates.value = SessionState.Translating(progress = 0.9f)
        runCurrent()

        assertEquals(listOf(BannerPhase.Downloading(pair, 1), BannerPhase.Translating(pair)), phases)
    }

    @Test
    fun whenInstalledPackIsTranslatingThenOnlyTranslating() = runTest {
        sessionStates.value = SessionState.Translating(progress = 0f)

        assertEquals(listOf(BannerPhase.Translating(pair)), collected())
    }

    @Test
    fun whenDownloadFailsOrIsDeclinedThenIdle() = runTest {
        sessionStates.value = SessionState.Downloading(progress = 0.2f)
        val phases = collected()

        sessionStates.value = SessionState.Idle
        runCurrent()

        assertEquals(listOf(BannerPhase.Downloading(pair, null), BannerPhase.Idle), phases)
    }

    @Test
    fun whenTranslatingFailsPartWayThenIdleRatherThanTranslated() = runTest {
        sessionStates.value = SessionState.Translating(progress = 0.5f)
        val phases = collected()

        sessionStates.value = SessionState.PartlyTranslated
        runCurrent()

        assertEquals(listOf(BannerPhase.Translating(pair), BannerPhase.Idle), phases)
    }

    @Test
    fun whenSessionFinishesTranslatingThenTranslated() = runTest {
        sessionStates.value = SessionState.Translating(progress = 0.9f)
        val phases = collected()

        sessionStates.value = SessionState.Translated
        runCurrent()

        assertEquals(listOf(BannerPhase.Translating(pair), BannerPhase.Translated(pair)), phases)
    }

    @Test
    fun whenNothingRunsThenProgressIsZero() = runTest {
        assertEquals(listOf(0f), collectedProgress())
    }

    @Test
    fun whenTicksArriveThenProgressIsEmittedWithoutAPhaseChange() = runTest {
        sessionStates.value = SessionState.Downloading(progress = 0.1f)
        val phases = collected()
        val values = collectedProgress()

        sessionStates.value = SessionState.Downloading(progress = 0.3f)
        runCurrent()
        sessionStates.value = SessionState.Downloading(progress = 0.5f)
        runCurrent()

        assertEquals(listOf(0.1f, 0.3f, 0.5f), values)
        assertEquals(1, phases.size)
    }

    @Test
    fun whenDownloadHandsOverToTranslatingThenProgressStartsAgainFromZero() = runTest {
        sessionStates.value = SessionState.Downloading(progress = 0.4f)
        val values = collectedProgress()

        sessionStates.value = SessionState.Downloading(progress = 1f)
        runCurrent()
        sessionStates.value = SessionState.Translating(progress = 0f)
        runCurrent()
        sessionStates.value = SessionState.Translating(progress = 0.5f)
        runCurrent()

        assertEquals(listOf(0.4f, 1f, 0f, 0.5f), values)
    }

    @Test
    fun whenRunEndsThenProgressResetsToZero() = runTest {
        sessionStates.value = SessionState.Translating(progress = 0.9f)
        val values = collectedProgress()

        sessionStates.value = SessionState.Translated
        runCurrent()

        assertEquals(listOf(0.9f, 0f), values)
    }

    @Test
    fun whenThereIsNoPairThenProgressIsZero() = runTest {
        offers.value = TranslationOffer.None
        sessionStates.value = SessionState.Translating(progress = 0.5f)

        assertEquals(listOf(0f), collectedProgress())
    }
}
