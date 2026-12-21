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

package com.duckduckgo.networkprotection.impl.exclusion.ui

import android.widget.Button
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.ui.view.button.DaxButtonGhost
import com.duckduckgo.common.ui.view.button.DaxButtonSecondary
import com.duckduckgo.networkprotection.impl.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class RestoreDefaultProtectionDialogTest {

    @Test
    fun cancelButtonIsSecondaryOnlyWithDialogButtonsEnabled() {
        listOf(false, true).forEach { enabled ->
            Robolectric.buildActivity(FragmentActivity::class.java).use { controller ->
                val activity = controller.get()
                activity.setTheme(CommonR.style.Theme_DuckDuckGo_Light)
                if (enabled) activity.theme.applyStyle(CommonR.style.ThemeOverlay_Rebrand_DialogButtons, true)
                controller.setup()
                val fragment = RestoreDefaultProtectionDialog.instance()
                fragment.showNow(activity.supportFragmentManager, RestoreDefaultProtectionDialog.TAG_RESTORE_DEFAULT_PROTECTION)

                val button = fragment.requireDialog().findViewById<Button>(R.id.restore_default_dialog_action_cancel)
                assertEquals(activity.getString(R.string.netpExclusionListManuallyCTACancel), button.text.toString())
                assertTrue(if (enabled) button is DaxButtonSecondary else button is DaxButtonGhost)
                button.performClick()
                activity.supportFragmentManager.executePendingTransactions()
                assertFalse(fragment.isAdded)
            }
        }
    }
}
