/*
 * Copyright (c) 2023 DuckDuckGo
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

package com.duckduckgo.networkprotection.impl.configuration

import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.appbuildconfig.api.BuildFlavor.INTERNAL
import com.duckduckgo.networkprotection.impl.CurrentTimeProvider
import com.duckduckgo.networkprotection.impl.configuration.WgServerApi.WgServerData
import com.duckduckgo.networkprotection.impl.settings.geoswitching.NetpEgressServersProvider
import com.duckduckgo.networkprotection.impl.settings.geoswitching.NetpEgressServersProvider.PreferredLocation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.random.Random

class RealWgServerApiTest {
    private val wgVpnControllerService = FakeWgVpnControllerService()

    private lateinit var productionWgServerDebugProvider: DefaultWgServerDebugProvider
    private lateinit var internalWgServerDebugProvider: FakeWgServerDebugProvider
    private lateinit var productionApi: RealWgServerApi
    private lateinit var internalApi: RealWgServerApi
    private val multihopEntryPickStore = FakeMultihopEntryPickStore()
    private val multihopEntryExclusionStore = FakeMultihopEntryExclusionStore()
    private val currentTimeProvider = FakeCurrentTimeProvider(1_000_000_000_000L)
    private val random = FixedIndexRandom()

    @Mock
    private lateinit var netpEgressServersProvider: NetpEgressServersProvider

    @Mock
    private lateinit var appBuildConfig: AppBuildConfig

    @Before
    fun setUp() {
        MockitoAnnotations.openMocks(this)

        productionWgServerDebugProvider = DefaultWgServerDebugProvider()
        internalWgServerDebugProvider = FakeWgServerDebugProvider()

        internalApi = RealWgServerApi(
            wgVpnControllerService,
            internalWgServerDebugProvider,
            netpEgressServersProvider,
            appBuildConfig,
            multihopEntryPickStore,
            multihopEntryExclusionStore,
            currentTimeProvider,
            random,
        )
        productionApi = RealWgServerApi(
            wgVpnControllerService,
            productionWgServerDebugProvider,
            netpEgressServersProvider,
            appBuildConfig,
            multihopEntryPickStore,
            multihopEntryExclusionStore,
            currentTimeProvider,
            random,
        )
    }

    // The fake controller resolves "*" to egress.usw.1, in El Segundo. With exit egress.euw.2 (Rotterdam) the pool by detour is
    // El Segundo (usw.1, usw.2: 0km), Des Moines (usc: 334km) and Newark (use.2, use.1: 830km); with exit egress.use.1 (Newark)
    // nothing outside the US is within 2000km, so the pool is the one city with the least detour, Rotterdam (euw.2, euw.1).

    @Test
    fun whenNearestServerIsInExitCountryThenMultihopEntryIsPickedOutsideIt() = runTest {
        random.indices(0, 1)

        assertEquals("egress.euw.1", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.use.1")?.serverName)
        assertEquals(listOf("*", "egress.euw.1"), wgVpnControllerService.registeredServers)
    }

    @Test
    fun whenPickIsTheNearestServerThenItsRegistrationIsReused() = runTest {
        random.indices(0, 0)

        assertEquals("egress.usw.1", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.2")?.serverName)
        assertEquals(listOf("*"), wgVpnControllerService.registeredServers)
    }

    @Test
    fun whenEntryIsPickedThenThePickIsStored() = runTest {
        random.indices(1, 0)

        assertEquals("egress.usc", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.2")?.serverName)
        assertEquals(MultihopEntryPick("egress.usc", currentTimeProvider.millis, ROTTERDAM), multihopEntryPickStore.multihopEntryPick)
    }

    @Test
    fun whenLastPickIsUnderADayOldAndItsCityIsStillInPoolThenItIsKeptWithItsTime() = runTest {
        val lastPick = MultihopEntryPick("egress.use.2", currentTimeProvider.millis - 23 * HOUR, ROTTERDAM)
        multihopEntryPickStore.multihopEntryPick = lastPick

        assertEquals("egress.use.2", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.2")?.serverName)
        assertEquals(lastPick, multihopEntryPickStore.multihopEntryPick)
    }

    @Test
    fun whenExitIsAnotherServerInTheSameCityThenLastPickIsKept() = runTest {
        random.indices(2, 0)
        assertEquals("egress.use.2", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.2")?.serverName)
        random.indices(0, 0)

        assertEquals("egress.use.2", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.1")?.serverName)
    }

    @Test
    fun whenLastPickWasForAnotherExitCityThenEntryIsPickedAgainEvenIfInPool() = runTest {
        multihopEntryPickStore.multihopEntryPick = MultihopEntryPick("egress.use.2", currentTimeProvider.millis - HOUR, "Lisbon, pt")
        random.indices(0, 1)

        assertEquals("egress.usw.2", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.2")?.serverName)
        assertEquals(MultihopEntryPick("egress.usw.2", currentTimeProvider.millis, ROTTERDAM), multihopEntryPickStore.multihopEntryPick)
    }

    @Test
    fun whenLastPickHasNoExitRecordedThenEntryIsPickedAgain() = runTest {
        multihopEntryPickStore.multihopEntryPick = MultihopEntryPick("egress.use.2", currentTimeProvider.millis - HOUR, exitCity = null)
        random.indices(0, 1)

        assertEquals("egress.usw.2", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.2")?.serverName)
        assertEquals(MultihopEntryPick("egress.usw.2", currentTimeProvider.millis, ROTTERDAM), multihopEntryPickStore.multihopEntryPick)
    }

    @Test
    fun whenLastPickIsADayOldThenEntryIsPickedAgain() = runTest {
        multihopEntryPickStore.multihopEntryPick = MultihopEntryPick("egress.use.2", currentTimeProvider.millis - 24 * HOUR, ROTTERDAM)
        random.indices(0, 1)

        assertEquals("egress.usw.2", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.2")?.serverName)
        assertEquals(MultihopEntryPick("egress.usw.2", currentTimeProvider.millis, ROTTERDAM), multihopEntryPickStore.multihopEntryPick)
    }

    @Test
    fun whenExitChangesAndLastPickLeavesThePoolThenEntryIsPickedAgain() = runTest {
        multihopEntryPickStore.multihopEntryPick = MultihopEntryPick("egress.use.2", currentTimeProvider.millis - HOUR, ROTTERDAM)
        random.indices(0, 0)

        assertEquals("egress.euw.2", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.use.1")?.serverName)
        assertEquals(MultihopEntryPick("egress.euw.2", currentTimeProvider.millis, NEWARK), multihopEntryPickStore.multihopEntryPick)
    }

    @Test
    fun whenEntryOverrideIsOutsideExitCountryThenMultihopEntryIsOverride() = runTest {
        internalWgServerDebugProvider.multihopEntryServer = "egress.euw.1"
        multihopEntryPickStore.multihopEntryPick = MultihopEntryPick("egress.euw.2", currentTimeProvider.millis - HOUR, "El Segundo, us")
        multihopEntryExclusionStore.multihopEntryPoolCities = setOf("madrid, es")

        assertEquals("egress.euw.1", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.usw.1")?.serverName)
        assertEquals(listOf("egress.euw.1"), wgVpnControllerService.registeredServers)
        assertTrue(multihopEntryExclusionStore.multihopEntryPoolCities.isEmpty())
        assertEquals("rotterdam, nl", multihopEntryExclusionStore.currentEntryCityKey)
    }

    @Test
    fun whenEntryOverrideIsInExitCountryThenItIsIgnored() = runTest {
        internalWgServerDebugProvider.multihopEntryServer = "egress.use.2"

        assertEquals("egress.euw.2", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.usw.1")?.serverName)
    }

    @Test
    fun whenExitServerIsUnknownThenNoMultihopEntry() = runTest {
        assertNull(internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "gone"))
    }

    @Test
    fun whenEntryCityIsExcludedThenItIsSkippedAndPoolCitiesRecorded() = runTest {
        multihopEntryExclusionStore.excludedEntryCities = mapOf("el segundo, us" to currentTimeProvider.millis - 60_000L)
        random.indices(0, 0)

        assertEquals("egress.usc", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.2")?.serverName)
        assertEquals(setOf("el segundo, us", "des moines, us", "newark, us"), multihopEntryExclusionStore.multihopEntryPoolCities)
    }

    @Test
    fun whenAllPoolCitiesAreExcludedThenRegisterMultihopEntryKeyReturnsNull() = runTest {
        multihopEntryExclusionStore.excludedEntryCities = mapOf("rotterdam, nl" to currentTimeProvider.millis - 60_000L)

        assertNull(internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.use.1"))
    }

    @Test
    fun whenExclusionIsExpiredThenCityIsSelectableAgain() = runTest {
        multihopEntryExclusionStore.excludedEntryCities = mapOf(
            "el segundo, us" to currentTimeProvider.millis - MULTIHOP_EXCLUSION_TTL_MILLIS,
        )
        random.indices(0, 0)

        assertEquals("egress.usw.1", internalApi.registerMultihopEntryKey("testpublickey", exitServerName = "egress.euw.2")?.serverName)
        assertTrue(multihopEntryExclusionStore.excludedEntryCities.isEmpty())
    }

    @Test
    fun whenRegisterInProductionThenReturnTheFirstServer() = runTest {
        assertEquals(
            WgServerData(
                serverName = "egress.usw.1",
                publicKey = "R/BMR6Rr5rzvp7vSIWdAtgAmOLK9m7CqTcDynblM3Us=",
                publicEndpoint = "162.245.204.100:443",
                address = "10.64.169.158/32",
                location = "El Segundo, US",
                gateway = "1.2.3.4",
                ports = listOf(443, 51820),
            ),
            productionApi.registerPublicKey("testpublickey"),
        )
    }

    @Test
    fun whenServerOmitsPortsThenAdvertisedPortsFallsBackToServerPort() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(INTERNAL)
        internalWgServerDebugProvider.selectedServer = "egress.euw"

        assertEquals(listOf(443L), internalApi.registerPublicKey("testpublickey")!!.ports)
    }

    @Test
    fun whenServerSendsNullPortsThenAdvertisedPortsFallsBackToServerPort() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(INTERNAL)
        internalWgServerDebugProvider.selectedServer = "egress.euw.1"

        assertEquals(listOf(443L), internalApi.registerPublicKey("testpublickey")!!.ports)
    }

    @Test
    fun whenRegisterInInternalAndServerSelectedThenReturnSelectedServer() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(INTERNAL)
        internalWgServerDebugProvider.selectedServer = "egress.euw.2"

        assertEquals(
            WgServerData(
                serverName = "egress.euw.2",
                publicKey = "4PnM/V0CodegK44rd9fKTxxS9QDVTw13j8fxKsVud3s=",
                publicEndpoint = "31.204.129.39:443",
                address = "10.64.169.158/32",
                location = "Rotterdam, NL",
                gateway = "1.2.3.4",
                ports = listOf(443),
            ),
            internalApi.registerPublicKey("testpublickey"),
        )
    }

    @Test
    fun whenRegisterInInternalAndServerSelectedWithNoServerCountryThenReturnSelectedServerWithNullLocation() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(INTERNAL)
        internalWgServerDebugProvider.selectedServer = "egress.euw"

        assertEquals(
            WgServerData(
                serverName = "egress.euw",
                publicKey = "CLQMP4SFzpyvAzMj3rXwShm+3n6Yt68hGHBF67At+x0=",
                publicEndpoint = "euw.egress.np.duck.com:443",
                address = "10.64.169.158/32",
                location = null,
                gateway = "1.2.3.4",
                ports = listOf(443),
            ),
            internalApi.registerPublicKey("testpublickey"),
        )
    }

    @Test
    fun whenRegisterInInternalAndWrongServerSelectedThenReturnFirstServer() = runTest {
        internalWgServerDebugProvider.selectedServer = "egress.wrong"

        assertEquals(
            WgServerData(
                serverName = "egress.usw.1",
                publicKey = "R/BMR6Rr5rzvp7vSIWdAtgAmOLK9m7CqTcDynblM3Us=",
                publicEndpoint = "162.245.204.100:443",
                address = "10.64.169.158/32",
                location = "El Segundo, US",
                gateway = "1.2.3.4",
                ports = listOf(443, 51820),
            ),
            internalApi.registerPublicKey("testpublickey"),
        )
    }

    @Test
    fun whenRegisterInProductionThenDoNotCacheServers() = runTest {
        productionApi.registerPublicKey("testpublickey")

        assertTrue(internalWgServerDebugProvider.cachedServers.isEmpty())
    }

    @Test
    fun whenInternalFlavorGetWgServerDataThenStoreReturnedServers() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(INTERNAL)
        internalApi.registerPublicKey("testpublickey")

        assertEquals(8, internalWgServerDebugProvider.cachedServers.size)
    }

    @Test
    fun whenRegisterInProductionThenDownloadGeoswitchingData() = runTest {
        productionApi.registerPublicKey("testpublickey")

        verify(netpEgressServersProvider).updateServerLocationsAndReturnPreferred(wgVpnControllerService.getEligibleLocations())
    }

    @Test
    fun whenRegisterInInternalThenDownloadGeoswitchingData() = runTest {
        internalApi.registerPublicKey("testpublickey")

        verify(netpEgressServersProvider).updateServerLocationsAndReturnPreferred(wgVpnControllerService.getEligibleLocations())
    }

    @Test
    fun whenUserPreferredCountrySetThenRegisterPublicKeyShouldRequestForCountry() = runTest {
        whenever(netpEgressServersProvider.updateServerLocationsAndReturnPreferred(wgVpnControllerService.getEligibleLocations()))
            .thenReturn(PreferredLocation("nl"))

        assertEquals(
            WgServerData(
                serverName = "egress.euw.2",
                publicKey = "4PnM/V0CodegK44rd9fKTxxS9QDVTw13j8fxKsVud3s=",
                publicEndpoint = "31.204.129.39:443",
                address = "10.64.169.158/32",
                location = "Rotterdam, NL",
                gateway = "1.2.3.4",
                ports = listOf(443),
            ),
            productionApi.registerPublicKey("testpublickey"),
        )
    }

    @Test
    fun whenUserPreferredLocationSetThenRegisterPublicKeyShouldRequestForCountryAndCity() = runTest {
        whenever(netpEgressServersProvider.updateServerLocationsAndReturnPreferred(wgVpnControllerService.getEligibleLocations())).thenReturn(
            PreferredLocation(countryCode = "us", cityName = "Des Moines"),
        )

        assertEquals(
            WgServerData(
                serverName = "egress.usc",
                publicKey = "ovn9RpzUuvQ4XLQt6B3RKuEXGIxa5QpTnehjduZlcSE=",
                publicEndpoint = "109.200.208.196:443",
                address = "10.64.169.158/32",
                location = "Des Moines, US",
                gateway = "1.2.3.4",
                ports = listOf(443),
            ),
            productionApi.registerPublicKey("testpublickey"),
        )
    }

    @Test
    fun whenUserPreferredLocationSetAndInternalDebugServerSelectedThenRegisterPublicKeyShouldReturnDebugServer() = runTest {
        whenever(appBuildConfig.flavor).thenReturn(INTERNAL)
        internalWgServerDebugProvider.selectedServer = "egress.euw.2"
        whenever(netpEgressServersProvider.updateServerLocationsAndReturnPreferred(wgVpnControllerService.getEligibleLocations())).thenReturn(
            PreferredLocation(countryCode = "us", cityName = "Des Moines"),
        )

        assertEquals(
            WgServerData(
                serverName = "egress.euw.2",
                publicKey = "4PnM/V0CodegK44rd9fKTxxS9QDVTw13j8fxKsVud3s=",
                publicEndpoint = "31.204.129.39:443",
                address = "10.64.169.158/32",
                location = "Rotterdam, NL",
                gateway = "1.2.3.4",
                ports = listOf(443),
            ),
            internalApi.registerPublicKey("testpublickey"),
        )
    }
}

private class FakeWgServerDebugProvider() : WgServerDebugProvider {
    val cachedServers = mutableListOf<Server>()
    var selectedServer: String? = null
    var multihopEntryServer: String? = null

    override suspend fun getSelectedServerName(): String? = selectedServer

    override suspend fun getMultihopEntryServerName(): String? = multihopEntryServer

    override suspend fun cacheServers(servers: List<Server>) {
        cachedServers.clear()
        cachedServers.addAll(servers)
    }
}

private class DefaultWgServerDebugProvider : WgServerDebugProvider

private const val HOUR = 60 * 60 * 1000L

// Exit city keys as the pool builds them: city, then the lowercase country code
private const val ROTTERDAM = "Rotterdam, nl"
private const val NEWARK = "Newark, us"

private class FakeMultihopEntryPickStore : MultihopEntryPickStore {
    override var multihopEntryPick: MultihopEntryPick? = null
}

private class FakeMultihopEntryExclusionStore : MultihopEntryExclusionStore {
    override var excludedEntryCities: Map<String, Long> = emptyMap()
    override var consecutiveFailedEntryCities: Set<String> = emptySet()
    override var currentEntryCityKey: String? = null
    override var multihopEntryPoolCities: Set<String> = emptySet()
}

private class FakeCurrentTimeProvider(val millis: Long) : CurrentTimeProvider {
    override fun getTimeInMillis(): Long = millis
    override fun getTimeInEpochSeconds(): Long = millis / 1000
}

/** Answers each nextInt(until) with the next of [indices], then 0: the pool city's index, then the server's index within it. */
private class FixedIndexRandom : Random() {
    private val indices = ArrayDeque<Int>()

    fun indices(vararg values: Int) {
        indices.clear()
        indices.addAll(values.toList())
    }

    override fun nextBits(bitCount: Int): Int = 0
    override fun nextInt(until: Int): Int = (indices.removeFirstOrNull() ?: 0).also { require(it < until) }
}
