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

import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import com.duckduckgo.pir.impl.PirRemoteFeatures
import com.duckduckgo.pir.impl.models.Broker
import com.duckduckgo.pir.impl.store.PirRepository
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class RealPirVpnBypassTest {

    private val pirRemoteFeatures = FakeFeatureToggleFactory.create(PirRemoteFeatures::class.java)
    private val networkProtectionState: NetworkProtectionState = mock()
    private val webViewProxyOverride = FakeWebViewProxyOverride()
    private val proxyServer = FakeProxyServer()
    private val underlyingNetworkProvider: UnderlyingNetworkProvider = mock()
    private val pirRepository: PirRepository = mock()
    private var platformSupported = true
    private lateinit var proxySettings: () -> BypassSettings

    private val testee = RealPirVpnBypass(
        pirRemoteFeatures = pirRemoteFeatures,
        networkProtectionState = networkProtectionState,
        webViewProxyOverride = webViewProxyOverride,
        proxyServerFactory = { settings ->
            proxySettings = settings
            proxyServer
        },
        underlyingNetworkProvider = underlyingNetworkProvider,
        pirRepository = pirRepository,
        platformSupport = { platformSupported },
    )

    @Before
    fun setUp() = runTest {
        whenever(networkProtectionState.isRunning()).thenReturn(true)
        whenever(pirRepository.getAllBrokerObjects()).thenReturn(listOf(broker(url = "spokeo.com")))
        whenever(pirRepository.getAllBrokerOptOutUrls()).thenReturn(mapOf("spokeo" to "https://suppression.spokeo.com/optout"))
    }

    @Test
    fun whenToggleOffThenNoProxyAndNoOverride() = runTest {
        testee.prepareForStep()

        assertTrue(webViewProxyOverride.calls.isEmpty())
        assertFalse(proxyServer.started)
    }

    @Test
    fun whenToggleOnAndVpnRunningThenProxyStartsAndOverrideSetOnce() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))

        testee.prepareForStep()
        testee.prepareForStep()

        assertEquals(listOf("set:5000"), webViewProxyOverride.calls)
        assertTrue(proxyServer.started)
        verify(underlyingNetworkProvider, atLeastOnce()).start()
    }

    @Test
    fun whenVpnStopsBetweenStepsThenOverrideClearedAndProxyStopped() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))
        testee.prepareForStep()
        whenever(networkProtectionState.isRunning()).thenReturn(false)

        testee.prepareForStep()

        assertEquals(listOf("set:5000", "clear"), webViewProxyOverride.calls)
        assertFalse(proxyServer.started)
        verify(underlyingNetworkProvider).stop()
    }

    @Test
    fun whenUnsupportedPlatformThenNoOverride() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))
        platformSupported = false

        testee.prepareForStep()

        assertTrue(webViewProxyOverride.calls.isEmpty())
        assertFalse(proxyServer.started)
    }

    @Test
    fun whenIsRunningThrowsThenTreatedAsVpnOff() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))
        whenever(networkProtectionState.isRunning()).thenThrow(IllegalStateException("vpn state unavailable"))

        testee.prepareForStep()

        assertTrue(webViewProxyOverride.calls.isEmpty())
        assertFalse(proxyServer.started)
    }

    @Test
    fun whenBypassTurnsOffAndOnThenOverrideSetWithNewPort() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))
        testee.prepareForStep()
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(false))
        testee.prepareForStep()
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))

        testee.prepareForStep()

        assertEquals(listOf("set:5000", "clear", "set:5001"), webViewProxyOverride.calls)
    }

    @Test
    fun whenOverrideSetFailsThenOverrideClearedAndProxyStopped() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))
        webViewProxyOverride.failOnSet = true

        testee.prepareForStep()

        assertEquals("clear", webViewProxyOverride.calls.last())
        assertFalse(proxyServer.started)
    }

    @Test
    fun whenBrokerHostsOnlyThenSettingsRouteThirdPartyToTunnel() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))
        pirRemoteFeatures.vpnBypassBrokerHostsOnly().setRawStoredState(State(true))

        testee.prepareForStep()

        val routePolicy = proxySettings().routePolicy
        assertEquals(UpstreamRoute.BYPASS, routePolicy.routeFor("www.spokeo.com"))
        assertEquals(UpstreamRoute.BYPASS, routePolicy.routeFor("suppression.spokeo.com"))
        assertEquals(UpstreamRoute.TUNNEL, routePolicy.routeFor("challenges.cloudflare.com"))
    }

    @Test
    fun whenTunnelDnsToggleOnThenSettingsCarryTunnelDns() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))
        pirRemoteFeatures.vpnBypassTunnelDns().setRawStoredState(State(true))

        testee.prepareForStep()

        assertTrue(proxySettings().tunnelDns)
    }

    @Test
    fun whenClearFailsThenNextStepRetriesClear() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))
        testee.prepareForStep()
        whenever(networkProtectionState.isRunning()).thenReturn(false)
        webViewProxyOverride.failOnClear = true
        testee.prepareForStep()
        webViewProxyOverride.failOnClear = false

        testee.prepareForStep()

        assertEquals(listOf("set:5000", "clear", "clear"), webViewProxyOverride.calls)
    }

    @Test
    fun whenSetIsCancelledThenNextStepWithVpnOffClearsOverride() = runTest {
        pirRemoteFeatures.vpnBypass().setRawStoredState(State(true))
        webViewProxyOverride.suspendOnSet = true
        val step = launch { testee.prepareForStep() }
        runCurrent()
        step.cancelAndJoin()
        webViewProxyOverride.suspendOnSet = false
        whenever(networkProtectionState.isRunning()).thenReturn(false)

        testee.prepareForStep()

        assertEquals(listOf("set:5000", "clear"), webViewProxyOverride.calls)
    }

    private fun broker(url: String) = Broker(
        name = "spokeo",
        fileName = "spokeo.json",
        url = url,
        version = "1",
        parent = null,
        addedDatetime = 0,
        removedAt = 0,
    )

    private class FakeWebViewProxyOverride : WebViewProxyOverride {
        val calls = mutableListOf<String>()
        var failOnSet = false
        var failOnClear = false
        var suspendOnSet = false

        override suspend fun set(port: Int) {
            calls += "set:$port"
            if (failOnSet) throw IllegalStateException("Must be started before we block!")
            if (suspendOnSet) awaitCancellation()
        }

        override suspend fun clear() {
            calls += "clear"
            if (failOnClear) throw IllegalStateException("clear failed")
        }
    }

    private class FakeProxyServer : BypassProxyServer {
        var started = false
        private var nextPort = 5000
        private var port: Int? = null

        override fun start(): Int {
            started = true
            return port ?: nextPort++.also { port = it }
        }

        override fun stop() {
            started = false
            port = null
        }
    }
}
