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

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.sha256
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import logcat.LogPriority.WARN
import logcat.logcat
import javax.inject.Inject

enum class SegmentSkipSkipMode {
    MANUAL,
    AUTO,
}

data class SegmentSkipConfig(
    val enabled: Boolean,
    val skipMode: SegmentSkipSkipMode,
)

interface SegmentSkip {
    /** Returns the latest cached configuration, initially disabled until preferences and the feature toggle are loaded. */
    fun config(): SegmentSkipConfig

    /**
     * Segments for [videoId], sorted by start. Empty when SegmentSkip is disabled or turned off by the user, [videoId] is blank,
     * or the lookup fails.
     */
    suspend fun getSegments(videoId: String): List<SegmentSkipSegment>

    fun modeFlow(): Flow<SegmentSkipMode>

    fun consentFlow(): Flow<Boolean>

    suspend fun setMode(mode: SegmentSkipMode, userConsent: Boolean = false): Boolean
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealSegmentSkip @Inject constructor(
    private val segmentSkipFeature: SegmentSkipFeature,
    private val segmentsProvider: SegmentSkipSegmentsProvider,
    private val hashPrefixGate: SegmentSkipHashPrefixGate,
    private val userPreferences: SegmentSkipUserPreferences,
    @AppCoroutineScope private val appScope: CoroutineScope,
) : SegmentSkip {

    private val config = combine(userPreferences.modeFlow(), segmentSkipFeature.mvpEnabled().enabled()) { mode, enabled ->
        SegmentSkipConfig(
            enabled = enabled && mode != SegmentSkipMode.OFF,
            skipMode = if (mode == SegmentSkipMode.ALWAYS_SKIP) SegmentSkipSkipMode.AUTO else SegmentSkipSkipMode.MANUAL,
        )
    }.stateIn(appScope, SharingStarted.Eagerly, SegmentSkipConfig(enabled = false, skipMode = SegmentSkipSkipMode.MANUAL))

    override fun config(): SegmentSkipConfig = config.value

    override suspend fun getSegments(videoId: String): List<SegmentSkipSegment> {
        if (videoId.isBlank() || !isEnabled() || userPreferences.modeFlow().firstOrNull() == SegmentSkipMode.OFF) return emptyList()
        return try {
            val hash = videoId.sha256
            if (!hashPrefixGate.hasSegments(hash.take(DATASET_PREFIX_LENGTH))) return emptyList()
            segmentsProvider.getSegments(videoId, hash.take(HASH_PREFIX_LENGTH)).sortedBy { it.start }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(WARN) { "SegmentSkip: segments lookup failed: ${e.javaClass.simpleName}" }
            emptyList()
        }
    }

    override fun modeFlow(): Flow<SegmentSkipMode> = userPreferences.modeFlow()

    override fun consentFlow(): Flow<Boolean> = userPreferences.consentFlow()

    override suspend fun setMode(mode: SegmentSkipMode, userConsent: Boolean): Boolean = userPreferences.setMode(mode, userConsent)

    private fun isEnabled(): Boolean = segmentSkipFeature.mvpEnabled().isEnabled()

    private companion object {
        const val HASH_PREFIX_LENGTH = 4
        const val DATASET_PREFIX_LENGTH = 8
    }
}
