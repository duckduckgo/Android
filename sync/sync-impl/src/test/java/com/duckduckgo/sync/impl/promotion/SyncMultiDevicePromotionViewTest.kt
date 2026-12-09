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

package com.duckduckgo.sync.impl.promotion

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.browser.ui.promo.PromoMiniMessageView
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.ui.view.MiniMessageView
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.promotion.bookmarks.SyncBookmarksMultiDevicePromotion
import com.duckduckgo.sync.impl.promotion.bookmarks.SyncBookmarksMultiDevicePromotionPlugin
import com.duckduckgo.sync.impl.promotion.passwords.SyncPasswordsMultiDevicePromotion
import com.duckduckgo.sync.impl.promotion.passwords.SyncPasswordsMultiDevicePromotionPlugin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SyncMultiDevicePromotionViewTest {
    private val brandDesign = FakeFeatureToggleFactory.create(AppBrandDesignUpdateToggles::class.java)
    private val context: Context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), CommonR.style.Theme_DuckDuckGo_Light)

    @Test
    fun toggleSwitchesTheVisibleRendererForBothPromos() = runTest {
        val bookmarksPlugin = SyncBookmarksMultiDevicePromotionPlugin(
            object : SyncBookmarksMultiDevicePromotion {
                override suspend fun canShowPromotion(savedBookmarks: Int) = true
            },
            brandDesign,
        )
        val passwordsPlugin = SyncPasswordsMultiDevicePromotionPlugin(
            object : SyncPasswordsMultiDevicePromotion {
                override suspend fun canShowPromotion(savedPasswords: Int) = true
            },
            brandDesign,
        )

        for (enabled in listOf(false, true)) {
            brandDesign.miniMessage().setRawStoredState(State(enable = enabled))
            val bookmarks = requireNotNull(bookmarksPlugin.getView(context, 1))
            val passwords = requireNotNull(passwordsPlugin.getView(context, 1))

            for (promo in listOf(bookmarks, passwords)) {
                assertEquals(
                    if (enabled) View.GONE else View.VISIBLE,
                    promo.findViewById<PromoMiniMessageView>(R.id.promoMessage).visibility,
                )
                assertEquals(
                    if (enabled) View.VISIBLE else View.GONE,
                    promo.findViewById<MiniMessageView>(R.id.miniMessage).visibility,
                )
            }
        }
    }
}
