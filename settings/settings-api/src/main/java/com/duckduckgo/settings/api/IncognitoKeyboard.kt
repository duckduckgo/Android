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

package com.duckduckgo.settings.api

import com.duckduckgo.browsermode.api.BrowserMode

/**
 * Decides whether text fields ask the keyboard not to learn from what the user types
 * (`EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING`).
 */
interface IncognitoKeyboard {
    /**
     * True when text fields shown in [mode] must ask the keyboard not to learn from input.
     * Always true in [BrowserMode.FIRE]. Pass the activity's frozen [BrowserMode], the mode of the screen the field is on.
     */
    fun shouldRequestIncognitoKeyboard(mode: BrowserMode): Boolean
}
