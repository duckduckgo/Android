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

package com.duckduckgo.privacy.config.store.features.unprotectedtemporary

import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.feature.toggles.api.FeatureException
import com.duckduckgo.privacy.config.store.PrivacyConfigDatabase
import com.duckduckgo.privacy.config.store.UnprotectedTemporaryEntity
import com.duckduckgo.privacy.config.store.toFeatureException
import com.duckduckgo.url.DaxDomain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

interface UnprotectedTemporaryRepository {
    fun updateAll(exceptions: List<UnprotectedTemporaryEntity>)
    fun loadToMemory()

    val exceptions: List<FeatureException>

    /** [exceptions] resolved once per load, for matching without re-parsing each entry. */
    val exceptionDomains: List<DaxDomain>
}

class RealUnprotectedTemporaryRepository(
    val database: PrivacyConfigDatabase,
    coroutineScope: CoroutineScope,
    dispatcherProvider: DispatcherProvider,
    isMainProcess: Boolean,
    private val domainResolver: (String) -> DaxDomain?,
) : UnprotectedTemporaryRepository {

    private val unprotectedTemporaryDao: UnprotectedTemporaryDao =
        database.unprotectedTemporaryDao()

    @Volatile
    private var snapshot: List<FeatureException> = emptyList()

    override val exceptions get() = snapshot

    @Volatile
    override var exceptionDomains: List<DaxDomain> = emptyList()
        private set

    init {
        coroutineScope.launch(dispatcherProvider.io()) {
            if (isMainProcess) {
                loadToMemory()
            }
        }
    }

    override fun updateAll(exceptions: List<UnprotectedTemporaryEntity>) {
        unprotectedTemporaryDao.updateAll(exceptions)
        loadToMemory()
    }

    override fun loadToMemory() {
        val loaded = unprotectedTemporaryDao.getAll().map { it.toFeatureException() }
        exceptionDomains = loaded.mapNotNull { domainResolver(it.domain) }
        snapshot = loaded
    }
}
