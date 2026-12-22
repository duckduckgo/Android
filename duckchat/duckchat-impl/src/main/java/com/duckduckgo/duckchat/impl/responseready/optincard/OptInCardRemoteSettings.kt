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

import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import org.json.JSONArray
import org.json.JSONObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

data class OptInCardRemoteSettings(
    /** How long a response must keep generating on screen before it qualifies. */
    val longResponse: Duration = 10.seconds,
    /** Shows that need no wait, and the show count a refusal jumps to. */
    val showsBeforeCooldown: Int = 4,
    /** The wait before each show after [showsBeforeCooldown]. The last entry repeats. Never empty. */
    val cooldowns: List<Duration> = listOf(7.days, 14.days, 90.days),
    /** Qualifying responses needed since the wait started before the card shows again. */
    val longResponsesBeforeReshow: Int = 3,
    /** How long the confirmation shows after the setting is turned on from the card. */
    val confirmation: Duration = 3.seconds,
)

private const val LONG_RESPONSE_KEY = "longResponseSeconds"
private const val SHOWS_BEFORE_COOLDOWN_KEY = "showsBeforeCooldown"
private const val COOLDOWN_DAYS_KEY = "cooldownDays"
private const val LONG_RESPONSES_BEFORE_RESHOW_KEY = "longResponsesBeforeReshow"
private const val CONFIRMATION_KEY = "confirmationSeconds"

/** Each value falls back to its default on its own when it's missing or not positive, or when the settings don't parse. */
internal fun DuckChatFeature.optInCardRemoteSettings(): OptInCardRemoteSettings {
    val json = responseReadyOptInCard().getSettings()?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
    val defaults = OptInCardRemoteSettings()
    return OptInCardRemoteSettings(
        longResponse = json.positiveInt(LONG_RESPONSE_KEY)?.seconds ?: defaults.longResponse,
        showsBeforeCooldown = json.positiveInt(SHOWS_BEFORE_COOLDOWN_KEY) ?: defaults.showsBeforeCooldown,
        cooldowns = json.optJSONArray(COOLDOWN_DAYS_KEY)?.positiveDays() ?: defaults.cooldowns,
        longResponsesBeforeReshow = json.positiveInt(LONG_RESPONSES_BEFORE_RESHOW_KEY) ?: defaults.longResponsesBeforeReshow,
        confirmation = json.positiveInt(CONFIRMATION_KEY)?.seconds ?: defaults.confirmation,
    )
}

private fun JSONObject.positiveInt(key: String): Int? = optInt(key).takeIf { it > 0 }

/** Null unless the array is non-empty and every entry is a positive number. */
private fun JSONArray.positiveDays(): List<Duration>? {
    val days = (0 until length()).map { optDouble(it) }
    return days.takeIf { it.isNotEmpty() && it.all { day -> day > 0 } }?.map { it.days }
}
