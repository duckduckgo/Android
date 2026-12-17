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
package com.duckduckgo.duckchat.impl.responseready.optincard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings
import com.duckduckgo.duckchat.impl.responseready.optincard.ResponseReadyOptInCardDecider.RefusalReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@ContributesViewModel(ViewScope::class)
class ResponseReadyOptInCardViewModel @Inject constructor(
    private val decider: ResponseReadyOptInCardDecider,
    private val userSettings: ResponseReadyNotificationsUserSettings,
    private val pixels: DuckChatPixels,
    private val duckChatFeature: DuckChatFeature,
    private val dispatchers: DispatcherProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : ViewModel() {

    sealed interface ViewState {
        data object Hidden : ViewState
        data class Offer(val buttonsEnabled: Boolean) : ViewState
        data object Confirmation : ViewState
    }

    // True from a tap until its outcome is recorded and the card has left, so a second tap can't record or fire twice.
    private val handlingTap = MutableStateFlow(false)
    private val confirming = MutableStateFlow(false)

    fun viewState(tabId: String): Flow<ViewState> = combine(decider.cardTabIds, handlingTap, confirming) { tabsWithCard, handling, confirming ->
        when {
            confirming -> ViewState.Confirmation
            handling -> ViewState.Offer(buttonsEnabled = false)
            tabId in tabsWithCard -> ViewState.Offer(buttonsEnabled = true)
            else -> ViewState.Hidden
        }
    }.distinctUntilChanged()

    /** The permission flow and its outcome run in the app scope, so leaving the tab or a rebuild doesn't change the outcome. */
    fun onAllowTapped(tabId: String) {
        if (!handlingTap.compareAndSet(expect = false, update = true)) return
        appCoroutineScope.launch {
            if (userSettings.tryEnable()) {
                pixels.reportResponseReadyOptInCardAllowed()
                decider.recordAllowed()
                // Set before the tap is released, so the card goes straight from the offer to the confirmation.
                confirming.value = true
                handlingTap.value = false
                viewModelScope.launch {
                    delay(withContext(dispatchers.io()) { duckChatFeature.optInCardRemoteSettings().confirmation })
                    confirming.value = false
                }
            } else {
                refuse(tabId, RefusalReason.ALLOW_DENIED)
            }
        }
    }

    fun onDontAllowTapped(tabId: String) {
        if (!handlingTap.compareAndSet(expect = false, update = true)) return
        appCoroutineScope.launch { refuse(tabId, RefusalReason.DONT_ALLOW) }
    }

    private suspend fun refuse(tabId: String, reason: RefusalReason) {
        pixels.reportResponseReadyOptInCardDismissed(reason)
        decider.recordRefusal(reason)
        // Bounded, so a card that somehow stays can't keep its buttons disabled for good.
        withTimeoutOrNull(REFUSAL_SETTLE_TIMEOUT) { decider.cardTabIds.firstOrNull { tabId !in it } }
        handlingTap.value = false
    }

    private companion object {
        val REFUSAL_SETTLE_TIMEOUT = 2.seconds
    }
}
