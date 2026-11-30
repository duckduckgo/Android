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

package com.duckduckgo.common.utils.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * The Cookie header value for a URL, or null to send none. Tag it on a request (`Request.Builder.tag(CookieSource::class.java, …)`
 * or a Retrofit `@Tag` parameter) handled by a client with [CookieSourceInterceptor].
 */
fun interface CookieSource {
    fun cookieHeader(url: String): String?
}

/**
 * Sets the Cookie header of each request a call sends, redirects included, from the [CookieSource] tagged on it. A Cookie
 * header set on the first request would follow a redirect to another host, because OkHttp only strips Authorization there.
 * Add it with `addNetworkInterceptor`: an application interceptor runs once per call and never sees the redirects.
 */
class CookieSourceInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val cookieSource = request.tag(CookieSource::class.java) ?: return chain.proceed(request)
        val cookie = cookieSource.cookieHeader(request.url.toString())
        val headers = request.headers.newBuilder().removeAll("Cookie").apply {
            // The WebView's cookie store can hold non-ASCII values, which OkHttp's checked header() rejects by throwing.
            if (cookie != null) addUnsafeNonAscii("Cookie", cookie)
        }.build()
        return chain.proceed(request.newBuilder().headers(headers).build())
    }
}
