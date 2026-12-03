package com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google

import android.content.Context
import android.view.View
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.duckduckgo.autofill.api.AutofillImportLaunchSource
import com.duckduckgo.autofill.api.AutofillImportLaunchSource.InBrowserPromo
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsResult
import com.duckduckgo.autofill.api.promotion.PasswordsImportScreenPromotionPlugin
import com.duckduckgo.autofill.impl.importing.AutofillImportRedesignFeature
import com.duckduckgo.autofill.impl.importing.CredentialImporter
import com.duckduckgo.autofill.impl.importing.CredentialImporter.ImportResult.Finished
import com.duckduckgo.autofill.impl.importing.CredentialImporter.ImportResult.InProgress
import com.duckduckgo.autofill.impl.importing.credentialtransfer.CredentialExchangePasswordImporter
import com.duckduckgo.autofill.impl.store.InternalAutofillStore
import com.duckduckgo.autofill.impl.time.TimeProvider
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.ImportPasswordsPixelSender
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.Command
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.DeterminingFirstView
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.ImportSuccess
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.Importing
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.PreImport
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewState
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.promptscoordinator.api.PromptExposureReporter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class ImportFromGooglePasswordsDialogViewModelTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule(StandardTestDispatcher())

    private val importPasswordsPixelSender: ImportPasswordsPixelSender = mock()

    private val credentialImporter: CredentialImporter = mock()
    private val autofillStore: InternalAutofillStore = mock()
    private val promptExposureReporter: PromptExposureReporter = mock()
    private val credentialExchangePasswordImporter: CredentialExchangePasswordImporter = mock()
    private val importRedesignFeature = FakeFeatureToggleFactory.create(AutofillImportRedesignFeature::class.java)
    private val appBrandDesignUpdateToggles = FakeFeatureToggleFactory.create(AppBrandDesignUpdateToggles::class.java)
    private val promotionPlugins = mutableListOf<PasswordsImportScreenPromotionPlugin>()
    private val testee = ImportFromGooglePasswordsDialogViewModel(
        credentialImporter = credentialImporter,
        dispatchers = coroutineTestRule.testDispatcherProvider,
        importPasswordsPixelSender = importPasswordsPixelSender,
        autofillStore = autofillStore,
        promptExposureReporter = promptExposureReporter,
        credentialExchangePasswordImporter = credentialExchangePasswordImporter,
        importRedesignFeature = importRedesignFeature,
        appBrandDesignUpdateToggles = appBrandDesignUpdateToggles,
        importScreenPromotionPlugins = object : PluginPoint<PasswordsImportScreenPromotionPlugin> {
            override fun getPlugins() = promotionPlugins
        },
        timeProvider = object : TimeProvider {
            override fun currentTimeMillis(): Long = NOW
        },
    )

    @Before
    fun setup() = runTest {
        whenever(credentialImporter.getImportStatus()).thenReturn(emptyFlow())
        whenever(credentialExchangePasswordImporter.isSupported()).thenReturn(false)
    }

    @Test
    fun whenInBrowserPromoShownThenPromptExposureIsReported() {
        testee.shouldShowInitialInstructionalPrompt(importSource = AutofillImportLaunchSource.InBrowserPromo)

        verify(promptExposureReporter).reportPromptShown("import_passwords_google")
    }

    @Test
    fun whenImportDialogOpenedFromAnyOtherSourceThenPromptExposureIsNotReported() {
        AutofillImportLaunchSource.entries
            .filter { it != AutofillImportLaunchSource.InBrowserPromo }
            .forEach { testee.shouldShowInitialInstructionalPrompt(importSource = it) }

        verifyNoInteractions(promptExposureReporter)
    }

    @Test
    fun whenInBrowserPromoShownThenShownCountIncrementedAndLastShownTimeRecorded() = runTest {
        whenever(autofillStore.inBrowserImportPromoShownCount).thenReturn(2)

        testee.shouldShowInitialInstructionalPrompt(importSource = InBrowserPromo)
        advanceUntilIdle()

        verify(autofillStore).inBrowserImportPromoShownCount = 3
        verify(autofillStore).inBrowserImportPromoLastShownTimestamp = NOW
    }

    @Test
    fun whenImportDialogOpenedFromAnyOtherSourceThenPromoShownCountAndLastShownTimeUnchanged() = runTest {
        AutofillImportLaunchSource.entries
            .filter { it != InBrowserPromo }
            .forEach { testee.shouldShowInitialInstructionalPrompt(importSource = it) }
        advanceUntilIdle()

        verify(autofillStore, never()).inBrowserImportPromoShownCount = any()
        verify(autofillStore, never()).inBrowserImportPromoLastShownTimestamp = anyOrNull()
    }

    @Test
    fun whenParsingErrorOnImportThenViewModeUpdatedToError() = runTest {
        testee.onImportFinished(ImportPasswordsResult.Error.Permanent, canShowPreImportDialog = true)
        testee.viewState.test {
            assertTrue(awaitItem().viewMode is ViewMode.ImportError)
        }
    }

    @Test
    fun whenSuccessfulImportThenViewModeUpdatedToInProgress() = runTest {
        configureImportInProgress()
        showPreImportPrompt()
        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        testee.viewState.test {
            awaitImportInProgress()
        }
    }

    @Test
    fun whenSuccessfulImportFlowThenImportFinishesNothingImportedThenViewModeUpdatedToResults() = runTest {
        configureImportFinished(savedCredentials = 0, numberSkipped = 0)
        showPreImportPrompt()
        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        testee.viewState.test {
            awaitImportSuccess()
        }
    }

    @Test
    fun whenSuccessfulImportFlowThenImportFinishesCredentialsImportedNoDuplicatesThenViewModeUpdatedToResults() = runTest {
        configureImportFinished(savedCredentials = 10, numberSkipped = 0)
        showPreImportPrompt()
        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        testee.viewState.test {
            val result = awaitImportSuccess()
            assertEquals(10, result.importResult.savedCredentials)
            assertEquals(0, result.importResult.numberSkipped)
        }
    }

    @Test
    fun whenSuccessfulImportFlowThenImportFinishesOnlyDuplicatesThenViewModeUpdatedToResults() = runTest {
        configureImportFinished(savedCredentials = 0, numberSkipped = 2)
        showPreImportPrompt()
        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        testee.viewState.test {
            val result = awaitImportSuccess()
            assertEquals(0, result.importResult.savedCredentials)
            assertEquals(2, result.importResult.numberSkipped)
        }
    }

    @Test
    fun whenSuccessfulImportNoUpdatesThenThenViewModeFirstInitialisedToPreImport() = runTest {
        showPreImportPrompt()
        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        testee.viewState.test {
            awaitItem().assertIsPreImport()
        }
    }

    @Test
    fun whenFirstCreatedPreImportNotRequiredThenViewModeFirstInitialisedToDeterminingView() = runTest {
        testee.viewState.test {
            awaitItem().assertIsDeterminingFirstViewToShow()
        }
    }

    @Test
    fun whenFirstCreatedPreImportRequiredThenViewModeFirstInitialisedToPreImportView() = runTest {
        showPreImportPrompt()
        testee.viewState.test {
            awaitItem().assertIsPreImport()
        }
    }

    @Test
    fun whenInBrowserPromoDismissedThenPixelSent() = runTest {
        testee.onInBrowserPromoDismissed()
        advanceUntilIdle()
        verify(importPasswordsPixelSender).onUserCancelledImportPasswordsDialog(InBrowserPromo)
    }

    @Test
    fun whenInBrowserPromoDismissedThenDeclineRecorded() = runTest {
        testee.onInBrowserPromoDismissed()
        advanceUntilIdle()
        verify(autofillStore).hasDeclinedInBrowserPasswordImportPromo = true
    }

    @Test
    fun whenCredentialExchangeSupportedThenPreImportUsesCredentialExchange() = runTest {
        whenever(credentialExchangePasswordImporter.isSupported()).thenReturn(true)
        showPreImportPrompt()
        assertTrue(testee.viewState.value.usesCredentialExchange)
    }

    @Test
    fun whenCredentialExchangeNotSupportedThenPreImportUsesWebFlow() = runTest {
        whenever(credentialExchangePasswordImporter.isSupported()).thenReturn(false)
        showPreImportPrompt()
        assertFalse(testee.viewState.value.usesCredentialExchange)
    }

    @Test
    fun whenImportClickedThenImportStarted() = runTest {
        showPreImportPrompt()

        testee.commands().test {
            testee.onImportButtonClicked()
            assertEquals(Command.StartImport(usesCredentialExchange = false), awaitItem())
        }
    }

    @Test
    fun whenImportClickedWithCredentialExchangeSupportedThenImportStartedWithCredentialExchange() = runTest {
        whenever(credentialExchangePasswordImporter.isSupported()).thenReturn(true)
        showPreImportPrompt()

        testee.commands().test {
            testee.onImportButtonClicked()
            assertEquals(Command.StartImport(usesCredentialExchange = true), awaitItem())
        }
    }

    @Test
    fun whenInitialUiDeterminedWithoutPreImportDialogAndCredentialExchangeSupportedThenImportStartedWithCredentialExchange() = runTest {
        whenever(credentialExchangePasswordImporter.isSupported()).thenReturn(true)

        testee.commands().test {
            testee.determineInitialUi(TEST_SOURCE, canShowPreImportDialog = false)
            assertEquals(Command.StartImport(usesCredentialExchange = true), awaitItem())
        }
    }

    @Test
    fun whenImportClickedTwiceDuringImportThenOnlyOneImportStarted() = runTest {
        showPreImportPrompt()

        testee.commands().test {
            testee.onImportButtonClicked()
            testee.onImportButtonClicked()
            assertEquals(Command.StartImport(usesCredentialExchange = false), awaitItem())
            expectNoEvents()
        }
    }

    @Test
    fun whenImportFinishedThenImportCanStartAgain() = runTest {
        showPreImportPrompt()

        testee.commands().test {
            testee.onImportButtonClicked()
            assertEquals(Command.StartImport(usesCredentialExchange = false), awaitItem())
            testee.onImportFinished(ImportPasswordsResult.UserCancelled, canShowPreImportDialog = true)
            testee.onImportButtonClicked()
            assertEquals(Command.StartImport(usesCredentialExchange = false), awaitItem())
        }
    }

    @Test
    fun whenImportProgressesThenCredentialExchangeChoiceKept() = runTest {
        whenever(credentialExchangePasswordImporter.isSupported()).thenReturn(true)
        configureImportInProgress()
        showPreImportPrompt()

        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        advanceUntilIdle()

        testee.viewState.value.assertIsImporting()
        assertTrue(testee.viewState.value.usesCredentialExchange)
    }

    @Test
    fun whenImportFinishedWithRedesignThenImportingKeptUntilPromoDecided() = runTest {
        val decision = CompletableDeferred<Boolean>()
        val plugin = FakePromotionPlugin { decision.await() }
        promotionPlugins += plugin
        configureImportFinished(savedCredentials = 10, numberSkipped = 2)
        showRedesignedPreImportPrompt()

        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        runCurrent()

        testee.viewState.value.assertIsImporting()
        assertEquals(listOf(PasswordsImportScreenPromotionPlugin.ImportResult(successCount = 10, skippedCount = 2)), plugin.requests)

        decision.complete(true)
        runCurrent()

        assertEquals(ImportSuccess(finished(savedCredentials = 10, numberSkipped = 2), promo = plugin), testee.viewState.value.viewMode)
    }

    @Test
    fun whenSeveralPromosEligibleThenFirstEligibleOneInSuccess() = runTest {
        val skipped = FakePromotionPlugin { false }
        val first = FakePromotionPlugin { true }
        val second = FakePromotionPlugin { true }
        promotionPlugins += listOf(skipped, first, second)
        configureImportFinished(savedCredentials = 10, numberSkipped = 0)
        showRedesignedPreImportPrompt()

        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        runCurrent()

        assertEquals(ImportSuccess(finished(savedCredentials = 10, numberSkipped = 0), promo = first), testee.viewState.value.viewMode)
        assertTrue(second.requests.isEmpty())
    }

    @Test
    fun whenNoPromoEligibleThenImportSuccessWithoutPromo() = runTest {
        promotionPlugins += FakePromotionPlugin { false }
        configureImportFinished(savedCredentials = 10, numberSkipped = 0)
        showRedesignedPreImportPrompt()

        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        runCurrent()

        assertEquals(ImportSuccess(finished(savedCredentials = 10, numberSkipped = 0), promo = null), testee.viewState.value.viewMode)
    }

    @Test
    fun whenPromoNotDecidedInTimeThenImportSuccessWithoutPromo() = runTest {
        promotionPlugins += FakePromotionPlugin { awaitCancellation() }
        configureImportFinished(savedCredentials = 10, numberSkipped = 0)
        showRedesignedPreImportPrompt()

        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        runCurrent()
        testee.viewState.value.assertIsImporting()

        advanceTimeBy(ImportFromGooglePasswordsDialogViewModel.PROMO_TIMEOUT + 1.milliseconds)

        assertEquals(ImportSuccess(finished(savedCredentials = 10, numberSkipped = 0), promo = null), testee.viewState.value.viewMode)
    }

    @Test
    fun whenImportFinishedWithoutRedesignThenPromosNotAsked() = runTest {
        val plugin = FakePromotionPlugin { true }
        promotionPlugins += plugin
        configureImportFinished(savedCredentials = 10, numberSkipped = 0)
        showPreImportPrompt()

        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        runCurrent()

        assertEquals(ImportSuccess(finished(savedCredentials = 10, numberSkipped = 0), promo = null), testee.viewState.value.viewMode)
        assertTrue(plugin.requests.isEmpty())
    }

    @Test
    fun whenInitialUiDeterminedAndRedesignEnabledThenViewStateHasRedesignEnabled() = runTest {
        importRedesignFeature.self().setRawStoredState(State(enable = true))

        testee.determineInitialUi(TEST_SOURCE, canShowPreImportDialog = true)
        advanceUntilIdle()

        assertTrue(testee.viewState.value.isRedesignEnabled)
    }

    @Test
    fun whenInitialUiDeterminedAndPictogramsEnabledThenViewStateHasPictogramsEnabled() = runTest {
        appBrandDesignUpdateToggles.pictograms().setRawStoredState(State(enable = true))

        testee.determineInitialUi(TEST_SOURCE, canShowPreImportDialog = true)
        advanceUntilIdle()

        assertTrue(testee.viewState.value.isPictogramsEnabled)
    }

    @Test
    fun whenInitialUiDeterminedAndPictogramsDisabledThenViewStateHasPictogramsDisabled() = runTest {
        appBrandDesignUpdateToggles.pictograms().setRawStoredState(State(enable = false))

        testee.determineInitialUi(TEST_SOURCE, canShowPreImportDialog = true)
        advanceUntilIdle()

        assertFalse(testee.viewState.value.isPictogramsEnabled)
    }

    @Test
    fun whenInitialUiDeterminedAndRedesignDisabledThenViewStateHasRedesignDisabled() = runTest {
        importRedesignFeature.self().setRawStoredState(State(enable = false))

        testee.determineInitialUi(TEST_SOURCE, canShowPreImportDialog = true)
        advanceUntilIdle()

        assertFalse(testee.viewState.value.isRedesignEnabled)
    }

    @Test
    fun whenInitialUiDeterminedThenRedesignResolvedBeforeFirstViewShown() = runTest {
        importRedesignFeature.self().setRawStoredState(State(enable = true))

        testee.viewState.test {
            awaitItem().assertIsDeterminingFirstViewToShow()
            testee.determineInitialUi(TEST_SOURCE, canShowPreImportDialog = true)

            val redesignResolved = awaitItem()
            assertTrue(redesignResolved.isRedesignEnabled)
            assertEquals(DeterminingFirstView, redesignResolved.viewMode)

            val firstView = awaitItem()
            assertTrue(firstView.isRedesignEnabled)
            firstView.assertIsPreImport()
        }
    }

    @Test
    fun whenInitialUiDeterminedWithPreImportDialogThenPreImportShown() = runTest {
        testee.determineInitialUi(TEST_SOURCE, canShowPreImportDialog = true)
        advanceUntilIdle()

        testee.viewState.value.assertIsPreImport()
    }

    @Test
    fun whenInitialUiDeterminedWithoutPreImportDialogThenImportStarted() = runTest {
        testee.commands().test {
            testee.determineInitialUi(TEST_SOURCE, canShowPreImportDialog = false)
            assertEquals(Command.StartImport(usesCredentialExchange = false), awaitItem())
        }
        testee.viewState.value.assertIsDeterminingFirstViewToShow()
    }

    @Test
    fun whenImportCancelledWithPreImportDialogThenDialogStays() = runTest {
        showPreImportPrompt()

        testee.onImportFinished(ImportPasswordsResult.UserCancelled, canShowPreImportDialog = true)
        advanceUntilIdle()

        testee.viewState.value.assertIsPreImport()
    }

    @Test
    fun whenImportCancelledWithoutPreImportDialogThenFlowTerminated() = runTest {
        testee.onImportFinished(ImportPasswordsResult.UserCancelled, canShowPreImportDialog = false)
        advanceUntilIdle()

        assertTrue(testee.viewState.value.viewMode is ViewMode.FlowTerminated)
    }

    @Test
    fun whenImportSucceededThenImportProgressShown() = runTest {
        configureImportInProgress()

        testee.onImportFinished(ImportPasswordsResult.Success, canShowPreImportDialog = true)
        advanceUntilIdle()

        assertTrue(testee.viewState.value.viewMode is Importing)
    }

    @Test
    fun whenImportFailedTransientlyThenErrorShown() = runTest {
        showPreImportPrompt()

        testee.onImportFinished(ImportPasswordsResult.Error.Transient, canShowPreImportDialog = true)

        assertTrue(testee.viewState.value.viewMode is ViewMode.ImportError)
    }

    @Test
    fun whenImportUnavailableThenErrorShown() = runTest {
        showPreImportPrompt()

        testee.onImportFinished(ImportPasswordsResult.Unavailable, canShowPreImportDialog = true)

        assertTrue(testee.viewState.value.viewMode is ViewMode.ImportError)
    }

    private fun TestScope.showPreImportPrompt() {
        testee.shouldShowInitialInstructionalPrompt(importSource = TEST_SOURCE)
        advanceUntilIdle()
    }

    private fun TestScope.showRedesignedPreImportPrompt() {
        importRedesignFeature.self().setRawStoredState(State(enable = true))
        testee.determineInitialUi(TEST_SOURCE, canShowPreImportDialog = true)
        advanceUntilIdle()
    }

    private fun configureImportInProgress() {
        whenever(credentialImporter.getImportStatus()).thenReturn(listOf(InProgress).asFlow())
    }

    private fun configureImportFinished(
        savedCredentials: Int,
        numberSkipped: Int,
    ) {
        whenever(credentialImporter.getImportStatus()).thenReturn(listOf(InProgress, finished(savedCredentials, numberSkipped)).asFlow())
    }

    private fun finished(
        savedCredentials: Int,
        numberSkipped: Int,
    ) = Finished(savedCredentials = savedCredentials, numberSkipped = numberSkipped, source = TEST_SOURCE)

    private class FakePromotionPlugin(private val eligible: suspend () -> Boolean) : PasswordsImportScreenPromotionPlugin {
        val requests = mutableListOf<PasswordsImportScreenPromotionPlugin.ImportResult>()

        override suspend fun isEligible(data: PasswordsImportScreenPromotionPlugin.ImportResult): Boolean {
            requests += data
            return eligible()
        }

        override fun createView(
            context: Context,
            callback: PasswordsImportScreenPromotionPlugin.Callback,
        ): View = error("the ViewModel never builds the card")
    }

    private suspend fun TurbineTestContext<ViewState>.awaitImportSuccess(): ImportSuccess {
        awaitItem().assertIsPreImport()
        awaitItem().assertIsImporting()
        return awaitItem().viewMode as ImportSuccess
    }

    private suspend fun TurbineTestContext<ViewState>.awaitImportInProgress(): Importing {
        awaitItem().assertIsPreImport()
        return awaitItem().viewMode as Importing
    }

    private fun ViewState.assertIsPreImport() {
        assertTrue(viewMode is PreImport)
    }

    private fun ViewState.assertIsImporting() {
        assertTrue(viewMode is Importing)
    }

    private fun ViewState.assertIsDeterminingFirstViewToShow() {
        assertTrue(viewMode is DeterminingFirstView)
    }

    companion object {
        private val TEST_SOURCE = AutofillImportLaunchSource.PasswordManagementEmptyState
        private const val NOW = 1_700_000_000_000L
    }
}
