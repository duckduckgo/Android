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

package com.duckduckgo.duckchat.impl.ui.nativeinput.views

import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.ToggleSelection

internal sealed interface ToggleSync {
    data class Follow(val selection: ToggleSelection) : ToggleSync
    data class KeepPick(val selection: ToggleSelection) : ToggleSync
}

internal class ToggleSelectionSync {
    private var pending: ToggleSelection? = null

    fun reset() {
        pending = null
    }

    fun selectionToStore(picked: ToggleSelection, state: NativeInputState?): ToggleSelection? = when {
        state == null -> {
            pending = picked
            null
        }
        !state.toggleVisible -> null
        else -> {
            pending = picked.takeIf { it != state.toggleSelection }
            picked
        }
    }

    fun onState(state: NativeInputState): ToggleSync {
        val picked = pending
        if (picked != null && state.toggleVisible && state.toggleSelection != picked) return ToggleSync.KeepPick(picked)
        pending = null
        return ToggleSync.Follow(state.toggleSelection)
    }
}
