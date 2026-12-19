package com.duckduckgo.autofill.impl.service

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.autofill.api.AutofillFeature
import com.duckduckgo.autofill.api.domain.app.LoginCredentials
import com.duckduckgo.autofill.fakeAutofillStore
import com.duckduckgo.autofill.fakeStorage
import com.duckduckgo.autofill.impl.deviceauth.FakeAutofillAuthenticators
import com.duckduckgo.autofill.impl.deviceauth.PASSWORDS_ACCESS_REQUEST
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_SERVICE_SUGGESTION_CONFIRMED
import com.duckduckgo.autofill.impl.securestorage.SecureStorage
import com.duckduckgo.autofill.sync.CredentialsFixtures.toLoginCredentials
import com.duckduckgo.autofill.sync.CredentialsFixtures.toWebsiteLoginCredentials
import com.duckduckgo.autofill.sync.CredentialsFixtures.twitterCredentials
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.test.FakeDeviceAuthenticator
import com.duckduckgo.deviceauth.test.FakeDeviceAuthenticator.Call
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class AutofillProviderChooseViewModelTest {

    @get:Rule
    var coroutineRule = CoroutineTestRule()

    private val autofillAuthenticators = FakeAutofillAuthenticators()

    private val secureStorage: SecureStorage = fakeStorage()

    private val pixel: Pixel = mock()

    val autofillFeature = FakeFeatureToggleFactory.create(AutofillFeature::class.java)

    private val testee by lazy {
        AutofillProviderChooseViewModel(
            autofillAuthenticators = autofillAuthenticators,
            dispatchers = coroutineRule.testDispatcherProvider,
            autofillStore = fakeAutofillStore(
                secureStorage = secureStorage,
                autofillPrefsStore = mock(),
                dispatcherProvider = coroutineRule.testDispatcherProvider,
                coroutineScope = coroutineRule.testScope,
                autofillFeature = autofillFeature,
            ),
            appCoroutineScope = coroutineRule.testScope,
            pixel = pixel,
        )
    }

    private val providerAuthenticator: FakeDeviceAuthenticator get() = testee.providerAuthenticator as FakeDeviceAuthenticator

    @Test
    fun whenUserVerifiesThenAuthenticatesWithProviderAuthenticatorAndEmitsAuthenticated() = runTest {
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.Authenticated, awaitItem())
        }
        assertEquals(listOf(Call(PASSWORDS_ACCESS_REQUEST, required = false)), providerAuthenticator.calls)
    }

    @Test
    fun whenRecreatedScreenCollectsCommandsAfterAuthenticationThenEmitAuthenticatedWithoutAuthenticatingAgain() = runTest {
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.Authenticated, awaitItem())
        }
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.Authenticated, awaitItem())
        }
        assertEquals(listOf(Call(PASSWORDS_ACCESS_REQUEST, required = false)), providerAuthenticator.calls)
    }

    @Test
    fun whenAuthenticationFinishesWhileNoScreenCollectsThenRecreatedScreenGetsAuthenticatedOnce() = runTest {
        providerAuthenticator.holdResponse()
        testee.commands().test {
            expectNoEvents()
        }
        providerAuthenticator.releaseResponse()
        runCurrent()

        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.Authenticated, awaitItem())
            expectNoEvents()
        }
        assertEquals(listOf(Call(PASSWORDS_ACCESS_REQUEST, required = false)), providerAuthenticator.calls)
    }

    @Test
    fun whenScreenStoppedAfterAuthenticationThenNextCollectionAuthenticatesAgain() = runTest {
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.Authenticated, awaitItem())
        }
        testee.onScreenStopped()
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.Authenticated, awaitItem())
        }
        assertEquals(2, providerAuthenticator.calls.size)
    }

    @Test
    fun whenRecreatedScreenCollectsCommandsAfterCancellationThenAuthenticatesAgain() = runTest {
        providerAuthenticator.response = Response.Canceled.ByUser
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.AuthenticationCanceled, awaitItem())
        }
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.AuthenticationCanceled, awaitItem())
        }
        assertEquals(2, providerAuthenticator.calls.size)
    }

    @Test
    fun whenVerificationReusedThenEmitAuthenticated() = runTest {
        providerAuthenticator.response = Response.Allowed.VerificationReused
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.Authenticated, awaitItem())
        }
    }

    @Test
    fun whenUserCancelsAuthenticationThenEmitAuthenticationCanceled() = runTest {
        providerAuthenticator.response = Response.Canceled.ByUser
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.AuthenticationCanceled, awaitItem())
        }
    }

    @Test
    fun whenAuthenticationFailsThenEmitAuthenticationFailed() = runTest {
        providerAuthenticator.response = Response.Failed(FailureReason.Lockout, "error")
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.AuthenticationFailed, awaitItem())
        }
    }

    @Test
    fun whenUserHasNoScreenLockThenEmitAuthenticationFailed() = runTest {
        providerAuthenticator.response = Response.NotEnrolled
        testee.commands().test {
            assertEquals(AutofillProviderChooseViewModel.Command.AuthenticationFailed, awaitItem())
        }
    }

    @Test
    fun whenContinueAfterAuthenticationThenEmitAutofillLogin() = runTest {
        givenLocalCredentials(twitterCredentials)

        testee.commands().test {
            awaitItem()
            testee.continueAfterAuthentication(twitterCredentials.id!!)
            val awaitItem = awaitItem()
            assertEquals(AutofillProviderChooseViewModel.Command.AutofillLogin(twitterCredentials), awaitItem)
        }
    }

    @Test
    fun whenContinueAfterAuthenticationThenUpdateLastUsedTimestamp() = runTest {
        givenLocalCredentials(twitterCredentials)

        testee.commands().test {
            awaitItem()
            testee.continueAfterAuthentication(twitterCredentials.id!!)
            awaitItem()
            val updatedCredential = secureStorage.getWebsiteLoginDetailsWithCredentials(twitterCredentials.id!!)!!.toLoginCredentials()
            assertFalse(twitterCredentials.lastUsedMillis == updatedCredential.lastUsedMillis)
        }
    }

    @Test
    fun whenContinueAfterAuthenticationThenFireAutofillServiceSuggestionConfirmedPixel() = runTest {
        givenLocalCredentials(twitterCredentials)

        testee.commands().test {
            awaitItem()
            testee.continueAfterAuthentication(twitterCredentials.id!!)
            awaitItem()
            verify(pixel).fire(AUTOFILL_SERVICE_SUGGESTION_CONFIRMED)
        }
    }

    private suspend fun givenLocalCredentials(vararg credentials: LoginCredentials) {
        credentials.forEach {
            secureStorage.addWebsiteLoginDetailsWithCredentials(it.toWebsiteLoginCredentials())
        }
    }
}
