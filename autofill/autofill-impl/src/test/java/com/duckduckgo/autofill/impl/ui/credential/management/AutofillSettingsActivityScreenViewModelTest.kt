/*
 * Copyright (c) 2022 DuckDuckGo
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

package com.duckduckgo.autofill.impl.ui.credential.management

import android.annotation.SuppressLint
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.autofill.api.AutofillFeature
import com.duckduckgo.autofill.api.AutofillImportLaunchSource.PasswordManagementEmptyState
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource.BrowserOverflow
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource.BrowserSnackbar
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource.DisableInSettingsPrompt
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource.InternalDevSettings
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource.NewTabShortcut
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource.SettingsActivity
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource.Sync
import com.duckduckgo.autofill.api.domain.app.LoginCredentials
import com.duckduckgo.autofill.api.email.EmailManager
import com.duckduckgo.autofill.impl.deviceauth.DELETE_ALL_PASSWORDS_REQUEST
import com.duckduckgo.autofill.impl.deviceauth.FakeAutofillAuthenticators
import com.duckduckgo.autofill.impl.deviceauth.PASSWORDS_ACCESS_REQUEST
import com.duckduckgo.autofill.impl.encoding.UrlUnicodeNormalizerImpl
import com.duckduckgo.autofill.impl.importing.capability.PasswordImportAvailability
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_COPY_PASSWORD
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_COPY_USERNAME
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_DELETE_LOGIN
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_ENABLE_AUTOFILL_TOGGLE_MANUALLY_DISABLED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_ENABLE_AUTOFILL_TOGGLE_MANUALLY_ENABLED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_MANAGEMENT_SCREEN_OPENED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_CONFIRMED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_DISMISSED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_DISPLAYED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_SITE_BREAKAGE_REPORT_AVAILABLE
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_CONFIRMED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_DISMISSED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_DISPLAYED
import com.duckduckgo.autofill.impl.reporting.AutofillBreakageReportCanShowRules
import com.duckduckgo.autofill.impl.reporting.AutofillBreakageReportSender
import com.duckduckgo.autofill.impl.reporting.AutofillSiteBreakageReportingDataStore
import com.duckduckgo.autofill.impl.store.AutofillEffectDispatcher
import com.duckduckgo.autofill.impl.store.InternalAutofillStore
import com.duckduckgo.autofill.impl.store.NeverSavedSiteRepository
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ExitCredentialMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ExitListMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ExitLockedMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.FinishWithoutAuthentication
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.OfferUserUndoMassDeletion
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowCredentialMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowDeviceUnsupportedMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowDisabledMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowListMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowLockedMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowUserPasswordCopied
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowUserUsernameCopied
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialMode.EditingExisting
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.ListModeCommand
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.ListModeCommand.LaunchDeleteAllPasswordsConfirmation
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.ListModeCommand.LaunchImportGooglePasswords
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.ListModeCommand.LaunchReportAutofillBreakageConfirmation
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialog
import com.duckduckgo.autofill.impl.ui.credential.management.searching.CredentialListFilter
import com.duckduckgo.autofill.impl.ui.credential.management.survey.AutofillSurvey
import com.duckduckgo.autofill.impl.ui.credential.management.survey.SurveyDetails
import com.duckduckgo.autofill.impl.ui.credential.management.viewing.duckaddress.DuckAddressIdentifier
import com.duckduckgo.autofill.impl.ui.credential.management.viewing.duckaddress.RealDuckAddressIdentifier
import com.duckduckgo.autofill.impl.ui.credential.repository.DuckAddressStatusRepository
import com.duckduckgo.autofill.impl.urlmatcher.AutofillDomainNameUrlMatcher
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.test.FakeDeviceAuthenticator
import com.duckduckgo.deviceauth.test.FakeDeviceAuthenticator.Call
import com.duckduckgo.deviceauth.test.FakeDeviceSecurity
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.minutes

@SuppressLint("DenyListedApi")
@RunWith(AndroidJUnit4::class)
class AutofillSettingsActivityScreenViewModelTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val autofillBreakageReportSender: AutofillBreakageReportSender = mock()
    private val mockStore: InternalAutofillStore = mock()
    private val emailManager: EmailManager = mock()
    private val duckAddressStatusRepository: DuckAddressStatusRepository = mock()
    private val clipboardInteractor: AutofillClipboardInteractor = mock()
    private val pixel: Pixel = mock()
    private val deviceSecurity = FakeDeviceSecurity()
    private val autofillAuthenticators = FakeAutofillAuthenticators()
    private val credentialListFilter: CredentialListFilter = TestFilterPassthrough()
    private val faviconManager: FaviconManager = mock()
    private val webUrlIdentifier: WebUrlIdentifier = mock()
    private val duckAddressIdentifier: DuckAddressIdentifier = RealDuckAddressIdentifier()
    private val neverSavedSiteRepository: NeverSavedSiteRepository = mock()
    private val autofillSurvey: AutofillSurvey = mock()
    private val autofillBreakageReportCanShowRules: AutofillBreakageReportCanShowRules = mock()
    private val autofillBreakageReportDataStore: AutofillSiteBreakageReportingDataStore = mock()
    private val urlMatcher = AutofillDomainNameUrlMatcher(UrlUnicodeNormalizerImpl())
    private val passwordImportAvailability: PasswordImportAvailability = mock()
    private val autofillFeature = FakeFeatureToggleFactory.create(AutofillFeature::class.java)
    private val autofillEffectDispatcher: AutofillEffectDispatcher = mock()

    private val testee by lazy {
        AutofillPasswordsManagementViewModel(
            autofillStore = mockStore,
            clipboardInteractor = clipboardInteractor,
            deviceSecurity = deviceSecurity,
            autofillAuthenticators = autofillAuthenticators,
            pixel = pixel,
            dispatchers = coroutineTestRule.testDispatcherProvider,
            credentialListFilter = credentialListFilter,
            faviconManager = faviconManager,
            webUrlIdentifier = webUrlIdentifier,
            duckAddressStatusRepository = duckAddressStatusRepository,
            emailManager = emailManager,
            duckAddressIdentifier = duckAddressIdentifier,
            syncEngine = mock(),
            neverSavedSiteRepository = neverSavedSiteRepository,
            urlMatcher = urlMatcher,
            autofillBreakageReportSender = autofillBreakageReportSender,
            autofillBreakageReportDataStore = autofillBreakageReportDataStore,
            autofillBreakageReportCanShowRules = autofillBreakageReportCanShowRules,
            passwordImportAvailability = passwordImportAvailability,
            autofillFeature = autofillFeature,
            autofillEffectDispatcher = autofillEffectDispatcher,
        )
    }

    private val passwordsAuthenticator: FakeDeviceAuthenticator get() = testee.passwordsAuthenticator as FakeDeviceAuthenticator

    @Before
    fun setup() {
        whenever(webUrlIdentifier.isLikelyAUrl(anyOrNull())).thenReturn(true)

        runTest {
            whenever(mockStore.getAllCredentials()).thenReturn(emptyFlow())
            whenever(mockStore.getCredentialCount()).thenReturn(flowOf(Result.success(0)))
            whenever(neverSavedSiteRepository.neverSaveListCount()).thenReturn(emptyFlow())
            whenever(passwordImportAvailability.canImport()).thenReturn(true)
            whenever(autofillEffectDispatcher.effects).thenReturn(MutableSharedFlow())
            autofillFeature.self().setRawStoredState(State(enable = true))
            autofillFeature.canImportFromGooglePasswordManager().setRawStoredState(State(enable = true))
            autofillFeature.settingsScreen().setRawStoredState(State(enable = true))
        }
    }

    @Test
    fun whenViewCreatedThenDoesNotShowToggle() = runTest {
        testee.onViewCreated()
        testee.viewState.test {
            assertFalse(this.awaitItem().showAutofillEnabledToggle)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSettingsScreenDisabledThenViewStateShowsToggle() = runTest {
        autofillFeature.settingsScreen().setRawStoredState(State(enable = false))
        testee.onViewCreated()
        testee.viewState.test {
            assertTrue(this.awaitItem().showAutofillEnabledToggle)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenListModeThenDoesNotShowToggle() = runTest {
        testee.onInitialiseListMode()
        testee.viewState.test {
            assertFalse(this.awaitItem().showAutofillEnabledToggle)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSettingsScreenDisabledThenListModeShowsToggle() = runTest {
        autofillFeature.settingsScreen().setRawStoredState(State(enable = false))
        testee.onInitialiseListMode()
        testee.viewState.test {
            assertTrue(this.awaitItem().showAutofillEnabledToggle)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserEnablesAutofillThenViewStateUpdatedToReflectChange() = runTest {
        testee.onEnableAutofill()
        testee.viewState.test {
            assertTrue(this.awaitItem().autofillEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserDisablesAutofillThenViewStateUpdatedToReflectChange() = runTest {
        testee.onDisableAutofill(aAutofillSettingsLaunchSource())
        testee.viewState.test {
            assertFalse(this.awaitItem().autofillEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserEnablesAutofillThenCorrectPixelFired() {
        testee.onEnableAutofill()
        verify(pixel).fire(AUTOFILL_ENABLE_AUTOFILL_TOGGLE_MANUALLY_ENABLED)
    }

    @Test
    fun whenUserDisablesAutofillThenCorrectPixelFired() {
        testee.onDisableAutofill(aAutofillSettingsLaunchSource())
        verify(pixel).fire(eq(AUTOFILL_ENABLE_AUTOFILL_TOGGLE_MANUALLY_DISABLED), any(), any(), eq(Count))
    }

    @Test
    fun whenUserCopiesPasswordThenCommandIssuedToShowChange() = runTest {
        testee.onCopyPassword("hello")

        verify(clipboardInteractor).copyToClipboard("hello", isSensitive = true)
        testee.commands.test {
            awaitItem().first().assertCommandType(ShowUserPasswordCopied::class)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserCopiesPasswordPixelSent() = runTest {
        testee.onCopyPassword("hello")
        verify(pixel).fire(AUTOFILL_COPY_PASSWORD)
    }

    @Test
    fun whenUserCopiesUsernameThenCommandIssuedToShowChange() = runTest {
        testee.onCopyUsername("username")

        verify(clipboardInteractor).copyToClipboard("username", isSensitive = false)
        testee.commands.test {
            awaitItem().first().assertCommandType(ShowUserUsernameCopied::class)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserCopiesUsernameThenPixelSent() = runTest {
        testee.onCopyUsername("username")
        verify(pixel).fire(AUTOFILL_COPY_USERNAME)
    }

    @Test
    fun whenUserDeletesViewedCredentialsThenStoreDeletionCalled() = runTest {
        val credentials = someCredentials()
        testee.onDeleteCredentials(credentials)
        verify(mockStore).deleteCredentials(credentials.id!!)
    }

    @Test
    fun whenUserDeletesViewedCredentialsThenPixelSent() = runTest {
        val credentials = someCredentials()
        testee.onDeleteCredentials(credentials)
        verify(pixel).fire(AUTOFILL_DELETE_LOGIN)
    }

    @Test
    fun whenUserDeletesViewedCredentialsLaunchedDirectlyThenCredentialsDeleted() = runTest {
        val credentials = someCredentials()
        testee.onViewCredentials(credentials)
        testee.onDeleteCredentials(credentials)
        verify(mockStore).deleteCredentials(credentials.id!!)
    }

    @Test
    fun whenOnViewCredentialsCalledFromListThenShowCredentialViewingMode() = runTest {
        val credentials = someCredentials()
        testee.onViewCredentials(credentials)

        testee.commands.test {
            assertEquals(ShowCredentialMode, awaitItem().first())
            cancelAndIgnoreRemainingEvents()
        }
        testee.viewState.test {
            assertEquals(CredentialMode.Viewing(credentials, showLinkButton = true), this.awaitItem().credentialMode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnViewCredentialsCalledFirstThenShowCredentialViewingMode() = runTest {
        val credentials = someCredentials()
        testee.onViewCredentials(credentials)

        testee.commands.test {
            assertEquals(ShowCredentialMode, awaitItem().first())
            cancelAndIgnoreRemainingEvents()
        }
        testee.viewState.test {
            assertEquals(CredentialMode.Viewing(credentials, showLinkButton = true), this.awaitItem().credentialMode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnViewCredentialsCalledWithWebsiteThenShowLinkButton() = runTest {
        whenever(webUrlIdentifier.isLikelyAUrl(anyOrNull())).thenReturn(true)
        val credentials = someCredentials()
        testee.onViewCredentials(credentials)

        testee.commands.test {
            assertEquals(ShowCredentialMode, awaitItem().first())
            cancelAndIgnoreRemainingEvents()
        }
        testee.viewState.test {
            assertEquals(CredentialMode.Viewing(credentials, showLinkButton = true), this.awaitItem().credentialMode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnViewCredentialsCalledWithoutValidWebsiteThenHideLinkButton() = runTest {
        whenever(webUrlIdentifier.isLikelyAUrl(anyOrNull())).thenReturn(false)
        val credentials = someCredentials()
        testee.onViewCredentials(credentials)

        testee.commands.test {
            assertEquals(ShowCredentialMode, awaitItem().first())
            cancelAndIgnoreRemainingEvents()
        }
        testee.viewState.test {
            assertEquals(CredentialMode.Viewing(credentials, showLinkButton = false), this.awaitItem().credentialMode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnEditCredentialsCalledThenShowCredentialEditingMode() = runTest {
        val credentials = someCredentials()
        testee.onViewCredentials(credentials)
        testee.onEditCurrentCredentials()

        testee.viewState.test {
            assertEquals(
                EditingExisting(credentials, startedCredentialModeWithEdit = false, hasPopulatedFields = true),
                this.awaitItem().credentialMode,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnEditCredentialsCalledDirectlyThenShowCredentialEditingMode() = runTest {
        val credentials = someCredentials()
        testee.onEditCredentials(credentials)

        testee.viewState.test {
            assertEquals(
                EditingExisting(credentials, startedCredentialModeWithEdit = true, hasPopulatedFields = false),
                this.awaitItem().credentialMode,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnEditCredentialsCalledNotFromViewThenShowCredentialEditingMode() = runTest {
        val credentials = someCredentials()

        testee.onEditCredentials(credentials)

        testee.commands.test {
            assertEquals(
                ShowCredentialMode,
                this.awaitItem().first(),
            )
            cancelAndIgnoreRemainingEvents()
        }

        testee.viewState.test {
            assertEquals(
                EditingExisting(credentials, startedCredentialModeWithEdit = true, hasPopulatedFields = false),
                this.awaitItem().credentialMode,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnCredentialEditModePopulatedThenViewStateUpdated() = runTest {
        val credentials = someCredentials()

        testee.onEditCredentials(credentials)
        testee.onCredentialEditModePopulated()

        testee.viewState.test {
            assertEquals(
                EditingExisting(credentials, startedCredentialModeWithEdit = true, hasPopulatedFields = true),
                this.awaitItem().credentialMode,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLockCalledThenShowLockedMode() = runTest {
        testee.lock()

        testee.commands.test {
            awaitItem().first().assertCommandType(ShowLockedMode::class)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLockModeCalledMOreThanOnceThenShowLockedModeOnlyOnce() = runTest {
        testee.lock()

        testee.commands.test {
            val count = awaitItem().filter { it == ShowLockedMode }.size
            assertEquals(1, count)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUnlockCalledThenExitLockedMode() = runTest {
        testee.unlock()

        testee.commands.test {
            val commands = this.awaitItem()
            assertTrue(commands.contains(ExitLockedMode))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDisableCalledThenShowDisabledMode() = runTest {
        testee.disabled()

        testee.commands.test {
            assertEquals(
                listOf(
                    ExitListMode,
                    ExitCredentialMode,
                    ExitLockedMode,
                    ShowDisabledMode,
                ),
                this.expectMostRecentItem().toList(),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSaveNewCredentialsThenPixelSent() = runTest {
        testee.onCreateNewCredentials()
        val credentials = someCredentials()
        testee.saveOrUpdateCredentials(credentials)
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_MANUALLY_SAVE_CREDENTIAL)
    }

    @Test
    fun whenUpdateCredentialsCalledThenUpdateAutofillStore() = runTest {
        val credentials = someCredentials()
        testee.onEditCredentials(credentials)

        val updatedCredentials = credentials.copy(username = "helloworld123")
        whenever(mockStore.updateCredentials(credentials)).thenReturn(updatedCredentials)
        testee.saveOrUpdateCredentials(updatedCredentials)

        verify(mockStore).updateCredentials(updatedCredentials)
    }

    @Test
    fun whenUpdateCredentialsCalledThenUpdatePixelSent() = runTest {
        val credentials = someCredentials()
        testee.onEditCredentials(credentials)

        val updatedCredentials = credentials.copy(username = "helloworld123")
        whenever(mockStore.updateCredentials(credentials)).thenReturn(updatedCredentials)
        testee.saveOrUpdateCredentials(updatedCredentials)

        verify(pixel).fire(AutofillPixelNames.AUTOFILL_MANUALLY_UPDATE_CREDENTIAL)
    }

    @Test
    fun whenUpdateCredentialsCalledFromManualCreationThenSaveAutofillStore() = runTest {
        val credentials = someCredentials()
        testee.onCreateNewCredentials()
        testee.saveOrUpdateCredentials(credentials)
        verify(mockStore).saveCredentials(any(), eq(credentials))
    }

    @Test
    fun whenOnExitEditModeThenUpdateCredentialModeStateToViewing() = runTest {
        val credentials = someCredentials()
        testee.onViewCredentials(credentials)
        testee.onEditCurrentCredentials()

        testee.onCancelEditMode()

        testee.viewState.test {
            assertEquals(CredentialMode.Viewing(credentials, showLinkButton = true), this.awaitItem().credentialMode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnExitEditModeButNotFromViewThenExitCredentialMode() = runTest {
        val credentials = someCredentials()
        testee.onEditCredentials(credentials)

        testee.onCancelEditMode()

        testee.commands.test {
            awaitItem().last().assertCommandType(ExitCredentialMode::class)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnExitCredentialModeThenExitCredentialMode() = runTest {
        testee.onExitCredentialMode()

        testee.commands.test {
            awaitItem().first().assertCommandType(ExitCredentialMode::class)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLockingAndUnlockingPreviousViewStateRestoredIfWasListMode() = runTest {
        testee.onInitialiseListMode()
        testee.lock()
        testee.unlock()

        testee.viewState.test {
            assertEquals(CredentialMode.ListMode, this.awaitItem().credentialMode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLockingAndUnlockingPreviousViewStateRestoredIfWasCredentialViewingMode() = runTest {
        testee.onViewCredentials(someCredentials())
        testee.lock()
        testee.unlock()

        testee.viewState.test {
            assertTrue(this.awaitItem().credentialMode is CredentialMode.Viewing)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenInEditModeAndChangedToDisabledThenUpdateNotInCredentialModeAndShowDisabledMode() = runTest {
        testee.onEditCredentials(someCredentials())
        testee.disabled()

        testee.commands.test {
            val commands = expectMostRecentItem().toList()
            assertTrue(commands[1] is ExitListMode)
            assertTrue(commands[2] is ExitCredentialMode)
            assertTrue(commands[3] is ExitLockedMode)
            assertTrue(commands[4] is ShowDisabledMode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenAllowSaveInEditModeSetToFalseThenUpdateViewStateToEditingSaveableFalse() = runTest {
        val credentials = someCredentials()
        testee.onViewCredentials(credentials)
        testee.onEditCurrentCredentials()

        testee.allowSaveInEditMode(false)

        testee.viewState.test {
            val finalResult = this.expectMostRecentItem()
            assertEquals(
                EditingExisting(credentials, saveable = false, startedCredentialModeWithEdit = false, hasPopulatedFields = true),
                finalResult.credentialMode,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLaunchDeviceAuthWithDeviceUnsupportedThenEmitUnsupportedModeCommand() = runTest {
        configureDeviceToBeUnsupported()
        testee.launchDeviceAuth()

        testee.commands.test {
            assertEquals(
                listOf(
                    ExitListMode,
                    ExitCredentialMode,
                    ExitLockedMode,
                    ShowDeviceUnsupportedMode,
                ),
                this.expectMostRecentItem().toList(),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLaunchDeviceAuthAndUserVerifiesThenAuthenticatesForPasswordsAndUnlocks() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        testee.launchDeviceAuth()

        assertEquals(listOf(Call(PASSWORDS_ACCESS_REQUEST, required = false)), passwordsAuthenticator.calls)
        testee.commands.test {
            val commands = awaitItem()
            assertEquals(ShowLockedMode, commands.first())
            assertTrue(commands.contains(ExitLockedMode))
            assertFalse(commands.contains(FinishWithoutAuthentication))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLaunchDeviceAuthAndUserCancelsThenFinishWithoutUnlocking() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        passwordsAuthenticator.response = Response.Canceled.ByUser
        testee.launchDeviceAuth()

        testee.commands.test {
            assertEquals(listOf(ShowLockedMode, FinishWithoutAuthentication), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLaunchDeviceAuthAndAuthenticationFailsThenFinishWithoutUnlocking() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        passwordsAuthenticator.response = Response.Failed(FailureReason.Lockout, "error")
        testee.launchDeviceAuth()

        testee.commands.test {
            assertEquals(listOf(ShowLockedMode, FinishWithoutAuthentication), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLaunchDeviceAuthWhileAPromptIsShowingThenDoesNotPromptAgain() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        passwordsAuthenticator.holdResponse()
        testee.launchDeviceAuth()
        testee.launchDeviceAuth()

        assertEquals(1, passwordsAuthenticator.calls.size)
        passwordsAuthenticator.releaseResponse()
    }

    @Test
    fun whenLaunchDeviceAuthAgainWithoutLockingThenDoesNotAuthenticateAgain() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        testee.launchDeviceAuth()
        testee.launchDeviceAuth()

        assertEquals(listOf(Call(PASSWORDS_ACCESS_REQUEST, required = false)), passwordsAuthenticator.calls)
    }

    @Test
    fun whenLaunchDeviceAuthAfterLockThenAuthenticatesAgain() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        testee.launchDeviceAuth()
        testee.lock()
        testee.launchDeviceAuth()

        assertEquals(2, passwordsAuthenticator.calls.size)
        testee.commands.test {
            assertEquals(ExitLockedMode, awaitItem().last())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLaunchDeviceAuthWithNoSavedCredentialsThenIsUnlockedAndAuthNotLaunched() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(0)
        testee.launchDeviceAuth()

        testee.commands.test {
            val commands = this.awaitItem()
            assertTrue(commands.contains(ExitLockedMode))
            assertTrue(passwordsAuthenticator.calls.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLaunchDeviceAuthDuringImportThenIsUnlockedAndAuthNotLaunched() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        testee.onImportStarted()
        testee.launchDeviceAuth()

        testee.commands.test {
            val commands = this.awaitItem()
            assertTrue(commands.contains(ExitLockedMode))
            assertTrue(passwordsAuthenticator.calls.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLaunchDeviceAuthDuringImportButNoValidAuthThenDisabledShown() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(false)
        testee.onImportStarted()
        testee.launchDeviceAuth()

        testee.commands.test {
            val commands = this.awaitItem()
            assertTrue(commands.contains(ShowDisabledMode))
            assertTrue(passwordsAuthenticator.calls.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenImportStartedThenPasswordsAuthenticationSuppressedUntilFirstPauseAfterItFinishes() = runTest {
        testee.onImportStarted()
        assertTrue(passwordsAuthenticator.isSuppressed)

        testee.onScreenPaused()
        assertTrue(passwordsAuthenticator.isSuppressed)

        testee.onImportFinished()
        assertTrue(passwordsAuthenticator.isSuppressed)

        testee.onScreenPaused()
        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenRecreatedScreenStartsAndForwardsImportFinishedThenItUnlocksWithoutPromptUntilItsNextPause() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        testee.onImportStarted()

        testee.launchDeviceAuth()
        testee.onImportFinished()
        assertTrue(passwordsAuthenticator.calls.isEmpty())
        assertTrue(testee.commands.value.contains(ExitLockedMode))

        testee.onScreenPaused()
        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenPromotionTripIsAwayThenCheckOnReturnUnlocksWithoutPromptAndNextCheckPrompts() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        val returned = CompletableDeferred<Unit>()
        val trip = launch(start = CoroutineStart.UNDISPATCHED) {
            testee.withSuppressedAuth(MAX_AUTH_SUPPRESSION, { returned.await() }, isChangingConfigurations = { false })
        }
        assertTrue(passwordsAuthenticator.isSuppressed)

        testee.launchDeviceAuth()
        assertTrue(passwordsAuthenticator.calls.isEmpty())
        assertTrue(testee.commands.value.contains(ExitLockedMode))
        assertFalse(passwordsAuthenticator.isSuppressed)

        returned.complete(Unit)
        trip.join()
        testee.lock()
        testee.launchDeviceAuth()
        assertEquals(listOf(Call(PASSWORDS_ACCESS_REQUEST, required = false)), passwordsAuthenticator.calls)
    }

    @Test
    fun whenPromotionTripIsCanceledByConfigurationChangeThenRecreatedScreenCheckIsSuppressed() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        val trip = launch(start = CoroutineStart.UNDISPATCHED) {
            testee.withSuppressedAuth(MAX_AUTH_SUPPRESSION, { awaitCancellation() }, isChangingConfigurations = { true })
        }

        trip.cancelAndJoin()
        assertTrue(passwordsAuthenticator.isSuppressed)

        testee.launchDeviceAuth()
        assertTrue(passwordsAuthenticator.calls.isEmpty())
        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenPromotionTripIsCanceledOtherwiseThenSuppressionEnds() = runTest {
        val trip = launch(start = CoroutineStart.UNDISPATCHED) {
            testee.withSuppressedAuth(MAX_AUTH_SUPPRESSION, { awaitCancellation() }, isChangingConfigurations = { false })
        }

        trip.cancelAndJoin()

        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenPromotionTripOutlastsItsMaxDurationThenCheckOnReturnPrompts() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)
        val trip = launch(start = CoroutineStart.UNDISPATCHED) {
            testee.withSuppressedAuth(1.minutes, { awaitCancellation() }, isChangingConfigurations = { true })
        }

        coroutineTestRule.testDispatcher.scheduler.advanceTimeBy(2.minutes)
        testee.launchDeviceAuth()

        assertEquals(listOf(Call(PASSWORDS_ACCESS_REQUEST, required = false)), passwordsAuthenticator.calls)
        trip.cancel()
    }

    @Test
    fun whenPromotionTripReturnsWithoutCheckThenSuppressionEndsOnPause() = runTest {
        testee.withSuppressedAuth(MAX_AUTH_SUPPRESSION, {}, isChangingConfigurations = { false })
        assertTrue(passwordsAuthenticator.isSuppressed)

        testee.onScreenPaused()

        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenPromotionTripIsAwayAndNoSavedCredentialsThenSuppressionEndsOnReturn() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(0)
        val trip = launch(start = CoroutineStart.UNDISPATCHED) {
            testee.withSuppressedAuth(MAX_AUTH_SUPPRESSION, { awaitCancellation() }, isChangingConfigurations = { true })
        }

        testee.launchDeviceAuth()

        assertFalse(passwordsAuthenticator.isSuppressed)
        trip.cancel()
    }

    @Test
    fun whenPromotionTripIsAwayThenImportSuppressionIsUnaffected() = runTest {
        testee.onImportStarted()
        val trip = launch(start = CoroutineStart.UNDISPATCHED) {
            testee.withSuppressedAuth(MAX_AUTH_SUPPRESSION, { awaitCancellation() }, isChangingConfigurations = { true })
        }
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(true)
        configureStoreToHaveThisManyCredentialsStored(1)

        testee.launchDeviceAuth()

        assertTrue(passwordsAuthenticator.isSuppressed)
        trip.cancel()
    }

    @Test
    fun whenAnotherImportStartsThenOnlyItsSuppressionRemains() = runTest {
        testee.onImportStarted()
        testee.onImportStarted()
        testee.onImportFinished()

        testee.onScreenPaused()

        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenImportFinishedWithoutStartingThenNothingSuppressed() = runTest {
        testee.onImportFinished()
        testee.onScreenPaused()
        testee.onImportStarted()

        testee.onScreenPaused()

        assertTrue(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenViewModelEndsDuringImportThenSuppressionEnds() = runTest {
        testee.onImportStarted()

        testee.viewModelScope.cancel()

        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenDeleteAllConfirmedDuringImportThenStillPromptsAndNothingDeletedOnCancel() = runTest {
        testee.onImportStarted()
        passwordsAuthenticator.response = Response.Canceled.ByUser

        testee.onDeleteAllPasswordsConfirmed()

        assertEquals(listOf(Call(DELETE_ALL_PASSWORDS_REQUEST, required = true)), passwordsAuthenticator.calls)
        verify(mockStore, never()).deleteAllCredentials()
    }

    @Test
    fun whenPasswordsImportDialogReportsAnImportThenPasswordsAuthenticationSuppressedUntilNextPauseAfterIt() = runTest {
        val passwordsScreen = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        ImportFromGooglePasswordsDialog.listenForImports(
            fragmentManager = passwordsScreen.supportFragmentManager,
            owner = passwordsScreen,
            onImportStarted = testee::onImportStarted,
            onImportFinished = testee::onImportFinished,
        )
        var suppressedWhileImporting = false

        ImportFromGooglePasswordsDialog.reportImport(passwordsScreen.supportFragmentManager) {
            suppressedWhileImporting = passwordsAuthenticator.isSuppressed
        }

        assertTrue(suppressedWhileImporting)
        assertTrue(passwordsAuthenticator.isSuppressed)
        testee.onScreenPaused()
        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenPasswordsImportDialogReportsAFailedImportThenSuppressionStillEndsAtNextPause() = runTest {
        val passwordsScreen = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        ImportFromGooglePasswordsDialog.listenForImports(
            fragmentManager = passwordsScreen.supportFragmentManager,
            owner = passwordsScreen,
            onImportStarted = testee::onImportStarted,
            onImportFinished = testee::onImportFinished,
        )

        runCatching { ImportFromGooglePasswordsDialog.reportImport(passwordsScreen.supportFragmentManager) { error("import failed") } }

        testee.onScreenPaused()
        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenImportFinishedIsReportedToRecreatedScreenThenSuppressionEndsAtNextPause() = runTest {
        val passwordsScreen = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        ImportFromGooglePasswordsDialog.listenForImports(
            fragmentManager = passwordsScreen.get().supportFragmentManager,
            owner = passwordsScreen.get(),
            onImportStarted = testee::onImportStarted,
            onImportFinished = testee::onImportFinished,
        )
        val oldFragmentManager = passwordsScreen.get().supportFragmentManager
        val import = launch { ImportFromGooglePasswordsDialog.reportImport(oldFragmentManager) { awaitCancellation() } }
        runCurrent()

        passwordsScreen.recreate()
        import.cancelAndJoin()
        ImportFromGooglePasswordsDialog.reportImportFinished(passwordsScreen.get().supportFragmentManager)
        ImportFromGooglePasswordsDialog.listenForImports(
            fragmentManager = passwordsScreen.get().supportFragmentManager,
            owner = passwordsScreen.get(),
            onImportStarted = testee::onImportStarted,
            onImportFinished = testee::onImportFinished,
        )

        assertTrue(passwordsAuthenticator.isSuppressed)
        testee.onScreenPaused()
        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenImportDialogReportsAnImportWithNoPasswordsListenerThenImportRunsAndNothingSuppressed() = runTest {
        val settingsScreen = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        var imported = false

        ImportFromGooglePasswordsDialog.reportImport(settingsScreen.supportFragmentManager) {
            imported = true
            assertFalse(passwordsAuthenticator.isSuppressed)
        }

        assertTrue(imported)
        assertFalse(passwordsAuthenticator.isSuppressed)
    }

    @Test
    fun whenLaunchDeviceAuthWithNoValidAuthThenDisabledShown() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(false)
        testee.launchDeviceAuth()

        testee.commands.test {
            val commands = this.awaitItem()
            assertTrue(commands.contains(ExitLockedMode))
            assertTrue(passwordsAuthenticator.calls.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLaunchDeviceAuthWithNoValidAuthenticationThenShowDisabledViewAndAuthNotLaunched() = runTest {
        configureDeviceToBeSupported()
        configureDeviceToHaveValidAuthentication(false)
        testee.launchDeviceAuth()
        testee.commands.test {
            val commands = awaitItem()
            assertTrue(commands.contains(ShowDisabledMode))
            assertTrue(passwordsAuthenticator.calls.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenObserveCredentialsCalledWithAutofillDisabledThenAutofillEnabledStateIsReturned() = runTest {
        whenever(mockStore.autofillEnabled).thenReturn(false)
        configureDeviceToHaveValidAuthentication(true)

        testee.onViewCreated()
        testee.viewState.test {
            assertEquals(false, this.awaitItem().autofillEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenObserveCredentialsCalledWithAutofillEnabledThenAutofillEnabledStateIsReturned() = runTest {
        whenever(mockStore.autofillEnabled).thenReturn(true)
        configureDeviceToHaveValidAuthentication(true)

        testee.onViewCreated()
        testee.viewState.test {
            assertEquals(true, this.awaitItem().autofillEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSearchQueryChangesEmptyThenShouldShowEnableToggleIfSettingsScreenDisabled() = runTest {
        autofillFeature.settingsScreen().setRawStoredState(State(enable = false))
        testee.onSearchQueryChanged("")

        testee.onViewCreated()
        testee.viewState.test {
            assertEquals(true, this.awaitItem().showAutofillEnabledToggle)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSearchQueryChangesNonEmptyThenShouldNotShowEnableToggle() = runTest {
        testee.onSearchQueryChanged("foo")

        testee.onViewCreated()
        testee.viewState.test {
            assertEquals(false, this.awaitItem().showAutofillEnabledToggle)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenScreenLaunchedFromSnackbarThenCorrectLaunchPixelsSent() {
        testee.sendLaunchPixel(BrowserSnackbar)
        val expectedParams = mapOf("source" to "browser_snackbar", "has_credentials_saved" to "0")
        verify(pixel).fire(eq(AUTOFILL_MANAGEMENT_SCREEN_OPENED), eq(expectedParams), any(), eq(Count))
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenScreenLaunchedFromBrowserThenCorrectLaunchPixelsSent() {
        testee.sendLaunchPixel(BrowserOverflow)
        val expectedParams = mapOf("source" to "overflow_menu", "has_credentials_saved" to "0")
        verify(pixel).fire(eq(AUTOFILL_MANAGEMENT_SCREEN_OPENED), eq(expectedParams), any(), eq(Count))
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenScreenLaunchedFromSyncThenCorrectLaunchPixelsSent() {
        testee.sendLaunchPixel(Sync)
        val expectedParams = mapOf("source" to "sync", "has_credentials_saved" to "0")
        verify(pixel).fire(eq(AUTOFILL_MANAGEMENT_SCREEN_OPENED), eq(expectedParams), any(), eq(Count))
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenScreenLaunchedFromDisablePromptThenCorrectLaunchPixelsSent() {
        testee.sendLaunchPixel(DisableInSettingsPrompt)
        val expectedParams = mapOf("source" to "save_login_disable_prompt", "has_credentials_saved" to "0")
        verify(pixel).fire(eq(AUTOFILL_MANAGEMENT_SCREEN_OPENED), eq(expectedParams), any(), eq(Count))
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenScreenLaunchedFromNewTabShortcutThenCorrectLaunchPixelsSent() {
        testee.sendLaunchPixel(NewTabShortcut)
        val expectedParams = mapOf("source" to "new_tab_page_shortcut", "has_credentials_saved" to "0")
        verify(pixel).fire(eq(AUTOFILL_MANAGEMENT_SCREEN_OPENED), eq(expectedParams), any(), eq(Count))
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenScreenLaunchedFromSettingsActivityThenCorrectLaunchPixelsSent() {
        testee.sendLaunchPixel(SettingsActivity)
        val expectedParams = mapOf("source" to "settings", "has_credentials_saved" to "0")
        verify(pixel).fire(eq(AUTOFILL_MANAGEMENT_SCREEN_OPENED), eq(expectedParams), any(), eq(Count))
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenScreenLaunchedFromInternalDevSettingsActivityThenCorrectLaunchPixelsSent() {
        testee.sendLaunchPixel(InternalDevSettings)
        val expectedParams = mapOf("source" to "internal_dev_settings", "has_credentials_saved" to "0")
        verify(pixel).fire(eq(AUTOFILL_MANAGEMENT_SCREEN_OPENED), eq(expectedParams), any(), eq(Count))
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when screen launched from settings activity and one credential saved then correct launch pixels sent`() = runTest {
        whenever(mockStore.getCredentialCount()).thenReturn(flowOf(Result.success(1)))

        testee.sendLaunchPixel(SettingsActivity)
        val expectedParams = mapOf("source" to "settings", "has_credentials_saved" to "1")
        verify(pixel).fire(eq(AUTOFILL_MANAGEMENT_SCREEN_OPENED), eq(expectedParams), any(), eq(Count))
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when screen launched from browser menu and multiple credentials saved then correct launch pixels sent`() = runTest {
        whenever(mockStore.getCredentialCount()).thenReturn(flowOf(Result.success(7)))

        testee.sendLaunchPixel(BrowserOverflow)
        val expectedParams = mapOf("source" to "overflow_menu", "has_credentials_saved" to "1")
        verify(pixel).fire(eq(AUTOFILL_MANAGEMENT_SCREEN_OPENED), eq(expectedParams), any(), eq(Count))
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
        verify(pixel).fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenUserFirstChoosesToResetNeverSavedSiteListThenCorrectPixelFired() = runTest {
        testee.onResetNeverSavedSitesInitialSelection()
        verify(pixel).fire(AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_DISPLAYED)
    }

    @Test
    fun whenUserConfirmsTheyWantToResetNeverSavedSiteListThenRepositoryCleared() = runTest {
        testee.onUserConfirmationToClearNeverSavedSites()
        verify(neverSavedSiteRepository).clearNeverSaveList()
    }

    @Test
    fun whenUserConfirmsTheyWantToResetNeverSavedSiteListThenCorrectPixelFired() = runTest {
        testee.onUserConfirmationToClearNeverSavedSites()
        verify(pixel).fire(AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_CONFIRMED)
    }

    @Test
    fun whenUserDismissesPromptToResetNeverSavedSiteListThenCorrectPixelFired() = runTest {
        testee.onUserCancelledFromClearNeverSavedSitesPrompt()
        verify(pixel).fire(AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_DISMISSED)
    }

    @Test
    fun whenDeleteAllFirstCalledWithNoSavedLoginsThenNoCommandSentToShowConfirmationDialog() = runTest {
        configureStoreToHaveThisManyCredentialsStored(0)
        testee.onViewCreated()
        testee.onDeleteAllPasswordsInitialSelection()
        testee.commandsListView.test {
            awaitItem().verifyDoesNotHaveCommandToShowDeleteAllConfirmation()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDeleteAllFirstCalledWithOneSavedLoginThenCommandSentToShowConfirmationDialog() = runTest {
        configureStoreToHaveThisManyCredentialsStored(1)
        testee.onViewCreated()
        testee.onDeleteAllPasswordsInitialSelection()
        testee.commandsListView.test {
            awaitItem().verifyHasCommandToShowDeleteAllConfirmation(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDeleteAllPasswordsConfirmedThenRequiresAFreshVerification() = runTest {
        whenever(mockStore.deleteAllCredentials()).thenReturn(emptyList())
        testee.onDeleteAllPasswordsConfirmed()

        assertEquals(listOf(Call(DELETE_ALL_PASSWORDS_REQUEST, required = true)), passwordsAuthenticator.calls)
    }

    @Test
    fun whenDeleteAllPasswordsConfirmedButNoPasswordsSavedThenDoesNotIssueCommandToShowUndoSnackbar() = runTest {
        whenever(mockStore.deleteAllCredentials()).thenReturn(emptyList())
        testee.onDeleteAllPasswordsConfirmed()
        testee.commands.test {
            awaitItem().verifyDoesNotHaveCommandToShowUndoDeletionSnackbar()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenAuthenticationCanceledToMassDeletePasswordsThenNothingDeleted() = runTest {
        passwordsAuthenticator.response = Response.Canceled.ByUser
        testee.onDeleteAllPasswordsConfirmed()
        verify(mockStore, never()).deleteAllCredentials()
    }

    @Test
    fun whenAuthenticationSucceedsToMassDeletePasswordsThenDoesIssueCommandToShowUndoSnackbar() = runTest {
        whenever(mockStore.deleteAllCredentials()).thenReturn(listOf(someCredentials()))
        testee.onDeleteAllPasswordsConfirmed()
        testee.commands.test {
            awaitItem().verifyDoesHaveCommandToShowUndoDeletionSnackbar(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenAuthenticationSucceedsToMassDeletePasswordsThenPixelSent() = runTest {
        whenever(mockStore.deleteAllCredentials()).thenReturn(listOf(someCredentials()))
        testee.onDeleteAllPasswordsConfirmed()
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_DELETE_ALL_LOGINS)
    }

    @Test
    fun whenDeleteAllFirstCalledWithManySavedLoginThenCommandSentToShowConfirmationDialog() = runTest {
        configureStoreToHaveThisManyCredentialsStored(100)
        testee.onViewCreated()
        testee.onDeleteAllPasswordsInitialSelection()
        testee.commandsListView.test {
            awaitItem().verifyHasCommandToShowDeleteAllConfirmation(100)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenCouldShowPromoButSurveyShowingThenPromoNotShown() = runTest {
        whenever(autofillSurvey.firstUnusedSurvey()).thenReturn(SurveyDetails("surveyId-1", "example.com"))
        testee.onInitialiseListMode()
        assertFalse(testee.viewState.value.canShowPromo)
    }

    @Test
    fun whenCouldShowPromoButUserIsSearchingThenPromoNotShown() = runTest {
        configureStoreToHaveThisManyCredentialsStored(1)
        testee.onSearchQueryChanged("user-is-searching")
        testee.onInitialiseListMode()
        assertFalse(testee.viewState.value.canShowPromo)
    }

    @Test
    fun whenUserConfirmsToSendBreakageReportThenBreakageReportSent() = runTest {
        testee.updateCurrentSite(currentUrl = "example.com", privacyProtectionEnabled = true)
        testee.userConfirmedSendBreakageReport()
        verify(autofillBreakageReportSender).sendBreakageReport(eq("example.com"), any())
    }

    @Test
    fun whenUserConfirmsToSendBreakageReportThenThankUserCommandSent() = runTest {
        testee.updateCurrentSite(currentUrl = "example.com", privacyProtectionEnabled = true)
        testee.userConfirmedSendBreakageReport()
        testee.commandsListView.test {
            awaitItem().verifyHasCommandToThankUserForAutofillBreakageReport()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserConfirmsToSendBreakageReportThenEldPlusRecorded() = runTest {
        testee.updateCurrentSite(currentUrl = "example.com", privacyProtectionEnabled = true)
        testee.userConfirmedSendBreakageReport()
        verify(autofillBreakageReportDataStore).recordFeedbackSent("example.com")
    }

    @Test
    fun whenUserSeesReportBreakageOptionFirstTimeThenPixelSent() = runTest {
        testee.onReportBreakageShown()
        verify(pixel).fire(AUTOFILL_SITE_BREAKAGE_REPORT_AVAILABLE)
    }

    @Test
    fun whenUserSeesReportBreakageOptionAgainThenSubsequentPixelNotSent() = runTest {
        testee.onReportBreakageShown()
        verify(pixel).fire(AUTOFILL_SITE_BREAKAGE_REPORT_AVAILABLE)

        testee.onReportBreakageShown()
    }

    @Test
    fun whenCurrentSiteEldPlusOneCannotBeExtractedThenNoReportConfirmationShown() = runTest {
        testee.updateCurrentSite(currentUrl = "", privacyProtectionEnabled = true)
        testee.onReportBreakageClicked()
        verify(pixel, never()).fire(AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_DISPLAYED)
        testee.commandsListView.test {
            awaitItem().verifyDoesNotHaveCommandToShowBreakageConfirmation()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserConfirmsToSendBreakageReportThenPixelSent() = runTest {
        testee.updateCurrentSite(currentUrl = "example.com", privacyProtectionEnabled = true)
        testee.userConfirmedSendBreakageReport()
        verify(pixel).fire(AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_CONFIRMED)
    }

    @Test
    fun whenCurrentSiteEldPlusOneCanBeExtractedThenReportConfirmationShown() = runTest {
        testee.updateCurrentSite(currentUrl = "example.com", privacyProtectionEnabled = true)
        testee.onReportBreakageClicked()
        verify(pixel).fire(AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_DISPLAYED)
        testee.commandsListView.test {
            awaitItem().verifyDoesHaveCommandToShowBreakageConfirmation()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenUserCancelsSendingBreakageReportThenPixelSent() = runTest {
        testee.updateCurrentSite(currentUrl = "example.com", privacyProtectionEnabled = true)
        testee.userCancelledSendBreakageReport()
        verify(pixel).fire(AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_DISMISSED)
    }

    @Test
    fun whenImportGooglePasswordsIsEnabledThenViewStateReflectsThat() = runTest {
        testee.onViewCreated()
        testee.viewState.test {
            assertTrue(awaitItem().canImportFromGooglePasswords)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenImportGooglePasswordsFeatureFlagDisabledThenViewStateReflectsThat() = runTest {
        autofillFeature.canImportFromGooglePasswordManager().setRawStoredState(State(enable = false))
        testee.onViewCreated()
        testee.viewState.test {
            assertFalse(awaitItem().canImportFromGooglePasswords)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenImportGooglePasswordsFeatureDisabledDueToWebViewNotSupportedThenViewStateReflectsThat() = runTest {
        whenever(passwordImportAvailability.canImport()).thenReturn(false)
        testee.onViewCreated()
        testee.viewState.test {
            assertFalse(awaitItem().canImportFromGooglePasswords)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenShowListModeThenSeeNewListMode() = runTest {
        testee.onInitialiseListMode()
        testee.commands.test {
            awaitItem().verifyHasCommandToShowListMode()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnImportPasswordsFromGooglePasswordManagerCalledThenCorrectCommandIsAdded() = runTest {
        testee.onImportPasswordsFromGooglePasswordManager(PasswordManagementEmptyState)

        testee.commandsListView.test {
            val commands = awaitItem()
            assertTrue(commands.contains(LaunchImportGooglePasswords(PasswordManagementEmptyState)))
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun List<ListModeCommand>.verifyHasCommandToShowDeleteAllConfirmation(expectedNumberOfCredentialsToDelete: Int) {
        val confirmationCommand = this.firstOrNull { it is LaunchDeleteAllPasswordsConfirmation }
        assertNotNull(confirmationCommand)
        assertEquals(expectedNumberOfCredentialsToDelete, (confirmationCommand as LaunchDeleteAllPasswordsConfirmation).numberToDelete)
    }

    private fun List<Command>.verifyHasCommandToShowListMode() {
        assertNotNull(this.firstOrNull { it is ShowListMode })
    }

    private fun List<ListModeCommand>.verifyDoesNotHaveCommandToShowDeleteAllConfirmation() {
        val confirmationCommand = this.firstOrNull { it is LaunchDeleteAllPasswordsConfirmation }
        assertNull(confirmationCommand)
    }

    private fun List<ListModeCommand>.verifyDoesNotHaveCommandToShowBreakageConfirmation() {
        val confirmationCommand = this.firstOrNull { it is LaunchReportAutofillBreakageConfirmation }
        assertNull(confirmationCommand)
    }

    private fun List<ListModeCommand>.verifyDoesHaveCommandToShowBreakageConfirmation() {
        val confirmationCommand = this.firstOrNull { it is LaunchReportAutofillBreakageConfirmation }
        assertNotNull(confirmationCommand)
    }

    private fun List<Command>.verifyDoesHaveCommandToShowUndoDeletionSnackbar(expectedNumberOfCredentialsToDelete: Int) {
        val confirmationCommand = this.firstOrNull { it is OfferUserUndoMassDeletion }
        assertNotNull(confirmationCommand)
        assertEquals(expectedNumberOfCredentialsToDelete, (confirmationCommand as OfferUserUndoMassDeletion).credentials.size)
    }

    private fun List<ListModeCommand>.verifyHasCommandToThankUserForAutofillBreakageReport() {
        val confirmationCommand = this.firstOrNull { it is ListModeCommand.ShowUserReportSentMessage }
        assertNotNull(confirmationCommand)
    }

    private fun List<Command>.verifyDoesNotHaveCommandToShowUndoDeletionSnackbar() {
        val confirmationCommand = this.firstOrNull { it is OfferUserUndoMassDeletion }
        assertNull(confirmationCommand)
    }

    private suspend fun configureStoreToHaveThisManyCredentialsStored(value: Int) {
        whenever(mockStore.getCredentialCount()).thenReturn(flowOf(Result.success(value)))

        val credentialList = mutableListOf<LoginCredentials>()
        repeat(value) { credentialList.add(someCredentials()) }
        whenever(mockStore.getAllCredentials()).thenReturn(flowOf(credentialList))
    }

    private fun configureDeviceToHaveValidAuthentication(hasValidAuth: Boolean) {
        deviceSecurity.screenLockSet = hasValidAuth
    }

    private suspend fun configureDeviceToBeUnsupported() {
        whenever(mockStore.autofillAvailable()).thenReturn(false)
    }

    private suspend fun configureDeviceToBeSupported() {
        whenever(mockStore.autofillAvailable()).thenReturn(true)
    }

    private fun someCredentials(): LoginCredentials {
        return LoginCredentials(
            id = -1,
            domain = "example.com",
            username = "username",
            password = "password",
        )
    }

    private fun Command.assertCommandType(expectedType: KClass<out Command>) {
        assertTrue(String.format("Unexpected command type: %s", this::class.simpleName), this::class == expectedType)
    }

    private fun aAutofillSettingsLaunchSource(): AutofillScreenLaunchSource {
        return AutofillScreenLaunchSource.entries.random()
    }
}

private class TestFilterPassthrough : CredentialListFilter {
    override suspend fun filter(
        originalList: List<LoginCredentials>,
        query: String,
    ): List<LoginCredentials> {
        return originalList
    }
}
