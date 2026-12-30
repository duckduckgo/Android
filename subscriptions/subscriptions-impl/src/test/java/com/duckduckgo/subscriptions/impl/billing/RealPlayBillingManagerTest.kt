package com.duckduckgo.subscriptions.impl.billing

import android.app.Activity
import androidx.lifecycle.Lifecycle.State.CREATED
import androidx.lifecycle.Lifecycle.State.INITIALIZED
import androidx.lifecycle.Lifecycle.State.RESUMED
import androidx.lifecycle.Lifecycle.State.STARTED
import androidx.lifecycle.testing.TestLifecycleOwner
import app.cash.turbine.test
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.ADVANCED_SUBSCRIPTION
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.BASIC_SUBSCRIPTION
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.LIST_OF_PRODUCTS
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.MONTHLY_PLAN_US
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.YEARLY_PLAN_US
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.billing.BillingError.BILLING_UNAVAILABLE
import com.duckduckgo.subscriptions.impl.billing.BillingError.NETWORK_ERROR
import com.duckduckgo.subscriptions.impl.billing.BillingError.SERVICE_DISCONNECTED
import com.duckduckgo.subscriptions.impl.billing.BillingError.SERVICE_UNAVAILABLE
import com.duckduckgo.subscriptions.impl.billing.FakeBillingClientAdapter.FakeMethodInvocation.Connect
import com.duckduckgo.subscriptions.impl.billing.FakeBillingClientAdapter.FakeMethodInvocation.GetSubscriptions
import com.duckduckgo.subscriptions.impl.billing.FakeBillingClientAdapter.FakeMethodInvocation.LaunchBillingFlow
import com.duckduckgo.subscriptions.impl.billing.FakeBillingClientAdapter.FakeMethodInvocation.LaunchSubscriptionUpdate
import com.duckduckgo.subscriptions.impl.billing.FakeBillingClientAdapter.FakeMethodInvocation.QueryPurchases
import com.duckduckgo.subscriptions.impl.billing.FakeBillingClientAdapter.FakeMethodInvocation.ShowInAppMessages
import com.duckduckgo.subscriptions.impl.billing.PurchaseState.InProgress
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import com.duckduckgo.subscriptions.impl.wideevents.BillingFlowInitFailureContext
import com.duckduckgo.subscriptions.impl.wideevents.LastLoadProductsOutcome
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionPurchaseWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionSwitchWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionUndoCancellationWideEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class RealPlayBillingManagerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val billingClientAdapter = FakeBillingClientAdapter()
    private val subscriptionPurchaseWideEvent: SubscriptionPurchaseWideEvent = mock()
    private val pixelSender: SubscriptionPixelSender = mock()
    private val subscriptionsFeature: SubscriptionsFeature = FakeFeatureToggleFactory.create(SubscriptionsFeature::class.java)
    private val playProductsUnavailableReporter: PlayProductsUnavailableReporter = mock()

    private lateinit var processLifecycleOwner: TestLifecycleOwner

    private val subscriptionSwitchWideEvent: SubscriptionSwitchWideEvent = mock()
    private val subscriptionUndoCancellationWideEvent: SubscriptionUndoCancellationWideEvent = mock()

    private val subject = createSubject(isMainProcess = true)

    @Before
    fun setUp() {
        processLifecycleOwner = TestLifecycleOwner(initialState = INITIALIZED)
        processLifecycleOwner.lifecycle.addObserver(subject)
    }

    @Test
    fun `when process created then connects to billing service and loads data`() = runTest {
        processLifecycleOwner.currentState = CREATED

        billingClientAdapter.verifyConnectInvoked()
        billingClientAdapter.verifyGetSubscriptionsInvoked(productIds = LIST_OF_PRODUCTS)
    }

    @Test
    fun `when connection failed then does not attempt loading anything`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(BILLING_UNAVAILABLE)

        processLifecycleOwner.currentState = CREATED

        billingClientAdapter.verifyConnectInvoked()
        billingClientAdapter.verifyGetSubscriptionsInvoked(times = 0)
    }

    @Test
    fun `when connected then returns products`() = runTest {
        billingClientAdapter.subscriptions = listOf(
            mock {
                whenever(it.productId).thenReturn("test-sub")
            },
        )

        processLifecycleOwner.currentState = RESUMED

        assertEquals(1, subject.products.size)
        assertEquals("test-sub", subject.products.single().productId)
    }

    @Test
    fun `when service not ready before launching billing flow then attempts to connect`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.connected = false
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success
        billingClientAdapter.methodInvocations.clear()

        val productDetails: ProductDetails = subject.products.single()
        val externalId = "external_id"

        subject.purchaseState.test {
            expectNoEvents()

            subject.launchBillingFlow(activity = mock(), planId = MONTHLY_PLAN_US, externalId, null)

            assertEquals(InProgress, awaitItem())
        }

        billingClientAdapter.verifyConnectInvoked()
        billingClientAdapter.verifyLaunchBillingFlowInvoked(productDetails, offerToken = "monthly_offer_token", externalId)
    }

    @Test
    fun `when can't connect to service then launching billing flow fails`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(BILLING_UNAVAILABLE)
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Failure(error = SERVICE_UNAVAILABLE)
        billingClientAdapter.methodInvocations.clear()

        val externalId = "external_id"

        subject.purchaseState.test {
            expectNoEvents()

            subject.launchBillingFlow(activity = mock(), planId = MONTHLY_PLAN_US, externalId, null)

            assertEquals(PurchaseState.Failure("Missing product details"), awaitItem())
        }

        billingClientAdapter.verifyConnectInvoked()
        billingClientAdapter.verifyLaunchBillingFlowNotInvoked()
    }

    @Test
    fun `when products empty then billing flow init failure metadata indicates no products loaded`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(BILLING_UNAVAILABLE)
        processLifecycleOwner.currentState = RESUMED

        subject.launchBillingFlow(activity = mock(), planId = MONTHLY_PLAN_US, externalId = "external_id", offerId = null)

        verify(subscriptionPurchaseWideEvent).onBillingFlowInitFailure(
            error = "Missing product details",
            failureContext = BillingFlowInitFailureContext(
                reason = BillingFlowInitFailureContext.Reason.NO_PRODUCTS_LOADED,
                requestedProductId = "ddg_privacy_pro",
                requestedPlanId = MONTHLY_PLAN_US,
                requestedOfferId = null,
                loadedProductIds = emptyList(),
                billingClientReady = false,
                lastLoadProductsOutcome = LastLoadProductsOutcome.NeverAttempted,
            ),
        )
    }

    @Test
    fun `when product id does not match any loaded product then metadata indicates product id not found`() = runTest {
        // load a product whose productId does NOT match BASIC_SUBSCRIPTION (the one MONTHLY_PLAN_US resolves to)
        billingClientAdapter.subscriptions = listOf(
            mock {
                whenever(it.productId).thenReturn("some_unrelated_product_id")
            },
        )
        processLifecycleOwner.currentState = RESUMED

        subject.launchBillingFlow(activity = mock(), planId = MONTHLY_PLAN_US, externalId = "external_id", offerId = null)

        verify(subscriptionPurchaseWideEvent).onBillingFlowInitFailure(
            error = "Missing product details",
            failureContext = BillingFlowInitFailureContext(
                reason = BillingFlowInitFailureContext.Reason.PRODUCT_ID_NOT_FOUND,
                requestedProductId = "ddg_privacy_pro",
                requestedPlanId = MONTHLY_PLAN_US,
                requestedOfferId = null,
                loadedProductIds = listOf("some_unrelated_product_id"),
                billingClientReady = true,
                lastLoadProductsOutcome = LastLoadProductsOutcome.Success(1),
            ),
        )
    }

    @Test
    fun `when offer id does not match any offer on the matched product then metadata indicates offer not found`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        // The default fake product matches BASIC_SUBSCRIPTION; its offers do NOT include "nonexistent_offer".

        subject.launchBillingFlow(
            activity = mock(),
            planId = MONTHLY_PLAN_US,
            externalId = "external_id",
            offerId = "nonexistent_offer",
        )

        verify(subscriptionPurchaseWideEvent).onBillingFlowInitFailure(
            error = "Missing product details",
            failureContext = BillingFlowInitFailureContext(
                reason = BillingFlowInitFailureContext.Reason.OFFER_NOT_FOUND,
                requestedProductId = "ddg_privacy_pro",
                requestedPlanId = MONTHLY_PLAN_US,
                requestedOfferId = "nonexistent_offer",
                loadedProductIds = listOf(BASIC_SUBSCRIPTION),
                billingClientReady = true,
                lastLoadProductsOutcome = LastLoadProductsOutcome.Success(1),
            ),
        )
    }

    @Test
    fun `when service disconnected then attempt to connect`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.methodInvocations.clear()

        // simulate service disconnection
        billingClientAdapter.connected = false
        billingClientAdapter.disconnectionListener?.invoke()

        billingClientAdapter.verifyConnectInvoked()
    }

    @Test
    fun `when connect fails with recoverable error then retry with exponential backoff`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(NETWORK_ERROR)

        processLifecycleOwner.currentState = RESUMED

        val incrementalDelays = generateSequence(1.seconds) { (it * 4).coerceAtMost(5.minutes) }.iterator()

        repeat(times = 6) { attemptIndex ->
            billingClientAdapter.verifyConnectInvoked(times = 1 + attemptIndex)

            advanceTimeBy(incrementalDelays.next())
            runCurrent()
        }
    }

    @Test
    fun `when products load then does not report products unavailable`() = runTest {
        processLifecycleOwner.currentState = RESUMED

        verify(playProductsUnavailableReporter, never()).report(any())
    }

    @Test
    fun `when connect fails with billing unavailable then reports billing unavailable`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(BILLING_UNAVAILABLE)

        processLifecycleOwner.currentState = CREATED

        verify(playProductsUnavailableReporter).report(PlayProductsUnavailableReason.BILLING_UNAVAILABLE)
    }

    @Test
    fun `when connect fails with other error that is not retried then reports connect failed`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(BillingError.DEVELOPER_ERROR)

        processLifecycleOwner.currentState = CREATED

        verify(playProductsUnavailableReporter).report(PlayProductsUnavailableReason.CONNECT_FAILED)
    }

    @Test
    fun `when connect retries run out then reports connect failed only after the last attempt`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(NETWORK_ERROR)

        processLifecycleOwner.currentState = CREATED

        val delays = generateSequence(1.seconds) { (it * 4).coerceAtMost(5.minutes) }.take(5).toList()
        delays.forEach { delay ->
            verify(playProductsUnavailableReporter, never()).report(any())
            advanceTimeBy(delay)
            runCurrent()
        }

        billingClientAdapter.verifyConnectInvoked(times = 6)
        verify(playProductsUnavailableReporter).report(PlayProductsUnavailableReason.CONNECT_FAILED)
    }

    @Test
    fun `when connect succeeds after a retry then does not report products unavailable`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(NETWORK_ERROR)
        processLifecycleOwner.currentState = CREATED

        billingClientAdapter.billingInitResult = BillingInitResult.Success
        advanceTimeBy(1.seconds)
        runCurrent()

        verify(playProductsUnavailableReporter, never()).report(any())
    }

    @Test
    fun `when product query fails then reports query failed`() = runTest {
        billingClientAdapter.getSubscriptionsFailure = SubscriptionsResult.Failure()

        processLifecycleOwner.currentState = CREATED

        verify(playProductsUnavailableReporter).report(PlayProductsUnavailableReason.QUERY_FAILED)
    }

    @Test
    fun `when products loaded and a later refresh fails then does not report products unavailable`() = runTest {
        processLifecycleOwner.currentState = RESUMED

        billingClientAdapter.getSubscriptionsFailure = SubscriptionsResult.Failure()
        processLifecycleOwner.currentState = STARTED
        processLifecycleOwner.currentState = RESUMED

        billingClientAdapter.verifyGetSubscriptionsInvoked(times = 2)
        assertEquals(1, subject.products.size)
        verify(playProductsUnavailableReporter, never()).report(any())
    }

    @Test
    fun `when another caller connects during a retry delay then the retry does not report connect failed`() = runTest {
        billingClientAdapter.subscriptions = emptyList()
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(NETWORK_ERROR)
        processLifecycleOwner.currentState = CREATED

        billingClientAdapter.billingInitResult = BillingInitResult.Success
        subject.launchBillingFlow(activity = mock(), planId = MONTHLY_PLAN_US, externalId = "external_id", offerId = null)
        advanceTimeBy(1.seconds)
        runCurrent()

        billingClientAdapter.verifyConnectInvoked(times = 2)
        verify(playProductsUnavailableReporter, never()).report(PlayProductsUnavailableReason.CONNECT_FAILED)
    }

    @Test
    fun `when product query returns no products then reports no products`() = runTest {
        billingClientAdapter.subscriptions = emptyList()

        processLifecycleOwner.currentState = CREATED

        verify(playProductsUnavailableReporter).report(PlayProductsUnavailableReason.NO_PRODUCTS)
    }

    @Test
    fun `when launch billing flow then retrieves ProductDetails for provided plan id`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success

        val productDetails: ProductDetails = subject.products.single()
        val offerDetails = productDetails.subscriptionOfferDetails!!.first()
        val externalId = "external_id"

        subject.purchaseState.test {
            expectNoEvents()

            subject.launchBillingFlow(activity = mock(), planId = offerDetails.basePlanId, externalId, null)

            assertEquals(InProgress, awaitItem())
        }

        billingClientAdapter.verifyLaunchBillingFlowInvoked(productDetails, offerToken = offerDetails.offerToken, externalId)
    }

    @Test
    fun `when launch billing flow then retrieves ProductDetails for provided plan id and offer id`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success

        val productDetails: ProductDetails = subject.products.single()
        val offerDetails = productDetails.subscriptionOfferDetails!!.first()
        val externalId = "external_id"

        subject.purchaseState.test {
            expectNoEvents()

            subject.launchBillingFlow(activity = mock(), planId = offerDetails.basePlanId, externalId = externalId, offerId = offerDetails.offerId)

            assertEquals(InProgress, awaitItem())
        }

        billingClientAdapter.verifyLaunchBillingFlowInvoked(productDetails, offerToken = offerDetails.offerToken, externalId)
    }

    @Test
    fun `when launchSubscriptionUpdate called with valid parameters then launches subscription update flow`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        runCurrent() // Ensure products are loaded

        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success

        val productDetails = billingClientAdapter.subscriptions.first()
        val offerDetails = productDetails.subscriptionOfferDetails!!.first()
        val externalId = "test_external_id"
        val oldPurchaseToken = "old_purchase_token" // This is what getCurrentPurchaseToken() will return
        val replacementMode = SubscriptionReplacementMode.DEFERRED

        subject.purchaseState.test {
            expectNoEvents()

            subject.launchSubscriptionUpdate(
                activity = mock(),
                newPlanId = MONTHLY_PLAN_US,
                externalId = externalId,
                newOfferId = null,
                oldPurchaseToken = oldPurchaseToken,
                replacementMode = replacementMode,
            )

            assertEquals(InProgress, awaitItem())
        }

        billingClientAdapter.verifyLaunchSubscriptionUpdateInvoked(
            productDetails = productDetails,
            offerToken = offerDetails.offerToken,
            externalId = externalId,
            oldPurchaseToken = oldPurchaseToken,
            replacementMode = replacementMode,
        )
    }

    @Test
    fun `when launchSubscriptionUpdate called with invalid plan then emits failure state`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        runCurrent() // Ensure products are loaded

        val externalId = "test_external_id"
        val oldPurchaseToken = "old_purchase_token"

        subject.purchaseState.test {
            expectNoEvents()

            subject.launchSubscriptionUpdate(
                activity = mock(),
                newPlanId = "invalid_plan_id",
                externalId = externalId,
                newOfferId = null,
                oldPurchaseToken = oldPurchaseToken,
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )

            assertEquals(PurchaseState.Failure("Missing product details"), awaitItem())
        }

        billingClientAdapter.verifyLaunchSubscriptionUpdateNotInvoked()
    }

    @Test
    fun `when launchSubscriptionUpdate fails then emits failure state`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        runCurrent() // Ensure products are loaded

        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Failure(error = SERVICE_UNAVAILABLE)

        val productDetails = billingClientAdapter.subscriptions.first()
        val offerDetails = productDetails.subscriptionOfferDetails!!.first()
        val externalId = "test_external_id"
        val oldPurchaseToken = "old_purchase_token" // This is what getCurrentPurchaseToken() will return
        val replacementMode = SubscriptionReplacementMode.DEFERRED

        subject.purchaseState.test {
            expectNoEvents()

            subject.launchSubscriptionUpdate(
                activity = mock(),
                newPlanId = MONTHLY_PLAN_US,
                externalId = externalId,
                newOfferId = null,
                oldPurchaseToken = oldPurchaseToken,
                replacementMode = replacementMode,
            )

            assertEquals(PurchaseState.Failure("SERVICE_UNAVAILABLE"), awaitItem())
        }

        billingClientAdapter.verifyLaunchSubscriptionUpdateInvoked(
            productDetails = productDetails,
            offerToken = offerDetails.offerToken,
            externalId = externalId,
            oldPurchaseToken = oldPurchaseToken,
            replacementMode = SubscriptionReplacementMode.DEFERRED, // default value
        )
    }

    @Test
    fun `when launchSubscriptionUpdate called with empty purchase token then emits failure state`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        runCurrent() // Ensure products are loaded

        val externalId = "test_external_id"
        val oldPurchaseToken = "" // Empty token to simulate no valid purchase token

        subject.purchaseState.test {
            expectNoEvents()

            subject.launchSubscriptionUpdate(
                activity = mock(),
                newPlanId = MONTHLY_PLAN_US,
                externalId = externalId,
                newOfferId = null,
                oldPurchaseToken = oldPurchaseToken,
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )

            assertEquals(PurchaseState.Failure("empty old purchase token"), awaitItem())
        }

        billingClientAdapter.verifyLaunchSubscriptionUpdateNotInvoked()
    }

    @Test
    fun `when purchase update fails then emits failure state`() = runTest {
        processLifecycleOwner.currentState = RESUMED

        subject.purchaseState.test {
            expectNoEvents()

            billingClientAdapter.purchasesListener?.invoke(PurchasesUpdateResult.Failure("BILLING_UNAVAILABLE"))

            assertEquals(PurchaseState.Failure("BILLING_UNAVAILABLE"), awaitItem())
        }
    }

    @Test
    fun `when purchase update fails then reports store failure`() = runTest {
        processLifecycleOwner.currentState = RESUMED

        subject.purchaseState.test {
            billingClientAdapter.purchasesListener?.invoke(PurchasesUpdateResult.Failure("BILLING_UNAVAILABLE"))
            awaitItem()
        }

        verify(pixelSender).reportPurchaseFailureStore("BILLING_UNAVAILABLE")
    }

    @Test
    fun `when purchase with suspended token arrives outside billing flow then emits payment recovered`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        givenSuspendedSubscriptionSeen(purchaseToken = "suspended_token")

        assertPurchaseStateAfterPurchase(
            purchaseToken = "suspended_token",
            expected = PurchaseState.PaymentRecovered(purchaseToken = "suspended_token"),
        )
    }

    @Test
    fun `when subscription is seen active again before the purchase arrives then still emits payment recovered`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        givenSuspendedSubscriptionSeen(purchaseToken = "suspended_token")
        billingClientAdapter.suspendedPurchases = emptyList()
        billingClientAdapter.activePurchases = listOf(purchase(purchaseToken = "suspended_token"))
        subject.getPlaySubscriptions()

        assertPurchaseStateAfterPurchase(
            purchaseToken = "suspended_token",
            expected = PurchaseState.PaymentRecovered(purchaseToken = "suspended_token"),
        )
    }

    @Test
    fun `when purchase with another token arrives outside billing flow then emits purchased`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        givenSuspendedSubscriptionSeen(purchaseToken = "suspended_token")

        assertPurchaseStateAfterPurchase(
            purchaseToken = "new_token",
            expected = PurchaseState.Purchased(purchaseToken = "new_token", packageName = "packageName"),
        )
    }

    @Test
    fun `when only an active subscription was seen then its purchase emits purchased`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.activePurchases = listOf(purchase(purchaseToken = "active_token"))
        subject.getPlaySubscriptions()

        assertPurchaseStateAfterPurchase(
            purchaseToken = "active_token",
            expected = PurchaseState.Purchased(purchaseToken = "active_token", packageName = "packageName"),
        )
    }

    @Test
    fun `when purchase with suspended token arrives during billing flow then emits purchased`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        givenSuspendedSubscriptionSeen(purchaseToken = "suspended_token")
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success
        subject.launchBillingFlow(activity = mock(), planId = MONTHLY_PLAN_US, externalId = "external_id", offerId = null)

        assertPurchaseStateAfterPurchase(
            purchaseToken = "suspended_token",
            expected = PurchaseState.Purchased(purchaseToken = "suspended_token", packageName = "packageName"),
        )
    }

    @Test
    fun `when purchase during billing flow is handled later then still emits purchased`() = runTest {
        val delayedSubject = createSubject(isMainProcess = true, coroutineScope = CoroutineScope(StandardTestDispatcher(testScheduler)))
        processLifecycleOwner.lifecycle.removeObserver(subject)
        processLifecycleOwner.lifecycle.addObserver(delayedSubject)
        processLifecycleOwner.currentState = RESUMED
        runCurrent()
        givenSuspendedSubscriptionSeen(purchaseToken = "suspended_token", billingManager = delayedSubject)
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success
        delayedSubject.launchBillingFlow(activity = mock(), planId = MONTHLY_PLAN_US, externalId = "external_id", offerId = null)

        assertPurchaseStateAfterPurchase(
            purchaseToken = "suspended_token",
            expected = PurchaseState.Purchased(purchaseToken = "suspended_token", packageName = "packageName"),
            billingManager = delayedSubject,
        )
    }

    @Test
    fun `when purchase with suspended token arrives after a cancelled billing flow then emits payment recovered`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        givenSuspendedSubscriptionSeen(purchaseToken = "suspended_token")
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success
        subject.launchBillingFlow(activity = mock(), planId = MONTHLY_PLAN_US, externalId = "external_id", offerId = null)
        billingClientAdapter.purchasesListener?.invoke(PurchasesUpdateResult.UserCancelled)

        assertPurchaseStateAfterPurchase(
            purchaseToken = "suspended_token",
            expected = PurchaseState.PaymentRecovered(purchaseToken = "suspended_token"),
        )
    }

    @Test
    fun `when purchase with suspended token arrives during plan change then emits purchased`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        givenSuspendedSubscriptionSeen(purchaseToken = "suspended_token")
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success
        subject.launchSubscriptionUpdate(
            activity = mock(),
            newPlanId = MONTHLY_PLAN_US,
            externalId = "external_id",
            newOfferId = null,
            oldPurchaseToken = "old_purchase_token",
            replacementMode = SubscriptionReplacementMode.WITHOUT_PRORATION,
        )

        assertPurchaseStateAfterPurchase(
            purchaseToken = "suspended_token",
            expected = PurchaseState.Purchased(purchaseToken = "suspended_token", packageName = "packageName"),
        )
    }

    @Test
    fun `when launch cancellation undo flow then replaces old purchase without proration and reports undo wide event`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success

        val productDetails: ProductDetails = subject.products.single()
        val externalId = "external_id"

        subject.purchaseState.test {
            subject.launchCancellationUndoFlow(
                activity = mock(),
                planId = MONTHLY_PLAN_US,
                externalId = externalId,
                oldPurchaseToken = "old_purchase_token",
            )

            assertEquals(InProgress, awaitItem())
        }

        billingClientAdapter.verifyLaunchSubscriptionUpdateInvoked(
            productDetails = productDetails,
            offerToken = "monthly_offer_token",
            externalId = externalId,
            oldPurchaseToken = "old_purchase_token",
            replacementMode = SubscriptionReplacementMode.WITHOUT_PRORATION,
        )
        billingClientAdapter.verifyLaunchBillingFlowNotInvoked()
        verify(subscriptionUndoCancellationWideEvent).onBillingFlowInitSuccess()
        verify(subscriptionPurchaseWideEvent, never()).onBillingFlowInitSuccess()
        verify(subscriptionSwitchWideEvent, never()).onBillingFlowInitSuccess()
    }

    @Test
    fun `when cancellation undo flow fails to launch then reports undo wide event init failure`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Failure(error = BILLING_UNAVAILABLE)

        subject.purchaseState.test {
            subject.launchCancellationUndoFlow(
                activity = mock(),
                planId = MONTHLY_PLAN_US,
                externalId = "external_id",
                oldPurchaseToken = "old_purchase_token",
            )
            awaitItem()
        }

        verify(subscriptionUndoCancellationWideEvent).onBillingFlowInitFailure("BILLING_UNAVAILABLE")
        verify(subscriptionPurchaseWideEvent, never()).onBillingFlowInitFailure(any(), anyOrNull())
        verify(subscriptionSwitchWideEvent, never()).onBillingFlowInitFailure(any())
    }

    @Test
    fun `when cancellation undo purchase fails then does not report store failure`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success

        subject.purchaseState.test {
            subject.launchCancellationUndoFlow(
                activity = mock(),
                planId = MONTHLY_PLAN_US,
                externalId = "external_id",
                oldPurchaseToken = "old_purchase_token",
            )
            awaitItem()

            billingClientAdapter.purchasesListener?.invoke(PurchasesUpdateResult.Failure("BILLING_UNAVAILABLE"))

            assertEquals(PurchaseState.Failure("BILLING_UNAVAILABLE"), awaitItem())
        }

        verify(pixelSender, never()).reportPurchaseFailureStore(any())
    }

    @Test
    fun `when subscription update purchase fails then does not report store failure`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success

        subject.purchaseState.test {
            subject.launchSubscriptionUpdate(
                activity = mock(),
                newPlanId = MONTHLY_PLAN_US,
                externalId = "external_id",
                newOfferId = null,
                oldPurchaseToken = "old_purchase_token",
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )
            awaitItem()

            billingClientAdapter.purchasesListener?.invoke(PurchasesUpdateResult.Failure("BILLING_UNAVAILABLE"))

            assertEquals(PurchaseState.Failure("BILLING_UNAVAILABLE"), awaitItem())
        }

        verify(pixelSender, never()).reportPurchaseFailureStore(any())
    }

    @Test
    fun `when subscription update fails then next purchase failure reports store failure`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.launchBillingFlowResult = LaunchBillingFlowResult.Success

        subject.purchaseState.test {
            subject.launchSubscriptionUpdate(
                activity = mock(),
                newPlanId = MONTHLY_PLAN_US,
                externalId = "external_id",
                newOfferId = null,
                oldPurchaseToken = "old_purchase_token",
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )
            awaitItem()

            billingClientAdapter.purchasesListener?.invoke(PurchasesUpdateResult.Failure("ITEM_UNAVAILABLE"))
            awaitItem()

            billingClientAdapter.purchasesListener?.invoke(PurchasesUpdateResult.Failure("BILLING_UNAVAILABLE"))
            awaitItem()
        }

        verify(pixelSender, never()).reportPurchaseFailureStore("ITEM_UNAVAILABLE")
        verify(pixelSender).reportPurchaseFailureStore("BILLING_UNAVAILABLE")
    }

    @Test
    fun `when subscription update fails to launch then next purchase failure reports store failure`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        runCurrent()

        subject.purchaseState.test {
            subject.launchSubscriptionUpdate(
                activity = mock(),
                newPlanId = MONTHLY_PLAN_US,
                externalId = "external_id",
                newOfferId = null,
                oldPurchaseToken = "",
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )
            awaitItem()

            billingClientAdapter.purchasesListener?.invoke(PurchasesUpdateResult.Failure("BILLING_UNAVAILABLE"))
            awaitItem()
        }

        verify(pixelSender).reportPurchaseFailureStore("BILLING_UNAVAILABLE")
    }

    @Test
    fun `getLatestPurchaseToken returns the token of the most recent purchase of any subscription product`() = runTest {
        val older = purchase(product = BASIC_SUBSCRIPTION)
        whenever(older.purchaseTime).thenReturn(1000L)
        whenever(older.purchaseToken).thenReturn("older token")
        val newer = purchase(product = ADVANCED_SUBSCRIPTION)
        whenever(newer.purchaseTime).thenReturn(2000L)
        whenever(newer.purchaseToken).thenReturn("newer token")
        billingClientAdapter.activePurchases = listOf(newer, older)
        processLifecycleOwner.currentState = RESUMED

        assertEquals("newer token", subject.getLatestPurchaseToken())
    }

    @Test
    fun `getLatestPurchaseToken ignores pending purchases and unrelated products`() = runTest {
        val pending = purchase(purchaseState = Purchase.PurchaseState.PENDING)
        whenever(pending.purchaseToken).thenReturn("pending token")
        val unrelated = purchase(product = "some.other.product")
        whenever(unrelated.purchaseToken).thenReturn("unrelated token")
        billingClientAdapter.activePurchases = listOf(pending, unrelated)
        processLifecycleOwner.currentState = RESUMED

        assertNull(subject.getLatestPurchaseToken())
    }

    @Test
    fun `getLatestPurchase returns Present for the advanced subscription`() = runTest {
        val advancedPurchase = purchase(product = ADVANCED_SUBSCRIPTION)
        billingClientAdapter.activePurchases = listOf(advancedPurchase)
        processLifecycleOwner.currentState = RESUMED

        assertEquals(LatestPurchaseResult.Present(advancedPurchase), subject.getLatestPurchase().result)
    }

    @Test
    fun `getLatestPurchase returns Present when active subscription purchase exists`() = runTest {
        val activePurchase = mock<Purchase> {
            whenever(it.products).thenReturn(listOf(BASIC_SUBSCRIPTION))
            whenever(it.purchaseState).thenReturn(Purchase.PurchaseState.PURCHASED)
            whenever(it.purchaseTime).thenReturn(1000L)
        }
        billingClientAdapter.activePurchases = listOf(activePurchase)
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getLatestPurchase().result

        assertEquals(LatestPurchaseResult.Present(activePurchase), result)
    }

    @Test
    fun `getLatestPurchase returns the most recent active purchase when multiple exist`() = runTest {
        val older = mock<Purchase> {
            whenever(it.products).thenReturn(listOf(BASIC_SUBSCRIPTION))
            whenever(it.purchaseState).thenReturn(Purchase.PurchaseState.PURCHASED)
            whenever(it.purchaseTime).thenReturn(1000L)
        }
        val newer = mock<Purchase> {
            whenever(it.products).thenReturn(listOf(BASIC_SUBSCRIPTION))
            whenever(it.purchaseState).thenReturn(Purchase.PurchaseState.PURCHASED)
            whenever(it.purchaseTime).thenReturn(2000L)
        }
        billingClientAdapter.activePurchases = listOf(older, newer)
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getLatestPurchase().result

        assertEquals(LatestPurchaseResult.Present(newer), result)
    }

    @Test
    fun `getLatestPurchase ignores purchases that are not in PURCHASED state`() = runTest {
        val pendingPurchase = mock<Purchase> {
            whenever(it.products).thenReturn(listOf(BASIC_SUBSCRIPTION))
            whenever(it.purchaseState).thenReturn(Purchase.PurchaseState.PENDING)
            whenever(it.purchaseTime).thenReturn(1000L)
        }
        billingClientAdapter.activePurchases = listOf(pendingPurchase)
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getLatestPurchase().result

        assertEquals(LatestPurchaseResult.Absent, result)
    }

    @Test
    fun `getLatestPurchase ignores purchases for unrelated products`() = runTest {
        val otherProductPurchase = mock<Purchase> {
            whenever(it.products).thenReturn(listOf("some.other.product"))
            whenever(it.purchaseState).thenReturn(Purchase.PurchaseState.PURCHASED)
            whenever(it.purchaseTime).thenReturn(1000L)
        }
        billingClientAdapter.activePurchases = listOf(otherProductPurchase)
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getLatestPurchase().result

        assertEquals(LatestPurchaseResult.Absent, result)
    }

    @Test
    fun `getLatestPurchase returns Absent when billing client confirms no active purchases`() = runTest {
        billingClientAdapter.activePurchases = emptyList()
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getLatestPurchase().result

        assertEquals(LatestPurchaseResult.Absent, result)
    }

    @Test
    fun `getLatestPurchase returns Unknown without connecting when billing client is not ready and flag is off`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = false)

        val result = subject.getLatestPurchase()

        assertEquals(
            LatestPurchaseLookup(result = LatestPurchaseResult.Unknown(cause = "billing_client_not_ready"), billingConnect = BillingConnect.FLAG_OFF),
            result,
        )
        billingClientAdapter.verifyConnectInvoked(times = 0)
    }

    @Test
    fun `getLatestPurchase reports flag off when billing client is already connected and flag is off`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = false)
        billingClientAdapter.activePurchases = emptyList()
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Absent, billingConnect = BillingConnect.FLAG_OFF), result)
    }

    @Test
    fun `getLatestPurchase reports already connected without connecting again when billing client is connected and flag is on`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = true)
        billingClientAdapter.activePurchases = emptyList()
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Absent, billingConnect = BillingConnect.ALREADY_CONNECTED), result)
        billingClientAdapter.verifyConnectInvoked(times = 1)
    }

    @Test
    fun `getLatestPurchase connects then returns the purchase when billing client is not ready and flag is on`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = true)
        val activePurchase = mock<Purchase> {
            whenever(it.products).thenReturn(listOf(BASIC_SUBSCRIPTION))
            whenever(it.purchaseState).thenReturn(Purchase.PurchaseState.PURCHASED)
            whenever(it.purchaseTime).thenReturn(1000L)
        }
        billingClientAdapter.activePurchases = listOf(activePurchase)

        val result = subject.getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Present(activePurchase), billingConnect = BillingConnect.CONNECTED), result)
        billingClientAdapter.verifyConnectInvoked()
    }

    @Test
    fun `getLatestPurchase returns Absent after connecting when Play has no purchase and flag is on`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = true)
        billingClientAdapter.activePurchases = emptyList()

        val result = subject.getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Absent, billingConnect = BillingConnect.CONNECTED), result)
    }

    @Test
    fun `getLatestPurchase returns Unknown when connecting fails and flag is on`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = true)
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(BILLING_UNAVAILABLE)

        val result = subject.getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Unknown(cause = "billing_connect_failed"), billingConnect = null), result)
        billingClientAdapter.verifyConnectInvoked()
    }

    @Test
    fun `getLatestPurchase returns Unknown when connecting does not finish in time and flag is on`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = true)
        billingClientAdapter.connectDuration = 1.minutes

        val result = subject.getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Unknown(cause = "billing_connect_timeout"), billingConnect = null), result)
    }

    @Test
    fun `getLatestPurchase queries purchases when connected but loading products outlasts the timeout and flag is on`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = true)
        billingClientAdapter.getSubscriptionsDuration = 1.minutes
        billingClientAdapter.activePurchases = emptyList()

        val result = subject.getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Absent, billingConnect = BillingConnect.CONNECTED), result)
    }

    @Test
    fun `getLatestPurchase returns Unknown when connecting throws and flag is on`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = true)
        billingClientAdapter.connectException = IllegalStateException()

        val result = subject.getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Unknown(cause = "billing_connect_error"), billingConnect = null), result)
    }

    @Test
    fun `getLatestPurchase queries purchases when connected but loading products throws and flag is on`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = true)
        billingClientAdapter.getSubscriptionsException = IllegalStateException()
        billingClientAdapter.activePurchases = emptyList()

        val result = subject.getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Absent, billingConnect = BillingConnect.CONNECTED), result)
    }

    @Test
    fun `getLatestPurchase returns Unknown without connecting outside the main process when flag is on`() = runTest {
        givenConnectBeforeQueryingEnabled(enabled = true)

        val result = createSubject(isMainProcess = false).getLatestPurchase()

        assertEquals(LatestPurchaseLookup(result = LatestPurchaseResult.Unknown(cause = "billing_client_not_ready"), billingConnect = null), result)
        billingClientAdapter.verifyConnectInvoked(times = 0)
    }

    @Test
    fun `getLatestPurchase does not see suspended purchases`() = runTest {
        billingClientAdapter.suspendedPurchases = listOf(purchase(isSuspended = true))
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getLatestPurchase().result

        assertEquals(LatestPurchaseResult.Absent, result)
    }

    @Test
    fun `getPlaySubscriptions returns active and suspended subscriptions`() = runTest {
        billingClientAdapter.activePurchases = listOf(purchase(product = ADVANCED_SUBSCRIPTION))
        billingClientAdapter.suspendedPurchases = listOf(purchase(isSuspended = true))
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getPlaySubscriptions()

        val expected = listOf(PlaySubscription(isSuspended = false), PlaySubscription(isSuspended = true))
        assertEquals(PlaySubscriptionsResult.Success(expected), result)
    }

    @Test
    fun `getPlaySubscriptions ignores purchases for unrelated products`() = runTest {
        billingClientAdapter.activePurchases = listOf(purchase(product = "some.other.product"))
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getPlaySubscriptions()

        assertEquals(PlaySubscriptionsResult.Success(emptyList()), result)
    }

    @Test
    fun `getPlaySubscriptions ignores purchases that are not in PURCHASED state`() = runTest {
        billingClientAdapter.activePurchases = listOf(purchase(purchaseState = Purchase.PurchaseState.PENDING))
        processLifecycleOwner.currentState = RESUMED

        val result = subject.getPlaySubscriptions()

        assertEquals(PlaySubscriptionsResult.Success(emptyList()), result)
    }

    @Test
    fun `getPlaySubscriptions connects then returns subscriptions when billing client is not ready`() = runTest {
        billingClientAdapter.suspendedPurchases = listOf(purchase(isSuspended = true))

        val result = subject.getPlaySubscriptions()

        assertEquals(PlaySubscriptionsResult.Success(listOf(PlaySubscription(isSuspended = true))), result)
        billingClientAdapter.verifyConnectInvoked()
    }

    @Test
    fun `getPlaySubscriptions returns Unavailable when connecting fails`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(BILLING_UNAVAILABLE)

        val result = subject.getPlaySubscriptions()

        assertEquals(PlaySubscriptionsResult.Unavailable, result)
    }

    @Test
    fun `getPlaySubscriptions returns Unavailable when the query fails`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.queryPurchasesFailure = QueryPurchasesResult.Failure(billingError = NETWORK_ERROR)

        val result = subject.getPlaySubscriptions()

        assertEquals(PlaySubscriptionsResult.Unavailable, result)
    }

    @Test
    fun `showInAppMessages asks Play without connecting again when billing client is ready`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.methodInvocations.clear()

        val result = subject.showInAppMessages(activity = mock(), onResponse = {})

        assertEquals(ShowInAppMessagesResult.Requested, result)
        assertEquals(listOf(ShowInAppMessages), billingClientAdapter.methodInvocations)
    }

    @Test
    fun `showInAppMessages connects then asks Play when billing client is not ready`() = runTest {
        val result = subject.showInAppMessages(activity = mock(), onResponse = {})

        assertEquals(ShowInAppMessagesResult.Requested, result)
        assertEquals(Connect, billingClientAdapter.methodInvocations.first())
        assertEquals(ShowInAppMessages, billingClientAdapter.methodInvocations.last())
    }

    @Test
    fun `showInAppMessages returns Failure without asking Play when connecting fails`() = runTest {
        billingClientAdapter.billingInitResult = BillingInitResult.Failure(BILLING_UNAVAILABLE)

        val result = subject.showInAppMessages(activity = mock(), onResponse = {})

        assertEquals(ShowInAppMessagesResult.Failure(billingError = SERVICE_DISCONNECTED), result)
        assertTrue(billingClientAdapter.methodInvocations.none { it == ShowInAppMessages })
    }

    @Test
    fun `showInAppMessages returns Failure when Play rejects the call`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        val failure = ShowInAppMessagesResult.Failure(billingError = NETWORK_ERROR)
        billingClientAdapter.showInAppMessagesResult = failure

        assertEquals(failure, subject.showInAppMessages(activity = mock(), onResponse = {}))
    }

    @Test
    fun `showInAppMessages passes the answer of Play to the caller`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        val responses = mutableListOf<InAppMessageResponse>()
        subject.showInAppMessages(activity = mock(), onResponse = { response -> responses.add(response) })

        billingClientAdapter.onInAppMessageResponse?.invoke(InAppMessageResponse.NoActionNeeded)

        assertEquals(listOf(InAppMessageResponse.NoActionNeeded), responses)
    }

    @Test
    fun `showInAppMessages does not ask Play when cancelled while connecting`() = runTest {
        billingClientAdapter.connectDuration = 1.seconds
        val job = launch { subject.showInAppMessages(activity = mock(), onResponse = {}) }
        runCurrent()

        job.cancel()
        advanceTimeBy(2.seconds)

        billingClientAdapter.verifyConnectInvoked()
        assertTrue(billingClientAdapter.methodInvocations.none { it == ShowInAppMessages })
    }

    @Test
    fun `showInAppMessages still returns the result when cancelled while asking Play`() = runTest {
        processLifecycleOwner.currentState = RESUMED
        billingClientAdapter.showInAppMessagesDuration = 1.seconds
        var result: ShowInAppMessagesResult? = null
        val job = launch { result = subject.showInAppMessages(activity = mock(), onResponse = {}) }
        runCurrent()

        job.cancel()
        advanceTimeBy(2.seconds)

        assertEquals(ShowInAppMessagesResult.Requested, result)
    }

    private suspend fun givenSuspendedSubscriptionSeen(
        purchaseToken: String,
        billingManager: PlayBillingManager = subject,
    ) {
        billingClientAdapter.suspendedPurchases = listOf(purchase(isSuspended = true, purchaseToken = purchaseToken))
        billingManager.getPlaySubscriptions()
    }

    private suspend fun assertPurchaseStateAfterPurchase(
        purchaseToken: String,
        expected: PurchaseState,
        billingManager: PlayBillingManager = subject,
    ) {
        billingManager.purchaseState.test {
            billingClientAdapter.purchasesListener?.invoke(
                PurchasesUpdateResult.PurchasePresent(purchaseToken = purchaseToken, packageName = "packageName"),
            )
            assertEquals(expected, awaitItem())
        }
    }

    private fun purchase(
        product: String = BASIC_SUBSCRIPTION,
        purchaseState: Int = Purchase.PurchaseState.PURCHASED,
        isSuspended: Boolean = false,
        purchaseToken: String = "purchase_token",
    ): Purchase = mock {
        whenever(it.purchaseToken).thenReturn(purchaseToken)
        whenever(it.products).thenReturn(listOf(product))
        whenever(it.purchaseState).thenReturn(purchaseState)
        whenever(it.isSuspended).thenReturn(isSuspended)
    }

    private fun givenConnectBeforeQueryingEnabled(enabled: Boolean) {
        subscriptionsFeature.connectBillingBeforeQueryingPurchases().setRawStoredState(Toggle.State(remoteEnableState = enabled))
    }

    private fun createSubject(
        isMainProcess: Boolean,
        coroutineScope: CoroutineScope = coroutineRule.testScope,
    ) = RealPlayBillingManager(
        coroutineScope = coroutineScope,
        pixelSender = pixelSender,
        billingClient = billingClientAdapter,
        dispatcherProvider = coroutineRule.testDispatcherProvider,
        subscriptionPurchaseWideEvent = subscriptionPurchaseWideEvent,
        subscriptionSwitchWideEvent = subscriptionSwitchWideEvent,
        subscriptionUndoCancellationWideEvent = subscriptionUndoCancellationWideEvent,
        subscriptionsFeature = lazy { subscriptionsFeature },
        isMainProcess = isMainProcess,
        playProductsUnavailableReporter = playProductsUnavailableReporter,
    )
}

class FakeBillingClientAdapter : BillingClientAdapter {

    var connected = false
    var showInAppMessagesResult: ShowInAppMessagesResult = ShowInAppMessagesResult.Requested
    var showInAppMessagesDuration = Duration.ZERO
    var onInAppMessageResponse: ((InAppMessageResponse) -> Unit)? = null
    val methodInvocations = mutableListOf<FakeMethodInvocation>()

    var subscriptions: List<ProductDetails> = listOf(
        mock {
            whenever(it.productId).thenReturn(BASIC_SUBSCRIPTION)

            val monthlyOffer: ProductDetails.SubscriptionOfferDetails = mock { offer ->
                whenever(offer.basePlanId).thenReturn(MONTHLY_PLAN_US)
                whenever(offer.offerToken).thenReturn("monthly_offer_token")
            }

            val yearlyOffer: ProductDetails.SubscriptionOfferDetails = mock { offer ->
                whenever(offer.basePlanId).thenReturn(YEARLY_PLAN_US)
                whenever(offer.offerToken).thenReturn("yearly_offer_token")
            }

            whenever(it.subscriptionOfferDetails).thenReturn(listOf(monthlyOffer, yearlyOffer))
        },
    )

    var activePurchases: List<Purchase> = emptyList()
    var suspendedPurchases: List<Purchase> = emptyList()
    var queryPurchasesFailure: QueryPurchasesResult.Failure? = null
    var launchBillingFlowResult: LaunchBillingFlowResult = LaunchBillingFlowResult.Failure(error = SERVICE_UNAVAILABLE)
    var billingInitResult: BillingInitResult = BillingInitResult.Success
    var connectDuration: Duration = Duration.ZERO
    var connectException: Exception? = null
    var getSubscriptionsDuration: Duration = Duration.ZERO
    var getSubscriptionsException: Exception? = null
    var getSubscriptionsFailure: SubscriptionsResult.Failure? = null

    var purchasesListener: ((PurchasesUpdateResult) -> Unit)? = null
    var disconnectionListener: (() -> Unit)? = null

    override val ready: Boolean
        get() = connected

    override suspend fun connect(
        purchasesListener: (PurchasesUpdateResult) -> Unit,
        disconnectionListener: () -> Unit,
    ): BillingInitResult {
        methodInvocations.add(Connect)
        withContext(NonCancellable) { delay(connectDuration) }
        connectException?.let { throw it }

        when (billingInitResult) {
            BillingInitResult.Success -> {
                connected = true
                this.purchasesListener = purchasesListener
                this.disconnectionListener = disconnectionListener
            }
            is BillingInitResult.Failure -> {
                connected = false
                this.purchasesListener = null
                this.disconnectionListener = null
            }
        }

        return billingInitResult
    }

    override suspend fun getSubscriptions(productIds: List<String>): SubscriptionsResult {
        delay(getSubscriptionsDuration)
        methodInvocations.add(GetSubscriptions(productIds))
        getSubscriptionsException?.let { throw it }
        getSubscriptionsFailure?.let { return it }
        return if (ready) {
            SubscriptionsResult.Success(subscriptions)
        } else {
            SubscriptionsResult.Failure()
        }
    }

    override suspend fun queryPurchases(includeSuspended: Boolean): QueryPurchasesResult {
        methodInvocations.add(QueryPurchases)
        queryPurchasesFailure?.let { return it }
        return if (ready) {
            val purchases = if (includeSuspended) activePurchases + suspendedPurchases else activePurchases
            QueryPurchasesResult.Success(purchases)
        } else {
            QueryPurchasesResult.Failure(BillingError.SERVICE_DISCONNECTED, "Service not connected")
        }
    }

    override suspend fun launchBillingFlow(
        activity: Activity,
        productDetails: ProductDetails,
        offerToken: String,
        externalId: String,
    ): LaunchBillingFlowResult {
        methodInvocations.add(LaunchBillingFlow(productDetails, offerToken, externalId))
        return launchBillingFlowResult
    }

    override suspend fun launchSubscriptionUpdate(
        activity: Activity,
        productDetails: ProductDetails,
        offerToken: String,
        externalId: String,
        oldPurchaseToken: String,
        replacementMode: SubscriptionReplacementMode,
    ): LaunchBillingFlowResult {
        methodInvocations.add(LaunchSubscriptionUpdate(productDetails, offerToken, externalId, oldPurchaseToken, replacementMode))
        return launchBillingFlowResult
    }

    override suspend fun showInAppMessages(
        activity: Activity,
        onResponse: (InAppMessageResponse) -> Unit,
    ): ShowInAppMessagesResult {
        methodInvocations.add(ShowInAppMessages)
        onInAppMessageResponse = onResponse
        delay(showInAppMessagesDuration)
        return showInAppMessagesResult
    }

    fun verifyConnectInvoked(times: Int = 1) {
        val invocations = methodInvocations.filterIsInstance<Connect>()
        assertEquals(times, invocations.count())
    }

    fun verifyGetSubscriptionsInvoked(productIds: List<String>? = null, times: Int = 1) {
        val invocations = methodInvocations
            .filterIsInstance<GetSubscriptions>()
            .filter { productIds == null || it.productIds == productIds }
        assertEquals(times, invocations.count())
    }

    fun verifyLaunchBillingFlowInvoked(
        productDetails: ProductDetails,
        offerToken: String,
        externalId: String,
        times: Int = 1,
    ) {
        val invocations = methodInvocations
            .filterIsInstance<LaunchBillingFlow>()
            .filter { invocation ->
                invocation.productDetails == productDetails &&
                    invocation.offerToken == offerToken &&
                    invocation.externalId == externalId
            }
        assertEquals(times, invocations.count())
    }

    fun verifyLaunchBillingFlowNotInvoked() {
        assertTrue(methodInvocations.filterIsInstance<LaunchBillingFlow>().isEmpty())
    }

    fun verifyLaunchSubscriptionUpdateInvoked(
        productDetails: ProductDetails,
        offerToken: String,
        externalId: String,
        oldPurchaseToken: String,
        replacementMode: SubscriptionReplacementMode,
        times: Int = 1,
    ) {
        val invocations = methodInvocations
            .filterIsInstance<LaunchSubscriptionUpdate>()
            .filter { invocation ->
                invocation.productDetails == productDetails &&
                    invocation.offerToken == offerToken &&
                    invocation.externalId == externalId &&
                    invocation.oldPurchaseToken == oldPurchaseToken &&
                    invocation.replacementMode == replacementMode
            }
        assertEquals(times, invocations.count())
    }

    fun verifyLaunchSubscriptionUpdateNotInvoked() {
        assertTrue(methodInvocations.filterIsInstance<LaunchSubscriptionUpdate>().isEmpty())
    }

    sealed class FakeMethodInvocation {
        data object Connect : FakeMethodInvocation()
        data class GetSubscriptions(val productIds: List<String>) : FakeMethodInvocation()
        data object QueryPurchases : FakeMethodInvocation()
        data object ShowInAppMessages : FakeMethodInvocation()

        data class LaunchBillingFlow(
            val productDetails: ProductDetails,
            val offerToken: String,
            val externalId: String,
        ) : FakeMethodInvocation()

        data class LaunchSubscriptionUpdate(
            val productDetails: ProductDetails,
            val offerToken: String,
            val externalId: String,
            val oldPurchaseToken: String,
            val replacementMode: SubscriptionReplacementMode,
        ) : FakeMethodInvocation()
    }
}
