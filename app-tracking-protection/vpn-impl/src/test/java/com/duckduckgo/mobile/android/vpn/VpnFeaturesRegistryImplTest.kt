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

package com.duckduckgo.mobile.android.vpn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*

@RunWith(AndroidJUnit4::class)
class VpnFeaturesRegistryImplTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val sharedPreferencesProvider: SharedPreferencesProvider = mock()
    private lateinit var vpnServiceWrapper: TestVpnServiceWrapper

    private lateinit var vpnFeaturesRegistry: VpnFeaturesRegistry

    @Before
    fun setup() {
        val prefs = InMemorySharedPreferences()
        vpnServiceWrapper = TestVpnServiceWrapper()

        whenever(
            sharedPreferencesProvider.getSharedPreferences(eq("com.duckduckgo.mobile.android.vpn.feature.registry.v1"), eq(true), eq(false)),
        ).thenReturn(prefs)

        vpnFeaturesRegistry = VpnFeaturesRegistryImpl(
            vpnServiceWrapper,
            sharedPreferencesProvider,
            coroutineTestRule.testDispatcherProvider,
        )
    }

    @Test
    fun whenRegisterFeatureThenRestartVpnService() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)

        assertEquals(0, vpnServiceWrapper.restartCount)
        assertTrue(vpnServiceWrapper.isServiceRunning())
    }

    @Test
    fun whenFeaturesAreRegisteredThenVpnIsStarted() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.BAR)

        assertTrue(vpnFeaturesRegistry.isFeatureRunning(TestVpnFeatures.FOO))
        assertTrue(vpnFeaturesRegistry.isFeatureRunning(TestVpnFeatures.BAR))
        assertTrue(vpnServiceWrapper.isServiceRunning())
    }

    @Test
    fun whenIsFeatureRegisteredAndFeaturesAreRegisteredAndVpnIsRunningThenReturnTrue() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.BAR)
        vpnServiceWrapper.startService()

        assertTrue(vpnFeaturesRegistry.isFeatureRunning(TestVpnFeatures.FOO))
        assertTrue(vpnFeaturesRegistry.isFeatureRunning(TestVpnFeatures.BAR))
    }

    @Test
    fun whenIsAnyFeatureRegisteredAndFeaturesAreNotRegisteredThenReturnFalse() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)
    }

    @Test
    fun whenIsAnyFeatureRegisteredAndFeaturesAreRegisteredThenReturnTrue() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)

        assertTrue(vpnFeaturesRegistry.isAnyFeatureRunning())
        assertTrue(vpnServiceWrapper.isServiceRunning())
    }

    @Test
    fun whenIsAnyFeatureRegisteredAndFeaturesAreRegisteredAndVpnDisabledThenReturnFalse() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)
        vpnServiceWrapper.stopService()

        assertFalse(vpnFeaturesRegistry.isAnyFeatureRunning())
        assertFalse(vpnServiceWrapper.isServiceRunning())
    }

    @Test
    fun whenUnregisterFeatureThenFeatureIsUnregistered() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)
        vpnFeaturesRegistry.unregisterFeature(TestVpnFeatures.FOO)

        assertFalse(vpnFeaturesRegistry.isFeatureRunning(TestVpnFeatures.FOO))
    }

    @Test
    fun whenUnregisterLastFeatureThenVpnIsNotRunning() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.BAR)
        vpnFeaturesRegistry.unregisterFeature(TestVpnFeatures.FOO)
        vpnFeaturesRegistry.unregisterFeature(TestVpnFeatures.BAR)

        assertFalse(vpnServiceWrapper.isServiceRunning())
    }

    @Test
    fun whenUnregisterFeatureIfFeaturesStillRegisteredThenRestartVpnService() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO) // no restart
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.BAR) // restart
        vpnFeaturesRegistry.unregisterFeature(TestVpnFeatures.FOO) // restart

        assertEquals(
            listOf(VpnRestartTrigger.FEATURE_REGISTERED, VpnRestartTrigger.FEATURE_UNREGISTERED),
            vpnServiceWrapper.restartTriggers,
        )
    }

    @Test
    fun whenRequestReconfigurationAndVpnNotRunningThenDoNotRestartVpn() = runTest {
        vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.NEW_APP)

        assertEquals(0, vpnServiceWrapper.restartCount)
    }

    @Test
    fun whenRequestReconfigurationAndVpnRunningThenRestartVpnWithTrigger() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)
        vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.NEW_APP)

        assertTrue(vpnServiceWrapper.isServiceRunning())
        assertEquals(listOf(VpnRestartTrigger.NEW_APP), vpnServiceWrapper.restartTriggers)
    }

    @Test
    fun whenRegisterFeatureThenStartVpn() = runTest {
        vpnFeaturesRegistry.registerFeature(TestVpnFeatures.FOO)

        assertTrue(vpnServiceWrapper.isServiceRunning())
        assertEquals(0, vpnServiceWrapper.restartCount)
    }

    private enum class TestVpnFeatures(override val featureName: String) : VpnFeature {
        FOO("FOO"),
        BAR("BAR"),
    }

    private class TestVpnServiceWrapper constructor() : VpnServiceWrapper(InstrumentationRegistry.getInstrumentation().context) {
        private var isRunning = false
        val restartTriggers = mutableListOf<VpnRestartTrigger>()
        val restartCount: Int get() = restartTriggers.size

        override fun restartVpnService(trigger: VpnRestartTrigger, forceRestart: Boolean) {
            if (isServiceRunning()) {
                restartTriggers += trigger
            } else if (forceRestart) {
                startService()
            }
        }

        override fun stopService() {
            isRunning = false
        }

        override fun startService() {
            isRunning = true
        }

        override fun isServiceRunning(): Boolean {
            return isRunning
        }
    }
}
