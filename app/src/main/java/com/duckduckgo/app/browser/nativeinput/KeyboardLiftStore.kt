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

package com.duckduckgo.app.browser.nativeinput

import androidx.core.content.edit
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

interface KeyboardLiftStore {
    fun liftFor(windowWidth: Int, windowHeight: Int): Int?
    fun remember(windowWidth: Int, windowHeight: Int, liftPx: Int)
}

@ContributesBinding(AppScope::class)
class RealKeyboardLiftStore @Inject constructor(
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) : KeyboardLiftStore {

    private val preferences by lazy { sharedPreferencesProvider.getSharedPreferences(FILENAME) }

    override fun liftFor(windowWidth: Int, windowHeight: Int): Int? {
        val key = key(windowWidth, windowHeight)
        return if (preferences.contains(key)) preferences.getInt(key, 0) else null
    }

    override fun remember(windowWidth: Int, windowHeight: Int, liftPx: Int) {
        if (windowWidth <= 0 || windowHeight <= 0 || liftPx < 0) return
        val key = key(windowWidth, windowHeight)
        if (preferences.contains(key) && preferences.getInt(key, 0) == liftPx) return
        preferences.edit {
            if (!preferences.contains(key) && preferences.all.size >= MAX_WINDOW_SIZES) clear()
            putInt(key, liftPx)
        }
    }

    private fun key(windowWidth: Int, windowHeight: Int) = "${windowWidth}x$windowHeight"

    companion object {
        private const val FILENAME = "com.duckduckgo.app.browser.nativeinput.keyboard_lift"
        private const val MAX_WINDOW_SIZES = 8
    }
}
