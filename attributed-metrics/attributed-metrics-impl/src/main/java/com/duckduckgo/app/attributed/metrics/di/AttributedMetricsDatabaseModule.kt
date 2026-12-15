/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.app.attributed.metrics.di

import com.duckduckgo.app.attributed.metrics.store.AttributedMetricsDatabase
import com.duckduckgo.app.attributed.metrics.store.EventDao
import com.duckduckgo.data.store.api.DatabaseProvider
import com.duckduckgo.data.store.api.DestructiveMigration
import com.duckduckgo.data.store.api.RoomDatabaseConfig
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

@BindingContainer
@ContributesTo(AppScope::class)
class AttributedMetricsDatabaseModule {
    @Provides
    @SingleIn(AppScope::class)
    fun provideAttributedMetricsDatabase(databaseProvider: DatabaseProvider): AttributedMetricsDatabase =
        databaseProvider.buildRoomDatabase(
            AttributedMetricsDatabase::class.java,
            "attributed_metrics.db",
            config = RoomDatabaseConfig(
                destructiveMigration = DestructiveMigration.Always(),
            ),
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideEventDao(db: AttributedMetricsDatabase): EventDao = db.eventDao()
}
