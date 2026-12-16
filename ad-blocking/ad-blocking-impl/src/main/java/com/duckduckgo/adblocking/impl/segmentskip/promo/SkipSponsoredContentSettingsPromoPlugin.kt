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

package com.duckduckgo.adblocking.impl.segmentskip.promo

import com.duckduckgo.adblocking.impl.R
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipFeature
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipMode
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipModeChoice
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipUserPreferences
import com.duckduckgo.adblocking.impl.segmentskip.isAvailable
import com.duckduckgo.adblocking.impl.ui.AdBlockingSettingsHighlightSkipSponsoredContent
import com.duckduckgo.codegen.annotations.ContributesActivePlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams
import com.duckduckgo.settings.api.promo.SettingsPromoId
import com.duckduckgo.settings.api.promo.SettingsPromoPlugin
import com.duckduckgo.settings.api.promo.SettingsPromoSurface
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject

@ContributesActivePlugin(
    AppScope::class,
    boundType = SettingsPromoPlugin::class,
    featureName = "pluginSkipSponsoredContentSettingsPromo",
    parentFeatureName = "pluginPointSettingsPromo",
)
class SkipSponsoredContentSettingsPromoPlugin @Inject constructor(
    private val feature: SegmentSkipFeature,
    private val preferences: SegmentSkipUserPreferences,
) : SettingsPromoPlugin {

    override val id = SettingsPromoId.SKIP_SPONSORED_CONTENT

    override val priority = PRIORITY

    override val surface = SettingsPromoSurface.BANNER

    override val title = R.string.segment_skip_promo_title

    override val subtitle: Int? = R.string.segment_skip_promo_subtitle

    override val action = R.string.segment_skip_promo_action

    override val illustration = R.drawable.youtube_clean_128

    // Ask to Skip users already see YouTube skip prompts, and an explicit Never is a decision we respect.
    override suspend fun isCandidate(): Boolean =
        feature.isAvailable() &&
            preferences.modeChoice() == SegmentSkipModeChoice.NEVER_CHOSEN &&
            preferences.modeFlow().firstOrNull() == SegmentSkipMode.OFF

    override fun landingParams(): ActivityParams = AdBlockingSettingsHighlightSkipSponsoredContent

    private companion object {
        const val PRIORITY = 100
    }
}
