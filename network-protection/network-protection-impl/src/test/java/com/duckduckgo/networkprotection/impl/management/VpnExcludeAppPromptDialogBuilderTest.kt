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

package com.duckduckgo.networkprotection.impl.management

import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.ui.view.button.DaxButtonGhost
import com.duckduckgo.common.ui.view.button.DaxButtonPrimary
import com.duckduckgo.common.ui.view.button.DaxButtonSecondary
import com.duckduckgo.networkprotection.impl.R
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowDialog
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class VpnExcludeAppPromptDialogBuilderTest {

    @Test
    fun whenDialogButtonsToggleOnThenButtonsStackFullWidthAsPrimaryThenSecondary() {
        val buttons = shownButtons(brandDialogButtons = true)
        val layout = buttons.first().parent as ViewGroup

        assertEquals(listOf(DaxButtonPrimary::class, DaxButtonSecondary::class), buttons.map { it::class })
        buttons.forEach { assertEquals(layout.width - layout.paddingStart - layout.paddingEnd, it.width) }
        val (above, below) = buttons
        assertEquals(layout.dp(8), (below.top + below.insetTop) - (above.bottom - above.insetBottom))
        val content = layout.parent as ViewGroup
        assertEquals(layout.dp(24), content.height - layout.top - below.bottom + below.insetBottom)
    }

    @Test
    fun whenDialogButtonsToggleOffThenButtonsStayGhostAndWrapTheirLabels() {
        val buttons = shownButtons(brandDialogButtons = false)
        val layout = buttons.first().parent as ViewGroup

        assertTrue(buttons.all { it is DaxButtonGhost })
        assertTrue(buttons.all { it.width < layout.width })
    }

    @Test
    fun whenDialogButtonsToggleOnThenButtonsReportPositionAndCheckboxThenDismiss() {
        var clicked: Pair<Int, Boolean>? = null
        val buttons = shownButtons(brandDialogButtons = true) { position, dontShow -> clicked = position to dontShow }
        val dialog = ShadowDialog.getLatestDialog()
        dialog.findViewById<android.widget.CheckBox>(R.id.vpnDontShowAgainMessage).isChecked = true

        buttons[1].performClick()

        assertEquals(1 to true, clicked)
        assertFalse(dialog.isShowing)
    }

    private fun shownButtons(
        brandDialogButtons: Boolean,
        onClick: (Int, Boolean) -> Unit = { _, _ -> },
    ): List<MaterialButton> {
        // The app applies the brand button overlay (4dp insets) with the theme toggle, which dialogButtons() ships alongside.
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), CommonR.style.Theme_DuckDuckGo_Light).apply {
            theme.applyStyle(CommonR.style.ThemeOverlay_Rebrand, true)
            if (brandDialogButtons) theme.applyStyle(CommonR.style.ThemeOverlay_Rebrand_DialogButtons, true)
        }
        VpnExcludeAppPromptDialogBuilder(context)
            .setTitle(R.string.netpManagementExcludeAppPromptTitle)
            .setMessage(R.string.netpManagementExcludeAppPromptSubtitle)
            .setStackedButtons(
                listOf(R.string.netpManagementExcludeAppPromptActionDisableOne, R.string.netpManagementExcludeAppPromptActionDisableAll),
            )
            .addEventListener(
                object : VpnExcludeAppPromptDialogBuilder.EventListener() {
                    override fun onButtonClicked(position: Int, dontShow: Boolean) = onClick(position, dontShow)
                },
            )
            .show()
        val root = ShadowDialog.getLatestDialog().window!!.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(root.dp(320), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        return root.findViewById<ViewGroup>(R.id.vpnExcludeAppPromptDialogButtonLayout).children.filterIsInstance<MaterialButton>().toList()
    }

    private fun View.dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
