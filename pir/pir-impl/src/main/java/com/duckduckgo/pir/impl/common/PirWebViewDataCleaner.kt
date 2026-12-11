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

package com.duckduckgo.pir.impl.common

import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

interface PirWebViewDataCleaner {
    fun cleanWebViewData(profile: PirWebViewProfile)
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class RealPirWebViewDataCleaner @Inject constructor(
    @AppCoroutineScope private val coroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
) : PirWebViewDataCleaner {
    private val cookieManager by lazy { CookieManager.getInstance() }
    private val webStorage by lazy { WebStorage.getInstance() }

    override fun cleanWebViewData(profile: PirWebViewProfile) {
        cookieManager.removeAllCookies(null)
        cookieManager.flush()
        webStorage.deleteAllData()

        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            coroutineScope.launch(dispatcherProvider.main()) {
                val webViewProfile = ProfileStore.getInstance().getProfile(profile.profileName) ?: return@launch
                webViewProfile.cookieManager.removeAllCookies(null)
                webViewProfile.cookieManager.flush()
                webViewProfile.webStorage.deleteAllData()
            }
        }
    }
}
