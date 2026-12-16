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

import android.annotation.SuppressLint
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.adblocking.impl.ui.AdBlockingProtectionsSettingsEntryViewModel.Command.OpenSettings
import com.duckduckgo.adblocking.impl.ui.AdBlockingProtectionsSettingsEntryViewModel.Command.OpenSkipSponsoredContent
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.settings.api.promo.SettingsPromoBadge
import com.duckduckgo.settings.api.promo.SettingsPromoId
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@SuppressLint("NoLifecycleObserver") // we don't observe app lifecycle
@ContributesViewModel(ViewScope::class)
class AdBlockingProtectionsSettingsEntryViewModel @Inject constructor(
    private val statusChecker: AdBlockingStatusChecker,
    private val dispatcherProvider: DispatcherProvider,
    private val promoBadge: SettingsPromoBadge,
) : ViewModel(), DefaultLifecycleObserver {

    data class ViewState(
        val isVisible: Boolean = false,
        val showNewBadge: Boolean = false,
    )

    sealed class Command {
        data object OpenSettings : Command()
        data object OpenSkipSponsoredContent : Command()
    }

    private val command = Channel<Command>(1, BufferOverflow.DROP_OLDEST)
    fun commands(): Flow<Command> = command.receiveAsFlow()

    private val _viewState = MutableStateFlow(ViewState())
    val viewState = _viewState.asStateFlow()

    private val viewStateJob = ConflatedJob()

    override fun onStart(owner: LifecycleOwner) {
        super.onStart(owner)

        viewStateJob += combine(
            statusChecker.observeSettingsVisible(),
            promoBadge.showBadge(SettingsPromoId.SKIP_SPONSORED_CONTENT),
        ) { isVisible, showNewBadge -> ViewState(isVisible, showNewBadge) }
            .onEach { _viewState.value = it }
            .flowOn(dispatcherProvider.io())
            .launchIn(viewModelScope)
    }

    override fun onStop(owner: LifecycleOwner) {
        super.onStop(owner)
        viewStateJob.cancel()
    }

    fun onSettingClicked() {
        val badged = _viewState.value.showNewBadge
        if (badged) promoBadge.onBadgedRowTapped(SettingsPromoId.SKIP_SPONSORED_CONTENT)
        viewModelScope.launch {
            command.send(if (badged) OpenSkipSponsoredContent else OpenSettings)
        }
    }
}
