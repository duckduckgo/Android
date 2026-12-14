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

package com.duckduckgo.pir.impl.vpnbypass

import android.content.Context
import android.os.Build
import android.webkit.WebSettings
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.resume

interface WebViewProxyOverride {
    suspend fun set(port: Int)
    suspend fun clear()
}

@ContributesBinding(AppScope::class)
class RealWebViewProxyOverride @Inject constructor(
    private val context: Context,
    private val dispatcherProvider: DispatcherProvider,
) : WebViewProxyOverride {

    override suspend fun set(port: Int) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) throw IllegalStateException("proxy override unsupported")
        ensureWebViewStarted()
        suspendCancellableCoroutine { continuation ->
            val config = ProxyConfig.Builder().addProxyRule("127.0.0.1:$port").build()
            ProxyController.getInstance().setProxyOverride(config, { it.run() }) { continuation.resume(Unit) }
        }
    }

    override suspend fun clear() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        ensureWebViewStarted()
        suspendCancellableCoroutine { continuation ->
            ProxyController.getInstance().clearProxyOverride({ it.run() }) { continuation.resume(Unit) }
        }
    }

    private suspend fun ensureWebViewStarted() {
        withContext(dispatcherProvider.main()) { WebSettings.getDefaultUserAgent(context) }
    }
}

fun interface PirVpnBypassPlatformSupport {
    fun isSupported(): Boolean
}

@ContributesBinding(AppScope::class)
class RealPirVpnBypassPlatformSupport @Inject constructor() : PirVpnBypassPlatformSupport {
    override fun isSupported(): Boolean =
        Build.VERSION.SDK_INT >= 29 && WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
}
