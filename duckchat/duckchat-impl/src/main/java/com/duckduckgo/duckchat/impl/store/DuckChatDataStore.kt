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

package com.duckduckgo.duckchat.impl.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.di.IsMainProcess
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.di.DuckChat
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_AUTOMATIC_CONTEXT_ATTACHMENT
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_CHAT_SUGGESTIONS_USER_SETTING
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_DEFAULT_TOGGLE_POSITION
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_HAS_SUBMITTED_PROMPT
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_INPUT_SCREEN_COSMETIC_SETTING
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_INPUT_SCREEN_EVER_ENABLED
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_INPUT_SCREEN_USER_SETTING
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_LAST_USED_TOGGLE_POSITION
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_ON_DEVICE_AI_ENABLED
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_RESPONSE_NOTIFICATIONS_EVER_ENABLED
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_RESPONSE_NOTIFICATIONS_USER_ENABLED
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_AI_TERMS_ACCEPTED
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_BACKGROUND_TIMESTAMP
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_HISTORY_ENABLED
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_LAST_SESSION_TIMESTAMP
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_OPENED
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_SESSION_DELTA_TIMESTAMP
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_SHOW_IN_ADDRESS_BAR
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_SHOW_IN_MENU
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_SHOW_IN_VOICE_CHAT
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_SHOW_IN_VOICE_SEARCH
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_USER_ENABLED
import com.duckduckgo.duckchat.impl.store.SharedPreferencesDuckChatDataStore.Keys.DUCK_CHAT_USER_PREFERENCES
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import logcat.logcat
import javax.inject.Inject
import kotlin.Boolean

interface DuckChatDataStore {
    suspend fun setDuckChatUserEnabled(enabled: Boolean)

    suspend fun setInputScreenUserSetting(enabled: Boolean)

    suspend fun setCosmeticInputScreenUserSetting(enabled: Boolean)

    suspend fun setShowInBrowserMenu(showDuckChat: Boolean)

    suspend fun setShowInAddressBar(showDuckChat: Boolean)

    suspend fun setShowInVoiceSearch(showToggle: Boolean)

    suspend fun setShowInVoiceChat(showToggle: Boolean)

    suspend fun setAutomaticPageContextAttachment(enabled: Boolean)

    fun observeDuckChatUserEnabled(): Flow<Boolean>

    fun observeInputScreenUserSettingEnabled(): Flow<Boolean>

    fun observeCosmeticInputScreenUserSettingEnabled(): Flow<Boolean?>

    fun observeAutomaticContextAttachmentUserSettingEnabled(): Flow<Boolean>

    suspend fun isCosmeticInputScreenUserSettingEnabled(): Boolean

    fun observeShowInBrowserMenu(): Flow<Boolean>

    fun observeShowInAddressBar(): Flow<Boolean>

    fun observeShowInVoiceSearch(): Flow<Boolean>

    fun observeShowInVoiceChat(): Flow<Boolean>

    fun observeChatSuggestionsUserSettingEnabled(): Flow<Boolean>

    suspend fun isDuckChatUserEnabled(): Boolean

    suspend fun isInputScreenUserSettingEnabled(): Boolean

    suspend fun isInputScreenEverEnabled(): Boolean

    suspend fun getShowInBrowserMenu(): Boolean

    suspend fun getShowInAddressBar(): Boolean

    suspend fun getShowInVoiceSearch(): Boolean

    suspend fun getShowInVoiceChat(): Boolean

    suspend fun fetchAndClearUserPreferences(): String?

    suspend fun updateUserPreferences(userPreferences: String?)

    suspend fun registerOpened()

    suspend fun wasOpenedBefore(): Boolean

    suspend fun lastSessionTimestamp(): Long

    suspend fun sessionDeltaTimestamp(): Long

    suspend fun setAppBackgroundTimestamp(timestamp: Long?)

    suspend fun getAppBackgroundTimestamp(): Long?

    suspend fun setAIChatHistoryEnabled(enabled: Boolean)

    suspend fun isAIChatHistoryEnabled(): Boolean

    fun observeAIChatHistoryEnabled(): Flow<Boolean>

    suspend fun setResponseNotificationsUserEnabled(enabled: Boolean)

    suspend fun isResponseNotificationsUserEnabled(): Boolean

    /** Emits whether the response notifications setting was ever stored as on. Storing it as off doesn't clear this. */
    fun observeResponseNotificationsEverEnabled(): Flow<Boolean>

    suspend fun isAutomaticPageContextAttachmentEnabled(): Boolean

    suspend fun setOnDeviceAiEnabled(enabled: Boolean)

    fun observeOnDeviceAiEnabled(): Flow<Boolean>

    suspend fun isOnDeviceAiEnabled(): Boolean

    suspend fun setChatSuggestionsUserSetting(enabled: Boolean)

    suspend fun hasUserAcceptedTerms(): Boolean

    suspend fun setUserAcceptedTerms()

    suspend fun hasSubmittedPromptBefore(): Boolean

    suspend fun setPromptSubmitted()

    suspend fun setDefaultTogglePosition(position: String)

    suspend fun getDefaultTogglePosition(): String?

    fun observeDefaultTogglePosition(): StateFlow<String?>

    suspend fun setLastUsedTogglePosition(position: String)

    suspend fun getLastUsedTogglePosition(): String?

    fun observeLastUsedTogglePosition(): StateFlow<String?>

    suspend fun getSelectedModel(): SelectedModel?

    suspend fun setSelectedModel(model: SelectedModel?)

    suspend fun getSelectedProvider(): String?

    suspend fun setSelectedProvider(rawValue: String?)

    suspend fun getSelectedReasoningMode(): String?

    suspend fun setSelectedReasoningMode(rawValue: String?)

    suspend fun hasClearedPinnedDefaultModel(): Boolean

    suspend fun setClearedPinnedDefaultModel()

    suspend fun storeAddressBarPickerSelectedAt(timestampMillis: Long)

    suspend fun getAddressBarPickerSelectedAt(): Long?

    suspend fun clearAddressBarPickerSelectedAt()
}

data class SelectedModel(
    val id: String,
    val shortName: String,
)

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class SharedPreferencesDuckChatDataStore @Inject constructor(
    @DuckChat private val store: DataStore<Preferences>,
    private val dispatchers: DispatcherProvider,
    @IsMainProcess private val isMainProcess: Boolean,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : DuckChatDataStore {
    private object Keys {
        val DUCK_CHAT_USER_ENABLED = booleanPreferencesKey(name = "DUCK_CHAT_USER_ENABLED")
        val DUCK_AI_INPUT_SCREEN_USER_SETTING = booleanPreferencesKey(name = "DUCK_AI_INPUT_SCREEN_USER_SETTING")
        val DUCK_AI_INPUT_SCREEN_COSMETIC_SETTING = booleanPreferencesKey(name = "DUCK_AI_INPUT_SCREEN_COSMETIC_SETTING")
        val DUCK_AI_INPUT_SCREEN_EVER_ENABLED = booleanPreferencesKey(name = "DUCK_AI_INPUT_SCREEN_EVER_ENABLED")
        val DUCK_CHAT_SHOW_IN_MENU = booleanPreferencesKey(name = "DUCK_CHAT_SHOW_IN_MENU")
        val DUCK_CHAT_SHOW_IN_ADDRESS_BAR = booleanPreferencesKey(name = "DUCK_CHAT_SHOW_IN_ADDRESS_BAR")
        val DUCK_CHAT_SHOW_IN_VOICE_SEARCH = booleanPreferencesKey(name = "DUCK_CHAT_SHOW_IN_VOICE_SEARCH")
        val DUCK_CHAT_SHOW_IN_VOICE_CHAT = booleanPreferencesKey(name = "DUCK_CHAT_SHOW_IN_VOICE_CHAT")
        val DUCK_CHAT_OPENED = booleanPreferencesKey(name = "DUCK_CHAT_OPENED")
        val DUCK_CHAT_USER_PREFERENCES = stringPreferencesKey("DUCK_CHAT_USER_PREFERENCES")
        val DUCK_CHAT_LAST_SESSION_TIMESTAMP = longPreferencesKey(name = "DUCK_CHAT_LAST_SESSION_TIMESTAMP")
        val DUCK_CHAT_SESSION_DELTA_TIMESTAMP = longPreferencesKey(name = "DUCK_CHAT_SESSION_DELTA_TIMESTAMP")
        val DUCK_CHAT_BACKGROUND_TIMESTAMP = longPreferencesKey(name = "DUCK_CHAT_BACKGROUND_TIMESTAMP")
        val DUCK_CHAT_HISTORY_ENABLED = booleanPreferencesKey(name = "DUCK_CHAT_HISTORY_ENABLED")
        val DUCK_AI_RESPONSE_NOTIFICATIONS_USER_ENABLED = booleanPreferencesKey(name = "DUCK_AI_RESPONSE_NOTIFICATIONS_USER_ENABLED")
        val DUCK_AI_RESPONSE_NOTIFICATIONS_EVER_ENABLED = booleanPreferencesKey(name = "DUCK_AI_RESPONSE_NOTIFICATIONS_EVER_ENABLED")
        val DUCK_AI_AUTOMATIC_CONTEXT_ATTACHMENT = booleanPreferencesKey(name = "DUCK_AI_AUTOMATIC_CONTEXT_ATTACHMENT")
        val DUCK_AI_ON_DEVICE_AI_ENABLED = booleanPreferencesKey(name = "DUCK_AI_ON_DEVICE_AI_ENABLED")
        val DUCK_AI_CHAT_SUGGESTIONS_USER_SETTING = booleanPreferencesKey(name = "DUCK_AI_CHAT_SUGGESTIONS_USER_SETTING")
        val DUCK_AI_TERMS_ACCEPTED = booleanPreferencesKey(name = "DUCK_AI_TERMS_ACCEPTED")
        val DUCK_AI_HAS_SUBMITTED_PROMPT = booleanPreferencesKey(name = "DUCK_AI_HAS_SUBMITTED_PROMPT")
        val DUCK_AI_DEFAULT_TOGGLE_POSITION = stringPreferencesKey(name = "DUCK_AI_DEFAULT_TOGGLE_POSITION")
        val DUCK_AI_LAST_USED_TOGGLE_POSITION = stringPreferencesKey(name = "DUCK_AI_LAST_USED_TOGGLE_POSITION")
        val DUCK_AI_SELECTED_MODEL_ID = stringPreferencesKey(name = "DUCK_AI_SELECTED_MODEL_ID")
        val DUCK_AI_SELECTED_MODEL_SHORT_NAME = stringPreferencesKey(name = "DUCK_AI_SELECTED_MODEL_SHORT_NAME")
        val DUCK_AI_SELECTED_MODEL_REASONING_MODE = stringPreferencesKey(name = "DUCK_AI_SELECTED_MODEL_REASONING_MODE")
        val DUCK_AI_SELECTED_PROVIDER = stringPreferencesKey(name = "DUCK_AI_SELECTED_PROVIDER")
        val DUCK_AI_CLEARED_PINNED_DEFAULT_MODEL = booleanPreferencesKey(name = "DUCK_AI_CLEARED_PINNED_DEFAULT_MODEL")
        val DUCK_AI_ADDRESS_BAR_PICKER_SELECTED_AT = longPreferencesKey(name = "DUCK_AI_ADDRESS_BAR_PICKER_SELECTED_AT")
    }

    private fun Preferences.defaultShowInAddressBar(): Boolean =
        this[DUCK_CHAT_SHOW_IN_ADDRESS_BAR]
            ?: this[DUCK_CHAT_SHOW_IN_MENU]
            ?: true

    init {
        if (isMainProcess) {
            storeDerivedValues()
        }
    }

    private fun storeDerivedValues() =
        appCoroutineScope.launch(dispatchers.io()) {
            store.data.firstOrNull()?.let { prefs ->
                if (prefs[DUCK_CHAT_SHOW_IN_ADDRESS_BAR] == null) {
                    val default = prefs[DUCK_CHAT_SHOW_IN_MENU] ?: true
                    store.edit { it[DUCK_CHAT_SHOW_IN_ADDRESS_BAR] = default }
                }
            }
        }

    private val duckChatUserEnabled: StateFlow<Boolean> =
        store.data
            .map { prefs -> prefs[DUCK_CHAT_USER_ENABLED] ?: true }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, true)

    private val inputScreenUserSettingEnabled: StateFlow<Boolean> =
        store.data
            .map { prefs -> prefs[DUCK_AI_INPUT_SCREEN_USER_SETTING] ?: false }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, false)

    private val cosmeticInputScreenUserSettingEnabled: StateFlow<Boolean?> =
        store.data
            .map { prefs -> prefs[DUCK_AI_INPUT_SCREEN_COSMETIC_SETTING] }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, null)

    private val automaticContextAttachment: StateFlow<Boolean> =
        store.data
            .map { prefs -> prefs[DUCK_AI_AUTOMATIC_CONTEXT_ATTACHMENT] ?: false }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, false)

    private val duckChatShowInBrowserMenu: StateFlow<Boolean> =
        store.data
            .map { prefs -> prefs[DUCK_CHAT_SHOW_IN_MENU] ?: true }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, true)

    private val duckChatShowInAddressBar: StateFlow<Boolean> =
        store.data
            .map { prefs -> prefs.defaultShowInAddressBar() }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, true)

    private val duckChatShowInVoiceSearch: StateFlow<Boolean> =
        store.data
            .map { prefs -> prefs[DUCK_CHAT_SHOW_IN_VOICE_SEARCH] ?: true }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, true)

    private val duckChatShowInVoiceChat: StateFlow<Boolean> =
        store.data
            .map { prefs -> prefs[DUCK_CHAT_SHOW_IN_VOICE_CHAT] ?: true }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, true)

    private val defaultTogglePositionFlow: StateFlow<String?> =
        store.data
            .map { prefs -> prefs[DUCK_AI_DEFAULT_TOGGLE_POSITION] }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, null)

    private val lastUsedTogglePositionFlow: StateFlow<String?> =
        store.data
            .map { prefs -> prefs[DUCK_AI_LAST_USED_TOGGLE_POSITION] }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, null)

    private val aiChatHistoryEnabled: StateFlow<Boolean> =
        store.data
            .map { prefs -> prefs[DUCK_CHAT_HISTORY_ENABLED] ?: false }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, false)

    private val chatSuggestionsUserSettingEnabled: StateFlow<Boolean> =
        store.data
            .map { prefs -> prefs[DUCK_AI_CHAT_SUGGESTIONS_USER_SETTING] ?: true }
            .distinctUntilChanged()
            .stateIn(appCoroutineScope, SharingStarted.Eagerly, true)

    override suspend fun setDuckChatUserEnabled(enabled: Boolean) {
        store.edit { prefs -> prefs[DUCK_CHAT_USER_ENABLED] = enabled }
    }

    override suspend fun setInputScreenUserSetting(enabled: Boolean) {
        store.edit { prefs ->
            prefs[DUCK_AI_INPUT_SCREEN_USER_SETTING] = enabled
            prefs[DUCK_AI_INPUT_SCREEN_COSMETIC_SETTING] = enabled
            if (enabled) {
                prefs[DUCK_AI_INPUT_SCREEN_EVER_ENABLED] = true
            }
        }
    }

    override suspend fun setCosmeticInputScreenUserSetting(enabled: Boolean) {
        store.edit { prefs -> prefs[DUCK_AI_INPUT_SCREEN_COSMETIC_SETTING] = enabled }
    }

    override suspend fun setShowInBrowserMenu(showDuckChat: Boolean) {
        store.edit { prefs -> prefs[DUCK_CHAT_SHOW_IN_MENU] = showDuckChat }
    }

    override suspend fun setShowInAddressBar(showDuckChat: Boolean) {
        store.edit { prefs -> prefs[DUCK_CHAT_SHOW_IN_ADDRESS_BAR] = showDuckChat }
    }

    override suspend fun setShowInVoiceSearch(showToggle: Boolean) {
        store.edit { prefs -> prefs[DUCK_CHAT_SHOW_IN_VOICE_SEARCH] = showToggle }
    }

    override suspend fun setShowInVoiceChat(showToggle: Boolean) {
        store.edit { prefs -> prefs[DUCK_CHAT_SHOW_IN_VOICE_CHAT] = showToggle }
    }

    override suspend fun setAutomaticPageContextAttachment(enabled: Boolean) {
        store.edit { prefs -> prefs[DUCK_AI_AUTOMATIC_CONTEXT_ATTACHMENT] = enabled }
    }

    override fun observeDuckChatUserEnabled(): Flow<Boolean> = duckChatUserEnabled

    override fun observeInputScreenUserSettingEnabled(): Flow<Boolean> = inputScreenUserSettingEnabled

    override fun observeCosmeticInputScreenUserSettingEnabled(): Flow<Boolean?> = cosmeticInputScreenUserSettingEnabled

    override fun observeAutomaticContextAttachmentUserSettingEnabled(): Flow<Boolean> = automaticContextAttachment

    override fun observeShowInBrowserMenu(): Flow<Boolean> = duckChatShowInBrowserMenu

    override fun observeShowInAddressBar(): Flow<Boolean> = duckChatShowInAddressBar

    override fun observeShowInVoiceSearch(): Flow<Boolean> = duckChatShowInVoiceSearch

    override fun observeShowInVoiceChat(): Flow<Boolean> = duckChatShowInVoiceChat

    override fun observeChatSuggestionsUserSettingEnabled(): Flow<Boolean> = chatSuggestionsUserSettingEnabled

    override suspend fun isDuckChatUserEnabled(): Boolean = store.data.firstOrNull()?.let { it[DUCK_CHAT_USER_ENABLED] } ?: true

    override suspend fun isInputScreenUserSettingEnabled(): Boolean = store.data.firstOrNull()?.let {
        it[DUCK_AI_INPUT_SCREEN_USER_SETTING]
    } ?: false

    override suspend fun isInputScreenEverEnabled(): Boolean {
        val prefs = store.data.firstOrNull() ?: return false
        if (prefs[DUCK_AI_INPUT_SCREEN_EVER_ENABLED] == true) return true
        // Backfill: if the user setting key is present (true or false), the user explicitly
        // interacted with the toggle at some point — treat that as "ever enabled".
        val everInteracted = DUCK_AI_INPUT_SCREEN_USER_SETTING in prefs
        logcat { "Did user change toggle settings? = $everInteracted" }
        if (everInteracted) {
            store.edit { it[DUCK_AI_INPUT_SCREEN_EVER_ENABLED] = true }
        }
        return everInteracted
    }

    override suspend fun isCosmeticInputScreenUserSettingEnabled(): Boolean = store.data.firstOrNull()?.let {
        it[DUCK_AI_INPUT_SCREEN_COSMETIC_SETTING]
    } ?: false

    override suspend fun getShowInBrowserMenu(): Boolean = store.data.firstOrNull()?.let { it[DUCK_CHAT_SHOW_IN_MENU] } ?: true

    override suspend fun getShowInAddressBar(): Boolean = store.data.firstOrNull()?.defaultShowInAddressBar() ?: true

    override suspend fun getShowInVoiceSearch(): Boolean = store.data.firstOrNull()?.let { it[DUCK_CHAT_SHOW_IN_VOICE_SEARCH] } ?: true

    override suspend fun getShowInVoiceChat(): Boolean = store.data.firstOrNull()?.let { it[DUCK_CHAT_SHOW_IN_VOICE_CHAT] } ?: true

    override suspend fun fetchAndClearUserPreferences(): String? {
        val userPreferences = store.data.map { it[DUCK_CHAT_USER_PREFERENCES] }.firstOrNull()
        store.edit { prefs -> prefs.remove(DUCK_CHAT_USER_PREFERENCES) }
        return userPreferences
    }

    override suspend fun updateUserPreferences(userPreferences: String?) {
        store.edit { prefs ->
            if (userPreferences == null) {
                prefs.remove(DUCK_CHAT_USER_PREFERENCES)
            } else {
                prefs[DUCK_CHAT_USER_PREFERENCES] = userPreferences
            }
        }
    }

    override suspend fun registerOpened() {
        val now = System.currentTimeMillis()
        val lastOpened = lastSessionTimestamp()
        val delta = now - lastOpened

        store.edit { it[DUCK_CHAT_OPENED] = true }
        store.edit { it[DUCK_CHAT_LAST_SESSION_TIMESTAMP] = now }
        store.edit { it[DUCK_CHAT_SESSION_DELTA_TIMESTAMP] = delta }
    }

    override suspend fun wasOpenedBefore(): Boolean = store.data.map { it[DUCK_CHAT_OPENED] }.firstOrNull() ?: false

    override suspend fun lastSessionTimestamp(): Long = store.data.firstOrNull()?.let { it[DUCK_CHAT_LAST_SESSION_TIMESTAMP] } ?: 0L

    override suspend fun sessionDeltaTimestamp(): Long = store.data.firstOrNull()?.let { it[DUCK_CHAT_SESSION_DELTA_TIMESTAMP] } ?: 0L

    override suspend fun setAppBackgroundTimestamp(timestamp: Long?) {
        store.edit { prefs ->
            if (timestamp == null) {
                prefs.remove(DUCK_CHAT_BACKGROUND_TIMESTAMP)
            } else {
                prefs[DUCK_CHAT_BACKGROUND_TIMESTAMP] = timestamp
            }
        }
    }

    override suspend fun getAppBackgroundTimestamp(): Long? = store.data.firstOrNull()?.let { it[DUCK_CHAT_BACKGROUND_TIMESTAMP] }

    override suspend fun setAIChatHistoryEnabled(enabled: Boolean) {
        store.edit { prefs -> prefs[DUCK_CHAT_HISTORY_ENABLED] = enabled }
    }

    override suspend fun isAIChatHistoryEnabled(): Boolean = store.data.firstOrNull()?.let { it[DUCK_CHAT_HISTORY_ENABLED] } ?: false

    override fun observeAIChatHistoryEnabled(): Flow<Boolean> = aiChatHistoryEnabled

    override suspend fun setResponseNotificationsUserEnabled(enabled: Boolean) {
        store.edit { prefs ->
            prefs[DUCK_AI_RESPONSE_NOTIFICATIONS_USER_ENABLED] = enabled
            if (enabled) prefs[DUCK_AI_RESPONSE_NOTIFICATIONS_EVER_ENABLED] = true
        }
    }

    override fun observeResponseNotificationsEverEnabled(): Flow<Boolean> =
        store.data.map { it[DUCK_AI_RESPONSE_NOTIFICATIONS_EVER_ENABLED] ?: false }.distinctUntilChanged()

    override suspend fun isResponseNotificationsUserEnabled(): Boolean =
        store.data.firstOrNull()?.let { it[DUCK_AI_RESPONSE_NOTIFICATIONS_USER_ENABLED] } ?: false

    override suspend fun isAutomaticPageContextAttachmentEnabled() =
        store.data.firstOrNull()?.let { it[DUCK_AI_AUTOMATIC_CONTEXT_ATTACHMENT] } ?: false

    override suspend fun setOnDeviceAiEnabled(enabled: Boolean) {
        store.edit { prefs -> prefs[DUCK_AI_ON_DEVICE_AI_ENABLED] = enabled }
    }

    override fun observeOnDeviceAiEnabled(): Flow<Boolean> =
        store.data
            .map { prefs -> prefs[DUCK_AI_ON_DEVICE_AI_ENABLED] ?: false }
            .distinctUntilChanged()

    override suspend fun isOnDeviceAiEnabled(): Boolean =
        store.data.firstOrNull()?.let { it[DUCK_AI_ON_DEVICE_AI_ENABLED] } ?: false

    override suspend fun setChatSuggestionsUserSetting(enabled: Boolean) {
        store.edit { prefs -> prefs[DUCK_AI_CHAT_SUGGESTIONS_USER_SETTING] = enabled }
    }

    override suspend fun hasUserAcceptedTerms(): Boolean = store.data.firstOrNull()?.let { it[DUCK_AI_TERMS_ACCEPTED] } ?: false

    override suspend fun setUserAcceptedTerms() {
        store.edit { prefs -> prefs[DUCK_AI_TERMS_ACCEPTED] = true }
    }

    override suspend fun hasSubmittedPromptBefore(): Boolean = store.data.firstOrNull()?.let { it[DUCK_AI_HAS_SUBMITTED_PROMPT] } ?: false

    override suspend fun setPromptSubmitted() {
        store.edit { prefs -> prefs[DUCK_AI_HAS_SUBMITTED_PROMPT] = true }
    }

    override suspend fun setDefaultTogglePosition(position: String) {
        store.edit { prefs -> prefs[DUCK_AI_DEFAULT_TOGGLE_POSITION] = position }
    }

    override suspend fun getDefaultTogglePosition(): String? =
        store.data.firstOrNull()?.let { it[DUCK_AI_DEFAULT_TOGGLE_POSITION] }

    override fun observeDefaultTogglePosition(): StateFlow<String?> = defaultTogglePositionFlow

    override suspend fun setLastUsedTogglePosition(position: String) {
        store.edit { prefs -> prefs[DUCK_AI_LAST_USED_TOGGLE_POSITION] = position }
    }

    override suspend fun getLastUsedTogglePosition(): String? =
        store.data.firstOrNull()?.let { it[DUCK_AI_LAST_USED_TOGGLE_POSITION] }

    override fun observeLastUsedTogglePosition(): StateFlow<String?> = lastUsedTogglePositionFlow

    override suspend fun getSelectedModel(): SelectedModel? {
        val prefs = store.data.firstOrNull() ?: return null
        val id = prefs[Keys.DUCK_AI_SELECTED_MODEL_ID] ?: return null
        val shortName = prefs[Keys.DUCK_AI_SELECTED_MODEL_SHORT_NAME] ?: return null
        return SelectedModel(id, shortName)
    }

    override suspend fun setSelectedModel(model: SelectedModel?) {
        store.edit { prefs ->
            if (model == null) {
                prefs.remove(Keys.DUCK_AI_SELECTED_MODEL_ID)
                prefs.remove(Keys.DUCK_AI_SELECTED_MODEL_SHORT_NAME)
            } else {
                prefs[Keys.DUCK_AI_SELECTED_MODEL_ID] = model.id
                prefs[Keys.DUCK_AI_SELECTED_MODEL_SHORT_NAME] = model.shortName
            }
        }
    }

    override suspend fun getSelectedProvider(): String? =
        store.data.firstOrNull()?.let { it[Keys.DUCK_AI_SELECTED_PROVIDER] }

    override suspend fun setSelectedProvider(rawValue: String?) {
        store.edit { prefs ->
            if (rawValue == null) {
                prefs.remove(Keys.DUCK_AI_SELECTED_PROVIDER)
            } else {
                prefs[Keys.DUCK_AI_SELECTED_PROVIDER] = rawValue
            }
        }
    }

    override suspend fun getSelectedReasoningMode(): String? =
        store.data.firstOrNull()?.let { it[Keys.DUCK_AI_SELECTED_MODEL_REASONING_MODE] }

    override suspend fun setSelectedReasoningMode(rawValue: String?) {
        store.edit { prefs ->
            if (rawValue == null) {
                prefs.remove(Keys.DUCK_AI_SELECTED_MODEL_REASONING_MODE)
            } else {
                prefs[Keys.DUCK_AI_SELECTED_MODEL_REASONING_MODE] = rawValue
            }
        }
    }

    override suspend fun hasClearedPinnedDefaultModel(): Boolean =
        store.data.firstOrNull()?.get(Keys.DUCK_AI_CLEARED_PINNED_DEFAULT_MODEL) ?: false

    override suspend fun setClearedPinnedDefaultModel() {
        store.edit { prefs -> prefs[Keys.DUCK_AI_CLEARED_PINNED_DEFAULT_MODEL] = true }
    }

    override suspend fun storeAddressBarPickerSelectedAt(timestampMillis: Long) {
        store.edit { prefs -> prefs[Keys.DUCK_AI_ADDRESS_BAR_PICKER_SELECTED_AT] = timestampMillis }
    }

    override suspend fun getAddressBarPickerSelectedAt(): Long? =
        store.data.firstOrNull()?.let { it[Keys.DUCK_AI_ADDRESS_BAR_PICKER_SELECTED_AT] }

    override suspend fun clearAddressBarPickerSelectedAt() {
        store.edit { prefs -> prefs.remove(Keys.DUCK_AI_ADDRESS_BAR_PICKER_SELECTED_AT) }
    }
}
