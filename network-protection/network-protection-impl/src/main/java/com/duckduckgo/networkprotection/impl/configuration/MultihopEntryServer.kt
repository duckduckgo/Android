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

package com.duckduckgo.networkprotection.impl.configuration

import com.duckduckgo.networkprotection.impl.configuration.MultihopEntryPool.Companion.DETOUR_BUDGET_KM
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntryPool.Companion.FALLBACK_DETOUR_BUDGET_KM
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntryPool.Companion.MAX_POOL
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntryPool.Companion.MIN_POOL
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** A VPN server as multihop entry selection sees it. */
internal data class MultihopServer(
    val name: String,
    /** Lowercase country code, or null when the controller sent none. */
    val country: String?,
    val coordinates: Coordinates?,
    /** The city name as the controller sent it, or null when it sent none. */
    val city: String? = null,
) {
    data class Coordinates(val latitude: Double, val longitude: Double)

    fun isOutside(country: String): Boolean = this.country != null && this.country != country
}

/** Servers in one city share this key: city and country, or coordinates rounded to 0.1 degrees when the controller sent no city. */
private fun MultihopServer.cityKey(coordinates: MultihopServer.Coordinates): String =
    city?.let { "$it, $country" } ?: "${(coordinates.latitude * 10).roundToInt()},${(coordinates.longitude * 10).roundToInt()}"

internal fun MultihopServer.cityKey(): String? =
    coordinates?.let { cityKey(it) } ?: city?.let { if (country != null) "$it, $country" else it }

internal fun normalizeMultihopCityKey(city: String): String =
    city.split(",").joinToString(", ") { it.trim() }.lowercase()

internal fun MultihopServer.isExcluded(excludedNormalized: Set<String>): Boolean {
    if (excludedNormalized.isEmpty()) return false
    val key = cityKey()?.let(::normalizeMultihopCityKey)
    if (key != null && key in excludedNormalized) return true
    if (city?.trim()?.lowercase()?.let { it in excludedNormalized } == true) return true
    return name.lowercase() in excludedNormalized
}

internal fun Server.toMultihopServer(): MultihopServer {
    val latitude = (attributes["latitude"] as? Number)?.toDouble()
    val longitude = (attributes["longitude"] as? Number)?.toDouble()
    return MultihopServer(
        name = name,
        country = (attributes["country"] as? String)?.lowercase(),
        coordinates = if (latitude != null && longitude != null) MultihopServer.Coordinates(latitude, longitude) else null,
        city = attributes["city"] as? String,
    )
}

/** Where the multihop entry key goes, and why. */
internal sealed interface MultihopEntry {
    val server: MultihopServer

    /** A city picked uniformly at random from [pool], then a server picked uniformly at random within it. */
    data class RandomWithinDetour(override val server: MultihopServer, val pool: MultihopEntryPool) : MultihopEntry

    /** The pick made at [pickedAtMillis], reused: it is under a day old, made for the same exit city, and its city is still in [pool]. */
    data class Kept(override val server: MultihopServer, val pickedAtMillis: Long, val pool: MultihopEntryPool) : MultihopEntry

    /** No pool (coordinates missing): the server the controller picked as nearest to the user. The key is already registered there. */
    data class NearestToUser(override val server: MultihopServer) : MultihopEntry

    /** No pool, and the nearest server was in the exit's country, so this is the closest server outside it. */
    data class ClosestToNearest(override val server: MultihopServer) : MultihopEntry

    /** As [ClosestToNearest], but coordinates were missing, so this is the first server outside the exit's country in list order. */
    data class FirstOutsideExitCountry(override val server: MultihopServer) : MultihopEntry
}

/**
 * The cities a random entry is drawn from, each as its servers: outside the exit's country, ordered by the detour they add to the
 * straight path from [nearestToUser] to the exit, whose city key is [exitCity]. [withinBudget] is false when the pool holds a city
 * beyond [DETOUR_BUDGET_KM], because fewer than [MIN_POOL] cities were within it.
 */
internal data class MultihopEntryPool(
    val nearestToUser: MultihopServer,
    val exitCity: String,
    val cities: List<List<MultihopServer>>,
    val withinBudget: Boolean,
) {
    companion object {
        const val DETOUR_BUDGET_KM = 1000.0
        const val FALLBACK_DETOUR_BUDGET_KM = 2000.0
        const val MIN_POOL = 2
        const val MAX_POOL = 5
    }
}

/**
 * A random entry pick, persisted so reconnects to an exit in the same city within [MULTIHOP_PICK_TTL_MILLIS] keep the same entry.
 * [exitCity] is the exit's city key, as in [MultihopEntryPool.exitCity]; null for picks stored before it was recorded.
 */
data class MultihopEntryPick(val serverName: String, val pickedAtMillis: Long, val exitCity: String?)

interface MultihopEntryPickStore {
    var multihopEntryPick: MultihopEntryPick?
}

interface MultihopEntryExclusionStore {
    /** Normalized city key -> epoch millis when that entry city failed (30 min TTL). */
    var excludedEntryCities: Map<String, Long>

    /** Distinct entry city keys failed in a row since the last recovery (cleared on recovery). */
    var consecutiveFailedEntryCities: Set<String>

    /** Canonical normalized city key (or server name) of the active entry server. */
    var currentEntryCityKey: String?

    /** Normalized city keys of the last computed entry pool, used to detect when exclusions exhaust the pool. */
    var multihopEntryPoolCities: Set<String>
}

internal const val MULTIHOP_PICK_TTL_MILLIS = 24 * 60 * 60 * 1000L
internal const val MULTIHOP_EXCLUSION_TTL_MILLIS = 30 * 60 * 1000L

internal fun pruneExpiredExclusions(
    excludedCities: Map<String, Long>,
    nowMillis: Long,
    ttlMillis: Long = MULTIHOP_EXCLUSION_TTL_MILLIS,
): Map<String, Long> = excludedCities.filterValues { failedAt -> nowMillis - failedAt in 0 until ttlMillis }

internal fun activeExcludedCities(
    excludedCities: Map<String, Long>,
    nowMillis: Long,
    ttlMillis: Long = MULTIHOP_EXCLUSION_TTL_MILLIS,
): Set<String> = pruneExpiredExclusions(excludedCities, nowMillis, ttlMillis).keys

/** The entry server named by the dev-settings [override], when it is a known server outside [exitCountry] and not excluded. */
internal fun multihopEntryOverride(
    servers: List<MultihopServer>,
    exitCountry: String,
    override: String,
    excludedCities: Set<String> = emptySet(),
): MultihopServer? {
    val excluded = excludedCities.map(::normalizeMultihopCityKey).toSet()
    return servers.firstOrNull { it.name == override }?.takeIf { it.isOutside(exitCountry) && !it.isExcluded(excluded) }
}

/**
 * The entry pool for [exit], or null when [nearestToUser] or [exit] lacks coordinates or no server outside the exit's country has
 * them. Detour(A) = d(N, A) + d(A, B) - d(N, B), with N = [nearestToUser] and B = [exit]; a city's detour is its servers' smallest.
 * The pool is the cities within [DETOUR_BUDGET_KM], at most [MAX_POOL]. With fewer than [MIN_POOL] there, it tops up with the
 * smallest detours within [FALLBACK_DETOUR_BUDGET_KM], so it can be one city; with none there, it is the smallest detour.
 */
internal fun multihopEntryPool(
    servers: List<MultihopServer>,
    exit: MultihopServer,
    nearestToUser: MultihopServer,
): MultihopEntryPool? {
    val exitCountry = exit.country ?: return null
    val from = nearestToUser.coordinates ?: return null
    val to = exit.coordinates ?: return null
    val direct = from.distanceKmTo(to)
    val citiesByDetour = servers
        .filter { it.isOutside(exitCountry) }
        .mapNotNull { server -> server.coordinates?.let { Triple(server.cityKey(it), server, from.distanceKmTo(it) + it.distanceKmTo(to) - direct) } }
        .groupBy { (cityKey, _, _) -> cityKey }
        .values
        .map { city -> city.map { (_, server, _) -> server } to city.minOf { (_, _, detourKm) -> detourKm } }
        .sortedBy { (_, detourKm) -> detourKm }
    if (citiesByDetour.isEmpty()) return null

    val withinBudget = citiesByDetour.takeWhile { (_, detourKm) -> detourKm <= DETOUR_BUDGET_KM }
    val chosen = if (withinBudget.size >= MIN_POOL) {
        withinBudget.take(MAX_POOL)
    } else {
        citiesByDetour.take(MIN_POOL).takeWhile { (_, detourKm) -> detourKm <= FALLBACK_DETOUR_BUDGET_KM }.ifEmpty { citiesByDetour.take(1) }
    }
    return MultihopEntryPool(
        nearestToUser = nearestToUser,
        exitCity = exit.cityKey(to),
        cities = chosen.map { (city, _) -> city },
        withinBudget = chosen.all { (_, detourKm) -> detourKm <= DETOUR_BUDGET_KM },
    )
}

/**
 * Picks the multihop entry given [nearestToUser], the server the controller returns for "*". With a pool, [lastPick] when it is
 * under a day old at [nowMillis], was made for an exit in the same city, and its city is still in the pool (and not excluded), else
 * a [random] city from the pool minus [excludedCities] and a [random] server in it. Without a pool, [nearestToUser] when it is
 * outside the exit's country and not excluded, else the closest non-excluded server outside it. Null when no candidate remains.
 */
internal fun multihopEntryNear(
    servers: List<MultihopServer>,
    exit: MultihopServer,
    nearestToUser: MultihopServer,
    lastPick: MultihopEntryPick?,
    nowMillis: Long,
    random: Random,
    excludedCities: Set<String> = emptySet(),
): MultihopEntry? {
    val exitCountry = exit.country ?: return null
    val excluded = excludedCities.map(::normalizeMultihopCityKey).toSet()
    multihopEntryPool(servers, exit, nearestToUser)?.let { fullPool ->
        val availableCities = fullPool.cities.filter { city -> city.none { it.isExcluded(excluded) } }
        if (availableCities.isEmpty()) return null
        val pool = fullPool.copy(cities = availableCities)
        val reusable = lastPick?.takeIf { it.exitCity == pool.exitCity && nowMillis - it.pickedAtMillis in 0 until MULTIHOP_PICK_TTL_MILLIS }
        reusable?.let { pick ->
            val kept = pool.cities.flatten().firstOrNull { it.name == pick.serverName }
            if (kept != null) return MultihopEntry.Kept(kept, pick.pickedAtMillis, pool)
        }
        return MultihopEntry.RandomWithinDetour(pool.cities.random(random).random(random), pool)
    }

    if (nearestToUser.isOutside(exitCountry) && !nearestToUser.isExcluded(excluded)) {
        return MultihopEntry.NearestToUser(nearestToUser)
    }

    val candidates = servers.filter { it.isOutside(exitCountry) && !it.isExcluded(excluded) }
    val origin = nearestToUser.coordinates
    val closest = origin?.let {
        candidates
            .mapNotNull { candidate -> candidate.coordinates?.let { candidate to it.distanceKmTo(origin) } }
            .minByOrNull { (_, distanceKm) -> distanceKm }
            ?.first
    }
    return when {
        closest != null -> MultihopEntry.ClosestToNearest(closest)
        else -> candidates.firstOrNull()?.let { MultihopEntry.FirstOutsideExitCountry(it) }
    }
}

private fun MultihopServer.Coordinates.distanceKmTo(other: MultihopServer.Coordinates): Double {
    val earthRadiusKm = 6371.0
    val dLat = Math.toRadians(other.latitude - latitude)
    val dLon = Math.toRadians(other.longitude - longitude)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(latitude)) * cos(Math.toRadians(other.latitude)) * sin(dLon / 2).pow(2)
    return 2 * earthRadiusKm * asin(sqrt(a))
}
