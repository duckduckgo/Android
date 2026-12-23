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

package com.duckduckgo.app.tabs.inactive

import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily

/** Base names. Fire them with [fireInactiveTabs], except the ones reported once a day, which use [fireInactiveTabsDaily]. */
enum class InactiveTabsPixelName(override val pixelName: String) : Pixel.PixelName {
    STATE("inactive_tabs_state"),
    NO_LAST_ACCESS("inactive_tabs_no_last_access"),
    AUTOCLOSED("inactive_tabs_autoclosed"),
    BANNER_SHOWN("inactive_tabs_banner_shown"),
    BANNER_MENU_SHOWN("inactive_tabs_banner_menu_shown"),
    VIEW_OPENED("inactive_tabs_view_opened"),
    TAB_OPENED("inactive_tabs_tab_opened"),
    RESTORED_ALL("inactive_tabs_restored_all"),
    CLOSED("inactive_tabs_closed"),
    CLOSE_UNDONE("inactive_tabs_close_undone"),
    TIP_SHOWN("inactive_tabs_tip_shown"),
    TIP_SHOW_ME("inactive_tabs_tip_show_me"),
    FIRE_SHOWN("inactive_tabs_fire_shown"),
    DELETED("inactive_tabs_deleted"),
    AUTOCLOSE_PROMPT_SHOWN("inactive_tabs_autoclose_prompt_shown"),
    AUTOCLOSE_PROMPT_DISMISSED("inactive_tabs_autoclose_prompt_dismissed"),
    AUTOCLOSE_PROMPT_TURNED_ON("inactive_tabs_autoclose_prompt_turned_on"),
    SETTINGS_OPENED("inactive_tabs_settings_opened"),
    MOVE_SETTING_CHANGED("inactive_tabs_move_setting_changed"),
    CLOSE_SETTING_CHANGED("inactive_tabs_close_setting_changed"),
}

object InactiveTabsPixelParameter {
    const val MOVE_SETTING = "move_setting"
    const val CLOSE_SETTING = "close_setting"
    const val INACTIVE_BUCKET = "inactive_bucket"
    const val NO_LAST_ACCESS_BUCKET = "no_last_access_bucket"
    const val COUNT_BUCKET = "count_bucket"
    const val SOURCE = "source"
    const val PROMPT = "prompt"
    const val VALUE = "value"
}

enum class InactiveTabOpenedSource(val pixelValue: String) {
    VIEW("view"),
    SUGGESTION("suggestion"),
}

enum class InactiveTabsClosedSource(val pixelValue: String) {
    BANNER_SWIPE("banner_swipe"),
    BANNER_MENU("banner_menu"),
    VIEW_BUTTON("view_button"),
}

enum class InactiveTabsFireSource(val pixelValue: String) {
    BANNER_MENU("banner_menu"),
    VIEW_FIRE_BUTTON("view_fire_button"),
}

enum class AutoClosePrompt(val pixelValue: String) {
    CARD("card"),
    REMINDER("reminder"),
}

enum class InactiveTabsSettingsSource(val pixelValue: String) {
    GENERAL_SETTINGS("general_settings"),
    BANNER_MENU("banner_menu"),
    VIEW_EXPLAINER("view_explainer"),
}

/** Buckets how many tabs an event affected, for [InactiveTabsPixelParameter.COUNT_BUCKET]. */
fun affectedTabsBucket(count: Int): String = when {
    count <= 1 -> "1"
    count <= 5 -> "2_5"
    count <= 10 -> "6_10"
    count <= 20 -> "11_20"
    count <= 50 -> "21_50"
    else -> "51_plus"
}

/** Buckets how many tabs the user has in a state, for the daily pixels. */
fun openTabsBucket(count: Int): String = when {
    count <= 0 -> "0"
    count <= 5 -> "1_5"
    count <= 10 -> "6_10"
    count <= 20 -> "11_20"
    else -> "21_plus"
}

fun Pixel.fireInactiveTabs(
    pixel: InactiveTabsPixelName,
    parameters: Map<String, String> = emptyMap(),
) {
    fire("${pixel.pixelName}_count", parameters, type = Count)
    fire("${pixel.pixelName}_daily", parameters, type = Daily())
}

fun Pixel.fireInactiveTabOpened(source: InactiveTabOpenedSource) {
    fireInactiveTabs(InactiveTabsPixelName.TAB_OPENED, mapOf(InactiveTabsPixelParameter.SOURCE to source.pixelValue))
}

fun Pixel.fireInactiveTabsDaily(
    pixel: InactiveTabsPixelName,
    parameters: Map<String, String> = emptyMap(),
) {
    fire(pixel, parameters, type = Daily())
}
