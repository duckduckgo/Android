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

package com.duckduckgo.networkprotection.internal.multihop

import android.content.SharedPreferences
import android.content.res.Resources
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.mobile.android.vpn.service.VpnEnabledNotificationContentPlugin.VpnEnabledNotificationPriority
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnStopReason.RESTART
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnStopReason.SELF_STOP
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import com.duckduckgo.networkprotection.internal.R
import com.duckduckgo.networkprotection.internal.network.NetPInternalMultihopStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class MultihopUnavailableNotificationContentPluginTest {
    private val resources: Resources = mock()
    private val networkProtectionState: NetworkProtectionState = mock()
    private val sharedPreferencesProvider: SharedPreferencesProvider = mock()
    private lateinit var multihopStore: NetPInternalMultihopStore
    private lateinit var plugin: MultihopUnavailableNotificationContentPlugin

    @Before
    fun setUp() {
        val prefs = InMemorySharedPreferences()
        whenever(sharedPreferencesProvider.getSharedPreferences(any(), any(), any())).thenReturn(prefs)
        runBlocking { whenever(networkProtectionState.isEnabled()).thenReturn(true) }
        whenever(resources.getString(R.string.netpMultihopUnavailableNotificationTitle)).thenReturn("Multihop unavailable")
        whenever(resources.getString(R.string.netpMultihopUnavailableNotificationText))
            .thenReturn("Retrying. No traffic is leaving your device.")

        multihopStore = NetPInternalMultihopStore(sharedPreferencesProvider)
        plugin = MultihopUnavailableNotificationContentPlugin(
            resources = resources,
            networkProtectionState = networkProtectionState,
            multihopStore = multihopStore,
            netPIntentProvider = { null },
        )
    }

    @Test
    fun whenNetpDisabledThenPluginIsInactiveEvenIfUnavailableFlagIsSet() = runTest {
        whenever(networkProtectionState.isEnabled()).thenReturn(false)
        multihopStore.isEnabled = true
        multihopStore.unavailableSinceMillis = 1234L

        assertFalse(plugin.isActive())
        assertNull(plugin.getInitialContent())
    }

    @Test
    fun whenMultihopDisabledThenPluginIsInactive() {
        multihopStore.isEnabled = false
        multihopStore.unavailableSinceMillis = 1234L

        assertFalse(plugin.isActive())
        assertNull(plugin.getInitialContent())
    }

    @Test
    fun whenMultihopEnabledAndAvailableThenPluginIsInactive() {
        multihopStore.isEnabled = true
        multihopStore.unavailableSinceMillis = null

        assertFalse(plugin.isActive())
        assertNull(plugin.getInitialContent())
    }

    @Test
    fun whenMultihopEnabledAndUnavailableThenPluginIsActiveWithContent() {
        multihopStore.isEnabled = true
        multihopStore.unavailableSinceMillis = 1234L

        assertTrue(plugin.isActive())
        val content = plugin.getInitialContent()
        assertNotNull(content)
        assertEquals("Multihop unavailable", content!!.title)
    }

    @Test
    fun priorityIsVeryHigh() {
        assertEquals(VpnEnabledNotificationPriority.VERY_HIGH, plugin.getPriority())
    }

    @Test
    fun whenVpnStoppedByUserThenUnavailableStateIsCleared() = runTest {
        multihopStore.isEnabled = true
        multihopStore.unavailableSinceMillis = 1234L

        plugin.onVpnStopped(this, SELF_STOP())

        assertNull(multihopStore.unavailableSinceMillis)
        assertFalse(plugin.isActive())
    }

    @Test
    fun whenVpnStoppedForRestartThenUnavailableStateIsKept() = runTest {
        multihopStore.isEnabled = true
        multihopStore.unavailableSinceMillis = 1234L

        plugin.onVpnStopped(this, RESTART)

        assertEquals(1234L, multihopStore.unavailableSinceMillis)
        assertTrue(plugin.isActive())
    }

    @Test
    fun whenVpnStartsFreshThenStaleUnavailableStateIsCleared() = runTest {
        multihopStore.isEnabled = true
        multihopStore.unavailableSinceMillis = 1234L

        plugin.onVpnStarted(this)

        assertNull(multihopStore.unavailableSinceMillis)
        assertFalse(plugin.isActive())
    }

    @Test
    fun whenVpnStartFailsThenUnavailableStateIsCleared() = runTest {
        multihopStore.isEnabled = true
        multihopStore.unavailableSinceMillis = 1234L

        plugin.onVpnStartFailed(this)

        assertNull(multihopStore.unavailableSinceMillis)
        assertFalse(plugin.isActive())
    }

    @Test
    fun whenAvailabilityChangesThenActiveStateChangedEmits() = runTest {
        multihopStore.isEnabled = true
        var emitted = false
        val job = launch {
            plugin.activeStateChanged().first()
            emitted = true
        }
        testScheduler.runCurrent()

        multihopStore.unavailableSinceMillis = 1234L
        testScheduler.runCurrent()
        job.join()

        assertTrue(emitted)
    }
}

private class InMemorySharedPreferences : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = values.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
    override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = values.containsKey(key)
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private val removed = mutableSetOf<String>()

        override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
        override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
        override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
        override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
        override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
        override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
        override fun remove(key: String?) = apply { if (key != null) removed.add(key) }
        override fun clear() = apply { values.clear() }
        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            removed.forEach { values.remove(it) }
            values.putAll(pending)
        }
    }
}
