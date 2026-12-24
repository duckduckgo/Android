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

package com.duckduckgo.common.ui.compose.pill

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import com.duckduckgo.common.ui.isRebrandAreaEnabled
import com.duckduckgo.common.ui.view.DaxYellowPill
import com.duckduckgo.mobile.android.R

/**
 * Builds the XML [DaxYellowPill] and the Compose [DaxPill] with the same label, and passes both to the test's `assertMatchesXml`.
 *
 * The badges rebrand is pinned off on both sides: the harness theme carries no badges rebrand overlay, and the Compose pill has no
 * rebrand path. Not covered: the rebrand pill, which Compose does not draw.
 */
internal class DaxPillParityChecker(
    private val assertMatchesXml: (
        name: String,
        width: Dp?,
        fontScale: Float?,
        xml: (Context) -> View,
        compose: @Composable () -> Unit,
    ) -> Unit,
) {

    fun check(
        case: String,
        text: String,
        fontScale: Float? = null,
    ) = assertMatchesXml(
        "dax_pill_$case",
        null,
        fontScale,
        { ctx ->
            check(!ctx.isRebrandAreaEnabled(R.attr.daxRebrandBadges)) { "The badges rebrand must be off on both sides" }
            DaxYellowPill(ctx).apply {
                this.text = text
                layoutParams = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            }
        },
        { DaxPill(text = text) },
    )
}
