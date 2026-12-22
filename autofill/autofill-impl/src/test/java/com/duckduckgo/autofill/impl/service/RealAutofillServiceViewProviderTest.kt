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

package com.duckduckgo.autofill.impl.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BlendMode
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Size
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.Renderer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.autofill.impl.R
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.feature.toggles.api.Toggle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.util.ReflectionHelpers
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class RealAutofillServiceViewProviderTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val appBuildConfig = mock<AppBuildConfig>()
    private val brandToggles = mock<AppBrandDesignUpdateToggles>()
    private val daxLogo = mock<Toggle>()
    private val testee = RealAutofillServiceViewProvider(appBuildConfig, brandToggles)
    private val legacyIcon = R.drawable.ic_dax_silhouette_primary_24

    @Test
    fun whenDaxLogoIsEnabledThenInlineSuggestionUsesFullColourDax() {
        val icon = inlineIcon(daxLogoEnabled = true)

        assertEquals(CommonR.drawable.ic_dax_icon, icon.resId)
        assertEquals(BlendMode.DST, ReflectionHelpers.callInstanceMethod<BlendMode>(icon, "getTintBlendMode"))
    }

    @Test
    fun whenDaxLogoIsDisabledThenInlineSuggestionUsesProvidedIcon() {
        assertEquals(legacyIcon, inlineIcon(daxLogoEnabled = false).resId)
    }

    private fun inlineIcon(daxLogoEnabled: Boolean): Icon {
        whenever(appBuildConfig.sdkInt).thenReturn(Build.VERSION.SDK_INT)
        whenever(brandToggles.daxLogo()).thenReturn(daxLogo)
        whenever(daxLogo.isEnabled()).thenReturn(daxLogoEnabled)
        val spec = InlinePresentationSpec.Builder(Size(40, 40), Size(320, 80))
            .setStyle(Renderer.getSupportedInlineUiVersionsAsBundle())
            .build()
        val pendingIntent = PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
        val presentation = requireNotNull(testee.createInlinePresentation(context, pendingIntent, "Saved login", "Example", legacyIcon, spec))
        return presentation.slice.items.single { it.format == "image" }.icon
    }
}
