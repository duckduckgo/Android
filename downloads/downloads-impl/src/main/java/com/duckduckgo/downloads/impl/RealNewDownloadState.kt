/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.downloads.impl

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.downloads.api.NewDownloadState
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * Extends [NewDownloadState] with operations that don't  have to be exposed to consumers outside of :downloads-impl.
 */
interface InternalNewDownloadState : NewDownloadState {
    /**
     * Indicates that the user has acted on the completed download, so the new-download indicator can be cleared.
     */
    fun onNewDownloadAcknowledged()
}

@ContributesBinding(AppScope::class, binding = binding<NewDownloadState>())
@ContributesBinding(AppScope::class, binding = binding<InternalNewDownloadState>())
@SingleIn(AppScope::class)
class RealNewDownloadState @Inject constructor(
    sharedPreferencesProvider: SharedPreferencesProvider,
) : InternalNewDownloadState {

    private val preferences: SharedPreferences =
        sharedPreferencesProvider.getSharedPreferences(FILENAME, multiprocess = false)

    private val _newDownloadCountFlow = MutableStateFlow(readPersistedCount())

    override val newDownloadCountFlow: Flow<Int> = _newDownloadCountFlow.asStateFlow()

    override fun newDownloadCount(): Int = _newDownloadCountFlow.value

    @Synchronized
    override fun onDownloadComplete() {
        setNewDownloadCount(_newDownloadCountFlow.value + 1)
    }

    @Synchronized
    override fun onNewDownloadAcknowledged() {
        setNewDownloadCount(0)
    }

    // Before the count existed only a boolean was stored, so an unseen download from that version counts as one.
    private fun readPersistedCount(): Int = when {
        preferences.contains(KEY_NEW_DOWNLOAD_COUNT) -> preferences.getInt(KEY_NEW_DOWNLOAD_COUNT, 0)
        preferences.getBoolean(KEY_HAS_NEW_DOWNLOAD, false) -> 1
        else -> 0
    }

    private fun setNewDownloadCount(value: Int) {
        preferences.edit {
            putInt(KEY_NEW_DOWNLOAD_COUNT, value)
            remove(KEY_HAS_NEW_DOWNLOAD)
        }
        _newDownloadCountFlow.value = value
    }

    companion object {
        private const val FILENAME = "com.duckduckgo.downloads.newdownloadstate.prefs"
        private const val KEY_NEW_DOWNLOAD_COUNT = "KEY_NEW_DOWNLOAD_COUNT"
        private const val KEY_HAS_NEW_DOWNLOAD = "KEY_HAS_NEW_DOWNLOAD"
    }
}
