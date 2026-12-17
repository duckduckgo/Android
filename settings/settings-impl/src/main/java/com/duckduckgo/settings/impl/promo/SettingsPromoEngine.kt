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

package com.duckduckgo.settings.impl.promo

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.onboarding.OnboardingFlowChecker
import com.duckduckgo.codegen.annotations.ContributesActivePluginPoint
import com.duckduckgo.common.utils.AppInstallTimeProvider
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.ActivePluginPoint
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.settings.api.promo.SettingsPromoId
import com.duckduckgo.settings.api.promo.SettingsPromoPlugin
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import java.io.IOException
import javax.inject.Inject

/** What every promo surface shows right now. */
sealed interface SettingsPromoState {
    data object None : SettingsPromoState

    /** A promo holds the slot but is switched off remotely, so every surface is hidden. */
    data class Paused(val id: SettingsPromoId) : SettingsPromoState

    /** [promo] is live: its Settings surface shows, and so do the dots that haven't been cleared yet. */
    data class Showing(
        val promo: SettingsPromoPlugin,
        val showMenuButtonDot: Boolean,
        val showSettingsDot: Boolean,
    ) : SettingsPromoState
}

/** Owns every rule about which promo is live, when it ends, and what its surfaces show. */
interface SettingsPromoEngine {

    /** Cached and safe to read synchronously. It is loaded when the engine is created and updated after every call below. */
    val state: StateFlow<SettingsPromoState>

    /** Starts the first eligible promo when no promo holds the slot. Returns whether one started. */
    suspend fun tryStart(): Boolean

    /** Re-checks whether the live promo is paused, expired or no longer a candidate. */
    suspend fun refresh()

    /** Counts one impression and clears the Settings dot, but only while a promo is [SettingsPromoState.Showing]. */
    suspend fun recordSettingsVisit()

    /** Clears the menu-button dot, but only while a promo is [SettingsPromoState.Showing]. */
    suspend fun clearMenuButtonDot()

    /** Ends [id] for good when it is the live promo. */
    suspend fun end(id: SettingsPromoId, reason: EndReason)

    /** Forgets every promo, as if none had ever started. Only for internal builds' dev settings. */
    suspend fun reset()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<SettingsPromoEngine>())
@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class RealSettingsPromoEngine @Inject constructor(
    private val plugins: ActivePluginPoint<SettingsPromoPlugin>,
    private val store: SettingsPromoStore,
    private val onboarding: OnboardingFlowChecker,
    private val installTime: AppInstallTimeProvider,
    private val clock: CurrentTimeProvider,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : SettingsPromoEngine, MainProcessLifecycleObserver {

    private val mutex = Mutex()
    private val _state = MutableStateFlow<SettingsPromoState>(SettingsPromoState.None)
    override val state: StateFlow<SettingsPromoState> = _state.asStateFlow()

    init {
        appScope.launch(dispatchers.io()) { refresh() }
    }

    override fun onStart(owner: LifecycleOwner) {
        appScope.launch(dispatchers.io()) { refresh() }
    }

    override suspend fun refresh() = transaction(Unit) {
        publish(checkedLive())
    }

    override suspend fun tryStart(): Boolean = transaction(false) {
        val live = checkedLive()
        if (live != null) {
            publish(live)
            return@transaction false
        }
        val started = startFirstEligible()
        publish(started)
        started != null
    }

    override suspend fun recordSettingsVisit() = transaction(Unit) {
        val live = checkedLive()
        if (live?.plugin == null) {
            publish(live)
        } else if (live.record.impressions >= MAX_IMPRESSIONS) {
            store.write(live.id, PromoRecord.Ended(EndReason.EXPIRED, clock.currentTimeMillis()))
            publish(null)
        } else {
            publish(live.save(live.record.copy(impressions = live.record.impressions + 1, settingsDotCleared = true)))
        }
    }

    override suspend fun clearMenuButtonDot() = transaction(Unit) {
        val live = checkedLive()
        if (live?.plugin == null || live.record.menuButtonDotCleared) {
            publish(live)
        } else {
            publish(live.save(live.record.copy(menuButtonDotCleared = true)))
        }
    }

    override suspend fun end(id: SettingsPromoId, reason: EndReason) = transaction(Unit) {
        if (store.records()[id] is PromoRecord.Live) {
            store.write(id, PromoRecord.Ended(reason, clock.currentTimeMillis()))
        }
        publish(checkedLive())
    }

    override suspend fun reset() = transaction(Unit) {
        store.clear()
        publish(null)
    }

    private suspend fun <T> transaction(fallback: T, block: suspend () -> T): T = mutex.withLock {
        try {
            block()
        } catch (e: IOException) {
            logcat(WARN) { "Settings promo store unavailable: ${e.asLog()}" }
            _state.value = SettingsPromoState.None
            fallback
        }
    }

    /** The promo holding the slot, or null once it has been ended for expiring or no longer being a candidate. */
    private suspend fun checkedLive(): LivePromo? {
        val (id, record) = store.records().entries
            .firstNotNullOfOrNull { (id, record) -> (record as? PromoRecord.Live)?.let { id to it } }
            ?: return null
        val now = clock.currentTimeMillis()
        if (now - record.startedAtMillis >= EXPIRY_MILLIS) {
            store.write(id, PromoRecord.Ended(EndReason.EXPIRED, now))
            return null
        }
        val plugin = orderedPlugins().firstOrNull { it.id == id } ?: return LivePromo(id, record, plugin = null)
        if (!plugin.isCandidate()) {
            store.write(id, PromoRecord.Ended(EndReason.INELIGIBLE, now))
            return null
        }
        return LivePromo(id, record, plugin)
    }

    private suspend fun startFirstEligible(): LivePromo? {
        val records = store.records()
        val now = clock.currentTimeMillis()
        val lastEndedAt = records.values.filterIsInstance<PromoRecord.Ended>().maxOfOrNull { it.endedAtMillis }
        if (lastEndedAt != null && now - lastEndedAt < GAP_AFTER_END_MILLIS) return null
        if (now - installTime.firstInstallTimeMillis() < MIN_INSTALL_AGE_MILLIS) return null
        if (!onboarding.isOnboardingComplete()) return null

        val plugin = orderedPlugins().firstOrNull { records[it.id] == PromoRecord.NotStarted && it.isCandidate() } ?: return null
        return LivePromo(plugin.id, PromoRecord.Live(now, 0, menuButtonDotCleared = false, settingsDotCleared = false), plugin)
            .also { store.write(it.id, it.record) }
    }

    private suspend fun orderedPlugins(): List<SettingsPromoPlugin> =
        plugins.getPlugins().sortedWith(compareBy({ it.priority }, { it.id.ordinal }))

    private suspend fun LivePromo.save(updated: PromoRecord.Live): LivePromo {
        store.write(id, updated)
        return copy(record = updated)
    }

    private fun publish(live: LivePromo?) {
        _state.value = when {
            live == null -> SettingsPromoState.None
            live.plugin == null -> SettingsPromoState.Paused(live.id)
            else -> SettingsPromoState.Showing(
                promo = live.plugin,
                showMenuButtonDot = !live.record.menuButtonDotCleared,
                showSettingsDot = !live.record.settingsDotCleared,
            )
        }
    }

    /** [plugin] is null while the promo is paused. */
    private data class LivePromo(
        val id: SettingsPromoId,
        val record: PromoRecord.Live,
        val plugin: SettingsPromoPlugin?,
    )

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        const val MIN_INSTALL_AGE_MILLIS = 3 * DAY_MILLIS
        const val EXPIRY_MILLIS = 7 * DAY_MILLIS
        const val MAX_IMPRESSIONS = 3
        const val GAP_AFTER_END_MILLIS = DAY_MILLIS
    }
}

@ContributesActivePluginPoint(
    scope = AppScope::class,
    boundType = SettingsPromoPlugin::class,
    featureName = "pluginPointSettingsPromo",
)
private interface SettingsPromoPluginPointTrigger
