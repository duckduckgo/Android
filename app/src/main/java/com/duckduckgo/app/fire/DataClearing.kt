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

@file:SuppressLint("NoImplImportsInAppModule")

package com.duckduckgo.app.fire

import android.annotation.SuppressLint
import androidx.core.net.toUri
import com.duckduckgo.app.browser.customtabs.CustomTabsFeature
import com.duckduckgo.app.fire.store.FireDataStore
import com.duckduckgo.app.fire.store.TabVisitedSitesRepository
import com.duckduckgo.app.fire.wideevents.DataClearingWideEvent
import com.duckduckgo.app.generalsettings.showonapplaunch.model.ShowOnAppLaunchOption
import com.duckduckgo.app.generalsettings.showonapplaunch.store.ShowOnAppLaunchOptionDataStore
import com.duckduckgo.app.global.view.ClearDataAction
import com.duckduckgo.app.global.view.ClearDataResult
import com.duckduckgo.app.settings.clear.ClearWhenOption
import com.duckduckgo.app.settings.clear.FireClearOption
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.tabs.model.TabAtomicOperations
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.dataclearing.api.plugin.ClearableData
import com.duckduckgo.dataclearing.api.plugin.DataClearingTrigger
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.impl.store.DuckChatContextualDataStore
import com.duckduckgo.history.api.NavigationHistory
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority.WARN
import logcat.logcat
import javax.inject.Inject

/**
 * Implementation that provides granular data clearing capabilities for both manual and automatic clearing.
 * This uses the FireDataStore to determine which data to clear based on user preferences.
 */
@ContributesBinding(
    scope = AppScope::class,
    binding = binding<ManualDataClearing>(),
)
@ContributesBinding(
    scope = AppScope::class,
    binding = binding<AutomaticDataClearing>(),
)
@SingleIn(AppScope::class)
class DataClearing @Inject constructor(
    private val fireDataStore: FireDataStore,
    private val clearDataAction: ClearDataAction,
    private val unsentForgetAllPixelStore: UnsentForgetAllPixelStore,
    private val settingsDataStore: SettingsDataStore,
    private val dataClearerTimeKeeper: BackgroundTimeKeeper,
    private val duckAiFeatureState: DuckAiFeatureState,
    private val dataClearingWideEvent: DataClearingWideEvent,
    private val tabVisitedSitesRepository: TabVisitedSitesRepository,
    private val navigationHistory: NavigationHistory,
    private val tabRepositoryProvider: BrowserModeDataProvider<TabRepository>,
    private val fireModeAvailability: FireModeAvailability,
    private val duckChat: DuckChat,
    private val contextualDataStore: DuckChatContextualDataStore,
    private val showOnAppLaunchOptionDataStore: ShowOnAppLaunchOptionDataStore,
    private val dataClearingTrigger: DataClearingTrigger,
    private val fireModeDataClearingState: FireModeDataClearingState,
    private val customTabsFeature: CustomTabsFeature,
) : ManualDataClearing, AutomaticDataClearing {

    // The background job may already be running when the foreground clear starts: cancelling it only takes effect at its next
    // suspension point. Both delete the same files, so the foreground clear waits for the job.
    private val automaticClearMutex = Mutex()

    override suspend fun clearSingleTabData(tabId: String, replaceCurrentTab: Boolean, browserMode: BrowserMode): ClearDataResult =
        burnTabs(listOf(tabId), browserMode) { tabRepository, tabUrls ->
            if (replaceCurrentTab) {
                val url = getNewTabUrl(tabUrls.firstOrNull())
                (tabRepository as TabAtomicOperations).replaceTabWithNewTab(tabId, url)
            } else {
                tabRepository.deleteTabs(listOf(tabId))
            }
        }

    override suspend fun clearTabsData(tabIds: List<String>): ClearDataResult =
        burnTabs(tabIds, BrowserMode.REGULAR) { tabRepository, _ -> tabRepository.deleteTabs(tabIds) }

    private suspend fun burnTabs(
        tabIds: List<String>,
        browserMode: BrowserMode,
        removeTabs: suspend (tabRepository: TabRepository, tabUrls: List<String>) -> Unit,
    ): ClearDataResult {
        logcat { "Performing tab clear for tabs: $tabIds in mode: $browserMode" }

        val tabRepository = tabRepositoryProvider.forMode(browserMode)

        // Regular keeps the legacy ClearDataAction path.
        // Fire delegates to the site-data plugin.
        val clearDataResult = when (browserMode) {
            BrowserMode.REGULAR -> {
                val visitedSites = tabIds.flatMapTo(mutableSetOf()) { tabVisitedSitesRepository.getVisitedSites(it) }
                clearDataAction.clearDataForSpecificDomains(visitedSites).also {
                    dataClearingTrigger.clearData(tabIds.mapTo(mutableSetOf()) { ClearableData.Tabs.SingleForMode(it, BrowserMode.REGULAR) })
                }
            }
            BrowserMode.FIRE -> {
                dataClearingTrigger.clearData(tabIds.mapTo(mutableSetOf()) { ClearableData.BrowserData.SingleForMode(it, BrowserMode.FIRE) })
                ClearDataResult.Success
            }
        }
        val tabUrls = tabIds.mapNotNull { tabRepository.getTab(it)?.url }
        val contextualTabChatUrls = if (FireClearOption.DUCKAI_CHATS in fireDataStore.getManualClearOptions()) {
            tabIds.mapNotNull { contextualDataStore.getTabChatUrl(it) }
        } else {
            emptyList()
        }

        // Remove these tabs before dispatching the chat clear: the tabs-cleanup plugin matches
        // tabs by chatID, and a tab that is replaced must not be caught by that match — it stays open with a
        // new chat URL. Other tabs at the same chatID (duplicates) do get closed, which is desired.
        removeTabs(tabRepository, tabUrls)

        clearDuckAiChatsIfNeeded(tabUrls.toSet(), browserMode)
        clearDuckAiChatsIfNeeded(contextualTabChatUrls.toSet(), browserMode)
        tabIds.forEach { navigationHistory.removeHistoryForTab(it) }

        logcat { "Tab clear completed for tabs: $tabIds" }
        return clearDataResult
    }

    override suspend fun clearTabContextualChat(tabId: String, browserMode: BrowserMode): ClearDataResult {
        suspend fun deleteContextualChat(tabId: String) {
            val contextualTabChatUrl = contextualDataStore.getTabChatUrl(tabId)
            clearDuckAiChatsIfNeeded(setOfNotNull(contextualTabChatUrl), browserMode)
        }

        logcat { "Performing contextual sheet clear for tab: $tabId" }

        deleteContextualChat(tabId)

        logcat { "Contextual sheet clear completed for tab: $tabId" }
        return ClearDataResult.Success
    }

    private suspend fun getNewTabUrl(tabUrl: String?): String? {
        val option = showOnAppLaunchOptionDataStore.optionFlow.firstOrNull()
        val isDuckChat = tabUrl?.toUri()?.let { duckChat.isDuckChatUrl(it) } == true
        return when {
            isDuckChat -> duckChat.getDuckChatUrl("", autoPrompt = false)
            option is ShowOnAppLaunchOption.SpecificPage -> option.url
            else -> null
        }
    }

    private suspend fun clearDuckAiChatsIfNeeded(tabUrls: Set<String>, browserMode: BrowserMode) {
        if (tabUrls.isEmpty()) return
        dataClearingTrigger.clearData(setOf(ClearableData.DuckChats.SelectedForMode(tabUrls, browserMode)))
    }

    override suspend fun clearDataUsingManualFireOptions(
        shouldRestartIfRequired: Boolean,
        wasAppUsedSinceLastClear: Boolean,
        browserMode: BrowserMode,
    ) {
        when (browserMode) {
            BrowserMode.REGULAR -> {
                performFireModeClear()
                clearRegularDataUsingManualFireOptions(shouldRestartIfRequired)
                clearDataAction.setAppUsedSinceLastClearFlag(wasAppUsedSinceLastClear)
            }
            BrowserMode.FIRE -> {
                if (performFireModeClear()) {
                    unsentForgetAllPixelStore.incrementCount(BrowserMode.FIRE)
                }

                if (shouldRestartIfRequired) {
                    dataClearingWideEvent.finishSuccess()
                    clearDataAction.killAndRestartProcess(notifyDataCleared = false)
                }
            }
        }
    }

    private suspend fun clearRegularDataUsingManualFireOptions(
        shouldRestartIfRequired: Boolean,
    ) {
        val options = fireDataStore.getManualClearOptions()
        performRegularModeGranularClear(
            options = options,
            shouldFireDataClearPixel = true,
        )

        if (FireClearOption.TABS in options && customTabsFeature.keepCustomTabOnAppSwitch().isEnabled()) {
            clearDataAction.closeCustomTabs()
        }

        val wasDuckAiChatsCleared = options.contains(FireClearOption.DUCKAI_CHATS) &&
            duckAiFeatureState.showClearDuckAIChatHistory.value
        val wasDataCleared = options.contains(FireClearOption.DATA) || wasDuckAiChatsCleared
        if (shouldRestartIfRequired && wasDataCleared) {
            dataClearingWideEvent.finishSuccess() // If there is an open wide event, complete it before killing the process.
            clearDataAction.killAndRestartProcess(notifyDataCleared = false)
        }
    }

    override suspend fun clearDataUsingAutomaticFireOptions(killProcessIfNeeded: Boolean): Boolean = automaticClearMutex.withLock {
        val options = fireDataStore.getAutomaticClearOptions()
        performRegularModeGranularClear(
            options = options,
            shouldFireDataClearPixel = false,
        )
        performFireModeClear()

        // Only with the flag on: it makes the clear wait while a custom tab is opening, so this can't close that tab.
        if (FireClearOption.TABS in options && customTabsFeature.keepCustomTabOnAppSwitch().isEnabled()) {
            clearDataAction.closeCustomTabs()
        }

        clearDataAction.setAppUsedSinceLastClearFlag(!killProcessIfNeeded)

        val wasDuckAiChatsCleared = options.contains(FireClearOption.DUCKAI_CHATS) &&
            duckAiFeatureState.showClearDuckAIChatHistory.value
        val wasDataCleared = options.contains(FireClearOption.DATA) || wasDuckAiChatsCleared
        if (killProcessIfNeeded && wasDataCleared) {
            dataClearingWideEvent.finishSuccess()
            clearDataAction.killProcess()
            false
        } else {
            wasDataCleared
        }
    }

    override suspend fun shouldClearDataAutomatically(
        isFreshAppLaunch: Boolean,
        appUsedSinceLastClear: Boolean,
        appIconChanged: Boolean,
    ): Boolean {
        val clearWhenOption = fireDataStore.getAutomaticallyClearWhenOption()

        logcat { "Determining if data should be cleared for option $clearWhenOption" }

        if (fireDataStore.getAutomaticClearOptions().isEmpty()) {
            logcat { "No automatic clear options selected; will not clear data" }
            return false
        }

        if (!appUsedSinceLastClear) {
            logcat { "App hasn't been used since last clear; no need to clear again" }
            return false
        }

        logcat { "App has been used since last clear" }

        if (isFreshAppLaunch) {
            logcat { "This is a fresh app launch, so will clear the data" }
            return true
        }

        if (appIconChanged) {
            logcat { "No data will be cleared as the app icon was just changed" }
            return false
        }

        if (clearWhenOption == ClearWhenOption.APP_EXIT_ONLY) {
            logcat { "This is NOT a fresh app launch, and the configuration is for app exit only. Not clearing the data" }
            return false
        }
        if (!settingsDataStore.hasBackgroundTimestampRecorded()) {
            logcat { "No background timestamp recorded; will not clear the data" }
            logcat(WARN) { "No background timestamp recorded; will not clear the data" }
            return false
        }

        val enoughTimePassed = dataClearerTimeKeeper.hasEnoughTimeElapsed(
            backgroundedTimestamp = settingsDataStore.appBackgroundedTimestamp,
            clearWhenOption = clearWhenOption,
        )
        logcat { "Has enough time passed to trigger the data clear? $enoughTimePassed" }

        return enoughTimePassed
    }

    override suspend fun isAutomaticDataClearingOptionSelected(): Boolean {
        return fireDataStore.getAutomaticClearOptions().isNotEmpty()
    }

    override suspend fun clearSelectedDuckAiChats(chatUrls: Set<String>, browserMode: BrowserMode) {
        if (chatUrls.isEmpty()) return
        if (!duckAiFeatureState.showClearDuckAIChatHistory.value) return
        dataClearingTrigger.clearData(setOf(ClearableData.DuckChats.SelectedForMode(chatUrls, browserMode)))
    }

    /**
     * Performs granular data clearing based on the provided options.
     *
     * The legacy [ClearDataAction] path clears Regular-mode data.
     */
    private suspend fun performRegularModeGranularClear(
        options: Set<FireClearOption>,
        shouldFireDataClearPixel: Boolean,
    ) {
        logcat { "Performing granular clear with options: $options" }

        val shouldClearTabs = FireClearOption.TABS in options
        val shouldClearData = FireClearOption.DATA in options
        val shouldClearDuckAiChats = FireClearOption.DUCKAI_CHATS in options &&
            duckAiFeatureState.showClearDuckAIChatHistory.value

        if (shouldClearTabs) {
            clearDataAction.clearTabsOnly()

            // the legacy path clears the tabs itself, so plugins keeping their own state of Regular tabs are only told about it
            dataClearingTrigger.clearData(setOf(ClearableData.Tabs.AllForMode(BrowserMode.REGULAR)))
        }
        if (shouldClearData) {
            clearDataAction.clearBrowserDataOnly(shouldFireDataClearPixel)
            dataClearingTrigger.clearData(setOf(ClearableData.BrowserData.AllForMode(BrowserMode.REGULAR)))
        }
        if (shouldClearDuckAiChats) {
            clearDataAction.clearDuckAiChatsOnly()
            dataClearingTrigger.clearData(setOf(ClearableData.DuckChats.AllForMode(BrowserMode.REGULAR)))
        }

        logcat { "Granular clear completed" }
    }

    /**
     * Performs the full Fire mode data clearing.
     *
     * @return whether the Fire-mode clear actually ran (i.e. Fire mode is available).
     */
    private suspend fun performFireModeClear(): Boolean {
        logcat { "Performing Fire mode data clear" }

        val fireModeCleared = fireModeAvailability.isAvailable()
        if (fireModeCleared) {
            // avoids duplicate burn when tabs removed
            fireModeDataClearingState.onDataCleared()

            dataClearingTrigger.clearData(
                setOf(
                    ClearableData.Tabs.AllForMode(BrowserMode.FIRE),
                    ClearableData.BrowserData.AllForMode(BrowserMode.FIRE),
                    ClearableData.DuckChats.AllForMode(BrowserMode.FIRE),
                ),
            )
        }

        logcat { "Fire mode clear completed" }
        return fireModeCleared
    }
}
