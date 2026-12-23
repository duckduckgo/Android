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

package com.duckduckgo.common.ui.compose.statusindicator

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import com.duckduckgo.common.ui.compose.DaxStatusIndicator
import com.duckduckgo.common.ui.compose.Status
import com.duckduckgo.common.ui.view.StatusIndicatorView

/**
 * Builds the XML [StatusIndicatorView] and the Compose [DaxStatusIndicator] in the same [Status], and passes both to the test's
 * `assertMatchesXml`.
 *
 * Not covered: long text, since both sides take their label from the same string resources; and the rebrand theme overlay, whose
 * indicator colours the Compose theme does not have.
 */
internal class DaxStatusIndicatorParityChecker(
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
        status: Status,
        fontScale: Float? = null,
    ) = assertMatchesXml(
        "dax_status_indicator_$case",
        null,
        fontScale,
        { ctx ->
            StatusIndicatorView(ctx).apply {
                setStatus(status.toViewStatus())
                layoutParams = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            }
        },
        { DaxStatusIndicator(status = status) },
    )

    private fun Status.toViewStatus(): StatusIndicatorView.Status = when (this) {
        Status.AlwaysOn -> StatusIndicatorView.Status.ALWAYS_ON
        Status.On -> StatusIndicatorView.Status.ON
        Status.Off -> StatusIndicatorView.Status.OFF
    }
}
