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

package com.duckduckgo.app.generalsettings.showonapplaunch

import android.app.Activity
import androidx.lifecycle.MutableLiveData
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.DuckDuckGoUrlDetector
import com.duckduckgo.app.browser.autofill.SystemAutofillEngagement
import com.duckduckgo.app.browser.returnsession.ReturnSessionLanding
import com.duckduckgo.app.browser.returnsession.ReturnSessionLandingListener
import com.duckduckgo.app.browser.returnsession.ReturnSessionLandingResult
import com.duckduckgo.app.browser.state.IdleReturnLandingGate
import com.duckduckgo.app.browser.state.ModeSwitchRecreateSignal
import com.duckduckgo.app.generalsettings.showonapplaunch.model.ShowOnAppLaunchOption.LastOpenedTab
import com.duckduckgo.app.generalsettings.showonapplaunch.model.ShowOnAppLaunchOption.NewTabPage
import com.duckduckgo.app.generalsettings.showonapplaunch.store.FakeShowOnAppLaunchOptionDataStore
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browser.api.SkipsLaunchLanding
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.browser.ui.newtab.hatch.NewTabReturnHatchFeature
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.duckchat.api.DuckAiSessionCallback
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.newtabpage.api.NtpAfterIdleManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class FirstScreenHandlerImplTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private val androidBrowserConfigFeature: AndroidBrowserConfigFeature = mock()
    private val showOnAppLaunchFeature: ShowOnAppLaunchFeature = mock()
    private val settingsDataStore: SettingsDataStore = mock()
    private val showOnAppLaunchOptionHandler: ShowOnAppLaunchOptionHandler = mock {
        onBlocking { handleAfterInactivityOption(wasIdle = any(), currentMode = any()) } doReturn
            ShowOnAppLaunchResult(destinationUrl = null, treatment = null)
        onBlocking { handleAppLaunchOption(currentMode = any()) } doReturn
            ShowOnAppLaunchResult(destinationUrl = null, treatment = null)
    }
    private lateinit var showOnAppLaunchOptionDataStore: FakeShowOnAppLaunchOptionDataStore
    private val appBuildConfig: AppBuildConfig = mock()
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector = mock()
    private val duckChat: DuckChat = mock()
    private val tabRepository: TabRepository = mock()
    private val browserModeFlow = MutableStateFlow(BrowserMode.REGULAR)
    private val browserModeStateHolder: BrowserModeStateHolder = mock {
        on { currentMode } doReturn browserModeFlow
    }
    private val tabRepositoryProvider: BrowserModeDataProvider<TabRepository> = mock {
        on { forMode(any()) } doReturn tabRepository
    }
    private val systemAutofillEngagement: SystemAutofillEngagement = mock()
    private val customTabDetector: CustomTabDetector = mock()
    private val idleReturnToggle: Toggle = mock()
    private val showOnAppLaunchToggle: Toggle = mock()
    private val ntpAfterIdleManager: NtpAfterIdleManager = mock()
    private val modeSwitchRecreateSignal = ModeSwitchRecreateSignal()
    private val idleReturnLandingGate = IdleReturnLandingGate()
    private val newTabReturnHatchFeature = FakeFeatureToggleFactory.create(NewTabReturnHatchFeature::class.java).apply {
        idleReturnFirstFrameHold().setRawStoredState(State(enable = true))
    }
    private val returnSessionLandingListener: ReturnSessionLandingListener = mock()
    private val duckAiSessionCallback: DuckAiSessionCallback = mock()
    private val testScope = coroutineTestRule.testScope

    private lateinit var testee: FirstScreenHandlerImpl

    private val liveSelectedTab = MutableLiveData<TabEntity>()

    @Before
    fun setup() {
        showOnAppLaunchOptionDataStore = FakeShowOnAppLaunchOptionDataStore()
        whenever(androidBrowserConfigFeature.showNTPAfterIdleReturn()).thenReturn(idleReturnToggle)
        whenever(showOnAppLaunchFeature.self()).thenReturn(showOnAppLaunchToggle)
        whenever(settingsDataStore.userSelectedIdleThresholdSeconds).thenReturn(null)
        whenever(duckChat.isVoiceChatSessionActive(any())).thenReturn(false)
        whenever(customTabDetector.isCustomTab()).thenReturn(false)
        whenever(tabRepository.liveSelectedTab).thenReturn(liveSelectedTab)
        whenever(appBuildConfig.isNewInstall()).thenReturn(false)

        testee = createTestee()
    }

    private fun createTestee(appCoroutineScope: CoroutineScope = testScope) = FirstScreenHandlerImpl(
        androidBrowserConfigFeature = androidBrowserConfigFeature,
        showOnAppLaunchFeature = showOnAppLaunchFeature,
        settingsDataStore = settingsDataStore,
        showOnAppLaunchOptionHandler = showOnAppLaunchOptionHandler,
        showOnAppLaunchOptionDataStore = showOnAppLaunchOptionDataStore,
        appBuildConfig = appBuildConfig,
        duckDuckGoUrlDetector = duckDuckGoUrlDetector,
        duckChat = duckChat,
        tabRepositoryProvider = tabRepositoryProvider,
        browserModeStateHolder = browserModeStateHolder,
        ntpAfterIdleManager = ntpAfterIdleManager,
        systemAutofillEngagement = systemAutofillEngagement,
        customTabDetector = customTabDetector,
        modeSwitchRecreateSignal = modeSwitchRecreateSignal,
        returnSessionLandingListener = returnSessionLandingListener,
        dispatcherProvider = coroutineTestRule.testDispatcherProvider,
        appCoroutineScope = appCoroutineScope,
        idleThresholdResolver = RealIdleThresholdResolver(androidBrowserConfigFeature),
        duckAiSessionCallback = duckAiSessionCallback,
        idleReturnLandingGate = idleReturnLandingGate,
        newTabReturnHatchFeature = newTabReturnHatchFeature,
    )

    // --- new-user default is persisted on onOpen when conditions are met ---

    @Test
    fun whenOnOpenWithIdleReturnEnabledAndNewInstallAndNoOptionThenPersistsNewTabPage() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(0L)
        whenever(appBuildConfig.isNewInstall()).thenReturn(true)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertEquals(NewTabPage, showOnAppLaunchOptionDataStore.optionFlow.firstOrNull())
    }

    @Test
    fun whenOnOpenWithIdleReturnDisabledThenDoesNotPersistDefault() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(false)
        whenever(showOnAppLaunchToggle.isEnabled()).thenReturn(true)
        whenever(appBuildConfig.isNewInstall()).thenReturn(true)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertFalse(showOnAppLaunchOptionDataStore.hasOptionSelected())
    }

    @Test
    fun whenOnOpenAndNotNewInstallThenDoesNotPersistDefault() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(0L)
        whenever(appBuildConfig.isNewInstall()).thenReturn(false)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertFalse(showOnAppLaunchOptionDataStore.hasOptionSelected())
    }

    @Test
    fun whenOnOpenAndOptionAlreadySelectedThenDoesNotOverwrite() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(0L)
        whenever(appBuildConfig.isNewInstall()).thenReturn(true)
        showOnAppLaunchOptionDataStore.setShowOnAppLaunchOption(LastOpenedTab)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertEquals(LastOpenedTab, showOnAppLaunchOptionDataStore.optionFlow.firstOrNull())
    }

    // --- Idle return enabled (covers both fresh and non-fresh launches) ---

    @Test
    fun whenIdleReturnEnabledAndElapsedExceedsTimeoutThenDelegatesWithWasIdleTrue() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnThenLandingGateHoldsUntilLandingIsDecided() = runTest {
        givenIdleReturn()
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .doSuspendableAnswer { awaitCancellation() }

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)

        assertEquals(IdleReturnLandingGate.State.Pending, idleReturnLandingGate.state)
    }

    @Test
    fun whenFirstFrameHoldDisabledThenLandingGateStaysOpenOnIdleReturn() = runTest {
        givenIdleReturn()
        newTabReturnHatchFeature.idleReturnFirstFrameHold().setRawStoredState(State(enable = false))
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .doSuspendableAnswer { awaitCancellation() }

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)

        assertEquals(IdleReturnLandingGate.State.Open, idleReturnLandingGate.state)
    }

    @Test
    fun whenIdleReturnAddsNtpLandingTabThenLandingGateAwaitsThatTabAndItsHatch() = runTest {
        givenIdleReturn()
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(ShowOnAppLaunchResult(destinationUrl = null, treatment = AfterIdleTreatment.NTP, landingTabId = "ntp"))

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertEquals(IdleReturnLandingGate.State.AwaitingTab("ntp", awaitHatch = true), idleReturnLandingGate.state)
    }

    @Test
    fun whenIdleReturnLandsOnSpecificPageThenLandingGateAwaitsThatTabWithoutHatch() = runTest {
        givenIdleReturn()
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(ShowOnAppLaunchResult(destinationUrl = "https://example.com", treatment = null, landingTabId = "page"))

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertEquals(IdleReturnLandingGate.State.AwaitingTab("page", awaitHatch = false), idleReturnLandingGate.state)
    }

    @Test
    fun whenFreshIdleLaunchRestoresNtpThenLandingGateAwaitsItsHatch() = runTest {
        givenIdleReturn()
        liveSelectedTab.value = TabEntity(tabId = "restored", url = null)
        whenever(tabRepository.getSelectedTab()).thenReturn(TabEntity(tabId = "restored", url = null))

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertEquals(IdleReturnLandingGate.State.AwaitingTab("restored", awaitHatch = true), idleReturnLandingGate.state)
    }

    @Test
    fun whenIdleReturnKeepsCurrentTabThenLandingGateOpens() = runTest {
        givenIdleReturn()
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(ShowOnAppLaunchResult(destinationUrl = "https://example.com", treatment = AfterIdleTreatment.LUT))

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertEquals(IdleReturnLandingGate.State.Open, idleReturnLandingGate.state)
    }

    @Test
    fun whenIdleReturnIsSkippedForCustomTabThenLandingGateOpens() = runTest {
        givenIdleReturn()
        whenever(customTabDetector.isCustomTab()).thenReturn(true)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertEquals(IdleReturnLandingGate.State.Open, idleReturnLandingGate.state)
    }

    @Test
    fun whenLandingThrowsThenLandingGateOpens() = runTest {
        givenIdleReturn()
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .doSuspendableAnswer { throw IllegalStateException() }
        val scope = CoroutineScope(coroutineTestRule.testDispatcher + CoroutineExceptionHandler { _, _ -> })

        testee = createTestee(appCoroutineScope = scope)
        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        assertEquals(IdleReturnLandingGate.State.Open, idleReturnLandingGate.state)
    }

    @Test
    fun whenNonIdleReturnFollowsUnclaimedHoldThenLandingGateOpens() = runTest {
        idleReturnLandingGate.hold()
        idleReturnLandingGate.resolve("ntp")
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - 1000)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)

        assertEquals(IdleReturnLandingGate.State.Open, idleReturnLandingGate.state)
    }

    @Test
    fun whenReturnIsNotIdleThenLandingGateStaysOpen() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - 1000)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)

        assertEquals(IdleReturnLandingGate.State.Open, idleReturnLandingGate.state)
    }

    private fun givenIdleReturn() {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
    }

    @Test
    fun whenIdleReturnCreatesNtpTreatmentThenReportsAfterIdleNtpLanding() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(
                ShowOnAppLaunchResult(
                    destinationUrl = null,
                    treatment = AfterIdleTreatment.NTP,
                ),
            )

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = true,
                landing = ReturnSessionLanding.NTP,
            ),
        )
    }

    @Test
    fun whenIdleReturnResolvesToNtpBeforeItsAsyncTabSelectionThenStaleDuckAiTabDoesNotStartSession() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(
                ShowOnAppLaunchResult(
                    destinationUrl = null,
                    treatment = AfterIdleTreatment.NTP,
                ),
            )
        whenever(tabRepository.getSelectedTab()).thenReturn(TabEntity(tabId = "duckai-tab", url = "https://duck.ai/chat"))

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(duckAiSessionCallback).onLaunchLandingResolved(null, null)
    }

    @Test
    fun whenIdleReturnResolvesWhileAlreadyOnNtpThenReportsOrdinaryNtpLanding() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        liveSelectedTab.value = TabEntity(tabId = "ntp", url = null)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = false,
                landing = ReturnSessionLanding.NTP_USER_INITIATED,
            ),
        )
    }

    @Test
    fun whenIdleReturnResumesLutThenReportsAfterIdleClassifiedDestination() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        whenever(tabRepository.getSelectedTab()).thenReturn(TabEntity(tabId = "stale", url = null))
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(
                ShowOnAppLaunchResult(
                    destinationUrl = "https://example.com",
                    treatment = AfterIdleTreatment.LUT,
                ),
            )

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = true,
                landing = ReturnSessionLanding.WEB,
            ),
        )
    }

    @Test
    fun whenIdleSpecificPageResolvesToDuckAiThenReportsOrdinaryDuckAiLanding() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(
                ShowOnAppLaunchResult(
                    destinationUrl = "https://duck.ai/chat",
                    treatment = null,
                ),
            )
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = false,
                landing = ReturnSessionLanding.DUCK_AI,
            ),
        )
    }

    @Test
    fun whenIdleSpecificPageResolvesToDuckAiThenFullTabVisibleReportedWithChatIdBaseline() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(
                ShowOnAppLaunchResult(
                    destinationUrl = "https://duck.ai/chat?chatID=chat-a",
                    treatment = null,
                ),
            )
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        whenever(tabRepository.getSelectedTab()).thenReturn(TabEntity(tabId = "tab-1", url = "https://duck.ai/chat?chatID=chat-a"))

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(duckAiSessionCallback).onLaunchLandingResolved("tab-1", "https://duck.ai/chat?chatID=chat-a")
    }

    @Test
    fun whenResolvedDestinationIsNotDuckAiThenLandingResolvedIsStillReported() = runTest {
        // Reported regardless of destination: it's what tells the coordinator this app-open's landing
        // decision is resolved, so a later tab switch can trust it's safe to start a session.
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(
                ShowOnAppLaunchResult(
                    destinationUrl = "https://example.com",
                    treatment = null,
                ),
            )
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(false)
        whenever(tabRepository.getSelectedTab()).thenReturn(TabEntity(tabId = "tab-1", url = "https://example.com"))

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(duckAiSessionCallback).onLaunchLandingResolved(null, null)
    }

    @Test
    fun whenNoTabIsSelectedThenLandingResolvedIsStillReportedWithNullTabData() = runTest {
        // Reported even with no tab selected: it's what tells the coordinator this app-open's landing
        // decision is resolved, so a tab added afterward isn't locked out of starting a session.
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        whenever(tabRepository.getSelectedTab()).thenReturn(null)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(duckAiSessionCallback).onLaunchLandingResolved(null, null)
    }

    @Test
    fun whenResolvedDestinationIsSerpThenReportsSerpLanding() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .thenReturn(
                ShowOnAppLaunchResult(
                    destinationUrl = "https://duckduckgo.com/?q=test",
                    treatment = AfterIdleTreatment.LUT,
                ),
            )
        whenever(duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(any())).thenReturn(true)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = true,
                landing = ReturnSessionLanding.SERP,
            ),
        )
    }

    @Test
    fun whenIdleReturnEnabledAndFreshLaunchAndElapsedExceedsTimeoutThenDelegatesWithWasIdleTrue() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnEnabledAndElapsedUnderTimeoutThenDoesNothing() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val thirtySecondsAgo = System.currentTimeMillis() - (30 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(thirtySecondsAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = false,
                landing = ReturnSessionLanding.NTP_USER_INITIATED,
            ),
        )
    }

    @Test
    fun whenIdleReturnEnabledAndFreshLaunchAndElapsedUnderTimeoutThenDoesNothing() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val thirtySecondsAgo = System.currentTimeMillis() - (30 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(thirtySecondsAgo)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
    }

    @Test
    fun whenIdleReturnEnabledAndNoTimestampThenDelegatesWithWasIdleFalse() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(0L)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = false, currentMode = BrowserMode.REGULAR)
        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = false,
                landing = ReturnSessionLanding.NTP_USER_INITIATED,
            ),
        )
    }

    @Test
    fun whenIdleReturnEnabledAndElapsedExactlyEqualsTimeoutThenDelegatesWithWasIdleTrue() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val exactlyFiveMinutesAgo = System.currentTimeMillis() - (5 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(exactlyFiveMinutesAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnEnabledAndSettingsNullThenUsesDefaultTimeout() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn(null)
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnEnabledAndSettingsNullAndUnderDefaultTimeoutThenDoesNothing() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn(null)
        val thirtySecondsAgo = System.currentTimeMillis() - (30 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(thirtySecondsAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = false,
                landing = ReturnSessionLanding.NTP_USER_INITIATED,
            ),
        )
    }

    @Test
    fun whenIdleReturnEnabledAndSettingsMalformedThenUsesDefaultTimeout() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("not json")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnEnabledAndDefaultIdleThresholdSecondsMissingThenUsesDefaultTimeout() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"otherKey": 30}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnEnabledAndTimeoutExceededThenDoesNotCheckShowOnAppLaunch() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchToggle, never()).isEnabled()
    }

    // --- Idle return disabled (legacy ShowOnAppLaunch behavior) ---

    @Test
    fun whenIdleReturnDisabledAndFreshLaunchAndShowOnAppLaunchEnabledThenDelegates() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(false)
        whenever(showOnAppLaunchToggle.isEnabled()).thenReturn(true)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAppLaunchOption(BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnDisabledAndFreshLaunchAndShowOnAppLaunchDisabledThenDoesNothing() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(false)
        whenever(showOnAppLaunchToggle.isEnabled()).thenReturn(false)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
    }

    @Test
    fun whenIdleReturnDisabledAndNotFreshLaunchThenDoesNothing() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(false)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
        verify(showOnAppLaunchToggle, never()).isEnabled()
    }

    // --- Opened by an activity that skips the launch landing ---

    @Test
    fun whenIdleReturnOpenedByLandingSkippingActivityThenKeepsCurrentLandingAndReportsIt() = runTest {
        givenIdleReturn()
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        val chatTab = TabEntity(tabId = "tab-1", url = "https://duck.ai/chat?chatID=chat-a")
        whenever(tabRepository.getSelectedTab()).thenReturn(chatTab)

        testee.onOpen(isFreshLaunch = false, openedBy = LandingSkippingActivity::class.java)

        assertEquals(IdleReturnLandingGate.State.Open, idleReturnLandingGate.state)
        testScope.testScheduler.advanceUntilIdle()
        verifyNoInteractions(showOnAppLaunchOptionHandler)
        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(afterIdle = false, landing = ReturnSessionLanding.DUCK_AI),
        )
        verify(duckAiSessionCallback).onLaunchLandingResolved("tab-1", "https://duck.ai/chat?chatID=chat-a")
        assertEquals(IdleReturnLandingGate.State.Open, idleReturnLandingGate.state)
    }

    @Test
    fun whenFreshIdleLaunchOnNtpOpenedByLandingSkippingActivityThenNtpAfterIdleIsNotApplied() = runTest {
        givenIdleReturn()
        liveSelectedTab.value = TabEntity(tabId = "ntp", url = null)

        testee.onOpen(isFreshLaunch = true, openedBy = LandingSkippingActivity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(ntpAfterIdleManager, never()).onIdleReturnTriggered()
        verifyNoInteractions(showOnAppLaunchOptionHandler)
    }

    @Test
    fun whenFreshLaunchWithShowOnAppLaunchOpenedByLandingSkippingActivityThenShowOnLaunchIsNotApplied() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(false)
        whenever(showOnAppLaunchToggle.isEnabled()).thenReturn(true)

        testee.onOpen(isFreshLaunch = true, openedBy = LandingSkippingActivity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
        verify(duckAiSessionCallback).onLaunchLandingResolved(null, null)
    }

    @Test
    fun whenIdleReturnOpenedByAnotherActivityThenAppliesLaunchLanding() = runTest {
        givenIdleReturn()
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR))
            .doSuspendableAnswer { awaitCancellation() }

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)

        assertEquals(IdleReturnLandingGate.State.Pending, idleReturnLandingGate.state)
        testScope.testScheduler.runCurrent()
        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    private class LandingSkippingActivity : Activity(), SkipsLaunchLanding

    // --- Voice session active (idle return path) ---

    @Test
    fun whenIdleReturnEnabledAndElapsedExceedsTimeoutAndVoiceSessionActiveOnDuckAiTabThenDoesNothing() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        whenever(duckChat.isVoiceChatSessionActive(any())).thenReturn(true)
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        val duckAiTab = TabEntity(tabId = "tab1", url = "https://duck.ai/?mode=voice-mode")
        whenever(tabRepository.getSelectedTab()).thenReturn(duckAiTab)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = false,
                landing = ReturnSessionLanding.DUCK_AI,
            ),
        )
    }

    @Test
    fun whenIdleReturnEnabledAndElapsedExceedsTimeoutAndNoVoiceSessionOnSelectedTabThenDelegates() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        whenever(duckChat.isVoiceChatSessionActive("tab1")).thenReturn(false)
        whenever(duckChat.isVoiceChatSessionActive("tab2")).thenReturn(true)
        val selectedTab = TabEntity(tabId = "tab1", url = "https://example.com")
        whenever(tabRepository.getSelectedTab()).thenReturn(selectedTab)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnEnabledAndElapsedExceedsTimeoutAndNoVoiceSessionActiveThenDelegates() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        whenever(duckChat.isVoiceChatSessionActive(any())).thenReturn(false)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    // --- Voice session active (legacy fresh launch path) ---

    @Test
    fun whenIdleReturnDisabledAndFreshLaunchAndShowOnAppLaunchEnabledAndVoiceSessionActiveOnDuckAiTabThenDoesNothing() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(false)
        whenever(showOnAppLaunchToggle.isEnabled()).thenReturn(true)
        whenever(duckChat.isVoiceChatSessionActive(any())).thenReturn(true)
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        val duckAiTab = TabEntity(tabId = "tab1", url = "https://duck.ai/?mode=voice-mode")
        whenever(tabRepository.getSelectedTab()).thenReturn(duckAiTab)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
    }

    @Test
    fun whenIdleReturnDisabledAndFreshLaunchAndShowOnAppLaunchEnabledAndNoVoiceSessionOnSelectedTabThenDelegates() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(false)
        whenever(showOnAppLaunchToggle.isEnabled()).thenReturn(true)
        whenever(duckChat.isVoiceChatSessionActive("tab1")).thenReturn(false)
        whenever(duckChat.isVoiceChatSessionActive("tab2")).thenReturn(true)
        val selectedTab = TabEntity(tabId = "tab1", url = "https://example.com")
        whenever(tabRepository.getSelectedTab()).thenReturn(selectedTab)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAppLaunchOption(BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnDisabledAndFreshLaunchAndShowOnAppLaunchEnabledAndNoVoiceSessionActiveThenDelegates() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(false)
        whenever(showOnAppLaunchToggle.isEnabled()).thenReturn(true)
        whenever(duckChat.isVoiceChatSessionActive(any())).thenReturn(false)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAppLaunchOption(BrowserMode.REGULAR)
    }

    // --- Synchronous onIdleReturnTriggered (only on fresh launch when current tab is already an NTP) ---

    @Test
    fun whenFreshLaunchAndIdleReturnEnabledAndIdleAndCurrentTabIsNtpThenAppliesNtpTreatmentSynchronously() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        liveSelectedTab.value = TabEntity(tabId = "ntp", url = null)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)

        // Called synchronously from onOpen, before any coroutine advances.
        verify(ntpAfterIdleManager).onIdleReturnTriggered()
        testScope.testScheduler.advanceUntilIdle()
        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = true,
                landing = ReturnSessionLanding.NTP,
            ),
        )
    }

    @Test
    fun whenNotFreshLaunchAndIdleAndCurrentTabIsNtpThenDoesNotNotifyNtpAfterIdleManager() {
        // On plain background+resume (non-fresh) with the same NTP still selected, no new
        // onNtpShown will fire to consume the pending flag, so triggering would leak the
        // classification onto the next manually-shown NTP.
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        liveSelectedTab.value = TabEntity(tabId = "ntp", url = null)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)

        verify(ntpAfterIdleManager, never()).onIdleReturnTriggered()
    }

    @Test
    fun whenFreshLaunchAndIdleReturnEnabledAndIdleAndCurrentTabHasUrlThenDoesNotNotifyNtpAfterIdleManager() {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        liveSelectedTab.value = TabEntity(tabId = "web", url = "https://example.com")

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)

        verify(ntpAfterIdleManager, never()).onIdleReturnTriggered()
    }

    @Test
    fun whenFreshLaunchAndIdleReturnEnabledAndElapsedUnderTimeoutThenDoesNotNotifyNtpAfterIdleManager() {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val thirtySecondsAgo = System.currentTimeMillis() - (30 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(thirtySecondsAgo)
        liveSelectedTab.value = TabEntity(tabId = "ntp", url = null)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)

        verify(ntpAfterIdleManager, never()).onIdleReturnTriggered()
    }

    @Test
    fun whenFreshLaunchAndIdleReturnEnabledAndNoPriorTimestampThenDoesNotNotifyNtpAfterIdleManager() {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(0L)
        liveSelectedTab.value = TabEntity(tabId = "ntp", url = null)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)

        verify(ntpAfterIdleManager, never()).onIdleReturnTriggered()
    }

    @Test
    fun whenFreshLaunchAndIdleReturnDisabledThenDoesNotNotifyNtpAfterIdleManager() {
        whenever(idleReturnToggle.isEnabled()).thenReturn(false)
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        liveSelectedTab.value = TabEntity(tabId = "ntp", url = null)

        testee.onOpen(isFreshLaunch = true, openedBy = Activity::class.java)

        verify(ntpAfterIdleManager, never()).onIdleReturnTriggered()
    }

    // --- onClose ---

    @Test
    fun whenOnCloseThenWritesTimestamp() {
        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testee.onClose()

        verify(settingsDataStore).lastSessionBackgroundTimestamp = org.mockito.kotlin.any()
        verify(returnSessionLandingListener).onReturnClosed()
    }

    @Test
    fun whenOnCloseThenClearsAutofillIdleReturnFlag() {
        testee.onClose()

        verify(systemAutofillEngagement).clearIdleReturnTriggered()
    }

    // --- User preference overrides RC default ---

    @Test
    fun whenUserPreferenceSetThenIgnoresRCAndUsesUserValue() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn(
            """{"defaultIdleThresholdSeconds": 300}""",
        )
        // User set 60s; last backgrounded 61s ago → should trigger (61 >= 60)
        whenever(settingsDataStore.userSelectedIdleThresholdSeconds).thenReturn(60L)
        val sixtyOneSecondsAgo = System.currentTimeMillis() - (61 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixtyOneSecondsAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenUserPreferenceSetAndUnderUserThresholdThenDoesNothing() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn(
            """{"defaultIdleThresholdSeconds": 300}""",
        )
        // User set 60s; RC says 300s; last backgrounded 30s ago → should NOT trigger
        whenever(settingsDataStore.userSelectedIdleThresholdSeconds).thenReturn(60L)
        val thirtySecondsAgo = System.currentTimeMillis() - (30 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(thirtySecondsAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
    }

    // --- RC default used directly ---

    @Test
    fun whenRCDefaultSetThenUsesRCDefault() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn(
            """{"defaultIdleThresholdSeconds": 60}""",
        )
        // RC default 60s; last backgrounded 61s ago → should trigger
        whenever(settingsDataStore.userSelectedIdleThresholdSeconds).thenReturn(null)
        val sixtyOneSecondsAgo = System.currentTimeMillis() - (61 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixtyOneSecondsAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenRCDefaultSetAndUnderThresholdThenDoesNothing() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn(
            """{"defaultIdleThresholdSeconds": 120}""",
        )
        // RC default 120s; last backgrounded 60s ago → should NOT trigger
        whenever(settingsDataStore.userSelectedIdleThresholdSeconds).thenReturn(null)
        val sixtySecondsAgo = System.currentTimeMillis() - (60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixtySecondsAgo)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verifyNoInteractions(showOnAppLaunchOptionHandler)
    }

    @Test
    fun whenIdleReturnEnabledAndElapsedExceedsTimeoutAndIsCustomTabThenDoesNotDelegate() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        whenever(customTabDetector.isCustomTab()).thenReturn(true)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler, never()).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = false,
                landing = ReturnSessionLanding.NTP_USER_INITIATED,
            ),
        )
    }

    @Test
    fun whenIdleReturnEnabledAndNoTimestampAndIsCustomTabThenDoesNotDelegate() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(0L)
        whenever(customTabDetector.isCustomTab()).thenReturn(true)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler, never()).handleAfterInactivityOption(wasIdle = false, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnEnabledAndElapsedExceedsTimeoutAndIsNotCustomTabThenDelegates() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        whenever(customTabDetector.isCustomTab()).thenReturn(false)

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(showOnAppLaunchOptionHandler).handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.REGULAR)
    }

    @Test
    fun whenIdleReturnRunsInFireModeThenReportsNoTreatment() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(System.currentTimeMillis() - (6 * 60 * 1000))
        browserModeFlow.value = BrowserMode.FIRE
        whenever(showOnAppLaunchOptionHandler.handleAfterInactivityOption(wasIdle = true, currentMode = BrowserMode.FIRE))
            .thenReturn(
                ShowOnAppLaunchResult(
                    destinationUrl = "https://example.com",
                    treatment = null,
                ),
            )

        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(returnSessionLandingListener).onReturnLandingResolved(
            ReturnSessionLandingResult(
                afterIdle = false,
                landing = ReturnSessionLanding.WEB,
            ),
        )
    }

    // --- Mode-switch recreate guard ---

    @Test
    fun whenModeSwitchRecreateSignalPendingThenOnOpenSkipsLaunchHandling() = runTest {
        whenever(idleReturnToggle.isEnabled()).thenReturn(true)
        whenever(idleReturnToggle.getSettings()).thenReturn("""{"defaultIdleThresholdSeconds": 300}""")
        val sixMinutesAgo = System.currentTimeMillis() - (6 * 60 * 1000)
        whenever(settingsDataStore.lastSessionBackgroundTimestamp).thenReturn(sixMinutesAgo)
        liveSelectedTab.value = TabEntity(tabId = "ntp", url = null)

        modeSwitchRecreateSignal.markPending()
        testee.onOpen(isFreshLaunch = false, openedBy = Activity::class.java)
        testScope.testScheduler.advanceUntilIdle()

        verify(ntpAfterIdleManager, never()).onIdleReturnTriggered()
        verifyNoInteractions(showOnAppLaunchOptionHandler)
    }
}
