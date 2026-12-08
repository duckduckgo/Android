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

package com.duckduckgo.app.youtubeshortcut

import androidx.core.content.edit
import androidx.core.net.toUri
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.app.browser.addtohome.AddToHomeCapabilityDetector
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

interface YouTubeShortcutPrompt {
    suspend fun claimPromptFor(url: String): Boolean
    suspend fun hasPromptBeenShown(): Boolean
}

@ContributesBinding(AppScope::class, binding = binding<YouTubeShortcutPrompt>())
@SingleIn(AppScope::class)
class RealYouTubeShortcutPrompt @Inject constructor(
    private val experimentManager: YouTubeShortcutExperimentManager,
    private val duckPlayer: DuckPlayer,
    private val addToHomeCapabilityDetector: AddToHomeCapabilityDetector,
    private val sharedPreferencesProvider: SharedPreferencesProvider,
    private val dispatcherProvider: DispatcherProvider,
) : YouTubeShortcutPrompt {

    private val preferences by lazy { sharedPreferencesProvider.getSharedPreferences(FILENAME) }
    private val claimMutex = Mutex()

    override suspend fun claimPromptFor(url: String): Boolean = withContext(dispatcherProvider.io()) {
        if (!duckPlayer.isYouTubeUrl(url.toUri())) return@withContext false
        claimMutex.withLock {
            val canShow = !isPromptShown() &&
                experimentManager.isTreatment() &&
                addToHomeCapabilityDetector.isAddToHomeSupported()
            if (canShow) preferences.edit { putBoolean(KEY_PROMPT_SHOWN, true) }
            canShow
        }
    }

    override suspend fun hasPromptBeenShown(): Boolean = withContext(dispatcherProvider.io()) {
        claimMutex.withLock { isPromptShown() }
    }

    private fun isPromptShown(): Boolean = preferences.getBoolean(KEY_PROMPT_SHOWN, false)

    companion object {
        const val SHORTCUT_TITLE = "YouTube"
        const val SHORTCUT_URL = "https://m.youtube.com"
        private const val FILENAME = "com.duckduckgo.app.youtubeshortcut"
        private const val KEY_PROMPT_SHOWN = "PROMPT_SHOWN"
    }
}
