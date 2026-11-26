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

package com.duckduckgo.common.ui.view.dialog

import android.app.Dialog
import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RadioGroup
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewbinding.ViewBinding
import com.duckduckgo.common.ui.view.button.ButtonType
import com.duckduckgo.common.ui.view.button.DaxButtonDestructive
import com.duckduckgo.common.ui.view.button.DaxButtonGhost
import com.duckduckgo.common.ui.view.button.DaxButtonGhostAlt
import com.duckduckgo.common.ui.view.button.DaxButtonPrimary
import com.duckduckgo.common.ui.view.button.DaxButtonSecondary
import com.duckduckgo.mobile.android.databinding.DialogCustomAlertBinding
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowDialog
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class RebrandDialogButtonsTest {

    private fun context(
        buttons: Boolean,
        spacing: Boolean = false,
        rebrandButtons: Boolean = false,
    ): ContextThemeWrapper =
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), CommonR.style.Theme_DuckDuckGo_Light).apply {
            if (rebrandButtons) theme.applyStyle(CommonR.style.ThemeOverlay_Rebrand, true)
            if (spacing) theme.applyStyle(CommonR.style.ThemeOverlay_Rebrand_DialogSpacing, true)
            if (buttons) theme.applyStyle(CommonR.style.ThemeOverlay_Rebrand_DialogButtons, true)
        }

    private fun View.dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    private fun shownDialog(show: () -> Unit): Dialog {
        show()
        val dialog = ShadowDialog.getLatestDialog()
        val root = dialog.window!!.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(root.dp(320), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        return dialog
    }

    private fun customContent(context: Context): ViewBinding {
        val content = FrameLayout(context)
        return ViewBinding { content }
    }

    private fun ViewGroup.visibleButtons(): List<MaterialButton> = children.filterIsInstance<MaterialButton>().filter { it.isVisible }.toList()

    private fun ViewGroup.button(text: String): MaterialButton = visibleButtons().single { it.text == text }

    // Stacked variant: top to bottom, every button fills the container and the visible edges of neighbours are 8dp apart.
    // Material's 6dp insets (without the rebrand button overlay) already leave 12dp, and the margin cannot go negative.
    private fun assertStacked(container: ViewGroup, buttons: List<MaterialButton>) {
        val contentWidth = container.width - container.paddingStart - container.paddingEnd
        assertTrue(contentWidth > 0)
        buttons.forEach { assertEquals(contentWidth, it.width) }
        buttons.zipWithNext().forEach { (above, below) ->
            assertTrue(above.bottom <= below.top)
            val visibleGap = (below.top + below.insetTop) - (above.bottom - above.insetBottom)
            assertEquals(maxOf(container.dp(8), above.insetBottom + below.insetTop), visibleGap)
        }
    }

    // Text Alert, Destructive and Radio list variants: one line, sized to the labels, 8dp apart, against the container's end.
    private fun assertRow(container: ViewGroup, start: MaterialButton, end: MaterialButton) {
        assertEquals(start.top, end.top)
        assertEquals(container.dp(8), end.left - start.right)
        assertEquals(container.width - container.paddingEnd, end.right)
        assertTrue(end.width < container.width - container.paddingStart - container.paddingEnd)
    }

    @Test
    fun textDialogShowsSecondaryThenPrimaryInARowOnlyWithToggleOn() {
        listOf(false, true).forEach { enabled ->
            listOf(false, true).forEach { rebrandButtons ->
                val dialog = shownDialog {
                    TextAlertDialogBuilder(context(enabled, rebrandButtons = rebrandButtons))
                        .setTitle("Title")
                        .setMessage("Message")
                        .setPositiveButton("Keep")
                        .setNegativeButton(android.R.string.cancel)
                        .show()
                }
                val container = dialog.findViewById<ViewGroup>(CommonR.id.textAlertDialogButtonContainer)
                val positive = container.button("Keep")
                val negative = container.button(dialog.context.getString(android.R.string.cancel))
                assertTrue(positive is DaxButtonPrimary)
                assertTrue(if (enabled) negative is DaxButtonSecondary else negative is DaxButtonGhost)
                assertRow(container, negative, positive)
                dialog.dismiss()
            }
        }
    }

    @Test
    fun textDialogDestructiveVariantShowsSecondaryThenDestructiveWithToggleOn() {
        listOf(false, true).forEach { enabled ->
            val dialog = shownDialog {
                TextAlertDialogBuilder(context(enabled))
                    .setTitle("Title")
                    .setPositiveButton("Delete", ButtonType.DESTRUCTIVE)
                    .setNegativeButton(android.R.string.cancel, ButtonType.GHOST_ALT)
                    .show()
            }
            val container = dialog.findViewById<ViewGroup>(CommonR.id.textAlertDialogButtonContainer)
            val buttons = container.visibleButtons()
            val expectedNegative = if (enabled) DaxButtonSecondary::class else DaxButtonGhostAlt::class
            assertEquals(listOf(expectedNegative, DaxButtonDestructive::class), buttons.map { it::class })
            assertRow(container, buttons[0], buttons[1])
            dialog.dismiss()
        }
    }

    @Test
    fun textDialogButtonsKeepClickAndDismissWiringWithToggleOn() {
        var positiveClicks = 0
        var negativeClicks = 0
        val listener = object : TextAlertDialogBuilder.EventListener() {
            override fun onPositiveButtonClicked() {
                positiveClicks++
            }

            override fun onNegativeButtonClicked() {
                negativeClicks++
            }
        }
        listOf("Keep" to { positiveClicks }, "Cancel" to { negativeClicks }).forEach { (text, clicks) ->
            val dialog = shownDialog {
                TextAlertDialogBuilder(context(true))
                    .setTitle("Title")
                    .setPositiveButton("Keep")
                    .setNegativeButton(android.R.string.cancel)
                    .addEventListener(listener)
                    .show()
            }
            dialog.findViewById<ViewGroup>(CommonR.id.textAlertDialogButtonContainer).button(text).performClick()
            assertEquals(1, clicks())
            assertFalse(dialog.isShowing)
        }
    }

    @Test
    fun textDialogWithBothTogglesOnKeepsBrandSpacing() {
        listOf(false, true).forEach { rebrandButtons ->
            val dialog = shownDialog {
                TextAlertDialogBuilder(context(buttons = true, spacing = true, rebrandButtons = rebrandButtons))
                    .setTitle("Title")
                    .setPositiveButton("Keep")
                    .setNegativeButton(android.R.string.cancel)
                    .show()
            }
            val container = dialog.findViewById<ViewGroup>(CommonR.id.textAlertDialogButtonContainer)
            val buttons = container.visibleButtons()
            assertEquals(container.dp(24), container.paddingStart)
            assertEquals(container.dp(24), container.paddingEnd)
            assertEquals(container.dp(8), container.paddingTop + buttons.first().insetTop)
            assertEquals(container.dp(24), container.paddingBottom + buttons.last().insetBottom)
            assertRow(container, buttons[0], buttons[1])
            dialog.dismiss()
        }
    }

    @Test
    fun radioDialogKeepsGhostThenPrimaryInARowWithToggleOnAndOff() {
        listOf(false, true).forEach { enabled ->
            listOf(false, true).forEach { spacing ->
                val dialog = shownDialog {
                    RadioListAlertDialogBuilder(context(enabled, spacing = spacing))
                        .setTitle("Title")
                        .setOptions(listOf(android.R.string.copy, android.R.string.paste))
                        .setPositiveButton(android.R.string.ok)
                        .setNegativeButton(android.R.string.cancel)
                        .show()
                }
                val container = dialog.findViewById<ViewGroup>(CommonR.id.radioListAlertDialogButtonContainer)
                val positive = container.button(dialog.context.getString(android.R.string.ok))
                val negative = container.button(dialog.context.getString(android.R.string.cancel))
                assertTrue(positive is DaxButtonPrimary)
                assertTrue(negative is DaxButtonGhost)
                assertRow(container, negative, positive)
                dialog.dismiss()
            }
        }
    }

    @Test
    fun radioDialogSelectingAnOptionEnablesPositiveButtonWithToggleOnAndOff() {
        listOf(false, true).forEach { enabled ->
            val dialog = shownDialog {
                RadioListAlertDialogBuilder(context(enabled))
                    .setTitle("Title")
                    .setOptions(listOf(android.R.string.copy, android.R.string.paste))
                    .setPositiveButton(android.R.string.ok)
                    .setNegativeButton(android.R.string.cancel)
                    .show()
            }
            val container = dialog.findViewById<ViewGroup>(CommonR.id.radioListAlertDialogButtonContainer)
            val positive = container.button(dialog.context.getString(android.R.string.ok))
            assertFalse(positive.isEnabled)
            dialog.findViewById<RadioGroup>(CommonR.id.radioListDialogRadioGroup).check(2)
            assertTrue(positive.isEnabled)
            dialog.dismiss()
        }
    }

    @Test
    fun stackedDialogDefaultButtonsBecomeFullWidthPrimaryThenSecondaryWithToggleOn() {
        listOf(false, true).forEach { enabled ->
            listOf(false, true).forEach { rebrandUpdate ->
                val dialog = shownDialog {
                    StackedAlertDialogBuilder(context(enabled))
                        .setTitle("Title")
                        .setRebrandUpdate(rebrandUpdate)
                        .setStackedButtons(listOf(android.R.string.ok, android.R.string.cancel, android.R.string.paste))
                        .show()
                }
                val layout = dialog.findViewById<ViewGroup>(CommonR.id.stackedAlertDialogButtonLayout)
                val buttons = layout.visibleButtons()
                assertEquals(
                    listOf(android.R.string.ok, android.R.string.cancel, android.R.string.paste).map { dialog.context.getString(it) },
                    buttons.map { it.text.toString() },
                )
                if (enabled) {
                    assertEquals(
                        listOf(DaxButtonPrimary::class, DaxButtonSecondary::class, DaxButtonSecondary::class),
                        buttons.map { it::class },
                    )
                    assertStacked(layout, buttons)
                } else {
                    assertTrue(buttons.all { it is DaxButtonGhost })
                    if (!rebrandUpdate) assertTrue(buttons.all { it.width < layout.width })
                }
                dialog.dismiss()
            }
        }
    }

    @Test
    fun stackedDialogDestructiveButtonsEndWithDestructiveWithToggleOn() {
        val dialog = shownDialog {
            StackedAlertDialogBuilder(context(true))
                .setTitle("Title")
                .setStackedButtons(listOf(android.R.string.ok, android.R.string.cancel, android.R.string.paste))
                .setDestructiveButtons(true)
                .show()
        }
        val layout = dialog.findViewById<ViewGroup>(CommonR.id.stackedAlertDialogButtonLayout)
        val buttons = layout.visibleButtons()
        assertEquals(
            listOf(DaxButtonSecondary::class, DaxButtonSecondary::class, DaxButtonDestructive::class),
            buttons.map { it::class },
        )
        assertStacked(layout, buttons)
        dialog.dismiss()
    }

    @Test
    fun stackedDialogTypedSecondaryButtonsAreAllFullWidthSecondaryWithToggleOn() {
        val dialog = shownDialog {
            StackedAlertDialogBuilder(context(buttons = true))
                .setTitle("Title")
                .setStackedButtons(
                    listOf(android.R.string.ok, android.R.string.cancel, android.R.string.paste).map {
                        StackedButton(it, ButtonType.SECONDARY)
                    },
                )
                .show()
        }
        val layout = dialog.findViewById<ViewGroup>(CommonR.id.stackedAlertDialogButtonLayout)
        val buttons = layout.visibleButtons()
        assertEquals(3, buttons.size)
        assertTrue(buttons.all { it is DaxButtonSecondary })
        assertStacked(layout, buttons)
        dialog.dismiss()
    }

    @Test
    fun stackedDialogExplicitGhostTypesBecomeSecondaryOnlyWithToggleOn() {
        listOf(false, true).forEach { enabled ->
            val dialog = shownDialog {
                StackedAlertDialogBuilder(context(enabled))
                    .setTitle("Title")
                    .setStackedButtons(
                        listOf(
                            StackedButton(android.R.string.ok, ButtonType.PRIMARY),
                            StackedButton(android.R.string.cancel),
                            StackedButton(android.R.string.paste, ButtonType.GHOST_ALT),
                        ),
                    )
                    .show()
            }
            val buttons = dialog.findViewById<ViewGroup>(CommonR.id.stackedAlertDialogButtonLayout).visibleButtons()
            val expected = if (enabled) {
                listOf(DaxButtonPrimary::class, DaxButtonSecondary::class, DaxButtonSecondary::class)
            } else {
                listOf(DaxButtonPrimary::class, DaxButtonGhost::class, DaxButtonGhostAlt::class)
            }
            assertEquals(expected, buttons.map { it::class })
            dialog.dismiss()
        }
    }

    @Test
    fun stackedDialogButtonsReportTheirPositionWithToggleOn() {
        var clicked = -1
        val dialog = shownDialog {
            StackedAlertDialogBuilder(context(true))
                .setTitle("Title")
                .setStackedButtons(listOf(android.R.string.ok, android.R.string.cancel))
                .addEventListener(
                    object : StackedAlertDialogBuilder.EventListener() {
                        override fun onButtonClicked(position: Int) {
                            clicked = position
                        }
                    },
                )
                .show()
        }
        dialog.findViewById<ViewGroup>(CommonR.id.stackedAlertDialogButtonLayout).visibleButtons()[1].performClick()
        assertEquals(1, clicked)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun customDialogShowsSecondaryThenPrimaryInARowOnlyWithToggleOn() {
        listOf(false, true).forEach { enabled ->
            listOf(false, true).forEach { spacing ->
                val dialog = shownDialog {
                    val context = context(enabled, spacing = spacing)
                    CustomAlertDialogBuilder(context)
                        .setTitle("Title")
                        .setView(customContent(context))
                        .setPositiveButton(android.R.string.ok)
                        .setNegativeButton(android.R.string.cancel)
                        .show()
                }
                val positive = dialog.findViewById<MaterialButton>(CommonR.id.customDialogPositiveButton)
                val negative = dialog.findViewById<MaterialButton>(CommonR.id.customDialogNegativeButton)
                val root = positive.parent as ViewGroup
                assertEquals(dialog.context.getString(android.R.string.cancel), negative.text.toString())
                assertTrue(positive is DaxButtonPrimary)
                assertTrue(if (enabled) negative is DaxButtonSecondary else negative is DaxButtonGhost)
                assertEquals(positive.top, negative.top)
                assertEquals(root.dp(8), positive.left - negative.right)
                if (spacing) {
                    // The Flow keeps develop's 16dp gap above and, with dialog spacing, 24dp to the card's end and bottom edges.
                    assertEquals(root.width - root.dp(24), positive.right)
                    assertEquals(root.dp(24), root.height - root.paddingBottom - positive.bottom + positive.insetBottom)
                }
                dialog.dismiss()
            }
        }
    }

    @Test
    fun customDialogSwappedSecondaryButtonKeepsClickAndDismissWiring() {
        var negativeClicks = 0
        val dialog = shownDialog {
            val context = context(true)
            CustomAlertDialogBuilder(context)
                .setTitle("Title")
                .setView(customContent(context))
                .setPositiveButton(android.R.string.ok)
                .setNegativeButton(android.R.string.cancel)
                .addEventListener(
                    object : CustomAlertDialogBuilder.EventListener() {
                        override fun onNegativeButtonClicked() {
                            negativeClicks++
                        }
                    },
                )
                .show()
        }
        dialog.findViewById<MaterialButton>(CommonR.id.customDialogNegativeButton).performClick()
        assertEquals(1, negativeClicks)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun brandDialogSecondarySwapsAnXmlGhostButtonInPlaceOnlyWithToggleOn() {
        listOf(false, true).forEach { enabled ->
            val binding = DialogCustomAlertBinding.inflate(LayoutInflater.from(context(enabled)))
            val ghost = binding.customDialogNegativeButton
            ghost.text = "Not now"
            val container = ghost.parent as ViewGroup
            val index = container.indexOfChild(ghost)
            val params = ghost.layoutParams

            val result = ghost.brandDialogSecondary()

            if (enabled) {
                assertTrue(result is DaxButtonSecondary)
                assertEquals(CommonR.id.customDialogNegativeButton, result.id)
                assertEquals("Not now", result.text.toString())
                assertSame(params, result.layoutParams)
                assertSame(result, container.getChildAt(index))
                assertFalse(ghost.parent != null)
            } else {
                assertSame(ghost, result)
                assertSame(ghost, container.getChildAt(index))
            }
        }
    }

    @Test
    fun brandDialogSecondaryRequiresAParentOnlyWithToggleOn() {
        val unattachedGhost = DaxButtonGhost(context(true), attrs = null)
        val exception = assertThrows(IllegalStateException::class.java) {
            unattachedGhost.brandDialogSecondary()
        }
        assertEquals("brandDialogSecondary requires a DaxButtonGhost with a ViewGroup parent", exception.message)

        val legacyGhost = DaxButtonGhost(context(false), attrs = null)
        assertSame(legacyGhost, legacyGhost.brandDialogSecondary())
    }
}
