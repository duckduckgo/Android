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
package com.duckduckgo.pagetranslation.impl.banner

import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import com.duckduckgo.pagetranslation.impl.session.SessionState
import com.duckduckgo.pagetranslation.impl.session.TabTranslation
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import javax.inject.Inject

/**
 * What the tab's translation is doing, for the banner. Scoped to the tab (FragmentScope).
 */
interface BannerProgressSource {
    /**
     * The current [BannerPhase], a cold flow that starts with the current phase and then emits only changes.
     * It follows the [TabTranslation] state, which goes from downloading to translating without passing through idle.
     */
    val phase: Flow<BannerPhase>

    /**
     * How much of the progress bar is filled, from 0 to 1, for the current phase. The download and the translation that follows it
     * each fill it from 0. It is kept apart from [phase] so that a tick is not a change of what the banner shows. It is 0 while
     * nothing runs.
     */
    val progress: Flow<Float>
}

@ContributesBinding(FragmentScope::class, binding = binding<BannerProgressSource>())
class RealBannerProgressSource @Inject constructor(
    private val tabTranslation: TabTranslation,
    private val manifestStore: ModelsManifestStore,
) : BannerProgressSource {

    private val inputs: Flow<Inputs> = combine(
        tabTranslation.offer.map {
            (it as? TranslationOffer.Translate)?.pair
        },
        tabTranslation.state,
        tabTranslation.isSilent,
        ::Inputs,
    )

    override val phase: Flow<BannerPhase> = inputs
        .distinctUntilChanged { old, new -> old.pair == new.pair && old.session::class == new.session::class && old.isSilent == new.isSilent }
        .mapLatest { it.toPhase() }
        .distinctUntilChanged()

    override val progress: Flow<Float> = inputs
        .map { it.fraction() }
        .distinctUntilChanged()

    private fun Inputs.fraction(): Float = when {
        pair == null || isSilent -> 0f
        session is SessionState.Downloading -> session.progress
        session is SessionState.Translating -> session.progress
        else -> 0f
    }

    private suspend fun Inputs.toPhase(): BannerPhase = when {
        isSilent -> BannerPhase.Idle
        pair != null && session is SessionState.Translating -> BannerPhase.Translating(pair)
        pair != null && session is SessionState.Downloading -> BannerPhase.Downloading(pair, sizeBytes(pair))
        pair != null && session is SessionState.Translated -> BannerPhase.Translated(pair)
        else -> BannerPhase.Idle
    }

    private suspend fun sizeBytes(pair: LanguagePair) = manifestStore.readManifest()?.getModel(pair)?.totalBytes

    private class Inputs(val pair: LanguagePair?, val session: SessionState, val isSilent: Boolean)
}
