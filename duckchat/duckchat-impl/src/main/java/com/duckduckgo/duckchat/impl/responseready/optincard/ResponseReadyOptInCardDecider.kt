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

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.pendingresponse.DuckAiPendingResponseTracker
import com.duckduckgo.duckchat.impl.pendingresponse.OnScreenResponse
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State
import com.duckduckgo.duckchat.impl.responseready.optincard.ResponseReadyOptInCardDecider.RefusalReason
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.logcat
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/**
 * Decides which tabs show the card that offers response-ready notifications, from the response on screen and the stored show
 * schedule. A tab keeps the card until the process ends, the card is refused or the setting is turned on from it.
 */
interface ResponseReadyOptInCardDecider {
    /** The tabs that show the card. Empty while the setting isn't [State.OFF], it was ever on, or the kill switch is off. */
    val cardTabIds: Flow<Set<String>>

    /** The user refused the card. Restarts the schedule's wait and removes the card from every tab. */
    fun recordRefusal(reason: RefusalReason)

    /** The setting was turned on from the card. Removes the card from every tab. */
    fun recordAllowed()

    enum class RefusalReason(val pixelValue: String) {
        /** "Don't Allow" was tapped. */
        DONT_ALLOW("dont_allow"),

        /** "Allow" was tapped, and the setting was still off when the permission flow ended. */
        ALLOW_DENIED("allow_denied"),
    }
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<ResponseReadyOptInCardDecider>())
@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class ResponseReadyOptInCardDeciderImpl @Inject constructor(
    private val tracker: DuckAiPendingResponseTracker,
    private val userSettings: ResponseReadyNotificationsUserSettings,
    private val duckChatFeature: Lazy<DuckChatFeature>,
    private val duckChatFeatureRepository: DuckChatFeatureRepository,
    private val scheduleStore: OptInCardScheduleStore,
    private val currentTimeProvider: CurrentTimeProvider,
    private val pixels: DuckChatPixels,
    private val dispatchers: DispatcherProvider,
    @AppCoroutineScope appCoroutineScope: CoroutineScope,
) : ResponseReadyOptInCardDecider, MainProcessLifecycleObserver {

    // One thread, so evaluatedResponseIds needs no synchronization. recordLock orders the schedule updates.
    private val coroutineScope = CoroutineScope(appCoroutineScope.coroutineContext + dispatchers.io().limitedParallelism(1))

    private val tabsWithCard = MutableStateFlow<Set<String>>(emptySet())

    // Evaluations, refusals and "allowed" suspend while writing the schedule, so the single thread alone doesn't keep them apart.
    private val recordLock = Mutex()

    // Counts the user's answers to the card. An evaluation that sees it change while it runs doesn't show the card, because the
    // answer came after the response qualified and must not be overturned by it.
    private val answers = AtomicInteger(0)
    private val evaluatedResponseIds = mutableSetOf<Long>()

    override val cardTabIds: Flow<Set<String>> = combine(
        tabsWithCard,
        userSettings.state,
        duckChatFeatureRepository.observeResponseNotificationsEverEnabled(),
        flow { emitAll(duckChatFeature.value.responseReadyOptInCard().enabled()) },
    ) { tabs, state, everEnabled, killSwitchOn ->
        if (state == State.OFF && !everEnabled && killSwitchOn) tabs else emptySet()
    }.distinctUntilChanged().flowOn(dispatchers.io())

    override fun onCreate(owner: LifecycleOwner) {
        coroutineScope.launch {
            // Only a new response, one becoming done or one found to be image generation restarts the wait, not its chat getting an ID.
            tracker.onScreenResponse
                .distinctUntilChanged { old, new ->
                    old?.id == new?.id && old?.done == new?.done && old?.isImageGeneration == new?.isImageGeneration
                }
                .collectLatest { response ->
                    if (response != null && !response.done && response.id !in evaluatedResponseIds) awaitTrigger(response)
                }
        }
    }

    override fun recordRefusal(reason: RefusalReason) {
        answers.incrementAndGet()
        coroutineScope.launch {
            recordLock.withLock {
                tabsWithCard.value = emptySet()
                val settings = duckChatFeature.value.optInCardRemoteSettings()
                val now = currentTimeProvider.currentTimeMillis()
                scheduleStore.update { it.afterRefusal(now, settings) }
                log { "refused ($reason)" }
            }
        }
    }

    override fun recordAllowed() {
        answers.incrementAndGet()
        coroutineScope.launch {
            recordLock.withLock {
                tabsWithCard.value = emptySet()
                log { "allowed" }
            }
        }
    }

    private suspend fun awaitTrigger(response: OnScreenResponse) {
        val settings = duckChatFeature.value.optInCardRemoteSettings()
        if (!response.isImageGeneration) delay(settings.longResponse)
        // Leaving, finishing or a new response cancels this wait, so the same response is still generating on screen here.
        val current = tracker.onScreenResponse.value?.takeIf { it.id == response.id } ?: return
        // Once due, the decision and its record complete together, even if the response changes meanwhile.
        withContext(NonCancellable) { evaluate(current, settings) }
    }

    private suspend fun evaluate(response: OnScreenResponse, settings: OptInCardRemoteSettings) = recordLock.withLock {
        evaluatedResponseIds += response.id
        val answersAtStart = answers.get()
        val ineligibility = ineligibilityOf(
            response = response,
            settingState = userSettings.state.value,
            everEnabled = duckChatFeatureRepository.observeResponseNotificationsEverEnabled().firstOrNull() ?: false,
            killSwitchOn = isKillSwitchOn(),
        )
        if (ineligibility != null) {
            log { "response not eligible ($ineligibility)" }
            return@withLock
        }
        log { if (response.isImageGeneration) "qualifying response (image generation)" else "qualifying response (long response)" }

        val tabHasCard = response.tabId in tabsWithCard.value
        val now = currentTimeProvider.currentTimeMillis()
        var shows = false
        var answered = false
        scheduleStore.update { schedule ->
            answered = answers.get() != answersAtStart
            shows = !tabHasCard && !answered && schedule.allowsShow(now, settings)
            if (shows) schedule.afterShow(now) else schedule.afterNoShow()
        }
        when {
            shows -> {
                tabsWithCard.update { it + response.tabId }
                pixels.reportResponseReadyOptInCardShown()
                log { "shown" }
            }
            tabHasCard -> log { "counted (tab already has the card)" }
            answered -> log { "counted (the card was answered meanwhile)" }
            else -> log { "counted (schedule doesn't allow a show yet)" }
        }
    }

    private fun isKillSwitchOn(): Boolean = duckChatFeature.value.responseReadyOptInCard().isEnabled()

    // Never logs chat IDs, URLs or content.
    private inline fun log(message: () -> String) = logcat(tag = TAG) { "Duck.ai opt-in card: ${message()}" }

    private companion object {
        const val TAG = "DuckAiOptInCard"
    }
}
