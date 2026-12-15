/*
 * Copyright (c) 2018 DuckDuckGo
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

package com.duckduckgo.app.global.view

import android.app.ActivityManager
import android.content.Context
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.core.content.getSystemService
import com.duckduckgo.app.browser.WebDataManager
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker.WebViewCapability.DeleteBrowsingData
import com.duckduckgo.app.browser.cookies.ThirdPartyCookieManager
import com.duckduckgo.app.browser.customtabs.CustomTabActivity
import com.duckduckgo.app.fire.AppCacheClearer
import com.duckduckgo.app.fire.FireActivity
import com.duckduckgo.app.fire.RestartTarget
import com.duckduckgo.app.fire.SiteDataCleaner
import com.duckduckgo.app.fire.UnsentForgetAllPixelStore
import com.duckduckgo.app.fire.fireproofwebsite.data.FireproofWebsiteRepository
import com.duckduckgo.app.fire.store.TabVisitedSitesRepository
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.systemsearch.SystemSearchActivity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.trackerdetection.WebTrackersBlockedHistory
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.utils.DefaultDispatcherProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.extensions.toTldPlusOneOrSelf
import com.duckduckgo.cookies.api.DuckDuckGoCookieManager
import com.duckduckgo.duckchat.api.DuckAiHostProvider
import com.duckduckgo.history.api.NavigationHistory
import com.duckduckgo.savedsites.api.SavedSitesRepository
import com.duckduckgo.site.permissions.api.SitePermissionsManager
import com.duckduckgo.site.preferences.api.SitePreferencesDataClearer
import com.duckduckgo.sync.api.DeviceSyncState
import kotlinx.coroutines.withContext
import logcat.LogPriority.INFO
import logcat.LogPriority.WARN
import logcat.logcat
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.coroutines.cancellation.CancellationException

sealed class ClearDataResult {
    data object Success : ClearDataResult()
    data object FeatureNotSupported : ClearDataResult()
    data class Error(val exception: Exception) : ClearDataResult()
}

interface ClearDataAction {
    /**
     * Clears tabs and associated data.
     */
    suspend fun clearTabsOnly()

    /**
     * Closes the custom tabs that are open now, including those in other apps' tasks.
     */
    suspend fun closeCustomTabs()

    /**
     * Clears browser data except tabs and chats.
     * @param shouldFireDataClearPixel whether to fire the data clear pixel
     */
    suspend fun clearBrowserDataOnly(shouldFireDataClearPixel: Boolean)

    /**
     * Clears only DuckAi chats.
     */
    suspend fun clearDuckAiChatsOnly()

    /**
     * Clears browsing data for specific domains via WebStorageCompat.
     * Duck.ai domains (duckduckgo.com, duck.ai) are always excluded — their data is managed separately.
     * @param domains set of eTLD+1 domains to clear
     * @return [ClearDataResult.Success] if data was cleared, [ClearDataResult.FeatureNotSupported] if WebView doesn't support this feature,
     *         or [ClearDataResult.Error] if an exception occurred during deletion
     */
    suspend fun clearDataForSpecificDomains(domains: Set<String>): ClearDataResult

    /**
     * Sets the flag indicating whether the app has been used since the last data clear.
     * @param appUsedSinceLastClear true if the app has been used since the last clear, false otherwise
     */
    suspend fun setAppUsedSinceLastClearFlag(appUsedSinceLastClear: Boolean)

    /**
     * Kills the current process.
     */
    fun killProcess()

    /**
     * Kills and restarts the current process.
     * @param notifyDataCleared whether to notify that data has been cleared
     * @param enableTransitionAnimation whether to enable transition animation during restart
     * @param deletedTabCount number of tabs that were deleted (shown in the snackbar)
     * @param query opened in the browser after the restart
     */
    fun killAndRestartProcess(
        notifyDataCleared: Boolean,
        enableTransitionAnimation: Boolean = true,
        deletedTabCount: Int = 0,
        query: String? = null,
        restartTarget: RestartTarget = RestartTarget.BROWSER,
    )
}

class ClearPersonalDataAction(
    private val context: Context,
    private val dataManager: WebDataManager,
    private val clearingStore: UnsentForgetAllPixelStore,
    private val tabRepository: TabRepository,
    private val settingsDataStore: SettingsDataStore,
    private val cookieManager: DuckDuckGoCookieManager,
    private val appCacheClearer: AppCacheClearer,
    private val thirdPartyCookieManager: ThirdPartyCookieManager,
    private val fireproofWebsiteRepository: FireproofWebsiteRepository,
    private val sitePermissionsManager: SitePermissionsManager,
    private val deviceSyncState: DeviceSyncState,
    private val savedSitesRepository: SavedSitesRepository,
    private val navigationHistory: NavigationHistory,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider(),
    private val webTrackersBlockedHistory: WebTrackersBlockedHistory,
    private val tabVisitedSitesRepository: TabVisitedSitesRepository,
    private val webViewCapabilityChecker: WebViewCapabilityChecker,
    duckAiHostProvider: DuckAiHostProvider,
    private val siteDataCleaner: SiteDataCleaner,
    private val sitePreferencesDataClearer: SitePreferencesDataClearer,
) : ClearDataAction {

    override fun killAndRestartProcess(
        notifyDataCleared: Boolean,
        enableTransitionAnimation: Boolean,
        deletedTabCount: Int,
        query: String?,
        restartTarget: RestartTarget,
    ) {
        logcat(INFO) { "Restarting process into $restartTarget" }
        if (restartTarget == RestartTarget.SYSTEM_SEARCH) {
            removeTasksExceptQuickSearchAndCustomTabs()
        }
        FireActivity.triggerRestart(context, notifyDataCleared, enableTransitionAnimation, deletedTabCount, query, restartTarget)
    }

    // Custom tab tasks are left to closeCustomTabs(), which honours whether the user's clear options include tabs.
    private fun removeTasksExceptQuickSearchAndCustomTabs() {
        val keep = setOf(SystemSearchActivity::class.java.name, CustomTabActivity::class.java.name)
        context.getSystemService<ActivityManager>()?.appTasks?.forEach { task ->
            // The task can be removed after appTasks returned it: getTaskInfo() then returns null or throws.
            try {
                val info = task.taskInfo ?: return@forEach
                if (info.baseIntent.component?.className !in keep) task.finishAndRemoveTask()
            } catch (e: IllegalArgumentException) {
                logcat(WARN) { "Task already gone: ${e.message}" }
            }
        }
    }

    override fun killProcess() {
        logcat(INFO) { "Killing process" }
        System.exit(0)
    }

    override suspend fun clearTabsOnly() {
        withContext(dispatchers.io()) {
            tabRepository.deleteAll()
            logcat { "Finished clearing tabs" }
        }
    }

    override suspend fun closeCustomTabs() {
        withContext(dispatchers.io()) {
            settingsDataStore.tabsClearedCount++

            // Tabs in their own task aren't closed by clearing the browser's tabs, so close them here.
            context.getSystemService<ActivityManager>()?.appTasks
                ?.filter { it.taskInfo.baseIntent.component?.className == CustomTabActivity::class.java.name }
                ?.forEach { it.finishAndRemoveTask() }
        }
    }

    override suspend fun clearBrowserDataOnly(shouldFireDataClearPixel: Boolean) {
        withContext(dispatchers.io()) {
            clearFireproofExemptData()

            // https://app.asana.com/0/69071770703008/1204375817149200/f
            if (!deviceSyncState.isUserSignedInOnDevice()) {
                savedSitesRepository.pruneDeleted()
            }

            webTrackersBlockedHistory.deleteAll()

            navigationHistory.clearHistory()
            tabVisitedSitesRepository.clearAll()
        }

        clearDataGranularlyAsync(shouldFireDataClearPixel)

        logcat(INFO) { "Finished clearing browser data" }
    }

    override suspend fun clearDuckAiChatsOnly() {
        withContext(dispatchers.main()) {
            dataManager.clearData(
                webView = createWebView(),
                webStorage = createWebStorage(),
                shouldClearBrowserData = false,
                shouldClearDuckAiData = true,
            )

            logcat(INFO) { "Finished clearing chats (web storage)" }
        }

        logcat(INFO) { "Finished clearing chats" }
    }

    override suspend fun clearDataForSpecificDomains(
        domains: Set<String>,
    ): ClearDataResult {
        if (!webViewCapabilityChecker.isSupported(DeleteBrowsingData)) {
            logcat(WARN) { "DeleteBrowsingData feature not supported by WebView" }
            return ClearDataResult.FeatureNotSupported
        }

        return try {
            // Keep fireproofed sites out of the burn; host-fallback key so IPs/localhost are retained too
            val fireproofHosts = withContext(dispatchers.io()) {
                fireproofWebsiteRepository.fireproofWebsitesSync().map { it.domain }
            }
            val fireproofDomains = fireproofHosts.map { it.toTldPlusOneOrSelf() }.toSet()

            val domainsToClear = domains
                .filter { !duckDuckGoDomains.contains(it) && !fireproofDomains.contains(it) }
                .toSet()

            withContext(dispatchers.main()) {
                val webStorage = createWebStorage()
                domainsToClear.forEach { domain ->
                    siteDataCleaner.deleteSiteData(webStorage, domain)
                }
                logcat(INFO) { "Cleared site data for ${domains.size} domains" }
            }

            // Raw fireproof hosts (not eTLD+1) to match full fire (only the exact fireproofed host keeps its permissions)
            sitePermissionsManager.clearForDomainsButFireproof(domains, fireproofHosts)
            sitePreferencesDataClearer.clear(domainsToClear)

            ClearDataResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(WARN) { "Failed to clear site data: ${e.message}" }
            ClearDataResult.Error(e)
        }
    }

    // Shared preamble for full-fire paths: clears cookies and the per-site stores that must keep
    // fireproofed domains. Both take raw fireproof hosts; site permissions match on raw host, while
    // the site-preferences store normalises each to its site key (eTLD+1, host fallback) internally.
    private suspend fun clearFireproofExemptData() {
        val fireproofEntities = fireproofWebsiteRepository.fireproofWebsitesSync()
        cookieManager.flush()
        sitePermissionsManager.clearAllButFireproof(fireproofEntities.map { it.domain })
        sitePreferencesDataClearer.clearAllButFireproofed(fireproofEntities.map { it.domain }.toSet())
        thirdPartyCookieManager.clearAllData()
    }

    private suspend fun clearDataGranularlyAsync(shouldFireDataClearPixel: Boolean) {
        withContext(dispatchers.main()) {
            if (shouldFireDataClearPixel) {
                // this is only called in Regular mode
                clearingStore.incrementCount(BrowserMode.REGULAR)
            }

            dataManager.clearData(
                webView = createWebView(),
                webStorage = createWebStorage(),
                shouldClearBrowserData = true,
                shouldClearDuckAiData = false,
            )
            appCacheClearer.clearCache()

            logcat(INFO) { "Finished clearing data" }
        }
    }

    private fun createWebView(): WebView {
        return WebView(context)
    }

    private fun createWebStorage(): WebStorage {
        // this is only called in Regular mode
        return WebStorage.getInstance()
    }

    override suspend fun setAppUsedSinceLastClearFlag(appUsedSinceLastClear: Boolean) {
        withContext(dispatchers.io()) {
            settingsDataStore.appUsedSinceLastClear = appUsedSinceLastClear
            logcat { "Set appUsedSinceClear flag to $appUsedSinceLastClear" }
        }
    }

    // Domains whose web storage must never be cleared by the fire button.
    // Entries are normalised to eTLD+1 at runtime so that subdomains (e.g. a custom
    // internal duck.ai host) are correctly matched against the eTLD+1 values that
    // clearDataForSpecificDomains receives from the visited-sites repository.
    // To protect a new domain, add its hostname here — normalisation is handled automatically.
    private val duckDuckGoDomains: Set<String> by lazy {
        setOf("duckduckgo.com", duckAiHostProvider.getHost())
            .map { host -> "https://$host".toHttpUrlOrNull()?.topPrivateDomain() ?: host }
            .toSet()
    }
}
