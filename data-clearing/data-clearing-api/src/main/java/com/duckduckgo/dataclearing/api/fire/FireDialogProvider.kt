/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.dataclearing.api.fire

/**
 * Provider for creating Fire dialog instances.
 *
 * To receive lifecycle events from the dialog (onShow, onCancel, onClearStarted),
 * use FragmentManager.setFragmentResultListener with [FireDialog.REQUEST_KEY].
 */
interface FireDialogProvider {
    /**
     * Creates a Fire dialog instance.
     *
     * @param origin Where the dialog is being launched from. Determines which buttons
     *  are shown and which tab(s) the dialog operates on.
     * @return A Fire dialog configured for [origin].
     */
    suspend fun createFireDialog(origin: FireDialogOrigin): FireDialog

    sealed class FireDialogOrigin {
        /** Active browser tab. Operates on the currently selected tab. */
        object Browser : FireDialogOrigin()

        /** Settings screens. Operates on all browsing data. */
        object Settings : FireDialogOrigin()

        /** Tab switcher. Operates on all browsing data. */
        object TabSwitcher : FireDialogOrigin()

        /** Contextual Duck.ai chat sheet. Operates on the active tab's chat data. */
        object DuckAiContextualChat : FireDialogOrigin()

        /**
         * New-tab return Hatch (rendered in BrowserTabFragment or InputScreenFragment).
         * Operates on the specific tab the Hatch represents, which is not necessarily
         * the currently selected tab.
         *
         * When the resolved tab's URL is a Duck.ai chat URL, the dialog renders the
         * Duck.ai-tab strings and click handlers (matching the existing Duck.ai-tab
         * behaviour from BROWSER + Duck.ai URL).
         *
         * @property tabId The id of the tab the Hatch is offering to burn.
         */
        data class Hatch(val tabId: String) : FireDialogOrigin()

        /**
         * Chat history screen — bulk-delete confirmation. Scopes the clear to [selectedChatUrls].
         * An empty set is a valid no-op shape; the dialog still renders but the destructive
         * action does nothing.
         *
         * @property selectedChatUrls The chat URLs to clear on confirm. Title count
         *  ("Delete N chats?") is derived from this set's size.
         */
        data class ChatHistory(val selectedChatUrls: Set<String>) : FireDialogOrigin() {
            val count: Int get() = selectedChatUrls.size
        }

        /**
         * Per-row delete on a single Duck.ai chat-history suggestion (e.g. the omnibar autocomplete).
         * Always a single chat — unlike [ChatHistory], which is the multi-select history screen.
         * Scopes the clear to [chatUrl] and renders the singular "Delete this chat?" title.
         *
         * @property chatUrl The chat URL to clear on confirm.
         */
        data class ChatAutocomplete(val chatUrl: String) : FireDialogOrigin()

        /**
         * Inactive tabs, from the tab switcher or the Inactive Tabs screen. Scopes the clear to [tabIds].
         *
         * On confirm, tabs that have become active in the meantime are kept. If none is inactive any more, the dialog closes
         * as if it was cancelled.
         *
         * @property tabIds The ids of the tabs to delete, with their site data, on confirm.
         * @property source The screen the dialog is shown from.
         */
        data class InactiveTabs(
            val tabIds: List<String>,
            val source: Source,
        ) : FireDialogOrigin() {
            enum class Source { TAB_SWITCHER, INACTIVE_TABS_SCREEN }
        }
    }
}
