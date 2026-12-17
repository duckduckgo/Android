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

package com.duckduckgo.networkprotection.impl.failure

import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.mobile.android.vpn.VpnFeaturesRegistry
import com.duckduckgo.mobile.android.vpn.VpnRestartTrigger
import com.duckduckgo.networkprotection.impl.CurrentTimeProvider
import com.duckduckgo.networkprotection.impl.NetPVpnFeature
import com.duckduckgo.networkprotection.impl.VpnRemoteFeatures
import com.duckduckgo.networkprotection.impl.WgProtocol
import com.duckduckgo.networkprotection.impl.configuration.MULTIHOP_EXCLUSION_TTL_MILLIS
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntryExclusionStore
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntryPick
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntryPickStore
import com.duckduckgo.networkprotection.impl.configuration.WgServerApi.WgServerData
import com.duckduckgo.networkprotection.impl.configuration.WgServerDebugProvider
import com.duckduckgo.networkprotection.impl.configuration.WgTunnel
import com.duckduckgo.networkprotection.impl.configuration.WgTunnelConfig
import com.duckduckgo.networkprotection.impl.pixels.NetworkProtectionPixels
import com.duckduckgo.networkprotection.impl.portprobing.PortProbeResult
import com.duckduckgo.networkprotection.impl.portprobing.PortProbingCoordinator
import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import java.io.BufferedReader
import java.io.StringReader
import java.util.concurrent.TimeUnit

class FailureRecoveryHandlerTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    @Mock
    private lateinit var vpnFeaturesRegistry: VpnFeaturesRegistry

    @Mock
    private lateinit var wgTunnel: WgTunnel

    @Mock
    private lateinit var wgTunnelConfig: WgTunnelConfig

    @Mock
    private lateinit var currentTimeProvider: CurrentTimeProvider

    @Mock
    private lateinit var networkProtectionPixels: NetworkProtectionPixels

    @Mock
    private lateinit var portProbingCoordinator: PortProbingCoordinator

    @Mock
    private lateinit var wgProtocol: WgProtocol

    private lateinit var vpnRemoteFeatures: VpnRemoteFeatures

    private lateinit var multihopDebugProvider: FakeFailureRecoveryDebugProvider
    private lateinit var multihopEntryPickStore: FakeRecoveryEntryPickStore
    private lateinit var multihopEntryExclusionStore: FakeRecoveryEntryExclusionStore

    private lateinit var failureRecoveryHandler: FailureRecoveryHandler

    private val keys = KeyPair()
    private val defaultServerData = WgServerData(
        serverName = "name",
        publicKey = "public key",
        publicEndpoint = "1.1.1.1:443",
        address = "10.0.0.1/32",
        location = "Furadouro",
        gateway = "10.1.1.1",
    )

    private val updatedServerDataDifferentAddress = WgServerData(
        serverName = "name",
        publicKey = "public key",
        publicEndpoint = "1.1.1.1:443",
        address = "10.0.0.2/32",
        location = "Furadouro",
        gateway = "10.1.1.1",
    )

    private val updatedServerDataDifferentServer = WgServerData(
        serverName = "name2",
        publicKey = "public key",
        publicEndpoint = "1.1.1.1:443",
        address = "10.0.0.1/32",
        location = "Furadouro",
        gateway = "10.1.1.1",
    )

    @Before
    fun setUp() {
        MockitoAnnotations.openMocks(this)
        vpnRemoteFeatures = FakeFeatureToggleFactory.create(VpnRemoteFeatures::class.java)
        vpnRemoteFeatures.endpointPortFallback().setRawStoredState(Toggle.State(enable = false))
        multihopDebugProvider = FakeFailureRecoveryDebugProvider()
        multihopEntryPickStore = FakeRecoveryEntryPickStore()
        multihopEntryExclusionStore = FakeRecoveryEntryExclusionStore()

        failureRecoveryHandler = FailureRecoveryHandler(
            vpnFeaturesRegistry,
            wgTunnel,
            wgTunnelConfig,
            currentTimeProvider,
            networkProtectionPixels,
            coroutineTestRule.testDispatcherProvider,
            vpnRemoteFeatures,
            portProbingCoordinator,
            wgProtocol,
            multihopDebugProvider,
            multihopEntryPickStore,
            multihopEntryExclusionStore,
        )
    }

    @Test
    fun whenDiffFromHandshakeIsBelowThresholdThenDoNothing() = runTest {
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(15))

        verifyNoInteractions(vpnFeaturesRegistry)
        verifyNoInteractions(wgTunnel)
        verifyNoInteractions(wgTunnelConfig)
        verifyNoInteractions(networkProtectionPixels)
    }

    @Test
    fun whenOnTunnelFailureRecoveredThenMarkTunnelHealthy() = runTest {
        failureRecoveryHandler.onTunnelFailureRecovered(coroutineTestRule.testScope)

        verify(wgTunnel).markTunnelHealthy()
        verifyNoMoreInteractions(wgTunnel)
        verifyNoInteractions(networkProtectionPixels)
    }

    @Test
    fun whenFailureRecoveryAndServerChangedThenSetConfigAndRefreshNetp() = runTest {
        val newConfig = getWgConfig(updatedServerDataDifferentServer)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(newConfig))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        // Only first recovery attempt should happen right away
        verify(wgTunnel).markTunnelUnhealthy()
        verify(wgTunnel).markTunnelHealthy()
        verify(wgTunnelConfig).setWgConfig(newConfig)
        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        verify(networkProtectionPixels).reportFailureRecoveryStarted()
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithServerUnhealthy()
        verify(networkProtectionPixels, never()).reportFailureRecoveryCompletedWithDifferentTunnelAddress()
    }

    @Test
    fun whenFailureRecoveryAndTunnelAddressChangedThenSetConfigAndRefreshNetp() = runTest {
        val newConfig = getWgConfig(updatedServerDataDifferentAddress)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(newConfig))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        // Only first recovery attempt should happen right away
        verify(wgTunnel).markTunnelUnhealthy()
        verify(wgTunnel).markTunnelHealthy()
        verify(wgTunnelConfig).setWgConfig(newConfig)
        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        verify(networkProtectionPixels).reportFailureRecoveryStarted()
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithServerUnhealthy()
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithDifferentTunnelAddress()
    }

    @Test
    fun whenFailureRecoveryAndServerDidnotChangedThenDoNothing() = runTest {
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(getWgConfig(defaultServerData)))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        // Only first recovery attempt should happen right away
        verify(wgTunnel).markTunnelUnhealthy()
        verify(wgTunnel, never()).markTunnelHealthy()
        verify(wgTunnelConfig, never()).setWgConfig(any())
        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
        verify(networkProtectionPixels).reportFailureRecoveryStarted()
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithServerHealthy()
    }

    @Test
    fun whenOnTunnelFailureCalledTwiceThenAttemptRecoveryOnceOnly() = runTest {
        val newConfig = getWgConfig(updatedServerDataDifferentServer)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(newConfig))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        // Only first recovery attempt should happen right away. The second call should not do anything
        verify(wgTunnel).markTunnelUnhealthy()
        verify(wgTunnel).markTunnelHealthy()
        verify(wgTunnelConfig).setWgConfig(newConfig)
        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        verify(networkProtectionPixels).reportFailureRecoveryStarted()
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithServerUnhealthy()
        verify(networkProtectionPixels, never()).reportFailureRecoveryCompletedWithDifferentTunnelAddress()
    }

    @Test
    fun whenOnTunnelFailureCalledTwiceAndDifferentTunnelAddressThenAttemptRecoveryOnceOnly() = runTest {
        val newConfig = getWgConfig(updatedServerDataDifferentAddress)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(newConfig))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        // Only first recovery attempt should happen right away. The second call should not do anything
        verify(wgTunnel).markTunnelUnhealthy()
        verify(wgTunnel).markTunnelHealthy()
        verify(wgTunnelConfig).setWgConfig(newConfig)
        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        verify(networkProtectionPixels).reportFailureRecoveryStarted()
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithServerUnhealthy()
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithDifferentTunnelAddress()
    }

    @Test
    fun whenOnTunnelFailureCalledAfterRecoveryThenAttemptRecoveryTwice() = runTest {
        val newConfig = getWgConfig(updatedServerDataDifferentServer)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(newConfig))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))
        failureRecoveryHandler.onTunnelFailureRecovered(coroutineTestRule.testScope)
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        // Only first recovery attempt should happen right away. Since onTunnelFailureRecovered is called,
        // calling onTunnelFailure twice here should attempt recovery 2 times.
        verify(wgTunnel, times(2)).markTunnelUnhealthy()
        verify(wgTunnel, times(3)).markTunnelHealthy()
        verify(wgTunnelConfig, times(2)).setWgConfig(newConfig)
        verify(vpnFeaturesRegistry, times(2)).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        verify(networkProtectionPixels, times(2)).reportFailureRecoveryStarted()
        verify(networkProtectionPixels, times(2)).reportFailureRecoveryCompletedWithServerUnhealthy()
    }

    @Test
    fun whenOnTunnelFailureCalledAfterRecoveryAndDifferentTunnelAddrThenAttemptRecoveryTwice() = runTest {
        val newConfig = getWgConfig(updatedServerDataDifferentAddress)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(newConfig))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))
        failureRecoveryHandler.onTunnelFailureRecovered(coroutineTestRule.testScope)
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        // Only first recovery attempt should happen right away. Since onTunnelFailureRecovered is called,
        // calling onTunnelFailure twice here should attempt recovery 2 times.
        verify(wgTunnel, times(2)).markTunnelUnhealthy()
        verify(wgTunnel, times(3)).markTunnelHealthy()
        verify(wgTunnelConfig, times(2)).setWgConfig(newConfig)
        verify(vpnFeaturesRegistry, times(2)).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        verify(networkProtectionPixels, times(2)).reportFailureRecoveryStarted()
        verify(networkProtectionPixels, times(2)).reportFailureRecoveryCompletedWithServerUnhealthy()
    }

    @Test
    fun whenFailureRecoveryAndServerDidNotChangeAndPortFallbackDisabledThenDoNotProbePorts() = runTest {
        givenFailureRecoveryReturnsSameServer()

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        verifyNoInteractions(portProbingCoordinator)
        verify(wgTunnel, never()).markTunnelHealthy()
        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
    }

    @Test
    fun whenFailureRecoveryAndServerDidNotChangeAndDifferentPortSelectedThenRefreshNetp() = runTest {
        vpnRemoteFeatures.endpointPortFallback().setRawStoredState(Toggle.State(enable = true))
        givenFailureRecoveryReturnsSameServer()
        whenever(portProbingCoordinator.probeAndSelect()).thenReturn(portProbeResult(shouldSwitchPort = true))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        verify(portProbingCoordinator).probeAndSelect()
        verify(wgTunnel).markTunnelUnhealthy()
        verify(wgTunnel).markTunnelHealthy()
        verify(wgTunnelConfig, never()).setWgConfig(any())
        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithServerHealthy()
    }

    @Test
    fun whenFailureRecoveryAndServerDidNotChangeAndSamePortSelectedThenDoNothing() = runTest {
        vpnRemoteFeatures.endpointPortFallback().setRawStoredState(Toggle.State(enable = true))
        givenFailureRecoveryReturnsSameServer()
        whenever(portProbingCoordinator.probeAndSelect()).thenReturn(portProbeResult(shouldSwitchPort = false))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        verify(portProbingCoordinator).probeAndSelect()
        verify(wgTunnel, never()).markTunnelHealthy()
        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithServerHealthy()
    }

    @Test
    fun whenFailureRecoveryAndServerDidNotChangeAndProbingSkippedThenDoNothing() = runTest {
        vpnRemoteFeatures.endpointPortFallback().setRawStoredState(Toggle.State(enable = true))
        givenFailureRecoveryReturnsSameServer()
        whenever(portProbingCoordinator.probeAndSelect()).thenReturn(null)

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        verify(portProbingCoordinator).probeAndSelect()
        verify(wgTunnel, never()).markTunnelHealthy()
        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
    }

    @Test
    fun whenFailureRecoveryAndServerChangedAndPortFallbackEnabledThenDoNotProbePorts() = runTest {
        vpnRemoteFeatures.endpointPortFallback().setRawStoredState(Toggle.State(enable = true))
        val newConfig = getWgConfig(updatedServerDataDifferentServer)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(newConfig))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        verifyNoInteractions(portProbingCoordinator)
        verify(wgTunnelConfig).setWgConfig(newConfig)
        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
    }

    @Test
    fun whenClassifyHopFailureAndEntryIsStaleThenReturnEntry() {
        val now = TimeUnit.MINUTES.toSeconds(20)
        assertEquals(HopFailure.Entry, FailureRecoveryHandler.classifyHopFailure(now, TimeUnit.MINUTES.toSeconds(5)))
    }

    @Test
    fun whenClassifyHopFailureAndEntryIsFreshThenReturnExit() {
        val now = TimeUnit.MINUTES.toSeconds(20)
        assertEquals(HopFailure.Exit, FailureRecoveryHandler.classifyHopFailure(now, TimeUnit.MINUTES.toSeconds(19)))
    }

    @Test
    fun whenClassifyHopFailureAndEntryIsZeroOrNullThenReturnEntry() {
        val now = TimeUnit.MINUTES.toSeconds(20)
        assertEquals(HopFailure.Entry, FailureRecoveryHandler.classifyHopFailure(now, 0L))
        assertEquals(HopFailure.Entry, FailureRecoveryHandler.classifyHopFailure(now, null))
    }

    @Test
    fun whenMultihopEnabledAndEntryIsFreshWithExitStaleThenRunExitRecoveryUnchanged() = runTest {
        multihopDebugProvider.multihopEnabled = true
        val newConfig = getWgConfig(updatedServerDataDifferentServer)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(wgProtocol.getEntryLastHandshakeEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(19))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(newConfig))

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        verify(wgTunnel).markTunnelUnhealthy()
        verify(wgTunnel).markTunnelHealthy()
        verify(wgTunnelConfig).setWgConfig(newConfig)
        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        verify(networkProtectionPixels).reportFailureRecoveryStarted()
        verify(networkProtectionPixels).reportFailureRecoveryCompletedWithServerUnhealthy()
        assertTrue(multihopEntryExclusionStore.excludedEntryCities.isEmpty())
    }

    @Test
    fun whenMultihopEntryFailsThenDropPickExcludeCityAndReconfigureOnceWithoutSlowLoop() = runTest {
        multihopDebugProvider.multihopEnabled = true
        val nowMillis = TimeUnit.MINUTES.toMillis(20)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(currentTimeProvider.getTimeInMillis()).thenReturn(nowMillis)
        whenever(wgProtocol.getEntryLastHandshakeEpochSeconds()).thenReturn(0L)
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getMultihopEntryLocation()).thenReturn("Lisbon, PT")
        multihopEntryPickStore.multihopEntryPick = MultihopEntryPick("egress.pt.1", nowMillis - 10_000L, "Rotterdam, nl")

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))
        // Even if reconfiguration takes >30s, the loop must not fire a duplicate reconfiguration
        coroutineTestRule.testScope.advanceTimeBy(60_000L)
        coroutineTestRule.testScope.runCurrent()

        assertNull(multihopEntryPickStore.multihopEntryPick)
        assertEquals(mapOf("lisbon, pt" to nowMillis), multihopEntryExclusionStore.excludedEntryCities)
        assertEquals(setOf("lisbon, pt"), multihopEntryExclusionStore.consecutiveFailedEntryCities)
        verify(vpnFeaturesRegistry, times(1)).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        verify(wgTunnel, never()).markTunnelUnhealthy()
        verify(wgTunnel, never()).createWgConfig(anyOrNull())
        verify(wgTunnelConfig, never()).setWgConfig(any())
        assertFalse(multihopDebugProvider.unavailable)
    }

    @Test
    fun whenThreeDistinctEntryCitiesFailThenBecomeUnavailableAndAvoidReconfigurationLoop() = runTest {
        multihopDebugProvider.multihopEnabled = true
        var nowMillis = TimeUnit.MINUTES.toMillis(20)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenAnswer { TimeUnit.MILLISECONDS.toSeconds(nowMillis) }
        whenever(currentTimeProvider.getTimeInMillis()).thenAnswer { nowMillis }
        whenever(wgProtocol.getEntryLastHandshakeEpochSeconds()).thenReturn(0L)
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)

        // Entry 1 fails -> switches entry and ends recovery loop
        whenever(wgTunnelConfig.getMultihopEntryLocation()).thenReturn("Lisbon, PT")
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))
        verify(vpnFeaturesRegistry, times(1)).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        assertFalse(multihopDebugProvider.unavailable)

        // Entry 2 fails after reconfiguration -> switches entry
        nowMillis += TimeUnit.MINUTES.toMillis(4)
        whenever(wgTunnelConfig.getMultihopEntryLocation()).thenReturn("Madrid, ES")
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, 0L)
        verify(vpnFeaturesRegistry, times(2)).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
        assertFalse(multihopDebugProvider.unavailable)

        // Entry 3 fails -> hits 3/3 unavailable and stays blocked without reconfiguring
        nowMillis += TimeUnit.MINUTES.toMillis(4)
        whenever(wgTunnelConfig.getMultihopEntryLocation()).thenReturn("Paris, FR")
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, 0L)
        assertTrue(multihopDebugProvider.unavailable)
        assertEquals(setOf("lisbon, pt", "madrid, es", "paris, fr"), multihopEntryExclusionStore.excludedEntryCities.keys)
        verify(vpnFeaturesRegistry, times(2)).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)

        // Subsequent backoff tick before exclusion expiry must not loop reconfigurations
        nowMillis += 30_000L
        coroutineTestRule.testScope.advanceTimeBy(30_000L)
        coroutineTestRule.testScope.runCurrent()
        assertTrue(multihopDebugProvider.unavailable)
        verify(vpnFeaturesRegistry, times(2)).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)

        // After exclusion expiry, retry clears expired exclusions and requests reconfiguration
        nowMillis += MULTIHOP_EXCLUSION_TTL_MILLIS
        coroutineTestRule.testScope.advanceTimeBy(60_000L)
        coroutineTestRule.testScope.runCurrent()
        assertTrue(multihopEntryExclusionStore.excludedEntryCities.isEmpty())
        assertTrue(multihopEntryExclusionStore.consecutiveFailedEntryCities.isEmpty())
        verify(vpnFeaturesRegistry, times(3)).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
    }

    @Test
    fun whenEntryHasNoLocationThenUseCanonicalCityKeyAndReachUnavailable() = runTest {
        multihopDebugProvider.multihopEnabled = true
        var nowMillis = TimeUnit.MINUTES.toMillis(20)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenAnswer { TimeUnit.MILLISECONDS.toSeconds(nowMillis) }
        whenever(currentTimeProvider.getTimeInMillis()).thenAnswer { nowMillis }
        whenever(wgProtocol.getEntryLastHandshakeEpochSeconds()).thenReturn(0L)
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getMultihopEntryLocation()).thenReturn(null)

        multihopEntryExclusionStore.currentEntryCityKey = "387,-91"
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, 0L)

        nowMillis += TimeUnit.MINUTES.toMillis(4)
        multihopEntryExclusionStore.currentEntryCityKey = "404,-37"
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, 0L)

        nowMillis += TimeUnit.MINUTES.toMillis(4)
        multihopEntryExclusionStore.currentEntryCityKey = "489,24"
        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, 0L)

        assertTrue(multihopDebugProvider.unavailable)
        assertEquals(setOf("387,-91", "404,-37", "489,24"), multihopEntryExclusionStore.excludedEntryCities.keys)
        verify(vpnFeaturesRegistry, times(2)).requestReconfiguration(VpnRestartTrigger.FAILURE_RECOVERY)
    }

    @Test
    fun whenPoolIsExhaustedBeforeThreeFailuresThenBecomeUnavailableImmediately() = runTest {
        multihopDebugProvider.multihopEnabled = true
        val nowMillis = TimeUnit.MINUTES.toMillis(20)
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(currentTimeProvider.getTimeInMillis()).thenReturn(nowMillis)
        whenever(wgProtocol.getEntryLastHandshakeEpochSeconds()).thenReturn(0L)
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getMultihopEntryLocation()).thenReturn("Madrid, ES")
        multihopEntryExclusionStore.multihopEntryPoolCities = setOf("madrid, es")

        failureRecoveryHandler.onTunnelFailure(coroutineTestRule.testScope, TimeUnit.MINUTES.toSeconds(3))

        assertTrue(multihopDebugProvider.unavailable)
        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
    }

    @Test
    fun whenMultihopRecoversThenClearUnavailableAndConsecutiveCounterWhileKeepingExclusionTtlAndPick() = runTest {
        multihopDebugProvider.multihopEnabled = true
        val nowMillis = TimeUnit.MINUTES.toMillis(20)
        val newPick = MultihopEntryPick("egress.fr.1", nowMillis, "Rotterdam, nl")
        val existingExclusions = mapOf("lisbon, pt" to nowMillis - 60_000L)
        multihopDebugProvider.unavailable = true
        multihopEntryExclusionStore.excludedEntryCities = existingExclusions
        multihopEntryExclusionStore.consecutiveFailedEntryCities = setOf("lisbon, pt")
        multihopEntryPickStore.multihopEntryPick = newPick

        failureRecoveryHandler.onTunnelFailureRecovered(coroutineTestRule.testScope)

        assertFalse(multihopDebugProvider.unavailable)
        assertTrue(multihopEntryExclusionStore.consecutiveFailedEntryCities.isEmpty())
        assertEquals(existingExclusions, multihopEntryExclusionStore.excludedEntryCities)
        assertEquals(newPick, multihopEntryPickStore.multihopEntryPick)
        verify(wgTunnel).markTunnelHealthy()
    }

    private suspend fun givenFailureRecoveryReturnsSameServer() {
        whenever(currentTimeProvider.getTimeInEpochSeconds()).thenReturn(TimeUnit.MINUTES.toSeconds(20))
        whenever(vpnFeaturesRegistry.isFeatureRegistered(NetPVpnFeature.NETP_VPN)).thenReturn(true)
        whenever(wgTunnelConfig.getWgConfig()).thenReturn(getWgConfig(defaultServerData))
        whenever(wgTunnel.createWgConfig(anyOrNull())).thenReturn(Result.success(getWgConfig(defaultServerData)))
    }

    private fun portProbeResult(shouldSwitchPort: Boolean) = PortProbeResult(
        selectedPort = 51820L,
        shouldSwitchPort = shouldSwitchPort,
    )

    private fun getWgConfig(serverData: WgServerData): Config {
        return Config.parse(
            BufferedReader(
                StringReader(
                    """
                    [Interface]
                    Address = ${serverData.address}
                    DNS = ${serverData.gateway}
                    MTU = 1280
                    PrivateKey = ${keys.privateKey.toBase64()}

                    [Peer]
                    AllowedIPs = 0.0.0.0/0
                    Endpoint = ${serverData.publicEndpoint}
                    Name = ${serverData.serverName}
                    Location = ${serverData.location}
                    PublicKey = ${keys.publicKey.toBase64()}
                    """.trimIndent(),
                ),
            ),
        )
    }
}

private class FakeFailureRecoveryDebugProvider : WgServerDebugProvider {
    var multihopEnabled: Boolean = false
    var unavailable: Boolean = false

    override suspend fun isMultihopEnabled(): Boolean = multihopEnabled

    override suspend fun onMultihopAvailabilityChanged(available: Boolean) {
        unavailable = !available
    }

    override fun isMultihopUnavailable(): Boolean = multihopEnabled && unavailable
}

private class FakeRecoveryEntryPickStore : MultihopEntryPickStore {
    override var multihopEntryPick: MultihopEntryPick? = null
}

private class FakeRecoveryEntryExclusionStore : MultihopEntryExclusionStore {
    override var excludedEntryCities: Map<String, Long> = emptyMap()
    override var consecutiveFailedEntryCities: Set<String> = emptySet()
    override var currentEntryCityKey: String? = null
    override var multihopEntryPoolCities: Set<String> = emptySet()
}
