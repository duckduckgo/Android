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

package com.duckduckgo.common.ui.compose.settingslistitem

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.compose.Status
import com.duckduckgo.common.ui.compose.listitem.DaxSettingsListItem
import com.duckduckgo.common.ui.isRebrandAreaEnabled
import com.duckduckgo.common.ui.view.StatusIndicatorView
import com.duckduckgo.common.ui.view.listitem.SettingsListItem
import com.duckduckgo.mobile.android.R
import org.robolectric.Robolectric

/**
 * Builds the XML [SettingsListItem] and the Compose [DaxSettingsListItem] with the same text, leading icon, pill and [Status], and passes
 * both to the test's `assertMatchesXml` inside a 360dp wide parent, since the XML row is `match_parent`. The badges rebrand is pinned off,
 * as in the pill parity test.
 *
 * Not covered:
 * - The disabled state. The XML row has no disabled look: it neither dims nor greys out its children.
 * - The pressed and focused ripple, since the capture is static.
 * - A secondary text and a trailing icon, which only the Compose row has.
 */
internal class DaxSettingsListItemParityChecker(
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
        text: String = "Settings item",
        @DrawableRes leadingIcon: Int? = null,
        pill: String? = null,
        fontScale: Float? = null,
    ) = assertMatchesXml(
        "dax_settings_list_item_$case",
        ParentWidth,
        fontScale,
        { ctx ->
            check(!ctx.isRebrandAreaEnabled(R.attr.daxRebrandBadges)) { "The badges rebrand must be off on both sides" }
            SettingsListItem(
                context = ctx,
                attrs = pill?.let { pillAttributes(text = it) },
            ).apply {
                setPrimaryText(text)
                leadingIcon?.let { setLeadingIconResource(it) }
                statusIndicator().setStatus(status.toViewStatus())
                layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            }
        },
        {
            DaxSettingsListItem(
                primaryText = text,
                inlineContent = pill?.let { pillText -> { Pill(text = pillText) } },
                leadingContent = leadingIcon?.let { icon -> { Icon(painter = painterResource(icon), contentDescription = null) } },
                trailingContent = { StatusIndicator(status = status) },
            )
        },
    )

    private fun pillAttributes(text: String): AttributeSet = Robolectric.buildAttributeSet()
        .addAttribute(R.attr.pillIcon, "true")
        .addAttribute(R.attr.pillText, text)
        .build()

    private fun SettingsListItem.statusIndicator(): StatusIndicatorView =
        findViewById(R.id.statusIndicator)

    private fun Status.toViewStatus(): StatusIndicatorView.Status = when (this) {
        Status.AlwaysOn -> StatusIndicatorView.Status.ALWAYS_ON
        Status.On -> StatusIndicatorView.Status.ON
        Status.Off -> StatusIndicatorView.Status.OFF
    }

    private companion object {
        val ParentWidth = 360.dp
    }
}
