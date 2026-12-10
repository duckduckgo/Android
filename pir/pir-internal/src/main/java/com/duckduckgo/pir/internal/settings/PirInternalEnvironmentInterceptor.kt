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

package com.duckduckgo.pir.internal.settings

import com.duckduckgo.app.global.api.ApiInterceptorPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pir.impl.service.DbpService
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import logcat.logcat
import okhttp3.Interceptor
import okhttp3.Interceptor.Chain
import okhttp3.Response
import javax.inject.Inject

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<ApiInterceptorPlugin>(),
)
class PirInternalEnvironmentInterceptor @Inject constructor(
    private val store: PirInternalSettingsDataStore,
) : ApiInterceptorPlugin, Interceptor {
    override fun getInterceptor(): Interceptor = this

    override fun intercept(chain: Chain): Response {
        val request = chain.request()
        if (request.url.host != DbpService.DBP_PRODUCTION_HOST) return chain.proceed(request)

        val environmentHost = store.environment.dbpHost
        if (environmentHost == request.url.host) return chain.proceed(request)

        val url = request.url.newBuilder().host(environmentHost).build()
        logcat { "PIR-ENV: ${request.url.encodedPath} sent to $environmentHost" }
        return chain.proceed(request.newBuilder().url(url).build())
    }
}
