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

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.settings.api.promo.SettingsPromoBadge
import com.duckduckgo.settings.api.promo.SettingsPromoId
import com.duckduckgo.settings.api.promo.SettingsPromoSurface
import com.duckduckgo.settings.impl.promo.SettingsPromoState.Showing
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesBinding(AppScope::class)
class RealSettingsPromoBadge @Inject constructor(
    private val engine: SettingsPromoEngine,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : SettingsPromoBadge {

    override fun showBadge(id: SettingsPromoId): Flow<Boolean> = engine.state
        .map { state -> (state as? Showing)?.promo?.let { it.id == id && it.surface == SettingsPromoSurface.BADGE } == true }
        .distinctUntilChanged()

    override fun onBadgedRowTapped(id: SettingsPromoId) {
        appScope.launch(dispatchers.io()) { engine.end(id, EndReason.ACTED_ON) }
    }
}
