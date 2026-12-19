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

package com.duckduckgo.autofill.impl.service

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.autofill.api.domain.app.LoginCredentials
import com.duckduckgo.autofill.impl.deviceauth.AutofillAuthenticators
import com.duckduckgo.autofill.impl.deviceauth.PASSWORDS_ACCESS_REQUEST
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_SERVICE_SUGGESTION_CONFIRMED
import com.duckduckgo.autofill.impl.securestorage.WebsiteLoginDetailsWithCredentials
import com.duckduckgo.autofill.impl.service.AutofillProviderChooseViewModel.Command.Authenticated
import com.duckduckgo.autofill.impl.service.AutofillProviderChooseViewModel.Command.AuthenticationCanceled
import com.duckduckgo.autofill.impl.service.AutofillProviderChooseViewModel.Command.AuthenticationFailed
import com.duckduckgo.autofill.impl.service.AutofillProviderChooseViewModel.Command.AutofillLogin
import com.duckduckgo.autofill.impl.service.AutofillProviderChooseViewModel.Command.ForceFinish
import com.duckduckgo.autofill.impl.store.InternalAutofillStore
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.di.scopes.ActivityScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import logcat.LogPriority.INFO
import logcat.logcat
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class AutofillProviderChooseViewModel @Inject constructor(
    autofillAuthenticators: AutofillAuthenticators,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val autofillStore: InternalAutofillStore,
    private val pixel: Pixel,
) : ViewModel() {

    private val command = Channel<Command>(1, BufferOverflow.DROP_OLDEST)

    val providerAuthenticator: DeviceAuthenticator = autofillAuthenticators.newProviderAuthenticator(viewModelScope)

    private var authenticationJob: Job? = null

    private var isAuthenticated = false

    private var isAuthenticatedDelivered = false

    fun commands(): Flow<Command> = command.receiveAsFlow()
        .onEach { if (it == Authenticated) isAuthenticatedDelivered = true }
        .onStart {
            when {
                !isAuthenticated -> authenticate()
                isAuthenticatedDelivered -> command.send(Authenticated)
            }
        }

    fun onScreenStopped() {
        isAuthenticated = false
        isAuthenticatedDelivered = false
    }

    private fun authenticate() {
        if (authenticationJob?.isActive == true) return
        authenticationJob = viewModelScope.launch {
            val result = when (providerAuthenticator.authenticate(PASSWORDS_ACCESS_REQUEST)) {
                is Response.Allowed -> {
                    isAuthenticated = true
                    Authenticated
                }
                Response.Canceled.ByUser -> AuthenticationCanceled
                else -> AuthenticationFailed
            }
            command.send(result)
        }
    }

    sealed class Command {
        data object Authenticated : Command()
        data object AuthenticationCanceled : Command()
        data object AuthenticationFailed : Command()
        data class AutofillLogin(val credentials: LoginCredentials) : Command()
        data object ForceFinish : Command()
    }

    fun continueAfterAuthentication(credentialId: Long) {
        logcat(INFO) { "DDGAutofillService request to autofill login with credentialId: $credentialId" }
        viewModelScope.launch(dispatchers.io()) {
            autofillStore.getCredentialsWithId(credentialId)?.let { loginCredential ->
                loginCredential.updateLastUsedTimestamp()
                logcat(INFO) { "DDGAutofillService $credentialId found, autofilling" }
                pixel.fire(AUTOFILL_SERVICE_SUGGESTION_CONFIRMED)
                command.send(AutofillLogin(loginCredential))
            } ?: run {
                command.send(ForceFinish)
            }
        }
    }

    private fun LoginCredentials.updateLastUsedTimestamp() {
        appCoroutineScope.launch(dispatchers.io()) {
            val updated = this@updateLastUsedTimestamp.copy(lastUsedMillis = System.currentTimeMillis())
            autofillStore.updateCredentials(updated, refreshLastUpdatedTimestamp = false)
        }
    }

    private fun WebsiteLoginDetailsWithCredentials.toLoginCredentials(): LoginCredentials {
        return LoginCredentials(
            id = details.id,
            domain = details.domain,
            username = details.username,
            password = password,
            domainTitle = details.domainTitle,
            notes = notes,
            lastUpdatedMillis = details.lastUpdatedMillis,
            lastUsedMillis = details.lastUsedInMillis,
        )
    }
}
