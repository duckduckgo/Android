/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.subscriptions.impl.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.InAppMessageParams
import com.android.billingclient.api.InAppMessageParams.InAppMessageCategoryId
import com.android.billingclient.api.InAppMessageResult
import com.android.billingclient.api.InAppMessageResult.InAppMessageResponseCode
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.Purchase.PurchaseState
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryProductDetailsParams.Product
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.subscriptions.impl.billing.BillingError.BILLING_CRASH_ERROR
import com.duckduckgo.subscriptions.impl.billing.BillingInitResult.Failure
import com.duckduckgo.subscriptions.impl.billing.BillingInitResult.Success
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import java.lang.IllegalArgumentException
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class RealBillingClientAdapter @Inject constructor(
    private val context: Context,
    private val coroutineDispatchers: DispatcherProvider,
) : BillingClientAdapter {

    private var billingClient: BillingClient? = null

    override val ready: Boolean
        get() = billingClient?.isReady == true

    override suspend fun connect(
        purchasesListener: (PurchasesUpdateResult) -> Unit,
        disconnectionListener: () -> Unit,
    ): BillingInitResult {
        reset()
        billingClient = BillingClient.newBuilder(context)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build(),
            )
            .setListener { billingResult, purchases ->
                val purchasesUpdateResult = mapToPurchasesUpdateResult(billingResult, purchases)
                purchasesListener.invoke(purchasesUpdateResult)
            }
            .build()

        return suspendCoroutine { continuation ->
            try {
                billingClient?.startConnection(
                    object : BillingClientStateListener {
                        override fun onBillingServiceDisconnected() {
                            disconnectionListener.invoke()
                        }

                        override fun onBillingSetupFinished(p0: BillingResult) {
                            val result = when (p0.responseCode) {
                                BillingResponseCode.OK -> Success
                                else -> Failure(billingError = p0.responseCode.toBillingError())
                            }

                            try {
                                continuation.resume(result)
                            } catch (e: IllegalStateException) {
                                logcat(priority = WARN) { "onBillingSetupFinished() invoked more than once" }
                            }
                        }
                    },
                )
            } catch (e: SecurityException) {
                logcat(priority = WARN) { "Exception when starting a connection to billing, ignoring" }
                continuation.resume(Failure(BILLING_CRASH_ERROR))
            }
        }
    }

    override suspend fun getSubscriptions(productIds: List<String>): SubscriptionsResult {
        try {
            val client = billingClient
            if (client == null || !client.isReady) return SubscriptionsResult.Failure()

            val queryParams = QueryProductDetailsParams.newBuilder()
                .setProductList(
                    productIds.map { productId ->
                        Product.newBuilder()
                            .setProductId(productId)
                            .setProductType(ProductType.SUBS)
                            .build()
                    },
                )
                .build()

            val (billingResult, productDetails) = client.queryProductDetails(queryParams)

            return when (billingResult.responseCode) {
                BillingResponseCode.OK -> SubscriptionsResult.Success(productDetails.orEmpty())
                else -> SubscriptionsResult.Failure(billingResult.responseCode.toBillingError(), billingResult.debugMessage)
            }
        } catch (t: Throwable) {
            logcat { "Error getting subscriptions: ${t.asLog()}" }
            return SubscriptionsResult.Failure(billingError = BILLING_CRASH_ERROR)
        }
    }

    override suspend fun queryPurchases(includeSuspended: Boolean): QueryPurchasesResult {
        val client = billingClient
        if (client == null || !client.isReady) {
            return QueryPurchasesResult.Failure(
                billingError = BillingError.SERVICE_DISCONNECTED,
                debugMessage = "BillingClient is not ready",
            )
        }

        return try {
            val queryParams = QueryPurchasesParams.newBuilder()
                .setProductType(ProductType.SUBS)
                .includeSuspendedSubscriptions(includeSuspended)
                .build()

            val (billingResult, purchases) = client.queryPurchasesAsync(queryParams)

            when (billingResult.responseCode) {
                BillingResponseCode.OK -> {
                    QueryPurchasesResult.Success(purchases = purchases)
                }
                else -> {
                    val billingError = billingResult.responseCode.toBillingError()
                    QueryPurchasesResult.Failure(
                        billingError = billingError,
                        debugMessage = billingResult.debugMessage,
                    )
                }
            }
        } catch (e: Exception) {
            logcat(WARN) { "Error querying purchases: ${e.asLog()}" }
            QueryPurchasesResult.Failure(
                billingError = BILLING_CRASH_ERROR,
                debugMessage = e.message,
            )
        }
    }

    override suspend fun launchBillingFlow(
        activity: Activity,
        productDetails: ProductDetails,
        offerToken: String,
        externalId: String,
    ): LaunchBillingFlowResult {
        val client = billingClient
        if (client == null || !client.isReady) return LaunchBillingFlowResult.Failure(error = BillingError.SERVICE_DISCONNECTED)

        val billingFlowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(productDetails)
                        .setOfferToken(offerToken)
                        .build(),
                ),
            )
            .setObfuscatedAccountId(externalId)
            .setObfuscatedProfileId(externalId)
            .build()

        val result = withContext(coroutineDispatchers.main()) {
            client.launchBillingFlow(activity, billingFlowParams)
        }

        return when (result.responseCode) {
            BillingResponseCode.OK -> LaunchBillingFlowResult.Success
            else -> LaunchBillingFlowResult.Failure(result.responseCode.toBillingError())
        }
    }

    override suspend fun launchSubscriptionUpdate(
        activity: Activity,
        productDetails: ProductDetails,
        offerToken: String,
        externalId: String,
        oldPurchaseToken: String,
        replacementMode: SubscriptionReplacementMode,
    ): LaunchBillingFlowResult {
        val client = billingClient
        if (client == null || !client.isReady) return LaunchBillingFlowResult.Failure(BillingError.SERVICE_DISCONNECTED)

        val subscriptionUpdateParams = BillingFlowParams.SubscriptionUpdateParams.newBuilder()
            .setOldPurchaseToken(oldPurchaseToken)
            .setSubscriptionReplacementMode(replacementMode.value)
            .build()

        val billingFlowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(productDetails)
                        .setOfferToken(offerToken)
                        .build(),
                ),
            )
            .setObfuscatedAccountId(externalId)
            .setObfuscatedProfileId(externalId)
            .setSubscriptionUpdateParams(subscriptionUpdateParams)
            .build()

        val result = withContext(coroutineDispatchers.main()) {
            client.launchBillingFlow(activity, billingFlowParams)
        }

        return when (result.responseCode) {
            BillingResponseCode.OK -> LaunchBillingFlowResult.Success
            else -> {
                logcat(priority = ERROR) {
                    "Failed to launch subscription update flow: ${result.responseCode} ${result.debugMessage}"
                }
                LaunchBillingFlowResult.Failure(error = result.responseCode.toBillingError())
            }
        }
    }

    override suspend fun showInAppMessages(
        activity: Activity,
        onResponse: (InAppMessageResponse) -> Unit,
    ): ShowInAppMessagesResult {
        val client = billingClient
        if (client == null || !client.isReady) return ShowInAppMessagesResult.Failure(billingError = BillingError.SERVICE_DISCONNECTED)

        val inAppMessageParams = InAppMessageParams.newBuilder()
            .addInAppMessageCategoryToShow(InAppMessageCategoryId.TRANSACTIONAL)
            .build()

        return withContext(coroutineDispatchers.main()) {
            try {
                val result = client.showInAppMessages(activity, inAppMessageParams) { response -> onResponse(response.toInAppMessageResponse()) }
                when (result.responseCode) {
                    BillingResponseCode.OK -> ShowInAppMessagesResult.Requested
                    else -> ShowInAppMessagesResult.Failure(billingError = result.responseCode.toBillingError())
                }
            } catch (e: Exception) {
                logcat(WARN) { "Error showing in-app messages: ${e.asLog()}" }
                ShowInAppMessagesResult.Failure(billingError = BILLING_CRASH_ERROR)
            }
        }
    }

    private fun reset() {
        billingClient?.endConnection()
        billingClient = null
    }

    private fun mapToPurchasesUpdateResult(
        billingResult: BillingResult,
        purchases: List<Purchase>?,
    ): PurchasesUpdateResult {
        fun Int.asString(): String {
            return when (this) {
                BillingResponseCode.SERVICE_TIMEOUT -> "SERVICE_TIMEOUT"
                BillingResponseCode.FEATURE_NOT_SUPPORTED -> "FEATURE_NOT_SUPPORTED"
                BillingResponseCode.SERVICE_DISCONNECTED -> "SERVICE_DISCONNECTED"
                BillingResponseCode.OK -> "OK"
                BillingResponseCode.USER_CANCELED -> "USER_CANCELED"
                BillingResponseCode.SERVICE_UNAVAILABLE -> "SERVICE_UNAVAILABLE"
                BillingResponseCode.BILLING_UNAVAILABLE -> "BILLING_UNAVAILABLE"
                BillingResponseCode.ITEM_UNAVAILABLE -> "ITEM_UNAVAILABLE"
                BillingResponseCode.DEVELOPER_ERROR -> "DEVELOPER_ERROR"
                BillingResponseCode.ERROR -> "ERROR"
                BillingResponseCode.ITEM_ALREADY_OWNED -> "ITEM_ALREADY_OWNED"
                BillingResponseCode.ITEM_NOT_OWNED -> "ITEM_NOT_OWNED"
                BillingResponseCode.NETWORK_ERROR -> "NETWORK_ERROR"
                else -> "UNKNOWN"
            }
        }

        return when (billingResult.responseCode) {
            BillingResponseCode.OK -> {
                val purchase = purchases?.lastOrNull { it.purchaseState == PurchaseState.PURCHASED }
                if (purchase != null) {
                    PurchasesUpdateResult.PurchasePresent(
                        purchaseToken = purchase.purchaseToken,
                        packageName = purchase.packageName,
                    )
                } else {
                    PurchasesUpdateResult.PurchaseAbsent
                }
            }

            BillingResponseCode.USER_CANCELED -> PurchasesUpdateResult.UserCancelled
            else -> PurchasesUpdateResult.Failure(billingResult.responseCode.asString())
        }
    }
}

private fun InAppMessageResult.toInAppMessageResponse(): InAppMessageResponse = when (responseCode) {
    InAppMessageResponseCode.SUBSCRIPTION_STATUS_UPDATED -> InAppMessageResponse.SubscriptionStatusUpdated(purchaseToken = purchaseToken)
    else -> InAppMessageResponse.NoActionNeeded
}

private fun Int.toBillingError(): BillingError = when (this) {
    BillingResponseCode.OK -> throw IllegalArgumentException()
    BillingResponseCode.SERVICE_TIMEOUT -> BillingError.SERVICE_TIMEOUT
    BillingResponseCode.FEATURE_NOT_SUPPORTED -> BillingError.FEATURE_NOT_SUPPORTED
    BillingResponseCode.SERVICE_DISCONNECTED -> BillingError.SERVICE_DISCONNECTED
    BillingResponseCode.USER_CANCELED -> BillingError.USER_CANCELED
    BillingResponseCode.SERVICE_UNAVAILABLE -> BillingError.SERVICE_UNAVAILABLE
    BillingResponseCode.BILLING_UNAVAILABLE -> BillingError.BILLING_UNAVAILABLE
    BillingResponseCode.ITEM_UNAVAILABLE -> BillingError.ITEM_UNAVAILABLE
    BillingResponseCode.DEVELOPER_ERROR -> BillingError.DEVELOPER_ERROR
    BillingResponseCode.ERROR -> BillingError.ERROR
    BillingResponseCode.ITEM_ALREADY_OWNED -> BillingError.ITEM_ALREADY_OWNED
    BillingResponseCode.ITEM_NOT_OWNED -> BillingError.ITEM_NOT_OWNED
    BillingResponseCode.NETWORK_ERROR -> BillingError.NETWORK_ERROR
    else -> BillingError.UNKNOWN_ERROR
}
