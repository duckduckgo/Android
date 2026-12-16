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

package com.duckduckgo.settings.impl.promo

import com.duckduckgo.app.onboarding.OnboardingFlowChecker
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.plugins.ActivePluginPoint
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams
import com.duckduckgo.settings.api.promo.SettingsPromoId
import com.duckduckgo.settings.api.promo.SettingsPromoPlugin
import com.duckduckgo.settings.api.promo.SettingsPromoSurface
import java.time.LocalDateTime

internal class FakeClock(var now: Long) : CurrentTimeProvider {
    override fun elapsedRealtime(): Long = now
    override fun currentTimeMillis(): Long = now
    override fun localDateTimeNow(): LocalDateTime = throw UnsupportedOperationException()
}

internal class FakeOnboarding(var complete: Boolean = true) : OnboardingFlowChecker {
    override suspend fun isOnboardingComplete(): Boolean = complete
}

internal class FakePluginPoint(var plugins: List<SettingsPromoPlugin> = emptyList()) : ActivePluginPoint<SettingsPromoPlugin> {
    override suspend fun getPlugins(): Collection<SettingsPromoPlugin> = plugins
}

internal class FakePromo(
    override val priority: Int = 0,
    var candidate: Boolean = true,
    override val surface: SettingsPromoSurface = SettingsPromoSurface.BANNER,
) : SettingsPromoPlugin {
    override val id = SettingsPromoId.SKIP_SPONSORED_CONTENT
    override val title = 1
    override val subtitle: Int? = null
    override val action = 2
    override val illustration = 3
    override suspend fun isCandidate(): Boolean = candidate
    val landing = object : ActivityParams {}
    override fun landingParams(): ActivityParams = landing
}
