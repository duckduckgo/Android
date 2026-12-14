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

package com.duckduckgo.pir.impl.vpnbypass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BypassRoutePolicyTest {

    private val brokerOnly = BypassRoutePolicy(brokerHostsOnly = true, brokerHosts = setOf("spokeo.com", "whitepagesprivacy.zendesk.com"))

    @Test
    fun whenNotBrokerHostsOnlyThenEveryHostBypasses() {
        assertEquals(UpstreamRoute.BYPASS, BypassRoutePolicy.ALL.routeFor("challenges.cloudflare.com"))
    }

    @Test
    fun whenBrokerHostsOnlyThenBrokerDomainBypasses() {
        assertEquals(UpstreamRoute.BYPASS, brokerOnly.routeFor("spokeo.com"))
    }

    @Test
    fun whenBrokerHostsOnlyThenBrokerSubdomainBypasses() {
        assertEquals(UpstreamRoute.BYPASS, brokerOnly.routeFor("www.spokeo.com"))
        assertEquals(UpstreamRoute.BYPASS, brokerOnly.routeFor("API.Spokeo.com."))
    }

    @Test
    fun whenBrokerHostsOnlyThenLookalikeSuffixStaysInTunnel() {
        assertEquals(UpstreamRoute.TUNNEL, brokerOnly.routeFor("notspokeo.com"))
    }

    @Test
    fun whenBrokerHostsOnlyThenThirdPartyStaysInTunnel() {
        assertEquals(UpstreamRoute.TUNNEL, brokerOnly.routeFor("challenges.cloudflare.com"))
    }

    @Test
    fun normalizeBrokerHostHandlesBareDomainUrlAndWww() {
        assertEquals("411.com", normalizeBrokerHost("411.com"))
        assertEquals(
            "whitepagesprivacy.zendesk.com",
            normalizeBrokerHost("https://whitepagesprivacy.zendesk.com/hc/en-us/requests/new?ticket_form_id=1"),
        )
        assertEquals("example.com", normalizeBrokerHost("https://www.Example.com/"))
        assertNull(normalizeBrokerHost(""))
    }
}
