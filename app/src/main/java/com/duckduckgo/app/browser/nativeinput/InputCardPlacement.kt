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

package com.duckduckgo.app.browser.nativeinput

import com.duckduckgo.duckchat.api.nativeinput.NativeInputState

/** Where the open browser input's card rests. */
internal enum class InputCardPlacement {
    /** Where the address bar put it: under a top bar, at the bottom for a bottom bar, and where split places it. */
    ADDRESS_BAR,

    /**
     * At the bottom, where the Duck.ai chat composer sits, for Duck.ai picked in the browser input under a top address
     * bar, with the New Tab Page behind it: on the New Tab Page itself or over a page ([DuckAiNtpToggleAnimationFeature]).
     */
    DUCK_AI_COMPOSER,
    ;

    /**
     * The Duck.ai suggestion rows (recent chats, chat prompts) hang under a top card. With the card down at the
     * composer they would fill the page above it, so the NTP shows instead, like the chat composer it stands in for.
     */
    val showsChatSuggestions: Boolean get() = this != DUCK_AI_COMPOSER

    /** The New Tab Page's favourites give way to the Duck.ai logo above a card at the composer, as on an empty page. */
    val showsFavorites: Boolean get() = this != DUCK_AI_COMPOSER

    /**
     * The New Tab Page sections next to the input (return hatch, messages, AppTP, next steps) hang off a card at the
     * composer, bottom-up, so they stay beside the input instead of at the far top of the page.
     */
    val anchorsNewTabPageToCard: Boolean get() = this == DUCK_AI_COMPOSER

    /**
     * The input nav bar stays up while the user types with the card at the composer, as a Duck.ai chat's top bar does.
     * Under the address bar the first keystroke puts it away.
     */
    val keepsNavBarWhileTyping: Boolean get() = this == DUCK_AI_COMPOSER

    val isBottom: Boolean get() = this == DUCK_AI_COMPOSER
}

/**
 * The single rule for [InputCardPlacement]. Only a top address bar moves the card: a bottom bar already has it at the
 * bottom, and split is left where it places the card. Only the browser input moves, which shows the New Tab Page behind
 * it ([isOverNewTabPage]) whether opened on the New Tab Page or over a page; a Duck.ai chat keeps its own composer. The
 * toggle exists only in Search & Duck.ai mode.
 */
internal fun inputCardPlacement(
    isFeatureEnabled: Boolean,
    isTopAddressBar: Boolean,
    isOverNewTabPage: Boolean,
    inputMode: NativeInputState.InputMode,
    isDuckAiSelected: Boolean,
): InputCardPlacement =
    if (
        isFeatureEnabled &&
        isTopAddressBar &&
        isOverNewTabPage &&
        inputMode == NativeInputState.InputMode.SEARCH_AND_DUCK_AI &&
        isDuckAiSelected
    ) {
        InputCardPlacement.DUCK_AI_COMPOSER
    } else {
        InputCardPlacement.ADDRESS_BAR
    }

/** The actions in the input's top nav bar. Back and the tab switcher are always there. */
internal enum class InputNavBarActions(val showsChats: Boolean, val showsFire: Boolean, val showsMenu: Boolean) {
    /** The address bar's own actions. */
    BROWSER(showsChats = false, showsFire = true, showsMenu = true),

    /** The Duck.ai chat's: its chats on the left, as the chat's address bar has them, and only the tab switcher on the right. */
    DUCK_AI(showsChats = true, showsFire = false, showsMenu = false),
}

/**
 * With the card at the composer on the New Tab Page, the screen stands in for a new Duck.ai chat, so its top bar offers
 * what the chat's does. Over a page the bar keeps the address bar's actions.
 */
internal fun inputNavBarActions(placement: InputCardPlacement, isNewTabPage: Boolean): InputNavBarActions =
    if (placement.isBottom && isNewTabPage) InputNavBarActions.DUCK_AI else InputNavBarActions.BROWSER
