package com.duckduckgo.subscriptions.impl.pixels

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

class FdroidPlayProductsUnavailablePixelSenderTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val pixel: Pixel = mock()
    private val feature = FakeFeatureToggleFactory.create(FdroidPlayProductsUnavailablePixelFeature::class.java)

    private val testee = FdroidPlayProductsUnavailablePixelSender(
        feature = feature,
        pixel = pixel,
        appCoroutineScope = coroutineRule.testScope,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
    )

    @Test
    fun `when app resumes then sends daily pixel with fdroid installer`() {
        testee.onResume(mock())

        verify(pixel).fire(
            pixelName = "m_subscription_play_products_unavailable_d",
            parameters = mapOf("installer" to "fdroid", "reason" to "no_play_billing_build"),
            type = Daily(),
        )
    }

    @Test
    fun `when kill switch is off then does not send pixel`() {
        feature.self().setRawStoredState(State(enable = false))

        testee.onResume(mock())

        verify(pixel, never()).fire(any<String>(), any(), any(), any())
    }
}
