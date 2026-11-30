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

package com.duckduckgo.app.browser.httpauth

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HttpAuthOriginTrackerTest {

    private val tracker = HttpAuthOriginTracker()

    @Test
    fun whenMainFrameRequestIsChallengedThenItsOriginIsReturned() {
        tracker.onMainFrameRequest("https://example.com/private/index.html?q=1#top")

        assertEquals("https://example.com/".toHttpUrl(), tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenMainFrameRequestCarriesUserInfoThenTheOriginLeavesItOut() {
        tracker.onMainFrameRequest("https://user:pass@example.com/private")

        assertEquals("https://example.com/".toHttpUrl(), tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenChallengeComesFromAnotherHostThenNull() {
        tracker.onMainFrameRequest("https://example.com/private")

        assertNull(tracker.challengedOrigin("other.com"))
    }

    @Test
    fun whenNoMainFrameRequestIsInFlightThenNull() {
        assertNull(tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenHostCaseDiffersThenTheOriginIsReturned() {
        tracker.onMainFrameRequest("https://example.com/private")

        assertEquals("https://example.com/".toHttpUrl(), tracker.challengedOrigin("EXAMPLE.com"))
    }

    @Test
    fun whenMainFrameRedirectsThenTheOriginOfTheLastHopIsReturned() {
        tracker.onMainFrameRequest("http://example.com/")
        tracker.onMainFrameRequest("https://example.com:8443/private")

        assertEquals("https://example.com:8443/".toHttpUrl(), tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenMainFrameCommittedThenNull() {
        tracker.onMainFrameRequest("https://example.com/private")
        tracker.onMainFrameCommitted()

        assertNull(tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenMainFrameLoadEndedWithoutCommittingThenNull() {
        tracker.onMainFrameRequest("https://example.com/file.zip")
        tracker.onMainFrameLoadEnded()

        assertNull(tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenPageRequestedThePlainHttpOriginOfTheHostThenNull() {
        tracker.onSubresourceRequest("http://example.com/image.png")
        tracker.onMainFrameRequest("https://example.com/private")

        assertNull(tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenPageRequestedAnotherPortOfTheHostThenNull() {
        tracker.onMainFrameRequest("https://example.com/private")
        tracker.onSubresourceRequest("https://example.com:8443/api")

        assertNull(tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenPageRequestedOnlyTheMainFrameOriginOrOtherHostsThenTheOriginIsReturned() {
        tracker.onSubresourceRequest("https://example.com/style.css")
        tracker.onSubresourceRequest("http://cdn.example.com/image.png")
        tracker.onMainFrameRequest("https://example.com/private")

        assertEquals("https://example.com/".toHttpUrl(), tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenAnotherOriginOfTheHostWasRequestedBeforeTheLastCommitThenTheOriginIsReturned() {
        tracker.onSubresourceRequest("http://example.com/image.png")
        tracker.onMainFrameCommitted()
        tracker.onMainFrameRequest("https://example.com/private")

        assertEquals("https://example.com/".toHttpUrl(), tracker.challengedOrigin("example.com"))
    }

    @Test
    fun whenMainFrameRequestIsNotHttpThenNull() {
        tracker.onMainFrameRequest("data:text/html,hello")

        assertNull(tracker.challengedOrigin("example.com"))
    }
}
