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

package com.duckduckgo.adblocking.impl

import android.annotation.SuppressLint
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.adblocking.impl.remoteconfig.AdBlockingExtensionFeature
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.privacy.config.api.UnprotectedTemporary
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock

@SuppressLint("DenyListedApi") // setRawStoredState
@RunWith(AndroidJUnit4::class)
class RealAdBlockingVideoSitesTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val feature = FakeFeatureToggleFactory.create(AdBlockingExtensionFeature::class.java)
    private val allowlistedUrls = mutableSetOf<String>()
    private val userAllowListRepository: UserAllowListRepository = mock {
        on { isUrlInUserAllowList(any()) } doAnswer { it.getArgument<String>(0) in allowlistedUrls }
    }
    private val unprotectedUrls = mutableSetOf<String>()
    private val unprotectedTemporary: UnprotectedTemporary = mock {
        on { isAnException(any()) } doAnswer { it.getArgument<String>(0) in unprotectedUrls }
    }
    private val videoSites = RealAdBlockingVideoSites(
        feature,
        userAllowListRepository,
        unprotectedTemporary,
        coroutineRule.testScope,
        coroutineRule.testDispatcherProvider,
    )

    private val pageUrl = "https://www.pornhub.com/view_video.php?viewkey=1"

    private fun givenVideoSites(enabled: Boolean, settings: String? = """{"domains": ["pornhub.com", "xvideos.com"]}""") {
        feature.videoSites().setRawStoredState(Toggle.State(remoteEnableState = enabled, settings = settings))
        videoSites.onPrivacyConfigDownloaded()
    }

    @Test
    fun whenEnabledAndSiteIsProtectedThenInjects() {
        givenVideoSites(enabled = true)

        assertTrue(videoSites.shouldInject(pageUrl))
    }

    @Test
    fun whenSubFeatureIsDisabledThenDoesNotInject() {
        givenVideoSites(enabled = false)

        assertFalse(videoSites.shouldInject(pageUrl))
    }

    @Test
    fun whenHostIsNotInDomainsThenDoesNotInject() {
        givenVideoSites(enabled = true)

        assertFalse(videoSites.shouldInject("https://www.youtube.com/watch?v=1"))
    }

    @Test
    fun whenSiteIsUserAllowlistedThenDoesNotInject() {
        givenVideoSites(enabled = true)
        allowlistedUrls += pageUrl

        assertFalse(videoSites.shouldInject(pageUrl))
    }

    @Test
    fun whenSiteIsUnprotectedTemporaryThenDoesNotInject() {
        givenVideoSites(enabled = true)
        unprotectedUrls += pageUrl

        assertFalse(videoSites.shouldInject(pageUrl))
    }

    @Test
    fun whenSettingsAreMalformedThenDoesNotInject() {
        givenVideoSites(enabled = true, settings = "{ not valid json")

        assertFalse(videoSites.shouldInject(pageUrl))
    }

    @Test
    fun whenSubFeatureIsDisabledAfterBeingEnabledThenStopsInjecting() {
        givenVideoSites(enabled = true)
        givenVideoSites(enabled = false)

        assertFalse(videoSites.shouldInject(pageUrl))
    }

    @Test
    fun whenUrlIsOnSubdomainThenInjects() {
        givenVideoSites(enabled = true)

        assertTrue(videoSites.shouldInject("https://m.pornhub.com/view_video.php?viewkey=1"))
    }

    @Test
    fun whenUrlIsNullThenDoesNotInject() {
        givenVideoSites(enabled = true)

        assertFalse(videoSites.shouldInject(null))
    }

    @Test
    fun whenHostOnlyEndsWithDomainNameThenDoesNotInject() {
        givenVideoSites(enabled = true)

        assertFalse(videoSites.shouldInject("https://notpornhub.com/"))
    }

    @Test
    fun whenSettingsAreMissingThenDoesNotInject() {
        givenVideoSites(enabled = true, settings = null)

        assertFalse(videoSites.shouldInject(pageUrl))
    }

    @Test
    fun whenDomainsContainNullThenOtherDomainsStillMatch() {
        givenVideoSites(enabled = true, settings = """{"domains": [null, "pornhub.com"]}""")

        assertTrue(videoSites.shouldInject(pageUrl))
    }

    @Test
    fun whenAppIsCreatedThenLoadsStoredDomains() {
        feature.videoSites().setRawStoredState(Toggle.State(remoteEnableState = true, settings = """{"domains": ["pornhub.com"]}"""))

        videoSites.onCreate(mock())

        assertTrue(videoSites.shouldInject(pageUrl))
    }
}
