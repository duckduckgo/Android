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

package com.duckduckgo.privacy.config.store.features.contentblocking

import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.feature.toggles.api.FeatureException
import com.duckduckgo.privacy.config.store.ContentBlockingExceptionEntity
import com.duckduckgo.privacy.config.store.PrivacyConfigDatabase
import com.duckduckgo.privacy.config.store.toFeatureException
import com.duckduckgo.url.DaxDomain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

interface ContentBlockingRepository {
    fun updateAll(exceptions: List<ContentBlockingExceptionEntity>)
    fun loadToMemory()
    val exceptions: CopyOnWriteArrayList<FeatureException>

    /** [exceptions] resolved once per load, for matching without re-parsing each entry. */
    val exceptionDomains: List<DaxDomain>
}

class RealContentBlockingRepository(
    val database: PrivacyConfigDatabase,
    coroutineScope: CoroutineScope,
    dispatcherProvider: DispatcherProvider,
    isMainProcess: Boolean,
    private val domainResolver: (String) -> DaxDomain?,
) : ContentBlockingRepository {

    private val contentBlockingDao: ContentBlockingDao = database.contentBlockingDao()
    override val exceptions = CopyOnWriteArrayList<FeatureException>()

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

    override fun updateAll(exceptions: List<ContentBlockingExceptionEntity>) {
        contentBlockingDao.updateAll(exceptions)
        loadToMemory()
    }

    override fun loadToMemory() {
        exceptions.clear()
        contentBlockingDao.getAll().map { exceptions.add(it.toFeatureException()) }
        exceptionDomains = exceptions.mapNotNull { domainResolver(it.domain) }
    }
}
