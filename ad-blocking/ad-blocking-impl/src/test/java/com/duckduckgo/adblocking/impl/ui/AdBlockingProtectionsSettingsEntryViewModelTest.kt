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

package com.duckduckgo.adblocking.impl.ui

import androidx.lifecycle.LifecycleOwner
import app.cash.turbine.test
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.adblocking.impl.ui.AdBlockingProtectionsSettingsEntryViewModel.Command.OpenSettings
import com.duckduckgo.adblocking.impl.ui.AdBlockingProtectionsSettingsEntryViewModel.Command.OpenSkipSponsoredContent
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.settings.api.promo.SettingsPromoBadge
import com.duckduckgo.settings.api.promo.SettingsPromoId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class AdBlockingProtectionsSettingsEntryViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val statusChecker: AdBlockingStatusChecker = mock()
    private val lifecycleOwner: LifecycleOwner = mock()
    private val promoBadge = FakeSettingsPromoBadge()

    private fun createViewModel() = AdBlockingProtectionsSettingsEntryViewModel(
        statusChecker,
        coroutineRule.testDispatcherProvider,
        promoBadge,
    )

    @Test
    fun whenSettingsVisibleThenVisible() = runTest {
        whenever(statusChecker.observeSettingsVisible()).thenReturn(flowOf(true))

        val viewModel = createViewModel()
        viewModel.onStart(lifecycleOwner)

        viewModel.viewState.test {
            assertTrue(awaitItem().isVisible)
        }
    }

    @Test
    fun whenSettingsNotVisibleThenNotVisible() = runTest {
        whenever(statusChecker.observeSettingsVisible()).thenReturn(flowOf(false))

        val viewModel = createViewModel()
        viewModel.onStart(lifecycleOwner)

        viewModel.viewState.test {
            assertFalse(awaitItem().isVisible)
        }
    }

    @Test
    fun whenSettingClickedThenSendsOpenSettingsCommand() = runTest {
        val viewModel = createViewModel()

        viewModel.commands().test {
            viewModel.onSettingClicked()

            assertTrue(awaitItem() is OpenSettings)
        }
    }

    @Test
    fun whenSkipSponsoredContentBadgeShowsThenTheNewBadgeShows() = runTest {
        whenever(statusChecker.observeSettingsVisible()).thenReturn(flowOf(true))
        promoBadge.badged.value = true

        val viewModel = createViewModel()
        viewModel.onStart(lifecycleOwner)

        viewModel.viewState.test {
            assertTrue(awaitItem().showNewBadge)
        }
    }

    @Test
    fun whenSettingClickedWhileBadgedThenActedOnIsReportedAndTheHighlightedSettingOpens() = runTest {
        whenever(statusChecker.observeSettingsVisible()).thenReturn(flowOf(true))
        promoBadge.badged.value = true
        val viewModel = createViewModel()
        viewModel.onStart(lifecycleOwner)

        viewModel.commands().test {
            viewModel.onSettingClicked()

            assertEquals(OpenSkipSponsoredContent, awaitItem())
        }
        assertEquals(listOf(SettingsPromoId.SKIP_SPONSORED_CONTENT), promoBadge.tapped)
    }

    @Test
    fun whenSettingClickedWhileNotBadgedThenSettingsOpenAndNothingIsReported() = runTest {
        whenever(statusChecker.observeSettingsVisible()).thenReturn(flowOf(true))
        val viewModel = createViewModel()
        viewModel.onStart(lifecycleOwner)

        viewModel.commands().test {
            viewModel.onSettingClicked()

            assertEquals(OpenSettings, awaitItem())
        }
        assertTrue(promoBadge.tapped.isEmpty())
    }

    private class FakeSettingsPromoBadge : SettingsPromoBadge {
        val badged = MutableStateFlow(false)
        val tapped = mutableListOf<SettingsPromoId>()

        override fun showBadge(id: SettingsPromoId): Flow<Boolean> = badged

        override fun onBadgedRowTapped(id: SettingsPromoId) {
            tapped += id
        }
    }
}
