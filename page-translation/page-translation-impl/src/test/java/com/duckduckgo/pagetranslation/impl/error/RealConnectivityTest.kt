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

package com.duckduckgo.pagetranslation.impl.error

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class RealConnectivityTest {

    private val network: Network = mock()
    private val manager: ConnectivityManager = mock { on { activeNetwork } doReturn network }
    private val testee = RealConnectivity(manager)

    private fun capabilities(vararg granted: Int) = mock<NetworkCapabilities> {
        listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_VALIDATED).forEach {
            on { hasCapability(it) } doReturn (it in granted)
        }
    }

    @Test
    fun whenThereIsNoActiveNetworkThenIsOffline() {
        whenever(manager.activeNetwork).thenReturn(null)

        assertFalse(testee.isOnline())
    }

    @Test
    fun whenNetworkHasNoCapabilitiesThenIsOffline() {
        whenever(manager.getNetworkCapabilities(network)).thenReturn(null)

        assertFalse(testee.isOnline())
    }

    @Test
    fun whenNetworkHasNoInternetCapabilityThenIsOffline() {
        val noInternet = capabilities(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        whenever(manager.getNetworkCapabilities(network)).thenReturn(noInternet)

        assertFalse(testee.isOnline())
    }

    @Test
    fun whenNetworkHasInternetButIsNotValidatedThenIsOnline() {
        val notValidated = capabilities(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        whenever(manager.getNetworkCapabilities(network)).thenReturn(notValidated)

        assertTrue(testee.isOnline())
    }

    @Test
    fun whenNetworkIsValidatedThenIsOnline() {
        val validated = capabilities(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        whenever(manager.getNetworkCapabilities(network)).thenReturn(validated)

        assertTrue(testee.isOnline())
    }
}
