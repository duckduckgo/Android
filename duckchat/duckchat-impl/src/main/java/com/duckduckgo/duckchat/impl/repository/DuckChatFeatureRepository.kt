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

package com.duckduckgo.duckchat.impl.repository

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.store.DuckChatDataStore
import com.duckduckgo.duckchat.store.impl.DuckAiBridgeStorage
import com.duckduckgo.duckchat.store.impl.DuckAiMigrationPrefs
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject

interface DuckChatFeatureRepository {
    suspend fun setDuckChatUserEnabled(enabled: Boolean)

    suspend fun setInputScreenUserSetting(enabled: Boolean)

    suspend fun setCosmeticInputScreenUserSetting(enabled: Boolean)

    suspend fun setShowInBrowserMenu(showDuckChat: Boolean)

    suspend fun setShowInAddressBar(showDuckChat: Boolean)

    suspend fun setShowInVoiceSearch(showToggle: Boolean)

    suspend fun setShowInVoiceChat(showToggle: Boolean)

    suspend fun setAutomaticPageContextAttachment(isEnabled: Boolean)

    fun observeDuckChatUserEnabled(): Flow<Boolean>

    fun observeInputScreenUserSettingEnabled(): Flow<Boolean>

    fun observeCosmeticInputScreenUserSettingEnabled(): Flow<Boolean?>

    fun observeAutomaticContextAttachmentUserSettingEnabled(): Flow<Boolean>

    fun observeShowInBrowserMenu(): Flow<Boolean>

    fun observeShowInAddressBar(): Flow<Boolean>

    fun observeShowInVoiceSearch(): Flow<Boolean>

    fun observeShowInVoiceChat(): Flow<Boolean>

    fun observeChatSuggestionsUserSettingEnabled(): Flow<Boolean>

    suspend fun isDuckChatUserEnabled(): Boolean

    suspend fun isInputScreenUserSettingEnabled(): Boolean

    suspend fun isInputScreenEverEnabled(): Boolean

    suspend fun isAutomaticPageContextAttachmentUserSettingEnabled(): Boolean

    suspend fun shouldShowInBrowserMenu(): Boolean

    suspend fun shouldShowInAddressBar(): Boolean

    suspend fun shouldShowInVoiceSearch(): Boolean

    suspend fun shouldShowInVoiceChat(): Boolean

    suspend fun registerOpened()

    suspend fun wasOpenedBefore(): Boolean

    suspend fun lastSessionTimestamp(): Long

    suspend fun sessionDeltaInMinutes(): Long

    suspend fun setAppBackgroundTimestamp(timestamp: Long?)

    suspend fun getAppBackgroundTimestamp(): Long?

    suspend fun setAIChatHistoryEnabled(enabled: Boolean)

    suspend fun isAIChatHistoryEnabled(): Boolean

    suspend fun setChatSuggestionsUserSetting(enabled: Boolean)

    suspend fun setDefaultTogglePosition(position: String)

    suspend fun getDefaultTogglePosition(): String?

    fun observeDefaultTogglePosition(): StateFlow<String?>

    suspend fun setLastUsedTogglePosition(position: String)

    suspend fun getLastUsedTogglePosition(): String?

    fun observeLastUsedTogglePosition(): StateFlow<String?>

    suspend fun checkAndMarkFirstPromptSubmission(): Boolean
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealDuckChatFeatureRepository @Inject constructor(
    private val duckChatDataStore: DuckChatDataStore,
    private val context: Context,
    private val duckChatFeature: DuckChatFeature,
    private val migrationPrefs: DuckAiMigrationPrefs,
    private val storageProvider: Lazy<BrowserModeDataProvider<DuckAiBridgeStorage>>,
    private val dispatchers: DispatcherProvider,
) : DuckChatFeatureRepository {
    override suspend fun setDuckChatUserEnabled(enabled: Boolean) {
        duckChatDataStore.setDuckChatUserEnabled(enabled)
    }

    override suspend fun setInputScreenUserSetting(enabled: Boolean) {
        duckChatDataStore.setInputScreenUserSetting(enabled)
    }

    override suspend fun setCosmeticInputScreenUserSetting(enabled: Boolean) {
        duckChatDataStore.setCosmeticInputScreenUserSetting(enabled)
    }

    override suspend fun setShowInBrowserMenu(showDuckChat: Boolean) {
        duckChatDataStore.setShowInBrowserMenu(showDuckChat)
    }

    override suspend fun setShowInAddressBar(showDuckChat: Boolean) {
        duckChatDataStore.setShowInAddressBar(showDuckChat)
    }

    override suspend fun setShowInVoiceSearch(showToggle: Boolean) {
        duckChatDataStore.setShowInVoiceSearch(showToggle)
    }

    override suspend fun setShowInVoiceChat(showToggle: Boolean) {
        duckChatDataStore.setShowInVoiceChat(showToggle)
    }

    override suspend fun setAutomaticPageContextAttachment(isEnabled: Boolean) {
        duckChatDataStore.setAutomaticPageContextAttachment(isEnabled)
    }

    override fun observeDuckChatUserEnabled(): Flow<Boolean> = duckChatDataStore.observeDuckChatUserEnabled()

    override fun observeInputScreenUserSettingEnabled(): Flow<Boolean> = duckChatDataStore.observeInputScreenUserSettingEnabled()

    override fun observeCosmeticInputScreenUserSettingEnabled(): Flow<Boolean?> = duckChatDataStore.observeCosmeticInputScreenUserSettingEnabled()

    override fun observeAutomaticContextAttachmentUserSettingEnabled(): Flow<Boolean> =
        duckChatDataStore.observeAutomaticContextAttachmentUserSettingEnabled()

    override fun observeShowInBrowserMenu(): Flow<Boolean> = duckChatDataStore.observeShowInBrowserMenu()

    override fun observeShowInAddressBar(): Flow<Boolean> = duckChatDataStore.observeShowInAddressBar()

    override fun observeShowInVoiceSearch(): Flow<Boolean> = duckChatDataStore.observeShowInVoiceSearch()

    override fun observeShowInVoiceChat(): Flow<Boolean> = duckChatDataStore.observeShowInVoiceChat()

    override fun observeChatSuggestionsUserSettingEnabled(): Flow<Boolean> =
        duckChatDataStore.observeChatSuggestionsUserSettingEnabled()

    override suspend fun isDuckChatUserEnabled(): Boolean = duckChatDataStore.isDuckChatUserEnabled()

    override suspend fun isInputScreenUserSettingEnabled(): Boolean = duckChatDataStore.isInputScreenUserSettingEnabled()

    override suspend fun isInputScreenEverEnabled(): Boolean = duckChatDataStore.isInputScreenEverEnabled()

    override suspend fun isAutomaticPageContextAttachmentUserSettingEnabled() = duckChatDataStore.isAutomaticPageContextAttachmentEnabled()

    override suspend fun shouldShowInBrowserMenu(): Boolean = duckChatDataStore.getShowInBrowserMenu()

    override suspend fun shouldShowInAddressBar(): Boolean = duckChatDataStore.getShowInAddressBar()

    override suspend fun shouldShowInVoiceSearch(): Boolean = duckChatDataStore.getShowInVoiceSearch()

    override suspend fun shouldShowInVoiceChat(): Boolean = duckChatDataStore.getShowInVoiceChat()

    override suspend fun registerOpened() {
        if (!duckChatDataStore.wasOpenedBefore()) {
            updateWidgets()
        }
        duckChatDataStore.registerOpened()
    }

    override suspend fun wasOpenedBefore(): Boolean = duckChatDataStore.wasOpenedBefore()

    override suspend fun lastSessionTimestamp(): Long = duckChatDataStore.lastSessionTimestamp()

    override suspend fun sessionDeltaInMinutes(): Long = duckChatDataStore.sessionDeltaTimestamp() / MS_TO_MINUTES

    override suspend fun setAppBackgroundTimestamp(timestamp: Long?) {
        duckChatDataStore.setAppBackgroundTimestamp(timestamp)
    }

    override suspend fun getAppBackgroundTimestamp(): Long? = duckChatDataStore.getAppBackgroundTimestamp()

    override suspend fun setAIChatHistoryEnabled(enabled: Boolean) {
        duckChatDataStore.setAIChatHistoryEnabled(enabled)
    }

    // FE sends setAIChatHistoryEnabled only when sync is supported, so the legacy flag can be stale. FE's own copy in native
    // storage is the source of truth once the entries migration moved it there. Only "0" means off, matching FE.
    override suspend fun isAIChatHistoryEnabled(): Boolean {
        val nativeHistoryEnabled = withContext(dispatchers.io()) {
            if (!duckChatFeature.duckAiNativeStorage().isEnabled() || !migrationPrefs.isMigrationDone(DuckAiMigrationPrefs.ENTRIES_KEY)) {
                return@withContext null
            }
            // A failed read falls back to the legacy flag rather than reporting history as on.
            runCatching {
                storageProvider.value.forMode(BrowserMode.REGULAR).settings.get(IS_RECENT_CHATS_ON_KEY)?.value?.trim() != RECENT_CHATS_OFF
            }.getOrNull()
        }
        return nativeHistoryEnabled ?: duckChatDataStore.isAIChatHistoryEnabled()
    }

    override suspend fun setChatSuggestionsUserSetting(enabled: Boolean) {
        duckChatDataStore.setChatSuggestionsUserSetting(enabled)
    }

    override suspend fun setDefaultTogglePosition(position: String) {
        duckChatDataStore.setDefaultTogglePosition(position)
    }

    override suspend fun getDefaultTogglePosition(): String? = duckChatDataStore.getDefaultTogglePosition()

    override fun observeDefaultTogglePosition(): StateFlow<String?> = duckChatDataStore.observeDefaultTogglePosition()

    override suspend fun setLastUsedTogglePosition(position: String) {
        duckChatDataStore.setLastUsedTogglePosition(position)
    }

    override suspend fun getLastUsedTogglePosition(): String? = duckChatDataStore.getLastUsedTogglePosition()

    override fun observeLastUsedTogglePosition(): StateFlow<String?> = duckChatDataStore.observeLastUsedTogglePosition()

    override suspend fun checkAndMarkFirstPromptSubmission(): Boolean {
        val isFirst = !duckChatDataStore.hasSubmittedPromptBefore()
        if (isFirst) {
            duckChatDataStore.setPromptSubmitted()
        }
        return isFirst
    }

    private fun updateWidgets() {
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
        context.sendBroadcast(intent)
    }

    companion object {
        private const val MS_TO_MINUTES = 60000
        private const val IS_RECENT_CHATS_ON_KEY = "isRecentChatsOn"
        private const val RECENT_CHATS_OFF = "\"0\""
    }
}
