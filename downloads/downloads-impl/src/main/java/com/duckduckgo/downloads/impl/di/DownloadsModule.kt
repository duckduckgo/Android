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

package com.duckduckgo.downloads.impl.di

import android.annotation.SuppressLint
import com.duckduckgo.common.utils.network.CookieSourceInterceptor
import com.duckduckgo.data.store.api.DatabaseProvider
import com.duckduckgo.data.store.api.RoomDatabaseConfig
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.downloads.impl.DownloadFileService
import com.duckduckgo.downloads.store.DownloadsDatabase
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import javax.inject.Named

@BindingContainer
@ContributesTo(AppScope::class)
class DownloadsModule {

    @Provides
    @SingleIn(AppScope::class)
    fun provideDownloadsDatabase(databaseProvider: DatabaseProvider): DownloadsDatabase {
        return databaseProvider.buildRoomDatabase(
            DownloadsDatabase::class.java,
            "downloads.db",
            config = RoomDatabaseConfig(
                fallbackToDestructiveMigration = true,
            ),
        )
    }

    @SuppressLint("NoRetrofitCreateMethodCallDetector")
    @Provides
    @SingleIn(AppScope::class)
    fun provideDownloadFileService(
        @Named("api") apiRetrofit: Retrofit,
        @Named("api") apiOkHttpClient: Lazy<OkHttpClient>,
    ): DownloadFileService {
        val downloadClient by lazy {
            apiOkHttpClient.value.newBuilder()
                // The API client's disk cache survives the Fire button; downloaded files must never land in it.
                .cache(null)
                .addNetworkInterceptor(CookieSourceInterceptor())
                .build()
        }
        return apiRetrofit.newBuilder()
            .callFactory { downloadClient.newCall(it) }
            .build()
            .create(DownloadFileService::class.java)
    }
}
