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

package com.duckduckgo.common.ui.compose.button

import android.content.Context
import android.util.AttributeSet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.duckduckgo.common.ui.view.button.DaxButton
import com.duckduckgo.common.ui.view.button.DaxButtonDestructiveSecondary
import com.duckduckgo.mobile.android.R
import org.junit.Test
import org.robolectric.Robolectric

class DaxDestructiveGhostSecondaryButtonParityTest(isDark: Boolean) : DaxButtonParityTest(isDark) {

    override val variantName = "destructive_ghost_secondary"

    override fun xmlButton(context: Context, attrs: AttributeSet?): DaxButton = DaxButtonDestructiveSecondary(context, attrs)

    @Composable
    override fun ComposeButton(text: String, size: DaxButtonSize, modifier: Modifier, icon: Int?) = DaxDestructiveGhostSecondaryButton(
        text = text,
        onClick = {},
        modifier = modifier,
        size = size,
        leadingIconPainter = icon?.let { painterResource(it) },
    )

    @Test
    fun small() = assertMatchesXml(
        name = "dax_destructive_ghost_secondary_button_small",
        xml = { DaxButtonDestructiveSecondary(it, null).apply { text = "Button" } },
        compose = { DaxDestructiveGhostSecondaryButton(text = "Button", onClick = {}) },
    )

    @Test
    fun large() = assertMatchesXml(
        name = "dax_destructive_ghost_secondary_button_large",
        xml = {
            val attrs = Robolectric.buildAttributeSet().addAttribute(R.attr.daxButtonSize, "large").build()
            DaxButtonDestructiveSecondary(it, attrs).apply { text = "Button" }
        },
        compose = { DaxDestructiveGhostSecondaryButton(text = "Button", onClick = {}, size = DaxButtonSize.Large) },
    )

    @Test
    fun disabled() = assertMatchesXml(
        name = "dax_destructive_ghost_secondary_button_disabled",
        xml = {
            DaxButtonDestructiveSecondary(it, null).apply {
                text = "Button"
                isEnabled = false
            }
        },
        compose = { DaxDestructiveGhostSecondaryButton(text = "Button", onClick = {}, enabled = false) },
    )
}
