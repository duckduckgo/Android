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

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.Purchase
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.FeatureTogglesInventory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.subscriptions.api.ActiveOfferType
import com.duckduckgo.subscriptions.api.Product
import com.duckduckgo.subscriptions.api.SubscriptionStatus
import com.duckduckgo.subscriptions.api.SubscriptionStatus.AUTO_RENEWABLE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.EXPIRED
import com.duckduckgo.subscriptions.api.SubscriptionStatus.GRACE_PERIOD
import com.duckduckgo.subscriptions.api.SubscriptionStatus.INACTIVE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.NOT_AUTO_RENEWABLE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.UNKNOWN
import com.duckduckgo.subscriptions.api.SubscriptionStatus.WAITING
import com.duckduckgo.subscriptions.api.model.Entitlement
import com.duckduckgo.subscriptions.impl.RealSubscriptionsManager.RecoverSubscriptionResult
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.ADVANCED_SUBSCRIPTION
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.BASIC_SUBSCRIPTION
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.LIST_OF_PRO_PLANS
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.MONTHLY_PLAN_ROW
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.MONTHLY_PLAN_US
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.YEARLY_PLAN_ROW
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.YEARLY_PLAN_US
import com.duckduckgo.subscriptions.impl.auth.AccessTokenClaims
import com.duckduckgo.subscriptions.impl.auth.AuthClient
import com.duckduckgo.subscriptions.impl.auth.AuthJwtValidator
import com.duckduckgo.subscriptions.impl.auth.BackgroundTokenRefresh
import com.duckduckgo.subscriptions.impl.auth.BackupRecoveryResult
import com.duckduckgo.subscriptions.impl.auth.BackupTokenManager
import com.duckduckgo.subscriptions.impl.auth.CrossProcessLock
import com.duckduckgo.subscriptions.impl.auth.PkceGenerator
import com.duckduckgo.subscriptions.impl.auth.RefreshTokenClaims
import com.duckduckgo.subscriptions.impl.auth.ResponseError
import com.duckduckgo.subscriptions.impl.auth.ResponseErrorCode
import com.duckduckgo.subscriptions.impl.auth.TokenPair
import com.duckduckgo.subscriptions.impl.auth.TokenValidationException
import com.duckduckgo.subscriptions.impl.auth.TokenValidationFailureReason
import com.duckduckgo.subscriptions.impl.billing.BillingConnect
import com.duckduckgo.subscriptions.impl.billing.BillingFlowType
import com.duckduckgo.subscriptions.impl.billing.LatestPurchaseResult
import com.duckduckgo.subscriptions.impl.billing.PlayBillingManager
import com.duckduckgo.subscriptions.impl.billing.PurchaseState
import com.duckduckgo.subscriptions.impl.billing.RetryPolicy
import com.duckduckgo.subscriptions.impl.billing.SubscriptionReplacementMode
import com.duckduckgo.subscriptions.impl.billing.retry
import com.duckduckgo.subscriptions.impl.notification.VpnReminderNotificationScheduler
import com.duckduckgo.subscriptions.impl.onboarding.experiment.SubscriptionOnboardingExperiments
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionFailureErrorType
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import com.duckduckgo.subscriptions.impl.repository.AccessToken
import com.duckduckgo.subscriptions.impl.repository.Account
import com.duckduckgo.subscriptions.impl.repository.AuthRepository
import com.duckduckgo.subscriptions.impl.repository.PendingPlan
import com.duckduckgo.subscriptions.impl.repository.RefreshToken
import com.duckduckgo.subscriptions.impl.repository.Subscription
import com.duckduckgo.subscriptions.impl.repository.TokenStoreException
import com.duckduckgo.subscriptions.impl.repository.isActive
import com.duckduckgo.subscriptions.impl.repository.isActiveOrWaiting
import com.duckduckgo.subscriptions.impl.repository.isExpired
import com.duckduckgo.subscriptions.impl.repository.toProductList
import com.duckduckgo.subscriptions.impl.services.ConfirmationBody
import com.duckduckgo.subscriptions.impl.services.ExperimentData
import com.duckduckgo.subscriptions.impl.services.SubscriptionsService
import com.duckduckgo.subscriptions.impl.wideevents.AuthTokenRefreshWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.FreeTrialConversionWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionPurchaseWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionRestoreWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionSwitchWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionUndoCancellationWideEvent
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.Moshi
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.asLog
import logcat.logcat
import retrofit2.HttpException
import java.io.IOException
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.Period
import java.time.format.DateTimeParseException
import java.util.Currency
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds

interface SubscriptionsManager {
    /**
     * Returns available purchase options retrieved from Play Store.
     * Works seamlessly regardless of whether tierMessagingEnabled flag is on or off.
     * When flag is off, entitlements are constructed from legacy feature strings with default tier "plus".
     * When flag is on, actual entitlements and tier information from the API are used.
     */
    suspend fun getSubscriptionOffer(): List<SubscriptionOffer>

    /**
     * Launches the purchase flow for a given combination of plan id, offer id and front-end experiment details
     */
    suspend fun purchase(
        activity: Activity,
        planId: String,
        offerId: String?,
        experiments: PurchaseExperiments,
        origin: String?,
    )

    /**
     * Recovers a subscription from the store
     */
    suspend fun recoverSubscriptionFromStore(externalId: String? = null): RecoverSubscriptionResult

    /**
     * Gets the subscription details from internal storage
     */
    suspend fun getSubscription(): Subscription?

    /**
     * Fetches subscription information from BE and saves it in internal storage
     */
    suspend fun refreshSubscriptionData()

    /**
     * Rotates the token pair and saves it in internal storage. This operation also updates account email and entitlements.
     * With [force] set to false, this is a no-op returning the stored access token if that token is still usable.
     */
    suspend fun refreshAccessToken(force: Boolean = false): AccessToken

    suspend fun syncPurchase(purchaseToken: String): PurchaseSyncResult

    /**
     * Gets the account details from internal storage
     */
    suspend fun getAccount(): Account?

    /**
     * Returns the access token from store
     */
    suspend fun getAccessToken(): AccessTokenResult

    /**
     * Returns current subscription status
     */
    suspend fun subscriptionStatus(): SubscriptionStatus

    /**
     * Returns the entitlements of the current active subscription from internal storage, or an empty set if there is none
     */
    suspend fun getCurrentEntitlements(): Set<Entitlement>

    /**
     * Returns a [Set<String>] of available features for the subscription or an empty set if subscription is not available
     */
    suspend fun getFeatures(): Set<String>

    /**
     * Checks if user is signed in or not (using either auth API v1 or v2)
     */
    suspend fun isSignedIn(): Boolean

    /**
     * Checks if user is signed in or not using auth API v2
     */
    suspend fun isSignedInV2(): Boolean

    /**
     * Flow to know if a user is signed in or not
     */
    val isSignedIn: Flow<Boolean>

    /**
     * Flow to know current subscription status
     */
    val subscriptionStatus: Flow<SubscriptionStatus>

    /**
     * Flow to return products user is entitled to
     */
    val entitlements: Flow<List<Product>>

    /**
     * Flow returning the live entitlement set with both [Entitlement.name] and [Entitlement.product].
     * Same trigger points as [entitlements].
     */
    val entitlementSet: Flow<Set<Entitlement>>

    /**
     * Flow to know the state of the current purchase
     */
    val currentPurchaseState: Flow<CurrentPurchase>

    /**
     * Signs the user in using the provided v2 access and refresh tokens
     */
    suspend fun signInV2(accessToken: String, refreshToken: String)

    /**
     * Signs the user out and deletes all the data from the device
     *
     * @param invalidateTokens if true, a request will be made to BE to invalidate refresh+access token pair.
     * Should be set to true, unless it is known that the access token is invalid already.
     */
    suspend fun signOut(invalidateTokens: Boolean = true)

    /**
     * Returns a [String] with the URL of the portal or null otherwise
     */
    suspend fun getPortalUrl(): String?

    suspend fun canSupportEncryption(): Boolean

    /**
     * @return `true` if a Free Trial offer is available for the user, `false` otherwise
     */
    suspend fun isFreeTrialEligible(): Boolean

    /**
     * Switches the current subscription plan to a new one
     *
     * @param activity The activity context required for launching Google Play billing flow
     * @param planId The new plan ID to switch to
     * @param offerId The offer ID for the new plan (optional)
     * @param replacementMode The replacement mode for the subscription switch
     * @param origin The entry point where the switch was initiated (e.g., "subscription_settings", "dev_settings")
     * @param change The change type sent by the plans page (upgrade, downgrade or crossgrade)
     *
     */
    suspend fun switchSubscriptionPlan(
        activity: Activity,
        planId: String,
        offerId: String? = null,
        replacementMode: SubscriptionReplacementMode,
        origin: String? = null,
        change: String? = null,
    )

    /**
     * @return `true` if the Black Friday offer is available, `false` otherwise
     */
    suspend fun blackFridayOfferAvailable(): Boolean

    /**
     * Buys the current plan again to undo a cancellation
     */
    suspend fun undoSubscriptionCancellation(activity: Activity): UndoCancellationResult
}

sealed class UndoCancellationResult {
    data object Launched : UndoCancellationResult()
    data object NotEligible : UndoCancellationResult()
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealSubscriptionsManager @Inject constructor(
    private val subscriptionsService: SubscriptionsService,
    private val authRepository: AuthRepository,
    private val playBillingManager: PlayBillingManager,
    private val context: Context,
    @AppCoroutineScope private val coroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
    private val pixelSender: SubscriptionPixelSender,
    private val subscriptionsFeature: Lazy<SubscriptionsFeature>,
    private val authClient: AuthClient,
    private val authJwtValidator: AuthJwtValidator,
    private val pkceGenerator: PkceGenerator,
    private val timeProvider: CurrentTimeProvider,
    private val backgroundTokenRefresh: BackgroundTokenRefresh,
    private val crossProcessLock: CrossProcessLock,
    private val subscriptionPurchaseWideEvent: SubscriptionPurchaseWideEvent,
    private val tokenRefreshWideEvent: AuthTokenRefreshWideEvent,
    private val subscriptionSwitchWideEvent: SubscriptionSwitchWideEvent,
    private val subscriptionUndoCancellationWideEvent: SubscriptionUndoCancellationWideEvent,
    private val freeTrialConversionWideEvent: FreeTrialConversionWideEvent,
    private val subscriptionRestoreWideEvent: SubscriptionRestoreWideEvent,
    private val vpnReminderNotificationScheduler: VpnReminderNotificationScheduler,
    private val featureTogglesInventory: FeatureTogglesInventory,
    private val subscriptionOnboardingExperiments: SubscriptionOnboardingExperiments,
    private val backupTokenManager: BackupTokenManager,
) : SubscriptionsManager {
    private val moshi = Moshi.Builder().build()
    private val adapter = moshi.adapter(ResponseError::class.java)
    private val errorCodeAdapter = moshi.adapter(ResponseErrorCode::class.java)

    private var pendingOnboardingEnrollmentIsFreeTrial: Boolean? = null

    private val _currentPurchaseState = MutableSharedFlow<CurrentPurchase>()
    override val currentPurchaseState = _currentPurchaseState.asSharedFlow().onSubscription { emitCurrentPurchaseValues() }

    private val _isSignedIn = MutableStateFlow(false)
    override val isSignedIn = _isSignedIn.asStateFlow().onSubscription { emitIsSignedInValues() }

    private val _subscriptionStatus: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow(replay = 1, onBufferOverflow = DROP_OLDEST)
    override val subscriptionStatus = _subscriptionStatus.onSubscription { emitHasSubscriptionsValues() }

    // A state flow behaves identically to a shared flow when it is created with the following parameters
    // See https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines.flow/-state-flow/
    // See also https://github.com/Kotlin/kotlinx.coroutines/issues/2515
    //
    // WARNING: only use _state to emit values, for anything else use getState()
    private val _entitlements: MutableSharedFlow<List<Product>> = MutableSharedFlow(
        replay = 1,
        onBufferOverflow = DROP_OLDEST,
    )
    override val entitlements = _entitlements.onSubscription { emitEntitlementsValues() }

    private val _entitlementSet: MutableSharedFlow<Set<Entitlement>> = MutableSharedFlow(
        replay = 1,
        onBufferOverflow = DROP_OLDEST,
    )
    override val entitlementSet = _entitlementSet.onSubscription { emitEntitlementsValues() }

    private var purchaseStateJob: Job? = null

    private val tokenRefreshMutex = Mutex()

    private val purchaseSyncMutex = Mutex()

    private val storeSubscriptionMutex = Mutex()

    private val activeSyncCount = AtomicInteger(0)

    private var removeExpiredSubscriptionOnCancelledPurchase: Boolean = false

    private var experimentsAssigned = PurchaseExperiments()

    private var pendingBillingFlow = BillingFlowType.PURCHASE

    override suspend fun isSignedIn(): Boolean {
        return isSignedInV1() || isSignedInV2()
    }

    private suspend fun isSignedInV1(): Boolean {
        return !authRepository.getAuthToken().isNullOrBlank() && !authRepository.getAccessToken().isNullOrBlank()
    }

    override suspend fun isSignedInV2(): Boolean {
        return authRepository.getRefreshTokenV2() != null
    }

    private fun emitEntitlementsValues() {
        coroutineScope.launch(dispatcherProvider.io()) {
            val rawEntitlements = getActiveEntitlements()
            _entitlements.emit(rawEntitlements.toProductList())
            _entitlementSet.emit(rawEntitlements.toSet())
        }
    }

    private suspend fun getActiveEntitlements(): List<Entitlement> {
        val active = authRepository.getSubscription()?.status?.isActiveOrWaiting() == true
        return if (active) authRepository.getEntitlements() else emptyList()
    }

    private fun emitIsSignedInValues() {
        coroutineScope.launch(dispatcherProvider.io()) {
            _isSignedIn.emit(isSignedIn())
        }
    }

    private fun emitHasSubscriptionsValues() {
        coroutineScope.launch(dispatcherProvider.io()) {
            _subscriptionStatus.emit(subscriptionStatus())
        }
    }

    private fun emitCurrentPurchaseValues() {
        purchaseStateJob?.cancel()
        purchaseStateJob = coroutineScope.launch(dispatcherProvider.io()) {
            playBillingManager.purchaseState.collect {
                when (it) {
                    is PurchaseState.Purchased -> {
                        reportBillingFlowPurchased(pendingBillingFlow)
                        checkPurchase(it.packageName, it.purchaseToken)
                    }
                    is PurchaseState.PaymentRecovered -> syncPurchase(purchaseToken = it.purchaseToken)
                    is PurchaseState.Canceled -> {
                        reportBillingFlowCancelled(consumePendingBillingFlow())
                        _currentPurchaseState.emit(CurrentPurchase.Canceled)
                        if (removeExpiredSubscriptionOnCancelledPurchase) {
                            if (subscriptionStatus().isExpired()) {
                                signOut()
                            }
                            removeExpiredSubscriptionOnCancelledPurchase = false
                        }
                    }

                    is PurchaseState.Failure -> {
                        reportBillingFlowFailed(consumePendingBillingFlow(), it.errorType)
                        _currentPurchaseState.emit(CurrentPurchase.Failure(it.errorType))
                    }

                    else -> {
                        // NOOP
                    }
                }
            }
        }
    }

    override suspend fun canSupportEncryption(): Boolean = authRepository.canSupportEncryption()

    override suspend fun isFreeTrialEligible(): Boolean {
        val freeTrialProductsAvailableInGooglePlay = getSubscriptionOffer().any {
            it.offerId in SubscriptionsConstants.LIST_OF_FREE_TRIAL_OFFERS
        }
        return subscriptionsFeature.value.privacyProFreeTrial().isEnabled() && freeTrialProductsAvailableInGooglePlay
    }

    override suspend fun blackFridayOfferAvailable(): Boolean = withContext(dispatcherProvider.io()) {
        return@withContext subscriptionsFeature.value.blackFridayOffer2025().isEnabled()
    }

    override suspend fun switchSubscriptionPlan(
        activity: Activity,
        planId: String,
        offerId: String?,
        replacementMode: SubscriptionReplacementMode,
        origin: String?,
        change: String?,
    ) = withContext(dispatcherProvider.io()) {
        try {
            pendingOnboardingEnrollmentIsFreeTrial = null

            val currentSubscription = authRepository.getSubscription()
            if (currentSubscription == null || !currentSubscription.isActive()) {
                _currentPurchaseState.emit(CurrentPurchase.Failure("No active subscription found for switch"))
                return@withContext
            }

            // Start wide event tracking
            subscriptionSwitchWideEvent.onSwitchFlowStarted(
                context = origin,
                fromPlan = currentSubscription.productId,
                toPlan = planId,
                change = change,
            )

            if (!isSignedIn()) {
                val errorMessage = "User not signed in for switch"
                logcat { "Subs: Cannot switch plan - $errorMessage" }
                subscriptionSwitchWideEvent.onValidationFailure(errorMessage)
                _currentPurchaseState.emit(CurrentPurchase.Failure(errorMessage))
                return@withContext
            }

            subscriptionSwitchWideEvent.onCurrentSubscriptionValidated()

            val currentPurchaseToken = playBillingManager.getLatestPurchaseToken()

            if (currentPurchaseToken == null) {
                val errorMessage = "No current purchase token found for switch"
                logcat { "Subs: Cannot switch plan - $errorMessage" }
                _currentPurchaseState.emit(CurrentPurchase.Failure("No current purchase token found for switch"))
                return@withContext
            }

            // Get account details for external ID
            val account = authRepository.getAccount()
            if (account == null) {
                val errorMessage = "No account found for switch"
                logcat { "Subs: Cannot switch plan - $errorMessage" }
                _currentPurchaseState.emit(CurrentPurchase.Failure("No account found for switch"))
                return@withContext
            }

            // Validate the new plan exists
            val availableOffers = getSubscriptionOffer()
            val targetOffer = availableOffers.find { it.planId == planId && it.offerId == offerId }
            if (targetOffer == null) {
                val errorMessage = "Target plan not found: $planId"
                logcat { "Subs: Cannot switch plan - $errorMessage" }
                subscriptionSwitchWideEvent.onTargetPlanRetrievalFailure()
                _currentPurchaseState.emit(CurrentPurchase.Failure(errorMessage))
                return@withContext
            }

            subscriptionSwitchWideEvent.onTargetPlanRetrieved()

            pendingBillingFlow = BillingFlowType.PLAN_SWITCH

            // Launch Google Play billing flow for subscription update
            logcat { "Subs: Launching subscription update flow for plan: $planId" }

            // Launch the subscription update flow using PlayBillingManager
            withContext(dispatcherProvider.main()) {
                playBillingManager.launchSubscriptionUpdate(
                    activity = activity,
                    newPlanId = planId,
                    externalId = account.externalId,
                    newOfferId = offerId,
                    oldPurchaseToken = currentPurchaseToken,
                    replacementMode = replacementMode,
                )
            }
        } catch (e: Exception) {
            val error = extractError(e)
            logcat(ERROR) { "Subs: Failed to switch subscription plan: $error" }
            pendingBillingFlow = BillingFlowType.PURCHASE
            _currentPurchaseState.emit(CurrentPurchase.Failure("Failed to switch subscription plan: $error"))
            subscriptionSwitchWideEvent.onSwitchFailed(e.javaClass.simpleName)
        }
    }

    override suspend fun undoSubscriptionCancellation(activity: Activity): UndoCancellationResult = withContext(dispatcherProvider.io()) {
        try {
            if (!subscriptionsFeature.value.undoSubscriptionCancellationAllLanguages().isEnabled()) {
                return@withContext UndoCancellationResult.NotEligible
            }

            val subscription = authRepository.getSubscription()
            val account = authRepository.getAccount()
            if (subscription?.status != NOT_AUTO_RENEWABLE || subscription.platform != "google" || account == null) {
                return@withContext UndoCancellationResult.NotEligible
            }

            subscriptionUndoCancellationWideEvent.onFlowStarted(
                planId = subscription.productId,
                isFreeTrial = subscription.activeOffers.contains(ActiveOfferType.TRIAL),
                expiresAt = subscription.expiresOrRenewsAt,
            )

            val ownedPurchase = (playBillingManager.getLatestPurchase().result as? LatestPurchaseResult.Present)
                ?.purchase
                ?.takeIf { purchase ->
                    purchase.products.contains(SubscriptionTier.fromPlanId(subscription.productId).productId) &&
                        purchase.accountIdentifiers?.obfuscatedAccountId == account.externalId
                }
            subscriptionUndoCancellationWideEvent.onEligibilityChecked(canUndoInApp = ownedPurchase != null)
            if (ownedPurchase == null) {
                return@withContext UndoCancellationResult.NotEligible
            }

            pendingOnboardingEnrollmentIsFreeTrial = null
            pendingBillingFlow = BillingFlowType.CANCELLATION_UNDO

            withContext(dispatcherProvider.main()) {
                playBillingManager.launchCancellationUndoFlow(
                    activity = activity,
                    planId = subscription.productId,
                    externalId = account.externalId,
                    oldPurchaseToken = ownedPurchase.purchaseToken,
                )
            }
            UndoCancellationResult.Launched
        } catch (e: Exception) {
            logcat(ERROR) { "Subs: Failed to undo cancellation: ${extractError(e)}" }
            pendingBillingFlow = BillingFlowType.PURCHASE
            UndoCancellationResult.NotEligible
        }
    }

    override suspend fun getAccount(): Account? = authRepository.getAccount()

    override suspend fun getPortalUrl(): String? {
        return try {
            return subscriptionsService.portal().customerPortalUrl
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun getSubscription(): Subscription? {
        return authRepository.getSubscription()
    }

    override suspend fun signInV2(
        accessToken: String,
        refreshToken: String,
    ) {
        val tokens = TokenPair(accessToken, refreshToken)
        val jwks = authClient.getJwks()
        saveTokens(validateTokens(tokens, jwks))
        authRepository.purchaseToWaitingStatus()
        try {
            refreshSubscriptionData()
        } catch (e: Exception) {
            logcat { "Subs: error when refreshing subscription on v2 sign in" }
        }
    }

    override suspend fun signOut(invalidateTokens: Boolean) {
        if (invalidateTokens) {
            authRepository.getAccessTokenV2()?.run {
                coroutineScope.launch { authClient.tryLogout(accessTokenV2 = jwt) }
            }
        }
        authRepository.clearTokens()
        tokenRefreshWideEvent.onSignOut()
        authRepository.setSubscription(null)
        authRepository.setEntitlements(emptyList())
        authRepository.removeLocalPurchasedAt()
        _isSignedIn.emit(false)
        _subscriptionStatus.emit(UNKNOWN)
        _entitlements.emit(emptyList())
        _entitlementSet.emit(emptySet())
    }

    private suspend fun checkPurchase(
        packageName: String,
        purchaseToken: String,
    ) {
        _currentPurchaseState.emit(CurrentPurchase.InProgress)

        pendingOnboardingEnrollmentIsFreeTrial?.let { isFreeTrial ->
            subscriptionOnboardingExperiments.enroll(isFreeTrial)
            pendingOnboardingEnrollmentIsFreeTrial = null
        }

        val confirmationBody = buildConfirmationBody(packageName, purchaseToken)
        var retryCompleted = false

        retry(
            retryPolicy = RetryPolicy(
                retryCount = 2,
                initialDelay = 500.milliseconds,
                maxDelay = 1500.milliseconds,
                delayIncrementFactor = 2.0,
            ),
        ) {
            try {
                retryCompleted = attemptConfirmPurchase(confirmationBody)
                logcat { "Subs: retry success: $retryCompleted" }
                retryCompleted
            } catch (e: Throwable) {
                logcat { "Subs: error in confirmation retry" }
                false
            }
        }

        if (!retryCompleted) {
            handlePurchaseFailed(CONFIRM_REQUEST_FAILED)
        }
    }

    private suspend fun attemptConfirmPurchase(
        confirmationBody: ConfirmationBody,
    ): Boolean {
        return try {
            val subscription = confirmPurchase(confirmationBody)
            storeConfirmedSubscription(subscription)

            if (subscription.isActive()) {
                val isFreeTrial = subscription.activeOffers.contains(ActiveOfferType.TRIAL)
                val billingFlow = consumePendingBillingFlow()
                val isCancellationUndo = billingFlow == BillingFlowType.CANCELLATION_UNDO
                reportBillingFlowConfirmed(billingFlow, isFreeTrial)
                emitEntitlementsValues()
                _currentPurchaseState.emit(
                    CurrentPurchase.Success(
                        isFreeTrial = isFreeTrial,
                        isPlanSwitch = billingFlow == BillingFlowType.PLAN_SWITCH,
                        isCancellationUndo = isCancellationUndo,
                    ),
                )
                if (!isCancellationUndo) {
                    authRepository.registerLocalPurchasedAt()
                }

                if (isFreeTrial && !isCancellationUndo) {
                    freeTrialConversionWideEvent.onFreeTrialStarted(subscription.productId)
                    if (subscriptionsFeature.value.vpnReminderNotification().isEnabled()) {
                        vpnReminderNotificationScheduler.scheduleVpnReminderNotification()
                    }
                }
            } else {
                handlePurchaseFailed(CONFIRM_NOT_ACTIVE)
            }

            _subscriptionStatus.emit(authRepository.getStatus())
            true
        } catch (e: Exception) {
            logcat { "Subs: failed to confirm purchase $e" }
            false
        }
    }

    private suspend fun confirmPurchase(confirmationBody: ConfirmationBody): Subscription {
        val confirmationResponse = subscriptionsService.confirm(
            confirmationBody = confirmationBody,
        )

        val pendingPlans = try {
            confirmationResponse.subscription.pendingPlans.map {
                PendingPlan(
                    productId = it.productId,
                    billingPeriod = it.billingPeriod,
                    effectiveAt = it.effectiveAt,
                    status = it.status,
                    tier = SubscriptionTier.fromTierString(it.tier),
                )
            }
        } catch (e: Exception) {
            logcat(ERROR) { "Failed to parse pending plans: ${e.asLog()}" }
            emptyList()
        }

        return Subscription(
            productId = confirmationResponse.subscription.productId,
            billingPeriod = confirmationResponse.subscription.billingPeriod,
            startedAt = confirmationResponse.subscription.startedAt,
            expiresOrRenewsAt = confirmationResponse.subscription.expiresOrRenewsAt,
            status = confirmationResponse.subscription.status.toStatus(),
            platform = confirmationResponse.subscription.platform,
            activeOffers = confirmationResponse.subscription.activeOffers.map { it.type.toActiveOfferType() },
            pendingPlans = pendingPlans,
            planCountry = confirmationResponse.subscription.planCountry,
        )
    }

    private suspend fun storeConfirmedSubscription(subscription: Subscription) {
        authRepository.setSubscription(subscription)
        replaceAccessToken()
    }

    private suspend fun storeSyncedSubscription(subscription: Subscription) {
        storeSubscriptionMutex.withLock {
            authRepository.setSubscription(subscription)
            if (subscription.isActive()) activeSyncCount.incrementAndGet()
        }
        replaceAccessToken()
    }

    private suspend fun storeRefreshedSubscriptionUnlessSynced(
        subscription: Subscription,
        activeSyncCountAtStart: Int,
    ): Boolean {
        return storeSubscriptionMutex.withLock {
            val syncedDuringRefresh = activeSyncCount.get() != activeSyncCountAtStart
            if (!syncedDuringRefresh) authRepository.setSubscription(subscription)
            !syncedDuringRefresh
        }
    }

    private suspend fun replaceAccessToken() {
        // existing access token has to be invalidated after the purchase, because it doesn't have up-to-date entitlements
        authRepository.setAccessTokenV2(null)
        refreshAccessToken(force = true)
    }

    override suspend fun syncPurchase(purchaseToken: String): PurchaseSyncResult {
        var result = PurchaseSyncResult.FAILED
        coroutineScope.launch(dispatcherProvider.io()) {
            result = syncPurchaseUnlessRunning(purchaseToken)
        }.join()
        return result
    }

    private suspend fun syncPurchaseUnlessRunning(purchaseToken: String): PurchaseSyncResult {
        if (!purchaseSyncMutex.tryLock()) {
            logcat { "Subs: purchase sync skipped, another one is running" }
            return PurchaseSyncResult.ALREADY_RUNNING
        }
        return try {
            syncPurchaseWithRetries(purchaseToken)
        } finally {
            purchaseSyncMutex.unlock()
        }
    }

    private suspend fun syncPurchaseWithRetries(purchaseToken: String): PurchaseSyncResult {
        var result = PurchaseSyncResult.FAILED
        retry(
            retryPolicy = RetryPolicy(
                retryCount = 2,
                initialDelay = 500.milliseconds,
                maxDelay = 1500.milliseconds,
                delayIncrementFactor = 2.0,
            ),
        ) {
            result = attemptSyncPurchase(purchaseToken)
            result != PurchaseSyncResult.FAILED
        }
        logcat { "Subs: purchase sync finished, result: $result" }
        return result
    }

    private suspend fun attemptSyncPurchase(purchaseToken: String): PurchaseSyncResult {
        return try {
            val accountId = signedInAccountIdOrNull() ?: return PurchaseSyncResult.NOT_THIS_ACCOUNT
            val purchase = latestPurchaseOrNull(purchaseToken) ?: return PurchaseSyncResult.PURCHASE_NOT_FOUND
            if (purchase.accountIdentifiers?.obfuscatedAccountId != accountId) return PurchaseSyncResult.NOT_THIS_ACCOUNT

            val subscription = confirmPurchase(ConfirmationBody(packageName = context.packageName, purchaseToken = purchaseToken))
            if (signedInAccountIdOrNull() != accountId) return PurchaseSyncResult.NOT_THIS_ACCOUNT

            storeSyncedSubscription(subscription)
            emitEntitlementsValues()
            _subscriptionStatus.emit(authRepository.getStatus())
            PurchaseSyncResult.SYNCED
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(ERROR) { "Subs: purchase sync attempt failed: ${e.javaClass.simpleName}" }
            PurchaseSyncResult.FAILED
        }
    }

    private suspend fun signedInAccountIdOrNull(): String? {
        return if (isSignedIn()) authRepository.getAccount()?.externalId else null
    }

    private suspend fun latestPurchaseOrNull(purchaseToken: String): Purchase? {
        val result = playBillingManager.getLatestPurchase().result as? LatestPurchaseResult.Present
        return result?.purchase?.takeIf { purchase -> purchase.purchaseToken == purchaseToken }
    }

    private suspend fun buildConfirmationBody(
        packageName: String,
        purchaseToken: String,
    ): ConfirmationBody {
        val body = ConfirmationBody(packageName = packageName, purchaseToken = purchaseToken)
        if (pendingBillingFlow == BillingFlowType.CANCELLATION_UNDO) return body
        return try {
            body.copy(experiments = buildExperimentsToReport())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(ERROR) { "Subs: failed to build experiment attribution: ${e.asLog()}" }
            body
        }
    }

    private suspend fun buildExperimentsToReport(): List<ExperimentData>? {
        val fromPaywall = experimentsAssigned.experiments
            .ifEmpty { listOfNotNull(experimentsAssigned.legacyExperiment) }

        val assignments = (fromPaywall + getActiveNativeExperiments()).distinctBy { it.name }
        if (assignments.isEmpty()) return null

        return assignments.map {
            ExperimentData(
                experimentName = it.name,
                experimentCohort = it.cohort,
            )
        }
    }

    private suspend fun getActiveNativeExperiments(): List<Experiment> =
        featureTogglesInventory.getAllTogglesForParent(PRIVACY_PRO_FEATURE_NAME)
            .mapNotNull { toggle -> toggle.toExperiment() }
            .sortedBy { it.name }

    private suspend fun Toggle.toExperiment(): Experiment? {
        val cohort = getCohort() ?: return null
        if (!isEnabled()) return null
        return Experiment(
            name = featureName().name,
            cohort = cohort.name,
        )
    }

    private suspend fun handlePurchaseFailed(reason: String) {
        when (consumePendingBillingFlow()) {
            BillingFlowType.PURCHASE -> {
                authRepository.purchaseToWaitingStatus()
                pixelSender.reportPurchaseFailureBackend()
            }
            BillingFlowType.PLAN_SWITCH -> subscriptionSwitchWideEvent.onSwitchConfirmationFailure(reason)
            BillingFlowType.CANCELLATION_UNDO -> subscriptionUndoCancellationWideEvent.onConfirmationFailure(reason)
        }
        _currentPurchaseState.emit(CurrentPurchase.Waiting)
        _subscriptionStatus.emit(authRepository.getStatus())
    }

    private fun consumePendingBillingFlow(): BillingFlowType =
        pendingBillingFlow.also { pendingBillingFlow = BillingFlowType.PURCHASE }

    private suspend fun reportBillingFlowPurchased(billingFlow: BillingFlowType) {
        when (billingFlow) {
            BillingFlowType.PURCHASE -> subscriptionPurchaseWideEvent.onBillingFlowPurchaseSuccess()
            BillingFlowType.PLAN_SWITCH -> subscriptionSwitchWideEvent.onPlayBillingSwitchSuccess()
            BillingFlowType.CANCELLATION_UNDO -> subscriptionUndoCancellationWideEvent.onBillingFlowPurchaseSuccess()
        }
    }

    private suspend fun reportBillingFlowCancelled(billingFlow: BillingFlowType) {
        when (billingFlow) {
            BillingFlowType.PURCHASE -> subscriptionPurchaseWideEvent.onPurchaseCancelledByUser()
            BillingFlowType.PLAN_SWITCH -> subscriptionSwitchWideEvent.onUserCancelled()
            BillingFlowType.CANCELLATION_UNDO -> subscriptionUndoCancellationWideEvent.onUserCancelled()
        }
    }

    private suspend fun reportBillingFlowFailed(
        billingFlow: BillingFlowType,
        error: String,
    ) {
        when (billingFlow) {
            BillingFlowType.PURCHASE -> subscriptionPurchaseWideEvent.onBillingFlowPurchaseFailure(error)
            BillingFlowType.PLAN_SWITCH -> subscriptionSwitchWideEvent.onSwitchFailed(error)
            BillingFlowType.CANCELLATION_UNDO -> subscriptionUndoCancellationWideEvent.onBillingFlowPurchaseFailure(error)
        }
    }

    private suspend fun reportBillingFlowConfirmed(
        billingFlow: BillingFlowType,
        isFreeTrial: Boolean,
    ) {
        when (billingFlow) {
            BillingFlowType.PURCHASE -> {
                pixelSender.reportPurchaseSuccess(isFreeTrial)
                pixelSender.reportSubscriptionActivated()
                subscriptionPurchaseWideEvent.onPurchaseConfirmationSuccess()
            }
            BillingFlowType.PLAN_SWITCH -> {
                pixelSender.reportSubscriptionSwitch()
                subscriptionSwitchWideEvent.onSwitchConfirmationSuccess()
            }
            BillingFlowType.CANCELLATION_UNDO -> subscriptionUndoCancellationWideEvent.onConfirmationSuccess()
        }
    }

    override suspend fun subscriptionStatus(): SubscriptionStatus {
        return if (isSignedIn()) {
            authRepository.getStatus()
        } else {
            UNKNOWN
        }
    }

    override suspend fun getCurrentEntitlements(): Set<Entitlement> = getActiveEntitlements().toSet()

    override suspend fun getFeatures(): Set<String> {
        val subscription = authRepository.getSubscription()

        return if (subscription != null) {
            getEntitlementsForPlan(subscription.productId).map { it.product }.toSet()
        } else {
            emptySet()
        }
    }

    override suspend fun refreshAccessToken(force: Boolean): AccessToken {
        // Moving token refresh to app-scoped coroutine to ensure it's not interrupted by caller cancellation.
        return coroutineScope.async {
            tokenRefreshMutex.withLock {
                try {
                    tokenRefreshWideEvent.onStart(
                        subscriptionStatus = subscriptionStatus(),
                        subscriptionPlatform = authRepository.getSubscription()?.platform,
                        backupTokenState = backupTokenManager.getState(accountExternalId = authRepository.getAccount()?.externalId),
                    )

                    val lockResult = crossProcessLock.acquire(TOKEN_REFRESH_LOCK_KEY)
                    tokenRefreshWideEvent.onCrossProcessLockAcquired(lockResult)

                    val accessToken = try {
                        // A caller waiting on either lock may find the token already rotated by the previous holder.
                        if (!force && isSkipValidAccessTokenRefreshEnabled()) {
                            val storedAccessToken = authRepository.getAccessTokenV2()
                            if (storedAccessToken != null && isAccessTokenUsable(storedAccessToken)) {
                                tokenRefreshWideEvent.onSkipped()
                                return@withLock storedAccessToken
                            }
                        }

                        doRefreshAccessToken()
                    } finally {
                        lockResult.getOrNull()?.let { lockHandle ->
                            withContext(dispatcherProvider.io()) { lockHandle.close() }
                        }
                    }

                    tokenRefreshWideEvent.onSuccess()
                    accessToken
                } catch (e: Exception) {
                    tokenRefreshWideEvent.onFailure(e)
                    throw e
                }
            }
        }.await()
    }

    private suspend fun isSkipValidAccessTokenRefreshEnabled(): Boolean = withContext(dispatcherProvider.io()) {
        subscriptionsFeature.value.skipValidAccessTokenRefresh().isEnabled()
    }

    private suspend fun doRefreshAccessToken(): AccessToken {
        val refreshToken = authRepository.getRefreshTokenV2() ?: run {
            tokenRefreshWideEvent.onTokenReadFailed()
            throw TokenStoreException("Refresh token could not be read")
        }
        tokenRefreshWideEvent.onTokenRead()
        var spentRefreshToken: RefreshToken? = refreshToken
        var recoveredWithBackup = false

        /*
            Get jwks before refreshing the token, just in case getting jwks fails. We don't want to end up in a situation where
            a new token has been fetched (potentially invalidating the old one), but we can't validate and store it.
         */
        val jwks = authClient.getJwks()
        tokenRefreshWideEvent.onJwksFetched()

        val newTokens = try {
            val tokens = authClient.getTokens(refreshToken.jwt)
            tokenRefreshWideEvent.onTokensFetched()
            validateTokens(
                tokens = tokens,
                jwks = jwks,
                onAccessTokenInvalid = tokenRefreshWideEvent::onAccessTokenValidationFailed,
                onRefreshTokenInvalid = tokenRefreshWideEvent::onRefreshTokenValidationFailed,
            ).also { tokenRefreshWideEvent.onTokensValidated() }
        } catch (e: HttpException) {
            spentRefreshToken = null
            val parsedError = parseError(e)
                ?.also { tokenRefreshWideEvent.onBackendErrorResponse(backendErrorResponse = it.error, backendErrorCode = it.errorCode) }
            val backendErrorResponse = parsedError?.error

            if (e.code() == 400) {
                if (backendErrorResponse == "unknown_account") {
                    /*
                    Refresh token appears to be valid, but the related account doesn't exist in BE.
                    After the subscription expires, BE eventually deletes the account, so this is expected.
                     */
                    tokenRefreshWideEvent.onUnknownAccountError()
                    signOut(invalidateTokens = false)
                    throw e
                }

                // refresh token is invalid / expired -> try to get a new pair of tokens using store login
                pixelSender.reportAuthV2InvalidRefreshTokenDetected()
                val account = checkNotNull(authRepository.getAccount()) { "Missing account info when refreshing access token" }

                val backupRecovery = recoverWithBackupToken(accountExternalId = account.externalId, refreshException = e)
                if (backupRecovery != null) {
                    spentRefreshToken = backupRecovery.spentBackupRefreshToken
                    recoveredWithBackup = true
                    backupRecovery.tokens
                } else {
                    recoverWithStoreLogin(accountExternalId = account.externalId, refreshException = e)
                }
            } else {
                throw e
            }
        }

        try {
            saveTokens(tokens = newTokens, deleteBackup = recoveredWithBackup)
        } catch (e: TokenStoreException) {
            tokenRefreshWideEvent.onTokenSaveFailed()
            throw e
        }
        tokenRefreshWideEvent.onTokensSaved()
        if (spentRefreshToken != null) {
            backupTokenManager.mintIfNeeded(spentRefreshToken = spentRefreshToken, accountExternalId = newTokens.accessTokenClaims.accountExternalId)
        }
        return AccessToken(newTokens.accessToken, newTokens.accessTokenClaims.expiresAt)
    }

    private suspend fun recoverWithBackupToken(
        accountExternalId: String,
        refreshException: HttpException,
    ): BackupRecoveryResult.Recovered? {
        val result = backupTokenManager.recover(accountExternalId)
        tokenRefreshWideEvent.onBackupRecovery(result)
        if (result is BackupRecoveryResult.Failure.NetworkError) throw refreshException
        if (result !is BackupRecoveryResult.Recovered) return null
        pixelSender.reportAuthV2InvalidRefreshTokenRecovered()
        return result
    }

    private suspend fun recoverWithStoreLogin(
        accountExternalId: String,
        refreshException: HttpException,
    ): ValidatedTokenPair {
        val storeLoginAttempt = storeLogin(accountExternalId)
        return when (val storeLoginResult = storeLoginAttempt.result) {
            is StoreLoginResult.Success -> {
                tokenRefreshWideEvent.onPlayLoginSuccess(billingConnect = storeLoginAttempt.billingConnect)
                pixelSender.reportAuthV2InvalidRefreshTokenRecovered()
                storeLoginResult.tokens
            }

            StoreLoginResult.Failure.AccountExternalIdMismatch,
            StoreLoginResult.Failure.AuthenticationError,
            StoreLoginResult.Failure.NoActivePurchase,
            -> {
                tokenRefreshWideEvent.onPlayLoginFailure(
                    signedOut = true,
                    refreshException = refreshException,
                    loginError = storeLoginResult.javaClass.simpleName,
                    billingConnect = storeLoginAttempt.billingConnect,
                )
                pixelSender.reportAuthV2InvalidRefreshTokenSignedOut()
                signOut(invalidateTokens = false)
                throw refreshException
            }

            is StoreLoginResult.Failure.TokenValidationFailed,
            is StoreLoginResult.Failure.PurchaseInfoNotAvailable,
            is StoreLoginResult.Failure.UnknownError,
            -> {
                val loginError = when (storeLoginResult) {
                    is StoreLoginResult.Failure.PurchaseInfoNotAvailable ->
                        "${storeLoginResult.javaClass.simpleName} - ${storeLoginResult.cause}"
                    else -> storeLoginResult.javaClass.simpleName
                }
                tokenRefreshWideEvent.onPlayLoginFailure(
                    signedOut = false,
                    refreshException = refreshException,
                    loginError = loginError,
                    billingConnect = storeLoginAttempt.billingConnect,
                )
                throw refreshException
            }
        }
    }

    override suspend fun refreshSubscriptionData() {
        val activeSyncCountAtStart = activeSyncCount.get()
        val subscription = subscriptionsService.subscription()

        val oldSubscription =
            try {
                authRepository.getSubscription()
            } catch (_: Exception) {
                null
            }

        // Convert full pendingPlans array to domain models
        val pendingPlans = try {
            subscription.pendingPlans.map {
                PendingPlan(
                    productId = it.productId,
                    billingPeriod = it.billingPeriod,
                    effectiveAt = it.effectiveAt,
                    status = it.status,
                    tier = SubscriptionTier.fromTierString(it.tier),
                )
            }
        } catch (e: Exception) {
            logcat(ERROR) { "Failed to parse pending plans: ${e.asLog()}" }
            emptyList()
        }

        val isStored = storeRefreshedSubscriptionUnlessSynced(
            subscription = Subscription(
                productId = subscription.productId,
                billingPeriod = subscription.billingPeriod,
                startedAt = subscription.startedAt,
                expiresOrRenewsAt = subscription.expiresOrRenewsAt,
                status = subscription.status.toStatus(),
                platform = subscription.platform,
                activeOffers = subscription.activeOffers.map { it.type.toActiveOfferType() },
                pendingPlans = pendingPlans,
                planCountry = subscription.planCountry,
            ),
            activeSyncCountAtStart = activeSyncCountAtStart,
        )
        if (!isStored) {
            logcat { "Subs: refresh discarded, a purchase sync finished first" }
            return
        }

        val newStatus = subscription.status.toStatus()
        val isSubscriptionActive = newStatus.isActive()
        val wasFreeTrial = oldSubscription?.activeOffers?.contains(ActiveOfferType.TRIAL) == true
        val isFreeTrial = subscription.activeOffers.any { it.type.toActiveOfferType() == ActiveOfferType.TRIAL }

        val pendingPlanIds = pendingPlans.map { it.productId }
        val planChanged = oldSubscription != null &&
            (oldSubscription.productId != subscription.productId || oldSubscription.pendingPlans.map { it.productId } != pendingPlanIds)

        subscriptionPurchaseWideEvent.onSubscriptionUpdated(oldStatus = oldSubscription?.status, newStatus = newStatus)
        subscriptionSwitchWideEvent.onSubscriptionUpdated(
            oldStatus = oldSubscription?.status,
            newStatus = newStatus,
            planChanged = planChanged,
        )
        subscriptionUndoCancellationWideEvent.onSubscriptionUpdated(oldStatus = oldSubscription?.status, newStatus = newStatus)
        freeTrialConversionWideEvent.onSubscriptionRefreshed(
            wasFreeTrial = wasFreeTrial,
            isFreeTrial = isFreeTrial,
            isSubscriptionActive = isSubscriptionActive,
        )

        _subscriptionStatus.emit(newStatus)
    }

    private suspend fun validateTokens(
        tokens: TokenPair,
        jwks: String,
        onAccessTokenInvalid: suspend (TokenValidationFailureReason) -> Unit = {},
        onRefreshTokenInvalid: suspend (TokenValidationFailureReason) -> Unit = {},
    ): ValidatedTokenPair {
        val accessTokenClaims = try {
            authJwtValidator.validateAccessToken(tokens.accessToken, jwks)
        } catch (e: Exception) {
            pixelSender.reportAuthV2TokenValidationError()
            if (e is TokenValidationException) onAccessTokenInvalid(e.reason)
            throw e
        }

        val refreshTokenClaims = try {
            authJwtValidator.validateRefreshToken(tokens.refreshToken, jwks)
        } catch (e: Exception) {
            pixelSender.reportAuthV2TokenValidationError()
            if (e is TokenValidationException) onRefreshTokenInvalid(e.reason)
            throw e
        }

        return ValidatedTokenPair(
            accessToken = tokens.accessToken,
            accessTokenClaims = accessTokenClaims,
            refreshToken = tokens.refreshToken,
            refreshTokenClaims = refreshTokenClaims,
        )
    }

    private suspend fun saveTokens(
        tokens: ValidatedTokenPair,
        deleteBackup: Boolean = false,
    ) = with(tokens) {
        try {
            backupTokenManager.deleteIfAccountChanged(newAccountExternalId = accessTokenClaims.accountExternalId)
            val saved = try {
                authRepository.saveTokensV2(
                    accessToken = AccessToken(accessToken, accessTokenClaims.expiresAt),
                    refreshToken = RefreshToken(refreshToken, refreshTokenClaims.expiresAt),
                    entitlements = accessTokenClaims.entitlements,
                    account = Account(email = accessTokenClaims.email, externalId = accessTokenClaims.accountExternalId),
                    deleteBackupRefreshToken = deleteBackup,
                )
            } catch (e: Exception) {
                throw TokenStoreException("Token pair write failed", e)
            }
            if (!saved) throw TokenStoreException("Token pair commit returned false")
            backgroundTokenRefresh.schedule()
        } catch (e: Exception) {
            pixelSender.reportAuthV2TokenStoreError()
            throw e
        }
    }

    private fun extractError(e: Exception): String {
        return if (e is HttpException) {
            parseError(e)?.error ?: "An error happened"
        } else {
            e.message ?: "An error happened"
        }
    }

    private suspend fun storeLogin(accountExternalId: String? = null): StoreLoginAttempt {
        val latestPurchase = try {
            playBillingManager.getLatestPurchase()
        } catch (_: Exception) {
            return StoreLoginAttempt(result = StoreLoginResult.Failure.UnknownError, billingConnect = null)
        }
        return StoreLoginAttempt(
            result = loginWithPurchase(latestPurchase = latestPurchase.result, accountExternalId = accountExternalId),
            billingConnect = latestPurchase.billingConnect,
        )
    }

    private suspend fun loginWithPurchase(
        latestPurchase: LatestPurchaseResult,
        accountExternalId: String?,
    ): StoreLoginResult {
        return try {
            val signedPurchase = when (latestPurchase) {
                is LatestPurchaseResult.Present -> SignedPurchase(latestPurchase.purchase.signature, latestPurchase.purchase.originalJson)
                LatestPurchaseResult.Absent -> return StoreLoginResult.Failure.NoActivePurchase
                is LatestPurchaseResult.Unknown -> return StoreLoginResult.Failure.PurchaseInfoNotAvailable(cause = latestPurchase.cause)
            }

            val codeVerifier = pkceGenerator.generateCodeVerifier()
            val codeChallenge = pkceGenerator.generateCodeChallenge(codeVerifier)
            val jwks = authClient.getJwks()
            val sessionId = authClient.authorize(codeChallenge)
            val authorizationCode = authClient.storeLogin(sessionId, signedPurchase.signature, signedPurchase.originalJson)
            val tokens = authClient.getTokens(sessionId, authorizationCode, codeVerifier)
            val validatedTokens = try {
                validateTokens(tokens, jwks)
            } catch (_: Exception) {
                return StoreLoginResult.Failure.TokenValidationFailed
            }

            if (accountExternalId != null && accountExternalId != validatedTokens.accessTokenClaims.accountExternalId) {
                return StoreLoginResult.Failure.AccountExternalIdMismatch
            }

            StoreLoginResult.Success(validatedTokens)
        } catch (e: Exception) {
            if (e is HttpException && e.code() == 400) {
                StoreLoginResult.Failure.AuthenticationError
            } else {
                StoreLoginResult.Failure.UnknownError
            }
        }
    }

    override suspend fun recoverSubscriptionFromStore(externalId: String?): RecoverSubscriptionResult {
        require(externalId == null) { "Use storeLogin() directly to re-authenticate using existing externalId" }
        return try {
            when (val storeLoginResult = storeLogin().result) {
                is StoreLoginResult.Success -> {
                    saveTokens(storeLoginResult.tokens)
                    refreshSubscriptionData()
                    val subscription = getSubscription()
                    if (subscription?.isActive() == true) {
                        RecoverSubscriptionResult.Success(subscription)
                    } else {
                        RecoverSubscriptionResult.Failure(SUBSCRIPTION_NOT_FOUND_ERROR)
                    }
                }

                is StoreLoginResult.Failure -> when (storeLoginResult) {
                    StoreLoginResult.Failure.NoActivePurchase -> {
                        pixelSender.reportRecoverSubscriptionNoActivePurchase()
                        RecoverSubscriptionResult.Failure(SUBSCRIPTION_NOT_FOUND_ERROR)
                    }
                    is StoreLoginResult.Failure.PurchaseInfoNotAvailable ->
                        RecoverSubscriptionResult.Failure(message = "Store login error: PurchaseInfoNotAvailable: ${storeLoginResult.cause}")
                    else -> RecoverSubscriptionResult.Failure(message = "Store login error: ${storeLoginResult.javaClass.simpleName}")
                }
            }
        } catch (e: Exception) {
            logcat { "Subs: Exception!" }
            RecoverSubscriptionResult.Failure(extractError(e))
        }
    }

    sealed class RecoverSubscriptionResult {
        data class Success(val subscription: Subscription) : RecoverSubscriptionResult()
        data class Failure(val message: String) : RecoverSubscriptionResult()
    }

    private suspend fun recoverSubscriptionFromStoreOnPurchaseAttempt() {
        subscriptionRestoreWideEvent.onGooglePlayRestoreFlowStartedOnPurchaseAttempt()
        when (val result = recoverSubscriptionFromStore()) {
            is RecoverSubscriptionResult.Success -> {
                logcat {
                    "Recovering: Recovered subscription from store on purchase attempt: ${result.subscription}"
                }
                subscriptionRestoreWideEvent.onGooglePlayRestoreSuccess()
            }
            is RecoverSubscriptionResult.Failure -> {
                logcat {
                    "Recovering: Failed to recover subscription from store on purchase attempt: ${result.message}"
                }
                subscriptionRestoreWideEvent.onGooglePlayRestoreFailure(error = result.message)
            }
        }
    }

    private suspend fun activePlanIds(): List<String> =
        buildList {
            addAll(listOf(YEARLY_PLAN_US, MONTHLY_PLAN_US, YEARLY_PLAN_ROW, MONTHLY_PLAN_ROW))
            if (subscriptionsFeature.value.allowProTierPurchase().isEnabled()) {
                addAll(LIST_OF_PRO_PLANS)
            }
        }

    override suspend fun getSubscriptionOffer(): List<SubscriptionOffer> =
        playBillingManager.products
            .filter {
                if (subscriptionsFeature.value.allowProTierPurchase().isEnabled()) {
                    it.productId == BASIC_SUBSCRIPTION || it.productId == ADVANCED_SUBSCRIPTION
                } else {
                    it.productId == BASIC_SUBSCRIPTION
                }
            }
            .flatMap {
                logcat {
                    "Subs: Found product ${it.productId} with ${it.subscriptionOfferDetails?.map { Pair(it.basePlanId, it.offerId) }} offers"
                }
                it.subscriptionOfferDetails.orEmpty()
            }
            .filter {
                activePlanIds().contains(it.basePlanId)
            }
            .let { availablePlans ->
                availablePlans.map { offer ->
                    val pricingPhases = offer.pricingPhases.pricingPhaseList.map { phase ->
                        PricingPhase(
                            priceAmount = BigDecimal.valueOf(phase.priceAmountMicros, 6),
                            priceCurrency = Currency.getInstance(phase.priceCurrencyCode),
                            formattedPrice = phase.formattedPrice,
                            billingPeriod = phase.billingPeriod,
                        )
                    }

                    val entitlements = getEntitlementsForPlan(offer.basePlanId)

                    if (entitlements.isEmpty()) return@let emptyList()

                    SubscriptionOffer(
                        planId = offer.basePlanId,
                        tier = SubscriptionTier.fromPlanId(offer.basePlanId).value,
                        pricingPhases = pricingPhases,
                        offerId = offer.offerId,
                        entitlements = entitlements,
                    )
                }.also {
                    logcat {
                        "Subs: Subscription offers after mapping: $it"
                    }
                }
            }

    /**
     * Returns entitlements for a plan, working seamlessly regardless of flag state.
     * When tierMessagingEnabled is ON: Uses actual entitlements from V2 API, with fallback to legacy.
     * When tierMessagingEnabled is OFF: Converts legacy features to entitlements with default tier "plus".
     */
    private suspend fun getEntitlementsForPlan(planId: String): Set<Entitlement> {
        if (subscriptionsFeature.value.tierMessagingEnabled().isEnabled()) {
            val v2Entitlements = authRepository.getFeaturesV2(planId)
            if (v2Entitlements.isNotEmpty()) {
                return v2Entitlements
            }
            // Fallback to legacy features for smooth runtime flag transitions
        }
        logcat {
            "Subs: getEntitlementsForPlan fallback to legacy features for planId: $planId"
        }
        return authRepository.getFeatures(planId).map { feature ->
            Entitlement(name = "plus", product = feature) // Temporary name placeholder until we have support multiple tiers
        }.toSet()
    }

    override suspend fun purchase(
        activity: Activity,
        planId: String,
        offerId: String?,
        experiments: PurchaseExperiments,
        origin: String?,
    ) {
        try {
            _currentPurchaseState.emit(CurrentPurchase.PreFlowInProgress)

            pendingBillingFlow = BillingFlowType.PURCHASE
            pendingOnboardingEnrollmentIsFreeTrial = offerId in SubscriptionsConstants.LIST_OF_FREE_TRIAL_OFFERS

            subscriptionPurchaseWideEvent.onPurchaseFlowStarted(
                subscriptionIdentifier = offerId ?: planId,
                freeTrialEligible = isFreeTrialEligible(),
                origin = origin,
            )

            // refresh any existing account / subscription data
            if (isSignedIn()) {
                try {
                    refreshSubscriptionData()
                } catch (e: HttpException) {
                    when (e.code()) {
                        // expected if this is a first ever purchase using this account - ignore
                        400, 404 -> {}
                        // access token was rejected even though it's not expired - can happen if the account was removed from BE
                        401 -> signOut(invalidateTokens = false)
                        else -> {
                            subscriptionPurchaseWideEvent.onSubscriptionRefreshFailure(e)
                            throw e
                        }
                    }
                } catch (e: Exception) {
                    subscriptionPurchaseWideEvent.onSubscriptionRefreshFailure(e)
                    throw e
                }
            }

            subscriptionPurchaseWideEvent.onSubscriptionRefreshSuccess()

            if (!isSignedIn()) {
                recoverSubscriptionFromStoreOnPurchaseAttempt()
            } else {
                authRepository.getSubscription()?.run {
                    if (status.isExpired() && platform == "google") {
                        // re-authenticate in case previous subscription was bought using different google account
                        val accountId = authRepository.getAccount()?.externalId
                        recoverSubscriptionFromStoreOnPurchaseAttempt()
                        removeExpiredSubscriptionOnCancelledPurchase =
                            accountId != null && accountId != authRepository.getAccount()?.externalId
                    }
                }
            }

            val subscription = authRepository.getSubscription()

            if (subscription?.isActive() == true) {
                logcat {
                    "Recovering: User already has an active subscription: $subscription"
                }
                pixelSender.reportSubscriptionActivated()
                pixelSender.reportRestoreAfterPurchaseAttemptSuccess()
                _currentPurchaseState.emit(CurrentPurchase.Recovered)
                subscriptionPurchaseWideEvent.onExistingSubscriptionRestored()
                return
            }

            if (subscription == null && !isSignedIn()) {
                createAccount()
            }

            experimentsAssigned = experiments

            logcat { "Subs: external id is ${authRepository.getAccount()!!.externalId}" }
            _currentPurchaseState.emit(CurrentPurchase.PreFlowFinished)
            playBillingManager.launchBillingFlow(
                activity = activity,
                planId = planId,
                externalId = authRepository.getAccount()!!.externalId,
                offerId = offerId,
            )
        } catch (e: Exception) {
            val error = extractError(e)
            logcat(ERROR) { "Subs: $error" }
            pixelSender.reportPurchaseFailureOther(SubscriptionFailureErrorType.PURCHASE_EXCEPTION.name, error)
            _currentPurchaseState.emit(CurrentPurchase.Failure(error))
            subscriptionPurchaseWideEvent.onPurchaseFailed(error)
        }
    }

    override suspend fun getAccessToken(): AccessTokenResult {
        return if (isSignedIn()) {
            try {
                AccessTokenResult.Success(getValidAccessToken())
            } catch (e: Exception) {
                AccessTokenResult.Failure("Token not found")
            }
        } else {
            AccessTokenResult.Failure("Token not found")
        }
    }

    private suspend fun getValidAccessToken(): String {
        check(isSignedIn())

        if (!isSignedInV2() && isSignedInV1()) {
            migrateToAuthV2()
        }

        val accessToken = authRepository.getAccessTokenV2()
            ?.takeIf { isAccessTokenUsable(it) }

        return if (accessToken != null) {
            accessToken.jwt
        } else {
            refreshAccessToken().jwt
        }
    }

    private suspend fun migrateToAuthV2() {
        try {
            val accessTokenV1 = checkNotNull(authRepository.getAccessToken())
            val codeVerifier = pkceGenerator.generateCodeVerifier()
            val codeChallenge = pkceGenerator.generateCodeChallenge(codeVerifier)
            val jwks = authClient.getJwks()
            val sessionId = authClient.authorize(codeChallenge)
            val authorizationCode = authClient.exchangeV1AccessToken(accessTokenV1, sessionId)
            val tokens = authClient.getTokens(sessionId, authorizationCode, codeVerifier)
            saveTokens(validateTokens(tokens, jwks))
            authRepository.setAccessToken(null)
            authRepository.setAuthToken(null)
            pixelSender.reportAuthV2MigrationSuccess()
        } catch (e: HttpException) {
            if (e.code() == 400 && parseError(e)?.error == "invalid_token") {
                // After the account is removed from the backend, the user is automatically signed out of the app.
                // This is a rare edge case where migration is triggered between these two events.
                pixelSender.reportAuthV2MigrationFailureInvalidToken()
                signOut()
            } else {
                pixelSender.reportAuthV2MigrationFailureOther()
            }
            throw e
        } catch (e: Exception) {
            if (e is IOException) {
                pixelSender.reportAuthV2MigrationFailureIo()
            } else {
                pixelSender.reportAuthV2MigrationFailureOther()
            }
            throw e
        }
    }

    private fun isAccessTokenUsable(accessToken: AccessToken): Boolean {
        val currentTime = Instant.ofEpochMilli(timeProvider.currentTimeMillis())
        return accessToken.expiresAt > currentTime + Duration.ofMinutes(1)
    }

    private suspend fun createAccount() {
        try {
            subscriptionPurchaseWideEvent.onAccountCreationStarted()
            val codeVerifier = pkceGenerator.generateCodeVerifier()
            val codeChallenge = pkceGenerator.generateCodeChallenge(codeVerifier)
            val jwks = authClient.getJwks()
            val sessionId = authClient.authorize(codeChallenge)
            val authorizationCode = authClient.createAccount(sessionId)
            val tokens = authClient.getTokens(sessionId, authorizationCode, codeVerifier)
            saveTokens(validateTokens(tokens, jwks))
            subscriptionPurchaseWideEvent.onAccountCreationSuccess()
        } catch (e: Exception) {
            subscriptionPurchaseWideEvent.onAccountCreationFailure(e)
            when (e) {
                is JsonDataException, is JsonEncodingException, is HttpException -> {
                    pixelSender.reportPurchaseFailureAccountCreation()
                }
            }
            throw e
        }
    }

    private fun parseError(e: HttpException): ParsedResponseError? {
        val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull().orEmpty()
        // Parsed separately so an unexpected error_code can't prevent reading error, which drives sign-out and recovery.
        val error = runCatching { adapter.fromJson(body)?.error }.getOrNull()
        val errorCode = runCatching { errorCodeAdapter.fromJson(body)?.errorCode }.getOrNull()
        return if (error != null || errorCode != null) ParsedResponseError(error, errorCode) else null
    }

    private data class ParsedResponseError(val error: String?, val errorCode: Int?)

    private data class SignedPurchase(val signature: String, val originalJson: String)

    private data class StoreLoginAttempt(val result: StoreLoginResult, val billingConnect: BillingConnect?)

    private sealed class StoreLoginResult {
        data class Success(val tokens: ValidatedTokenPair) : StoreLoginResult()
        sealed class Failure : StoreLoginResult() {
            data object NoActivePurchase : Failure()
            data class PurchaseInfoNotAvailable(val cause: String) : Failure()
            data object AccountExternalIdMismatch : Failure()
            data object AuthenticationError : Failure()
            data object TokenValidationFailed : Failure()
            data object UnknownError : Failure()
        }
    }

    companion object {
        const val SUBSCRIPTION_NOT_FOUND_ERROR = "SubscriptionNotFound"
        private const val TOKEN_REFRESH_LOCK_KEY = "auth_token_refresh"
        private const val CONFIRM_REQUEST_FAILED = "confirm_request_failed"
        private const val CONFIRM_NOT_ACTIVE = "confirm_not_active"
    }
}

sealed class AccessTokenResult {
    data class Success(val accessToken: String) : AccessTokenResult()
    data class Failure(val message: String) : AccessTokenResult()
}

fun String.toStatus(): SubscriptionStatus {
    return when (this) {
        "Auto-Renewable" -> AUTO_RENEWABLE
        "Not Auto-Renewable" -> NOT_AUTO_RENEWABLE
        "Grace Period" -> GRACE_PERIOD
        "Inactive" -> INACTIVE
        "Expired" -> EXPIRED
        "Waiting" -> WAITING
        else -> UNKNOWN
    }
}

fun String.toActiveOfferType(): ActiveOfferType {
    return when (this) {
        "Trial" -> ActiveOfferType.TRIAL
        else -> ActiveOfferType.UNKNOWN
    }
}

sealed class CurrentPurchase {
    data object PreFlowInProgress : CurrentPurchase()
    data object PreFlowFinished : CurrentPurchase()
    data object InProgress : CurrentPurchase()
    data class Success(
        val isFreeTrial: Boolean,
        val isPlanSwitch: Boolean = false,
        val isCancellationUndo: Boolean = false,
    ) : CurrentPurchase()
    data object Waiting : CurrentPurchase()
    data object Recovered : CurrentPurchase()
    data object Canceled : CurrentPurchase()
    data class Failure(val message: String) : CurrentPurchase()
}

data class SubscriptionOffer(
    val planId: String,
    val offerId: String?,
    val tier: String,
    val pricingPhases: List<PricingPhase>,
    val entitlements: Set<Entitlement>,
) {
    /**
     * Returns the set of feature/product names from entitlements.
     * Provided for backward compatibility with code that used the legacy features set.
     */
    val features: Set<String> get() = entitlements.map { it.product }.toSet()
}

data class PricingPhase(
    val priceAmount: BigDecimal,
    val priceCurrency: Currency,
    val formattedPrice: String,
    val billingPeriod: String,
) {
    internal fun getBillingPeriodInDays(): Int? {
        return try {
            val period = Period.parse(billingPeriod)
            return period.days + period.months * 30 + period.years * 365
        } catch (e: DateTimeParseException) {
            logcat { "Subs: Failed to parse billing period \"$billingPeriod\": ${e.asLog()}" }
            null
        }
    }
}

data class ValidatedTokenPair(
    val accessToken: String,
    val accessTokenClaims: AccessTokenClaims,
    val refreshToken: String,
    val refreshTokenClaims: RefreshTokenClaims,
)

data class Experiment(
    val name: String,
    val cohort: String,
)

data class PurchaseExperiments(
    val experiments: List<Experiment> = emptyList(),
    val legacyExperiment: Experiment? = null,
)
