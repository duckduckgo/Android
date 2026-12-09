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

package com.duckduckgo.duckchat.impl.ask

import android.annotation.SuppressLint
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.Streaming
import retrofit2.http.Url
import java.util.concurrent.TimeUnit
import javax.inject.Named

interface AskImageService {

    // The HTTP cache is kept when the user clears their browsing data, so the image must stay out of it.
    @Headers("Cache-Control: no-store")
    @Streaming
    @GET
    fun getImage(
        @Header("Cookie") cookie: String?,
        @Header("User-Agent") userAgent: String?,
        @Url url: String,
    ): Call<ResponseBody>
}

@BindingContainer
@ContributesTo(AppScope::class)
object AskImageServiceModule {
    @SuppressLint("NoRetrofitCreateMethodCallDetector")
    @Provides
    @SingleIn(AppScope::class)
    fun provideAskImageService(
        @Named("api") okHttpClient: () -> OkHttpClient,
        @Named("api") retrofit: Retrofit,
    ): AskImageService {
        // OkHttp keeps a Cookie header set on the request across a redirect to another site, so AskImageFetcher follows redirects itself.
        val withoutRedirects = lazy {
            okHttpClient().newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                // Covers reading the body too, so a server that trickles bytes cannot hold the download open.
                .callTimeout(30, TimeUnit.SECONDS)
                // Retrofit reads a non-2xx body whole into memory, past the fetcher's byte cap. Only the status and headers are used.
                .addInterceptor { chain ->
                    val response = chain.proceed(chain.request())
                    if (response.isSuccessful) {
                        response
                    } else {
                        response.close()
                        response.newBuilder().body(ByteArray(0).toResponseBody()).build()
                    }
                }
                .build()
        }
        return retrofit.newBuilder()
            .callFactory { withoutRedirects.value.newCall(it) }
            .build()
            .create(AskImageService::class.java)
    }
}
