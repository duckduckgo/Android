package com.duckduckgo.subscriptions.impl.billing

import android.content.Context
import android.content.pm.InstallSourceInfo
import android.content.pm.PackageManager
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.subscriptions.api.SubscriptionStatus
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.billing.PlayProductsUnavailableReason.BILLING_UNAVAILABLE
import com.duckduckgo.subscriptions.impl.billing.PlayProductsUnavailableReason.NO_PRODUCTS
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSenderImpl
import com.duckduckgo.subscriptions.impl.repository.AuthRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class RealPlayProductsUnavailableReporterTest {

    private val pixel: Pixel = mock()
    private val packageManager: PackageManager = mock()
    private val context: Context = mock {
        whenever(it.packageName).thenReturn(APP_PACKAGE)
        whenever(it.packageManager).thenReturn(packageManager)
    }
    private val appBuildConfig: AppBuildConfig = mock()
    private val authRepository: AuthRepository = mock()
    private val subscriptionsFeature = FakeFeatureToggleFactory.create(SubscriptionsFeature::class.java)

    private val testee = RealPlayProductsUnavailableReporter(
        context = context,
        appBuildConfig = appBuildConfig,
        authRepository = authRepository,
        subscriptionsFeature = subscriptionsFeature,
        pixelSender = SubscriptionPixelSenderImpl(pixel, appBuildConfig, mock()),
    )

    @Before
    fun setUp() = runTest {
        whenever(appBuildConfig.sdkInt).thenReturn(30)
        whenever(authRepository.getStatus()).thenReturn(SubscriptionStatus.UNKNOWN)
        givenInstaller("com.sec.android.app.samsungapps")
    }

    @Test
    fun `when user has no active subscription then sends daily pixel with installer and reason`() = runTest {
        testee.report(NO_PRODUCTS)

        verify(pixel).fire(
            pixelName = "m_subscription_play_products_unavailable_d",
            type = Daily(),
            parameters = mapOf("installer" to "galaxy_store", "reason" to "no_products"),
        )
    }

    @Test
    fun `when subscription expired then sends pixel`() = runTest {
        whenever(authRepository.getStatus()).thenReturn(SubscriptionStatus.EXPIRED)

        testee.report(BILLING_UNAVAILABLE)

        verify(pixel).fire(
            pixelName = "m_subscription_play_products_unavailable_d",
            type = Daily(),
            parameters = mapOf("installer" to "galaxy_store", "reason" to "billing_unavailable"),
        )
    }

    @Test
    fun `when subscription is active then does not send pixel`() = runTest {
        listOf(SubscriptionStatus.AUTO_RENEWABLE, SubscriptionStatus.NOT_AUTO_RENEWABLE, SubscriptionStatus.GRACE_PERIOD).forEach { status ->
            whenever(authRepository.getStatus()).thenReturn(status)

            testee.report(NO_PRODUCTS)
        }

        verify(pixel, never()).fire(any<String>(), any(), any(), any())
    }

    @Test
    fun `when kill switch is off then does not send pixel`() = runTest {
        subscriptionsFeature.sendPlayProductsUnavailablePixel().setRawStoredState(State(enable = false))

        testee.report(NO_PRODUCTS)

        verify(pixel, never()).fire(any<String>(), any(), any(), any())
    }

    @Test
    fun `when installer lookup fails then installer is other`() = runTest {
        whenever(packageManager.getInstallSourceInfo(APP_PACKAGE)).thenThrow(SecurityException())

        testee.report(NO_PRODUCTS)

        verify(pixel).fire(
            pixelName = "m_subscription_play_products_unavailable_d",
            type = Daily(),
            parameters = mapOf("installer" to "other", "reason" to "no_products"),
        )
    }

    @Test
    fun `when below api 30 then reads legacy installer package`() = runTest {
        whenever(appBuildConfig.sdkInt).thenReturn(29)
        @Suppress("DEPRECATION")
        whenever(packageManager.getInstallerPackageName(APP_PACKAGE)).thenReturn("com.android.vending")

        testee.report(NO_PRODUCTS)

        verify(pixel).fire(
            pixelName = "m_subscription_play_products_unavailable_d",
            type = Daily(),
            parameters = mapOf("installer" to "play", "reason" to "no_products"),
        )
    }

    @Test
    fun `installer packages map to bounded values`() {
        val expected = mapOf(
            "com.android.vending" to "play",
            "com.sec.android.app.samsungapps" to "galaxy_store",
            "com.aurora.store" to "aurora",
            "com.huawei.appmarket" to "oem_store",
            "com.xiaomi.mipicks" to "oem_store",
            "com.google.android.packageinstaller" to "sideload",
            null to "sideload",
            "org.example.unknownstore" to "other",
        )

        expected.forEach { (installerPackage, pixelValue) ->
            assertEquals(installerPackage, pixelValue, PlayStoreInstaller.fromInstallerPackage(installerPackage).pixelValue)
        }
    }

    private fun givenInstaller(installerPackage: String?) {
        val info: InstallSourceInfo = mock { whenever(it.installingPackageName).thenReturn(installerPackage) }
        whenever(packageManager.getInstallSourceInfo(APP_PACKAGE)).thenReturn(info)
    }

    private companion object {
        const val APP_PACKAGE = "com.duckduckgo.mobile.android"
    }
}
