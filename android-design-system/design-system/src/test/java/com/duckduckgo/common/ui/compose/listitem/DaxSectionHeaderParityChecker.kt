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

package com.duckduckgo.common.ui.compose.listitem

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.view.listitem.SectionHeaderListItem
import com.duckduckgo.mobile.android.R
import org.robolectric.Robolectric

/**
 * Builds the XML [SectionHeaderListItem] and the Compose [DaxSectionHeader] with the same title, and passes both to the test's
 * `assertMatchesXml`.
 *
 * Not covered: a disabled overflow icon, since the XML header has no way to disable it.
 */
internal class DaxSectionHeaderParityChecker(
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
        title: String,
        showOverflowMenu: Boolean = false,
        fontScale: Float? = null,
    ) = assertMatchesXml(
        "dax_section_header_$case",
        SCREEN_WIDTH,
        fontScale,
        { ctx ->
            val attributes = Robolectric.buildAttributeSet()
                .addAttribute(R.attr.showOverflowMenu, showOverflowMenu.toString())
                .build()
            SectionHeaderListItem(ctx, attributes).apply {
                primaryText = title
                layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            }
        },
        {
            if (showOverflowMenu) {
                DaxSectionHeader(
                    title = title,
                    overflowMenuContentDescription = OVERFLOW_MENU_DESCRIPTION,
                ) {
                    DaxDefaultItem(text = OVERFLOW_MENU_ITEM, onClick = {})
                }
            } else {
                DaxSectionHeader(title = title)
            }
        },
    )

    private companion object {
        val SCREEN_WIDTH = 360.dp
        const val OVERFLOW_MENU_DESCRIPTION = "More options"
        const val OVERFLOW_MENU_ITEM = "Share"
    }
}
