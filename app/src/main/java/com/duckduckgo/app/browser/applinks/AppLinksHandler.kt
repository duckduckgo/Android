/*
 * Copyright (c) 2021 DuckDuckGo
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

package com.duckduckgo.app.browser.applinks

import android.content.Intent
import android.content.Intent.URI_ANDROID_APP_SCHEME
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import androidx.core.net.toUri
import com.duckduckgo.app.browser.SpecialUrlDetector.UrlType.AppLink
import com.duckduckgo.app.browser.UriString
import com.duckduckgo.app.browser.keepNonBrowserActivities
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.common.utils.extractDomain
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

interface AppLinksHandler {
    /**
     * @param trustedCallerOverridesDisabledAppLinks true when [appLink] goes back to the app that opened the custom tab
     * and may be handled even though [appLinksEnabled] is false. That app may only be known from its referrer, so the
     * no-gesture launch carve-out still requires [clientPackage].
     */
    fun handleAppLink(
        isForMainFrame: Boolean,
        appLink: AppLink,
        hasGesture: Boolean,
        clientPackage: String?,
        appLinksEnabled: Boolean,
        shouldHaltWebNavigation: Boolean,
        trustedCallerOverridesDisabledAppLinks: Boolean = false,
        sourceUrl: String? = null,
        launchAppLink: () -> Unit,
    ): Boolean

    fun updatePreviousUrl(urlString: String?)
    fun setUserQueryState(state: Boolean)
    fun isUserQuery(): Boolean

    /**
     * True when the app link resolves back to the app that opened the custom tab
     *
     * @param appLink the app link being evaluated.
     * @param callerPackage package that launched the custom tab (if any).
     */
    fun isTrustedCaller(appLink: AppLink, callerPackage: String?): Boolean

    /**
     * The intent to launch, without a confirmation prompt, when a non-HTTP app link can only open the app that opened the
     * custom tab; null otherwise. As with HTTP app links, the intent is made browsable and any explicit component is
     * dropped, so the target is reached through a browsable intent filter, and every activity the resulting intent
     * resolves to must belong to [callerPackage].
     *
     * @param intent the non-HTTP app link intent; left unmodified.
     * @param callerPackage package that launched the custom tab (if any).
     * @param queryActivities resolves an intent to the activities that can handle it.
     */
    fun trustedCallerIntent(
        intent: Intent,
        callerPackage: String?,
        queryActivities: (Intent) -> List<ResolveInfo>,
    ): TrustedCallerIntent?

    /**
     * True when the app link's domain always launches its app, bypassing the usual user-gesture and prompt requirements.
     *
     * @param appLink the app link being evaluated.
     */
    fun isAlwaysTriggerDomain(appLink: AppLink): Boolean
}

data class TrustedCallerIntent(val intent: Intent, val activities: List<ResolveInfo>)

@ContributesBinding(AppScope::class)
class DuckDuckGoAppLinksHandler @Inject constructor(
    private val androidBrowserConfigFeature: AndroidBrowserConfigFeature,
    private val appLinkFeature: AppLinkFeature,
    private val packageManager: PackageManager,
) : AppLinksHandler {

    var previousUrl: String? = null
    var isAUserQuery = false
    var hasTriggeredForDomain = false

    // Domains exempt from every suppression rule below  as they launch on repeat navigations to the same
    // domain, and without a user gesture.
    private val alwaysTriggerList = listOf("app.digid.nl")

    override fun handleAppLink(
        isForMainFrame: Boolean,
        appLink: AppLink,
        hasGesture: Boolean,
        clientPackage: String?,
        appLinksEnabled: Boolean,
        shouldHaltWebNavigation: Boolean,
        trustedCallerOverridesDisabledAppLinks: Boolean,
        sourceUrl: String?,
        launchAppLink: () -> Unit,
    ): Boolean {
        if (!isForMainFrame) {
            return false
        }

        if (!appLinksEnabled && !trustedCallerOverridesDisabledAppLinks) {
            return false
        }

        if (sourceUrl != null && isSameHostReloadOfAppHandledPage(sourceUrl, appLink)) {
            return false
        }

        val urlString = appLink.uriString
        val staysOnSourceSite = sourceUrl != null && isSameOrSubdomain(sourceUrl, urlString)
        val isTrustedCaller = isTrustedCaller(appLink, clientPackage) && !staysOnSourceSite
        val isAlwaysTriggerDomain = isAlwaysTriggerDomain(appLink)

        // HTTP navigations shouldn't launch apps unless started with a user gesture. That is unless
        // the "trusted-caller" carve-out applies - if an app opens a Custom Tab, App Links that
        // point back to that same app should be allowed even without user interaction.
        if (!isAlwaysTriggerDomain && androidBrowserConfigFeature.customTabEndlessLoopFix().isEnabled()) {
            if (!hasGesture && !isTrustedCaller) {
                return false
            }
        }

        previousUrl?.let {
            if (isSameOrSubdomain(it, urlString)) {
                if (isAUserQuery || !hasTriggeredForDomain || isAlwaysTriggerDomain) {
                    previousUrl = urlString
                    launchAppLink()
                    hasTriggeredForDomain = true
                    if (isAlwaysTriggerDomain) return true
                }
                return false
            }
        }

        previousUrl = urlString
        launchAppLink()
        hasTriggeredForDomain = true
        return shouldHaltWebNavigation
    }

    // A site that navigates to its own host (a bot check reloading the page, for example) would otherwise be handed back to
    // the app that already handles the page, which may open it in the browser again.
    private fun isSameHostReloadOfAppHandledPage(sourceUrl: String, appLink: AppLink): Boolean {
        if (!appLinkFeature.sameHostStaysInBrowser().isEnabled()) return false
        val sourceHost = sourceUrl.toUri().host ?: return false
        if (!sourceHost.equals(appLink.uriString.toUri().host, ignoreCase = true)) return false
        if (isAlwaysTriggerDomain(appLink)) return false
        val targetPackage = appLink.appIntent?.component?.packageName ?: appLink.appIntent?.`package` ?: return false
        return targetPackage in nonBrowserPackagesHandling(sourceUrl)
    }

    private fun nonBrowserPackagesHandling(url: String): Set<String> {
        return try {
            val intent = Intent.parseUri(url, URI_ANDROID_APP_SCHEME).addCategory(Intent.CATEGORY_BROWSABLE)
            val activities = packageManager.queryIntentActivities(intent, PackageManager.GET_RESOLVED_FILTER)
            keepNonBrowserActivities(activities).mapNotNull { it.activityInfo?.packageName }.toSet()
        } catch (t: Throwable) {
            emptySet()
        }
    }

    private fun isSameOrSubdomain(
        previousUrlString: String,
        currentUrlString: String,
    ) = UriString.sameOrSubdomain(previousUrlString, currentUrlString) || UriString.sameOrSubdomain(currentUrlString, previousUrlString)

    override fun updatePreviousUrl(urlString: String?) {
        if (urlString == null || previousUrl?.let { isSameOrSubdomain(it, urlString) } == false) {
            hasTriggeredForDomain = false
        }
        previousUrl = urlString
    }

    override fun setUserQueryState(state: Boolean) {
        isAUserQuery = state
    }

    override fun isUserQuery(): Boolean {
        return isAUserQuery
    }

    override fun isTrustedCaller(appLink: AppLink, callerPackage: String?): Boolean {
        val targetPackage = appLink.appIntent?.component?.packageName ?: appLink.appIntent?.`package`
        return targetPackage != null && callerPackage == targetPackage
    }

    override fun trustedCallerIntent(
        intent: Intent,
        callerPackage: String?,
        queryActivities: (Intent) -> List<ResolveInfo>,
    ): TrustedCallerIntent? {
        if (callerPackage == null) return null
        val sanitizedIntent = Intent(intent).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            component = null
            selector?.component = null
            selector?.addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val activities = queryActivities(sanitizedIntent)
        if (activities.isEmpty() || activities.any { it.activityInfo?.packageName != callerPackage }) return null
        return TrustedCallerIntent(sanitizedIntent, activities)
    }

    override fun isAlwaysTriggerDomain(appLink: AppLink): Boolean {
        return alwaysTriggerList.contains(appLink.uriString.extractDomain())
    }
}
