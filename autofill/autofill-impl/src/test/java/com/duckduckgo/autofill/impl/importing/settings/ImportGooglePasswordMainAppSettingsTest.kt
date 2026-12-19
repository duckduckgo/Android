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

package com.duckduckgo.autofill.impl.importing.settings

import android.os.Bundle
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.autofill.impl.importing.InSettingsPasswordImportPromoRules
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialog.ImportPasswordsDialog
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialog.ImportPasswordsDialog.Companion.KEY_IMPORT_SUCCESS
import com.duckduckgo.common.test.CoroutineTestRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class ImportGooglePasswordMainAppSettingsTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val promoRules: InSettingsPasswordImportPromoRules = mock {
        onBlocking { canShowPromo() } doReturn true
    }

    @Test
    fun whenSuccessfulImportReportedToScreenThatDidNotStartItThenImportRowHidden() {
        val activity = Robolectric.buildActivity(SettingsHostActivity::class.java).setup().get()
        val row = ImportGooglePasswordMainAppSettings(
            pixel = mock(),
            autofillStore = mock(),
            dispatchers = coroutineTestRule.testDispatcherProvider,
            promoRules = promoRules,
            activity = activity,
        ).getView(activity)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(row.isVisible)

        activity.supportFragmentManager.setFragmentResult(
            ImportPasswordsDialog.resultKey(tabId = "ImportGooglePasswordsDialog"),
            bundleOf(KEY_IMPORT_SUCCESS to true),
        )
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(row.isVisible)
    }
}

class SettingsHostActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(CommonR.style.Theme_DuckDuckGo_Light)
        super.onCreate(savedInstanceState)
    }
}
