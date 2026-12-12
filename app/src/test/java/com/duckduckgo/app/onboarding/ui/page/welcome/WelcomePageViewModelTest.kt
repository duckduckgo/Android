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

package com.duckduckgo.app.onboarding.ui.page.welcome

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import app.cash.turbine.test
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.defaultbrowsing.DefaultBrowserDetector
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.global.DefaultRoleBrowserDialog
import com.duckduckgo.app.global.install.AppInstallStore
import com.duckduckgo.app.onboarding.CustomAiOnboardingStore
import com.duckduckgo.app.onboarding.OnboardingExperimentMetrics
import com.duckduckgo.app.onboarding.TestOption
import com.duckduckgo.app.onboarding.orchestrator.DeviceMigrationPlanProvider
import com.duckduckgo.app.onboarding.orchestrator.NewUserBrowserActivityAction
import com.duckduckgo.app.onboarding.orchestrator.NewUserBrowserActivityStep
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingActivityDialog
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingActivityStep
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingEvent
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingPlanBootstrapper
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingPlanProvider
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingStepIds
import com.duckduckgo.app.onboarding.orchestrator.PasswordImportOutcome
import com.duckduckgo.app.onboarding.orchestrator.PasswordImportResult
import com.duckduckgo.app.onboarding.orchestrator.PendingOnboardingStarter
import com.duckduckgo.app.onboarding.store.AppStage
import com.duckduckgo.app.onboarding.store.OnboardingStore
import com.duckduckgo.app.onboarding.store.UserStageStore
import com.duckduckgo.app.onboarding.ui.OnboardingSkipper
import com.duckduckgo.app.onboarding.ui.page.OnboardingBackground
import com.duckduckgo.app.onboarding.ui.page.welcome.WelcomePageViewModel.Command
import com.duckduckgo.app.onboarding.ui.page.welcome.WelcomePageViewModel.Screen
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.app.widget.ui.WidgetCapabilities
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.autofill.api.ImportPasswords
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsResult
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsStatus
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.devicemigration.api.DeviceMigration
import com.duckduckgo.onboarding.api.LinearOnboardingEvent
import com.duckduckgo.onboarding.api.LinearOnboardingOrchestrator
import com.duckduckgo.onboarding.api.LinearOnboardingPlan
import com.duckduckgo.onboarding.api.LinearOnboardingResult
import com.duckduckgo.onboarding.api.LinearOnboardingState
import com.duckduckgo.onboarding.api.LinearOnboardingTransition
import com.duckduckgo.onboarding.impl.LinearOnboardingOrchestratorImpl
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@SuppressLint("DenyListedApi")
class WelcomePageViewModelTest {

    @get:Rule
    @Suppress("unused")
    val coroutineRule = CoroutineTestRule()

    private val mockDefaultRoleBrowserDialog: DefaultRoleBrowserDialog = mock()
    private val mockContext: Context = mock()
    private val pixel: Pixel = mock()
    private val mockOnboardingExperimentMetrics: OnboardingExperimentMetrics = mock()
    private val mockAppInstallStore: AppInstallStore = mock()
    private val mockWidgetCapabilities: WidgetCapabilities = mock()
    private val mockDefaultBrowserDetector: DefaultBrowserDetector = mock()
    private val customAiOnboardingStore: CustomAiOnboardingStore = mock()
    private val mockPendingOnboardingStarter: PendingOnboardingStarter = mock()
    private val mockOnboardingStore: OnboardingStore = mock()
    private val mockShownPixels: OnboardingDialogShownPixels = mock()

    // Default harness: mock orchestrator left NotStarted, so the view model renders no dialog and emits no
    // commands on its own — the interaction tests drive a single method and assert exactly what it emits.
    private val orchestratorState = MutableStateFlow<LinearOnboardingState>(LinearOnboardingState.NotStarted)
    private val mockOrchestrator: LinearOnboardingOrchestrator = mock {
        on { state } doReturn orchestratorState
    }

    // Real orchestrator, used by the flow tests that need an actual plan and step rendered.
    private val realOrchestrator = LinearOnboardingOrchestratorImpl()

    private val recordedEvents = mutableListOf<LinearOnboardingEvent>()

    // Records the event the view model emitted and stays on the same dialog. Presented is the view model's
    // "step rendered" signal, so it is filtered out as noise.
    private val recordAndStay: suspend (LinearOnboardingEvent) -> LinearOnboardingTransition = { event ->
        if (event !is NewUserOnboardingEvent.Presented) {
            recordedEvents.add(event)
        }
        LinearOnboardingTransition.Stay
    }

    // Migration harness: the real starter, migration plan and bootstrapper over the real orchestrator, so the
    // tests follow the same plans the app runs.
    private val mockAppBuildConfig: AppBuildConfig = mock()
    private val mockNotificationManager: NotificationManagerCompat = mock()
    private val mockUserStageStore: UserStageStore = mock()
    private val mockNewUserPlanProvider: NewUserOnboardingPlanProvider = mock()
    private val deviceMigration = FakeDeviceMigration()

    @Before
    fun setUp() {
        runBlocking {
            whenever(customAiOnboardingStore.isEnabled()).thenReturn(false)
            // The default harness owes a run that the mock orchestrator never publishes, so nothing renders.
            whenever(mockPendingOnboardingStarter.startPending()).thenReturn(
                LinearOnboardingState.InProgress(
                    rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID,
                    currentPlan = planAt(NewUserOnboardingActivityDialog.ComparisonChart),
                    currentStepIndex = 0,
                ),
            )
        }
    }

    private val mockImportPasswords: ImportPasswords = mock()

    private fun givenImportStatus(vararg statuses: ImportPasswordsStatus) {
        whenever(mockImportPasswords.importStatus()).thenReturn(flowOf(*statuses))
    }

    private fun createViewModel(
        orchestrator: LinearOnboardingOrchestrator = mockOrchestrator,
        pendingOnboardingStarter: PendingOnboardingStarter = mockPendingOnboardingStarter,
    ): WelcomePageViewModel = WelcomePageViewModel(
        orchestrator = orchestrator,
        pendingOnboardingStarter = pendingOnboardingStarter,
        dialogConfigResolver = DialogConfigResolver(mockOnboardingStore, mockAppBuildConfig),
        shownPixels = mockShownPixels,
        dispatchers = coroutineRule.testDispatcherProvider,
        widgetCapabilities = mockWidgetCapabilities,
        defaultBrowserDetector = mockDefaultBrowserDetector,
        defaultRoleBrowserDialog = mockDefaultRoleBrowserDialog,
        context = mockContext,
        pixel = pixel,
        appInstallStore = mockAppInstallStore,
        customAiOnboardingStore = customAiOnboardingStore,
        importPasswords = mockImportPasswords,
        onboardingExperimentMetrics = mockOnboardingExperimentMetrics,
    )

    // A one-step plan that renders [dialog]. By default the step records every event it is handed and stays put,
    // so the view model keeps showing [dialog] and the test can assert what it emitted.
    private fun planAt(
        dialog: NewUserOnboardingActivityDialog,
        id: String = "step",
        transition: suspend (LinearOnboardingEvent) -> LinearOnboardingTransition = recordAndStay,
        result: suspend () -> LinearOnboardingResult? = { null },
    ): LinearOnboardingPlan = LinearOnboardingPlan(
        id = NewUserOnboardingPlanProvider.ROOT_PLAN_ID,
        steps = listOf(NewUserOnboardingActivityStep(id = id, pixelName = null, transition = transition, resolveDialog = { dialog })),
        result = result,
    )

    private suspend fun startAt(
        dialog: NewUserOnboardingActivityDialog,
        id: String = "step",
        transition: suspend (LinearOnboardingEvent) -> LinearOnboardingTransition = recordAndStay,
        result: suspend () -> LinearOnboardingResult? = { null },
    ): WelcomePageViewModel {
        realOrchestrator.startPlan(planAt(dialog, id, transition, result))
        return createViewModel(realOrchestrator)
    }

    private val quickSetupDialog = NewUserOnboardingActivityDialog.QuickSetup(
        showSplitOption = true,
        hideSetDefaultBrowserRow = false,
        hideAddWidgetRow = false,
        hideAddressBarRow = false,
        isReinstallUser = false,
    )

    private fun quickSetupStateFlow(testee: WelcomePageViewModel): MutableStateFlow<QuickSetupContentState> {
        val dialog = testee.viewState.value.screen as Screen.Dialog
        val content = dialog.config.content as ContentConfig.QuickSetup
        return testee.contentValues.contentState(dialog.stepId, content)
    }

    private fun quickSetupState(testee: WelcomePageViewModel): QuickSetupContentState =
        quickSetupStateFlow(testee).value

    private fun bindContent(testee: WelcomePageViewModel) {
        val dialog = testee.viewState.value.screen as Screen.Dialog
        testee.onBeforeContentBound(dialog.stepId, dialog.config.content)
    }

    private fun importCompleteState(testee: WelcomePageViewModel): MutableStateFlow<ImportCompleteContentState> {
        val dialog = testee.viewState.value.screen as Screen.Dialog
        val content = dialog.config.content as ContentConfig.ImportComplete
        return testee.contentValues.contentState(dialog.stepId, content)
    }

    private suspend fun startAtBrowserStep(): WelcomePageViewModel {
        val browserStep = NewUserBrowserActivityStep(
            id = "duck_ai_demo",
            pixelName = null,
            transition = { LinearOnboardingTransition.Stay },
            resolveAction = { NewUserBrowserActivityAction.RunDuckAiOnboardingDemo("x") },
        )
        realOrchestrator.startPlan(LinearOnboardingPlan(id = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, steps = listOf(browserStep)))
        return createViewModel(realOrchestrator)
    }

    @Test
    fun `publishes the resolved config and reports the step as presented`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ComparisonChart)
        advanceUntilIdle()

        val screen = testee.viewState.value.screen as Screen.Dialog
        assertEquals("step", screen.stepId)
        assertEquals(OnboardingBackground.Horizon, screen.config.background)
        assertTrue(screen.animateEntry)
    }

    @Test
    fun `stops animating a step's entry once it has been rendered`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ComparisonChart)
        advanceUntilIdle()

        testee.onDialogRendered("step")

        assertFalse((testee.viewState.value.screen as Screen.Dialog).animateEntry)
    }

    @Test
    fun `keeps animating when a later step is reported as rendered`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ComparisonChart)
        advanceUntilIdle()

        testee.onDialogRendered("a_different_step")

        assertTrue((testee.viewState.value.screen as Screen.Dialog).animateEntry)
    }

    @Test
    fun `forwards a cta event to the orchestrator untouched`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ComparisonChart)
        advanceUntilIdle()

        testee.onEvent(NewUserOnboardingEvent.ContinueClicked)
        advanceUntilIdle()

        assertEquals(listOf(NewUserOnboardingEvent.ContinueClicked), recordedEvents)
    }

    @Test
    fun `requests the notification permission for the notification dialog`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.NotificationPermission)

        testee.commands.test {
            advanceUntilIdle()
            assertEquals(Command.RequestNotificationPermissions, awaitItem())
        }
    }

    @Test
    fun `shows the default browser dialog when the system offers one`() = runTest {
        whenever(mockDefaultRoleBrowserDialog.createIntent(any())).thenReturn(Intent())
        val testee = startAt(NewUserOnboardingActivityDialog.DefaultBrowserPrompt)

        testee.commands.test {
            advanceUntilIdle()
            assertTrue(awaitItem() is Command.ShowDefaultBrowserDialog)
        }
    }

    @Test
    fun `finishes onboarding when the plan completes with no result`() = runTest {
        val testee = startAt(
            dialog = NewUserOnboardingActivityDialog.ComparisonChart,
            transition = { LinearOnboardingTransition.Advance },
        )

        testee.commands.test {
            testee.onEvent(NewUserOnboardingEvent.ContinueClicked)
            advanceUntilIdle()
            assertEquals(Command.Finish, awaitItem())
        }
    }

    @Test
    fun `hands off to the browser when the current step is browser hosted`() = runTest {
        val testee = startAtBrowserStep()

        testee.commands.test {
            advanceUntilIdle()
            assertEquals(Command.HandOffToBrowserActivity, awaitItem())
        }
    }

    @Test
    fun `asks for the intro to play on the intro step, passing through withDuckAi`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.IntroAnimation(withDuckAi = true))
        advanceUntilIdle()

        assertEquals(Screen.Intro.Play(withDuckAi = true), testee.viewState.value.screen)
    }

    @Test
    fun `asks for the intro to be restored once it has started, without waiting for it to finish`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.IntroAnimation(withDuckAi = true))
        advanceUntilIdle()

        testee.onIntroAnimationStarted()

        assertEquals(Screen.Intro.Restore(withDuckAi = true), testee.viewState.value.screen)
    }

    @Test
    fun `keeps the intro on screen while the flow crosses a step with no dialog to render`() = runTest {
        val introStep = NewUserOnboardingActivityStep(
            id = "intro",
            pixelName = null,
            transition = { event ->
                if (event is NewUserOnboardingEvent.IntroAnimationFinished) {
                    LinearOnboardingTransition.Advance
                } else {
                    LinearOnboardingTransition.Stay
                }
            },
            resolveDialog = { NewUserOnboardingActivityDialog.IntroAnimation(withDuckAi = true) },
        )
        val promptStep = NewUserOnboardingActivityStep(
            id = "prompt",
            pixelName = null,
            transition = { LinearOnboardingTransition.Stay },
            resolveDialog = { NewUserOnboardingActivityDialog.DefaultBrowserPrompt },
        )
        realOrchestrator.startPlan(
            LinearOnboardingPlan(id = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, steps = listOf(introStep, promptStep)),
        )
        val testee = createViewModel(realOrchestrator)
        advanceUntilIdle()
        testee.onIntroAnimationStarted()

        testee.onIntroAnimationFinished()
        advanceUntilIdle()

        assertEquals(Screen.Intro.Restore(withDuckAi = true), testee.viewState.value.screen)
    }

    @Test
    fun `keeps the last dialog on screen while the flow crosses a step with no dialog to render`() = runTest {
        val comparisonStep = NewUserOnboardingActivityStep(
            id = "comparison",
            pixelName = null,
            transition = { event ->
                if (event is NewUserOnboardingEvent.IntroAnimationFinished) {
                    LinearOnboardingTransition.Advance
                } else {
                    LinearOnboardingTransition.Stay
                }
            },
            resolveDialog = { NewUserOnboardingActivityDialog.ComparisonChart },
        )
        val promptStep = NewUserOnboardingActivityStep(
            id = "prompt",
            pixelName = null,
            transition = { LinearOnboardingTransition.Stay },
            resolveDialog = { NewUserOnboardingActivityDialog.DefaultBrowserPrompt },
        )
        realOrchestrator.startPlan(
            LinearOnboardingPlan(id = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, steps = listOf(comparisonStep, promptStep)),
        )
        val testee = createViewModel(realOrchestrator)
        advanceUntilIdle()

        testee.onIntroAnimationFinished()
        advanceUntilIdle()

        assertEquals("comparison", (testee.viewState.value.screen as Screen.Dialog).stepId)
    }

    @Test
    fun `asks for nothing to be drawn on a step with no dialog to render`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.DefaultBrowserPrompt)
        advanceUntilIdle()

        assertEquals(Screen.None, testee.viewState.value.screen)
    }

    @Test
    fun `asks for nothing before the flow has reached a step`() = runTest {
        val testee = createViewModel()
        advanceUntilIdle()

        assertNull(testee.viewState.value.screen)
    }

    @Test
    fun `stops asking for the intro once the flow leaves the intro step`() = runTest {
        val introStep = NewUserOnboardingActivityStep(
            id = "intro",
            pixelName = null,
            transition = { event ->
                if (event is NewUserOnboardingEvent.IntroAnimationFinished) {
                    LinearOnboardingTransition.Advance
                } else {
                    LinearOnboardingTransition.Stay
                }
            },
            resolveDialog = { NewUserOnboardingActivityDialog.IntroAnimation() },
        )
        val comparisonStep = NewUserOnboardingActivityStep(
            id = "comparison",
            pixelName = null,
            transition = { LinearOnboardingTransition.Stay },
            resolveDialog = { NewUserOnboardingActivityDialog.ComparisonChart },
        )
        realOrchestrator.startPlan(
            LinearOnboardingPlan(id = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, steps = listOf(introStep, comparisonStep)),
        )
        val testee = createViewModel(realOrchestrator)
        advanceUntilIdle()
        testee.onIntroAnimationStarted()

        testee.onIntroAnimationFinished()
        advanceUntilIdle()

        assertEquals("comparison", (testee.viewState.value.screen as Screen.Dialog).stepId)
    }

    @Test
    fun `emits IntroAnimationFinished to the orchestrator when the intro finishes`() = runTest {
        val testee = startAt(dialog = NewUserOnboardingActivityDialog.IntroAnimation())
        advanceUntilIdle()

        testee.onIntroAnimationFinished()
        advanceUntilIdle()

        assertEquals(listOf(NewUserOnboardingEvent.IntroAnimationFinished), recordedEvents)
    }

    @Test
    fun `forwards a submitted input demo query to the orchestrator`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ComparisonChart)
        advanceUntilIdle()

        testee.onContentInteraction(ContentInteraction.SubmitInputPreview(query = "cats", isChat = true, fromSuggestion = true))
        advanceUntilIdle()

        assertEquals(
            listOf(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "cats", isChat = true, fromSuggestion = true)),
            recordedEvents,
        )
    }

    @Test
    fun `forwards a single choice option picked in the content to the orchestrator`() = runTest {
        val option = TestOption("duckAI")
        val testee = startAt(NewUserOnboardingActivityDialog.TogglePosition(options = listOf(option)))
        advanceUntilIdle()

        testee.onContentInteraction(ContentInteraction.SelectSingleChoiceOption(option))
        advanceUntilIdle()

        assertEquals(listOf(NewUserOnboardingEvent.SingleChoiceConfirmed(option)), recordedEvents)
    }

    @Test
    fun `fires the shown pixel for a dialog it renders`() = runTest {
        startAt(NewUserOnboardingActivityDialog.ComparisonChart)
        advanceUntilIdle()

        verify(mockShownPixels).fireFor(NewUserOnboardingActivityDialog.ComparisonChart)
    }

    @Test
    fun `fires no shown pixel for a command only dialog`() = runTest {
        startAt(NewUserOnboardingActivityDialog.NotificationPermission)
        advanceUntilIdle()

        verifyNoInteractions(mockShownPixels)
    }

    @Test
    fun `renders the sync restore dialog instead of skipping onboarding`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.SyncRestore)
        advanceUntilIdle()

        val content = (testee.viewState.value.screen as Screen.Dialog).config.content as ContentConfig.Welcome
        assertEquals(TextConfig.Resource(R.string.syncRestoreDialogBrandDesignTitle), content.title)
        assertTrue(recordedEvents.isEmpty())
    }

    @Test
    fun `asks for the address bar bottom sheet with the current quick setup selection`() = runTest {
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.commands.test {
            testee.onContentInteraction(ContentInteraction.QuickSetupEditAddressBarPosition)
            advanceUntilIdle()
            assertEquals(
                Command.ShowQuickSetupAddressBarPositionBottomSheet(
                    initialSelection = OmnibarType.SINGLE_TOP,
                    showSplitOption = true,
                ),
                awaitItem(),
            )
        }
    }

    @Test
    fun `writes the address bar bottom sheet result into the quick setup state`() = runTest {
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.onAddressBarBottomSheetResult(OmnibarType.SINGLE_BOTTOM)

        assertEquals(OmnibarType.SINGLE_BOTTOM, quickSetupState(testee).addressBarPosition)
    }

    @Test
    fun `writes the search options bottom sheet result into the quick setup state`() = runTest {
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.onSearchOptionsBottomSheetResult(withAi = false)

        assertFalse(quickSetupState(testee).withAi)
    }

    @Test
    fun `mirrors the default browser toggle into the quick setup state and shows the system dialog`() = runTest {
        whenever(mockDefaultRoleBrowserDialog.createIntent(any())).thenReturn(Intent())
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.commands.test {
            testee.onContentInteraction(ContentInteraction.QuickSetupSetDefaultBrowser(checked = true))
            advanceUntilIdle()
            assertTrue(quickSetupState(testee).defaultBrowserChecked)
            assertTrue(awaitItem() is Command.ShowQuickSetupDefaultBrowserDialog)
        }
    }

    @Test
    fun `opens the system browser settings when no default browser dialog is available`() = runTest {
        whenever(mockDefaultRoleBrowserDialog.createIntent(any())).thenReturn(null)
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.commands.test {
            testee.onContentInteraction(ContentInteraction.QuickSetupSetDefaultBrowser(checked = true))
            advanceUntilIdle()
            assertEquals(Command.OpenDefaultBrowserSystemSettings, awaitItem())
        }
    }

    @Test
    fun `asks for the remove widget instructions when the widget toggle is turned off`() = runTest {
        // Seeded true so the mirror assertion below is meaningful: the state's own initial value is already
        // false, so turning the switch off would leave it unchanged whether or not the mirror ran.
        whenever(mockWidgetCapabilities.hasInstalledWidgets).thenReturn(true)
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()
        testee.onResume()
        advanceUntilIdle()

        testee.commands.test {
            testee.onContentInteraction(ContentInteraction.QuickSetupAddWidget(checked = false))
            advanceUntilIdle()
            assertFalse(quickSetupState(testee).widgetChecked)
            assertEquals(Command.ShowRemoveWidgetBottomSheet, awaitItem())
        }
    }

    @Test
    fun `resyncs the quick setup switches from the system on resume`() = runTest {
        whenever(mockDefaultBrowserDetector.isDefaultBrowser()).thenReturn(true)
        whenever(mockWidgetCapabilities.hasInstalledWidgets).thenReturn(true)
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.onResume()
        advanceUntilIdle()

        val state = quickSetupState(testee)
        assertTrue(state.defaultBrowserChecked)
        assertTrue(state.widgetChecked)
    }

    // Endpoint-only assertions can't tell a real correction from a no-op: the corrected value here equals the
    // pre-toggle value, so it would read the same whether or not the mirror ever ran. Collecting the flow pins
    // the actual sequence of writes instead — with the mirror removed, the flow after the toggle would never
    // emit at all, since a MutableStateFlow drops writes that don't change the value.
    @Test
    fun `corrects the default browser switch back to unset after the system dialog is declined`() = runTest {
        whenever(mockDefaultRoleBrowserDialog.createIntent(any())).thenReturn(Intent())
        whenever(mockDefaultBrowserDetector.isDefaultBrowser()).thenReturn(false)
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        quickSetupStateFlow(testee).test {
            assertFalse(awaitItem().defaultBrowserChecked)

            testee.onContentInteraction(ContentInteraction.QuickSetupSetDefaultBrowser(checked = true))
            advanceUntilIdle()
            assertTrue(awaitItem().defaultBrowserChecked)

            testee.onQuickSetupDefaultBrowserNotSet()
            testee.onResume()
            advanceUntilIdle()
            assertFalse(awaitItem().defaultBrowserChecked)
        }
    }

    // Unlike the sibling test above, no onResume() follows: ActivityResultRegistry dispatches the declined
    // result before onResume runs, so the switch must correct itself synchronously from the result alone.
    @Test
    fun `corrects the default browser switch back to unset as soon as the system dialog is declined`() = runTest {
        whenever(mockDefaultRoleBrowserDialog.createIntent(any())).thenReturn(Intent())
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        quickSetupStateFlow(testee).test {
            assertFalse(awaitItem().defaultBrowserChecked)

            testee.onContentInteraction(ContentInteraction.QuickSetupSetDefaultBrowser(checked = true))
            advanceUntilIdle()
            assertTrue(awaitItem().defaultBrowserChecked)

            testee.onQuickSetupDefaultBrowserNotSet()
            advanceUntilIdle()
            assertFalse(awaitItem().defaultBrowserChecked)
        }
    }

    @Test
    fun `restores the widget switch after the remove widget sheet is dismissed without removing it`() = runTest {
        whenever(mockWidgetCapabilities.hasInstalledWidgets).thenReturn(true)
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()
        testee.onResume()
        advanceUntilIdle()

        quickSetupStateFlow(testee).test {
            assertTrue(awaitItem().widgetChecked)

            testee.onContentInteraction(ContentInteraction.QuickSetupAddWidget(checked = false))
            advanceUntilIdle()
            assertFalse(awaitItem().widgetChecked)

            testee.syncQuickSetupSwitches()
            advanceUntilIdle()
            assertTrue(awaitItem().widgetChecked)
        }
    }

    @Test
    fun `does not treat the quick setup add-widget toggle as the standalone add-widget step`() = runTest {
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.onContentInteraction(ContentInteraction.QuickSetupAddWidget(checked = true))
        advanceUntilIdle()
        testee.onResume()
        advanceUntilIdle()

        assertEquals(emptyList<LinearOnboardingEvent>(), recordedEvents)
    }

    @Test
    fun `records the quick setup default browser result without advancing the plan or firing the shared pixel`() = runTest {
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.onQuickSetupDefaultBrowserSet()
        advanceUntilIdle()

        assertEquals(emptyList<LinearOnboardingEvent>(), recordedEvents)
        verifyNoInteractions(pixel)
    }

    @Test
    fun `records the quick setup default browser set result against the shared default browser state`() = runTest {
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.onQuickSetupDefaultBrowserSet()

        verify(mockDefaultRoleBrowserDialog).dialogShown()
        verify(mockAppInstallStore).defaultBrowser = true
    }

    @Test
    fun `sends the set default experiment metric when quick setup sets the default browser`() = runTest {
        val testee = startAt(quickSetupDialog)
        advanceUntilIdle()

        testee.onQuickSetupDefaultBrowserSet()
        advanceUntilIdle()

        verify(mockOnboardingExperimentMetrics).fireDefaultBrowserSetMetric()
    }

    @Test
    fun `offers a retry when the password import fails with a transient error`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()

        testee.commands.test {
            // The step launches the import as soon as it is presented.
            assertEquals(Command.LaunchPasswordImport, awaitItem())

            testee.onPasswordImportResult(ImportPasswordsResult.Error.Transient)
            advanceUntilIdle()
            expectNoEvents()
        }

        assertTrue(testee.viewState.value.showPasswordImportError)
        assertEquals(
            listOf(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.TRANSIENT_ERROR)),
            recordedEvents,
        )
    }

    @Test
    fun `keeps the transient import error flagged so a recreated view can restore the alert`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()
        testee.onPasswordImportResult(ImportPasswordsResult.Error.Transient)
        advanceUntilIdle()

        // The view collecting the state again is what a configuration change looks like to the view model.
        assertTrue(testee.viewState.value.showPasswordImportError)
    }

    @Test
    fun `clears the transient import error and asks for the import again on retry`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()
        testee.onPasswordImportResult(ImportPasswordsResult.Error.Transient)
        advanceUntilIdle()

        testee.onPasswordImportRetry()
        advanceUntilIdle()

        assertFalse(testee.viewState.value.showPasswordImportError)
        assertTrue(recordedEvents.contains(NewUserOnboardingEvent.PasswordImportErrorRetryRequested))
    }

    @Test
    fun `clears the transient import error and skips the import when the alert is dismissed with cancel`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()
        testee.onPasswordImportResult(ImportPasswordsResult.Error.Transient)
        advanceUntilIdle()

        testee.onPasswordImportErrorCancelled()
        advanceUntilIdle()

        assertFalse(testee.viewState.value.showPasswordImportError)
        assertTrue(recordedEvents.contains(NewUserOnboardingEvent.PasswordImportErrorCancelled))
    }

    @Test
    fun `clears the transient import error without moving the flow when the alert is cancelled`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()
        testee.onPasswordImportResult(ImportPasswordsResult.Error.Transient)
        advanceUntilIdle()
        val eventsBefore = recordedEvents.toList()

        testee.onPasswordImportErrorDismissed()
        advanceUntilIdle()

        assertFalse(testee.viewState.value.showPasswordImportError)
        assertEquals(eventsBefore, recordedEvents)
    }

    @Test
    fun `resolves a permanent password import error on the outcome card instead of offering a retry`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()

        testee.commands.test {
            assertEquals(Command.LaunchPasswordImport, awaitItem())

            testee.onPasswordImportResult(ImportPasswordsResult.Error.Permanent)
            advanceUntilIdle()
            expectNoEvents()
        }

        assertEquals(
            listOf(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.PERMANENT_ERROR)),
            recordedEvents,
        )
    }

    @Test
    fun `launches the password import when the import step is presented`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()

        testee.commands.test {
            assertEquals(Command.LaunchPasswordImport, awaitItem())
        }
    }

    @Test
    fun `finishes the import successfully when the import succeeds`() = runTest {
        givenImportStatus(ImportPasswordsStatus.Finished(imported = 3, skipped = 1))
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()

        testee.onPasswordImportResult(ImportPasswordsResult.Success)
        advanceUntilIdle()

        assertEquals(listOf(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS)), recordedEvents)
    }

    @Test
    fun `cancels the import when the user cancels it`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()

        testee.onPasswordImportResult(ImportPasswordsResult.UserCancelled)
        advanceUntilIdle()

        assertEquals(listOf(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.CANCELLED)), recordedEvents)
        assertFalse(testee.viewState.value.showPasswordImportError)
    }

    @Test
    fun `resolves the outcome card with the counts the import finished with`() = runTest {
        givenImportStatus(ImportPasswordsStatus.InProgress, ImportPasswordsStatus.Finished(imported = 3, skipped = 1))
        val testee = startAt(NewUserOnboardingActivityDialog.ImportComplete(PasswordImportResult.InProgress))
        advanceUntilIdle()
        testee.onPasswordImportResult(ImportPasswordsResult.Success)
        advanceUntilIdle()

        // What the engine reports once the outcome card is bound.
        bindContent(testee)
        advanceUntilIdle()

        assertEquals(
            ImportCompleteContentState.Finished(imported = 3, skipped = 1),
            importCompleteState(testee).value,
        )
        assertTrue(
            recordedEvents.contains(
                NewUserOnboardingEvent.PasswordImportParsed(PasswordImportResult.Terminal.Imported(imported = 3, skipped = 1)),
            ),
        )
    }

    @Test
    fun `shows the outcome card loading while passwords are saved, then resolves it with their counts`() = runTest {
        val status = MutableStateFlow<ImportPasswordsStatus>(ImportPasswordsStatus.InProgress)
        whenever(mockImportPasswords.importStatus()).thenReturn(status)
        val testee = startAt(NewUserOnboardingActivityDialog.ImportComplete(PasswordImportResult.InProgress))
        advanceUntilIdle()

        testee.onPasswordImportResult(ImportPasswordsResult.Success)
        runCurrent()
        bindContent(testee)
        runCurrent()

        assertEquals(listOf(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS)), recordedEvents)
        assertEquals(ImportCompleteContentState.Parsing, importCompleteState(testee).value)

        status.value = ImportPasswordsStatus.Finished(imported = 3, skipped = 1)
        runCurrent()

        assertEquals(ImportCompleteContentState.Finished(imported = 3, skipped = 1), importCompleteState(testee).value)
        assertEquals(
            listOf(
                NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS),
                NewUserOnboardingEvent.PasswordImportParsed(PasswordImportResult.Terminal.Imported(imported = 3, skipped = 1)),
            ),
            recordedEvents,
        )
    }

    @Test
    fun `fails the outcome card when saving ends without reporting the counts`() = runTest {
        givenImportStatus(ImportPasswordsStatus.InProgress)
        val testee = startAt(NewUserOnboardingActivityDialog.ImportComplete(PasswordImportResult.InProgress))
        advanceUntilIdle()

        testee.onPasswordImportResult(ImportPasswordsResult.Success)
        bindContent(testee)
        runCurrent()

        assertEquals(ImportCompleteContentState.Failed, importCompleteState(testee).value)
        assertEquals(
            listOf(
                NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS),
                NewUserOnboardingEvent.PasswordImportParsed(PasswordImportResult.Terminal.Failed),
            ),
            recordedEvents,
        )
    }

    @Test
    fun `fails the outcome card when no import finished in this view model`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportComplete(PasswordImportResult.InProgress))
        advanceUntilIdle()

        bindContent(testee)
        advanceUntilIdle()

        assertEquals(ImportCompleteContentState.Failed, importCompleteState(testee).value)
        assertTrue(recordedEvents.contains(NewUserOnboardingEvent.PasswordImportParsed(PasswordImportResult.Terminal.Failed)))
    }

    @Test
    fun `resolves an unavailable import like a permanent error`() = runTest {
        val testee = startAt(NewUserOnboardingActivityDialog.ImportPasswordsLaunch)
        advanceUntilIdle()

        testee.onPasswordImportResult(ImportPasswordsResult.Unavailable)
        advanceUntilIdle()

        assertEquals(
            listOf(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.PERMANENT_ERROR)),
            recordedEvents,
        )
    }

    @Test
    fun `when nothing is owed after process death then hands off to the browser`() = runTest {
        givenStage(AppStage.ESTABLISHED)
        val testee = createMigrationViewModel()

        testee.commands.test {
            advanceUntilIdle()
            assertEquals(Command.FinishToBrowser, awaitItem())
        }
        assertEquals(LinearOnboardingState.NotStarted, realOrchestrator.state.value)
        verify(mockNewUserPlanProvider, never()).buildRootPlan(any(), any())
    }

    @Test
    fun `when restored after process death with the migration flow pending then the migration plan renders`() = runTest {
        givenMigrationPending(AppStage.NEW)

        val testee = createMigrationViewModel()
        advanceUntilIdle()

        assertEquals(DeviceMigrationPlanProvider.MIGRATION_PLAN_ID, (realOrchestrator.state.value as LinearOnboardingState.Started).rootPlanId)
        assertEquals(Screen.Intro.Play(withDuckAi = false), testee.viewState.value.screen)
        verify(mockNewUserPlanProvider, never()).buildRootPlan(any(), any())
    }

    @Test
    fun `when an established user finishes the migration screens then hands off to the browser without onboarding`() = runTest {
        givenMigrationPending(AppStage.ESTABLISHED)
        val testee = createMigrationViewModel()
        advanceUntilIdle()

        testee.onIntroAnimationFinished()
        advanceUntilIdle()
        assertEquals(NewUserOnboardingStepIds.MIGRATION_DEFAULT_BROWSER, (testee.viewState.value.screen as Screen.Dialog).stepId)

        testee.onEvent(NewUserOnboardingEvent.MigrationDefaultBrowserSkipped)
        advanceUntilIdle()
        assertEquals(NewUserOnboardingStepIds.MIGRATION_ALL_SET, (testee.viewState.value.screen as Screen.Dialog).stepId)

        testee.commands.test {
            testee.onEvent(NewUserOnboardingEvent.ContinueClicked)
            advanceUntilIdle()
            assertEquals(Command.FinishToBrowser, awaitItem())
        }
        assertFalse(deviceMigration.pending)
        verify(mockNewUserPlanProvider, never()).buildRootPlan(any(), any())
        verify(mockUserStageStore, never()).stageCompleted(any())
        verify(mockUserStageStore, never()).moveToStage(any())
    }

    @Test
    fun `when the migration plan is skipped then hands off to the browser`() = runTest {
        givenMigrationPending(AppStage.ESTABLISHED)
        val testee = createMigrationViewModel()
        advanceUntilIdle()

        testee.commands.test {
            testee.onEvent(NewUserOnboardingEvent.SkipNewUserOnboardingDevOptionClicked)
            advanceUntilIdle()
            assertEquals(Command.FinishToBrowser, awaitItem())
        }
    }

    @Test
    fun `when a new user finishes the migration screens then the new user plan renders next`() = runTest {
        givenMigrationPending(AppStage.NEW)
        givenNewUserPlanStartsAt(NewUserOnboardingActivityDialog.Initial)
        val testee = createMigrationViewModel()
        advanceUntilIdle()
        walkToAllSet(testee)

        testee.commands.test {
            testee.onEvent(NewUserOnboardingEvent.ContinueClicked)
            advanceUntilIdle()
            expectNoEvents()
        }

        assertEquals(NewUserOnboardingPlanProvider.ROOT_PLAN_ID, (realOrchestrator.state.value as LinearOnboardingState.Started).rootPlanId)
        assertEquals("new_user_first", (testee.viewState.value.screen as Screen.Dialog).stepId)
    }

    @Test
    fun `when a new user's plan continues in the browser after the migration screens then hands off to it`() = runTest {
        givenMigrationPending(AppStage.NEW)
        givenNewUserPlanStartsInTheBrowser()
        val testee = createMigrationViewModel()
        advanceUntilIdle()
        walkToAllSet(testee)

        testee.commands.test {
            testee.onEvent(NewUserOnboardingEvent.ContinueClicked)
            advanceUntilIdle()
            assertEquals(Command.HandOffToBrowserActivity, awaitItem())
        }
    }

    @Test
    fun `renders the migration default browser and all set screens as cards`() = runTest {
        givenMigrationPending(AppStage.ESTABLISHED)
        val testee = createMigrationViewModel()
        advanceUntilIdle()

        testee.onIntroAnimationFinished()
        advanceUntilIdle()
        val defaultBrowser = testee.viewState.value.screen as Screen.Dialog
        assertEquals(TextConfig.Resource(R.string.deviceMigrationDefaultBrowserTitle), defaultBrowser.config.content.title)

        testee.onEvent(NewUserOnboardingEvent.MigrationDefaultBrowserSkipped)
        advanceUntilIdle()
        val allSet = testee.viewState.value.screen as Screen.Dialog
        assertEquals(TextConfig.Resource(R.string.deviceMigrationAllSetTitle), allSet.config.content.title)
    }

    @Test
    fun `set default browser opens the role dialog and moves on once it closes`() = runTest {
        whenever(mockDefaultRoleBrowserDialog.createIntent(any())).thenReturn(Intent())
        val testee = startMigrationAtDefaultBrowser()

        testee.commands.test {
            testee.onEvent(NewUserOnboardingEvent.MigrationSetDefaultBrowserRequested)
            advanceUntilIdle()
            assertTrue(awaitItem() is Command.ShowMigrationDefaultBrowserDialog)
        }
        assertEquals(NewUserOnboardingStepIds.MIGRATION_DEFAULT_BROWSER, currentStepId())

        testee.onMigrationDefaultBrowserPromptFinished()
        advanceUntilIdle()

        assertEquals(NewUserOnboardingStepIds.MIGRATION_ALL_SET, currentStepId())
    }

    @Test
    fun `set default browser opens the system default apps settings when there is no role dialog and moves on after`() = runTest {
        whenever(mockDefaultRoleBrowserDialog.createIntent(any())).thenReturn(null)
        val testee = startMigrationAtDefaultBrowser()

        testee.commands.test {
            testee.onEvent(NewUserOnboardingEvent.MigrationSetDefaultBrowserRequested)
            advanceUntilIdle()
            assertEquals(Command.OpenMigrationDefaultBrowserSettings, awaitItem())
        }
        assertEquals(NewUserOnboardingStepIds.MIGRATION_DEFAULT_BROWSER, currentStepId())

        testee.onMigrationDefaultBrowserPromptFinished()
        advanceUntilIdle()

        assertEquals(NewUserOnboardingStepIds.MIGRATION_ALL_SET, currentStepId())
    }

    @Test
    fun `asks for the default browser prompt only once while it is open`() = runTest {
        whenever(mockDefaultRoleBrowserDialog.createIntent(any())).thenReturn(Intent())
        val testee = startMigrationAtDefaultBrowser()

        testee.commands.test {
            testee.onEvent(NewUserOnboardingEvent.MigrationSetDefaultBrowserRequested)
            advanceUntilIdle()
            assertTrue(awaitItem() is Command.ShowMigrationDefaultBrowserDialog)

            testee.onEvent(NewUserOnboardingEvent.MigrationSetDefaultBrowserRequested)
            advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun `fires only the device migration pixels and records no default browser dialog on the migration screens`() = runTest {
        whenever(mockDefaultRoleBrowserDialog.createIntent(any())).thenReturn(Intent())
        givenMigrationPending(AppStage.ESTABLISHED, notificationsEnabled = false)
        val testee = createMigrationViewModel()
        advanceUntilIdle()

        testee.onIntroAnimationFinished()
        advanceUntilIdle()
        assertEquals(NewUserOnboardingStepIds.MIGRATION_NOTIFICATION_PERMISSION, currentStepId())
        testee.notificationRuntimePermissionRequested()
        testee.notificationPermissionFlowFinished(granted = true)
        advanceUntilIdle()
        testee.onEvent(NewUserOnboardingEvent.MigrationSetDefaultBrowserRequested)
        advanceUntilIdle()
        testee.onMigrationDefaultBrowserPromptFinished()
        advanceUntilIdle()
        testee.onEvent(NewUserOnboardingEvent.ContinueClicked)
        advanceUntilIdle()

        verify(pixel).enqueueFire(AppPixelName.DEVICE_MIGRATION_ALL_SET_PROMPT_SHOWN, type = Unique())
        verify(pixel).enqueueFire(AppPixelName.DEVICE_MIGRATION_ALL_SET_PROMPT_BUTTON_CLICKED, type = Unique())
        verifyNoMoreInteractions(pixel)
        verifyNoInteractions(mockShownPixels)
        verifyNoInteractions(mockAppInstallStore)
        verify(mockDefaultRoleBrowserDialog, never()).dialogShown()
    }

    private suspend fun startMigrationAtDefaultBrowser(): WelcomePageViewModel {
        givenMigrationPending(AppStage.ESTABLISHED)
        val testee = createMigrationViewModel()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        testee.onIntroAnimationFinished()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(NewUserOnboardingStepIds.MIGRATION_DEFAULT_BROWSER, currentStepId())
        return testee
    }

    private fun currentStepId(): String? = (realOrchestrator.state.value as? LinearOnboardingState.InProgress)?.currentStep?.id

    private fun walkToAllSet(testee: WelcomePageViewModel) {
        testee.onIntroAnimationFinished()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        testee.onEvent(NewUserOnboardingEvent.MigrationDefaultBrowserSkipped)
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(NewUserOnboardingStepIds.MIGRATION_ALL_SET, currentStepId())
    }

    private fun createMigrationViewModel(): WelcomePageViewModel = createViewModel(
        orchestrator = realOrchestrator,
        pendingOnboardingStarter = PendingOnboardingStarter(
            orchestrator = realOrchestrator,
            deviceMigration = deviceMigration,
            deviceMigrationPlanProvider = DeviceMigrationPlanProvider(
                deviceMigration = deviceMigration,
                defaultBrowserDetector = mockDefaultBrowserDetector,
                appBuildConfig = mockAppBuildConfig,
                notificationManager = mockNotificationManager,
                pixel = pixel,
                dispatchers = coroutineRule.testDispatcherProvider,
            ),
            userStageStore = mockUserStageStore,
            newUserOnboardingPlanBootstrapper = NewUserOnboardingPlanBootstrapper(
                orchestrator = realOrchestrator,
                planProvider = mockNewUserPlanProvider,
                userStageStore = mockUserStageStore,
                onboardingSkipper = mock<OnboardingSkipper>(),
            ),
            dispatchers = coroutineRule.testDispatcherProvider,
        ),
    )

    private fun givenStage(stage: AppStage) {
        runBlocking { whenever(mockUserStageStore.getUserAppStage()).thenReturn(stage) }
    }

    private fun givenMigrationPending(
        stage: AppStage,
        notificationsEnabled: Boolean = true,
    ) {
        givenStage(stage)
        deviceMigration.pending = true
        whenever(mockAppBuildConfig.sdkInt).thenReturn(33)
        whenever(mockNotificationManager.areNotificationsEnabled()).thenReturn(notificationsEnabled)
        whenever(mockDefaultBrowserDetector.isDefaultBrowser()).thenReturn(false)
    }

    private fun givenNewUserPlanStartsAt(dialog: NewUserOnboardingActivityDialog) {
        val plan = LinearOnboardingPlan(
            id = NewUserOnboardingPlanProvider.ROOT_PLAN_ID,
            steps = listOf(
                NewUserOnboardingActivityStep(
                    id = "new_user_first",
                    pixelName = null,
                    transition = { LinearOnboardingTransition.Stay },
                    resolveDialog = { dialog },
                ),
            ),
        )
        runBlocking { whenever(mockNewUserPlanProvider.buildRootPlan(any(), any())).thenReturn(plan) }
    }

    private fun givenNewUserPlanStartsInTheBrowser() {
        val plan = LinearOnboardingPlan(
            id = NewUserOnboardingPlanProvider.ROOT_PLAN_ID,
            steps = listOf(
                NewUserBrowserActivityStep(
                    id = "duck_ai_demo",
                    pixelName = null,
                    transition = { LinearOnboardingTransition.Stay },
                    resolveAction = { NewUserBrowserActivityAction.RunDuckAiOnboardingDemo("x") },
                ),
            ),
        )
        runBlocking { whenever(mockNewUserPlanProvider.buildRootPlan(any(), any())).thenReturn(plan) }
    }

    private class FakeDeviceMigration : DeviceMigration {
        var pending = false
        var sourceDefaultBrowser: Boolean? = true

        override suspend fun isMigratedInstall(): Boolean = true
        override suspend fun isMigrationFlowPending(): Boolean = pending
        override fun sourceDeviceIsNewInstall(): Boolean? = null
        override suspend fun markMigrationFlowCompleted() {
            pending = false
        }
        override suspend fun sourceDeviceWasDefaultBrowser(): Boolean? = sourceDefaultBrowser
        override suspend fun previousDeviceHadSync(): Boolean = false
        override suspend fun isMigrationExperienceEnabled(): Boolean = true
        private val done = mutableSetOf<String>()
        override fun isDoneOnThisInstall(key: String): Boolean = key in done
        override fun markDoneOnThisInstall(key: String) {
            done += key
        }
    }
}
