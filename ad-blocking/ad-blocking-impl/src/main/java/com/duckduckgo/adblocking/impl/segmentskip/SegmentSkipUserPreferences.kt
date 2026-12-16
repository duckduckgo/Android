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

package com.duckduckgo.adblocking.impl.segmentskip

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.adblocking.impl.di.AdBlockingPreferences
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

enum class SegmentSkipMode(val pixelValue: String) {
    ALWAYS_ASK("ask"),
    ALWAYS_SKIP("skip"),
    OFF("off"),
}

/** Whether the user has ever saved a [SegmentSkipMode], as opposed to running on the default. */
enum class SegmentSkipModeChoice {
    CHOSEN,
    NEVER_CHOSEN,

    /** The stored preferences couldn't be read. */
    UNKNOWN,
}

interface SegmentSkipUserPreferences {
    fun modeFlow(): Flow<SegmentSkipMode>

    suspend fun modeChoice(): SegmentSkipModeChoice

    fun consentFlow(): Flow<Boolean>

    /** Null until the stored decision has been read or a user choice establishes it. */
    fun cachedConsent(): Boolean?

    suspend fun setMode(mode: SegmentSkipMode, userConsent: Boolean = false): Boolean
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<SegmentSkipUserPreferences>())
@ContributesIntoSet(scope = AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class RealSegmentSkipUserPreferences @Inject constructor(
    @AdBlockingPreferences private val dataStore: DataStore<Preferences>,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val feature: SegmentSkipFeature,
) : SegmentSkipUserPreferences, MainProcessLifecycleObserver {

    private val setModeMutex = Mutex()

    private val consent = MutableStateFlow<Boolean?>(null)

    private var consentLoadJob: Job? = null

    override fun onCreate(owner: LifecycleOwner) {
        loadConsent()
    }

    override fun onResume(owner: LifecycleOwner) {
        loadConsent()
    }

    private fun loadConsent() {
        if (consent.value != null || consentLoadJob?.isActive == true) return

        consentLoadJob = appScope.launch {
            repeat(CONSENT_READ_ATTEMPTS) { attempt ->
                try {
                    setModeMutex.withLock {
                        if (consent.value == null) {
                            consent.value = dataStore.data.firstOrNull()?.hasStoredConsent() == true
                        }
                    }
                    return@launch
                } catch (_: IOException) {
                    if (attempt + 1 < CONSENT_READ_ATTEMPTS) delay(CONSENT_READ_RETRY_MILLIS)
                }
            }
        }
    }

    override fun consentFlow(): Flow<Boolean> = consent.map { it == true }.distinctUntilChanged()

    override fun cachedConsent(): Boolean? = consent.value

    override fun modeFlow(): Flow<SegmentSkipMode> = combine(
        dataStore.data,
        feature.mvpEnabled().enabled(),
    ) { prefs, mvpEnabled ->
        prefs.segmentSkipMode(mvpEnabled)
    }
        .catch { cause ->
            if (cause !is IOException) throw cause
            emit(SegmentSkipMode.OFF)
        }
        .distinctUntilChanged()

    override suspend fun modeChoice(): SegmentSkipModeChoice = try {
        when (dataStore.data.firstOrNull()?.contains(KEY_MODE)) {
            true -> SegmentSkipModeChoice.CHOSEN
            false -> SegmentSkipModeChoice.NEVER_CHOSEN
            null -> SegmentSkipModeChoice.UNKNOWN
        }
    } catch (_: IOException) {
        SegmentSkipModeChoice.UNKNOWN
    }

    override suspend fun setMode(mode: SegmentSkipMode, userConsent: Boolean): Boolean = setModeMutex.withLock {
        val previousConsent = consent.value
        if (mode == SegmentSkipMode.OFF) consent.value = false

        // Keep the consent flow in sync with the write if the settings screen closes during the save.
        withContext(NonCancellable) {
            var changed = false
            val saved = try {
                dataStore.edit { prefs ->
                    val previous = prefs.segmentSkipMode(feature.mvpEnabled().isEnabled())
                    changed = previous != mode
                    prefs[KEY_MODE] = mode.name
                    if ((previous == SegmentSkipMode.OFF) != (mode == SegmentSkipMode.OFF)) {
                        prefs.resetSegmentSkipSchedule(enabled = mode != SegmentSkipMode.OFF)
                    }
                    if (mode != SegmentSkipMode.OFF && previous == SegmentSkipMode.OFF) {
                        prefs[KEY_CONSENT] = userConsent
                    }
                }
            } catch (e: Exception) {
                consent.value = previousConsent
                throw e
            }
            consent.value = saved.hasStoredConsent()
            changed
        }
    }

    private fun Preferences.hasStoredConsent(): Boolean = this[KEY_CONSENT] == true && this[KEY_MODE] != SegmentSkipMode.OFF.name

    private companion object {
        const val CONSENT_READ_ATTEMPTS = 3
        const val CONSENT_READ_RETRY_MILLIS = 1_000L
        val KEY_CONSENT = booleanPreferencesKey("segment_skip_telemetry_consent")
    }
}

internal fun Preferences.segmentSkipMode(mvpEnabled: Boolean): SegmentSkipMode =
    this[KEY_MODE]?.let { stored -> SegmentSkipMode.entries.firstOrNull { it.name == stored } }
        ?: if (mvpEnabled) SegmentSkipMode.ALWAYS_ASK else SegmentSkipMode.OFF

private val KEY_MODE = stringPreferencesKey("segment_skip_mode")
