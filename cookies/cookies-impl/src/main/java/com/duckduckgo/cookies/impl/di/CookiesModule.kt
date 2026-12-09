/*
 * Copyright (c) 2022 DuckDuckGo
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

package com.duckduckgo.cookies.impl.di

import android.content.Context
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.di.IsMainProcess
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.cookies.store.ALL_MIGRATIONS
import com.duckduckgo.cookies.store.CookiesDatabase
import com.duckduckgo.cookies.store.CookiesFeatureToggleRepository
import com.duckduckgo.cookies.store.CookiesFeatureToggleStore
import com.duckduckgo.cookies.store.CookiesRepository
import com.duckduckgo.cookies.store.RealCookieRepository
import com.duckduckgo.cookies.store.RealCookiesFeatureToggleRepository
import com.duckduckgo.cookies.store.RealCookiesFeatureToggleStore
import com.duckduckgo.cookies.store.contentscopescripts.ContentScopeScriptsCookieRepository
import com.duckduckgo.cookies.store.contentscopescripts.RealContentScopeScriptsCookieRepository
import com.duckduckgo.data.store.api.DatabaseProvider
import com.duckduckgo.data.store.api.DestructiveMigration
import com.duckduckgo.data.store.api.RoomDatabaseConfig
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope

@BindingContainer
@ContributesTo(AppScope::class)
object CookiesModule {

    @SingleIn(AppScope::class)
    @Provides
    fun provideCookiesDatabase(databaseProvider: DatabaseProvider): CookiesDatabase {
        return databaseProvider.buildRoomDatabase(
            CookiesDatabase::class.java,
            "cookies.db",
            config = RoomDatabaseConfig(
                migrations = ALL_MIGRATIONS.toList(),
                destructiveMigration = DestructiveMigration.Always(),
            ),
        )
    }

    @SingleIn(AppScope::class)
    @Provides
    fun provideCookiesRepository(
        database: CookiesDatabase,
        @AppCoroutineScope appCoroutineScope: CoroutineScope,
        dispatcherProvider: DispatcherProvider,
        @IsMainProcess isMainProcess: Boolean,
    ): CookiesRepository {
        return RealCookieRepository(database, appCoroutineScope, dispatcherProvider, isMainProcess)
    }

    @SingleIn(AppScope::class)
    @Provides
    fun provideCookiesFeatureToggleRepository(cookiesFeatureToggleStore: CookiesFeatureToggleStore): CookiesFeatureToggleRepository {
        return RealCookiesFeatureToggleRepository(cookiesFeatureToggleStore)
    }

    @SingleIn(AppScope::class)
    @Provides
    fun provideCookiesFeatureToggleStore(context: Context): CookiesFeatureToggleStore {
        return RealCookiesFeatureToggleStore(context)
    }

    @SingleIn(AppScope::class)
    @Provides
    fun provideContentScopeScriptsCookieRepository(
        database: CookiesDatabase,
        @AppCoroutineScope appCoroutineScope: CoroutineScope,
        dispatcherProvider: DispatcherProvider,
        @IsMainProcess isMainProcess: Boolean,
    ): ContentScopeScriptsCookieRepository {
        return RealContentScopeScriptsCookieRepository(database, appCoroutineScope, dispatcherProvider, isMainProcess)
    }
}
