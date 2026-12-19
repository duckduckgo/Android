/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.autofill.impl.ui.credential.selecting

import android.os.Bundle
import android.webkit.WebView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.testing.TestLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.autofill.api.AutofillEventListener
import com.duckduckgo.autofill.api.CredentialAutofillPickerDialog
import com.duckduckgo.autofill.api.ExistingCredentialMatchDetector
import com.duckduckgo.autofill.api.ExistingCredentialMatchDetector.ContainsCredentialsResult.NoMatch
import com.duckduckgo.autofill.api.domain.app.LoginCredentials
import com.duckduckgo.autofill.impl.deviceauth.FakeAutofillAuthenticators
import com.duckduckgo.autofill.impl.deviceauth.PASSWORDS_ACCESS_REQUEST
import com.duckduckgo.autofill.impl.engagement.DataAutofilledListener
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames
import com.duckduckgo.autofill.impl.store.InternalAutofillStore
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.FailureReason
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.test.FakeDeviceAuthenticator.Call
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*

@RunWith(AndroidJUnit4::class)
class ResultHandlerCredentialSelectionTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val pixel: Pixel = mock()
    private val existingCredentialMatchDetector: ExistingCredentialMatchDetector = mock()
    private val callback: AutofillEventListener = mock()
    private val appBuildConfig: AppBuildConfig = mock()
    private val autofillAuthenticators = FakeAutofillAuthenticators()
    private val autofillStore: InternalAutofillStore = mock()
    private val webView: WebView = mock()
    private val tabView = TestLifecycleOwner(Lifecycle.State.RESUMED, coroutineTestRule.testDispatcher)
    private val tabViewLiveData = MutableLiveData<LifecycleOwner>(tabView)
    private val tabFragment: Fragment = mock {
        on { viewLifecycleOwnerLiveData } doReturn tabViewLiveData
        on { activity } doReturn mock<FragmentActivity>()
    }
    private val testee = ResultHandlerCredentialSelection(
        dispatchers = coroutineTestRule.testDispatcherProvider,
        appCoroutineScope = coroutineTestRule.testScope,
        pixel = pixel,
        autofillAuthenticators = autofillAuthenticators,
        appBuildConfig = appBuildConfig,
        autofillStore = autofillStore,
        autofilledListeners = FakePluginPoint(),
    )

    @Before
    fun setup() = runTest {
        whenever(
            existingCredentialMatchDetector.determine(
                any(),
                any(),
                any(),
            ),
        ).thenReturn(NoMatch)
    }

    @Test
    fun whenUserRejectedToUseCredentialThenCorrectCallbackInvoked() = runTest {
        val bundle = bundleForUserCancelling("example.com")
        testee.processResult(bundle, context, "tab-id-123", tabFragment, callback, webView)
        verify(callback).onNoCredentialsChosenForAutofill("example.com")
        assertTrue(autofillAuthenticators.inAppAutofillAuthenticators.isEmpty())
    }

    @Test
    fun whenUserAcceptedToUseCredentialsAndSuccessfullyAuthenticatedThenCorrectCallbackInvoked() = runTest {
        val bundle = bundleForUserAcceptingToAutofill("example.com")
        testee.processResult(bundle, context, "tab-id-123", tabFragment, callback, webView)
        verify(callback).onShareCredentialsForAutofill("example.com", aLogin())
        assertEquals(listOf(Call(PASSWORDS_ACCESS_REQUEST, required = false)), autofillAuthenticators.inAppAutofillAuthenticators.single().calls)
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_AUTHENTICATION_TO_AUTOFILL_AUTH_SUCCESSFUL)
    }

    @Test
    fun whenUserAcceptedToUseCredentialsAndCancelsAuthenticationThenCorrectCallbackInvoked() = runTest {
        autofillAuthenticators.response = Response.Canceled.ByUser
        val bundle = bundleForUserAcceptingToAutofill("example.com")
        testee.processResult(bundle, context, "tab-id-123", tabFragment, callback, webView)
        verify(callback).onNoCredentialsChosenForAutofill("example.com")
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_AUTHENTICATION_TO_AUTOFILL_AUTH_CANCELLED)
    }

    @Test
    fun whenUserAcceptedToUseCredentialsAndAuthenticationFailsThenCorrectCallbackInvoked() = runTest {
        autofillAuthenticators.response = Response.Failed(FailureReason.Lockout, "error")
        val bundle = bundleForUserAcceptingToAutofill("example.com")
        testee.processResult(bundle, context, "tab-id-123", tabFragment, callback, webView)
        verify(callback).onNoCredentialsChosenForAutofill("example.com")
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_AUTHENTICATION_TO_AUTOFILL_AUTH_FAILURE)
    }

    @Test
    fun whenDeviceHasNoScreenLockThenTreatedAsAuthenticationFailure() = runTest {
        autofillAuthenticators.response = Response.NotEnrolled
        val bundle = bundleForUserAcceptingToAutofill("example.com")
        testee.processResult(bundle, context, "tab-id-123", tabFragment, callback, webView)
        verify(callback).onNoCredentialsChosenForAutofill("example.com")
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_AUTHENTICATION_TO_AUTOFILL_AUTH_FAILURE)
    }

    @Test
    fun whenUserAutofillsTwiceInSameTabThenOneAuthenticatorServesTheTab() = runTest {
        testee.processResult(bundleForUserAcceptingToAutofill("example.com"), context, "tab-id-123", tabFragment, callback, webView)
        testee.processResult(bundleForUserAcceptingToAutofill("example.com"), context, "tab-id-123", tabFragment, callback, webView)

        verify(callback, times(2)).onShareCredentialsForAutofill("example.com", aLogin())
        assertEquals(2, autofillAuthenticators.inAppAutofillAuthenticators.single().calls.size)
    }

    @Test
    fun whenTabViewIsDestroyedWhilePromptShowsThenTreatedAsAuthenticationFailure() = runTest {
        autofillAuthenticators.holdResponses = true
        testee.processResult(bundleForUserAcceptingToAutofill("example.com"), context, "tab-id-123", tabFragment, callback, webView)
        verifyNoInteractions(callback)

        tabView.currentState = Lifecycle.State.DESTROYED

        verify(callback).onNoCredentialsChosenForAutofill("example.com")
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_AUTHENTICATION_TO_AUTOFILL_AUTH_FAILURE)
    }

    @Test
    fun whenTabViewIsGoneBeforePromptThenTreatedAsAuthenticationFailureWithoutPrompt() = runTest {
        tabViewLiveData.value = null
        testee.processResult(bundleForUserAcceptingToAutofill("example.com"), context, "tab-id-123", tabFragment, callback, webView)

        verify(callback).onNoCredentialsChosenForAutofill("example.com")
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_AUTHENTICATION_TO_AUTOFILL_AUTH_FAILURE)
        assertTrue(autofillAuthenticators.inAppAutofillAuthenticators.isEmpty())
    }

    @Test
    fun whenUserAcceptedToUseCredentialsButMissingInBundleThenNoCallbackInvoked() = runTest {
        val bundle = bundleMissingCredentials("example.com")
        testee.processResult(bundle, context, "tab-id-123", tabFragment, callback, webView)
        verifyNoInteractions(callback)
    }

    @Test
    fun whenMissingUrlThenNoCallbackInvoked() = runTest {
        val bundle = bundleMissingUrl()
        testee.processResult(bundle, context, "tab-id-123", tabFragment, callback, webView)
        verifyNoInteractions(callback)
    }

    private fun bundleForUserCancelling(url: String?): Bundle {
        return Bundle().also {
            it.putString(CredentialAutofillPickerDialog.KEY_URL, url)
            it.putBoolean(CredentialAutofillPickerDialog.KEY_CANCELLED, true)
        }
    }

    private fun bundleForUserAcceptingToAutofill(url: String?): Bundle {
        return Bundle().also {
            it.putString(CredentialAutofillPickerDialog.KEY_URL, url)
            it.putBoolean(CredentialAutofillPickerDialog.KEY_CANCELLED, false)
            it.putParcelable(CredentialAutofillPickerDialog.KEY_CREDENTIALS, aLogin())
        }
    }

    private fun bundleMissingUrl(): Bundle = Bundle()
    private fun bundleMissingCredentials(url: String?): Bundle {
        return Bundle().also {
            it.putString(CredentialAutofillPickerDialog.KEY_URL, url)
        }
    }

    private fun aLogin(): LoginCredentials {
        return LoginCredentials(domain = "example.com", username = "foo", password = "bar")
    }

    private class FakePluginPoint : PluginPoint<DataAutofilledListener> {
        override fun getPlugins(): Collection<DataAutofilledListener> {
            return emptyList()
        }
    }
}
