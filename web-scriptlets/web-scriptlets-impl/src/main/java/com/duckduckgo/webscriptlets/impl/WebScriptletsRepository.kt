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

package com.duckduckgo.webscriptlets.impl

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.webscriptlets.impl.store.WebScriptletEntity
import com.duckduckgo.webscriptlets.impl.store.WebScriptletsDao
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

const val MAIN_SCRIPTLET_FILE = "web-scriptlets/main/scriptlets.js"

internal val ALLOWED_SCRIPTLET_FILES = setOf(MAIN_SCRIPTLET_FILE)

interface WebScriptletsRepository {
    suspend fun getStoredVersion(): String?
    suspend fun storeScriptlets(version: String, scriptlets: Map<String, ByteArray>)

    /** Emits the verified contents of [MAIN_SCRIPTLET_FILE], or null when none is stored. */
    fun mainScriptletFlow(): Flow<String?>
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealWebScriptletsRepository @Inject constructor(
    private val dao: WebScriptletsDao,
) : WebScriptletsRepository {

    override suspend fun getStoredVersion(): String? = dao.getVersion()

    override suspend fun storeScriptlets(version: String, scriptlets: Map<String, ByteArray>) {
        dao.replaceAll(
            version = version,
            scriptlets = scriptlets.map { (name, content) -> WebScriptletEntity(name = name, content = content) },
        )
    }

    override fun mainScriptletFlow(): Flow<String?> =
        dao.scriptletFlow(MAIN_SCRIPTLET_FILE).map { row -> row?.let { String(it.content, Charsets.UTF_8) } }
}
