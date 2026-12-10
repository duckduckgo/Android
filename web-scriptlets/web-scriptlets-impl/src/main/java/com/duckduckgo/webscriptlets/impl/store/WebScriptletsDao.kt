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

package com.duckduckgo.webscriptlets.impl.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class WebScriptletsDao {

    @Query("SELECT version FROM web_scriptlets_metadata WHERE id = ${WebScriptletsMetadataEntity.SINGLETON_ID}")
    abstract suspend fun getVersion(): String?

    @Query("SELECT * FROM web_scriptlets WHERE name = :name")
    abstract fun scriptletFlow(name: String): Flow<WebScriptletEntity?>

    @Query("DELETE FROM web_scriptlets")
    abstract suspend fun deleteAllScriptlets()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertScriptlets(scriptlets: List<WebScriptletEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertMetadata(metadata: WebScriptletsMetadataEntity)

    @Transaction
    open suspend fun replaceAll(version: String, scriptlets: List<WebScriptletEntity>) {
        deleteAllScriptlets()
        insertScriptlets(scriptlets)
        upsertMetadata(WebScriptletsMetadataEntity(version = version))
    }
}
