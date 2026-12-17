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

import com.duckduckgo.networkprotection.impl.configuration.MultihopEntry.ClosestToNearest
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntry.FirstOutsideExitCountry
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntry.Kept
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntry.NearestToUser
import com.duckduckgo.networkprotection.impl.configuration.MultihopEntry.RandomWithinDetour
import com.duckduckgo.networkprotection.impl.configuration.MultihopServer.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MultihopEntryServerTest {
    private val rotterdam1 = MultihopServer("egress.nl.1", "nl", Coordinates(51.92, 4.48), "Rotterdam")
    private val rotterdam2 = MultihopServer("egress.nl.2", "nl", Coordinates(51.92, 4.48), "Rotterdam")
    private val athens = MultihopServer("egress.gr.1", "gr", Coordinates(37.98, 23.73), "Athens")
    private val paris = MultihopServer("egress.fr.1", "fr", Coordinates(48.86, 2.35), "Paris")
    private val lisbon1 = MultihopServer("egress.pt.1", "pt", Coordinates(38.72, -9.14), "Lisbon")
    private val lisbon2 = MultihopServer("egress.pt.2", "pt", Coordinates(38.72, -9.14), "Lisbon")
    private val madrid1 = MultihopServer("egress.es.1", "es", Coordinates(40.42, -3.70), "Madrid")
    private val madrid2 = MultihopServer("egress.es.2", "es", Coordinates(40.42, -3.70), "Madrid")
    private val newark = MultihopServer("egress.us.1", "us", Coordinates(40.74, -74.17), "Newark")

    // Alphabetical, like the controller's /servers list: list order and distance disagree
    private val servers = listOf(rotterdam1, rotterdam2, athens, paris, lisbon1, lisbon2, madrid1, madrid2, newark)

    // On the equator, 2224km apart. A city at (lat, 10) adds a detour of 0km at lat 0, 913km at lat 10, 1073km at lat 11,
    // 1239km at lat 12, 1589km at lat 14, 1957km at lat 16 and 2146km at lat 17
    private val user = MultihopServer("user", "aa", Coordinates(0.0, 0.0))
    private val exit = MultihopServer("exit", "bb", Coordinates(0.0, 20.0))
    private fun city(latitude: Int, servers: Int = 1, country: String = "cc") = (1..servers).map {
        MultihopServer("lat$latitude-$it", country, Coordinates(latitude.toDouble(), 10.0), "lat$latitude")
    }

    private val now = 1_000_000_000_000L
    private val hour = 60 * 60 * 1000L

    private fun near(
        servers: List<MultihopServer>,
        exit: MultihopServer,
        nearestToUser: MultihopServer,
        lastPick: MultihopEntryPick? = null,
        random: Random = Random(0),
        excludedCities: Set<String> = emptySet(),
    ) = multihopEntryNear(servers, exit, nearestToUser, lastPick, now, random, excludedCities)

    /** A pick of [serverName] made at [at] for [exit], as the store keeps it. */
    private fun pickFor(exit: MultihopServer, serverName: String, at: Long) =
        MultihopEntryPick(serverName, at, multihopEntryPool(servers + city(0), exit, user)!!.exitCity)

    private fun poolCities(servers: List<MultihopServer>, exit: MultihopServer = this.exit, nearestToUser: MultihopServer = user) =
        multihopEntryPool(servers, exit, nearestToUser)?.cities?.map { city -> city.map { it.city }.distinct().single() }

    @Test
    fun whenACityHasManyServersThenItCountsAsOneCityWithAllItsServers() {
        val pool = multihopEntryPool(city(11) + city(10, servers = 2) + city(0, servers = 4), exit, user)!!

        assertEquals(listOf(city(0, servers = 4), city(10, servers = 2)), pool.cities)
        assertTrue(pool.withinBudget)
    }

    @Test
    fun whenMoreThanFiveCitiesAreWithinDetourBudgetThenPoolIsTheFiveSmallestDetours() {
        val candidates = (6 downTo 0).flatMap { city(it, servers = 3) }

        assertEquals(listOf("lat0", "lat1", "lat2", "lat3", "lat4"), poolCities(candidates))
    }

    @Test
    fun whenOneCityIsWithinDetourBudgetThenPoolAddsTheNextIfWithinTwoThousandKm() {
        val pool = multihopEntryPool(city(17) + city(0, servers = 3) + city(14), exit, user)!!

        assertEquals(listOf("lat0", "lat14"), pool.cities.map { it.first().city })
        assertFalse(pool.withinBudget)
    }

    @Test
    fun whenNoCityIsWithinDetourBudgetThenPoolIsTheTwoSmallestWithinTwoThousandKm() {
        assertEquals(listOf("lat12", "lat14"), poolCities(city(17) + city(14) + city(16) + city(12)))
    }

    @Test
    fun whenTheNextCityIsBeyondTwoThousandKmThenPoolIsTheOneCityWithinBudget() {
        val pool = multihopEntryPool(city(17) + city(0, servers = 3), exit, user)!!

        assertEquals(listOf(city(0, servers = 3)), pool.cities)
        assertTrue(pool.withinBudget)
    }

    @Test
    fun whenNoCityIsWithinTwoThousandKmThenPoolIsTheSmallestDetour() {
        val pool = multihopEntryPool(city(20) + city(17, servers = 2) + city(18), exit, user)!!

        assertEquals(listOf(city(17, servers = 2)), pool.cities)
        assertFalse(pool.withinBudget)
    }

    @Test
    fun whenUserAndExitAreInLisbonThenPoolIsMadridOnlyNotParis() {
        assertEquals(listOf(listOf(madrid1, madrid2)), multihopEntryPool(servers, lisbon2, lisbon1)?.cities)
    }

    @Test
    fun whenServersOfACityHaveSlightlyDifferentCoordinatesThenTheCityTakesTheSmallestDetour() {
        val spread = listOf(city(11).single().copy(name = "a-far", city = "a"), city(10).single().copy(name = "a-near", city = "a"))

        assertEquals(listOf("lat0", "a"), poolCities(city(12) + spread + city(0)))
    }

    @Test
    fun whenServersHaveNoCityThenTheyAreGroupedByRoundedCoordinates() {
        val unnamed = listOf(0.01, 0.04, 5.0).mapIndexed { i, latitude -> MultihopServer("unnamed$i", "cc", Coordinates(latitude, 10.0)) }

        assertEquals(
            listOf(listOf("unnamed0", "unnamed1"), listOf("unnamed2")),
            multihopEntryPool(unnamed, exit, user)?.cities?.map { city -> city.map { it.name } },
        )
    }

    @Test
    fun whenCitiesShareANameInDifferentCountriesThenTheyAreDifferentCities() {
        val elsewhere = city(0, country = "dd").map { it.copy(name = "elsewhere") }

        assertEquals(2, multihopEntryPool(city(0) + elsewhere, exit, user)?.cities?.size)
    }

    @Test
    fun whenServersAreInExitCountryOrLackCoordinatesThenTheyAreNotInPool() {
        val inExitCountry = city(0, country = "bb").single().copy(name = "in-exit-country", city = "x")
        val noCoordinates = city(1).single().copy(name = "no-coordinates", city = "y", coordinates = null)
        val noCountry = city(2).single().copy(name = "no-country", city = "z", country = null)

        assertEquals(listOf("lat3", "lat4"), poolCities(listOf(inExitCountry, noCoordinates, noCountry) + city(3) + city(4)))
    }

    @Test
    fun whenNearestIsOutsideExitCountryThenItsCityIsInPoolWithNoDetour() {
        assertEquals(listOf(lisbon1, lisbon2), multihopEntryPool(servers, rotterdam1, lisbon1)?.cities?.first())
    }

    @Test
    fun whenPickingWithoutLastPickThenEveryServerOfEveryPoolCityIsReachableAndNothingElse() {
        val candidates = city(0, servers = 3) + city(5, servers = 2) + city(10) + city(12, servers = 2)

        val picks = (0 until 300).map { seed -> near(candidates, exit, user, random = Random(seed)) }

        assertTrue(picks.all { it is RandomWithinDetour })
        assertEquals((city(0, servers = 3) + city(5, servers = 2) + city(10)).toSet(), picks.map { it!!.server }.toSet())
    }

    @Test
    fun whenPickingThenEachCityIsAsLikelyWhateverItsServerCount() {
        val candidates = city(0, servers = 6) + city(5)

        val singleServerCityPicks = (0 until 600).count { seed -> near(candidates, exit, user, random = Random(seed))!!.server.city == "lat5" }

        assertTrue("lat5 picked $singleServerCityPicks of 600 times", singleServerCityPicks in 240..360)
    }

    @Test
    fun whenLastPickIsUnderADayOldAndItsCityIsStillInPoolThenItIsKept() {
        val candidates = (0..4).flatMap { city(it, servers = 3) }
        val lastPick = pickFor(exit, "lat3-2", now - 23 * hour)

        assertEquals(
            Kept(city(3, servers = 3)[1], now - 23 * hour, multihopEntryPool(candidates, exit, user)!!),
            near(candidates, exit, user, lastPick),
        )
    }

    @Test
    fun whenExitIsInAnotherCityThenEntryIsPickedAgainEvenIfLastPickIsInPool() {
        val candidates = (0..4).flatMap { city(it, servers = 3) }
        val otherCityExit = MultihopServer("other-exit", "bb", Coordinates(0.0, 21.0), "Elsewhere")

        assertTrue(near(candidates, otherCityExit, user, pickFor(exit, "lat3-2", now - hour)) is RandomWithinDetour)
    }

    @Test
    fun whenExitIsAnotherServerInTheSameCityThenLastPickIsKept() {
        val candidates = (0..4).flatMap { city(it, servers = 3) }
        val exit1 = MultihopServer("exit-1", "bb", Coordinates(0.0, 20.0), "Exitville")
        val exit3 = MultihopServer("exit-3", "bb", Coordinates(0.01, 20.02), "Exitville")

        assertEquals(city(3, servers = 3)[1], (near(candidates, exit3, user, pickFor(exit1, "lat3-2", now - hour)) as Kept).server)
    }

    @Test
    fun whenLastPickHasNoExitRecordedThenEntryIsPickedAgain() {
        val candidates = (0..4).flatMap { city(it, servers = 3) }

        assertTrue(near(candidates, exit, user, MultihopEntryPick("lat3-2", now - hour, exitCity = null)) is RandomWithinDetour)
    }

    @Test
    fun whenLastPickedServerIsGoneButItsCityIsInPoolThenEntryIsPickedAgain() {
        val candidates = (0..4).flatMap { city(it, servers = 3) }

        assertTrue(near(candidates, exit, user, pickFor(exit, "lat3-9", now - hour)) is RandomWithinDetour)
    }

    @Test
    fun whenLastPickIsADayOldThenEntryIsPickedAgain() {
        val candidates = (0..4).flatMap { city(it) }

        assertTrue(near(candidates, exit, user, pickFor(exit, "lat3-1", now - 24 * hour)) is RandomWithinDetour)
    }

    @Test
    fun whenLastPickIsInTheFutureThenEntryIsPickedAgain() {
        val candidates = (0..4).flatMap { city(it) }

        assertTrue(near(candidates, exit, user, pickFor(exit, "lat3-1", now + hour)) is RandomWithinDetour)
    }

    @Test
    fun whenExitMovesToLastPicksCountryThenEntryIsPickedAgainOutsideIt() {
        val lastPick = pickFor(rotterdam1, madrid2.name, now - hour)
        assertEquals(madrid2, (near(servers, rotterdam1, lisbon1, lastPick) as Kept).server)

        val entry = near(servers, madrid1, lisbon1, lastPick)

        assertTrue(entry is RandomWithinDetour)
        assertEquals("pt", entry!!.server.country)
    }

    @Test
    fun whenNearestToUserMovesAndLastPicksCityLeavesThePoolThenEntryIsPickedAgain() {
        val candidates = (0..12).flatMap { city(it, servers = 2) }
        val movedUser = user.copy(name = "moved", coordinates = Coordinates(12.0, 10.0))

        assertTrue(near(candidates, exit, user, pickFor(exit, "lat0-2", now - hour)) is Kept)
        assertTrue(near(candidates, exit, movedUser, pickFor(exit, "lat0-2", now - hour)) is RandomWithinDetour)
    }

    @Test
    fun whenNearestHasNoCoordinatesAndIsOutsideExitCountryThenEntryIsNearest() {
        val noCoordinates = lisbon1.copy(coordinates = null)

        assertEquals(NearestToUser(noCoordinates), near(servers, rotterdam1, noCoordinates))
    }

    @Test
    fun whenExitHasNoCoordinatesThenEntryIsClosestServerToNearestOutsideExitCountry() {
        assertEquals(ClosestToNearest(madrid1), near(servers, lisbon2.copy(coordinates = null), lisbon1))
    }

    @Test
    fun whenNearestHasNoCoordinatesThenEntryIsFirstServerOutsideExitCountry() {
        assertEquals(FirstOutsideExitCountry(rotterdam1), near(servers, lisbon2, lisbon1.copy(coordinates = null)))
    }

    @Test
    fun whenNoCandidateHasCoordinatesThenEntryIsFirstServerOutsideExitCountry() {
        val withoutCoordinates = servers.map { it.copy(coordinates = null) }

        assertEquals(FirstOutsideExitCountry(rotterdam1.copy(coordinates = null)), near(withoutCoordinates, lisbon2, lisbon1))
    }

    @Test
    fun whenEveryServerIsInExitCountryThenNoEntry() {
        assertNull(near(listOf(lisbon1, lisbon2), lisbon2, lisbon1))
    }

    @Test
    fun whenOverrideIsInAnotherCountryThenOverrideIsUsed() {
        assertEquals(athens, multihopEntryOverride(servers, exitCountry = "nl", override = "egress.gr.1"))
    }

    @Test
    fun whenOverrideIsInExitCountryThenOverrideIsIgnored() {
        assertNull(multihopEntryOverride(servers, exitCountry = "nl", override = "egress.nl.2"))
    }

    @Test
    fun whenOverrideIsUnknownThenOverrideIsIgnored() {
        assertNull(multihopEntryOverride(servers, exitCountry = "nl", override = "gone"))
    }

    @Test
    fun whenServerAttributesAreParsedThenCountryIsLowercaseAndCityAndCoordinatesAreRead() {
        val server = Server(name = "x", attributes = mapOf("country" to "NL", "city" to "Rotterdam", "latitude" to 51.92, "longitude" to 4.48))

        assertEquals(MultihopServer("x", "nl", Coordinates(51.92, 4.48), "Rotterdam"), server.toMultihopServer())
    }

    @Test
    fun whenServerAttributesLackALongitudeOrCityThenTheyAreMissing() {
        val server = Server(name = "x", attributes = mapOf("country" to "nl", "latitude" to 51.92)).toMultihopServer()

        assertNull(server.coordinates)
        assertNull(server.city)
    }

    @Test
    fun whenCitiesAreExcludedThenTheyAreNeverPicked() {
        val candidates = city(0, servers = 2) + city(5, servers = 2) + city(10, servers = 2)

        val picks = (0 until 200).map { seed ->
            near(candidates, exit, user, random = Random(seed), excludedCities = setOf("lat0, CC", "lat5, cc"))
        }

        assertTrue(picks.all { it is RandomWithinDetour && it.server.city == "lat10" })
    }

    @Test
    fun whenLastPickCityIsExcludedThenStickinessDoesNotReturnIt() {
        val candidates = city(0, servers = 2) + city(5, servers = 2)
        val lastPick = pickFor(exit, "lat0-1", now - hour)

        val entry = near(candidates, exit, user, lastPick = lastPick, excludedCities = setOf("lat0, cc"))

        assertTrue(entry is RandomWithinDetour)
        assertEquals("lat5", entry!!.server.city)
    }

    @Test
    fun whenAllPoolCitiesAreExcludedThenSelectionReturnsNull() {
        assertNull(near(servers, lisbon2, lisbon1, excludedCities = setOf("Madrid, ES")))
    }

    @Test
    fun whenExclusionsAreEvaluatedThenEntriesOlderThanTtlExpire() {
        val exclusions = mapOf(
            "lisbon, pt" to now - MULTIHOP_EXCLUSION_TTL_MILLIS,
            "madrid, es" to now - MULTIHOP_EXCLUSION_TTL_MILLIS + 1_000L,
            "future, fr" to now + 1_000L,
        )

        assertEquals(setOf("madrid, es"), activeExcludedCities(exclusions, now))
    }

    @Test
    fun whenOverrideCityIsExcludedThenOverrideIsIgnored() {
        assertNull(multihopEntryOverride(servers, exitCountry = "nl", override = "egress.gr.1", excludedCities = setOf("Athens, GR")))
    }

    @Test
    fun whenNoPoolAndNearestIsExcludedThenFallbackPicksNonExcludedCandidate() {
        val noCoordinates = lisbon1.copy(coordinates = null)

        val entry = near(servers, rotterdam1, noCoordinates, excludedCities = setOf("Lisbon, PT"))

        assertTrue(entry is FirstOutsideExitCountry)
        assertTrue(entry!!.server.city != "Lisbon")
    }
}
