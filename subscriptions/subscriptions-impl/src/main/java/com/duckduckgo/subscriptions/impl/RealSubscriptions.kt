/*
 * Copyright (c) 2023 DuckDuckGo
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

package com.duckduckgo.subscriptions.impl

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.extensions.toTldPlusOne
import com.duckduckgo.common.utils.replaceQueryParameters
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.RemoteFeatureStoreNamed
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.feature.toggles.api.Toggle.State.CohortName
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.subscriptions.api.Product
import com.duckduckgo.subscriptions.api.Product.DuckAiPlus
import com.duckduckgo.subscriptions.api.SubscriptionStatus
import com.duckduckgo.subscriptions.api.Subscriptions
import com.duckduckgo.subscriptions.api.model.Entitlement
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.FEATURE_PAGE_QUERY_PARAM_KEY
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.ORIGIN_QUERY_PARAM_KEY
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.PRIVACY_SUBSCRIPTIONS_PATH
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.SUBSCRIPTIONS_ETLD
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.SUBSCRIPTIONS_PATH
import com.duckduckgo.subscriptions.impl.internal.PaywallPathProvider
import com.duckduckgo.subscriptions.impl.internal.SubscriptionsUrlProvider
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import com.duckduckgo.subscriptions.impl.repository.isActiveOrWaiting
import com.duckduckgo.subscriptions.impl.ui.SubscriptionsWebViewActivityWithParams
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import javax.inject.Inject

@ContributesBinding(AppScope::class)
class RealSubscriptions @Inject constructor(
    private val subscriptionsManager: SubscriptionsManager,
    private val globalActivityStarter: GlobalActivityStarter,
    private val pixel: SubscriptionPixelSender,
    private val subscriptionsFeature: Lazy<SubscriptionsFeature>,
    private val dispatcherProvider: DispatcherProvider,
    private val subscriptionsUrlProvider: SubscriptionsUrlProvider,
    private val paywallPathProvider: Lazy<PaywallPathProvider>,
) : Subscriptions {
    override suspend fun isSignedIn(): Boolean =
        subscriptionsManager.isSignedIn()

    override suspend fun getAccessToken(): String? {
        return when (val result = subscriptionsManager.getAccessToken()) {
            is AccessTokenResult.Success -> result.accessToken
            is AccessTokenResult.Failure -> null
        }
    }

    override fun getEntitlementStatus(): Flow<List<Product>> {
        return subscriptionsManager.entitlements.map { list ->
            withContext(dispatcherProvider.io()) {
                if (subscriptionsFeature.value.duckAiPlus().isEnabled().not()) {
                    list.filterNot { entitlement -> entitlement == DuckAiPlus }
                } else {
                    list
                }
            }
        }
    }

    override suspend fun isEligible(): Boolean {
        val supportsEncryption = subscriptionsManager.canSupportEncryption()
        val isActive = subscriptionsManager.subscriptionStatus().isActiveOrWaiting()
        val isEligible = subscriptionsManager.getSubscriptionOffer().isNotEmpty()

        if (!subscriptionsFeature.value.allowPurchase().isEnabled()) {
            return isActive
        }

        return isActive || (isEligible && supportsEncryption)
    }

    override fun getSubscriptionStatusFlow(): Flow<SubscriptionStatus> {
        return subscriptionsManager.subscriptionStatus
    }

    override suspend fun getSubscriptionStatus(): SubscriptionStatus {
        return subscriptionsManager.subscriptionStatus()
    }

    override suspend fun getAvailableProducts(): Set<Product> {
        return toEnabledProducts(subscriptionsManager.getFeatures())
    }

    override suspend fun getPurchasableProducts(): Set<Product> {
        val offeredFeatures = subscriptionsManager.getSubscriptionOffer()
            .flatMap { offer -> offer.entitlements }
            .map { entitlement -> entitlement.product }
        return toEnabledProducts(offeredFeatures)
    }

    override fun launchSubscription(context: Context, uri: Uri?) {
        val origin = uri?.getQueryParameter(ORIGIN_QUERY_PARAM_KEY)
        // Launch the subscription web view on top of the caller's task, with no Settings screen
        // pre-stacked beneath it. The user returns to wherever they came from on a plain back; the
        // subscription screen navigates to Settings itself only on completion (see
        // SubscriptionsWebViewActivity.backToSettings).
        val subscriptionIntent = globalActivityStarter.startIntent(
            context,
            SubscriptionsWebViewActivityWithParams(
                url = buildSubscriptionUrl(uri),
                origin = origin,
            ),
        ) ?: return
        context.startActivity(subscriptionIntent)
        pixel.reportSubscriptionRedirect()
    }

    override fun shouldLaunchSubscriptionForUrl(url: String): Boolean {
        return if (isSubscriptionUrl(url.toUri())) {
            runBlocking {
                isEligible()
            }
        } else {
            false
        }
    }

    override fun isSubscriptionUrl(uri: Uri): Boolean {
        val eTld = uri.host?.toTldPlusOne() ?: return false
        if (eTld != SUBSCRIPTIONS_ETLD) return false
        val path = uri.pathSegments.firstOrNull()
        if (uri.pathSegments.size == 1 && (path == SUBSCRIPTIONS_PATH || path == PRIVACY_SUBSCRIPTIONS_PATH)) return true
        return optimizedPaywallFeaturePage(uri) != null
    }

    private fun optimizedPaywallFeaturePage(uri: Uri): String? {
        if (!subscriptionsFeature.value.performanceOptimizedPaywalls().isEnabled()) return null
        val path = uri.path ?: return null
        return paywallPathProvider.value.getFeaturePage(path)
    }

    override suspend fun isFreeTrialEligible(): Boolean {
        return subscriptionsManager.isFreeTrialEligible()
    }

    override fun getEntitlements(): Flow<Set<Entitlement>> {
        return subscriptionsManager.entitlementSet
    }

    override suspend fun getCurrentEntitlements(): Set<Entitlement> {
        return subscriptionsManager.getCurrentEntitlements()
    }

    private suspend fun toEnabledProducts(features: Collection<String>): Set<Product> {
        return features
            .mapNotNull { feature -> Product.entries.firstOrNull { it.value == feature } }
            .let {
                withContext(dispatcherProvider.io()) {
                    if (subscriptionsFeature.value.duckAiPlus().isEnabled().not()) {
                        it.filterNot { feature -> feature == DuckAiPlus }
                    } else {
                        it
                    }
                }
            }.toSet()
    }

    private fun buildSubscriptionUrl(uri: Uri?): String {
        val buyUrl = subscriptionsUrlProvider.buyUrl
        if (uri == null) return buyUrl

        val buyUri = buyUrl.toUri()
        val builder = buyUri.buildUpon()

        val featurePage = featurePageFromPath(uri)

        val incomingQuery = if (featurePage != null) {
            uri.withoutParam(FEATURE_PAGE_QUERY_PARAM_KEY)
        } else {
            uri.encodedQuery
        }

        val query = mergeQueries(buyUri.encodedQuery, incomingQuery)
        if (!query.isNullOrBlank()) builder.encodedQuery(query)

        if (featurePage != null) builder.appendQueryParameter(FEATURE_PAGE_QUERY_PARAM_KEY, featurePage)

        return builder.build().toString()
    }

    private fun mergeQueries(
        buyUrlQuery: String?,
        incomingQuery: String?,
    ): String? = when {
        buyUrlQuery.isNullOrBlank() -> incomingQuery
        incomingQuery.isNullOrBlank() -> buyUrlQuery
        else -> "$buyUrlQuery&$incomingQuery"
    }

    private fun featurePageFromPath(uri: Uri): String? {
        val explicitPage = uri.getQueryParameters(FEATURE_PAGE_QUERY_PARAM_KEY).firstOrNull { it.isNotBlank() }
        if (explicitPage != null) return null
        return optimizedPaywallFeaturePage(uri)
    }

    private fun Uri.withoutParam(key: String): String? {
        val keysToKeep = queryParameterNames.filterNot { it == key }
        return replaceQueryParameters(keysToKeep).encodedQuery
    }
}

const val PRIVACY_PRO_FEATURE_NAME = "privacyPro"

@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = PRIVACY_PRO_FEATURE_NAME,
    toggleStore = SubscriptionsFeatureStore::class,
)
interface SubscriptionsFeature {
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun self(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun allowPurchase(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun useUnifiedFeedback(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun serpPromoCookie(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun privacyProFreeTrial(): Toggle

    /**
     * Enables/Disables duckAi for subscribers (advanced models)
     * This flag is used to hide the feature in the native client and FE.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun duckAiPlus(): Toggle

    /**
     * Kill-switch for in-memory caching of auth v2 JWKs.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun authApiV2JwksCache(): Toggle

    /**
     * Controls Duck.ai <> subscription JS messaging.
     * Enabled by default.
     * When Disabled, no subscription messaging supported.
     * FF only controls native messaging (enabled/disabled).
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun duckAISubscriptionMessaging(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun supportsAlternateStripePaymentFlow(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun sendSubscriptionPurchaseWideEvent(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun sendAuthTokenRefreshWideEvent(): Toggle

    /**
     * When enabled, refreshAccessToken(force = false) returns the stored access token without
     * rotating if that token is still usable. When disabled, every call rotates (previous behaviour).
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun skipValidAccessTokenRefresh(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun sendSubscriptionSwitchWideEvent(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun sendSubscriptionUndoCancellationWideEvent(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun sendSubscriptionRestoreWideEvent(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.FALSE)
    fun blackFridayOffer2025(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun handleSubscriptionsWebViewRenderProcessCrash(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun sendFreeTrialConversionWideEvent(): Toggle

    /**
     * When enabled, the native app will respond to the getSubscriptionTierOptions message
     * with the new tier-based payload structure supporting Plus/Pro tiers.
     * The flag is exposed to FE via getFeatureConfig.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun tierMessagingEnabled(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun allowProTierPurchase(): Toggle

    /**
     * When enabled, the paywall opens a faster-rendering page
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun performanceOptimizedPaywalls(): Toggle

    /**
     * When enabled, pending plan hint is displayed to users.
     * When disabled, pending plans hint is not shown (kill switch for pending plans UI).
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun showPendingPlanHint(): Toggle

    /**
     * When enabled, a VPN reminder notification will be scheduled for day 2 of the free trial.
     */
    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.FALSE)
    fun vpnReminderNotification(): Toggle

    /**
     * When enabled, a local reminder notification can be scheduled by the subscription page
     * to fire ahead of the subscription's expiry/renewal date.
     */
    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun subscriptionExpirationReminderNotification(): Toggle

    /**
     * Kill switch for `getUserSettings` JS message
     */
    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun userSettingsMessaging(): Toggle

    /**
     * Kill switch for the daily pixel sent when Play returns no subscription products
     */
    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun sendPlayProductsUnavailablePixel(): Toggle

    /**
     * Kill switch for the `requestNotificationsPermission` JS message
     */
    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun notificationsPermissionMessaging(): Toggle

    /**
     * Kill switch for the notifications denied dialog JS messaging
     */
    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun notificationsDeniedDialogMessaging(): Toggle

    /**
     * When enabled, the Partnerships Hub entry point is shown in Settings.
     * The flag settings carry the hub URL to open.
     */
    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.FALSE)
    fun partnershipsHub(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun handleExpiredStateWhenSubscriptionChangeSelected(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun fetchProTierEntitlements(): Toggle

    @Toggle.DefaultValue(defaultValue = DefaultFeatureValue.TRUE)
    fun schedulePaywallNotSeenPixels(): Toggle

    /**
     * Experiment for free-trial purchases
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun subscriptionOnboardingFreeTrialsOct2026(): Toggle

    /**
     * Experiment for paid (non-free-trial) purchases
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun subscriptionOnboardingPaidSubsOct2026(): Toggle

    enum class SubscriptionOnboardingCohorts(override val cohortName: String) : CohortName {
        CONTROL("control"),
        TREATMENT("treatment"),
    }

    /**
     * Controls the experiment attribution sent with purchase confirmation.
     * When enabled, sends every active subscription experiment enrollment.
     * When disabled, sends only the single legacy assignment.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun subscriptionConcurrentExperiments(): Toggle

    /**
     * Kill-switch for checking subscription page messages against the committed back/forward entry as well as the
     * WebView url.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun bridgeOriginCheck(): Toggle

    /**
     * When enabled, eligible Stripe subscribers can withdraw from their subscription
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun subscriptionWithdrawal(): Toggle

    /**
     * When enabled, Stripe subscribers see Stripe products on the plans page and plan changes are redirected to Stripe
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun stripeTierOptions(): Toggle

    /**
     * When enabled, Stripe products are fetched for the subscription's country
     */
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun stripeTierOptionsByCountry(): Toggle

    /**
     * When enabled, Play subscribers in any language see an option to undo a cancellation
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun undoSubscriptionCancellationAllLanguages(): Toggle

    /**
     * When enabled, the app keeps a backup refresh token and tries it before the Play Store when the backend
     * rejects the main refresh token.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun backupRefreshToken(): Toggle

    /**
     * When enabled, the main process connects the Play Billing client before querying purchases for a store login
     * (token refresh recovery and restore from the Play Store), instead of giving up when the client is not connected yet.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun connectBillingBeforeQueryingPurchases(): Toggle

    /**
     * When enabled, eligible Play subscribers see "Cancel Subscription" in Subscription Settings, which opens the
     * cancellation flow before the Play Store
     */
    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun subscriptionCancellationFlow(): Toggle

    enum class PerformanceOptimizedPaywallsCohorts(override val cohortName: String) : CohortName {
        CONTROL("control"),
        TREATMENT("treatment"),
    }
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@RemoteFeatureStoreNamed(SubscriptionsFeature::class)
class SubscriptionsFeatureStore @Inject constructor(
    @AppCoroutineScope private val coroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
    private val sharedPreferencesProvider: SharedPreferencesProvider,
    moshi: Moshi,
) : Toggle.Store {

    private val preferences: SharedPreferences by lazy {
        // migrate old values to new multiprocess shared prefs
        sharedPreferencesProvider.getSharedPreferences(FILENAME, multiprocess = true, migrate = true)
    }
    private val stateAdapter: JsonAdapter<State> by lazy {
        moshi.newBuilder().add(KotlinJsonAdapterFactory()).build().adapter(State::class.java)
    }

    override fun set(
        key: String,
        state: State,
    ) {
        preferences.save(key, state)
    }

    override fun get(key: String): State? {
        return preferences.getString(key, null)?.let {
            stateAdapter.fromJson(it)
        }
    }

    private fun SharedPreferences.save(key: String, state: State) {
        coroutineScope.launch(dispatcherProvider.io()) {
            edit(commit = true) { putString(key, stateAdapter.toJson(state)) }
        }
    }

    companion object {
        // This is the backwards compatible value
        const val FILENAME = "com.duckduckgo.feature.toggle.privacyPro"
    }
}
