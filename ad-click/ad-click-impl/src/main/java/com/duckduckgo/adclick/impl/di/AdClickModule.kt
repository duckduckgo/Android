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

package com.duckduckgo.adclick.impl.di

import android.content.Context
import androidx.room.Room
import com.duckduckgo.adclick.impl.AdClickData
import com.duckduckgo.adclick.impl.DuckDuckGoAdClickData
import com.duckduckgo.adclick.impl.remoteconfig.AdClickAttributionFeature
import com.duckduckgo.adclick.impl.remoteconfig.AdClickAttributionRepository
import com.duckduckgo.adclick.impl.remoteconfig.RealAdClickAttributionRepository
import com.duckduckgo.adclick.impl.store.AdClickDatabase
import com.duckduckgo.adclick.impl.store.AdClickDatabase.Companion.ALL_MIGRATIONS
import com.duckduckgo.adclick.impl.store.exemptions.AdClickExemptionsDatabase
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.di.IsMainProcess
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.url.DaxUrlProvider
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope

@BindingContainer
@ContributesTo(AppScope::class)
class AdClickModule {

    @Provides
    @SingleIn(AppScope::class)
    fun provideAdClickDatabase(context: Context): AdClickDatabase {
        return Room.databaseBuilder(context, AdClickDatabase::class.java, "adclick.db")
            .addMigrations(*ALL_MIGRATIONS)
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    @SingleIn(AppScope::class)
    fun provideAdClickAttributionRepository(
        database: AdClickDatabase,
        @AppCoroutineScope appCoroutineScope: CoroutineScope,
        dispatcherProvider: DispatcherProvider,
        @IsMainProcess isMainProcess: Boolean,
        daxUrlProvider: DaxUrlProvider,
    ): AdClickAttributionRepository {
        return RealAdClickAttributionRepository(database, appCoroutineScope, dispatcherProvider, isMainProcess, daxUrlProvider::getDomain)
    }

    @Provides
    @SingleIn(AppScope::class)
    fun provideAdClickExemptionsDatabase(context: Context): AdClickExemptionsDatabase {
        return Room.databaseBuilder(context, AdClickExemptionsDatabase::class.java, "adclick_exemptions.db")
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    @SingleIn(AppScope::class)
    fun provideAdClickData(
        database: AdClickExemptionsDatabase,
        @AppCoroutineScope appCoroutineScope: CoroutineScope,
        dispatcherProvider: DispatcherProvider,
        adClickAttributionFeature: AdClickAttributionFeature,
        @IsMainProcess isMainProcess: Boolean,
    ): AdClickData {
        return DuckDuckGoAdClickData(database, appCoroutineScope, dispatcherProvider, adClickAttributionFeature, isMainProcess)
    }
}
