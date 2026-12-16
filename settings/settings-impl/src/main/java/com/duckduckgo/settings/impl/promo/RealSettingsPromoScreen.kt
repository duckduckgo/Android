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

import android.content.Context
import android.view.View
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.settings.api.promo.SettingsPromoPlugin
import com.duckduckgo.settings.api.promo.SettingsPromoScreen
import com.duckduckgo.settings.api.promo.SettingsPromoSurface
import com.duckduckgo.settings.impl.promo.SettingsPromoState.Showing
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealSettingsPromoScreen @Inject constructor(
    private val engine: SettingsPromoEngine,
    private val globalActivityStarter: GlobalActivityStarter,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : SettingsPromoScreen {

    /** The promo whose banner shows, or null when no banner shows. */
    val banner: Flow<SettingsPromoPlugin?> = engine.state
        .map { state -> (state as? Showing)?.promo?.takeIf { it.surface == SettingsPromoSurface.BANNER } }
        .distinctUntilChanged()

    override fun onSettingsVisitStarted() {
        appScope.launch(dispatchers.io()) { engine.recordSettingsVisit() }
    }

    override fun onSettingsResumed() {
        appScope.launch(dispatchers.io()) { engine.refresh() }
    }

    override fun getBannerView(context: Context): View = SettingsPromoBannerView(context, this)

    fun onBannerAction(context: Context, promo: SettingsPromoPlugin) {
        appScope.launch(dispatchers.io()) { engine.end(promo.id, EndReason.ACTED_ON) }
        globalActivityStarter.start(context, promo.landingParams())
    }

    fun onBannerClosed(promo: SettingsPromoPlugin) {
        appScope.launch(dispatchers.io()) { engine.end(promo.id, EndReason.DISMISSED) }
    }
}
