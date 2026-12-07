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

package com.duckduckgo.networkprotection.impl.autoexclude

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.mobile.android.app.tracking.AppTrackingProtection
import com.duckduckgo.mobile.android.vpn.VpnFeaturesRegistry
import com.duckduckgo.mobile.android.vpn.VpnRestartTrigger
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnStopReason
import com.duckduckgo.networkprotection.api.NetworkProtectionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class NewAppBroadcastReceiverTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val networkProtectionState: NetworkProtectionState = mock()
    private val appTrackingProtection: AppTrackingProtection = mock()
    private val vpnFeaturesRegistry: VpnFeaturesRegistry = mock()
    private val packageManager: PackageManager = mock()
    private val installedApps = mutableSetOf<String>()

    private lateinit var receiver: NewAppBroadcastReceiver

    @Before
    fun setUp() = runTest {
        whenever(networkProtectionState.isEnabled()).thenReturn(false)
        whenever(appTrackingProtection.isEnabled()).thenReturn(false)
        whenever(packageManager.getApplicationInfo(anyOrNull<String>(), eq(0))).thenAnswer { invocation ->
            val packageName = invocation.getArgument<String>(0)
            if (packageName !in installedApps) throw NameNotFoundException(packageName)
            ApplicationInfo().apply { this.packageName = packageName }
        }
        receiver = NewAppBroadcastReceiver(
            applicationContext = mock<Context>(),
            coroutineScope = coroutineRule.testScope,
            dispatcherProvider = coroutineRule.testDispatcherProvider,
            networkProtectionState = networkProtectionState,
            appTrackingProtection = appTrackingProtection,
            vpnFeaturesRegistry = vpnFeaturesRegistry,
            packageManager = packageManager,
        )
    }

    @Test
    fun whenNetPExcludedAppIsInstalledThenRestartVpn() = runTest {
        givenNetPEnabledExcluding(EXCLUDED_APP)
        receiver.onVpnStarted(coroutineRule.testScope)

        receiver.onReceive(null, packageAdded(EXCLUDED_APP, replacing = false))

        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.NEW_APP)
    }

    @Test
    fun whenAppTPExcludedAppIsInstalledThenRestartVpn() = runTest {
        whenever(appTrackingProtection.isEnabled()).thenReturn(true)
        whenever(appTrackingProtection.getExcludedApps()).thenReturn(listOf(EXCLUDED_APP))
        receiver.onVpnStarted(coroutineRule.testScope)

        receiver.onReceive(null, packageAdded(EXCLUDED_APP, replacing = false))

        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.NEW_APP)
    }

    @Test
    fun whenExcludedAppInstalledAtVpnStartIsUpdatedThenDoNotRestartVpn() = runTest {
        givenNetPEnabledExcluding(EXCLUDED_APP)
        installedApps += EXCLUDED_APP
        receiver.onVpnStarted(coroutineRule.testScope)

        receiver.onReceive(null, packageAdded(EXCLUDED_APP, replacing = true))

        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
    }

    @Test
    fun whenExcludedAppMissingAtVpnStartIsReplacedThenRestartVpn() = runTest {
        givenNetPEnabledExcluding(EXCLUDED_APP)
        receiver.onVpnStarted(coroutineRule.testScope)

        installedApps += EXCLUDED_APP
        receiver.onReceive(null, packageAdded(EXCLUDED_APP, replacing = true))

        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.NEW_APP)
    }

    @Test
    fun whenExcludedAppInstalledBeforeVpnReconfiguredIsUpdatedThenDoNotRestartVpn() = runTest {
        givenNetPEnabledExcluding(EXCLUDED_APP)
        receiver.onVpnStarted(coroutineRule.testScope)

        installedApps += EXCLUDED_APP
        receiver.onVpnReconfigured(coroutineRule.testScope)
        receiver.onReceive(null, packageAdded(EXCLUDED_APP, replacing = true))

        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
    }

    @Test
    fun whenAppTPExcludedAppInstalledAtVpnStartIsUpdatedThenDoNotRestartVpn() = runTest {
        whenever(appTrackingProtection.isEnabled()).thenReturn(true)
        whenever(appTrackingProtection.getExcludedApps()).thenReturn(listOf(EXCLUDED_APP))
        installedApps += EXCLUDED_APP
        receiver.onVpnStarted(coroutineRule.testScope)

        receiver.onReceive(null, packageAdded(EXCLUDED_APP, replacing = true))

        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
    }

    @Test
    fun whenVpnRestartsAfterExcludedAppWasRemovedThenReplacedAddRestartsVpn() = runTest {
        givenNetPEnabledExcluding(EXCLUDED_APP)
        installedApps += EXCLUDED_APP
        val firstSessionRefreshGate = CompletableDeferred<Boolean>()
        whenever(appTrackingProtection.isEnabled()).doSuspendableAnswer { firstSessionRefreshGate.await() }
        receiver.onVpnStarted(coroutineRule.testScope)
        receiver.onVpnStopped(coroutineRule.testScope, VpnStopReason.SELF_STOP())
        firstSessionRefreshGate.complete(false)

        installedApps -= EXCLUDED_APP
        whenever(appTrackingProtection.isEnabled()).doSuspendableAnswer { awaitCancellation() }
        receiver.onVpnStarted(coroutineRule.testScope)
        installedApps += EXCLUDED_APP
        receiver.onReceive(null, packageAdded(EXCLUDED_APP, replacing = true))

        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.NEW_APP)
    }

    @Test
    fun whenExcludedAppIsRemovedThenReplacedAddRestartsVpn() = runTest {
        givenNetPEnabledExcluding(EXCLUDED_APP)
        installedApps += EXCLUDED_APP
        receiver.onVpnStarted(coroutineRule.testScope)

        receiver.onReceive(null, packageRemoved(EXCLUDED_APP, replacing = false))
        receiver.onReceive(null, packageAdded(EXCLUDED_APP, replacing = true))

        verify(vpnFeaturesRegistry).requestReconfiguration(VpnRestartTrigger.NEW_APP)
    }

    @Test
    fun whenExcludedAppUpdateSendsReplacingRemoveThenAddThenDoNotRestartVpn() = runTest {
        givenNetPEnabledExcluding(EXCLUDED_APP)
        installedApps += EXCLUDED_APP
        receiver.onVpnStarted(coroutineRule.testScope)

        receiver.onReceive(null, packageRemoved(EXCLUDED_APP, replacing = true))
        receiver.onReceive(null, packageAdded(EXCLUDED_APP, replacing = true))

        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
    }

    @Test
    fun whenNonExcludedAppIsInstalledThenDoNotRestartVpn() = runTest {
        givenNetPEnabledExcluding(EXCLUDED_APP)
        whenever(appTrackingProtection.isEnabled()).thenReturn(true)
        whenever(appTrackingProtection.getExcludedApps()).thenReturn(listOf(EXCLUDED_APP))
        receiver.onVpnStarted(coroutineRule.testScope)

        receiver.onReceive(null, packageAdded("com.example.other", replacing = false))

        verify(vpnFeaturesRegistry, never()).requestReconfiguration(any())
    }

    private suspend fun givenNetPEnabledExcluding(packageName: String) {
        whenever(networkProtectionState.isEnabled()).thenReturn(true)
        whenever(networkProtectionState.getExcludedApps()).thenReturn(listOf(packageName))
    }

    private fun packageAdded(
        packageName: String,
        replacing: Boolean,
    ): Intent = Intent(Intent.ACTION_PACKAGE_ADDED, Uri.parse("package:$packageName"))
        .putExtra(Intent.EXTRA_REPLACING, replacing)

    private fun packageRemoved(
        packageName: String,
        replacing: Boolean,
    ): Intent = Intent(Intent.ACTION_PACKAGE_REMOVED, Uri.parse("package:$packageName"))
        .putExtra(Intent.EXTRA_REPLACING, replacing)

    private companion object {
        const val EXCLUDED_APP = "com.example.excluded"
    }
}
