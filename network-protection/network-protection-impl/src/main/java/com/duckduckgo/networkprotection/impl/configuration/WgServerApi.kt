/*
 * Copyright (c) 2022 DuckDuckGo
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
import com.duckduckgo.appbuildconfig.api.isInternalBuild
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.di.scopes.VpnScope
import com.duckduckgo.networkprotection.impl.CurrentTimeProvider
import com.duckduckgo.networkprotection.impl.configuration.WgServerApi.Mode
import com.duckduckgo.networkprotection.impl.configuration.WgServerApi.Mode.FailureRecovery
import com.duckduckgo.networkprotection.impl.configuration.WgServerApi.WgServerData
import com.duckduckgo.networkprotection.impl.settings.geoswitching.NetpEgressServersProvider
import dev.zacsweers.metro.ContributesBinding
import logcat.LogPriority.ERROR
import logcat.logcat
import java.time.Instant
import javax.inject.Inject
import kotlin.random.Random

interface WgServerApi {
    data class WgServerData(
        val serverName: String,
        val publicKey: String,
        val publicEndpoint: String,
        val address: String,
        val location: String?,
        val gateway: String,
        val ports: List<Long> = emptyList(),
    )

    suspend fun registerPublicKey(
        publicKey: String,
        mode: Mode? = null,
    ): WgServerData?

    /**
     * Registers [publicKey] on the entry server of a multihop tunnel: a server in a different country than [exitServerName], picked
     * at random among the cities that add little detour to the path from the user to the exit, and kept for a day. Returns null when no
     * such server is available.
     */
    suspend fun registerMultihopEntryKey(
        publicKey: String,
        exitServerName: String,
    ): WgServerData?

    sealed class Mode {
        data class FailureRecovery(val currentServer: String) : Mode() {
            override fun toString(): String {
                return "failureRecovery"
            }
        }
    }
}

@ContributesBinding(VpnScope::class)
class RealWgServerApi @Inject constructor(
    private val wgVpnControllerService: WgVpnControllerService,
    private val serverDebugProvider: WgServerDebugProvider,
    private val netNetpEgressServersProvider: NetpEgressServersProvider,
    private val appBuildConfig: AppBuildConfig,
    private val multihopEntryPickStore: MultihopEntryPickStore,
    private val multihopEntryExclusionStore: MultihopEntryExclusionStore,
    private val currentTimeProvider: CurrentTimeProvider,
    private val random: Random = Random.Default,
) : WgServerApi {

    override suspend fun registerPublicKey(
        publicKey: String,
        mode: Mode?,
    ): WgServerData? {
        // For internal builds, fetches every egress server (in no particular order), caches them, and returns the dev-settings selection
        // if it is one of them, else null
        val selectedServer = if (appBuildConfig.isInternalBuild()) {
            wgVpnControllerService.getServers().map { it.server }
                .also { fetchedServers ->
                    logcat { "Fetched servers ${fetchedServers.map { it.name }}" }
                    serverDebugProvider.cacheServers(fetchedServers)
                }
                .map { it.name }
                .firstOrNull { serverName ->
                    serverDebugProvider.getSelectedServerName()?.let { userSelectedServer ->
                        serverName == userSelectedServer
                    } ?: false
                }
        } else {
            null
        }

        val userPreferredLocation = netNetpEgressServersProvider.updateServerLocationsAndReturnPreferred(
            wgVpnControllerService.getEligibleLocations(),
        )
        val registerKeyBody = if (mode is FailureRecovery) {
            RegisterKeyBody(publicKey = publicKey, server = mode.currentServer, mode = mode.toString())
        } else if (selectedServer != null) {
            RegisterKeyBody(publicKey = publicKey, server = selectedServer)
        } else if (userPreferredLocation != null) {
            if (userPreferredLocation.cityName != null) {
                RegisterKeyBody(
                    publicKey = publicKey,
                    country = userPreferredLocation.countryCode,
                    city = userPreferredLocation.cityName,
                )
            } else {
                RegisterKeyBody(publicKey = publicKey, country = userPreferredLocation.countryCode)
            }
        } else {
            RegisterKeyBody(publicKey = publicKey, server = "*")
        }

        return wgVpnControllerService.registerKey(registerKeyBody)
            .run {
                logcat { "Register key in $selectedServer" }
                logcat { "Register key returned ${this.map { it.server.name }}" }
                val server = this.firstOrNull()?.toWgServerData()
                logcat { "Selected Egress server is $server" }
                server
            }
    }

    override suspend fun registerMultihopEntryKey(
        publicKey: String,
        exitServerName: String,
    ): WgServerData? {
        val servers = wgVpnControllerService.getServers().map { it.server.toMultihopServer() }
        val exit = servers.firstOrNull { it.name == exitServerName }
        val exitCountry = exit?.country
            ?: return null.also { logcat(ERROR) { "Multihop: exit $exitServerName has no known country" } }

        val nowMillis = currentTimeProvider.getTimeInMillis()
        val activeExclusions = pruneExpiredExclusions(multihopEntryExclusionStore.excludedEntryCities, nowMillis)
        if (activeExclusions.size != multihopEntryExclusionStore.excludedEntryCities.size) {
            multihopEntryExclusionStore.excludedEntryCities = activeExclusions
        }
        val excludedCities = activeExclusions.keys

        serverDebugProvider.getMultihopEntryServerName()?.let { overrideName ->
            multihopEntryOverride(servers, exitCountry, overrideName, excludedCities)?.let {
                logcat { "Multihop: registering entry key in ${it.name}, exit is $exitServerName (override)" }
                multihopEntryExclusionStore.multihopEntryPoolCities = emptySet()
                return registerKey(publicKey, it.name)?.also { _ ->
                    multihopEntryExclusionStore.currentEntryCityKey = it.cityKey()?.let(::normalizeMultihopCityKey) ?: it.name.lowercase()
                }
            }
            logcat { "Multihop: ignoring entry override $overrideName, it is unknown, excluded, or in the exit's country ($exitCountry)" }
        }

        // The controller resolves "*" to the server nearest to the user
        val nearest = wgVpnControllerService.registerKey(RegisterKeyBody(publicKey = publicKey, server = "*")).firstOrNull()
            ?: return null.also { logcat(ERROR) { "Multihop: no server nearest to the user" } }
        val nearestServer = nearest.server.toMultihopServer()
        multihopEntryPool(servers, exit, nearestServer)?.let { fullPool ->
            multihopEntryExclusionStore.multihopEntryPoolCities = fullPool.cities
                .mapNotNull { city -> city.firstOrNull()?.cityKey()?.let(::normalizeMultihopCityKey) }
                .toSet()
        } ?: run {
            multihopEntryExclusionStore.multihopEntryPoolCities = emptySet()
        }
        val entry = multihopEntryNear(
            servers = servers,
            exit = exit,
            nearestToUser = nearestServer,
            lastPick = multihopEntryPickStore.multihopEntryPick,
            nowMillis = nowMillis,
            random = random,
            excludedCities = excludedCities,
        ) ?: return null.also { logcat(ERROR) { "Multihop: no entry server outside $exitCountry, the exit's country" } }

        val nearestName = nearest.server.name
        val reason = when (entry) {
            is MultihopEntry.RandomWithinDetour -> "random among ${entry.pool.describe()}"
            is MultihopEntry.Kept -> "kept from ${Instant.ofEpochMilli(entry.pickedAtMillis)}, among ${entry.pool.describe()}"
            is MultihopEntry.NearestToUser -> "nearest to the user"
            is MultihopEntry.ClosestToNearest -> "closest to $nearestName outside $exitCountry"
            is MultihopEntry.FirstOutsideExitCountry -> "first outside $exitCountry, coordinates missing"
        }
        logcat { "Multihop: registering entry key in ${entry.server.name}, exit is $exitServerName ($reason)" }
        // The "*" registration already put the key on the nearest server
        val registered = if (entry.server.name == nearestName) nearest.toWgServerData() else registerKey(publicKey, entry.server.name)
        if (registered != null) {
            multihopEntryExclusionStore.currentEntryCityKey =
                entry.server.cityKey()?.let(::normalizeMultihopCityKey) ?: entry.server.name.lowercase()
            if (entry is MultihopEntry.RandomWithinDetour) {
                multihopEntryPickStore.multihopEntryPick = MultihopEntryPick(entry.server.name, nowMillis, entry.pool.exitCity)
            }
        }
        return registered
    }

    // Names the nearest server last, as "detour of <name>": the demo parses it from the log line
    private fun MultihopEntryPool.describe(): String {
        val count = if (cities.size == 1) "1 city" else "${cities.size} cities"
        val budget = if (withinBudget) "within ${MultihopEntryPool.DETOUR_BUDGET_KM.toInt()}km" else "with the least"
        return "$count $budget detour of ${nearestToUser.name}"
    }

    private suspend fun registerKey(
        publicKey: String,
        serverName: String,
    ): WgServerData? = wgVpnControllerService.registerKey(RegisterKeyBody(publicKey = publicKey, server = serverName))
        .firstOrNull()?.toWgServerData()

    private fun EligibleServerInfo.toWgServerData(): WgServerData = WgServerData(
        serverName = server.name,
        publicKey = server.publicKey,
        publicEndpoint = server.extractPublicEndpoint(),
        address = allowedIPs.first(),
        gateway = server.internalIp,
        location = server.attributes.extractLocation(),
        ports = server.ports.orEmpty().ifEmpty { listOf(server.port) },
    )

    private fun Server.extractPublicEndpoint(): String {
        return if (ips.isNotEmpty()) {
            ips[0]
        } else {
            hostnames[0]
        } + ":" + port
    }

    private fun Map<String, Any?>.extractLocation(): String? {
        val serverAttributes = ServerAttributes(this)

        return if (serverAttributes.country != null && serverAttributes.city != null) {
            "${serverAttributes.city}, ${serverAttributes.country!!.uppercase()}"
        } else {
            null
        }
    }

    private data class ServerAttributes(val map: Map<String, Any?>) {
        // withDefault wraps the map to return null for missing keys
        private val attributes = map.withDefault { null }

        val city: String? by attributes
        val country: String? by attributes
    }
}

interface WgServerDebugProvider {
    suspend fun getSelectedServerName(): String? = null

    /** Client-side multihop is an internal-build proof of concept, so only the internal binding can turn it on. */
    suspend fun isMultihopEnabled(): Boolean = false

    suspend fun getMultihopEntryServerName(): String? = null

    /** Called by multihop recovery when entry connectivity becomes unavailable (false) or recovers (true). */
    suspend fun onMultihopAvailabilityChanged(available: Boolean) {
        /* noop */
    }

    /** True when multihop is enabled and currently in the fail-closed "unavailable" state. */
    fun isMultihopUnavailable(): Boolean = false

    suspend fun clearSelectedServerName() {
        /* noop */
    }

    suspend fun cacheServers(servers: List<Server>) {
        /* noop */
    }
}

// Contribute just the default dummy implementation
@ContributesBinding(AppScope::class)
class WgServerDebugProviderImpl @Inject constructor() : WgServerDebugProvider
