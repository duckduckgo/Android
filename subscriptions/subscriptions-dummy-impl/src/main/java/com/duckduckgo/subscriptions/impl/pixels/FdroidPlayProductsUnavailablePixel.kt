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

package com.duckduckgo.subscriptions.impl.pixels

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin.PixelParameter
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue
import dev.zacsweers.metro.ContributesIntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Kill switch for the daily pixel sent by builds without Play Billing. */
@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = "fdroidPlayProductsUnavailablePixel",
)
interface FdroidPlayProductsUnavailablePixelFeature {
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun self(): Toggle
}

@ContributesIntoSet(AppScope::class)
class FdroidPlayProductsUnavailablePixelSender @Inject constructor(
    private val feature: FdroidPlayProductsUnavailablePixelFeature,
    private val pixel: Pixel,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
) : MainProcessLifecycleObserver {

    override fun onResume(owner: LifecycleOwner) {
        appCoroutineScope.launch(dispatcherProvider.io()) {
            if (!feature.self().isEnabled()) return@launch
            pixel.fire(
                pixelName = PIXEL_NAME,
                parameters = mapOf("installer" to "fdroid", "reason" to "no_play_billing_build"),
                type = Daily(),
            )
        }
    }

    companion object {
        const val PIXEL_NAME = "m_subscription_play_products_unavailable_d"
    }
}

@ContributesIntoSet(AppScope::class)
class FdroidPlayProductsUnavailablePixelParamRemovalPlugin @Inject constructor() : PixelParamRemovalPlugin {
    override fun names(): List<Pair<String, Set<PixelParameter>>> =
        listOf(FdroidPlayProductsUnavailablePixelSender.PIXEL_NAME to PixelParameter.removeAtb())
}
