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

import android.view.View
import com.duckduckgo.app.browser.R
import kotlinx.coroutines.flow.StateFlow

/** Where the tab's input card sits, and whether it is sliding there ([animate]) or was placed without animating. */
internal data class InputCardPlacementChange(
    val placement: InputCardPlacement,
    val animate: Boolean,
)

/**
 * Hangs a tab's [InputCardPlacementChange]s on that tab's view tree, the way the `ViewTree*Owner` helpers do. The New
 * Tab Page is a view created by a plugin and injected in another scope than the tab's input, so the tab's own view tree
 * is what both share, and each tab sees only its own card.
 */
internal object ViewTreeInputCardPlacement {
    fun set(root: View, placement: StateFlow<InputCardPlacementChange>) {
        root.setTag(R.id.viewTreeInputCardPlacement, placement)
    }

    @Suppress("UNCHECKED_CAST")
    fun find(view: View): StateFlow<InputCardPlacementChange>? {
        var current: View? = view
        while (current != null) {
            (current.getTag(R.id.viewTreeInputCardPlacement) as? StateFlow<InputCardPlacementChange>)?.let { return it }
            current = current.parent as? View
        }
        return null
    }
}
