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

package com.duckduckgo.duckchat.impl.responseready.optincard

import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.duckchat.impl.pendingresponse.OnScreenResponse
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings

/** Why a response can't qualify for the card. */
enum class Ineligibility {
    KILL_SWITCH_OFF,
    SETTING_NOT_OFF,
    EVER_ENABLED,
    NOT_REGULAR_MODE,
    CANNOT_NOTIFY,
    DONE,
}

/** Returns the first reason [response] can't qualify, or null when it can. */
internal fun ineligibilityOf(
    response: OnScreenResponse,
    settingState: ResponseReadyNotificationsUserSettings.State,
    everEnabled: Boolean,
    killSwitchOn: Boolean,
): Ineligibility? = when {
    !killSwitchOn -> Ineligibility.KILL_SWITCH_OFF
    settingState != ResponseReadyNotificationsUserSettings.State.OFF -> Ineligibility.SETTING_NOT_OFF
    everEnabled -> Ineligibility.EVER_ENABLED
    response.browserMode != BrowserMode.REGULAR -> Ineligibility.NOT_REGULAR_MODE
    !response.canNotify -> Ineligibility.CANNOT_NOTIFY
    response.done -> Ineligibility.DONE
    else -> null
}

/**
 * The stored show schedule. It holds counts and one timestamp only.
 *
 * @property shownCount shows, ever.
 * @property cooldownStartedAt epoch ms of the last show or the last refusal, whichever is later.
 * @property longResponsesSinceCooldown qualifying responses since [cooldownStartedAt] that didn't show the card.
 */
data class OptInCardSchedule(
    val shownCount: Int = 0,
    val cooldownStartedAt: Long = 0,
    val longResponsesSinceCooldown: Int = 0,
) {
    /** Whether a qualifying response in a tab without the card shows it at [now]. */
    fun allowsShow(now: Long, settings: OptInCardRemoteSettings): Boolean {
        val waitIndex = shownCount - settings.showsBeforeCooldown
        if (waitIndex < 0) return true
        val wait = settings.cooldowns[waitIndex.coerceAtMost(settings.cooldowns.lastIndex)]
        return now - cooldownStartedAt >= wait.inWholeMilliseconds &&
            longResponsesSinceCooldown >= settings.longResponsesBeforeReshow
    }

    fun afterShow(now: Long): OptInCardSchedule = OptInCardSchedule(shownCount + 1, cooldownStartedAt = now, longResponsesSinceCooldown = 0)

    /** A qualifying response that didn't show the card, because its tab had it already or the schedule said no. */
    fun afterNoShow(): OptInCardSchedule = copy(longResponsesSinceCooldown = longResponsesSinceCooldown + 1)

    /** A refusal during the free shows jumps to the first wait. A later one restarts the current wait from [now]. */
    fun afterRefusal(now: Long, settings: OptInCardRemoteSettings): OptInCardSchedule = OptInCardSchedule(
        shownCount = maxOf(shownCount, settings.showsBeforeCooldown),
        cooldownStartedAt = now,
        longResponsesSinceCooldown = 0,
    )
}
