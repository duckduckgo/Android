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

package com.duckduckgo.settings.api.promo

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.duckduckgo.common.utils.plugins.ActivePlugin
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams

/**
 * A feature promoted through Settings: a dot on the menu button, a dot on the menu's Settings button, then a banner or
 * New badge in Settings that lands on the feature's setting.
 *
 * Contribute one with `@ContributesActivePlugin(parentFeatureName = "pluginPointSettingsPromo")` and a
 * `featureName` of its own. That sub-toggle and the plugin point's toggle must both be on for the promo to run.
 * Leave the annotation's `priority` at its default and use [priority] instead.
 */
interface SettingsPromoPlugin : ActivePlugin {

    val id: SettingsPromoId

    /** Lower runs first. Ties are broken by the declaration order of [SettingsPromoId]. */
    val priority: Int

    val surface: SettingsPromoSurface
        get() = SettingsPromoSurface.BANNER

    /** Banner title. Unused for [SettingsPromoSurface.BADGE]. */
    @get:StringRes
    val title: Int

    /** Optional banner subtitle. Unused for [SettingsPromoSurface.BADGE]. */
    @get:StringRes
    val subtitle: Int?

    /** Banner action button label. Unused for [SettingsPromoSurface.BADGE]. */
    @get:StringRes
    val action: Int

    /** Banner illustration. Unused for [SettingsPromoSurface.BADGE]. */
    @get:DrawableRes
    val illustration: Int

    /**
     * Whether this user qualifies for the promo. It is checked before every surface is shown. Returning `false` before
     * the promo starts only defers it; returning `false` after it starts ends it for good.
     */
    suspend fun isCandidate(): Boolean

    /** Params that open the screen holding the promoted setting with that setting highlighted. */
    fun landingParams(): ActivityParams
}

/**
 * Every promo that can run. Declaration order is the tie-break order between promos of equal priority, so only append.
 *
 * @property wireValue stable value used when the id is persisted or reported. Never change it once shipped.
 */
enum class SettingsPromoId(val wireValue: String) {
    SKIP_SPONSORED_CONTENT("skip-sponsored-content"),
}

/** Where a promo appears in Settings. */
enum class SettingsPromoSurface {
    /** A banner at the top of Settings. */
    BANNER,

    /** A New badge drawn by the owner of the top-level Settings row that leads to the setting. See [SettingsPromoBadge]. */
    BADGE,
}
