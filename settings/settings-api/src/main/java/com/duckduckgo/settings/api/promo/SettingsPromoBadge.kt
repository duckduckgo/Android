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

import kotlinx.coroutines.flow.Flow

/** The New badge's side of a promo, used by the owner of the top-level Settings row that leads to the setting. */
interface SettingsPromoBadge {

    /**
     * Emits `true` while the row owner should draw the New badge for [id]. Collected by the row owner for as long
     * as its row is on screen.
     */
    fun showBadge(id: SettingsPromoId): Flow<Boolean>

    /**
     * Called by the row owner when the user taps its row while the badge for [id] is shown, before it opens the
     * promo's landing params. Ends the promo as acted on.
     */
    fun onBadgedRowTapped(id: SettingsPromoId)
}
