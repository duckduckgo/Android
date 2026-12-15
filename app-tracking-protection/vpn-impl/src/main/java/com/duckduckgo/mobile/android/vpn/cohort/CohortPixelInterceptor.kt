/*
 * Copyright (c) 2021 DuckDuckGo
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

package com.duckduckgo.mobile.android.vpn.cohort

import androidx.annotation.VisibleForTesting
import com.duckduckgo.common.utils.plugins.pixel.PixelInterceptorPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.mobile.android.vpn.pixels.DeviceShieldPixelNames.ATP_REPORT_BLOCKLIST_STATS_DAILY
import com.duckduckgo.mobile.android.vpn.pixels.DeviceShieldPixelNames.ATP_REPORT_CONNECTIVITY_LOSS_RESTART
import com.duckduckgo.mobile.android.vpn.pixels.DeviceShieldPixelNames.ATP_REPORT_CONNECTIVITY_LOSS_RESTART_DAILY
import com.duckduckgo.mobile.android.vpn.pixels.DeviceShieldPixelNames.ATP_REPORT_CONNECTIVITY_LOSS_STOP
import com.duckduckgo.mobile.android.vpn.pixels.DeviceShieldPixelNames.ATP_REPORT_CONNECTIVITY_LOSS_STOP_DAILY
import com.duckduckgo.mobile.android.vpn.pixels.DeviceShieldPixelNames.ATP_REPORT_TUNNEL_THREAD_JOIN_BOUND_EXCEEDED
import com.duckduckgo.mobile.android.vpn.pixels.DeviceShieldPixelNames.ATP_REPORT_TUNNEL_THREAD_JOIN_BOUND_EXCEEDED_DAILY
import com.duckduckgo.mobile.android.vpn.pixels.DeviceShieldPixelNames.ATP_TDS_EXPERIMENT_DOWNLOAD_FAILED
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import logcat.logcat
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import javax.inject.Inject

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<PixelInterceptorPlugin>(),
)
class CohortPixelInterceptor @Inject constructor(
    private val cohortCalculator: CohortCalculator,
    private val cohortStore: CohortStore,
) : PixelInterceptorPlugin, Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val pixel = originalRequest.url.pathSegments.last()

        if (!pixel.startsWith(PIXEL_PREFIX) || EXCEPTIONS.any { exception -> pixel.startsWith(exception) }) {
            return chain.proceed(originalRequest)
        }

        // IF there is no cohort for ATP we just drop the pixel request
        val cohortDate = cohortStore.getCohortStoredLocalDate()
            ?: return dummyResponse(chain)

        // ELSE we add the cohort param
        val url = originalRequest.url.newBuilder()
            .addQueryParameter(COHORT_PARAM, cohortCalculator.calculateCohortForDate(cohortDate))
            .build()

        return chain.proceed(originalRequest.newBuilder().url(url).build())
    }

    private fun dummyResponse(chain: Interceptor.Chain): Response {
        logcat { "Pixel URL request dropped: ${chain.request()}" }

        return Response.Builder()
            .code(200)
            .protocol(Protocol.HTTP_2)
            .body("ATP pixel dropped".toResponseBody())
            .message("Dropped ATP pixel because no cohort is assigned")
            .request(chain.request())
            .build()
    }

    override fun getInterceptor(): Interceptor {
        return this
    }

    companion object {
        @VisibleForTesting
        internal const val COHORT_PARAM = "atp_cohort"
        private const val PIXEL_PREFIX = "m_atp_"
        private val EXCEPTIONS = listOf(
            "m_atp_ev_enabled_onboarding_",
            "m_atp_ev_cpu_usage_above_",
            "m_atp_unprotected_apps_bucket_",
            "m_atp_breakage_report",
            ATP_REPORT_BLOCKLIST_STATS_DAILY.pixelName,
            ATP_TDS_EXPERIMENT_DOWNLOAD_FAILED.pixelName,
            ATP_REPORT_CONNECTIVITY_LOSS_RESTART.pixelName,
            ATP_REPORT_CONNECTIVITY_LOSS_RESTART_DAILY.pixelName,
            ATP_REPORT_CONNECTIVITY_LOSS_STOP.pixelName,
            ATP_REPORT_CONNECTIVITY_LOSS_STOP_DAILY.pixelName,
            ATP_REPORT_TUNNEL_THREAD_JOIN_BOUND_EXCEEDED.pixelName,
            ATP_REPORT_TUNNEL_THREAD_JOIN_BOUND_EXCEEDED_DAILY.pixelName,
        )
    }
}
