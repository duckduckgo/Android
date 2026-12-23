/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.app.global.view

import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.Event
import app.cash.turbine.test
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker.WebViewCapability.DeleteBrowsingData
import com.duckduckgo.app.fire.ManualDataClearing
import com.duckduckgo.app.fire.store.FireDataStore
import com.duckduckgo.app.fire.wideevents.DataClearingWideEvent
import com.duckduckgo.app.firebutton.FireButtonStore
import com.duckduckgo.app.global.events.db.UserEventKey
import com.duckduckgo.app.global.events.db.UserEventsStore
import com.duckduckgo.app.global.view.SingleTabFireDialogViewModel.Command
import com.duckduckgo.app.pixels.AppPixelName.FIRE_DIALOG_ANIMATION
import com.duckduckgo.app.pixels.AppPixelName.FIRE_DIALOG_CLEAR_PRESSED
import com.duckduckgo.app.pixels.AppPixelName.FIRE_DIALOG_CLEAR_PRESSED_DAILY
import com.duckduckgo.app.pixels.AppPixelName.FIRE_DIALOG_CLEAR_SINGLE_TAB_PRESSED
import com.duckduckgo.app.pixels.AppPixelName.FIRE_DIALOG_CLEAR_SINGLE_TAB_PRESSED_DAILY
import com.duckduckgo.app.pixels.AppPixelName.FIRE_DIALOG_SHOWN
import com.duckduckgo.app.pixels.AppPixelName.PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING
import com.duckduckgo.app.pixels.AppPixelName.PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING_DAILY
import com.duckduckgo.app.settings.clear.FireAnimation
import com.duckduckgo.app.settings.clear.FireClearOption
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter.FIRE_ANIMATION
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.inactive.FakeInactiveTabsPolicy
import com.duckduckgo.app.tabs.inactive.InactiveTabsRule
import com.duckduckgo.app.tabs.inactive.NOW
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin.InactiveTabs
import com.duckduckgo.downloads.api.DownloadsRepository
import com.duckduckgo.downloads.api.model.DownloadItem
import com.duckduckgo.downloads.store.DownloadStatus
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class SingleTabFireDialogViewModelTest {
    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private lateinit var testee: SingleTabFireDialogViewModel

    private val mockFireDataStore: FireDataStore = mock()
    private val mockDataClearing: ManualDataClearing = mock()
    private val mockDataClearingWideEvent: DataClearingWideEvent = mock()
    private val mockPixel: Pixel = mock()
    private val mockSettingsDataStore: SettingsDataStore = mock()
    private val mockUserEventsStore: UserEventsStore = mock()
    private val mockFireButtonStore: FireButtonStore = mock()
    private val mockDispatcherProvider: DispatcherProvider = mock()
    private val mockTabRepository: TabRepository = mock()
    private val mockFireTabRepository: TabRepository = mock()
    private val mockTabRepositoryProvider: BrowserModeDataProvider<TabRepository> = mock()
    private val mockFireModeAvailability: FireModeAvailability = mock()
    private val mockWebViewCapabilityChecker: WebViewCapabilityChecker = mock()
    private val mockDownloadsRepository: DownloadsRepository = mock()
    private val mockDuckChat: DuckChat = mock()
    private val mockDuckAiChatStore: DuckAiChatStore = mock()
    private val inactiveTabsPolicy = FakeInactiveTabsPolicy(InactiveTabsRule.MoveAfter(days = 21, cutoff = NOW.minusDays(21)))
    private val selectedTabFlow = MutableStateFlow<TabEntity?>(null)

    @Before
    fun setup() {
        whenever(mockTabRepository.flowSelectedTab).thenReturn(selectedTabFlow)
        whenever(mockFireModeAvailability.isAvailable()).thenReturn(true)
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.REGULAR)).thenReturn(mockTabRepository)
        whenever(mockTabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockFireTabRepository)
        whenever(mockDispatcherProvider.io()).thenReturn(coroutineTestRule.testDispatcherProvider.io())
        whenever(mockSettingsDataStore.selectedFireAnimation).thenReturn(FireAnimation.HeroFire)
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(true)

        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)

        runTest {
            whenever(mockFireDataStore.isManualClearOptionSelected(FireClearOption.DUCKAI_CHATS)).thenReturn(false)
            whenever(mockFireDataStore.getManualClearOptions()).thenReturn(emptySet())
            whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(false)
            whenever(mockDownloadsRepository.getDownloads()).thenReturn(emptyList())
            whenever(mockDataClearing.clearSingleTabData(any(), any(), any())).thenReturn(ClearDataResult.Success)
            whenever(mockDataClearing.clearTabContextualChat(any(), any())).thenReturn(ClearDataResult.Success)
        }
    }

    private fun createViewModel(browserMode: BrowserMode = BrowserMode.REGULAR) = SingleTabFireDialogViewModel(
        fireDataStore = mockFireDataStore,
        dataClearing = mockDataClearing,
        dataClearingWideEvent = mockDataClearingWideEvent,
        pixel = mockPixel,
        settingsDataStore = mockSettingsDataStore,
        userEventsStore = mockUserEventsStore,
        fireButtonStore = mockFireButtonStore,
        dispatcherProvider = mockDispatcherProvider,
        tabRepository = mockTabRepository,
        tabRepositoryProvider = mockTabRepositoryProvider,
        fireModeAvailability = mockFireModeAvailability,
        webViewCapabilityChecker = mockWebViewCapabilityChecker,
        downloadsRepository = mockDownloadsRepository,
        duckChat = mockDuckChat,
        browserMode = browserMode,
        duckAiChatStore = mockDuckAiChatStore,
        inactiveTabsPolicy = inactiveTabsPolicy,
    )

    // region Initialization

    @Test
    fun `when initialized without origin then viewState emits Loading`() = runTest {
        testee = createViewModel()

        testee.viewState.test {
            val state = awaitItem()

            assertTrue(state is SingleTabFireDialogViewModel.ViewState.Loading)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when initialized with origin then viewState emits init values`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.stateData.isDuckAiChatsSelected)
            assertFalse(state.stateData.isSingleTabEnabled)
            assertEquals(FireDialogOrigin.Browser, state.origin)
            assertTrue(state.isSiteDataSubtitleVisible)
            assertFalse(state.isDownloadsSubtitleVisible)
            assertTrue(testee.shouldRestartAfterClearing)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when duck ai chats selected in data store then viewState reflects selection`() = runTest {
        whenever(mockFireDataStore.isManualClearOptionSelected(FireClearOption.DUCKAI_CHATS)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.stateData.isDuckAiChatsSelected)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when duck ai chats not selected in data store then viewState reflects deselection`() = runTest {
        whenever(mockFireDataStore.isManualClearOptionSelected(FireClearOption.DUCKAI_CHATS)).thenReturn(false)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.stateData.isDuckAiChatsSelected)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete browsing data is supported then single tab is enabled`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.stateData.isSingleTabEnabled)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete browsing data is not supported then single tab is disabled`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(false)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.stateData.isSingleTabEnabled)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when shown count is 0 then showSiteDataSubtitle is true`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isSiteDataSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when shown count is 1 then showSiteDataSubtitle is true`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(1)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isSiteDataSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when shown count is 2 then showSiteDataSubtitle is false`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(2)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isSiteDataSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when shown count is greater than 2 then showSiteDataSubtitle is false`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(5)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isSiteDataSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when started downloads exist then showDownloadsSubtitle is true`() = runTest {
        whenever(mockDownloadsRepository.getDownloads()).thenReturn(
            listOf(
                DownloadItem(
                    downloadId = 1L,
                    downloadStatus = DownloadStatus.STARTED,
                    fileName = "file.zip",
                    contentLength = 1000L,
                    createdAt = "2025-12-15",
                    filePath = "/path/file.zip",
                ),
            ),
        )
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDownloadsSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when no started downloads exist then showDownloadsSubtitle is false`() = runTest {
        whenever(mockDownloadsRepository.getDownloads()).thenReturn(
            listOf(
                DownloadItem(
                    downloadId = 1L,
                    downloadStatus = DownloadStatus.FINISHED,
                    fileName = "file.zip",
                    contentLength = 1000L,
                    createdAt = "2025-12-15",
                    filePath = "/path/file.zip",
                ),
            ),
        )
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDownloadsSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when downloads list is empty then showDownloadsSubtitle is false`() = runTest {
        whenever(mockDownloadsRepository.getDownloads()).thenReturn(emptyList())
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDownloadsSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when duck ai tab from browser then showSiteDataSubtitle is false even with low shown count`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isSiteDataSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when duck ai tab from browser then showDownloadsSubtitle is false even with active downloads`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        whenever(mockDownloadsRepository.getDownloads()).thenReturn(
            listOf(
                DownloadItem(
                    downloadId = 1L,
                    downloadStatus = DownloadStatus.STARTED,
                    fileName = "file.zip",
                    contentLength = 1000L,
                    createdAt = "2025-12-15",
                    filePath = "/path/file.zip",
                ),
            ),
        )

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDownloadsSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when duck ai tab from settings then showSiteDataSubtitle is true`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Settings)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isSiteDataSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when duck ai tab from tab switcher then showDownloadsSubtitle is true with active downloads`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        whenever(mockDownloadsRepository.getDownloads()).thenReturn(
            listOf(
                DownloadItem(
                    downloadId = 1L,
                    downloadStatus = DownloadStatus.STARTED,
                    fileName = "file.zip",
                    contentLength = 1000L,
                    createdAt = "2025-12-15",
                    filePath = "/path/file.zip",
                ),
            ),
        )

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.TabSwitcher)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDownloadsSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when fire animation enabled then isFirePictogramVisible is true`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.stateData.isFirePictogramVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when fire animation disabled then isFirePictogramVisible is false`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(false)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.stateData.isFirePictogramVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    // endregion

    // region isDeleteThisTabButtonVisible

    @Test
    fun `when single tab with non-duck-ai url then isDeleteThisTabButtonVisible is true`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDeleteThisTabButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when single tab with duck-ai url then isDeleteThisTabButtonVisible is true`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDeleteThisTabButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when multiple tabs with non-duck-ai url then isDeleteThisTabButtonVisible is true`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(3)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDeleteThisTabButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when single tab enabled is false then isDeleteThisTabButtonVisible is false`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(false)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(3)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDeleteThisTabButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when origin is tab switcher then isDeleteThisTabButtonVisible is false`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(3)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.TabSwitcher)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDeleteThisTabButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when origin is settings then isDeleteThisTabButtonVisible is false`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(3)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Settings)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDeleteThisTabButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    // endregion

    // region isDeleteAllButtonVisible

    @Test
    fun `when duck ai tab with single tab enabled from browser then isDeleteAllButtonVisible is false`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDeleteAllButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when normal tab with single tab enabled from browser then isDeleteAllButtonVisible is true`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDeleteAllButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when duck ai tab from settings then isDeleteAllButtonVisible is true`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Settings)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDeleteAllButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when duck ai tab with single tab disabled then isDeleteAllButtonVisible is true`() = runTest {
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(false)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDeleteAllButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    // endregion

    // region setOrigin

    @Test
    fun `when origin is tab switcher then viewState reflects tab switcher origin`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.TabSwitcher)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertEquals(FireDialogOrigin.TabSwitcher, state.origin)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when origin is browser then viewState reflects browser origin`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertEquals(FireDialogOrigin.Browser, state.origin)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when origin is settings then viewState reflects settings origin`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Settings)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertEquals(FireDialogOrigin.Settings, state.origin)

            cancelAndConsumeRemainingEvents()
        }
    }

    // endregion

    // region onShow (triggered via flow when dialogOrigin != null and tabCount > 0)

    @Test
    fun `when dialog is ready then OnShow command is sent`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.commands().test {
            assertEquals(Command.OnShow, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when dialog is ready then FIRE_DIALOG_SHOWN pixel is fired`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        verify(mockPixel).fire(FIRE_DIALOG_SHOWN, mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular"))
    }

    @Test
    fun `when state updates multiple times then FIRE_DIALOG_SHOWN pixel is fired only once`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)
        testee.setOrigin(FireDialogOrigin.Settings)

        verify(mockPixel, times(1)).fire(FIRE_DIALOG_SHOWN, mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular"))
    }

    @Test
    fun `when site data subtitle is visible then shown count is incremented`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        verify(mockSettingsDataStore).singleTabFireDialogShownCount = 1
    }

    @Test
    fun `when site data subtitle is not eligible then shown count is not incremented`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(2)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        verify(mockSettingsDataStore, never()).singleTabFireDialogShownCount = any()
    }

    @Test
    fun `when duck ai tab from browser then shown count is not incremented`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        verify(mockSettingsDataStore, never()).singleTabFireDialogShownCount = any()
    }

    @Test
    fun `when duck ai tab from settings then shown count is incremented`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Settings)

        verify(mockSettingsDataStore).singleTabFireDialogShownCount = 1
    }

    // endregion

    // region onCancel

    @Test
    fun `when onCancel called then OnCancel command is sent`() = runTest {
        testee = createViewModel()

        testee.commands().test {
            testee.onCancel()

            assertEquals(Command.OnCancel, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    // endregion

    // region onDeleteAllClicked

    @Test
    fun `when delete all clicked then pixels are fired`() = runTest {
        testee = createViewModel()

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel).enqueueFire(FIRE_DIALOG_CLEAR_PRESSED)
        verify(mockPixel).enqueueFire(
            FIRE_DIALOG_CLEAR_PRESSED_DAILY,
            mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular"),
            type = Daily(),
        )
        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING)
        verify(mockPixel).enqueueFire(
            pixel = FIRE_DIALOG_ANIMATION,
            parameters = mapOf(FIRE_ANIMATION to Pixel.PixelValues.FIRE_ANIMATION_INFERNO),
        )
    }

    @Test
    fun `when delete all clicked with Inferno selected then m_fd_a fires with inferno value`() = runTest {
        whenever(mockSettingsDataStore.selectedFireAnimation).thenReturn(FireAnimation.Inferno)
        testee = createViewModel()

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel).enqueueFire(
            pixel = FIRE_DIALOG_ANIMATION,
            parameters = mapOf(FIRE_ANIMATION to Pixel.PixelValues.FIRE_ANIMATION_INFERNO_NEW),
        )
    }

    @Test
    fun `when delete all clicked then data clearing surface pixels are fired`() = runTest {
        testee = createViewModel()

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING)
        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING_DAILY, type = Daily())
    }

    @Test
    fun `when delete all clicked with animation enabled then play animation command is sent`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(true)
        testee = createViewModel()

        testee.commands().test {
            testee.onDeleteAllClicked()

            assertEquals(Command.OnClearStarted, awaitItem())
            assertEquals(Command.PlayAnimation, awaitItem())
            assertEquals(Command.ClearingComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete all clicked with animation disabled then play animation command is not sent`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(false)
        testee = createViewModel()

        testee.commands().test {
            testee.onDeleteAllClicked()

            assertEquals(Command.OnClearStarted, awaitItem())
            assertEquals(Command.ClearingComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete all clicked then data is cleared`() = runTest {
        testee = createViewModel()

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing).clearDataUsingManualFireOptions(browserMode = BrowserMode.REGULAR)
    }

    @Test
    fun `when delete all clicked then fire button use count is incremented`() = runTest {
        testee = createViewModel()

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockFireButtonStore).incrementFireButtonUseCount()
    }

    @Test
    fun `when delete all clicked then user event is registered`() = runTest {
        testee = createViewModel()

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockUserEventsStore).registerUserEvent(UserEventKey.FIRE_BUTTON_EXECUTED)
    }

    @Test
    fun `when delete all clicked then wide event is started and finished`() = runTest {
        testee = createViewModel()

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearingWideEvent).start(
            entryPoint = any(),
            clearOptions = any(),
            browserMode = any(),
            tabType = anyOrNull(),
            tabCount = anyOrNull(),
        )
        verify(mockDataClearingWideEvent).finishSuccess()
    }

    @Test
    fun `when delete all clicked then clearing complete command is sent`() = runTest {
        testee = createViewModel()

        testee.commands().test {
            testee.onDeleteAllClicked()

            awaitItem() // Skip OnClearStarted
            awaitItem() // Skip PlayAnimation

            assertEquals(Command.ClearingComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    // endregion

    // region Fire mode

    @Test
    fun `when in fire mode and website tab from browser then title is fire mode title`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://website.com/page", title = "Website"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee = createViewModel(browserMode = BrowserMode.FIRE)
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertEquals(
                SingleTabFireDialogViewModel.TitleSource.Static(R.string.singleTabFireDialogTitleFireMode),
                state.stateData.titleSource,
            )

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when in fire mode and duck ai chats are selected then title is fire mode title`() = runTest {
        whenever(mockFireDataStore.isManualClearOptionSelected(FireClearOption.DUCKAI_CHATS)).thenReturn(true)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://website.com/page", title = "Website"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee = createViewModel(browserMode = BrowserMode.FIRE)
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertEquals(
                SingleTabFireDialogViewModel.TitleSource.Static(R.string.singleTabFireDialogTitleFireMode),
                state.stateData.titleSource,
            )

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when in fire mode and duck ai tab then title is still duck ai title`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel(browserMode = BrowserMode.FIRE)
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertEquals(
                SingleTabFireDialogViewModel.TitleSource.Static(R.string.singleTabFireDialogTitleDuckAi),
                state.stateData.titleSource,
            )

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when in regular mode and website tab from browser then title is default title`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://website.com/page", title = "Website"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee = createViewModel(browserMode = BrowserMode.REGULAR)
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertEquals(
                SingleTabFireDialogViewModel.TitleSource.Static(R.string.singleTabFireDialogTitle),
                state.stateData.titleSource,
            )

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when in fire mode delete all clicked then manual fire clear is invoked for fire mode`() = runTest {
        testee = createViewModel(browserMode = BrowserMode.FIRE)

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing).clearDataUsingManualFireOptions(browserMode = BrowserMode.FIRE)
        verify(mockDataClearing, never()).clearDataUsingManualFireOptions(browserMode = BrowserMode.REGULAR)
    }

    @Test
    fun `when in fire mode delete all clicked then wide event is started for fire mode and finished`() = runTest {
        testee = createViewModel(browserMode = BrowserMode.FIRE)

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearingWideEvent).start(
            entryPoint = eq(DataClearingWideEvent.EntryPoint.ALL_TABS_BURN),
            clearOptions = eq(setOf(FireClearOption.TABS, FireClearOption.DATA, FireClearOption.DUCKAI_CHATS)),
            browserMode = eq(BrowserMode.FIRE),
            tabType = anyOrNull(),
            tabCount = anyOrNull(),
        )
        verify(mockDataClearingWideEvent).finishSuccess()
    }

    @Test
    fun `when in fire mode delete all clicked then data clearing surface pixels are fired`() = runTest {
        testee = createViewModel(browserMode = BrowserMode.FIRE)

        testee.onDeleteAllClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING)
        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING_DAILY, type = Daily())
    }

    @Test
    fun `when in fire mode delete all clicked with animation enabled then dialog still completes`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(true)
        testee = createViewModel(browserMode = BrowserMode.FIRE)

        testee.commands().test {
            testee.onDeleteAllClicked()

            assertEquals(Command.OnClearStarted, awaitItem())
            assertEquals(Command.PlayAnimation, awaitItem())
            assertEquals(Command.OnFireTabsClearComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    // endregion

    // region onDeleteSelectedChatsClicked

    @Test
    fun `when delete selected chats clicked then clearSelectedDuckAiChats is dispatched with the origin urls`() = runTest {
        val urls = setOf("https://duck.ai?chatID=a", "https://duck.ai?chatID=b")
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatHistory(selectedChatUrls = urls))

        testee.onDeleteSelectedChatsClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing).clearSelectedDuckAiChats(urls, BrowserMode.REGULAR)
        verify(mockDataClearing, never()).clearDataUsingManualFireOptions(any(), any(), any())
    }

    @Test
    fun `when delete selected chats clicked then process is not restarted`() = runTest {
        val urls = setOf("https://duck.ai?chatID=a")
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatHistory(selectedChatUrls = urls))

        testee.onDeleteSelectedChatsClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        assertFalse(testee.shouldRestartAfterClearing)
    }

    @Test
    fun `when delete selected chats clicked then no fire-dialog pixels are fired`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatHistory(selectedChatUrls = setOf("https://duck.ai?chatID=a")))

        testee.onDeleteSelectedChatsClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel, never()).enqueueFire(eq(FIRE_DIALOG_CLEAR_PRESSED), any(), any(), any())
        verify(mockPixel, never()).enqueueFire(eq(FIRE_DIALOG_CLEAR_PRESSED_DAILY), any(), any(), any())
        verify(mockPixel, never()).enqueueFire(eq(FIRE_DIALOG_ANIMATION), any(), any(), any())
    }

    @Test
    fun `when delete selected chats clicked then data clearing surface pixels are fired`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatHistory(selectedChatUrls = setOf("https://duck.ai?chatID=a")))

        testee.onDeleteSelectedChatsClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING)
        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING_DAILY, type = Daily())
    }

    @Test
    fun `when delete selected chats clicked then fire button counters are not touched`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatHistory(selectedChatUrls = setOf("https://duck.ai?chatID=a")))

        testee.onDeleteSelectedChatsClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockFireButtonStore, never()).incrementFireButtonUseCount()
        verify(mockUserEventsStore, never()).registerUserEvent(UserEventKey.FIRE_BUTTON_EXECUTED)
    }

    @Test
    fun `when delete selected chats clicked then chat deletion wide event is started and finished`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatHistory(selectedChatUrls = setOf("https://duck.ai?chatID=a")))

        testee.onDeleteSelectedChatsClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearingWideEvent).start(
            entryPoint = eq(DataClearingWideEvent.EntryPoint.DUCKAI_CHAT_DELETION),
            clearOptions = eq(setOf(FireClearOption.DUCKAI_CHATS)),
            browserMode = eq(BrowserMode.REGULAR),
            tabType = anyOrNull(),
            tabCount = anyOrNull(),
        )
        verify(mockDataClearingWideEvent).finishSuccess()
    }

    @Test
    fun `when delete selected chats clicked with animation enabled then play animation command is sent`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(true)
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatHistory(selectedChatUrls = setOf("https://duck.ai?chatID=a")))

        testee.commands().test {
            testee.onDeleteSelectedChatsClicked()

            awaitItem() // OnShow from init
            assertEquals(Command.OnClearStarted, awaitItem())
            assertEquals(Command.PlayAnimation, awaitItem())
            assertEquals(Command.OnChatClearComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete selected chats clicked with animation disabled then play animation command is not sent`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(false)
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatHistory(selectedChatUrls = setOf("https://duck.ai?chatID=a")))

        testee.commands().test {
            testee.onDeleteSelectedChatsClicked()

            awaitItem() // OnShow from init
            assertEquals(Command.OnClearStarted, awaitItem())
            assertEquals(Command.OnChatClearComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete selected chats clicked without ChatHistory origin then nothing happens`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.onDeleteSelectedChatsClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing, never()).clearSelectedDuckAiChats(any(), any())
        verify(mockDataClearing, never()).clearDataUsingManualFireOptions(any(), any(), any())
    }

    // endregion

    // region onDeleteSingleChatClicked

    @Test
    fun `when delete single chat clicked then clearSelectedDuckAiChats is dispatched with the single origin url`() = runTest {
        val chatUrl = "https://duck.ai?chatID=a"
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatAutocomplete(chatUrl))

        testee.onDeleteSingleChatClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing).clearSelectedDuckAiChats(setOf(chatUrl), BrowserMode.REGULAR)
        verify(mockDataClearing, never()).clearDataUsingManualFireOptions(any(), any(), any())
    }

    @Test
    fun `when delete single chat clicked then process is not restarted`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatAutocomplete("https://duck.ai?chatID=a"))

        testee.onDeleteSingleChatClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        assertFalse(testee.shouldRestartAfterClearing)
    }

    @Test
    fun `when delete single chat clicked then no fire-dialog pixels are fired`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatAutocomplete("https://duck.ai?chatID=a"))

        testee.onDeleteSingleChatClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel, never()).enqueueFire(eq(FIRE_DIALOG_CLEAR_PRESSED), any(), any(), any())
        verify(mockPixel, never()).enqueueFire(eq(FIRE_DIALOG_CLEAR_PRESSED_DAILY), any(), any(), any())
        verify(mockPixel, never()).enqueueFire(eq(FIRE_DIALOG_ANIMATION), any(), any(), any())
    }

    @Test
    fun `when delete single chat clicked then data clearing surface pixels are fired`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatAutocomplete("https://duck.ai?chatID=a"))

        testee.onDeleteSingleChatClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING)
        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING_DAILY, type = Daily())
    }

    @Test
    fun `when delete single chat clicked with animation enabled then play animation command is sent`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(true)
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatAutocomplete("https://duck.ai?chatID=a"))

        testee.commands().test {
            testee.onDeleteSingleChatClicked()

            awaitItem() // OnShow from init
            assertEquals(Command.OnClearStarted, awaitItem())
            assertEquals(Command.PlayAnimation, awaitItem())
            assertEquals(Command.OnChatClearComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete single chat clicked without ChatAutocomplete origin then nothing happens`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.onDeleteSingleChatClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing, never()).clearSelectedDuckAiChats(any(), any())
        verify(mockDataClearing, never()).clearDataUsingManualFireOptions(any(), any(), any())
    }

    @Test
    fun `when origin is ChatAutocomplete then title is singular duck ai chat title`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.ChatAutocomplete("https://duck.ai?chatID=a"))

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertEquals(
                SingleTabFireDialogViewModel.TitleSource.Static(R.string.singleTabFireDialogTitleDuckAi),
                state.stateData.titleSource,
            )
            assertTrue(state.isSingleChatDeletion)
            assertFalse(state.isInChatSelectionMode)

            cancelAndConsumeRemainingEvents()
        }
    }

    // endregion

    // region onDeleteThisTabClicked

    @Test
    fun `when delete this tab clicked then shouldRestartAfterClearing is set to false`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Browser)

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        assertFalse(testee.shouldRestartAfterClearing)
    }

    @Test
    fun `when delete this tab clicked then single tab pixels are fired`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        val params = mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular")
        verify(mockPixel).enqueueFire(FIRE_DIALOG_CLEAR_SINGLE_TAB_PRESSED, params)
        verify(mockPixel).enqueueFire(FIRE_DIALOG_CLEAR_SINGLE_TAB_PRESSED_DAILY, params, type = Daily())
    }

    @Test
    fun `when delete this tab clicked then data clearing surface pixels are fired`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING)
        verify(mockPixel).enqueueFire(PRODUCT_TELEMETRY_SURFACE_DATA_CLEARING_DAILY, type = Daily())
    }

    @Test
    fun `when delete this tab clicked then animation pixel is fired`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockPixel).enqueueFire(
            pixel = FIRE_DIALOG_ANIMATION,
            parameters = mapOf(FIRE_ANIMATION to Pixel.PixelValues.FIRE_ANIMATION_INFERNO),
        )
    }

    @Test
    fun `when delete this tab clicked with animation enabled then play animation command is sent`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(true)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()

        testee.commands().test {
            testee.onDeleteThisTabClicked()

            assertEquals(Command.OnClearStarted, awaitItem())
            assertEquals(Command.PlayAnimation, awaitItem())
            assertEquals(Command.OnSingleTabClearComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete this tab clicked with animation disabled then play animation command is not sent`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(false)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()

        testee.commands().test {
            testee.onDeleteThisTabClicked()

            assertEquals(Command.OnClearStarted, awaitItem())
            assertEquals(Command.OnSingleTabClearComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete this tab clicked with selected tab then single tab data is cleared`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing).clearSingleTabData(tabId = "tab1", replaceCurrentTab = true, browserMode = BrowserMode.REGULAR)
    }

    @Test
    fun `when delete this tab clicked without selected tab then single tab data is not cleared`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(null)
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing, never()).clearSingleTabData(any(), any(), any())
    }

    @Test
    fun `when delete this tab clicked then OnSingleTabClearComplete command is sent`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()

        testee.commands().test {
            testee.onDeleteThisTabClicked()

            awaitItem() // Skip OnClearStarted
            awaitItem() // Skip PlayAnimation

            assertEquals(Command.OnSingleTabClearComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete this tab clicked then data clearing does not use manual fire options`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing, never()).clearDataUsingManualFireOptions(any(), any(), any())
    }

    @Test
    fun `when delete this tab returns feature not supported then OnSingleTabClearFeatureNotSupported command is sent`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockDataClearing.clearSingleTabData(any(), any(), any())).thenReturn(ClearDataResult.FeatureNotSupported)
        testee = createViewModel()

        testee.commands().test {
            testee.onDeleteThisTabClicked()

            awaitItem() // Skip OnClearStarted
            awaitItem() // Skip PlayAnimation

            assertEquals(Command.OnSingleTabClearFeatureNotSupported, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete this tab returns error then OnSingleTabClearError command is sent`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockDataClearing.clearSingleTabData(any(), any(), any())).thenReturn(ClearDataResult.Error(RuntimeException("test")))
        testee = createViewModel()

        testee.commands().test {
            testee.onDeleteThisTabClicked()

            awaitItem() // Skip OnClearStarted
            awaitItem() // Skip PlayAnimation

            assertEquals(Command.OnSingleTabClearError, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete this tab clicked then single tab burn wide event is started and finished`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearingWideEvent).start(
            entryPoint = eq(DataClearingWideEvent.EntryPoint.SINGLE_TAB_BURN),
            clearOptions = eq(setOf(FireClearOption.TABS, FireClearOption.DATA, FireClearOption.DUCKAI_CHATS)),
            browserMode = eq(BrowserMode.REGULAR),
            tabType = anyOrNull(),
            tabCount = anyOrNull(),
        )
        verify(mockDataClearingWideEvent).finishSuccess()
    }

    @Test
    fun `when delete this tab returns feature not supported then wide event fails with feature_not_supported`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockDataClearing.clearSingleTabData(any(), any(), any())).thenReturn(ClearDataResult.FeatureNotSupported)
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearingWideEvent).finishFailure("feature_not_supported")
        verify(mockDataClearingWideEvent, never()).finishSuccess()
    }

    @Test
    fun `when delete this tab returns error then wide event fails with the exception`() = runTest {
        val exception = RuntimeException("test")
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockDataClearing.clearSingleTabData(any(), any(), any())).thenReturn(ClearDataResult.Error(exception))
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearingWideEvent).finishFailure(exception)
    }

    @Test
    fun `when delete this tab throws then wide event fails with the exception`() = runTest {
        val exception = RuntimeException("boom")
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockDataClearing.clearSingleTabData(any(), any(), any())).thenThrow(exception)
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearingWideEvent).finishFailure(exception)
        verify(mockDataClearingWideEvent, never()).finishSuccess()
        verify(mockDataClearingWideEvent, never()).finishFailure("tab_not_found")
    }

    @Test
    fun `when delete this tab clicked without selected tab then wide event fails with tab_not_found`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(null)
        testee = createViewModel()

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        // The flow must be started even with no tab, so the failure closes this attempt's own flow
        verify(mockDataClearingWideEvent).start(
            entryPoint = eq(DataClearingWideEvent.EntryPoint.SINGLE_TAB_BURN),
            clearOptions = any(),
            browserMode = eq(BrowserMode.REGULAR),
            tabType = anyOrNull(),
            tabCount = anyOrNull(),
        )
        verify(mockDataClearingWideEvent).finishFailure("tab_not_found")
    }

    @Test
    fun `when delete this tab returns feature not supported then OnSingleTabClearComplete is not sent`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        whenever(mockDataClearing.clearSingleTabData(any(), any(), any())).thenReturn(ClearDataResult.FeatureNotSupported)
        testee = createViewModel()

        testee.commands().test {
            testee.onDeleteThisTabClicked()

            val commands = cancelAndConsumeRemainingEvents().mapNotNull { (it as? app.cash.turbine.Event.Item)?.value }

            assertTrue(commands.none { it is Command.OnSingleTabClearComplete })
        }
    }

    // endregion

    // region DUCK_AI_CONTEXTUAL_CHAT origin

    @Test
    fun `when origin is duck ai contextual chat then isDuckAiTab is true regardless of selected tab url`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        // isDuckChatUrl returns false — but origin should force isDuckAiTab true
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.stateData.isDuckAiTab)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when origin is duck ai contextual chat then isDeleteThisTabButtonVisible is true`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDeleteThisTabButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when origin is duck ai contextual chat then isDeleteAllButtonVisible is false`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDeleteAllButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when origin is duck ai contextual chat then showSiteDataSubtitle is false`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isSiteDataSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when origin is duck ai contextual chat then showDownloadsSubtitle is false even with active downloads`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockDownloadsRepository.getDownloads()).thenReturn(
            listOf(
                DownloadItem(
                    downloadId = 1L,
                    downloadStatus = DownloadStatus.STARTED,
                    fileName = "file.zip",
                    contentLength = 1000L,
                    createdAt = "2025-12-15",
                    filePath = "/path/file.zip",
                ),
            ),
        )
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDownloadsSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete this tab clicked with duck ai contextual chat origin then OnSingleTabClearComplete is sent`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        testee = createViewModel()

        testee.commands().test {
            testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)
            awaitItem() // OnShow (triggered by setOrigin)

            testee.onDeleteThisTabClicked()
            assertEquals(Command.OnClearStarted, awaitItem())
            assertEquals(Command.PlayAnimation, awaitItem())
            assertEquals(Command.OnSingleTabClearComplete, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete this tab clicked with duck ai contextual chat origin then clearSingleTabData is not called`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing, never()).clearSingleTabData(any(), any(), any())
    }

    @Test
    fun `when delete this tab clicked with duck ai contextual chat origin then clearTabContextualChat is called`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearing).clearTabContextualChat("tab1", BrowserMode.REGULAR)
    }

    @Test
    fun `when delete this tab clicked with duck ai contextual chat origin then chat deletion wide event is started`() = runTest {
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "tab1", url = "https://example.com", title = "Example"),
        )
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearingWideEvent).start(
            entryPoint = eq(DataClearingWideEvent.EntryPoint.DUCKAI_CHAT_DELETION),
            clearOptions = eq(setOf(FireClearOption.DUCKAI_CHATS)),
            browserMode = eq(BrowserMode.REGULAR),
            tabType = anyOrNull(),
            tabCount = anyOrNull(),
        )
        verify(mockDataClearingWideEvent).finishSuccess()
    }

    @Test
    fun `when delete this tab clicked with duck ai contextual chat origin then single tab pixels are fired`() = runTest {
        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        val params = mapOf(Pixel.PixelParameter.BROWSER_MODE to "regular")
        verify(mockPixel).enqueueFire(FIRE_DIALOG_CLEAR_SINGLE_TAB_PRESSED, params)
        verify(mockPixel).enqueueFire(FIRE_DIALOG_CLEAR_SINGLE_TAB_PRESSED_DAILY, params, type = Daily())
    }

    @Test
    fun `when delete this tab clicked with duck ai contextual chat origin and animation enabled then PlayAnimation is sent`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(true)
        testee = createViewModel()

        testee.commands().test {
            testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)
            awaitItem() // OnShow (triggered by setOrigin)

            testee.onDeleteThisTabClicked()
            awaitItem() // OnClearStarted
            assertEquals(Command.PlayAnimation, awaitItem())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete this tab clicked with duck ai contextual chat origin and animation disabled then PlayAnimation is not sent`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(false)
        testee = createViewModel()

        testee.commands().test {
            testee.setOrigin(FireDialogOrigin.DuckAiContextualChat)
            awaitItem() // OnShow (triggered by setOrigin)

            testee.onDeleteThisTabClicked()

            val commands = cancelAndConsumeRemainingEvents().mapNotNull { (it as? app.cash.turbine.Event.Item)?.value }
            assertTrue(commands.none { it is Command.PlayAnimation })
        }
    }

    // endregion

    // region Hatch origin

    @Test
    fun `when hatch origin then isDeleteThisTabButtonVisible is true`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(2)
        whenever(mockTabRepository.getTab("hatch-tab")).thenReturn(
            TabEntity(tabId = "hatch-tab", url = "https://example.com", title = "Example"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Hatch("hatch-tab"))

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDeleteThisTabButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when hatch origin then isDeleteAllButtonVisible is false`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(2)
        whenever(mockTabRepository.getTab("hatch-tab")).thenReturn(
            TabEntity(tabId = "hatch-tab", url = "https://example.com", title = "Example"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Hatch("hatch-tab"))

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDeleteAllButtonVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when hatch origin with duck ai url then isDuckAiTabInBrowser is true`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(2)
        whenever(mockTabRepository.getTab("hatch-tab")).thenReturn(
            TabEntity(tabId = "hatch-tab", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Hatch("hatch-tab"))

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDuckAiTabInBrowser)
            assertFalse(state.isSiteDataSubtitleVisible)
            assertFalse(state.isDownloadsSubtitleVisible)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when hatch origin with non-duck-ai url then isDuckAiTabInBrowser is false`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(2)
        whenever(mockTabRepository.getTab("hatch-tab")).thenReturn(
            TabEntity(tabId = "hatch-tab", url = "https://example.com", title = "Example"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Hatch("hatch-tab"))

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertFalse(state.isDuckAiTabInBrowser)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when hatch origin then resolved tab url drives duck ai detection not selected tab`() = runTest {
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(2)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "selected-tab", url = "https://example.com", title = "Example"),
        )
        whenever(mockTabRepository.getTab("hatch-tab")).thenReturn(
            TabEntity(tabId = "hatch-tab", url = "https://duck.ai/chat", title = "Duck AI"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenAnswer { invocation ->
            invocation.arguments[0].toString().contains("duck.ai")
        }

        testee = createViewModel()
        testee.setOrigin(FireDialogOrigin.Hatch("hatch-tab"))

        testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().test {
            val state = awaitItem()

            assertTrue(state.isDuckAiTabInBrowser)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when delete this tab clicked with hatch origin then clears the hatch tab not the selected tab`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(false)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(
            TabEntity(tabId = "selected-tab", url = "https://example.com", title = "Example"),
        )
        whenever(mockTabRepository.getTab("hatch-tab")).thenReturn(
            TabEntity(tabId = "hatch-tab", url = "https://news.example.com", title = "News"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)
        testee = createViewModel()

        testee.commands().test {
            testee.setOrigin(FireDialogOrigin.Hatch("hatch-tab"))
            awaitItem() // OnShow

            testee.onDeleteThisTabClicked()

            cancelAndConsumeRemainingEvents()
        }

        verify(mockDataClearing).clearSingleTabData(tabId = "hatch-tab", replaceCurrentTab = false, browserMode = BrowserMode.REGULAR)
        verify(mockDataClearing, never()).clearSingleTabData(eq("selected-tab"), any(), any())
    }

    @Test
    fun `when delete this tab clicked with fire hatch origin in regular mode then clears in fire mode`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(false)
        whenever(mockFireTabRepository.getTab("fire-tab")).thenReturn(
            TabEntity(tabId = "fire-tab", url = "https://news.example.com", title = "News"),
        )
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)
        testee = createViewModel(browserMode = BrowserMode.REGULAR)

        testee.commands().test {
            testee.setOrigin(FireDialogOrigin.Hatch("fire-tab"))
            awaitItem() // OnShow

            testee.onDeleteThisTabClicked()

            cancelAndConsumeRemainingEvents()
        }

        verify(mockDataClearing).clearSingleTabData(tabId = "fire-tab", replaceCurrentTab = false, browserMode = BrowserMode.FIRE)
    }

    @Test
    fun `when delete this tab clicked with fire hatch origin then tab count comes from the fire repository`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(false)
        whenever(mockFireTabRepository.getTab("fire-tab")).thenReturn(
            TabEntity(tabId = "fire-tab", url = "https://news.example.com", title = "News"),
        )
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(9)
        whenever(mockFireTabRepository.getOpenTabCount()).thenReturn(2)
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)
        testee = createViewModel(browserMode = BrowserMode.REGULAR)
        testee.setOrigin(FireDialogOrigin.Hatch("fire-tab"))

        testee.onDeleteThisTabClicked()

        coroutineTestRule.testScope.testScheduler.advanceUntilIdle()

        verify(mockDataClearingWideEvent).start(
            entryPoint = eq(DataClearingWideEvent.EntryPoint.SINGLE_TAB_BURN),
            clearOptions = any(),
            browserMode = eq(BrowserMode.FIRE),
            tabType = anyOrNull(),
            tabCount = eq(2),
        )
    }

    @Test
    fun `when delete this tab clicked with hatch origin and tab is gone then clears nothing and reports error`() = runTest {
        whenever(mockSettingsDataStore.fireAnimationEnabled).thenReturn(false)
        whenever(mockTabRepository.getTab("gone-tab")).thenReturn(null)
        whenever(mockFireTabRepository.getTab("gone-tab")).thenReturn(null)
        testee = createViewModel(browserMode = BrowserMode.REGULAR)

        testee.commands().test {
            testee.setOrigin(FireDialogOrigin.Hatch("gone-tab"))
            awaitItem() // OnShow

            testee.onDeleteThisTabClicked()

            assertTrue(expectMostRecentItem() is SingleTabFireDialogViewModel.Command.OnSingleTabClearError)
            cancelAndConsumeRemainingEvents()
        }

        verify(mockDataClearing, never()).clearSingleTabData(any(), any(), any())
    }

    // endregion

    // region Chats not deleted subtitle

    private suspend fun givenChatsSubtitleEligible() {
        // The site data subtitle takes precedence while it is still within its show limit.
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(2)
        whenever(mockSettingsDataStore.fireDialogChatsSubtitleShownCount).thenReturn(0)
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(1)
        whenever(mockDuckChat.isEnabled()).thenReturn(true)
        whenever(mockDuckAiChatStore.hasChats()).thenReturn(true)
    }

    private suspend fun loadedStateFor(
        origin: FireDialogOrigin,
        browserMode: BrowserMode = BrowserMode.REGULAR,
    ): SingleTabFireDialogViewModel.ViewState.Loaded {
        testee = createViewModel(browserMode)
        testee.setOrigin(origin)
        return testee.viewState.filterIsInstance<SingleTabFireDialogViewModel.ViewState.Loaded>().first()
    }

    private suspend fun isChatsSubtitleVisibleFor(
        origin: FireDialogOrigin,
        browserMode: BrowserMode = BrowserMode.REGULAR,
    ): Boolean = loadedStateFor(origin, browserMode).isChatsSubtitleVisible

    @Test
    fun `when user has chats on a website then chats subtitle is shown`() = runTest {
        givenChatsSubtitleEligible()

        assertTrue(isChatsSubtitleVisibleFor(FireDialogOrigin.Browser))
    }

    @Test
    fun `when user has chats in the tab switcher then chats subtitle is shown`() = runTest {
        givenChatsSubtitleEligible()

        assertTrue(isChatsSubtitleVisibleFor(FireDialogOrigin.TabSwitcher))
    }

    @Test
    fun `when user has chats on the new tab hatch then chats subtitle is shown`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockTabRepository.getTab("tab1")).thenReturn(TabEntity(tabId = "tab1", url = "https://example.com"))

        assertTrue(isChatsSubtitleVisibleFor(FireDialogOrigin.Hatch("tab1")))
    }

    @Test
    fun `when chats subtitle was shown 3 times then it is hidden`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockSettingsDataStore.fireDialogChatsSubtitleShownCount).thenReturn(3)

        assertFalse(isChatsSubtitleVisibleFor(FireDialogOrigin.Browser))
    }

    @Test
    fun `when user has no chats then chats subtitle is hidden`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockDuckAiChatStore.hasChats()).thenReturn(false)

        assertFalse(isChatsSubtitleVisibleFor(FireDialogOrigin.Browser))
    }

    @Test
    fun `when Duck ai is turned off then chats subtitle is hidden`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockDuckChat.isEnabled()).thenReturn(false)

        assertFalse(isChatsSubtitleVisibleFor(FireDialogOrigin.Browser))
    }

    @Test
    fun `when chats are already cleared by the fire button then chats subtitle is hidden`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockFireDataStore.isManualClearOptionSelected(FireClearOption.DUCKAI_CHATS)).thenReturn(true)

        assertFalse(isChatsSubtitleVisibleFor(FireDialogOrigin.Browser))
    }

    @Test
    fun `when in fire mode then chats subtitle is hidden`() = runTest {
        givenChatsSubtitleEligible()

        assertFalse(isChatsSubtitleVisibleFor(FireDialogOrigin.Browser, BrowserMode.FIRE))
    }

    @Test
    fun `when opened from settings then chats subtitle is hidden`() = runTest {
        givenChatsSubtitleEligible()

        assertFalse(isChatsSubtitleVisibleFor(FireDialogOrigin.Settings))
    }

    @Test
    fun `when on a Duck ai tab then chats subtitle is hidden`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockTabRepository.getSelectedTab()).thenReturn(TabEntity(tabId = "tab1", url = "https://duck.ai/chat"))
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        assertFalse(isChatsSubtitleVisibleFor(FireDialogOrigin.Browser))
    }

    @Test
    fun `when site data subtitle is showing then chats subtitle is hidden`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)

        assertFalse(isChatsSubtitleVisibleFor(FireDialogOrigin.Browser))
    }

    @Test
    fun `when a download is in progress then chats subtitle is hidden`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockDownloadsRepository.getDownloads()).thenReturn(
            listOf(
                DownloadItem(
                    downloadId = 1L,
                    downloadStatus = DownloadStatus.STARTED,
                    fileName = "file.zip",
                    contentLength = 1000L,
                    createdAt = "2025-12-15",
                    filePath = "/path/file.zip",
                ),
            ),
        )

        assertFalse(isChatsSubtitleVisibleFor(FireDialogOrigin.Browser))
    }

    @Test
    fun `when chats subtitle is shown then its shown count is incremented`() = runTest {
        givenChatsSubtitleEligible()

        isChatsSubtitleVisibleFor(FireDialogOrigin.Browser)

        verify(mockSettingsDataStore).fireDialogChatsSubtitleShownCount = 1
    }

    @Test
    fun `when chats subtitle was shown 3 times then its shown count is not incremented`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockSettingsDataStore.fireDialogChatsSubtitleShownCount).thenReturn(3)

        isChatsSubtitleVisibleFor(FireDialogOrigin.Browser)

        verify(mockSettingsDataStore, never()).fireDialogChatsSubtitleShownCount = any()
    }

    @Test
    fun `when site data subtitle is showing then chats subtitle shown count is not incremented`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(0)

        isChatsSubtitleVisibleFor(FireDialogOrigin.Browser)

        verify(mockSettingsDataStore, never()).fireDialogChatsSubtitleShownCount = any()
    }

    // endregion

    // region Data Clearing settings button

    @Test
    fun `when opened from settings then data clearing settings button is hidden`() = runTest {
        assertFalse(loadedStateFor(FireDialogOrigin.Settings).isDataClearingSettingsButtonVisible)
    }

    @Test
    fun `when opened anywhere but settings then data clearing settings button is shown`() = runTest {
        whenever(mockTabRepository.getTab("tab1")).thenReturn(TabEntity(tabId = "tab1", url = "https://example.com"))
        val origins = listOf(
            FireDialogOrigin.Browser,
            FireDialogOrigin.TabSwitcher,
            FireDialogOrigin.DuckAiContextualChat,
            FireDialogOrigin.Hatch("tab1"),
            FireDialogOrigin.ChatHistory(selectedChatUrls = setOf("https://duck.ai?chatID=a")),
            FireDialogOrigin.ChatAutocomplete("https://duck.ai?chatID=a"),
        )

        origins.forEach { origin ->
            assertTrue("$origin", loadedStateFor(origin).isDataClearingSettingsButtonVisible)
        }
    }

    @Test
    fun `when in fire mode then data clearing settings button is shown`() = runTest {
        assertTrue(loadedStateFor(FireDialogOrigin.Browser, BrowserMode.FIRE).isDataClearingSettingsButtonVisible)
    }

    @Test
    fun `when chats subtitle was shown 3 times then data clearing settings button is still shown`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockSettingsDataStore.fireDialogChatsSubtitleShownCount).thenReturn(3)

        val state = loadedStateFor(FireDialogOrigin.Browser)

        assertFalse(state.isChatsSubtitleVisible)
        assertTrue(state.isDataClearingSettingsButtonVisible)
    }

    // endregion

    // region Inactive tabs

    @Test
    fun `when opened for inactive tabs then only the delete button and the site data line are shown`() = runTest {
        givenChatsSubtitleEligible()
        whenever(mockWebViewCapabilityChecker.isSupported(DeleteBrowsingData)).thenReturn(true)
        whenever(mockDownloadsRepository.getDownloads()).thenReturn(listOf(startedDownload()))

        val state = loadedStateFor(inactiveTabs("old1", "old2"))

        assertEquals(
            SingleTabFireDialogViewModel.TitleSource.Plural(R.plurals.inactiveTabsFireDialogTitle, count = 2),
            state.stateData.titleSource,
        )
        assertTrue(state.isDeleteAllButtonVisible)
        assertTrue(state.isInactiveTabsDeletion)
        assertTrue(state.isSiteDataSubtitleVisible)
        assertFalse(state.isDeleteThisTabButtonVisible)
        assertFalse(state.isDownloadsSubtitleVisible)
        assertFalse(state.isChatsSubtitleVisible)
        assertFalse(state.isDataClearingSettingsButtonVisible)
    }

    @Test
    fun `when site data line reached its limit then it is still shown for inactive tabs`() = runTest {
        whenever(mockSettingsDataStore.singleTabFireDialogShownCount).thenReturn(2)

        assertTrue(loadedStateFor(inactiveTabs("old1")).isSiteDataSubtitleVisible)
    }

    @Test
    fun `when opened for inactive tabs then the limited subtitles are not counted as shown`() = runTest {
        testee = createViewModel()
        testee.setOrigin(inactiveTabs("old1"))

        testee.commands().test {
            assertEquals(Command.OnShow, awaitItem())
            cancelAndConsumeRemainingEvents()
        }

        verify(mockSettingsDataStore, never()).singleTabFireDialogShownCount = any()
        verify(mockSettingsDataStore, never()).fireDialogChatsSubtitleShownCount = any()
    }

    @Test
    fun `when inactive tabs deleted then the clear is started, animated and completed without restart`() = runTest {
        givenRegularTabs()

        assertEquals(
            listOf(Command.OnClearStarted, Command.PlayAnimation, Command.OnSingleTabClearComplete),
            commandsAfterDeletingInactiveTabs("old1", "old2"),
        )

        assertFalse(testee.shouldRestartAfterClearing)
        verify(mockDataClearing).clearTabsData(listOf("old1", "old2"))
        verify(mockDataClearing, never()).clearDataUsingManualFireOptions(any(), any(), any())
    }

    @Test
    fun `when a tab of the sheet is no longer inactive then it is not burned`() = runTest {
        givenRegularTabs(selectedTabId = "old2")

        commandsAfterDeletingInactiveTabs("old1", "old2", "recent", "neverUsed", "closed")

        verify(mockDataClearing).clearTabsData(listOf("old1"))
    }

    @Test
    fun `when an inactive tab is not on the sheet then it is not burned`() = runTest {
        givenRegularTabs()

        commandsAfterDeletingInactiveTabs("old1")

        verify(mockDataClearing).clearTabsData(listOf("old1"))
    }

    @Test
    fun `when none of the tabs is inactive any more then the sheet closes and nothing is burned`() = runTest {
        givenRegularTabs()

        assertEquals(listOf(Command.OnCancel), commandsAfterDeletingInactiveTabs("recent"))

        assertNothingBurned()
    }

    @Test
    fun `when inactive tabs are turned off while the sheet is open then nothing is burned`() = runTest {
        givenRegularTabs()
        inactiveTabsPolicy.currentRule.value = InactiveTabsRule.Unavailable

        assertEquals(listOf(Command.OnCancel), commandsAfterDeletingInactiveTabs("old1", "old2"))

        assertNothingBurned()
    }

    @Test
    fun `when site data clearing is not supported then it is reported`() = runTest {
        givenRegularTabs()

        val commands = commandsAfterDeletingInactiveTabs("old1", result = ClearDataResult.FeatureNotSupported)

        assertEquals(Command.OnSingleTabClearFeatureNotSupported, commands.last())
        verify(mockDataClearingWideEvent).finishFailure("feature_not_supported")
    }

    @Test
    fun `when site data clearing fails then an error is reported`() = runTest {
        givenRegularTabs()
        val exception = IllegalStateException("failed")

        val commands = commandsAfterDeletingInactiveTabs("old1", result = ClearDataResult.Error(exception))

        assertEquals(Command.OnSingleTabClearError, commands.last())
        verify(mockDataClearingWideEvent).finishFailure(exception)
        verify(mockDataClearingWideEvent, never()).finishSuccess()
    }

    @Test
    fun `when deleting inactive tabs throws then an error is reported`() = runTest {
        givenRegularTabs()
        val exception = IllegalStateException("failed")
        whenever(mockDataClearing.clearTabsData(any())).thenThrow(exception)
        testee = createViewModel()
        testee.setOrigin(inactiveTabs("old1"))

        testee.commands().test {
            testee.onDeleteInactiveTabsClicked()
            assertEquals(Command.OnSingleTabClearError, cancelAndConsumeRemainingEvents().commands().last())
        }

        verify(mockDataClearingWideEvent).finishFailure(exception)
    }

    @Test
    fun `when inactive tabs deleted then the wide event wraps the burn`() = runTest {
        givenRegularTabs()
        whenever(mockTabRepository.getOpenTabCount()).thenReturn(4)

        commandsAfterDeletingInactiveTabs("old1")

        inOrder(mockDataClearingWideEvent, mockDataClearing) {
            verify(mockDataClearingWideEvent).start(
                entryPoint = DataClearingWideEvent.EntryPoint.INACTIVE_TABS_BURN,
                clearOptions = setOf(FireClearOption.TABS, FireClearOption.DATA, FireClearOption.DUCKAI_CHATS),
                browserMode = BrowserMode.REGULAR,
                tabType = null,
                tabCount = 4,
            )
            verify(mockDataClearing).clearTabsData(listOf("old1"))
            verify(mockDataClearingWideEvent).finishSuccess()
        }
    }

    @Test
    fun `when the host finishes while inactive tabs are deleted then the burn still completes`() = runTest {
        givenRegularTabs()
        var burnCompleted = false
        testee = createViewModel()
        whenever(mockDataClearing.clearTabsData(any())).doSuspendableAnswer {
            testee.viewModelScope.cancel()
            yield()
            burnCompleted = true
            ClearDataResult.Success
        }
        testee.setOrigin(inactiveTabs("old1"))

        testee.onDeleteInactiveTabsClicked()

        assertTrue(burnCompleted)
        verify(mockDataClearingWideEvent).finishSuccess()
    }

    @Test
    fun `when inactive tabs deleted then the pixel reports the source and how many tabs were burned`() = runTest {
        givenRegularTabs()

        commandsAfterDeletingInactiveTabs("old1", "old2", "recent", source = InactiveTabs.Source.TAB_SWITCHER)
        commandsAfterDeletingInactiveTabs("old1", source = InactiveTabs.Source.INACTIVE_TABS_SCREEN)

        val fromSwitcher = mapOf("source" to "banner_menu", "count_bucket" to "2_5")
        verify(mockPixel).fire("inactive_tabs_deleted_count", fromSwitcher, type = Count)
        verify(mockPixel).fire("inactive_tabs_deleted_daily", fromSwitcher, type = Daily())
        val fromScreen = mapOf("source" to "view_fire_button", "count_bucket" to "1")
        verify(mockPixel).fire("inactive_tabs_deleted_count", fromScreen, type = Count)
        verify(mockPixel).fire("inactive_tabs_deleted_daily", fromScreen, type = Daily())
    }

    private fun inactiveTabs(
        vararg tabIds: String,
        source: InactiveTabs.Source = InactiveTabs.Source.INACTIVE_TABS_SCREEN,
    ) = InactiveTabs(tabIds.toList(), source)

    private suspend fun givenRegularTabs(selectedTabId: String = "recent") {
        val tabs = listOf(
            TabEntity(tabId = "old1", lastAccessTime = NOW.minusDays(30)),
            TabEntity(tabId = "old2", lastAccessTime = NOW.minusDays(40)),
            TabEntity(tabId = "recent", lastAccessTime = NOW.minusDays(1)),
            TabEntity(tabId = "neverUsed", lastAccessTime = null),
        )
        whenever(mockTabRepository.getTabs()).thenReturn(tabs)
        whenever(mockTabRepository.getSelectedTab()).thenReturn(tabs.first { it.tabId == selectedTabId })
    }

    private suspend fun commandsAfterDeletingInactiveTabs(
        vararg tabIds: String,
        source: InactiveTabs.Source = InactiveTabs.Source.INACTIVE_TABS_SCREEN,
        result: ClearDataResult = ClearDataResult.Success,
    ): List<Command> {
        whenever(mockDataClearing.clearTabsData(any())).thenReturn(result)
        testee = createViewModel()
        testee.setOrigin(inactiveTabs(*tabIds, source = source))
        lateinit var commands: List<Command>
        testee.commands().test {
            testee.onDeleteInactiveTabsClicked()
            commands = cancelAndConsumeRemainingEvents().commands()
        }
        return commands
    }

    private fun List<Event<Command>>.commands() = filterIsInstance<Event.Item<Command>>().map { it.value } - Command.OnShow

    private suspend fun assertNothingBurned() {
        verifyNoInteractions(mockDataClearing)
        verifyNoInteractions(mockDataClearingWideEvent)
        verify(mockPixel, never()).fire(eq("inactive_tabs_deleted_count"), any(), any(), any())
    }

    private fun startedDownload() = DownloadItem(
        downloadId = 1L,
        downloadStatus = DownloadStatus.STARTED,
        fileName = "file.zip",
        contentLength = 1000L,
        createdAt = "2025-12-15",
        filePath = "/path/file.zip",
    )

    // endregion
}
