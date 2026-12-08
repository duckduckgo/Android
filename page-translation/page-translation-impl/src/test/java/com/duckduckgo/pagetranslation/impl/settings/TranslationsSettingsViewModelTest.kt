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

package com.duckduckgo.pagetranslation.impl.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.pagetranslation.impl.language.DeviceLanguages
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackScheduler
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest.TranslationModel
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.verifyCountAndDaily
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsViewState.PackRow
import com.duckduckgo.pagetranslation.impl.store.TranslationPreferencesStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TranslationsSettingsViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val askToTranslate = MutableStateFlow(true)
    private val installedPairs = MutableStateFlow<Set<LanguagePair>>(emptySet())
    private var manifest: ModelsManifest? = null

    private val preferencesStore = object : TranslationPreferencesStore {
        override val askToTranslatePages: Flow<Boolean> = askToTranslate

        override suspend fun setAskToTranslatePages(enabled: Boolean) {
            askToTranslate.value = enabled
        }
    }
    private val pixel: Pixel = mock()
    private val scheduler: LanguagePackScheduler = mock()
    private val manifestStore: ModelsManifestStore = mock()
    private val deviceLanguages = object : DeviceLanguages {
        override fun get(): List<String> = listOf("en")

        override fun displayName(languageCode: String) = NAMES.getValue(languageCode)
    }
    private val viewModelStore = ViewModelStore()

    private lateinit var testee: TranslationsSettingsViewModel

    @Before
    fun setUp() = runTest {
        whenever(scheduler.getInstalledPairsFlow()).thenReturn(installedPairs)
        whenever(manifestStore.readManifest()).thenAnswer { manifest }
        testee = ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = TranslationsSettingsViewModel(
                    preferencesStore,
                    scheduler,
                    manifestStore,
                    deviceLanguages,
                    coroutineRule.testDispatcherProvider,
                    PageTranslationPixels(pixel),
                ) as T
            },
        )[TranslationsSettingsViewModel::class.java]
    }

    @Test
    fun whenNoPackIsInstalledThenTheListIsEmptyAndAskToTranslateFollowsTheSetting() = runTest {
        val state = testee.viewState.first()

        assertTrue(state.askToTranslate)
        assertTrue(state.packs.isEmpty())
    }

    @Test
    fun whenAPackIsInstalledThenItsRowHasTheLanguageNameAndTheManifestSize() = runTest {
        manifest = manifestOf(SPANISH to 23_000_000L)
        installedPairs.value = setOf(SPANISH)

        assertEquals(listOf(PackRow(SPANISH, "Spanish", 23_000_000L)), testee.viewState.first().packs)
    }

    @Test
    fun whenTheManifestHasNoEntryThenTheRowHasNoSize() = runTest {
        manifest = null
        installedPairs.value = setOf(SPANISH)

        assertEquals(listOf(null), testee.viewState.first().packs.map { it.sizeBytes })
    }

    @Test
    fun whenSeveralPacksAreInstalledThenRowsAreSortedByLanguageName() = runTest {
        installedPairs.value = setOf(SPANISH, GERMAN, FRENCH)

        assertEquals(listOf("French", "German", "Spanish"), testee.viewState.first().packs.map { it.title })
    }

    @Test
    fun whenLanguageNamesDifferInCaseThenRowsAreSortedIgnoringCase() = runTest {
        installedPairs.value = setOf(LanguagePair("zu", "en"), SPANISH, LanguagePair("ab", "en"))

        assertEquals(listOf("abkhaz", "Spanish", "Zulu"), testee.viewState.first().packs.map { it.title })
    }

    @Test
    fun whenAPackIsInstalledLaterThenTheStateAddsItsRow() = runTest {
        testee.viewState.test {
            assertTrue(awaitItem().packs.isEmpty())

            installedPairs.value = setOf(SPANISH)

            assertEquals(listOf("Spanish"), awaitItem().packs.map { it.title })
        }
    }

    @Test
    fun whenAskToTranslateIsToggledOffThenItIsSavedAndTheStateFollows() = runTest {
        testee.viewState.test {
            assertTrue(awaitItem().askToTranslate)

            testee.onAskToTranslateToggled(false)
            pixel.verifyCountAndDaily("settings_ask_toggled", mapOf("enabled" to "false"))

            assertFalse(awaitItem().askToTranslate)
            assertFalse(askToTranslate.value)
        }
    }

    @Test
    fun whenAPackIsDeletedThenItsRowGoesAtOnceAndTheUndoIsPending() = runTest {
        installedPairs.value = setOf(SPANISH, FRENCH)

        testee.onDeleteClicked(SPANISH)

        verify(scheduler).delete(SPANISH)
        val state = testee.viewState.first()
        assertEquals(listOf("French"), state.packs.map { it.title })
        assertEquals(SPANISH, state.pendingUndo)
    }

    @Test
    fun whenTheDeleteIsUndoneThenThePackIsRestoredAndNotConfirmed() = runTest {
        installedPairs.value = setOf(SPANISH)
        testee.onDeleteClicked(SPANISH)

        testee.onUndoClicked(SPANISH)

        verify(scheduler).undoDelete(SPANISH)
        pixel.verifyCountAndDaily("settings_pack_delete_undone", mapOf("pair" to SPANISH.key))
        verify(scheduler, never()).confirmDelete(any())
        val state = testee.viewState.first()
        assertEquals(listOf("Spanish"), state.packs.map { it.title })
        assertNull(state.pendingUndo)
    }

    @Test
    fun whenTheUndoExpiresThenTheDeleteIsConfirmedOnceAndNothingIsPending() = runTest {
        testee.onDeleteClicked(SPANISH)

        testee.onUndoExpired(SPANISH)
        testee.onUndoExpired(SPANISH)

        verify(scheduler).confirmDelete(SPANISH)
        pixel.verifyCountAndDaily("settings_pack_deleted", mapOf("pair" to SPANISH.key))
        verify(scheduler, never()).undoDelete(any())
        assertNull(testee.viewState.first().pendingUndo)
    }

    @Test
    fun whenTheUndoExpiresAfterAnUndoThenNothingIsConfirmed() = runTest {
        testee.onDeleteClicked(SPANISH)
        testee.onUndoClicked(SPANISH)

        testee.onUndoExpired(SPANISH)

        verify(scheduler, never()).confirmDelete(any())
    }

    @Test
    fun whenTheScreenIsRecreatedWhileTheUndoIsPendingThenTheNewStateStillOffersIt() = runTest {
        installedPairs.value = setOf(SPANISH)
        testee.onDeleteClicked(SPANISH)

        val firstScreen = testee.viewState.first()
        val recreatedScreen = testee.viewState.first()

        assertEquals(SPANISH, firstScreen.pendingUndo)
        assertEquals(SPANISH, recreatedScreen.pendingUndo)
        verify(scheduler, never()).confirmDelete(any())
    }

    @Test
    fun whenASecondPackIsDeletedThenTheFirstIsConfirmedOnceAndTheSecondIsPending() = runTest {
        installedPairs.value = setOf(SPANISH, FRENCH)
        testee.onDeleteClicked(SPANISH)

        testee.onDeleteClicked(FRENCH)
        testee.onUndoExpired(SPANISH)

        verify(scheduler).confirmDelete(SPANISH)
        pixel.verifyCountAndDaily("settings_pack_deleted", mapOf("pair" to SPANISH.key))
        verify(scheduler, never()).confirmDelete(FRENCH)
        val state = testee.viewState.first()
        assertTrue(state.packs.isEmpty())
        assertEquals(FRENCH, state.pendingUndo)
    }

    @Test
    fun whenAnOlderPackUndoArrivesAfterASecondDeleteThenItIsIgnored() = runTest {
        installedPairs.value = setOf(SPANISH, FRENCH)
        testee.onDeleteClicked(SPANISH)
        testee.onDeleteClicked(FRENCH)

        testee.onUndoClicked(SPANISH)

        verify(scheduler, never()).undoDelete(any())
        assertEquals(FRENCH, testee.viewState.first().pendingUndo)
    }

    @Test
    fun whenAConfirmedDeletedPackIsInstalledAgainThenItsRowReappears() = runTest {
        installedPairs.value = setOf(SPANISH)
        testee.onDeleteClicked(SPANISH)
        testee.onUndoExpired(SPANISH)
        installedPairs.value = emptySet()

        installedPairs.value = setOf(SPANISH)

        assertEquals(listOf("Spanish"), testee.viewState.first().packs.map { it.title })
    }

    @Test
    fun whenTheInstalledSetStillHasADeletedPackThenItsRowStaysHidden() = runTest {
        installedPairs.value = setOf(SPANISH, FRENCH)
        testee.onDeleteClicked(SPANISH)
        testee.onUndoExpired(SPANISH)

        installedPairs.value = setOf(SPANISH, FRENCH)

        assertEquals(listOf("French"), testee.viewState.first().packs.map { it.title })
    }

    @Test
    fun whenTheScreenIsLeftWithAPendingDeleteThenItIsConfirmed() = runTest {
        testee.onDeleteClicked(SPANISH)

        viewModelStore.clear()

        verify(scheduler).confirmDelete(SPANISH)
        pixel.verifyCountAndDaily("settings_pack_deleted", mapOf("pair" to SPANISH.key))
        verify(scheduler, never()).confirmDelete(FRENCH)
    }

    @Test
    fun whenTheScreenIsLeftWithoutAPendingDeleteThenNothingIsConfirmed() = runTest {
        viewModelStore.clear()

        verify(scheduler, never()).confirmDelete(any())
    }

    private fun manifestOf(vararg sizes: Pair<LanguagePair, Long>) = ModelsManifest(
        schemaVersion = 1,
        baseUrl = "https://example.com",
        models = sizes.associate { (pair, bytes) ->
            pair.key to TranslationModel(pair.source, pair.target, "1", "base", bytes, emptyMap())
        },
    )

    private companion object {
        val SPANISH = LanguagePair("es", "en")
        val FRENCH = LanguagePair("fr", "en")
        val GERMAN = LanguagePair("de", "en")
        val NAMES = mapOf("es" to "Spanish", "fr" to "French", "de" to "German", "zu" to "Zulu", "ab" to "abkhaz")
    }
}
