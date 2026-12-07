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

package com.duckduckgo.app.onboarding.orchestrator

import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.defaultbrowsing.DefaultBrowserDetector
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.cta.db.DismissedCtaDao
import com.duckduckgo.app.global.DefaultRoleBrowserDialog
import com.duckduckgo.app.onboarding.CustomAiOnboardingPixelName
import com.duckduckgo.app.onboarding.CustomAiOnboardingResolver
import com.duckduckgo.app.onboarding.DuckAiOnboardingAvailability
import com.duckduckgo.app.onboarding.DuckAiOnboardingDemo
import com.duckduckgo.app.onboarding.FakeOnboardingDuckAiModelChoice
import com.duckduckgo.app.onboarding.FakeOnboardingSingleChoiceDataPlugin
import com.duckduckgo.app.onboarding.OnboardingExperimentMetrics
import com.duckduckgo.app.onboarding.OnboardingInputScreenLaunchTarget
import com.duckduckgo.app.onboarding.OnboardingPasswordImportExperimentManager
import com.duckduckgo.app.onboarding.OnboardingPasswordImportExperimentManager.OnboardingPasswordImportVariant
import com.duckduckgo.app.onboarding.OnboardingPreference
import com.duckduckgo.app.onboarding.OnboardingPreferenceCatalog
import com.duckduckgo.app.onboarding.OnboardingPrivacyConfigPersistedGate
import com.duckduckgo.app.onboarding.SegmentedOnboardingExperimentManager
import com.duckduckgo.app.onboarding.TestOption
import com.duckduckgo.app.onboarding.store.OnboardingStore
import com.duckduckgo.app.onboarding.ui.page.ComparisonChartConfig
import com.duckduckgo.app.onboarding.ui.page.OnboardingPixelAction
import com.duckduckgo.app.onboarding.ui.page.OnboardingPixelSender
import com.duckduckgo.app.onboarding.ui.page.PasswordImportErrorAction
import com.duckduckgo.app.onboarding.ui.page.extendedonboarding.ExtendedOnboardingFeatureToggles
import com.duckduckgo.app.onboarding.ui.page.welcome.ContentConfig
import com.duckduckgo.app.onboarding.ui.page.welcome.DownloadReasonSelection
import com.duckduckgo.app.onboarding.ui.page.welcome.TextConfig
import com.duckduckgo.app.pixels.AppPixelName.PREONBOARDING_AICHAT_SELECTED
import com.duckduckgo.app.pixels.AppPixelName.PREONBOARDING_BOTTOM_ADDRESS_BAR_SELECTED_UNIQUE
import com.duckduckgo.app.pixels.AppPixelName.PREONBOARDING_CHOOSE_BROWSER_PRESSED
import com.duckduckgo.app.pixels.AppPixelName.PREONBOARDING_SKIP_ONBOARDING_PRESSED
import com.duckduckgo.app.pixels.AppPixelName.PREONBOARDING_SYNC_RESTORE_TAPPED_UNIQUE
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_ADDRESS_BAR_POSITION
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_AI_INTRO
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_DOWNLOAD_CHOICE
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_FIRE_BUTTON
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_NOTIFICATIONS
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_PASSWORD_IMPORT
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_PASSWORD_IMPORT_COMPLETE
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_PASSWORD_IMPORT_ERROR
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_PREFERENCES_AD_BLOCKING
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_PREFERENCES_AI_MODEL
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_PREFERENCES_AI_SEARCH
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_PREFERENCES_AI_TOGGLE_MODE
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_PREFERENCES_DUCK_AI
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_QUICK_SETUP
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_SEARCH_CHAT_TOGGLE
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_SEARCH_EXPERIENCE
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_SET_DEFAULT
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_WELCOME
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.app.widget.ui.WidgetCapabilities
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutExperimentManager
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.plugins.ActivePluginPoint
import com.duckduckgo.devicemigration.api.DeviceMigration
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.impl.wideevents.InputScreenOnboardingWideEvent
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.nextsteps.api.NextSteps
import com.duckduckgo.onboarding.api.LinearOnboardingState
import com.duckduckgo.onboarding.api.LinearOnboardingState.Completed
import com.duckduckgo.onboarding.api.LinearOnboardingState.InProgress
import com.duckduckgo.onboarding.api.LinearOnboardingState.Skipped
import com.duckduckgo.onboarding.api.OnboardingSingleChoiceDataPlugin
import com.duckduckgo.onboarding.impl.LinearOnboardingOrchestratorImpl
import com.duckduckgo.sync.api.SyncAutoRestore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class NewUserOnboardingPlanProviderTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val syncAutoRestore: SyncAutoRestore = mock()
    private val appBuildConfig: AppBuildConfig = mock()
    private val defaultRoleBrowserDialog: DefaultRoleBrowserDialog = mock()
    private val settingsDataStore: SettingsDataStore = mock()
    private val onboardingStore: OnboardingStore = mock()
    private val duckChat: DuckChat = mock()
    private val androidBrowserConfigFeature: AndroidBrowserConfigFeature = mock()
    private val duckAiAvailability: DuckAiOnboardingAvailability = mock()
    private val onboardingPixelSender: OnboardingPixelSender = mock()
    private val inputScreenOnboardingWideEvent: InputScreenOnboardingWideEvent = mock()
    private val defaultBrowserDetector: DefaultBrowserDetector = mock()
    private val widgetCapabilities: WidgetCapabilities = mock()
    private val pixel: Pixel = mock()
    private val splitOmnibarToggle: Toggle = mock()
    private val splitOmnibarWelcomeToggle: Toggle = mock()
    private val dismissedCtaDao: DismissedCtaDao = mock()
    private val onboardingInputScreenLaunchTarget: OnboardingInputScreenLaunchTarget = mock()
    private val customAiOnboardingResolver: CustomAiOnboardingResolver = mock()
    private val duckAiOnboardingDemo: DuckAiOnboardingDemo = mock()
    private val segmentedOnboardingExperiment: SegmentedOnboardingExperimentManager = mock()
    private val onboardingExperimentMetrics: OnboardingExperimentMetrics = mock()
    private val nextSteps: NextSteps = mock()
    private val youTubeShortcutExperimentManager: YouTubeShortcutExperimentManager = mock()
    private val privacyConfigPersistedGate: OnboardingPrivacyConfigPersistedGate = mock()
    private val onboardingPreferenceCatalog: OnboardingPreferenceCatalog = mock {
        onBlocking { offer(any()) } doReturn emptyList()
    }
    private val providerOptions = listOf(TestOption("openai"), TestOption("anthropic"), TestOption("gemma"))
    private val duckAiModelChoice = FakeOnboardingDuckAiModelChoice(options = providerOptions)
    private val extendedOnboardingFeatureToggles = FakeFeatureToggleFactory.create(ExtendedOnboardingFeatureToggles::class.java)
    private val togglePositionOptions = listOf(TestOption("duckAI"), TestOption("lastUsed"))
    private val togglePositionPlugin = FakeOnboardingSingleChoiceDataPlugin(
        id = OnboardingSingleChoiceDataPlugin.Id.DuckAiNewTabTogglePosition,
        options = togglePositionOptions,
    )
    private val duckAiStateOptions = listOf(TestOption("on"), TestOption("off"))
    private val duckAiStatePlugin = FakeOnboardingSingleChoiceDataPlugin(
        id = OnboardingSingleChoiceDataPlugin.Id.DuckAiState,
        options = duckAiStateOptions,
    )
    private var singleChoicePlugins: List<OnboardingSingleChoiceDataPlugin> =
        listOf(togglePositionPlugin, duckAiStatePlugin)
    private val singleChoiceDataPlugins = object : ActivePluginPoint<OnboardingSingleChoiceDataPlugin> {
        override suspend fun getPlugins(): Collection<OnboardingSingleChoiceDataPlugin> = singleChoicePlugins
    }

    private val passwordImportExperiment: OnboardingPasswordImportExperimentManager = mock()
    private val deviceMigration: DeviceMigration = mock()

    private lateinit var provider: NewUserOnboardingPlanProvider
    private val orchestrator = LinearOnboardingOrchestratorImpl()

    @Before
    fun setup() {
        whenever(androidBrowserConfigFeature.splitOmnibar()).thenReturn(splitOmnibarToggle)
        whenever(androidBrowserConfigFeature.splitOmnibarWelcomePage()).thenReturn(splitOmnibarWelcomeToggle)
        whenever(splitOmnibarToggle.isEnabled()).thenReturn(false)
        whenever(splitOmnibarWelcomeToggle.isEnabled()).thenReturn(false)
        whenever(defaultRoleBrowserDialog.shouldShowDialog()).thenReturn(true)
        whenever(defaultBrowserDetector.isDefaultBrowser()).thenReturn(false)
        // Most flows are exercised without the widget prompt; widget tests opt in by clearing this.
        whenever(widgetCapabilities.hasInstalledWidgets).thenReturn(true)
        whenever(appBuildConfig.sdkInt).thenReturn(33)
        runBlocking {
            whenever(deviceMigration.isMigratedInstall()).thenReturn(false)
            whenever(syncAutoRestore.canRestore()).thenReturn(false)
            whenever(appBuildConfig.isAppReinstall()).thenReturn(false)
            whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(false)
            whenever(customAiOnboardingResolver.resolve()).thenReturn(false)
            whenever(segmentedOnboardingExperiment.isEnabled()).thenReturn(false)
            whenever(passwordImportExperiment.enroll()).thenReturn(null)
            whenever(privacyConfigPersistedGate.awaitPersisted()).thenReturn(true)
        }
        provider = NewUserOnboardingPlanProvider(
            syncAutoRestore = syncAutoRestore,
            appBuildConfig = appBuildConfig,
            defaultRoleBrowserDialog = defaultRoleBrowserDialog,
            settingsDataStore = settingsDataStore,
            onboardingStore = onboardingStore,
            duckChat = duckChat,
            androidBrowserConfigFeature = androidBrowserConfigFeature,
            duckAiOnboardingAvailability = duckAiAvailability,
            onboardingPixelSender = onboardingPixelSender,
            inputScreenOnboardingWideEvent = inputScreenOnboardingWideEvent,
            defaultBrowserDetector = defaultBrowserDetector,
            widgetCapabilities = widgetCapabilities,
            pixel = pixel,
            dispatchers = coroutineRule.testDispatcherProvider,
            dismissedCtaDao = dismissedCtaDao,
            onboardingInputScreenLaunchTarget = onboardingInputScreenLaunchTarget,
            customAiOnboardingResolver = customAiOnboardingResolver,
            duckAiOnboardingDemo = duckAiOnboardingDemo,
            segmentedOnboardingExperimentManager = segmentedOnboardingExperiment,
            onboardingExperimentMetrics = onboardingExperimentMetrics,
            nextSteps = nextSteps,
            youTubeShortcutExperimentManager = youTubeShortcutExperimentManager,
            onboardingPrivacyConfigPersistedGate = privacyConfigPersistedGate,
            onboardingPasswordImportExperimentManager = passwordImportExperiment,
            onboardingPreferenceCatalog = onboardingPreferenceCatalog,
            singleChoiceDataPlugins = singleChoiceDataPlugins,
            duckAiModelChoice = duckAiModelChoice,
            extendedOnboardingFeatureToggles = extendedOnboardingFeatureToggles,
            deviceMigration = deviceMigration,
            appCoroutineScope = coroutineRule.testScope,
        )
    }

    @Test
    fun `when the migration flow ran then the intro and notification steps are not shown again`() = runTest {
        migrationFlowRan()

        start()

        assertStep(NewUserOnboardingStepIds.INITIAL)
    }

    @Test
    fun `when the install was migrated but the migration flow has not run then the intro step is shown`() = runTest {
        whenever(deviceMigration.isMigratedInstall()).thenReturn(true)

        start()
        assertStep(NewUserOnboardingStepIds.INTRO_ANIMATION)

        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        assertStep(NewUserOnboardingStepIds.NOTIFICATION_PERMISSION)
    }

    @Test
    fun `when the migration flow asked for the default browser then the default browser step is not shown again`() = runTest {
        migrationFlowRan()
        whenever(deviceMigration.sourceDeviceWasDefaultBrowser()).thenReturn(true)
        start()

        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)

        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
    }

    @Test
    fun `when the migration flow ran without asking for the default browser then the default browser step is shown`() = runTest {
        migrationFlowRan()
        whenever(deviceMigration.sourceDeviceWasDefaultBrowser()).thenReturn(false)
        start()

        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)

        assertStep(NewUserOnboardingStepIds.DEFAULT_BROWSER_PROMPT)
    }

    private suspend fun migrationFlowRan() {
        whenever(deviceMigration.isMigratedInstall()).thenReturn(true)
        whenever(deviceMigration.isDoneOnThisInstall(DeviceMigrationPlanProvider.MIGRATION_FLOW_ENDED_KEY)).thenReturn(true)
    }

    @Test
    fun `when notifications are already granted then the notification step still shows to a new user`() = runTest {
        start()

        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)

        assertStep(NewUserOnboardingStepIds.NOTIFICATION_PERMISSION)
    }

    @Test
    fun `when below Android 13 then the notification step still shows to a new user`() = runTest {
        whenever(appBuildConfig.sdkInt).thenReturn(32)
        start()

        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)

        assertStep(NewUserOnboardingStepIds.NOTIFICATION_PERMISSION)
    }

    private suspend fun start(
        onCompleted: suspend () -> Unit = {},
        onSkipped: suspend () -> Unit = {},
    ) {
        orchestrator.startPlan(provider.buildRootPlan(onCompleted = onCompleted, onSkipped = onSkipped))
    }

    private fun assertStep(id: String) {
        val state = orchestrator.state.value
        assertTrue("expected InProgress on '$id' but was $state", state is InProgress)
        assertEquals(id, (state as InProgress).currentStep.id)
    }

    private suspend fun currentDialog(): NewUserOnboardingActivityDialog =
        ((orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep).resolveDialog()

    private fun assertStepProgress(current: Int, total: Int) {
        assertEquals(StepProgress(current = current, total = total), (orchestrator.state.value as InProgress).stepIndicatorProgress())
    }

    @Test
    fun `when initial user then walks full happy path to completed`() = runTest {
        var callbackState: LinearOnboardingState? = null
        start(onCompleted = { callbackState = orchestrator.state.value })
        assertStep(NewUserOnboardingStepIds.INTRO_ANIMATION)
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        assertStep(NewUserOnboardingStepIds.NOTIFICATION_PERMISSION)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        verify(pixel).fire(PREONBOARDING_CHOOSE_BROWSER_PRESSED, mapOf(PixelParameter.DEFAULT_BROWSER to "false"))
        assertStep(NewUserOnboardingStepIds.DEFAULT_BROWSER_PROMPT)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        verify(onboardingExperimentMetrics, never()).fireDefaultBrowserSetMetric()
        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_BOTTOM))
        verify(settingsDataStore).omnibarType = OmnibarType.SINGLE_BOTTOM
        verify(pixel).fire(PREONBOARDING_BOTTOM_ADDRESS_BAR_SELECTED_UNIQUE)
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN)
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = false))
        // input_screen_preview precondition is false (not AI) -> plan exhausts.
        assertTrue(callbackState is InProgress)
        assertEquals(Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when dev skip aborts real root plan then supplied callback runs while orchestrator is in progress`() = runTest {
        var callbackState: LinearOnboardingState? = null
        start(onSkipped = { callbackState = orchestrator.state.value })

        orchestrator.onEvent(NewUserOnboardingEvent.SkipNewUserOnboardingDevOptionClicked)

        assertTrue(callbackState is InProgress)
        assertEquals(Skipped(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when enrolled in the segmented treatment then reaches the download reason step`() = runTest {
        whenever(segmentedOnboardingExperiment.isEnabled()).thenReturn(true)
        start()
        assertStep(NewUserOnboardingStepIds.INTRO_ANIMATION)
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        assertStep(NewUserOnboardingStepIds.NOTIFICATION_PERMISSION)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.DOWNLOAD_REASON)
    }

    @Test
    fun `when the ai download reason is picked then the ai path is persisted`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.AI_CHAT))

        verify(onboardingStore).setDownloadReason(DownloadReasonSelection.AI_CHAT)
    }

    @Test
    fun `when a run starts then a download reason left by an abandoned run is cleared`() = runTest {
        startSegmentedAtDownloadReason()

        verify(onboardingStore).setDownloadReason(null)
    }

    @Test
    fun `when a download reason is picked then the selection metric is fired for it`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.AI_CHAT))

        verify(onboardingExperimentMetrics).fireDownloadReasonSelectedMetric(DownloadReasonSelection.AI_CHAT)
    }

    @Test
    fun `when the download reason is missing then the fallback selection metric is fired`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(selection = null))

        verify(onboardingExperimentMetrics).fireDownloadReasonSelectedMetric(DownloadReasonSelection.SEARCH)
    }

    private suspend fun startSegmentedAtAiProviderChoice() {
        startSegmentedAtDownloadReason()
        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.AI_CHAT))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
    }

    private suspend fun startSegmentedAtTogglePosition() {
        startSegmentedAtAiProviderChoice()
        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(providerOptions.first()))
        assertStep(NewUserOnboardingStepIds.TOGGLE_POSITION)
    }

    private suspend fun startSegmentedAtDownloadReason() {
        whenever(segmentedOnboardingExperiment.isEnabled()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.DOWNLOAD_REASON)
    }

    @Test
    fun `when the search download reason is confirmed then switches to the segmented search plan`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.SEARCH))

        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        val step = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.SegmentedComparisonChart(ComparisonChartConfig.SegmentedSearchPath),
            step.resolveDialog(),
        )
    }

    @Test
    fun `when the ai download reason is confirmed then switches to the segmented ai plan`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.AI_CHAT))

        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
    }

    @Test
    fun `when the ai download reason is confirmed then selects the input screen with ai`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.AI_CHAT))

        verify(duckChat).setCosmeticInputScreenUserSetting(true)
        verify(onboardingStore).storeInputScreenSelection(true)
    }

    @Test
    fun `when the ai download reason is confirmed then defers arming open input on duck ai tab`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.AI_CHAT))

        // Registered as a finalizer when the plan is built, so it only lands once the run ends.
        verify(onboardingInputScreenLaunchTarget, never()).setOpenOnDuckAi()
    }

    @Test
    fun `when the segmented ai path is aborted then the deferred arming still runs`() = runTest {
        startSegmentedAtAiProviderChoice()

        orchestrator.onEvent(NewUserOnboardingEvent.SkipNewUserOnboardingDevOptionClicked)

        assertEquals(Skipped(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
        verify(onboardingInputScreenLaunchTarget).setOpenOnDuckAi()
    }

    @Test
    fun `when on the segmented download reason step then does not arm open input on duck ai tab yet`() = runTest {
        startSegmentedAtDownloadReason()

        verify(onboardingInputScreenLaunchTarget, never()).setOpenOnDuckAi()
    }

    @Test
    fun `when the search download reason is confirmed then does not arm open input on duck ai tab`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.SEARCH))

        verify(onboardingInputScreenLaunchTarget, never()).setOpenOnDuckAi()
    }

    @Test
    fun `when the segmented ai path is walked to completion then arms open input on duck ai tab once`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.AI_CHAT))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(providerOptions.first()))
        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(togglePositionOptions.first()))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "why is privacy hard", isChat = true, fromSuggestion = false))

        assertEquals(
            Completed(
                rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID,
                result = NewUserOnboardingResult.LaunchChat(prompt = "why is privacy hard", model = providerOptions.first()),
            ),
            orchestrator.state.value,
        )
        verify(onboardingInputScreenLaunchTarget, times(1)).setOpenOnDuckAi()
    }

    @Test
    fun `when the segmented plan is built then the single choice options are prefetched`() = runTest {
        whenever(segmentedOnboardingExperiment.isEnabled()).thenReturn(true)

        start()

        assertEquals(1, duckAiModelChoice.prefetchCount)
        assertEquals(1, togglePositionPlugin.prefetchCount)
    }

    @Test
    fun `when the provider step is reached then it offers the model choice options`() = runTest {
        startSegmentedAtAiProviderChoice()

        val step = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.SingleChoice(
                title = R.string.aiPathModelChoiceTitle,
                body = R.string.aiPathModelChoiceBody,
                options = providerOptions,
            ),
            step.resolveDialog(),
        )
    }

    @Test
    fun `when a model is confirmed then the chat the run finishes on carries it`() = runTest {
        startSegmentedAtAiProviderChoice()

        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(providerOptions[2]))
        assertStep(NewUserOnboardingStepIds.TOGGLE_POSITION)
        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(togglePositionOptions.first()))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "hi", isChat = true, fromSuggestion = false))

        assertEquals(
            Completed(
                rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID,
                result = NewUserOnboardingResult.LaunchChat(prompt = "hi", model = providerOptions[2]),
            ),
            orchestrator.state.value,
        )
    }

    @Test
    fun `when the model choice is turned off remotely then the step is skipped`() = runTest {
        extendedOnboardingFeatureToggles.duckAiModelChoice().setRawStoredState(State(enable = false))

        startSegmentedAtAiProviderChoice()

        assertStep(NewUserOnboardingStepIds.TOGGLE_POSITION)
    }

    @Test
    fun `when the model choice is turned off remotely then its options are not prefetched`() = runTest {
        extendedOnboardingFeatureToggles.duckAiModelChoice().setRawStoredState(State(enable = false))
        whenever(segmentedOnboardingExperiment.isEnabled()).thenReturn(true)

        start()

        assertEquals(0, duckAiModelChoice.prefetchCount)
    }

    @Test
    fun `when no model choice is offered then the step is skipped`() = runTest {
        duckAiModelChoice.options = emptyList()

        startSegmentedAtAiProviderChoice()

        assertStep(NewUserOnboardingStepIds.TOGGLE_POSITION)
    }

    @Test
    fun `when only one model is offered then the step is skipped`() = runTest {
        duckAiModelChoice.options = listOf(TestOption("openai"))

        startSegmentedAtAiProviderChoice()

        assertStep(NewUserOnboardingStepIds.TOGGLE_POSITION)
    }

    @Test
    fun `when the toggle position step is reached then it offers the plugin options`() = runTest {
        startSegmentedAtTogglePosition()

        val step = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.TogglePosition(options = togglePositionOptions),
            step.resolveDialog(),
        )
    }

    @Test
    fun `when a toggle position is confirmed then it is applied to the plugin that offered it`() = runTest {
        startSegmentedAtTogglePosition()

        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(togglePositionOptions[1]))

        assertEquals(listOf(togglePositionOptions[1]), togglePositionPlugin.applied)
        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
    }

    @Test
    fun `when no plugin offers the toggle position choice then the step is skipped`() = runTest {
        singleChoicePlugins = emptyList()

        startSegmentedAtAiProviderChoice()
        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(providerOptions.first()))

        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
    }

    private suspend fun startSegmentedAtDuckAiState() {
        startSegmentedAtDownloadReason()
        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.NO_AI))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
    }

    @Test
    fun `when the no ai path offers preferences then the selector carries the no ai title`() = runTest {
        val offeredRows = listOf(
            preferenceRow(OnboardingPreference.SEARCH_ASSIST, initiallyEnabled = true),
            preferenceRow(OnboardingPreference.HIDE_AI_GENERATED_IMAGES, initiallyEnabled = false),
        )
        whenever(onboardingPreferenceCatalog.offer(any())).thenReturn(offeredRows)
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.NO_AI))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))

        assertStep(NewUserOnboardingStepIds.PREFERENCE_SELECTOR)
        val selectorStep = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.PreferenceSelector(
                titleRes = R.string.noAiPathPreferenceSelectorTitle,
                rows = offeredRows,
            ),
            selectorStep.resolveDialog(),
        )
    }

    @Test
    fun `when the no ai download reason is confirmed then it is persisted and clears an input screen selection left by an abandoned run`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.NO_AI))

        verify(onboardingStore).setDownloadReason(DownloadReasonSelection.NO_AI)
        verify(duckChat).setCosmeticInputScreenUserSetting(false)
        verify(onboardingStore).storeInputScreenSelection(false)
    }

    @Test
    fun `when the block ads download reason is confirmed then it is persisted`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.BLOCK_ADS))

        verify(onboardingStore).setDownloadReason(DownloadReasonSelection.BLOCK_ADS)
    }

    @Test
    fun `when on the segmented block ads path then walks the full plan to completed`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(true)
        val offeredRows = listOf(
            preferenceRow(OnboardingPreference.BLOCK_ADS, initiallyEnabled = true),
            preferenceRow(OnboardingPreference.REJECT_OPTIONAL_COOKIES, initiallyEnabled = true),
            preferenceRow(OnboardingPreference.ACCEPT_NON_OPT_OUT_COOKIES, initiallyEnabled = false),
        )
        whenever(onboardingPreferenceCatalog.offer(any())).thenReturn(offeredRows)
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.BLOCK_ADS))
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        val chartStep = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.SegmentedComparisonChart(ComparisonChartConfig.SegmentedBlockAdsPath),
            chartStep.resolveDialog(),
        )
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.DEFAULT_BROWSER_PROMPT)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        assertStep(NewUserOnboardingStepIds.PREFERENCE_SELECTOR)
        verify(onboardingPreferenceCatalog).offer(
            listOf(
                OnboardingPreference.BLOCK_ADS,
                OnboardingPreference.REJECT_OPTIONAL_COOKIES,
                OnboardingPreference.ACCEPT_NON_OPT_OUT_COOKIES,
            ),
        )
        val selectorStep = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.PreferenceSelector(
                titleRes = R.string.blockAdsPathPreferenceSelectorTitle,
                rows = offeredRows,
                caption = R.string.preferenceChangeInSettingsCaption,
            ),
            selectorStep.resolveDialog(),
        )
        val selections = mapOf(
            OnboardingPreference.BLOCK_ADS to true,
            OnboardingPreference.REJECT_OPTIONAL_COOKIES to false,
            OnboardingPreference.ACCEPT_NON_OPT_OUT_COOKIES to false,
        )
        orchestrator.onEvent(NewUserOnboardingEvent.PreferenceSelectorConfirmed(selections))
        verify(onboardingPreferenceCatalog, never()).apply(any())
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN)
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = false))
        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        val previewStep = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.InputScreenPreview(
                isSearchDefault = true,
                showModeToggle = false,
                titleRes = R.string.searchPathInputPreviewTitle,
            ),
            previewStep.resolveDialog(),
        )
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "weather", isChat = false, fromSuggestion = false))
        assertEquals(
            Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, result = NewUserOnboardingResult.LaunchSearch(query = "weather")),
            orchestrator.state.value,
        )
        verify(onboardingPreferenceCatalog).apply(selections)
    }

    @Test
    fun `when the duck ai state step is reached then it offers the plugin options`() = runTest {
        startSegmentedAtDuckAiState()

        assertStep(NewUserOnboardingStepIds.DUCK_AI_STATE)
        val step = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.DuckAiState(options = duckAiStateOptions),
            step.resolveDialog(),
        )
    }

    @Test
    fun `when a duck ai state is confirmed then it is not applied until the run ends`() = runTest {
        startSegmentedAtDuckAiState()

        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(duckAiStateOptions[1]))

        assertTrue(duckAiStatePlugin.applied.isEmpty())
        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
    }

    @Test
    fun `when the run ends then the confirmed duck ai state is applied to the plugin that offered it`() = runTest {
        startSegmentedAtDuckAiState()

        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(duckAiStateOptions[1]))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "weather", isChat = false, fromSuggestion = false))

        assertEquals(listOf(duckAiStateOptions[1]), duckAiStatePlugin.applied)
    }

    @Test
    fun `when on the segmented no ai path then the preview drops the mode toggle and ends on a search`() = runTest {
        startSegmentedAtDuckAiState()

        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(duckAiStateOptions[1]))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))

        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        val previewStep = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.InputScreenPreview(
                isSearchDefault = true,
                showModeToggle = false,
                titleRes = R.string.searchPathInputPreviewTitle,
            ),
            previewStep.resolveDialog(),
        )
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "weather", isChat = false, fromSuggestion = false))
        assertEquals(
            Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, result = NewUserOnboardingResult.LaunchSearch(query = "weather")),
            orchestrator.state.value,
        )
        verify(onboardingStore, never()).setTriedDuckAi()
    }

    @Test
    fun `when no plugin offers the duck ai state choice then the step is skipped`() = runTest {
        singleChoicePlugins = listOf(togglePositionPlugin)

        startSegmentedAtDuckAiState()

        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
    }

    @Test
    fun `when the segmented ai path preview is submitted then completes with the chat prompt`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.AI_CHAT))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(providerOptions.first()))
        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(togglePositionOptions.first()))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)

        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "why is privacy hard", isChat = true, fromSuggestion = false))

        // The AI path has no duck_ai_demo step yet, so it ends the same way the default plan does on a chat
        // query: onboarding finishes and the prompt is handed to Duck.ai.
        assertEquals(
            Completed(
                rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID,
                result = NewUserOnboardingResult.LaunchChat(prompt = "why is privacy hard", model = providerOptions.first()),
            ),
            orchestrator.state.value,
        )
        verify(onboardingStore).setTriedDuckAi()
    }

    @Test
    fun `when a null download reason is confirmed then falls back to the search plan`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(selection = null))

        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
    }

    @Test
    fun `when on the segmented search path then walks the full plan to completed`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(true)
        whenever(onboardingPreferenceCatalog.offer(any())).thenReturn(
            listOf(preferenceRow(OnboardingPreference.SEARCH_ASSIST, initiallyEnabled = false)),
        )
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.SEARCH))
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.DEFAULT_BROWSER_PROMPT)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN)
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = false))
        verify(onboardingStore).setDownloadReason(DownloadReasonSelection.SEARCH)
        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        val previewStep = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.InputScreenPreview(
                isSearchDefault = true,
                showModeToggle = false,
                titleRes = R.string.searchPathInputPreviewTitle,
            ),
            previewStep.resolveDialog(),
        )
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "weather", isChat = false, fromSuggestion = false))
        assertEquals(
            Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, result = NewUserOnboardingResult.LaunchSearch(query = "weather")),
            orchestrator.state.value,
        )
        verify(onboardingPreferenceCatalog, never()).apply(any())
    }

    @Test
    fun `when the ai toggle was enabled on the search path then the preview keeps the mode toggle and default title`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(true)
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.SEARCH))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = true))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))

        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        val previewStep = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.InputScreenPreview(
                isSearchDefault = true,
                showModeToggle = true,
                titleRes = R.string.preOnboardingInputModeDemoTitle,
            ),
            previewStep.resolveDialog(),
        )
    }

    @Test
    fun `when duck ai onboarding is disabled on the search path then the preview is still shown without the mode toggle`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(false)
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.SEARCH))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))

        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        val previewStep = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.InputScreenPreview(
                isSearchDefault = true,
                showModeToggle = false,
                titleRes = R.string.searchPathInputPreviewTitle,
            ),
            previewStep.resolveDialog(),
        )
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "weather", isChat = false, fromSuggestion = false))
        assertEquals(
            Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, result = NewUserOnboardingResult.LaunchSearch(query = "weather")),
            orchestrator.state.value,
        )
    }

    @Test
    fun `when the ai toggle was on but duck ai onboarding is disabled then the search path preview drops the toggle`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(false)
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.SEARCH))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = true))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))

        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        val previewStep = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.InputScreenPreview(
                isSearchDefault = true,
                showModeToggle = false,
                titleRes = R.string.searchPathInputPreviewTitle,
            ),
            previewStep.resolveDialog(),
        )
    }

    @Test
    fun `when segmented onboarding is disabled then builds the default plan`() = runTest {
        whenever(segmentedOnboardingExperiment.isEnabled()).thenReturn(false)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
    }

    @Test
    fun `when custom ai path wins then segmented onboarding is never checked`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()

        verify(segmentedOnboardingExperiment, never()).isEnabled()
    }

    @Test
    fun `when segmented onboarding and can restore then restoring advances to the download reason step`() = runTest {
        whenever(segmentedOnboardingExperiment.isEnabled()).thenReturn(true)
        whenever(syncAutoRestore.canRestore()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.SYNC_RESTORE)

        orchestrator.onEvent(NewUserOnboardingEvent.RestoreRequested)

        verify(syncAutoRestore).restoreSyncAccount()
        assertStep(NewUserOnboardingStepIds.DOWNLOAD_REASON)
    }

    @Test
    fun `when segmented onboarding and sync restore is skipped then switches to quick setup`() = runTest {
        whenever(segmentedOnboardingExperiment.isEnabled()).thenReturn(true)
        whenever(syncAutoRestore.canRestore()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.SYNC_RESTORE)

        orchestrator.onEvent(NewUserOnboardingEvent.SkipRequested)

        assertStep(NewUserOnboardingStepIds.QUICK_SETUP)
    }

    @Test
    fun `when segmented onboarding and reinstall user then continuing advances to the download reason step`() = runTest {
        whenever(segmentedOnboardingExperiment.isEnabled()).thenReturn(true)
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL_REINSTALL_USER)

        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)

        assertStep(NewUserOnboardingStepIds.DOWNLOAD_REASON)
    }

    @Test
    fun `when reinstall user then shows reinstall dialog after preamble`() = runTest {
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL_REINSTALL_USER)
    }

    @Test
    fun `when can restore then sync restore shown and reinstall still evaluated for side effect`() = runTest {
        whenever(syncAutoRestore.canRestore()).thenReturn(true)
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.SYNC_RESTORE)
        // isAppReinstall must run even when Sync Restore wins, because it is side-effecting.
        verify(appBuildConfig, times(1)).isAppReinstall()
        orchestrator.onEvent(NewUserOnboardingEvent.RestoreRequested)
        verify(pixel).fire(PREONBOARDING_SYNC_RESTORE_TAPPED_UNIQUE, type = Unique())
        verify(syncAutoRestore).restoreSyncAccount()
        // Advances past the mutually-exclusive reinstall/initial steps to comparison chart.
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        // The custom-AI "returning sync user ignored" pixel must not leak into the default plan
        verify(pixel, never()).fire(CustomAiOnboardingPixelName.RETURNING_SYNC_USER_IGNORED, type = Unique())
    }

    @Test
    fun `when skip from reinstall then switches to quick setup`() = runTest {
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL_REINSTALL_USER)
        orchestrator.onEvent(NewUserOnboardingEvent.SkipRequested)
        verify(pixel).fire(PREONBOARDING_SKIP_ONBOARDING_PRESSED)
        assertStep(NewUserOnboardingStepIds.QUICK_SETUP)
        orchestrator.onEvent(NewUserOnboardingEvent.QuickSetupConfirmed(OmnibarType.SINGLE_TOP, withAi = true))
        verify(onboardingPixelSender).fire(
            ONBOARDING_QUICK_SETUP,
            OnboardingPixelAction.QuickSetupClicked(
                addressBarPosition = OmnibarType.SINGLE_TOP,
                inputScreenSelected = true,
            ),
        )
        verify(duckChat, never()).setInputScreenUserSetting(true)
        assertEquals(Skipped(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when custom ai path and quick setup confirmed with ai then forces input screen user setting on`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL_REINSTALL_USER)
        orchestrator.onEvent(NewUserOnboardingEvent.SkipRequested)
        assertStep(NewUserOnboardingStepIds.QUICK_SETUP)
        orchestrator.onEvent(NewUserOnboardingEvent.QuickSetupConfirmed(OmnibarType.SINGLE_TOP, withAi = true))
        // Skipping Custom AI onboarding via quick setup must force the input screen user setting on.
        verify(duckChat).setInputScreenUserSetting(true)
        verify(onboardingPixelSender).fire(
            ONBOARDING_QUICK_SETUP,
            OnboardingPixelAction.QuickSetupClicked(
                addressBarPosition = OmnibarType.SINGLE_TOP,
                inputScreenSelected = true,
            ),
        )
        assertEquals(Skipped(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when custom ai path and quick setup confirmed without ai then the recorded selection still matches the forced setting`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.SkipRequested)
        assertStep(NewUserOnboardingStepIds.QUICK_SETUP)

        orchestrator.onEvent(NewUserOnboardingEvent.QuickSetupConfirmed(OmnibarType.SINGLE_TOP, withAi = false))

        // The flow forces the input screen on regardless of the toggle, so the cosmetic setting and the
        // recorded selection have to agree with it instead of with the toggle.
        verify(duckChat).setInputScreenUserSetting(true)
        verify(duckChat, atLeastOnce()).setCosmeticInputScreenUserSetting(true)
        verify(duckChat, never()).setCosmeticInputScreenUserSetting(false)
        verify(onboardingStore, atLeastOnce()).storeInputScreenSelection(true)
        verify(onboardingStore, never()).storeInputScreenSelection(false)
        // The pixel still reports what the user actually chose.
        verify(onboardingPixelSender).fire(
            ONBOARDING_QUICK_SETUP,
            OnboardingPixelAction.QuickSetupClicked(
                addressBarPosition = OmnibarType.SINGLE_TOP,
                inputScreenSelected = false,
            ),
        )
        assertEquals(Skipped(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when input mode ai and duck ai onboarding enabled then shows preview with search default`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN)
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = true))
        verify(pixel).fire(PREONBOARDING_AICHAT_SELECTED)
        verify(inputScreenOnboardingWideEvent).onInputScreenEnabledDuringOnboarding(reinstallUser = false)
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        val step = (orchestrator.state.value as InProgress).currentStep as NewUserOnboardingActivityStep
        assertEquals(
            NewUserOnboardingActivityDialog.InputScreenPreview(
                isSearchDefault = true,
                showModeToggle = true,
                titleRes = R.string.preOnboardingInputModeDemoTitle,
            ),
            step.resolveDialog(),
        )
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "weather", isChat = false, fromSuggestion = false))
        assertEquals(
            Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, result = NewUserOnboardingResult.LaunchSearch(query = "weather")),
            orchestrator.state.value,
        )
    }

    @Test
    fun `when input mode ai but duck ai onboarding disabled then preview skipped and completes`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(false)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = true))
        assertEquals(Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when demo search query submitted on preview then completes with launch search result`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = true))
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)

        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "weather", isChat = false, fromSuggestion = false))

        assertEquals(
            Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID, result = NewUserOnboardingResult.LaunchSearch(query = "weather")),
            orchestrator.state.value,
        )
        verify(onboardingStore, never()).setTriedDuckAi()
    }

    @Test
    fun `when demo chat query submitted on preview then completes with launch chat result`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = true))

        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "why is the sky blue", isChat = true, fromSuggestion = false))

        assertEquals(
            Completed(
                rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID,
                result = NewUserOnboardingResult.LaunchChat(prompt = "why is the sky blue"),
            ),
            orchestrator.state.value,
        )
        verify(onboardingStore).setTriedDuckAi()
    }

    @Test
    fun `when default browser dialog not needed then still continues to address bar`() = runTest {
        // Intentional deviation from legacy: no early finish when already default.
        whenever(defaultRoleBrowserDialog.shouldShowDialog()).thenReturn(false)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        verify(pixel).fire(PREONBOARDING_CHOOSE_BROWSER_PRESSED, mapOf(PixelParameter.DEFAULT_BROWSER to "true"))
        verify(onboardingExperimentMetrics, never()).fireDefaultBrowserSetMetric()
        // default_browser_prompt precondition false -> skipped -> address bar still shown.
        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
    }

    @Test
    fun `when address bar split selected but split disabled then resolves to single top`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SPLIT))
        verify(settingsDataStore).omnibarType = OmnibarType.SINGLE_TOP
    }

    @Test
    fun `when dev skip from first step then aborts to skipped`() = runTest {
        start()
        assertStep(NewUserOnboardingStepIds.INTRO_ANIMATION)
        orchestrator.onEvent(NewUserOnboardingEvent.SkipNewUserOnboardingDevOptionClicked)
        assertEquals(Skipped(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when dev skip mid flow then aborts to skipped`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        orchestrator.onEvent(NewUserOnboardingEvent.SkipNewUserOnboardingDevOptionClicked)
        assertEquals(Skipped(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when dev skip from side plan then aborts to skipped`() = runTest {
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.SkipRequested)
        assertStep(NewUserOnboardingStepIds.QUICK_SETUP)
        orchestrator.onEvent(NewUserOnboardingEvent.SkipNewUserOnboardingDevOptionClicked)
        assertEquals(Skipped(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when a new onboarding run starts then any persisted branch selection is cleared`() = runTest {
        start()

        verify(onboardingPixelSender).clearFlowAttribution()
    }

    @Test
    fun `when onboarding path then custom ai plan walks to completed`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()

        // Custom-AI plan arms the in-context Duck.ai demo up front (in buildRootPlan).
        verify(duckAiOnboardingDemo).arm()
        assertStep(NewUserOnboardingStepIds.INTRO_ANIMATION)
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        assertStep(NewUserOnboardingStepIds.NOTIFICATION_PERMISSION)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.AI_COMPARISON_CHART)
        assertStepProgress(current = 1, total = 4)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        assertStepProgress(current = 2, total = 4)
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "best privacy tips", isChat = true, fromSuggestion = false))
        assertStep(NewUserOnboardingStepIds.DUCK_AI_DEMO)

        val step = (orchestrator.state.value as InProgress).currentStep as NewUserBrowserActivityStep
        assertEquals(NewUserBrowserActivityAction.RunDuckAiOnboardingDemo("best privacy tips"), step.resolveAction())

        orchestrator.onEvent(NewUserOnboardingEvent.DuckAiFireCompleted)
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        assertStepProgress(current = 3, total = 4)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.DEFAULT_BROWSER_PROMPT)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
        assertStepProgress(current = 4, total = 4)
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        assertEquals(Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
    }

    @Test
    fun `when onboarding path and reinstall then reinstall dialog replaces initial`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()

        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL_REINSTALL_USER)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.AI_COMPARISON_CHART)
    }

    @Test
    fun `when onboarding path then input screen preview is chat only`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // ai_comparison_chart
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)

        val state = orchestrator.state.value as InProgress
        val dialog = (state.currentStep as NewUserOnboardingActivityStep).resolveDialog() as NewUserOnboardingActivityDialog.InputScreenPreview
        // Step number is derived from the step's position in the plan, not carried on the dialog.
        assertEquals(StepProgress(current = 2, total = 4), state.stepIndicatorProgress())
        assertFalse(dialog.isSearchDefault)
    }

    @Test
    fun `when custom ai onboarding completed then arms open input on duck ai tab`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // ai_comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "best privacy tips", isChat = true, fromSuggestion = false))
        orchestrator.onEvent(NewUserOnboardingEvent.DuckAiFireCompleted)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))

        assertEquals(Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
        verify(onboardingInputScreenLaunchTarget).setOpenOnDuckAi()
    }

    @Test
    fun `when custom ai onboarding skipped then arms open input on duck ai tab`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL_REINSTALL_USER)
        orchestrator.onEvent(NewUserOnboardingEvent.SkipRequested)
        assertStep(NewUserOnboardingStepIds.QUICK_SETUP)
        orchestrator.onEvent(NewUserOnboardingEvent.QuickSetupConfirmed(OmnibarType.SINGLE_TOP, withAi = true))

        assertEquals(Skipped(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
        verify(onboardingInputScreenLaunchTarget).setOpenOnDuckAi()
    }

    @Test
    fun `when default onboarding completed then does not arm open input on duck ai tab`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = false))

        assertEquals(Completed(rootPlanId = NewUserOnboardingPlanProvider.ROOT_PLAN_ID), orchestrator.state.value)
        verify(onboardingInputScreenLaunchTarget, never()).setOpenOnDuckAi()
        verify(duckAiOnboardingDemo, never()).arm()
    }

    @Test
    fun `when custom ai path then fires plan started pixel`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        verify(pixel).fire(CustomAiOnboardingPixelName.PLAN_STARTED, type = Unique())
    }

    @Test
    fun `when default path then does not fire plan started pixel`() = runTest {
        start()
        verify(pixel, never()).fire(CustomAiOnboardingPixelName.PLAN_STARTED, type = Unique())
    }

    @Test
    fun `when custom ai path and can restore then shows reinstall dialog and fires returning sync user ignored pixel`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        whenever(syncAutoRestore.canRestore()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        // The custom-AI plan has no sync-restore step, so a restore-capable user gets the reinstall dialog instead.
        assertStep(NewUserOnboardingStepIds.INITIAL_REINSTALL_USER)
        verify(pixel).fire(CustomAiOnboardingPixelName.RETURNING_SYNC_USER_IGNORED, type = Unique())
        // No restore is offered: the sync-restore step does not exist on this plan.
        verify(syncAutoRestore, never()).restoreSyncAccount()
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        assertStep(NewUserOnboardingStepIds.AI_COMPARISON_CHART)
    }

    @Test
    fun `when custom ai path and initial user then does not fire returning sync user ignored pixel`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL)
        verify(pixel, never()).fire(CustomAiOnboardingPixelName.RETURNING_SYNC_USER_IGNORED, type = Unique())
    }

    // region Shown pixel tests

    @Test
    fun `when notification permission step presented then fires NotificationsShown pixel`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        // Now at NOTIFICATION_PERMISSION — emit Presented
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_NOTIFICATIONS, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when intro animation step presented then fires no shown pixel`() = runTest {
        start()
        assertStep(NewUserOnboardingStepIds.INTRO_ANIMATION)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender, never()).fire(ONBOARDING_NOTIFICATIONS, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when sync restore step presented then fires SyncRestoreShown pixel`() = runTest {
        whenever(syncAutoRestore.canRestore()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.SYNC_RESTORE)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_WELCOME, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when welcome step presented then fires WelcomeShown pixel`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_WELCOME, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when comparison chart step presented then fires SetDefaultShown pixel`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        assertStep(NewUserOnboardingStepIds.COMPARISON_CHART)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_SET_DEFAULT, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when default browser prompt step presented then fires no shown pixel`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        assertStep(NewUserOnboardingStepIds.DEFAULT_BROWSER_PROMPT)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        // pixelName = null for this step; sender should not be called for a shown event
        verify(onboardingPixelSender, never()).fire(ONBOARDING_SET_DEFAULT, OnboardingPixelAction.SetDefaultConfirmed(isDdgDefault = true))
        verify(onboardingPixelSender, never()).fire(ONBOARDING_SET_DEFAULT, OnboardingPixelAction.SetDefaultConfirmed(isDdgDefault = false))
    }

    @Test
    fun `when address bar position step presented then fires AddressBarPositionShown pixel`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_ADDRESS_BAR_POSITION, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when input screen step presented then fires SearchExperienceShown pixel`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_SEARCH_EXPERIENCE, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when quick setup step presented then fires QuickSetupShown pixel`() = runTest {
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.SkipRequested)
        assertStep(NewUserOnboardingStepIds.QUICK_SETUP)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_QUICK_SETUP, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when ai comparison chart step presented then fires AiIntroShown pixel`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        assertStep(NewUserOnboardingStepIds.AI_COMPARISON_CHART)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_AI_INTRO, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when custom ai input screen preview step presented then fires SearchChatToggleShown pixel`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // ai_comparison_chart
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_SEARCH_CHAT_TOGGLE, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when duck ai demo step presented then fires AiChatShown pixel`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // ai_comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "hello", isChat = true, fromSuggestion = false))
        assertStep(NewUserOnboardingStepIds.DUCK_AI_DEMO)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        verify(onboardingPixelSender).fire(ONBOARDING_FIRE_BUTTON, OnboardingPixelAction.Shown)
    }

    // endregion

    // region Clicked/confirmed pixel tests

    @Test
    fun `when notification permission granted then fires NotificationsConfirmed with granted true`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = true))
        verify(onboardingPixelSender).fire(ONBOARDING_NOTIFICATIONS, OnboardingPixelAction.NotificationsConfirmed(granted = true))
    }

    @Test
    fun `when notification permission denied then fires NotificationsConfirmed with granted false`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = false))
        verify(onboardingPixelSender).fire(ONBOARDING_NOTIFICATIONS, OnboardingPixelAction.NotificationsConfirmed(granted = false))
    }

    @Test
    fun `when notification permission sdk less than 33 then does not fire NotificationsConfirmed`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        verify(onboardingPixelSender, never()).fire(ONBOARDING_NOTIFICATIONS, OnboardingPixelAction.NotificationsConfirmed(granted = true))
        verify(onboardingPixelSender, never()).fire(ONBOARDING_NOTIFICATIONS, OnboardingPixelAction.NotificationsConfirmed(granted = false))
    }

    @Test
    fun `when sync restore accepted then fires SyncRestoreClicked with engaged true`() = runTest {
        whenever(syncAutoRestore.canRestore()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.RestoreRequested)
        verify(onboardingPixelSender).fire(ONBOARDING_WELCOME, OnboardingPixelAction.Clicked(engaged = true))
    }

    @Test
    fun `when sync restore skipped then fires SyncRestoreClicked with engaged false`() = runTest {
        whenever(syncAutoRestore.canRestore()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.SkipRequested)
        verify(onboardingPixelSender).fire(ONBOARDING_WELCOME, OnboardingPixelAction.Clicked(engaged = false))
        assertStep(NewUserOnboardingStepIds.QUICK_SETUP)
    }

    @Test
    fun `when welcome continue clicked then fires WelcomeClicked with engaged true`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        verify(onboardingPixelSender).fire(ONBOARDING_WELCOME, OnboardingPixelAction.Clicked(engaged = true))
    }

    @Test
    fun `when reinstall welcome skip clicked then fires WelcomeClicked with engaged false`() = runTest {
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        assertStep(NewUserOnboardingStepIds.INITIAL_REINSTALL_USER)
        orchestrator.onEvent(NewUserOnboardingEvent.SkipRequested)
        verify(onboardingPixelSender).fire(ONBOARDING_WELCOME, OnboardingPixelAction.Clicked(engaged = false))
    }

    @Test
    fun `when comparison chart continue clicked then fires SetDefaultClicked`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        verify(onboardingPixelSender).fire(ONBOARDING_SET_DEFAULT, OnboardingPixelAction.Clicked(engaged = true))
    }

    @Test
    fun `when default browser set confirmed then fires SetDefaultConfirmed with isDdgDefault true`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = true))
        verify(onboardingPixelSender).fire(ONBOARDING_SET_DEFAULT, OnboardingPixelAction.SetDefaultConfirmed(isDdgDefault = true))
        verify(onboardingExperimentMetrics).fireDefaultBrowserSetMetric()
    }

    @Test
    fun `when address bar position bottom confirmed then fires AddressBarPositionClicked with bottom`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_BOTTOM))
        verify(
            onboardingPixelSender,
        ).fire(ONBOARDING_ADDRESS_BAR_POSITION, OnboardingPixelAction.AddressBarClicked(position = OmnibarType.SINGLE_BOTTOM))
    }

    @Test
    fun `when input screen search only confirmed then fires SearchExperienceClicked with withAi false`() = runTest {
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = false))
        verify(onboardingPixelSender).fire(ONBOARDING_SEARCH_EXPERIENCE, OnboardingPixelAction.SearchExperienceClicked(withAi = false))
    }

    @Test
    fun `when input screen preview suggestion search submitted then fires TryInputClicked with suggestion and search`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = true))
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "cats", isChat = false, fromSuggestion = true))
        verify(
            onboardingPixelSender,
        ).fire(ONBOARDING_SEARCH_CHAT_TOGGLE, OnboardingPixelAction.TryInputClicked(fromSuggestion = true, isChat = false))
    }

    @Test
    fun `when input screen preview submitted then sets search onboarding variant`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = true))
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "cats", isChat = false, fromSuggestion = false))
        verify(onboardingPixelSender).searchBranchSelected()
    }

    @Test
    fun `when input screen preview chat submitted then sets chat onboarding variant`() = runTest {
        whenever(duckAiAvailability.isDuckAiOnboardingEnabled()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        orchestrator.onEvent(NewUserOnboardingEvent.AddressBarConfirmed(OmnibarType.SINGLE_TOP))
        orchestrator.onEvent(NewUserOnboardingEvent.InputModeConfirmed(withAi = true))
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "hello", isChat = true, fromSuggestion = false))
        verify(onboardingPixelSender).chatBranchSelected()
    }

    @Test
    fun `when ai comparison chart continue clicked then fires AiComparisonClicked`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        assertStep(NewUserOnboardingStepIds.AI_COMPARISON_CHART)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        verify(onboardingPixelSender).fire(ONBOARDING_AI_INTRO, OnboardingPixelAction.Clicked(engaged = true))
    }

    @Test
    fun `when custom ai input screen preview demo submitted then sets chat variant and fires TryInputClicked`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // ai_comparison_chart
        assertStep(NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW)
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "hello", isChat = true, fromSuggestion = false))
        // The chat-only preview hides the mode toggle, so submissions always report the chat branch.
        verify(onboardingPixelSender).chatBranchSelected()
        verify(onboardingPixelSender).fire(
            ONBOARDING_SEARCH_CHAT_TOGGLE,
            OnboardingPixelAction.TryInputClicked(fromSuggestion = false, isChat = true),
        )
    }

    @Test
    fun `when custom ai input screen preview demo submitted then marks duck ai as tried`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // ai_comparison_chart

        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "hello", isChat = true, fromSuggestion = false))

        verify(onboardingStore).setTriedDuckAi()
    }

    @Test
    fun `when duck ai demo fire completed then fires AiChatClicked`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()
        orchestrator.onEvent(NewUserOnboardingEvent.IntroAnimationFinished)
        orchestrator.onEvent(NewUserOnboardingEvent.NotificationPermissionFinished(granted = null))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // initial
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked) // ai_comparison_chart
        orchestrator.onEvent(NewUserOnboardingEvent.InputDemoQuerySubmitted(query = "hello", isChat = true, fromSuggestion = false))
        assertStep(NewUserOnboardingStepIds.DUCK_AI_DEMO)
        orchestrator.onEvent(NewUserOnboardingEvent.DuckAiFireCompleted)
        verify(onboardingPixelSender).fire(ONBOARDING_FIRE_BUTTON, OnboardingPixelAction.Clicked(engaged = true))
    }

    // endregion

    // region Widget prompt composition

    private suspend fun stepIds(): List<String> =
        provider.buildRootPlan(onCompleted = {}, onSkipped = {}).steps.map { it.id }

    @Test
    fun whenNoWidgetInstalledThenWidgetPromptAndAddWidgetInsertedAfterDefaultBrowser() = runTest {
        whenever(widgetCapabilities.hasInstalledWidgets).thenReturn(false)
        val ids = stepIds()
        assertTrue(ids.contains(NewUserOnboardingStepIds.WIDGET_PROMPT))
        assertTrue(ids.contains(NewUserOnboardingStepIds.ADD_WIDGET))
        assertEquals(
            ids.indexOf(NewUserOnboardingStepIds.WIDGET_PROMPT) + 1,
            ids.indexOf(NewUserOnboardingStepIds.ADD_WIDGET),
        )
        assertEquals(
            ids.indexOf(NewUserOnboardingStepIds.DEFAULT_BROWSER_PROMPT) + 1,
            ids.indexOf(NewUserOnboardingStepIds.WIDGET_PROMPT),
        )
    }

    @Test
    fun whenCustomAiPlanAndNoWidgetInstalledThenWidgetPromptAndAddWidgetInsertedAfterDefaultBrowser() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        whenever(widgetCapabilities.hasInstalledWidgets).thenReturn(false)
        val ids = stepIds()
        assertEquals(
            ids.indexOf(NewUserOnboardingStepIds.DEFAULT_BROWSER_PROMPT) + 1,
            ids.indexOf(NewUserOnboardingStepIds.WIDGET_PROMPT),
        )
        assertEquals(
            ids.indexOf(NewUserOnboardingStepIds.WIDGET_PROMPT) + 1,
            ids.indexOf(NewUserOnboardingStepIds.ADD_WIDGET),
        )
        assertEquals(
            ids.indexOf(NewUserOnboardingStepIds.ADD_WIDGET) + 1,
            ids.indexOf(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION),
        )
    }

    @Test
    fun whenCustomAiPlanAndUserAlreadyHasWidgetThenWidgetStepsNotInserted() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        whenever(widgetCapabilities.hasInstalledWidgets).thenReturn(true)
        val ids = stepIds()
        assertFalse(ids.contains(NewUserOnboardingStepIds.WIDGET_PROMPT))
        assertFalse(ids.contains(NewUserOnboardingStepIds.ADD_WIDGET))
    }

    private suspend fun segmentedPlanStepIds(reason: DownloadReasonSelection): List<String> {
        whenever(widgetCapabilities.hasInstalledWidgets).thenReturn(false)
        startSegmentedAtDownloadReason()
        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(reason))
        return (orchestrator.state.value as InProgress).currentPlan.steps.map { it.id }
    }

    private fun assertWidgetStepsBetween(ids: List<String>, before: String, after: String) {
        val prompt = ids.indexOf(NewUserOnboardingStepIds.WIDGET_PROMPT)
        assertEquals(ids.indexOf(before) + 1, prompt)
        assertEquals(prompt + 1, ids.indexOf(NewUserOnboardingStepIds.ADD_WIDGET))
        assertEquals(prompt + 2, ids.indexOf(after))
    }

    @Test
    fun whenSegmentedSearchPlanAndNoWidgetThenWidgetStepsBetweenDefaultBrowserAndInputScreen() = runTest {
        val ids = segmentedPlanStepIds(DownloadReasonSelection.SEARCH)
        assertWidgetStepsBetween(ids, NewUserOnboardingStepIds.DEFAULT_BROWSER_PROMPT, NewUserOnboardingStepIds.INPUT_SCREEN)
    }

    @Test
    fun whenSegmentedAiPlanAndNoWidgetThenWidgetStepsBetweenTogglePositionAndAddressBar() = runTest {
        val ids = segmentedPlanStepIds(DownloadReasonSelection.AI_CHAT)
        assertWidgetStepsBetween(ids, NewUserOnboardingStepIds.TOGGLE_POSITION, NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
    }

    @Test
    fun whenSegmentedNoAiPlanAndNoWidgetThenWidgetStepsBetweenPreferencesAndDuckAiState() = runTest {
        val ids = segmentedPlanStepIds(DownloadReasonSelection.NO_AI)
        assertWidgetStepsBetween(ids, NewUserOnboardingStepIds.PREFERENCE_SELECTOR, NewUserOnboardingStepIds.DUCK_AI_STATE)
    }

    @Test
    fun whenSegmentedBlockAdsPlanAndNoWidgetThenWidgetStepsBetweenPreferencesAndInputScreen() = runTest {
        val ids = segmentedPlanStepIds(DownloadReasonSelection.BLOCK_ADS)
        assertWidgetStepsBetween(ids, NewUserOnboardingStepIds.PREFERENCE_SELECTOR, NewUserOnboardingStepIds.INPUT_SCREEN)
    }

    private val passwordImportStepIds = listOf(
        NewUserOnboardingStepIds.PASSWORD_IMPORT,
        NewUserOnboardingStepIds.PASSWORD_IMPORT_LAUNCH,
        NewUserOnboardingStepIds.PASSWORD_IMPORT_COMPLETE,
    )

    private fun assertPasswordImportStepsRightAfterWidgetSteps(ids: List<String>) {
        val afterWidget = ids.indexOf(NewUserOnboardingStepIds.ADD_WIDGET) + 1
        assertEquals(passwordImportStepIds, ids.subList(afterWidget, afterWidget + passwordImportStepIds.size))
    }

    private suspend fun segmentedPlanStepIds(reason: DownloadReasonSelection, variant: OnboardingPasswordImportVariant?): List<String> {
        whenever(passwordImportExperiment.enroll()).thenReturn(variant)
        return segmentedPlanStepIds(reason)
    }

    private fun assertNoPasswordImportSteps(ids: List<String>) {
        assertTrue(ids.toString(), ids.none { it in passwordImportStepIds })
    }

    @Test
    fun whenDefaultPlanInPasswordImportTreatmentThenNoImportSteps() = runTest {
        whenever(passwordImportExperiment.enroll()).thenReturn(OnboardingPasswordImportVariant.TREATMENT)
        assertNoPasswordImportSteps(stepIds())
    }

    @Test
    fun whenSegmentedSearchPathInPasswordImportTreatmentThenImportStepsFollowWidgetSteps() = runTest {
        assertPasswordImportStepsRightAfterWidgetSteps(
            segmentedPlanStepIds(DownloadReasonSelection.SEARCH, OnboardingPasswordImportVariant.TREATMENT),
        )
    }

    @Test
    fun whenSegmentedSearchPathInPasswordImportControlThenNoImportSteps() = runTest {
        assertNoPasswordImportSteps(segmentedPlanStepIds(DownloadReasonSelection.SEARCH, OnboardingPasswordImportVariant.CONTROL))
    }

    @Test
    fun whenSegmentedSearchPathNotEnrolledInPasswordImportThenNoImportSteps() = runTest {
        assertNoPasswordImportSteps(segmentedPlanStepIds(DownloadReasonSelection.SEARCH, variant = null))
    }

    @Test
    fun whenSegmentedAiPathInPasswordImportTreatmentThenImportStepsFollowWidgetSteps() = runTest {
        assertPasswordImportStepsRightAfterWidgetSteps(
            segmentedPlanStepIds(DownloadReasonSelection.AI_CHAT, OnboardingPasswordImportVariant.TREATMENT),
        )
    }

    @Test
    fun whenSegmentedAiPathInPasswordImportControlThenNoImportSteps() = runTest {
        assertNoPasswordImportSteps(segmentedPlanStepIds(DownloadReasonSelection.AI_CHAT, OnboardingPasswordImportVariant.CONTROL))
    }

    @Test
    fun whenSegmentedAiPathNotEnrolledInPasswordImportThenNoImportSteps() = runTest {
        assertNoPasswordImportSteps(segmentedPlanStepIds(DownloadReasonSelection.AI_CHAT, variant = null))
    }

    @Test
    fun whenSegmentedNoAiPathInPasswordImportTreatmentThenImportStepsFollowWidgetSteps() = runTest {
        assertPasswordImportStepsRightAfterWidgetSteps(
            segmentedPlanStepIds(DownloadReasonSelection.NO_AI, OnboardingPasswordImportVariant.TREATMENT),
        )
    }

    @Test
    fun whenSegmentedNoAiPathInPasswordImportControlThenNoImportSteps() = runTest {
        assertNoPasswordImportSteps(segmentedPlanStepIds(DownloadReasonSelection.NO_AI, OnboardingPasswordImportVariant.CONTROL))
    }

    @Test
    fun whenSegmentedNoAiPathNotEnrolledInPasswordImportThenNoImportSteps() = runTest {
        assertNoPasswordImportSteps(segmentedPlanStepIds(DownloadReasonSelection.NO_AI, variant = null))
    }

    @Test
    fun whenSegmentedBlockAdsPathInPasswordImportTreatmentThenImportStepsFollowWidgetSteps() = runTest {
        assertPasswordImportStepsRightAfterWidgetSteps(
            segmentedPlanStepIds(DownloadReasonSelection.BLOCK_ADS, OnboardingPasswordImportVariant.TREATMENT),
        )
    }

    @Test
    fun whenSegmentedBlockAdsPathInPasswordImportControlThenNoImportSteps() = runTest {
        assertNoPasswordImportSteps(segmentedPlanStepIds(DownloadReasonSelection.BLOCK_ADS, OnboardingPasswordImportVariant.CONTROL))
    }

    @Test
    fun whenSegmentedBlockAdsPathNotEnrolledInPasswordImportThenNoImportSteps() = runTest {
        assertNoPasswordImportSteps(segmentedPlanStepIds(DownloadReasonSelection.BLOCK_ADS, variant = null))
    }

    @Test
    fun whenSegmentedPlanBuiltThenPasswordImportEnrolledOnceBeforeAnyPathIsChosen() = runTest {
        startSegmentedAtDownloadReason()
        verify(passwordImportExperiment, times(1)).enroll()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.SEARCH))

        verify(passwordImportExperiment, times(1)).enroll()
    }

    @Test
    fun whenSegmentedPlanAndUserAlreadyHasWidgetThenWidgetStepsNotInserted() = runTest {
        startSegmentedAtDownloadReason()
        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.SEARCH))
        val ids = (orchestrator.state.value as InProgress).currentPlan.steps.map { it.id }
        assertFalse(ids.contains(NewUserOnboardingStepIds.WIDGET_PROMPT))
        assertFalse(ids.contains(NewUserOnboardingStepIds.ADD_WIDGET))
    }

    @Test
    fun whenUserAlreadyHasWidgetThenWidgetStepsNotInserted() = runTest {
        whenever(widgetCapabilities.hasInstalledWidgets).thenReturn(true)
        val ids = stepIds()
        assertFalse(ids.contains(NewUserOnboardingStepIds.WIDGET_PROMPT))
        assertFalse(ids.contains(NewUserOnboardingStepIds.ADD_WIDGET))
    }

    @Test
    fun whenReinstallWithoutWidgetThenWidgetStepsInserted() = runTest {
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        whenever(widgetCapabilities.hasInstalledWidgets).thenReturn(false)
        val ids = stepIds()
        assertTrue(ids.contains(NewUserOnboardingStepIds.WIDGET_PROMPT))
        assertTrue(ids.contains(NewUserOnboardingStepIds.ADD_WIDGET))
    }

    // endregion

    // region Step-indicator regression guard

    private suspend fun indicatorCount(): Int =
        provider.buildRootPlan(onCompleted = {}, onSkipped = {}).steps
            .count { (it as? NewUserOnboardingActivityStep)?.indicator == StepIndicatorMode.COUNTED }

    @Test
    fun widgetPromptAddsExactlyOneCountedStep() = runTest {
        whenever(widgetCapabilities.hasInstalledWidgets).thenReturn(true)
        val withoutWidget = indicatorCount()
        whenever(widgetCapabilities.hasInstalledWidgets).thenReturn(false)
        assertEquals(withoutWidget + 1, indicatorCount())
    }

    // endregion

    private suspend fun startAtPasswordImport() {
        whenever(passwordImportExperiment.enroll()).thenReturn(OnboardingPasswordImportVariant.TREATMENT)
        startSegmentedAtTogglePosition()
        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(togglePositionOptions.first()))
        assertStep(NewUserOnboardingStepIds.PASSWORD_IMPORT)
    }

    private suspend fun startAtPasswordImportLaunch() {
        startAtPasswordImport()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportRequested)
        assertStep(NewUserOnboardingStepIds.PASSWORD_IMPORT_LAUNCH)
    }

    @Test
    fun `when the password import fails transiently then goes back to the import step`() = runTest {
        startAtPasswordImportLaunch()

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.TRANSIENT_ERROR))

        assertStep(NewUserOnboardingStepIds.PASSWORD_IMPORT)
        verify(onboardingPixelSender).fire(
            ONBOARDING_PASSWORD_IMPORT_ERROR,
            OnboardingPixelAction.PasswordImportErrorShown(transient = true),
        )
    }

    @Test
    fun `when the import is cancelled from the web flow then reports nothing`() = runTest {
        startAtPasswordImportLaunch()

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.CANCELLED))

        assertStep(NewUserOnboardingStepIds.PASSWORD_IMPORT)
        verify(onboardingPixelSender, never()).fire(eq(ONBOARDING_PASSWORD_IMPORT_ERROR), any())
    }

    @Test
    fun `when the retry alert is retried then reports it to the error pixel and returns to the launch step`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.TRANSIENT_ERROR))

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportErrorRetryRequested)

        assertStep(NewUserOnboardingStepIds.PASSWORD_IMPORT_LAUNCH)
        verify(onboardingPixelSender).fire(
            ONBOARDING_PASSWORD_IMPORT_ERROR,
            OnboardingPixelAction.PasswordImportErrorClicked(PasswordImportErrorAction.RETRY),
        )
        // Only the Import CTA that opened the flow in the first place, not the retry on top of it.
        verify(onboardingPixelSender, times(1)).fire(ONBOARDING_PASSWORD_IMPORT, OnboardingPixelAction.Clicked(engaged = true))
    }

    @Test
    fun `when the retry alert is cancelled then reports it to the error pixel and skips past the import`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.TRANSIENT_ERROR))

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportErrorCancelled)

        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
        verify(onboardingPixelSender).fire(
            ONBOARDING_PASSWORD_IMPORT_ERROR,
            OnboardingPixelAction.PasswordImportErrorClicked(PasswordImportErrorAction.CANCEL),
        )
        verify(onboardingPixelSender, never()).fire(ONBOARDING_PASSWORD_IMPORT, OnboardingPixelAction.Clicked(engaged = false))
    }

    @Test
    fun `when the import is requested again after a transient failure then returns to the launch step`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.TRANSIENT_ERROR))

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportRequested)

        assertStep(NewUserOnboardingStepIds.PASSWORD_IMPORT_LAUNCH)
    }

    @Test
    fun `when the import is skipped after a transient failure then skips past the import and its outcome step`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.TRANSIENT_ERROR))

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportSkipped)

        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
    }

    @Test
    fun `when the password import fails permanently then advances to the outcome step`() = runTest {
        startAtPasswordImportLaunch()

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.PERMANENT_ERROR))

        assertStep(NewUserOnboardingStepIds.PASSWORD_IMPORT_COMPLETE)
    }

    @Test
    fun `when the import outcome is reported more than once then reports it to telemetry once`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS))
        assertStep(NewUserOnboardingStepIds.PASSWORD_IMPORT_COMPLETE)

        // The outcome card resolves itself every time it is presented, so it can report an outcome it already reported.
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportParsed(PasswordImportResult.Terminal.Imported(imported = 3, skipped = 1)))
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportParsed(PasswordImportResult.Terminal.Imported(imported = 3, skipped = 1)))

        verify(onboardingPixelSender).fire(ONBOARDING_PASSWORD_IMPORT_COMPLETE, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when the outcome step is presented before the import is parsed then reports nothing yet`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS))

        orchestrator.onEvent(NewUserOnboardingEvent.Presented)

        verify(onboardingPixelSender, never()).fire(eq(ONBOARDING_PASSWORD_IMPORT_COMPLETE), any())
        verify(onboardingPixelSender, never()).fire(eq(ONBOARDING_PASSWORD_IMPORT_ERROR), any())
    }

    @Test
    fun `when the import completed screen is continued then reports the click to the complete pixel`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS))
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportParsed(PasswordImportResult.Terminal.Imported(imported = 3, skipped = 1)))

        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)

        assertStep(NewUserOnboardingStepIds.ADDRESS_BAR_POSITION)
        verify(onboardingPixelSender).fire(ONBOARDING_PASSWORD_IMPORT_COMPLETE, OnboardingPixelAction.Clicked(engaged = true))
    }

    @Test
    fun `when the import is parsed as failed then reports a permanent error`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS))

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportParsed(PasswordImportResult.Terminal.Failed))

        verify(onboardingPixelSender).fire(
            ONBOARDING_PASSWORD_IMPORT_ERROR,
            OnboardingPixelAction.PasswordImportErrorShown(transient = false),
        )
    }

    @Test
    fun `when the failed screen is presented and continued then both are reported to the error pixel`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.PERMANENT_ERROR))

        orchestrator.onEvent(NewUserOnboardingEvent.Presented)
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)

        verify(onboardingPixelSender).fire(
            ONBOARDING_PASSWORD_IMPORT_ERROR,
            OnboardingPixelAction.PasswordImportErrorShown(transient = false),
        )
        verify(onboardingPixelSender).fire(
            ONBOARDING_PASSWORD_IMPORT_ERROR,
            OnboardingPixelAction.PasswordImportErrorClicked(PasswordImportErrorAction.CONTINUE),
        )
    }

    @Test
    fun `when the import outcome is reported then the outcome step seeds its card with it`() = runTest {
        startAtPasswordImportLaunch()
        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS))
        assertEquals(
            NewUserOnboardingActivityDialog.ImportComplete(PasswordImportResult.InProgress),
            currentDialog(),
        )

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportParsed(PasswordImportResult.Terminal.Imported(imported = 3, skipped = 1)))

        // Seeds a card rebuilt after this one is gone, rather than leaving it to look like an import in flight.
        assertEquals(
            NewUserOnboardingActivityDialog.ImportComplete(PasswordImportResult.Terminal.Imported(imported = 3, skipped = 1)),
            currentDialog(),
        )
    }

    @Test
    fun `when the password import fails permanently then the outcome step seeds its card as failed`() = runTest {
        startAtPasswordImportLaunch()

        orchestrator.onEvent(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.PERMANENT_ERROR))

        assertEquals(NewUserOnboardingActivityDialog.ImportComplete(PasswordImportResult.Terminal.Failed), currentDialog())
    }

    // region segmented onboarding pixels

    @Test
    fun `when the segmented plan is built then the flow is attributed to the download reason`() = runTest {
        startSegmentedAtDownloadReason()

        verify(onboardingPixelSender).segmentedFlowStarted()
    }

    @Test
    fun `when the download reason step is presented then fires DownloadChoiceShown pixel`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.Presented)

        verify(onboardingPixelSender).fire(ONBOARDING_DOWNLOAD_CHOICE, OnboardingPixelAction.Shown)
    }

    @Test
    fun `when a download reason is confirmed then it is persisted before the clicked pixel fires`() = runTest {
        startSegmentedAtDownloadReason()

        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.BLOCK_ADS))

        // The pixel sender reads the reason back off the store, so the step's own clicked pixel only
        // carries the variant param if the write happens first.
        inOrder(onboardingStore, onboardingPixelSender) {
            verify(onboardingStore).setDownloadReason(DownloadReasonSelection.BLOCK_ADS)
            verify(onboardingPixelSender).fire(
                ONBOARDING_DOWNLOAD_CHOICE,
                OnboardingPixelAction.DownloadReasonClicked(DownloadReasonSelection.BLOCK_ADS),
            )
        }
    }

    @Test
    fun `when the no ai path preferences are confirmed then fires the ai search preferences pixel`() = runTest {
        val selections = mapOf(
            OnboardingPreference.SEARCH_ASSIST to true,
            OnboardingPreference.HIDE_AI_GENERATED_IMAGES to false,
        )
        whenever(onboardingPreferenceCatalog.offer(any())).thenReturn(
            listOf(
                preferenceRow(OnboardingPreference.SEARCH_ASSIST, initiallyEnabled = true),
                preferenceRow(OnboardingPreference.HIDE_AI_GENERATED_IMAGES, initiallyEnabled = false),
            ),
        )
        startSegmentedAtDuckAiState()
        assertStep(NewUserOnboardingStepIds.PREFERENCE_SELECTOR)

        orchestrator.onEvent(NewUserOnboardingEvent.PreferenceSelectorConfirmed(selections))

        verify(onboardingPixelSender).fire(ONBOARDING_PREFERENCES_AI_SEARCH, OnboardingPixelAction.PreferencesClicked(selections))
    }

    @Test
    fun `when the ad blocking path preferences are confirmed then fires the ad blocking preferences pixel`() = runTest {
        val selections = mapOf(
            OnboardingPreference.BLOCK_ADS to true,
            OnboardingPreference.REJECT_OPTIONAL_COOKIES to true,
            OnboardingPreference.ACCEPT_NON_OPT_OUT_COOKIES to false,
        )
        whenever(onboardingPreferenceCatalog.offer(any())).thenReturn(
            listOf(
                preferenceRow(OnboardingPreference.BLOCK_ADS, initiallyEnabled = true),
                preferenceRow(OnboardingPreference.REJECT_OPTIONAL_COOKIES, initiallyEnabled = true),
                preferenceRow(OnboardingPreference.ACCEPT_NON_OPT_OUT_COOKIES, initiallyEnabled = false),
            ),
        )
        startSegmentedAtDownloadReason()
        orchestrator.onEvent(NewUserOnboardingEvent.DownloadReasonConfirmed(DownloadReasonSelection.BLOCK_ADS))
        orchestrator.onEvent(NewUserOnboardingEvent.ContinueClicked)
        orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
        assertStep(NewUserOnboardingStepIds.PREFERENCE_SELECTOR)

        orchestrator.onEvent(NewUserOnboardingEvent.PreferenceSelectorConfirmed(selections))

        verify(onboardingPixelSender).fire(ONBOARDING_PREFERENCES_AD_BLOCKING, OnboardingPixelAction.PreferencesClicked(selections))
    }

    @Test
    fun `when a model provider is confirmed then fires the ai model pixel with the option id`() = runTest {
        startSegmentedAtAiProviderChoice()
        assertStep(NewUserOnboardingStepIds.MODEL_PROVIDER)
        orchestrator.onEvent(NewUserOnboardingEvent.Presented)

        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(providerOptions[1]))

        verify(onboardingPixelSender).fire(ONBOARDING_PREFERENCES_AI_MODEL, OnboardingPixelAction.Shown)
        verify(onboardingPixelSender).fire(
            ONBOARDING_PREFERENCES_AI_MODEL,
            OnboardingPixelAction.SingleChoiceClicked(providerOptions[1].id),
        )
    }

    @Test
    fun `when a toggle position is confirmed then fires the ai toggle mode pixel with the option id`() = runTest {
        startSegmentedAtTogglePosition()

        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(togglePositionOptions[1]))

        verify(onboardingPixelSender).fire(
            ONBOARDING_PREFERENCES_AI_TOGGLE_MODE,
            OnboardingPixelAction.SingleChoiceClicked(togglePositionOptions[1].id),
        )
    }

    @Test
    fun `when a duck ai state is confirmed then fires the duck ai preferences pixel with the option id`() = runTest {
        whenever(onboardingPreferenceCatalog.offer(any())).thenReturn(emptyList())
        startSegmentedAtDuckAiState()
        assertStep(NewUserOnboardingStepIds.DUCK_AI_STATE)

        orchestrator.onEvent(NewUserOnboardingEvent.SingleChoiceConfirmed(duckAiStateOptions[1]))

        verify(onboardingPixelSender).fire(
            ONBOARDING_PREFERENCES_DUCK_AI,
            OnboardingPixelAction.SingleChoiceClicked(duckAiStateOptions[1].id),
        )
    }

    @Test
    fun `when new user then the next steps items experiment is enrolled once`() = runTest {
        start()

        verify(nextSteps, times(1)).enroll()
    }

    @Test
    fun `when reinstall user then the next steps items experiment is never enrolled`() = runTest {
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()

        verify(nextSteps, never()).enroll()
    }

    @Test
    fun `when privacy config is not persisted in time then the next steps items experiment is never enrolled`() = runTest {
        whenever(privacyConfigPersistedGate.awaitPersisted()).thenReturn(false)
        start()

        verify(nextSteps, never()).enroll()
    }

    @Test
    fun `when new user then the youtube shortcut experiment is enrolled once`() = runTest {
        start()

        verify(youTubeShortcutExperimentManager, times(1)).enroll()
    }

    @Test
    fun `when reinstall user then the youtube shortcut experiment is never enrolled`() = runTest {
        whenever(appBuildConfig.isAppReinstall()).thenReturn(true)
        start()

        verify(youTubeShortcutExperimentManager, never()).enroll()
    }

    @Test
    fun `when privacy config is not persisted in time then the youtube shortcut experiment is never enrolled`() = runTest {
        whenever(privacyConfigPersistedGate.awaitPersisted()).thenReturn(false)
        start()

        verify(youTubeShortcutExperimentManager, never()).enroll()
    }

    @Test
    fun `when custom ai path and new user then the next steps items experiment is enrolled once`() = runTest {
        whenever(customAiOnboardingResolver.resolve()).thenReturn(true)
        start()

        verify(nextSteps, times(1)).enroll()
    }

    // endregion

    private fun preferenceRow(
        preference: OnboardingPreference,
        initiallyEnabled: Boolean,
    ) = ContentConfig.PreferenceSelector.Row(
        preference = preference,
        iconRes = null,
        primaryText = TextConfig.Literal(preference.name),
        secondaryText = null,
        initiallyEnabled = initiallyEnabled,
    )
}
