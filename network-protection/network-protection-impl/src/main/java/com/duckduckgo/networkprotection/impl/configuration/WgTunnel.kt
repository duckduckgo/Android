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

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.di.scopes.VpnScope
import com.duckduckgo.networkprotection.impl.config.NetPDefaultConfigProvider
import com.duckduckgo.networkprotection.impl.configuration.WgServerApi.Mode.FailureRecovery
import com.wireguard.config.Config
import com.wireguard.config.InetNetwork
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import com.wireguard.crypto.KeyPair
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.binding
import logcat.LogPriority.ERROR
import logcat.asLog
import logcat.logcat
import java.io.BufferedReader
import java.io.StringReader
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Qualifier

/**
 * This class exposes a read-write version of the WG config
 */
interface WgTunnel {
    /**
     * Creates a new wireguard [Config] and returns it
     * If one exists, updates it and returns it but doesn't store it internally.
     *
     * @param keyPair is the private/public key [KeyPair] to be used in the wireguard [Config]
     */
    suspend fun createWgConfig(keyPair: KeyPair? = null): Result<Config>

    /**
     * Creates a new wireguard [Config], returns it and stores it internally.
     * If one exists, updates it and returns it and also stores it internally.
     *
     * @param keyPair is the private/public key [KeyPair] to be used in the wireguard [Config]
     */
    suspend fun createAndSetWgConfig(keyPair: KeyPair? = null): Result<Config>

    /**
     * Registers a fresh key pair on a server other than [exitServerName] and returns the config of that entry hop.
     * The config is not stored: it only lives as long as the multihop tunnel using it.
     */
    suspend fun createMultihopEntryConfig(exitServerName: String): Result<Config>

    /**
     * Marks the currently stored tunnel config as potentially unhealthy
     */
    suspend fun markTunnelUnhealthy()

    /**
     * Marks the currently stored tunnel config as healthy
     */
    suspend fun markTunnelHealthy()
}

/**
 * This class exposes a read-only version of the WG config
 */
interface WgTunnelConfig {
    /**
     * @return the currently stored [Config] or null
     */
    suspend fun getWgConfig(): Config?

    /**
     * @return returns the  [Config] creation timestamp in milliseconds
     */
    suspend fun getWgConfigCreatedAt(): Long

    /**
     * Clear the current wireguard [Config]
     */
    fun clearWgConfig()

    fun setWgConfig(config: Config)

    /**
     * @return the endpoint port the tunnel was last configured with, or 0 if none
     */
    fun getTunnelActivePort(): Long

    /**
     * @param port the endpoint port the tunnel is being configured with
     */
    fun setTunnelActivePort(port: Long)

    /**
     * @return all ports advertised by the current server
     */
    fun getServerAdvertisedPorts(): List<Long>

    /**
     * @return the server's default port
     */
    fun getServerDefaultPort(): Long

    /**
     * @return the "City, CC" location of the multihop entry server, or null when the tunnel is single hop
     */
    fun getMultihopEntryLocation(): String?

    /**
     * @param location the multihop entry server location, or null for a single hop tunnel
     */
    fun setMultihopEntryLocation(location: String?)
}

@ContributesBinding(
    scope = AppScope::class,
    binding = binding<WgTunnelConfig>(),
)
class RealWgTunnelConfig @Inject constructor(
    @InternalApi private val wgTunnelStore: WgTunnelStore,
) : WgTunnelConfig {
    override suspend fun getWgConfig(): Config? {
        return wgTunnelStore.wireguardConfig
    }

    override suspend fun getWgConfigCreatedAt(): Long {
        return wgTunnelStore.lastPrivateKeyUpdateTimeInMillis
    }

    override fun clearWgConfig() {
        wgTunnelStore.wireguardConfig = null
        wgTunnelStore.multihopEntryLocation = null
        wgTunnelStore.excludedEntryCities = emptyMap()
        wgTunnelStore.consecutiveFailedEntryCities = emptySet()
        wgTunnelStore.currentEntryCityKey = null
        wgTunnelStore.multihopEntryPoolCities = emptySet()

        wgTunnelStore.activePort = 0L
    }

    override fun setWgConfig(config: Config) {
        wgTunnelStore.wireguardConfig = config
        wgTunnelStore.activePort = 0L
    }

    override fun getTunnelActivePort(): Long {
        return wgTunnelStore.activePort
    }

    override fun setTunnelActivePort(port: Long) {
        wgTunnelStore.activePort = port
    }

    override fun getServerAdvertisedPorts(): List<Long> {
        return wgTunnelStore.advertisedPorts
    }

    override fun getServerDefaultPort(): Long {
        return wgTunnelStore.serverDefaultPort
    }

    override fun getMultihopEntryLocation(): String? {
        return wgTunnelStore.multihopEntryLocation
    }

    override fun setMultihopEntryLocation(location: String?) {
        wgTunnelStore.multihopEntryLocation = location
    }
}

@ContributesBinding(
    scope = VpnScope::class,
    binding = binding<WgTunnel>(),
)
class RealWgTunnel @Inject constructor(
    private val wgServerApi: WgServerApi,
    private val netPDefaultConfigProvider: NetPDefaultConfigProvider,
    @InternalApi private val wgTunnelStore: WgTunnelStore,
) : WgTunnel {

    private var isTunnelHealthy = true

    override suspend fun createWgConfig(keyPair: KeyPair?): Result<Config> {
        try {
            // return updated existing config or new one
            val config = wgTunnelStore.wireguardConfig?.let outerLet@{ wgConfig ->
                // if new keys are provided and are different from current key, fetch new config
                keyPair?.let { newKeys ->
                    if (wgConfig.`interface`.keyPair != newKeys) {
                        logcat { "Different keys, fetching new config" }
                        return@outerLet fetchNewConfig(keyPair)
                    }
                }

                // if tunnel is marked unhealthy fetch new config
                if (!isTunnelHealthy) {
                    return@outerLet fetchNewConfig(keyPair ?: wgConfig.`interface`.keyPair)
                }

                logcat { "Updating existing WG config" }

                val newConfigBuilder = wgConfig.builder
                val oldInterfaceBuilder = wgConfig.`interface`.builder

                // update exclusion list and routes
                wgConfig.builder.apply {
                    setInterface(
                        oldInterfaceBuilder.apply {
                            // update excluded applications
                            includedApplications.clear()
                            excludedApplications.clear()
                            excludeApplications(netPDefaultConfigProvider.exclusionList())

                            routes.clear()
                            addRoutes(
                                netPDefaultConfigProvider.routes().map {
                                    InetNetwork.parse("${it.key}/${it.value}")
                                },
                            )
                        }.build(),
                    )
                }.build()

                newConfigBuilder.build()
            } ?: fetchNewConfig(keyPair)

            return Result.success(config)
        } catch (e: Throwable) {
            logcat(ERROR) { "Error getting WgTunnelData: ${e.asLog()}" }
            return Result.failure(e)
        }
    }

    override suspend fun createAndSetWgConfig(keyPair: KeyPair?): Result<Config> {
        markTunnelHealthy() // reset tunnel health
        val result = createWgConfig(keyPair)
        if (result.isFailure) {
            return result
        }
        wgTunnelStore.wireguardConfig = result.getOrThrow()
        return result
    }

    override suspend fun createMultihopEntryConfig(exitServerName: String): Result<Config> = runCatching {
        val keyPair = KeyPair()
        val serverData = wgServerApi.registerMultihopEntryKey(keyPair.publicKey.toBase64(), exitServerName)
            ?: throw IllegalStateException("No multihop entry server available")

        Config.Builder()
            .setInterface(
                Interface.Builder()
                    .setKeyPair(keyPair)
                    .addAddress(InetNetwork.parse(serverData.address))
                    .build(),
            )
            .addPeer(
                Peer.Builder()
                    .parsePublicKey(serverData.publicKey)
                    .parseAllowedIPs("0.0.0.0/0,::/0")
                    .parseEndpoint(serverData.publicEndpoint)
                    .setName(serverData.serverName)
                    .setLocation(serverData.location.orEmpty())
                    .build(),
            )
            .build()
    }.onFailure {
        logcat(ERROR) { "Multihop: failed to create entry config: ${it.asLog()}" }
    }

    override suspend fun markTunnelUnhealthy() {
        isTunnelHealthy = false
    }

    override suspend fun markTunnelHealthy() {
        isTunnelHealthy = true
    }

    private suspend fun fetchNewConfig(keyPair: KeyPair?): Config {
        @Suppress("NAME_SHADOWING")
        val keyPair = keyPair ?: KeyPair()
        val publicKey = keyPair.publicKey.toBase64()
        val privateKey = keyPair.privateKey.toBase64()

        // throw on error
        val mode = if (!isTunnelHealthy) {
            FailureRecovery(currentServer = wgTunnelStore.wireguardConfig?.asServerDetails()?.serverName ?: "*")
        } else {
            null
        }

        val serverData = kotlin.runCatching {
            wgServerApi.registerPublicKey(publicKey, mode = mode) ?: throw NullPointerException("serverData = null")
        }.onFailure {
            logcat(ERROR) { "Error registering public key" }
        }.getOrThrow()

        // Store port information
        wgTunnelStore.advertisedPorts = serverData.ports
        val defaultPort = serverData.publicEndpoint.substringAfterLast(":").toLongOrNull() ?: 0L
        wgTunnelStore.serverDefaultPort = defaultPort

        return Config.Builder()
            .setInterface(
                Interface.Builder()
                    .parsePrivateKey(privateKey)
                    .addAddress(InetNetwork.parse(serverData.address))
                    .apply {
                        addDnsServer(InetAddress.getByName(serverData.gateway))
                    }
                    .excludeApplications(netPDefaultConfigProvider.exclusionList())
                    .setMtu(netPDefaultConfigProvider.mtu())
                    .build(),
            )
            .addPeer(
                Peer.Builder()
                    .parsePublicKey(serverData.publicKey)
                    // peer is a relay server that bounces all internet & VPN traffic (like a proxy), including IPv6
                    .parseAllowedIPs("0.0.0.0/0,::/0")
                    .parseEndpoint(serverData.publicEndpoint)
                    .setName(serverData.serverName)
                    .setLocation(serverData.location.orEmpty())
                    .build(),
            )
            .build()
    }
}

@Retention(AnnotationRetention.BINARY)
@Qualifier
private annotation class InternalApi

class WgTunnelStore constructor(
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) : MultihopEntryPickStore, MultihopEntryExclusionStore {
    private val prefs: SharedPreferences by lazy {
        sharedPreferencesProvider.getSharedPreferences(FILENAME, multiprocess = true, migrate = false)
    }

    var wireguardConfig: Config?
        get() {
            val wgQuickString = prefs.getString(KEY_WG_CONFIG, null)
            return wgQuickString?.let {
                Config.parse(BufferedReader(StringReader(it)))
            }
        }
        set(value) {
            val oldConfig = prefs.getString(KEY_WG_CONFIG, null)?.let {
                Config.parse(BufferedReader(StringReader(it)))
            }
            // nothing to update
            if (oldConfig == value) return

            prefs.edit(commit = true) { putString(KEY_WG_CONFIG, value?.toWgQuickString()) }
            if (value == null) {
                lastPrivateKeyUpdateTimeInMillis = -1
            } else if (oldConfig?.`interface`?.keyPair != value.`interface`.keyPair) {
                lastPrivateKeyUpdateTimeInMillis = System.currentTimeMillis()
            }
        }

    var lastPrivateKeyUpdateTimeInMillis: Long
        get() = prefs.getLong(KEY_WG_PRIVATE_KEY_LAST_UPDATE, -1L)
        set(value) {
            prefs.edit(commit = true) { putLong(KEY_WG_PRIVATE_KEY_LAST_UPDATE, value) }
        }

    var activePort: Long
        get() = prefs.getLong(KEY_ACTIVE_PORT, 0L)
        set(value) {
            prefs.edit(commit = true) { putLong(KEY_ACTIVE_PORT, value) }
        }

    var advertisedPorts: List<Long>
        get() {
            val portsString = prefs.getString(KEY_ADVERTISED_PORTS, null)
            return portsString?.split(",")?.mapNotNull { it.toLongOrNull() } ?: emptyList()
        }
        set(value) {
            prefs.edit(commit = true) { putString(KEY_ADVERTISED_PORTS, value.joinToString(",")) }
        }

    var serverDefaultPort: Long
        get() = prefs.getLong(KEY_SERVER_DEFAULT_PORT, 0L)
        set(value) {
            prefs.edit(commit = true) { putLong(KEY_SERVER_DEFAULT_PORT, value) }
        }

    var multihopEntryLocation: String?
        get() = prefs.getString(KEY_MULTIHOP_ENTRY_LOCATION, null)
        set(value) {
            prefs.edit(commit = true) { putString(KEY_MULTIHOP_ENTRY_LOCATION, value) }
        }

    override var multihopEntryPick: MultihopEntryPick?
        get() {
            val serverName = prefs.getString(KEY_MULTIHOP_ENTRY_PICK_SERVER, null) ?: return null
            val pickedAtMillis = prefs.getLong(KEY_MULTIHOP_ENTRY_PICK_AT, -1L).takeIf { it >= 0 } ?: return null
            return MultihopEntryPick(serverName, pickedAtMillis, prefs.getString(KEY_MULTIHOP_ENTRY_PICK_EXIT, null))
        }
        set(value) {
            prefs.edit(commit = true) {
                putString(KEY_MULTIHOP_ENTRY_PICK_SERVER, value?.serverName)
                putLong(KEY_MULTIHOP_ENTRY_PICK_AT, value?.pickedAtMillis ?: -1L)
                putString(KEY_MULTIHOP_ENTRY_PICK_EXIT, value?.exitCity)
            }
        }

    override var excludedEntryCities: Map<String, Long>
        get() = prefs.getStringSet(KEY_MULTIHOP_EXCLUDED_CITIES, null)
            .orEmpty()
            .mapNotNull { entry ->
                val sep = entry.lastIndexOf('|')
                if (sep <= 0) return@mapNotNull null
                val timestamp = entry.substring(sep + 1).toLongOrNull() ?: return@mapNotNull null
                entry.substring(0, sep) to timestamp
            }
            .toMap()
        set(value) {
            val encoded = value.entries.map { (city, timestamp) -> "$city|$timestamp" }.toSet()
            prefs.edit(commit = true) { putStringSet(KEY_MULTIHOP_EXCLUDED_CITIES, encoded) }
        }

    override var consecutiveFailedEntryCities: Set<String>
        get() = prefs.getStringSet(KEY_MULTIHOP_CONSECUTIVE_FAILED_CITIES, null)?.toSet().orEmpty()
        set(value) {
            prefs.edit(commit = true) { putStringSet(KEY_MULTIHOP_CONSECUTIVE_FAILED_CITIES, value.toSet()) }
        }

    override var currentEntryCityKey: String?
        get() = prefs.getString(KEY_MULTIHOP_CURRENT_ENTRY_CITY_KEY, null)
        set(value) {
            prefs.edit(commit = true) {
                if (value == null) remove(KEY_MULTIHOP_CURRENT_ENTRY_CITY_KEY) else putString(KEY_MULTIHOP_CURRENT_ENTRY_CITY_KEY, value)
            }
        }

    override var multihopEntryPoolCities: Set<String>
        get() = prefs.getStringSet(KEY_MULTIHOP_ENTRY_POOL_CITIES, null)?.toSet().orEmpty()
        set(value) {
            prefs.edit(commit = true) { putStringSet(KEY_MULTIHOP_ENTRY_POOL_CITIES, value.toSet()) }
        }

    companion object {
        private const val FILENAME = "com.duckduckgo.vpn.tunnel.config.v1"
        private const val KEY_WG_CONFIG = "wg_config_key"
        private const val KEY_WG_PRIVATE_KEY_LAST_UPDATE = "wg_private_key_last_update"
        private const val KEY_ACTIVE_PORT = "wg_active_port"
        private const val KEY_ADVERTISED_PORTS = "wg_advertised_ports"
        private const val KEY_SERVER_DEFAULT_PORT = "wg_server_default_port"
        private const val KEY_MULTIHOP_ENTRY_LOCATION = "wg_multihop_entry_location"
        private const val KEY_MULTIHOP_ENTRY_PICK_SERVER = "wg_multihop_entry_pick_server"
        private const val KEY_MULTIHOP_ENTRY_PICK_AT = "wg_multihop_entry_pick_at"
        private const val KEY_MULTIHOP_ENTRY_PICK_EXIT = "wg_multihop_entry_pick_exit"
        private const val KEY_MULTIHOP_EXCLUDED_CITIES = "wg_multihop_excluded_cities"
        private const val KEY_MULTIHOP_CONSECUTIVE_FAILED_CITIES = "wg_multihop_consecutive_failed_cities"
        private const val KEY_MULTIHOP_CURRENT_ENTRY_CITY_KEY = "wg_multihop_current_entry_city_key"
        private const val KEY_MULTIHOP_ENTRY_POOL_CITIES = "wg_multihop_entry_pool_cities"
    }
}

@BindingContainer
@ContributesTo(AppScope::class)
object WgTunnelStoreModule {
    @Provides
    @InternalApi
    fun provideWgTunnelStore(preferencesProvider: SharedPreferencesProvider): WgTunnelStore {
        return WgTunnelStore(preferencesProvider)
    }

    @Provides
    fun provideMultihopEntryPickStore(@InternalApi wgTunnelStore: WgTunnelStore): MultihopEntryPickStore = wgTunnelStore

    @Provides
    fun provideMultihopEntryExclusionStore(@InternalApi wgTunnelStore: WgTunnelStore): MultihopEntryExclusionStore = wgTunnelStore
}
