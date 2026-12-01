/*
 * Copyright (c) 2021 DuckDuckGo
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

package com.duckduckgo.downloads.impl

import com.duckduckgo.codegen.annotations.ContributesServiceApi
import com.duckduckgo.di.scopes.AppScope
import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.http.GET
import retrofit2.http.HEAD
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.Streaming
import retrofit2.http.Url

@ContributesServiceApi(AppScope::class)
interface DownloadFileService {

    @HEAD
    @Headers("Accept: */*")
    fun getFileDetails(
        @Header("User-Agent") userAgent: String?,
        @Url urlString: String,
    ): Call<Void>?

    @Streaming
    @GET
    @Headers("Accept: */*")
    fun downloadFile(
        @Header("Cookie") cookie: String?,
        @Header("User-Agent") userAgent: String?,
        @Url urlString: String,
    ): Call<ResponseBody>
}
