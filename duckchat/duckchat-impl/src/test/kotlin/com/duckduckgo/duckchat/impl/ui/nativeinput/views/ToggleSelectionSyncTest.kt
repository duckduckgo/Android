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
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InputContext
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InputMode
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.ToggleSelection.DUCK_AI
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.ToggleSelection.SEARCH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToggleSelectionSyncTest {

    private val sync = ToggleSelectionSync()

    @Test
    fun `an older state does not undo a pick made after it`() {
        assertEquals(DUCK_AI, sync.selectionToStore(DUCK_AI, toggleState(SEARCH)))

        assertEquals(ToggleSync.KeepPick(DUCK_AI), sync.onState(toggleState(SEARCH)))
    }

    @Test
    fun `the state is followed again once it reports the pick`() {
        sync.selectionToStore(DUCK_AI, toggleState(SEARCH))
        sync.onState(toggleState(SEARCH))

        assertEquals(ToggleSync.Follow(DUCK_AI), sync.onState(toggleState(DUCK_AI)))
        assertEquals(ToggleSync.Follow(SEARCH), sync.onState(toggleState(SEARCH)))
    }

    @Test
    fun `a pick made before any state is known is kept and stored when the toggle shows`() {
        assertNull(sync.selectionToStore(DUCK_AI, null))

        assertEquals(ToggleSync.KeepPick(DUCK_AI), sync.onState(toggleState(SEARCH)))
        assertEquals(ToggleSync.Follow(DUCK_AI), sync.onState(toggleState(DUCK_AI)))
    }

    @Test
    fun `a pick made before any state is known yields to a state with the toggle hidden`() {
        sync.selectionToStore(DUCK_AI, null)

        assertEquals(ToggleSync.Follow(SEARCH), sync.onState(searchOnlyState()))
    }

    @Test
    fun `a pick is not stored while the toggle is hidden`() {
        assertNull(sync.selectionToStore(DUCK_AI, searchOnlyState()))

        assertEquals(ToggleSync.Follow(SEARCH), sync.onState(searchOnlyState()))
    }

    @Test
    fun `a pick that matches the state leaves later states in charge`() {
        assertEquals(DUCK_AI, sync.selectionToStore(DUCK_AI, toggleState(DUCK_AI)))

        assertEquals(ToggleSync.Follow(SEARCH), sync.onState(toggleState(SEARCH)))
    }

    @Test
    fun `reset drops a pending pick`() {
        sync.selectionToStore(DUCK_AI, toggleState(SEARCH))

        sync.reset()

        assertEquals(ToggleSync.Follow(SEARCH), sync.onState(toggleState(SEARCH)))
    }

    private fun toggleState(selection: NativeInputState.ToggleSelection) = NativeInputState(
        inputMode = InputMode.SEARCH_AND_DUCK_AI,
        inputContext = InputContext.BROWSER,
        toggleSelection = selection,
    )

    private fun searchOnlyState() = NativeInputState(
        inputMode = InputMode.SEARCH_ONLY,
        inputContext = InputContext.BROWSER,
        toggleSelection = SEARCH,
    )
}
