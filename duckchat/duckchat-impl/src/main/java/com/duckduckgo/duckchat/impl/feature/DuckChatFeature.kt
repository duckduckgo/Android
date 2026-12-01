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

package com.duckduckgo.duckchat.impl.feature

import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue

/**
 * This is the class that represents the aiChat feature flags
 */
@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = "aiChat",
)
interface DuckChatFeature {
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun pdfPageContext(): Toggle

    /**
     * @return `true` when the remote config has the global "aiChat" feature flag enabled
     * If the remote feature is not present defaults to `false`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun self(): Toggle

    /**
     * @return `true` when the remote config has the "duckAiButtonInBrowser" Duck.ai button in browser
     * sub-feature flag enabled
     * If the remote feature is not present defaults to `internal`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun duckAiButtonInBrowser(): Toggle

    /**
     * @return `true` when the remote config has the "keepSessionAlive"
     * sub-feature flag enabled
     * If the remote feature is not present defaults to `internal`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun keepSession(): Toggle

    /**
     * @return `true` when the remote config has the "duckAiInputScreen"
     * sub-feature flag enabled
     * If the remote feature is not present defaults to `internal`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun duckAiInputScreen(): Toggle

    /**
     * @return `true` when the Setting for allowing Duck.ai chats to be deleted with the Fire Button is enabled
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun clearHistory(): Toggle

    /**
     * @return `true` when the remote config has the "duckAiVoiceSearch"
     * sub-feature flag enabled
     * If the remote feature is not present defaults to `true`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun duckAiVoiceSearch(): Toggle

    /**
     * @return `true` when standalone migration is supported
     * If the remote feature is not present defaults to `false`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun standaloneMigration(): Toggle

    /**
     * @return `true` when Duck.ai should use the native chat input integration
     * (the `native-input` URL param plus the `supportsNativeChatInput` /
     * `supportsNativePrompt` JS flags). When disabled, Duck.ai contextual and full modes fall
     * back to the web input.
     * If the remote feature is not present defaults to `true`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun nativeChatInput(): Toggle

    /**
     * Delegates editing an already-sent prompt to the native input instead of the Duck.ai inline editor.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun nativePromptEditing(): Toggle

    /**
     * @return `true` when the native input top nav bar (fire / tabs / menu) may be shown. This is a
     * guardrail on top of the input mode: the bar shows only when this is enabled AND the address bar
     * is in Search & Duck.ai mode. Search-only users, or users with this disabled, never see it.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun nativeInputNavBar(): Toggle

    /**
     * @return `true` when a long plain-text paste into the native Duck.ai input becomes a pasted-text attachment.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun nativeInputPastedText(): Toggle

    /**
     * @return `true` when an image or file pasted into the native Duck.ai input becomes an attachment.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun nativeInputPasteAttachments(): Toggle

    /**
     * @return `true` when the Input Screen onboarding wide event should be sent
     * If the remote feature is not present defaults to `internal`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun sendInputScreenOnboardingWideEvent(): Toggle

    /**
     * @return `true` when the contextual mode killswitch is enabled
     * This overrules contextualMode and standaloneMigration
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun contextualModeKillSwitch(): Toggle

    /**
     * @return `true` when the contextual mode is enabled
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun contextualMode(): Toggle

    /**
     * @return `true` when the feature flag for automatic page context attachment in contextual mode is enabled
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun automaticContextAttachment(): Toggle

    /**
     * @return `true` when the contextual mode can attach more tha one context
     * This is a capability flag, so it defaults to enabled unless remote config disables it.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun supportsMultipleContexts(): Toggle

    /**
     * @return `true` when we can sync the deletion of duck chats to sync backend
     * If the remote feature is not present defaults to `true`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun supportsSyncChatsDeletion(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun syncChatsPatchBatching(): Toggle

    /**
     * @return `true` when the tab attachment feature (@-mention tabs in chat) is enabled
     * If the remote feature is not present defaults to `internal`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun chatTabAttachments(): Toggle

    /**
     * @return `true` when the fire button is shown in the contextual Duck.ai sheet,
     * allowing the user to clear their current chat.
     * If the remote feature is not present defaults to `internal`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun contextualFireButton(): Toggle

    /**
     * @return `true` when the native storage for duck.ai data is ready to be used
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun duckAiNativeStorage(): Toggle

    /**
     * @return `true` when the native storage should be used for chat history
     * (deletion and suggestions), provided migration is complete.
     * If the remote feature is not present defaults to `internal`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun useNativeStorageChatData(): Toggle

    /**
     * @return `true` when the per-row Fire-icon delete affordance on Duck.ai chat-history
     * suggestions in the omnibar autocomplete is visible.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun deleteFromAutocomplete(): Toggle

    /**
     * @return `true` when chat-suggestion rows in the omnibar autocomplete render a per-type leading icon
     * (Discussion / ImageGeneration / Voice) instead of the default Discussion icon.
     * If the remote feature is not present defaults to `true`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun chatSuggestionTypeIcon(): Toggle

    /**
     * @return `true` when the per-row Rename affordance on the Duck.ai chat history screen is visible.
     * If the remote feature is not present defaults to `false`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun renameChat(): Toggle

    /**
     * Kill switch for opening Duck.ai voice chat when the digital assistant intent is received.
     * @return `true` when the remote config has the "digitalAssistantDuckAi"
     * sub-feature flag enabled
     * If the remote feature is not present defaults to `true`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun digitalAssistantDuckAi(): Toggle

    /**
     * @return `true` when the Duck.ai voice chat foreground service (microphone) should be started
     * and stopped during a voice session.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun duckAiVoiceChatService(): Toggle

    /**
     * @return `true` when the native controls for AI Features are enabled in the app.
     * If the remote feature is not present defaults to `internal`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun aiFeaturesNativeControls(): Toggle

    /**
     * @return `true` when the Duck.ai contextual sheet's initial INPUT state should use the native
     * unified input widget as its composer. Gated together with [nativeChatInput]: when this is off
     * but native chat input is on, the contextual sheet uses the legacy input for INPUT mode while
     * still using the native widget in WEBVIEW (in-chat) mode.
     * When native chat input is off, this has no effect (everything falls back to legacy/web input).
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun contextualNativeInput(): Toggle

    /**
     * @return `true` when the All Chats entry (and its divider) is shown in the Duck.ai address bar menu.
     * If the remote feature is not present defaults to `INTERNAL`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun contextualMenuAllChats(): Toggle

    /**
     * @return `true` when the Duck.ai session wide event should be sent
     * If the remote feature is not present defaults to `internal`
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun sendDuckAiSessionWideEvent(): Toggle

    /**
     * @return `true` when Duck.ai response-ready notifications run. Defaults to `false`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun responseReadyNotifications(): Toggle

    /**
     * @return `true` when the updated Duck.ai model and reasoning pickers are enabled: models grouped
     * by availability, backend-driven ordering and sublines, and a gated section header that follows the
     * user's tier.
     * If the remote feature is not present defaults to `false`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun updatedPickers(): Toggle

    /**
     * @return `true` when the Duck.ai sidebar button should open the native chat history screen
     * instead of the legacy web sidebar.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun nativeDuckAiSidebar(): Toggle

    /**
     * Kill switch for dismissing the contextual Duck.ai entry dialog when its tab stops being the
     * selected one, so it can't float over another tab.
     * @return `true` when the dialog should be dismissed on a tab change.
     * If the remote feature is not present defaults to `true`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun contextualEntryDismissOnTabChange(): Toggle

    /**
     * @return `true` when "Ask Duck.ai" is offered in the system share sheet.
     * If the remote feature is not present defaults to `INTERNAL`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun duckAiShareSheetAction(): Toggle

    /**
     * @return `true` when the Duck.ai Terms of Service consent is handled by the native input
     * (disclaimer under the input, consent carried by the first prompt submit).
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun nativeToSConsent(): Toggle

    /**
     * @return `true` when the native input shows the privacy disclaimer for image and file attachments.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun attachmentPrivacyDisclaimer(): Toggle

    /**
     * @return `true` when the duckduckgo.com homepage may list the user's Duck.ai chats via `getAIChats`.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun homepageChatSuggestions(): Toggle

    /**
     * @return `true` when Duck.ai promo campaigns are supported. Exposed to Duck.ai as `supportsBonusOffer`.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun duckAiPromoCampaigns(): Toggle

    /**
     * @return `true` when Duck.ai promo cards are supported. Exposed to Duck.ai as `supportsPromoCards`.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun duckAiPromoCards(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun newChatHints(): Toggle

    /**
     * @return `true` when the Duck.ai home-screen widget can be added from the launcher's widget picker.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun duckAiWidget(): Toggle

    /**
     * @return `true` when the Duck.ai home-screen widget follows the system colour palette on Android 12+.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun duckAiWidgetDynamicColors(): Toggle

    /**
     * @return `true` when every new Duck.ai chat starts on the tier default model, and a pick only applies to the
     * next chat in the tab it was made in. When `false`, a pick becomes the model for all future chats.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun resetModelForNewChats(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun userDefaultModel(): Toggle

    /**
     * @return `true` when the native input uses the simplified prompt box. Shares its name with the iOS flag
     * so both platforms read the same remote config key.
     * If the remote feature is not present defaults to `false`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun unifiedToggleInputSimplifiedPromptBox(): Toggle

    /**
     * @return `true` when native input errors show as a row in the input footer.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun nativeInputErrorFooter(): Toggle

    /**
     * @return `true` when "Ask Duck.ai" is offered in the image long-press menu.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun askDuckAiLongPress(): Toggle

    /**
     * @return `true` when the address bar's Ask Duck.ai suggestion leads with "Ask Duck.ai" above the query and shows the Duck.ai logo,
     * in full colour when fewer than five suggestions are shown.
     * If the remote feature is not present defaults to `false`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun askDuckAiSuggestionHighlight(): Toggle

    /**
     * @return `true` when on-device AI is offered: the AI Features setting and the local model Duck.ai can ask to use.
     * Shares its name with the Windows and macOS flag.
     * If the remote feature is not present defaults to `true` for internal builds, `false` otherwise.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun localModels(): Toggle

    /**
     * @return `true` when a new chat about open tabs is offered in the tab manager's menus.
     * If the remote feature is not present defaults to `internal`.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun askDuckAiTabs(): Toggle
}
