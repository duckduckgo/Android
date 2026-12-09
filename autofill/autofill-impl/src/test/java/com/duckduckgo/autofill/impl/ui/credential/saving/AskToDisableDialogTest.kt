package com.duckduckgo.autofill.impl.ui.credential.saving

import android.content.DialogInterface
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.children
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.autofill.api.AutofillEventListener
import com.duckduckgo.autofill.impl.R
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames
import com.duckduckgo.autofill.impl.store.InternalAutofillStore
import com.duckduckgo.autofill.impl.ui.credential.saving.declines.AutofillDeclineCounter
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.ui.view.button.DaxButtonPrimary
import com.duckduckgo.common.ui.view.button.DaxButtonSecondary
import com.duckduckgo.common.utils.DispatcherProvider
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class AskToDisableDialogTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val pixel: Pixel = mock()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dispatchers: DispatcherProvider = coroutineTestRule.testDispatcherProvider
    private val declineCounter: AutofillDeclineCounter = mock()
    private val autofillStore: InternalAutofillStore = mock()
    private val appCoroutineScope: CoroutineScope = coroutineTestRule.testScope
    private val callback: AutofillEventListener = mock()

    private val testee = AskToDisableDialog(
        pixel = pixel,
        dispatchers = dispatchers,
        declineCounter = declineCounter,
        autofillStore = autofillStore,
        autofillCallback = callback,
        appCoroutineScope = appCoroutineScope,
        context = context,
    )

    @Test
    fun whenUserChoosesToDisableAutofillThenStoreUpdatedToFalse() {
        testee.onDisableAutofill(callback)
        verify(autofillStore).autofillEnabled = false
    }

    @Test
    fun whenUserChoosesToDisableAutofillThenDeclineCounterDisabled() = runTest {
        testee.onDisableAutofill(callback)
        verify(declineCounter).disableDeclineCounter()
    }

    @Test
    fun whenUserChoosesToDisableAutofillThenPageRefreshRequested() = runTest {
        testee.onDisableAutofill(callback)
        verify(callback).onAutofillStateChange()
    }

    @Test
    fun whenUserChoosesToKeepUsingAutofillThenDeclineCounterDisabled() = runTest {
        testee.onKeepUsingAutofill()
        verify(declineCounter).disableDeclineCounter()
    }

    @Test
    fun whenDialogButtonsToggleOnThenPromptIsATextAlertWithSecondaryThenPrimary() {
        dialogFor(brandDialogButtons = true).showPrompt()

        val dialog = ShadowDialog.getLatestDialog()
        assertEquals(
            context.getString(R.string.autofillDisableAutofillPromptTitle),
            dialog.findViewById<TextView>(CommonR.id.textAlertDialogTitle).text.toString(),
        )
        val buttons = dialog.findViewById<ViewGroup>(CommonR.id.textAlertDialogButtonContainer).children.filterIsInstance<MaterialButton>().toList()
        assertEquals(
            listOf(
                R.string.autofillDisableAutofillPromptNegativeButton,
                R.string.autofillDisableAutofillPromptPositiveButton,
            ).map { context.getString(it) },
            buttons.map { it.text.toString() },
        )
        assertTrue(buttons[0] is DaxButtonSecondary)
        assertTrue(buttons[1] is DaxButtonPrimary)
    }

    @Test
    fun whenDialogButtonsToggleOnAndUserKeepsSavingThenKeepUsingCallbackRuns() = assertKeepSaving(brandDialogButtons = true)

    @Test
    fun whenDialogButtonsToggleOffAndUserKeepsSavingThenKeepUsingCallbackRuns() = assertKeepSaving(brandDialogButtons = false)

    @Test
    fun whenDialogButtonsToggleOnAndUserDisablesThenDisableCallbackRuns() = assertDisable(brandDialogButtons = true)

    @Test
    fun whenDialogButtonsToggleOffAndUserDisablesThenDisableCallbackRuns() = assertDisable(brandDialogButtons = false)

    @Test
    fun whenDialogButtonsToggleOnAndUserCancelsThenDismissedPixelFires() = assertCancel(brandDialogButtons = true)

    @Test
    fun whenDialogButtonsToggleOffAndUserCancelsThenDismissedPixelFires() = assertCancel(brandDialogButtons = false)

    @Test
    fun whenDialogButtonsToggleOffThenPromptIsThePlatformAlertDialog() {
        dialogFor(brandDialogButtons = false).showPrompt()

        val dialog = ShadowDialog.getLatestDialog()
        assertTrue(dialog is AlertDialog)
        assertNull(dialog.findViewById<TextView>(CommonR.id.textAlertDialogTitle))
    }

    private fun assertKeepSaving(brandDialogButtons: Boolean) = runTest {
        dialogFor(brandDialogButtons).showPrompt()

        clickPromptButton(R.string.autofillDisableAutofillPromptPositiveButton, DialogInterface.BUTTON_POSITIVE)

        verify(declineCounter).disableDeclineCounter()
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_DECLINE_PROMPT_TO_DISABLE_AUTOFILL_KEEP_USING)
    }

    private fun assertDisable(brandDialogButtons: Boolean) {
        dialogFor(brandDialogButtons).showPrompt()

        clickPromptButton(R.string.autofillDisableAutofillPromptNegativeButton, DialogInterface.BUTTON_NEGATIVE)

        verify(autofillStore).autofillEnabled = false
        verify(callback).onAutofillStateChange()
        verify(pixel).fire(AutofillPixelNames.AUTOFILL_DECLINE_PROMPT_TO_DISABLE_AUTOFILL_DISABLE)
    }

    private fun assertCancel(brandDialogButtons: Boolean) {
        dialogFor(brandDialogButtons).showPrompt()

        ShadowDialog.getLatestDialog().cancel()
        shadowOf(Looper.getMainLooper()).idle()

        verify(pixel).fire(AutofillPixelNames.AUTOFILL_DECLINE_PROMPT_TO_DISABLE_AUTOFILL_DISMISSED)
    }

    private fun dialogFor(brandDialogButtons: Boolean): AskToDisableDialog {
        val themed = ContextThemeWrapper(context, CommonR.style.Theme_DuckDuckGo_Light).apply {
            if (brandDialogButtons) theme.applyStyle(CommonR.style.ThemeOverlay_Rebrand_DialogButtons, true)
        }
        return AskToDisableDialog(themed, pixel, dispatchers, declineCounter, autofillStore, callback, appCoroutineScope)
    }

    private fun clickPromptButton(textId: Int, legacyButton: Int) {
        val dialog = ShadowDialog.getLatestDialog()
        val text = context.getString(textId)
        val container = dialog.findViewById<ViewGroup>(CommonR.id.textAlertDialogButtonContainer)
        val button = container?.children?.filterIsInstance<Button>()?.single { it.text == text }
            ?: (dialog as AlertDialog).getButton(legacyButton)
        assertEquals(text, button.text.toString())
        button.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }
}
