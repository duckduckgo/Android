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

package com.duckduckgo.app.browser.webview

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Whether the browser tab serves its page bridges with legacy JavaScript interfaces instead of WebMessageListeners.
 *
 * The value is read once per process, so every WebView and every code path agrees on it, and a remote change takes
 * effect on the next process start. It is warmed off the main thread at startup because the bridges must be registered
 * synchronously when the WebView is created.
 */
/**
 * Serves the blob download and clipboard bridges to the page through addJavascriptInterface instead of
 * WebMessageListeners. Adding a WebMessageListener while a page is posting can crash the WebView, and the
 * legacy bridges are registered once, before the first load, so nothing is ever added to a live page.
 */
@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = "webViewLegacyMessaging",
)
interface WebViewLegacyMessagingFeature {

    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun self(): Toggle
}

interface WebViewLegacyMessaging {
    fun isEnabled(): Boolean
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<WebViewLegacyMessaging>())
@ContributesIntoSet(AppScope::class, binding = binding<MainProcessLifecycleObserver>())
class RealWebViewLegacyMessaging @Inject constructor(
    private val feature: WebViewLegacyMessagingFeature,
    private val dispatchers: DispatcherProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : WebViewLegacyMessaging, MainProcessLifecycleObserver {

    private val enabled by lazy { feature.self().isEnabled() }

    override fun isEnabled(): Boolean = enabled

    override fun onCreate(owner: LifecycleOwner) {
        appCoroutineScope.launch(dispatchers.io()) { enabled }
    }
}
