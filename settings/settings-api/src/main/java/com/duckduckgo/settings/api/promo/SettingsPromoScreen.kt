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

import android.content.Context
import android.view.View

/** The Settings screen's side of the live promo. */
interface SettingsPromoScreen {

    /**
     * Called by the Settings screen once per visit, when it is created without saved state. Counts one impression
     * for a promo whose Settings surface is shown, and clears the dot on the menu's Settings button. Rotation and
     * returning from a sub-screen are not new visits.
     */
    fun onSettingsVisitStarted()

    /**
     * Called by the Settings screen on every resume. Re-checks whether the promo is paused, expired or no longer a
     * candidate, without counting an impression.
     */
    fun onSettingsResumed()

    /**
     * Returns the promo banner the Settings screen mounts at the top of its content. The View shows and hides itself
     * as the live promo changes, and handles its own action and close buttons.
     */
    fun getBannerView(context: Context): View
}
