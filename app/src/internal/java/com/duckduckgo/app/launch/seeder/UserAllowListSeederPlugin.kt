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

package com.duckduckgo.app.launch.seeder

import android.util.Log
import com.duckduckgo.app.privacy.db.UserAllowListDao
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.testseeder.api.TestSeederKey
import com.duckduckgo.testseeder.api.TestSeederPlugin
import dev.zacsweers.metro.ContributesIntoSet
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject

// Ships in every internal build, but RealTestScenarioSeeder only invokes plugins when the launch
// intent carries isMaestro/isMacrobenchmark=true, a normal launch never sets that, so apply() is inert.
@ContributesIntoSet(AppScope::class)
class UserAllowListSeederPlugin @Inject constructor(
    private val userAllowListRepository: UserAllowListRepository,
    private val userAllowListDao: UserAllowListDao,
    private val privacyConfig: InternalPrivacyConfigDownloader,
) : TestSeederPlugin {

    override val handledKeys = setOf(TestSeederKey.USER_ALLOW_LIST.key)

    override suspend fun apply(key: String, value: String) {
        privacyConfig.reportFirstDownload()
        persistedDomains().forEach { userAllowListRepository.removeDomainFromUserAllowList(it) }

        val requested = value.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        requested.forEach { userAllowListRepository.addDomainToUserAllowList(it) }

        val requestedSet = requested.toSet()
        val persisted = persistedDomains()
        check(persisted.toSet() == requestedSet) { "userAllowList persisted as \"$persisted\", expected \"$requestedSet\"" }

        val observed = userAllowListRepository.domainsInUserAllowListFlow().firstOrNull { it.toSet() == requestedSet }
            ?: error("userAllowList never settled on \"$requestedSet\"")
        Log.i("DdgTestSeeder", "userAllowList=" + observed.sorted().joinToString(","))
    }

    private suspend fun persistedDomains(): List<String> {
        return userAllowListDao.allDomainsFlow().firstOrNull() ?: error("user_whitelist never emitted")
    }
}
