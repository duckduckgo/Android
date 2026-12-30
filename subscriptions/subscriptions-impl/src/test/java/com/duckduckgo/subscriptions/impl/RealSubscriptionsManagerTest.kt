package com.duckduckgo.subscriptions.impl

import android.annotation.SuppressLint
import android.content.Context
import app.cash.turbine.test
import app.cash.turbine.turbineScope
import com.android.billingclient.api.AccountIdentifiers
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.ProductDetails.PricingPhase
import com.android.billingclient.api.ProductDetails.PricingPhases
import com.android.billingclient.api.ProductDetails.SubscriptionOfferDetails
import com.android.billingclient.api.Purchase
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.FixedLocaleRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.FeatureTogglesInventory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.subscriptions.api.Product.NetP
import com.duckduckgo.subscriptions.api.SubscriptionStatus
import com.duckduckgo.subscriptions.api.SubscriptionStatus.AUTO_RENEWABLE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.EXPIRED
import com.duckduckgo.subscriptions.api.SubscriptionStatus.INACTIVE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.NOT_AUTO_RENEWABLE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.UNKNOWN
import com.duckduckgo.subscriptions.api.SubscriptionStatus.WAITING
import com.duckduckgo.subscriptions.api.model.Entitlement
import com.duckduckgo.subscriptions.impl.RealSubscriptionsManager.RecoverSubscriptionResult
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.ADVANCED_SUBSCRIPTION
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.MONTHLY_FREE_TRIAL_OFFER_US
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.MONTHLY_PLAN_ROW
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.MONTHLY_PLAN_US
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.MONTHLY_PRO_PLAN_US
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.NETP
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.YEARLY_PLAN_ROW
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.YEARLY_PLAN_US
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants.YEARLY_PRO_PLAN_US
import com.duckduckgo.subscriptions.impl.auth.AccessTokenClaims
import com.duckduckgo.subscriptions.impl.auth.AuthClient
import com.duckduckgo.subscriptions.impl.auth.AuthJwtValidator
import com.duckduckgo.subscriptions.impl.auth.BackgroundTokenRefresh
import com.duckduckgo.subscriptions.impl.auth.BackupRecoveryResult
import com.duckduckgo.subscriptions.impl.auth.BackupTokenManager
import com.duckduckgo.subscriptions.impl.auth.BackupTokenState
import com.duckduckgo.subscriptions.impl.auth.CrossProcessLock
import com.duckduckgo.subscriptions.impl.auth.PkceGenerator
import com.duckduckgo.subscriptions.impl.auth.PkceGeneratorImpl
import com.duckduckgo.subscriptions.impl.auth.RefreshTokenClaims
import com.duckduckgo.subscriptions.impl.auth.TokenPair
import com.duckduckgo.subscriptions.impl.auth.TokenValidationException
import com.duckduckgo.subscriptions.impl.auth.TokenValidationFailureReason
import com.duckduckgo.subscriptions.impl.billing.BillingConnect
import com.duckduckgo.subscriptions.impl.billing.LatestPurchaseLookup
import com.duckduckgo.subscriptions.impl.billing.LatestPurchaseResult
import com.duckduckgo.subscriptions.impl.billing.PlayBillingManager
import com.duckduckgo.subscriptions.impl.billing.PurchaseState
import com.duckduckgo.subscriptions.impl.billing.PurchaseState.Canceled
import com.duckduckgo.subscriptions.impl.billing.PurchaseState.Failure
import com.duckduckgo.subscriptions.impl.billing.PurchaseState.Purchased
import com.duckduckgo.subscriptions.impl.billing.SubscriptionReplacementMode
import com.duckduckgo.subscriptions.impl.notification.VpnReminderNotificationScheduler
import com.duckduckgo.subscriptions.impl.onboarding.experiment.SubscriptionOnboardingExperiments
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import com.duckduckgo.subscriptions.impl.repository.Account
import com.duckduckgo.subscriptions.impl.repository.AuthRepository
import com.duckduckgo.subscriptions.impl.repository.BackupRefreshToken
import com.duckduckgo.subscriptions.impl.repository.FakeSubscriptionsDataStore
import com.duckduckgo.subscriptions.impl.repository.RealAuthRepository
import com.duckduckgo.subscriptions.impl.repository.RefreshToken
import com.duckduckgo.subscriptions.impl.repository.Subscription
import com.duckduckgo.subscriptions.impl.repository.TokenStoreException
import com.duckduckgo.subscriptions.impl.serp_promo.FakeSerpPromo
import com.duckduckgo.subscriptions.impl.services.ActiveOfferResponse
import com.duckduckgo.subscriptions.impl.services.ConfirmationBody
import com.duckduckgo.subscriptions.impl.services.ConfirmationEntitlement
import com.duckduckgo.subscriptions.impl.services.ConfirmationResponse
import com.duckduckgo.subscriptions.impl.services.ExperimentData
import com.duckduckgo.subscriptions.impl.services.PendingPlanResponse
import com.duckduckgo.subscriptions.impl.services.PortalResponse
import com.duckduckgo.subscriptions.impl.services.SubscriptionResponse
import com.duckduckgo.subscriptions.impl.services.SubscriptionsService
import com.duckduckgo.subscriptions.impl.store.SubscriptionsDataStore
import com.duckduckgo.subscriptions.impl.wideevents.AuthTokenRefreshWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.FreeTrialConversionWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionPurchaseWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionRestoreWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionSwitchWideEvent
import com.duckduckgo.subscriptions.impl.wideevents.SubscriptionUndoCancellationWideEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.isA
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import retrofit2.HttpException
import retrofit2.Response
import java.io.Closeable
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds

class RealSubscriptionsManagerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @get:Rule
    val fixedLocalRule = FixedLocaleRule()

    private val subscriptionsService: SubscriptionsService = mock()
    private val authDataStore: FakeSubscriptionsDataStore = FakeSubscriptionsDataStore()
    private val serpPromo = FakeSerpPromo()

    private val subscriptionsFeature: SubscriptionsFeature = FakeFeatureToggleFactory.create(SubscriptionsFeature::class.java)
    private val authRepository = RealAuthRepository(authDataStore, coroutineRule.testDispatcherProvider, serpPromo, lazy { subscriptionsFeature })
    private val playBillingManager: PlayBillingManager = mock()
    private val context: Context = mock()
    private val pixelSender: SubscriptionPixelSender = mock()
    private val subscriptionPurchaseWideEvent: SubscriptionPurchaseWideEvent = mock()
    private val tokenRefreshWideEvent: AuthTokenRefreshWideEvent = mock()
    private val subscriptionSwitchWideEvent: SubscriptionSwitchWideEvent = mock()
    private val subscriptionUndoCancellationWideEvent: SubscriptionUndoCancellationWideEvent = mock()
    private val freeTrialConversionWideEvent: FreeTrialConversionWideEvent = mock()
    private val subscriptionRestoreWideEvent: SubscriptionRestoreWideEvent = mock()
    private val vpnReminderNotificationScheduler: VpnReminderNotificationScheduler = mock()

    private var nativeToggles: List<Toggle> = emptyList()
    private val featureTogglesInventory = object : FeatureTogglesInventory {
        override suspend fun getAll(): List<Toggle> = nativeToggles
        override suspend fun getAllTogglesForParent(name: String): List<Toggle> =
            nativeToggles.filter { it.featureName().parentName == name }
    }

    private val authClient: AuthClient = mock()
    private val pkceGenerator: PkceGenerator = PkceGeneratorImpl()
    private val authJwtValidator: AuthJwtValidator = mock()
    private val timeProvider = FakeTimeProvider()
    private val backgroundTokenRefresh: BackgroundTokenRefresh = mock()
    private val crossProcessLock: CrossProcessLock = mock()
    private val subscriptionOnboardingExperiments: SubscriptionOnboardingExperiments = mock()
    private val backupTokenManager: BackupTokenManager = mock()
    private lateinit var subscriptionsManager: RealSubscriptionsManager

    @Before
    fun before() = runTest {
        whenever(context.packageName).thenReturn("packageName")
        whenever(playBillingManager.purchaseState).thenReturn(flowOf())
        whenever(crossProcessLock.acquire(any(), any())).thenReturn(Result.success(FakeLockHandle()))
        whenever(backupTokenManager.recover(any())).thenReturn(BackupRecoveryResult.Failure.NotAvailable)
        subscriptionsManager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )
    }

    @Test
    fun whenRecoverSubscriptionFromStoreIfUserNotSignedInAndNotPurchaseStoredThenReturnFailure() = runTest {
        givenUserIsNotSignedIn()

        val value = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(value is RecoverSubscriptionResult.Failure)
    }

    @Test
    fun whenRecoverSubscriptionFromStoreIfUserNotSignedInAndPurchaseStoredThenReturnSubscriptionAndStoreData() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenSubscriptionSucceedsWithEntitlements()
        givenV2AccessTokenRefreshSucceeds()

        subscriptionsManager.recoverSubscriptionFromStore() as RecoverSubscriptionResult.Success

        verify(authClient).storeLogin(any(), any(), any())
        assertEquals(FAKE_ACCESS_TOKEN_V2, authDataStore.accessTokenV2)
        assertEquals(FAKE_REFRESH_TOKEN_V2, authDataStore.refreshTokenV2)
        assertTrue(authRepository.getEntitlements().firstOrNull { it.product == NetP.value } != null)
    }

    @Test
    fun whenRecoverSubscriptionFromStoreIfStoreLoginFailsThenReturnFailure() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenStoreLoginFails()

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Failure)
    }

    @Test
    fun whenRecoverSubscriptionFromStoreAndTokenCommitFailsThenReturnFailureAndStoreNothing() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        authDataStore.simulateTokenCommitFailure = true

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Failure)
        assertNull(authDataStore.accessTokenV2)
        assertNull(authDataStore.refreshTokenV2)
    }

    @Test
    fun whenRecoverSubscriptionFromStoreIfUserSignedInWithNotPurchasesThenReturnFailure() = runTest {
        givenUserIsSignedIn()

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Failure)
    }

    @Test
    fun whenRecoverSubscriptionFromStoreIfStoreLoginSucceedsThenReturnExternalId() = runTest {
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenSubscriptionSucceedsWithEntitlements()
        givenV2AccessTokenRefreshSucceeds()

        subscriptionsManager.recoverSubscriptionFromStore() as RecoverSubscriptionResult.Success

        assertEquals("1234", authDataStore.externalId)
        assertTrue(authRepository.getEntitlements().firstOrNull { it.product == NetP.value } != null)
    }

    @Test
    fun whenRecoverSubscriptionFromStoreIfSubscriptionExpiredThenReturnFailure() = runTest {
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenSubscriptionExists(EXPIRED)

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Failure)
    }

    @Test
    fun whenRecoverSubscriptionFromStoreIfStoreLoginSucceedsButSubscriptionNotActiveThenDoesNotEmitPixel() = runTest {
        givenUserIsNotSignedIn()
        givenActivePurchase()
        givenStoreLoginSucceeds()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        givenV2AccessTokenRefreshSucceeds()

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Failure)
        assertEquals("SubscriptionNotFound", (result as RecoverSubscriptionResult.Failure).message)
        verify(pixelSender, never()).reportRecoverSubscriptionNoActivePurchase()
    }

    @Test
    fun whenRecoverSubscriptionFromStoreIfNoPurchaseStoredThenReturnFailure() = runTest {
        givenUserIsSignedIn()

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Failure)
    }

    @Test
    fun whenRecoverSubscriptionFromStoreIfPurchaseHistoryRetrievedThenSignInUserAndSetToken() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenSubscriptionSucceedsWithoutEntitlements()

        subscriptionsManager.recoverSubscriptionFromStore()
        subscriptionsManager.isSignedIn.test {
            assertTrue(awaitItem())
            assertEquals(FAKE_ACCESS_TOKEN_V2, authDataStore.accessTokenV2)
            assertEquals(FAKE_REFRESH_TOKEN_V2, authDataStore.refreshTokenV2)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenRecoverSubscriptionFromStoreWithUseQueryPurchasesAndActivePurchaseThenSuccess() = runTest {
        givenUserIsNotSignedIn()
        givenActivePurchase()
        givenStoreLoginSucceeds()
        givenSubscriptionSucceedsWithEntitlements()
        givenV2AccessTokenRefreshSucceeds()

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Success)
        verify(authClient).storeLogin(any(), any(), any())
        verify(pixelSender, never()).reportRecoverSubscriptionNoActivePurchase()
    }

    @Test
    fun whenRecoverSubscriptionFromStoreWithUseQueryPurchasesAndNoActivePurchaseThenSubscriptionNotFoundFailure() = runTest {
        givenUserIsNotSignedIn()
        givenNoActivePurchase()

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Failure)
        assertEquals("SubscriptionNotFound", (result as RecoverSubscriptionResult.Failure).message)
        verify(authClient, never()).storeLogin(any(), any(), any())
        verify(pixelSender).reportRecoverSubscriptionNoActivePurchase()
    }

    @Test
    fun whenRecoverSubscriptionFromStoreWithUseQueryPurchasesAndPurchaseInfoUnknownThenGenericFailure() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseInfoUnknown()

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Failure)
        assertEquals(
            "Store login error: PurchaseInfoNotAvailable: billing_client_not_ready",
            (result as RecoverSubscriptionResult.Failure).message,
        )
        verify(authClient, never()).storeLogin(any(), any(), any())
        verify(pixelSender, never()).reportRecoverSubscriptionNoActivePurchase()
    }

    @Test
    fun whenRefreshTokenWithUseQueryPurchasesAndNoActivePurchaseThenSignsOut() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionExists()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        givenNoActivePurchase(billingConnect = BillingConnect.CONNECTED)

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        assertFalse(subscriptionsManager.isSignedIn())
        verify(tokenRefreshWideEvent).onPlayLoginFailure(
            signedOut = eq(true),
            refreshException = any(),
            loginError = eq("NoActivePurchase"),
            billingConnect = eq(BillingConnect.CONNECTED),
        )
        assertNull(authRepository.getAccessTokenV2())
        assertNull(authRepository.getRefreshTokenV2())
        verify(pixelSender).reportAuthV2InvalidRefreshTokenDetected()
        verify(pixelSender).reportAuthV2InvalidRefreshTokenSignedOut()
        verify(pixelSender, never()).reportAuthV2InvalidRefreshTokenRecovered()
    }

    @Test
    fun whenRefreshTokenWithUseQueryPurchasesAndPurchaseInfoUnknownThenDoesNotSignOut() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionExists()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        givenPurchaseInfoUnknown(cause = "billing_connect_timeout", billingConnect = null)

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        assertTrue(subscriptionsManager.isSignedIn())
        verify(tokenRefreshWideEvent).onPlayLoginFailure(
            signedOut = eq(false),
            refreshException = any(),
            loginError = eq("PurchaseInfoNotAvailable - billing_connect_timeout"),
            billingConnect = isNull(),
        )
        assertEquals(FAKE_REFRESH_TOKEN_V2, authDataStore.refreshTokenV2)
        verify(pixelSender).reportAuthV2InvalidRefreshTokenDetected()
        verify(pixelSender, never()).reportAuthV2InvalidRefreshTokenSignedOut()
        verify(pixelSender, never()).reportAuthV2InvalidRefreshTokenRecovered()
    }

    @Test
    fun whenRefreshTokenWithUseQueryPurchasesAndActivePurchaseThenRecoversTokens() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        givenActivePurchase(billingConnect = BillingConnect.ALREADY_CONNECTED)
        givenStoreLoginSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Success)
        assertEquals("new access token", (result as AccessTokenResult.Success).accessToken)
        verify(tokenRefreshWideEvent).onPlayLoginSuccess(billingConnect = BillingConnect.ALREADY_CONNECTED)
        verify(pixelSender).reportAuthV2InvalidRefreshTokenDetected()
        verify(pixelSender).reportAuthV2InvalidRefreshTokenRecovered()
    }

    @Test
    fun whenPurchaseFlowIfUserIsSignedInAndSubscriptionFailsWith401ThenSignOutAndCreateNewAccount() = runTest {
        givenUserIsSignedIn(accountExternalId = "5678")
        givenSubscriptionFails(httpResponseCode = 401)
        givenCreateAccountSucceeds()
        val accountExternalId = authDataStore.externalId

        purchase()

        verify(authClient).authorize(any())
        verify(authClient).createAccount(any())
        verify(authClient).getTokens(any(), any(), any())

        assertNotEquals(accountExternalId, authDataStore.externalId)
    }

    @Test
    fun whenPurchaseFlowIfSubscriptionFailsWith401ThenDoNotRequestLogout() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionFails(httpResponseCode = 401)
        givenCreateAccountSucceeds()

        purchase()
        advanceUntilIdle()

        verify(authClient, never()).tryLogout(any())
    }

    @Test
    fun whenPurchaseFlowIfUserNotSignedInAndNotPurchaseStoredThenCreateAccount() = runTest {
        givenUserIsNotSignedIn()
        givenCreateAccountSucceeds()

        purchase()

        verify(authClient).authorize(any())
        verify(authClient).createAccount(any())
        verify(authClient).getTokens(any(), any(), any())
    }

    @Test
    fun whenPurchaseFlowIfCreateAccountFailsThenReturnFailure() = runTest {
        givenUserIsNotSignedIn()
        givenCreateAccountFails()

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.Failure)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseFlowIfCreateAccountSucceedsThenBillingFlowUsesCorrectExternalId() = runTest {
        givenUserIsNotSignedIn()
        givenCreateAccountSucceeds()

        purchase()

        verify(playBillingManager).launchBillingFlow(any(), any(), externalId = eq("1234"), isNull())
    }

    @Test
    fun whenPurchaseFlowIfUserNotSignedInAndPurchaseNotActiveInStoreThenGetIdFromPurchase() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")

        purchase()

        verify(playBillingManager).launchBillingFlow(any(), any(), externalId = eq("1234"), isNull())
    }

    @Test
    fun whenPurchaseFlowIfUserNotSignedInAndPurchaseActiveInStoreThenRecoverSubscription() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenSubscriptionSucceedsWithEntitlements()

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            verify(playBillingManager, never()).launchBillingFlow(any(), any(), any(), isNull())
            assertTrue(awaitItem() is CurrentPurchase.Recovered)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseFlowIfStoreLoginFailsThenReturnFailure() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenStoreLoginFails()

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.Failure)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseFlowIfUserSignedInThenBillingFlowUsesCorrectExternalIdAndEmitStates() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            verify(playBillingManager).launchBillingFlow(any(), any(), externalId = eq("1234"), isNull())
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseConfirmedThenEveryAssignedExperimentIsSentToBackend() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase(
                experiments = listOf(
                    Experiment(name = "experimentOne", cohort = "control"),
                    Experiment(name = "experimentTwo", cohort = "treatment"),
                ),
                legacyExperiment = Experiment(name = "legacyExperiment", cohort = "legacyCohort"),
            )
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)

            verify(subscriptionsService).confirm(
                ConfirmationBody(
                    packageName = "packageName",
                    purchaseToken = "purchaseToken",
                    experiments = listOf(
                        ExperimentData(experimentName = "experimentOne", experimentCohort = "control"),
                        ExperimentData(experimentName = "experimentTwo", experimentCohort = "treatment"),
                    ),
                ),
            )

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenFreeTrialPurchaseConfirmedThenEnrollsOnboardingExperimentAsFreeTrialBeforeConfirm() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase(offerId = MONTHLY_FREE_TRIAL_OFFER_US)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)

            inOrder(subscriptionOnboardingExperiments, subscriptionsService) {
                verify(subscriptionOnboardingExperiments).enroll(true)
                verify(subscriptionsService).confirm(any())
            }

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPaidPurchaseConfirmedThenEnrollsOnboardingExperimentAsPaidBeforeConfirm() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase(offerId = null)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)

            inOrder(subscriptionOnboardingExperiments, subscriptionsService) {
                verify(subscriptionOnboardingExperiments).enroll(false)
                verify(subscriptionsService).confirm(any())
            }

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseConfirmedWithoutExperimentsThenExperimentsAreOmittedFromRequest() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase(experiments = emptyList())
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)

            verify(subscriptionsService).confirm(
                ConfirmationBody(
                    packageName = "packageName",
                    purchaseToken = "purchaseToken",
                    experiments = null,
                ),
            )

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenOnlyArrayExperimentsThenArrayIsSent() = runTest {
        assertExperimentConfirmation(
            experiments = listOf(Experiment("arrayExperiment", "control")),
            expected = ConfirmationBody("packageName", "purchaseToken", experiments = listOf(ExperimentData("arrayExperiment", "control"))),
        )
    }

    @Test
    fun whenOnlyLegacyExperimentThenItIsSentInArray() = runTest {
        assertExperimentConfirmation(
            legacyExperiment = Experiment("legacyExperiment", "control"),
            expected = ConfirmationBody("packageName", "purchaseToken", experiments = listOf(ExperimentData("legacyExperiment", "control"))),
        )
    }

    @Test
    fun whenOnlyNativeExperimentIsActiveThenItIsReported() = runTest {
        nativeToggles = listOf(nativeExperiment(name = "nativeExperiment", cohort = "control"))

        assertExperimentConfirmation(
            expected = ConfirmationBody(
                "packageName",
                "purchaseToken",
                experiments = listOf(ExperimentData("nativeExperiment", "control")),
            ),
        )
    }

    @Test
    fun whenPaywallAndNativeExperimentsAreActiveThenBothAreReported() = runTest {
        nativeToggles = listOf(nativeExperiment(name = "nativeExperiment", cohort = "treatment"))

        assertExperimentConfirmation(
            experiments = listOf(Experiment("paywallExperiment", "control")),
            expected = ConfirmationBody(
                "packageName",
                "purchaseToken",
                experiments = listOf(
                    ExperimentData("paywallExperiment", "control"),
                    ExperimentData("nativeExperiment", "treatment"),
                ),
            ),
        )
    }

    @Test
    fun whenPaywallAndNativeExperimentShareANameThenThePaywallCohortWins() = runTest {
        nativeToggles = listOf(nativeExperiment(name = "sharedExperiment", cohort = "native"))

        assertExperimentConfirmation(
            experiments = listOf(Experiment("sharedExperiment", "paywall")),
            expected = ConfirmationBody(
                "packageName",
                "purchaseToken",
                experiments = listOf(ExperimentData("sharedExperiment", "paywall")),
            ),
        )
    }

    @Test
    fun whenNativeExperimentBelongsToAnotherFeatureThenItIsNotReported() = runTest {
        nativeToggles = listOf(nativeExperiment(name = "unrelatedExperiment", cohort = "control", parent = "someOtherFeature"))

        assertExperimentConfirmation(
            expected = ConfirmationBody("packageName", "purchaseToken"),
        )
    }

    @Test
    fun whenNativeExperimentLookupFailsThenPurchaseIsConfirmedWithoutAttribution() = runTest {
        nativeToggles = listOf(failingNativeExperiment(IllegalStateException("Toggle store failure")))

        assertExperimentConfirmation(
            experiments = listOf(Experiment("paywallExperiment", "control")),
            expected = ConfirmationBody("packageName", "purchaseToken"),
        )
    }

    @Test
    fun whenCancelledWhileBuildingAttributionThenPurchaseIsNotConfirmed() = runTest {
        nativeToggles = listOf(failingNativeExperiment(CancellationException("Purchase collector cancelled")))
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        val purchaseStateFlow = MutableSharedFlow<PurchaseState>()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)

            expectNoEvents()
            verify(subscriptionsService, never()).confirm(any())
            cancelAndConsumeRemainingEvents()
        }
    }

    private fun nativeExperiment(
        name: String,
        cohort: String,
        parent: String = PRIVACY_PRO_FEATURE_NAME,
    ): Toggle = mock {
        on { featureName() } doReturn Toggle.FeatureName(parentName = parent, name = name)
        on { isEnabled() } doReturn true
        onBlocking { getCohort() } doReturn State.Cohort(name = cohort, weight = 1)
    }

    private fun failingNativeExperiment(error: Throwable): Toggle = mock {
        on { featureName() } doReturn Toggle.FeatureName(parentName = PRIVACY_PRO_FEATURE_NAME, name = "failingExperiment")
        onBlocking { getCohort() } doThrow error
    }

    private suspend fun assertExperimentConfirmation(
        expected: ConfirmationBody,
        experiments: List<Experiment> = emptyList(),
        legacyExperiment: Experiment? = null,
    ) {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()
        val purchaseStateFlow = MutableSharedFlow<PurchaseState>()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase(experiments = experiments, legacyExperiment = legacyExperiment)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)

            verify(subscriptionsService).confirm(expected)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseFlowIfCreateAccountFailsReturnFailure() = runTest {
        givenUserIsNotSignedIn()
        givenCreateAccountFails()

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.Failure)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseFlowIfNullSubscriptionAndSignedInThenDoNotCreateAccount() = runTest {
        givenUserIsSignedIn()

        purchase()

        verify(authClient, never()).createAccount(any())
    }

    @Test
    fun whenPurchaseFlowIfAccountCreatedThenSetTokens() = runTest {
        givenUserIsNotSignedIn()
        givenCreateAccountSucceeds()
        givenSubscriptionSucceedsWithoutEntitlements()

        purchase()
        assertEquals(FAKE_ACCESS_TOKEN_V2, authDataStore.accessTokenV2)
        assertEquals(FAKE_REFRESH_TOKEN_V2, authDataStore.refreshTokenV2)
        assertNull(authDataStore.accessToken)
        assertNull(authDataStore.authToken)
    }

    @Test
    fun whenPurchaseFlowIfPurchaseHistoryRetrievedThenSignInUserAndSetToken() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenSubscriptionSucceedsWithoutEntitlements()

        purchase()

        subscriptionsManager.isSignedIn.test {
            assertTrue(awaitItem())
            assertEquals(FAKE_ACCESS_TOKEN_V2, authDataStore.accessTokenV2)
            assertEquals(FAKE_REFRESH_TOKEN_V2, authDataStore.refreshTokenV2)
            assertNull(authDataStore.accessToken)
            assertNull(authDataStore.authToken)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseIfSignedInAndSubscriptionRefreshFailsWith400StatusThenLaunchesPurchaseFlow() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionFails(httpResponseCode = 400)

        purchase()

        verify(playBillingManager).launchBillingFlow(any(), any(), any(), isNull())
    }

    @Test
    fun whenPurchaseIfSignedInAndSubscriptionRefreshFailsWith404StatusThenLaunchesPurchaseFlow() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionFails(httpResponseCode = 404)

        purchase()

        verify(playBillingManager).launchBillingFlow(any(), any(), any(), isNull())
    }

    @Test
    fun whenSubscribedToSubscriptionStatusThenEmit() = runTest {
        whenever(playBillingManager.purchaseState).thenReturn(flowOf())
        val manager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )

        manager.subscriptionStatus.test {
            assertEquals(UNKNOWN, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSubscribedToSubscriptionStatusAndSubscriptionExistsThenEmit() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionExists()
        whenever(playBillingManager.purchaseState).thenReturn(flowOf())
        val manager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )

        manager.subscriptionStatus.test {
            assertEquals(AUTO_RENEWABLE, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseSuccessfulThenPurchaseCheckedAndSuccessEmit() = runTest {
        givenUserIsSignedIn()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()

        val flowTest: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(flowTest)

        val manager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )

        manager.currentPurchaseState.test {
            flowTest.emit(Purchased("validToken", "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)
            cancelAndConsumeRemainingEvents()
        }

        manager.entitlements.test {
            flowTest.emit(Purchased("validToken", "packageName"))
            assertTrue(awaitItem().size == 1)
            cancelAndConsumeRemainingEvents()
        }

        manager.subscriptionStatus.test {
            flowTest.emit(Purchased("validToken", "packageName"))
            assertEquals(AUTO_RENEWABLE, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseSuccessfulWithPendingPlanThenPendingPlanIsStored() = runTest {
        givenUserIsSignedIn()
        givenConfirmPurchaseSucceedsWithPendingPlan()
        givenV2AccessTokenRefreshSucceeds()

        val flowTest: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(flowTest)

        val manager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )

        manager.currentPurchaseState.test {
            flowTest.emit(Purchased("validToken", "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)
            cancelAndConsumeRemainingEvents()
        }

        val subscription = authRepository.getSubscription()
        assertNotNull(subscription)
        assertEquals(1, subscription!!.pendingPlans.size)
        assertEquals(YEARLY_PLAN_US, subscription.pendingPlans[0].productId)
        assertEquals("Yearly", subscription.pendingPlans[0].billingPeriod)
        assertEquals(2000000L, subscription.pendingPlans[0].effectiveAt)
        assertEquals("scheduled", subscription.pendingPlans[0].status)
    }

    @Test
    fun whenPurchaseFailedThenPurchaseCheckedAndWaitingEmit() = runTest {
        givenUserIsSignedIn()
        givenConfirmPurchaseFails()

        val flowTest: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(flowTest)

        val manager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )

        manager.currentPurchaseState.test {
            flowTest.emit(Purchased("validateToken", "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Waiting)
            cancelAndConsumeRemainingEvents()
        }

        manager.subscriptionStatus.test {
            flowTest.emit(Purchased("validateToken", "packageName"))
            assertEquals(WAITING, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseCanceledThenEmitCanceled() = runTest {
        val flowTest: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(flowTest)

        val manager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )

        manager.currentPurchaseState.test {
            flowTest.emit(Canceled)
            assertTrue(awaitItem() is CurrentPurchase.Canceled)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseFailedThenEmitFailure() = runTest {
        val flowTest: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(flowTest)

        val manager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )

        manager.currentPurchaseState.test {
            flowTest.emit(Failure("BILLING_UNAVAILABLE"))
            val result = awaitItem()
            assertTrue(result is CurrentPurchase.Failure)
            assertEquals("BILLING_UNAVAILABLE", (result as CurrentPurchase.Failure).message)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenGetAccessTokenIfUserIsSignedInThenReturnSuccess() = runTest {
        givenUserIsSignedIn()

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Success)
        val actualAccessToken = (result as AccessTokenResult.Success).accessToken
        assertEquals(FAKE_ACCESS_TOKEN_V2, actualAccessToken)
    }

    @Test
    fun whenGetAccessTokenIfUserIsSignedInThenReturnFailure() = runTest {
        givenUserIsNotSignedIn()

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
    }

    @Test
    fun whenGetAccessTokenIfAccessTokenIsExpiredThenGetNewTokenAndReturnSuccess() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Success)
        assertEquals("new access token", (result as AccessTokenResult.Success).accessToken)
    }

    @Test
    fun whenGetAccessTokenIfAccessTokenIsExpiredAndRefreshFailsThenGetNewTokenAndReturnFailure() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails()

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
    }

    @Test
    fun whenGetAccessTokenIfAccessTokenIsExpiredAndRefreshFailsWithAuthErrorThenGetNewTokenUsingStoreLoginAndReturnSuccess() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        givenPurchaseStored()
        givenStoreLoginSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Success)
        assertEquals("new access token", (result as AccessTokenResult.Success).accessToken)
        verify(pixelSender).reportAuthV2InvalidRefreshTokenDetected()
        verify(pixelSender).reportAuthV2InvalidRefreshTokenRecovered()
    }

    @Test
    fun whenGetAccessTokenIfAccessTokenIsExpiredAndRefreshFailsWithAuthErrorAndStoreRecoveryNotPossibleThenSignOutAndReturnFailure() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionExists()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        givenPurchaseStored()
        givenStoreLoginFails()

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        assertFalse(subscriptionsManager.isSignedIn())
        assertNull(authRepository.getAccessTokenV2())
        assertNull(authRepository.getRefreshTokenV2())
        assertNull(authRepository.getAccount())
        assertNull(authRepository.getSubscription())
        verify(pixelSender).reportAuthV2InvalidRefreshTokenDetected()
        verify(pixelSender).reportAuthV2InvalidRefreshTokenSignedOut()

        // Access token is invalid, so call to /logout can't succeed anyway.
        advanceUntilIdle()
        verify(authClient, never()).tryLogout(any())
    }

    @Test
    fun whenGetAccessTokenIfAccessTokenIsExpiredAndRefreshFailsWithUnknownAccountErrorThenSignOutAndReturnFailure() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionExists()
        givenAccessTokenIsExpired()

        // Simulating the scenario where account was removed from BE.
        givenV2AccessTokenRefreshFails(error = "unknown_account")

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)

        // Verify user was signed out.
        assertFalse(subscriptionsManager.isSignedIn())
        assertNull(authRepository.getAccessTokenV2())
        assertNull(authRepository.getRefreshTokenV2())
        assertNull(authRepository.getAccount())
        assertNull(authRepository.getSubscription())

        // Account doesn't exist, so there is no point in notifying BE about logout.
        advanceUntilIdle()
        verify(authClient, never()).tryLogout(any())

        // Store login has 0 chance of success when account doesn't exist, so there should be no attempt.
        verify(authClient, never()).authorize(any())
        verify(authClient, never()).storeLogin(any(), any(), any())

        // This isn't the case of invalid refresh token, so the related pixels should not be sent.
        verify(pixelSender, never()).reportAuthV2InvalidRefreshTokenDetected()
        verify(pixelSender, never()).reportAuthV2InvalidRefreshTokenSignedOut()
        verify(pixelSender, never()).reportAuthV2InvalidRefreshTokenRecovered()
    }

    @Test
    fun whenRefreshFailsWithErrorAndErrorCodeThenBothAreReportedToWideEvent() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(errorBody = """{"error":"invalid_token_request","error_code":2}""")

        subscriptionsManager.getAccessToken()

        verify(tokenRefreshWideEvent).onBackendErrorResponse(backendErrorResponse = "invalid_token_request", backendErrorCode = 2)
    }

    @Test
    fun whenRefreshFailsWithErrorCodeOutsideKnownRangeThenItIsReportedAsIs() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(errorBody = """{"error":"invalid_token_request","error_code":7}""")

        subscriptionsManager.getAccessToken()

        verify(tokenRefreshWideEvent).onBackendErrorResponse(backendErrorResponse = "invalid_token_request", backendErrorCode = 7)
    }

    @Test
    fun whenRefreshFailsWithNonNumericErrorCodeThenErrorIsStillHandled() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionExists()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(errorBody = """{"error":"unknown_account","error_code":"x"}""")

        subscriptionsManager.getAccessToken()

        verify(tokenRefreshWideEvent).onBackendErrorResponse(backendErrorResponse = "unknown_account", backendErrorCode = null)
        verify(tokenRefreshWideEvent).onUnknownAccountError()
        assertFalse(subscriptionsManager.isSignedIn())
    }

    @Test
    fun whenRefreshFailsWithErrorCodeOnlyThenItIsReportedAndStoreLoginIsAttempted() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(errorBody = """{"error_code":1}""")
        givenPurchaseStored()
        givenStoreLoginSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.getAccessToken()

        verify(tokenRefreshWideEvent).onBackendErrorResponse(backendErrorResponse = null, backendErrorCode = 1)
        assertTrue(result is AccessTokenResult.Success)
    }

    @Test
    fun whenRefreshFailsWithUnparseableBodyThenNoBackendErrorIsReported() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(errorBody = "not json")

        subscriptionsManager.getAccessToken()

        verify(tokenRefreshWideEvent, never()).onBackendErrorResponse(anyOrNull(), anyOrNull())
    }

    @Test
    fun whenRefreshSucceedsThenCrossProcessLockIsReleased() = runTest {
        val lockHandle = FakeLockHandle()
        val acquireResult = Result.success(lockHandle)
        whenever(crossProcessLock.acquire(any(), any())).thenReturn(acquireResult)
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Success)
        assertTrue(lockHandle.closed)
        verify(tokenRefreshWideEvent).onCrossProcessLockAcquired(acquireResult)
    }

    @Test
    fun whenRefreshFailsThenCrossProcessLockIsReleased() = runTest {
        val lockHandle = FakeLockHandle()
        whenever(crossProcessLock.acquire(any(), any())).thenReturn(Result.success(lockHandle))
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails()

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        assertTrue(lockHandle.closed)
    }

    @Test
    fun whenCrossProcessLockAcquisitionTimesOutThenRefreshStillRuns() = runTest {
        val acquireResult = Result.failure<Closeable>(timeoutCancellationException())
        whenever(crossProcessLock.acquire(any(), any())).thenReturn(acquireResult)
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Success)
        verify(tokenRefreshWideEvent).onCrossProcessLockAcquired(acquireResult)
    }

    @Test
    fun whenCrossProcessLockAcquisitionFailsThenRefreshStillRuns() = runTest {
        val acquireResult = Result.failure<Closeable>(IOException())
        whenever(crossProcessLock.acquire(any(), any())).thenReturn(acquireResult)
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Success)
        verify(tokenRefreshWideEvent).onCrossProcessLockAcquired(acquireResult)
    }

    @Test
    fun whenTokenRefreshesRunConcurrentlyThenTheyDoNotOverlap() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenValidateV2TokensSucceeds()
        whenever(authClient.getJwks()).thenReturn("fake jwks")

        var concurrentCalls = 0
        var maxConcurrentCalls = 0
        whenever(authClient.getTokens(any())).doSuspendableAnswer {
            concurrentCalls++
            maxConcurrentCalls = maxOf(maxConcurrentCalls, concurrentCalls)
            yield()
            concurrentCalls--
            TokenPair(FAKE_ACCESS_TOKEN_V2, FAKE_REFRESH_TOKEN_V2)
        }

        listOf(
            launch { subscriptionsManager.refreshAccessToken() },
            launch { subscriptionsManager.refreshAccessToken() },
        ).joinAll()

        assertEquals(1, maxConcurrentCalls)
    }

    @Test
    fun whenCallerIsCancelledMidRefreshThenRefreshCompletes() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenValidateV2TokensSucceeds()
        whenever(authClient.getJwks()).thenReturn("fake jwks")

        val tokenRequestStarted = CompletableDeferred<Unit>()
        val tokenRequestBlocker = CompletableDeferred<Unit>()
        whenever(authClient.getTokens(any())).doSuspendableAnswer {
            tokenRequestStarted.complete(Unit)
            tokenRequestBlocker.await()
            TokenPair("refreshed access token", "refreshed refresh token")
        }

        val job = launch { subscriptionsManager.refreshAccessToken() }
        tokenRequestStarted.await()
        job.cancel()
        tokenRequestBlocker.complete(Unit)
        job.join()
        advanceUntilIdle() // the refresh continues in the app scope after the caller is cancelled

        assertEquals("refreshed access token", authRepository.getAccessTokenV2()?.jwt)
        verify(tokenRefreshWideEvent).onSuccess()
    }

    @Test
    fun whenRefreshAccessTokenAndStoredTokenIsUsableThenReturnsStoredTokenWithoutRotating() = runTest {
        val lockHandle = FakeLockHandle()
        whenever(crossProcessLock.acquire(any(), any())).thenReturn(Result.success(lockHandle))
        givenSkipValidAccessTokenRefreshEnabled(true)
        givenUserIsSignedIn()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")
        val storedAccessToken = authRepository.getAccessTokenV2()

        val result = subscriptionsManager.refreshAccessToken()

        assertEquals(storedAccessToken, result)
        verify(authClient, never()).getTokens(any<String>())
        verify(crossProcessLock).acquire(any(), any())
        assertTrue(lockHandle.closed)
        verify(tokenRefreshWideEvent).onSkipped()
        verify(tokenRefreshWideEvent, never()).onSuccess()
        verify(tokenRefreshWideEvent, never()).onFailure(any())
    }

    @Test
    fun whenCrossProcessLockAcquisitionFailsAndStoredTokenIsUsableThenRefreshAccessTokenSkips() = runTest {
        whenever(crossProcessLock.acquire(any(), any())).thenReturn(Result.failure(timeoutCancellationException()))
        givenSkipValidAccessTokenRefreshEnabled(true)
        givenUserIsSignedIn()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")
        val storedAccessToken = authRepository.getAccessTokenV2()

        val result = subscriptionsManager.refreshAccessToken()

        assertEquals(storedAccessToken, result)
        verify(authClient, never()).getTokens(any<String>())
        verify(tokenRefreshWideEvent).onSkipped()
        verify(tokenRefreshWideEvent, never()).onSuccess()
    }

    @Test
    fun whenRefreshAccessTokenForcedAndStoredTokenIsUsableThenRotates() = runTest {
        givenSkipValidAccessTokenRefreshEnabled(true)
        givenUserIsSignedIn()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token", newRefreshToken = "new refresh token")

        val result = subscriptionsManager.refreshAccessToken(force = true)

        assertEquals("new access token", result.jwt)
        assertEquals("new refresh token", authRepository.getRefreshTokenV2()?.jwt)
        verify(authClient).getTokens(FAKE_REFRESH_TOKEN_V2)
        verify(tokenRefreshWideEvent).onSuccess()
    }

    @Test
    fun whenConcurrentRefreshesWithExpiredTokenThenRotatesOnceAndBothReturnNewToken() = runTest {
        givenSkipValidAccessTokenRefreshEnabled(true)
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")

        val results = listOf(
            async { subscriptionsManager.refreshAccessToken() },
            async { subscriptionsManager.refreshAccessToken() },
        ).awaitAll()

        assertEquals(listOf("new access token", "new access token"), results.map { it.jwt })
        verify(authClient, times(1)).getTokens(any<String>())
    }

    @Test
    fun whenSkipValidAccessTokenRefreshDisabledAndStoredTokenIsUsableThenRefreshAccessTokenRotates() = runTest {
        givenSkipValidAccessTokenRefreshEnabled(false)
        givenUserIsSignedIn()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.refreshAccessToken()

        assertEquals("new access token", result.jwt)
        verify(authClient).getTokens(FAKE_REFRESH_TOKEN_V2)
        verify(tokenRefreshWideEvent).onSuccess()
    }

    @Test
    fun whenGetAccessTokenAndStoredTokenIsExpiredThenReturnsRefreshedToken() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.getAccessToken()

        assertEquals("new access token", (result as AccessTokenResult.Success).accessToken)
        verify(authClient).getTokens(FAKE_REFRESH_TOKEN_V2)
    }

    @Test
    fun whenGetAccessTokenIfSignedInWithV1ThenExchangesTokenForV2AndReturnsTrue() = runTest {
        givenUserIsSignedIn(useAuthV2 = false)
        givenV1AccessTokenExchangeSuccess()

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Success)
        assertEquals(FAKE_ACCESS_TOKEN_V2, (result as AccessTokenResult.Success).accessToken)
        assertEquals(FAKE_ACCESS_TOKEN_V2, authRepository.getAccessTokenV2()?.jwt)
        assertEquals(FAKE_REFRESH_TOKEN_V2, authRepository.getRefreshTokenV2()?.jwt)
        assertNull(authRepository.getAccessToken())
        assertNull(authRepository.getAuthToken())
        verify(pixelSender).reportAuthV2MigrationSuccess()
    }

    @Test
    fun whenSubscriptionIsRefreshedAndUserSignedInWithV1ThenMigratesToAuthV2() = runTest {
        givenUserIsSignedIn(useAuthV2 = false)
        givenV1AccessTokenExchangeSuccess()

        whenever(subscriptionsService.subscription()).thenAnswer {
            runBlocking { subscriptionsManager.getAccessToken() } // the auth interceptor triggers the v1 -> v2 migration

            SubscriptionResponse(
                productId = MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1234,
                platform = "android",
                status = "Auto-Renewable",
                activeOffers = listOf(),
            )
        }

        subscriptionsManager.refreshSubscriptionData()

        assertEquals(FAKE_ACCESS_TOKEN_V2, authRepository.getAccessTokenV2()?.jwt)
        assertEquals(FAKE_REFRESH_TOKEN_V2, authRepository.getRefreshTokenV2()?.jwt)
        assertNull(authRepository.getAccessToken())
        assertNull(authRepository.getAuthToken())
        assertNotNull(subscriptionsManager.getSubscription())
    }

    @Test
    fun whenGetAccessTokenIfSignedInWithV1AndMigrationToV2FailsOnUnknownAccountErrorThenSignsOut() = runTest {
        givenUserIsSignedIn(useAuthV2 = false)
        givenV1AccessTokenExchangeFailsWithInvalidTokenError()

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        assertFalse(subscriptionsManager.isSignedIn())
        assertNull(authRepository.getAccessTokenV2())
        assertNull(authRepository.getRefreshTokenV2())
        assertNull(authRepository.getAccount())
        assertNull(authRepository.getSubscription())
        verify(pixelSender).reportAuthV2MigrationFailureInvalidToken()
    }

    @Test
    fun whenGetPortalAndUserSignedInReturnUrl() = runTest {
        givenUserIsSignedIn()
        givenUrlPortalSucceeds()

        assertEquals("example.com", subscriptionsManager.getPortalUrl())
    }

    @Test
    fun whenGetPortalAndUserIsNotSignedInReturnNull() = runTest {
        givenUserIsNotSignedIn()

        assertNull(subscriptionsManager.getPortalUrl())
    }

    @Test
    fun whenGetPortalFailsReturnNull() = runTest {
        givenUserIsSignedIn()
        givenUrlPortalFails()

        assertNull(subscriptionsManager.getPortalUrl())
    }

    @Test
    fun whenSignOutThenRequestLogoutWithAccessToken() = runTest {
        givenUserIsSignedIn()

        subscriptionsManager.signOut()
        advanceUntilIdle()

        verify(authClient).tryLogout(FAKE_ACCESS_TOKEN_V2)
    }

    @Test
    fun whenSignOutThenCallRepositorySignOut() = runTest {
        val mockRepo: AuthRepository = mock()
        whenever(playBillingManager.purchaseState).thenReturn(flowOf())
        val manager = RealSubscriptionsManager(
            subscriptionsService,
            mockRepo,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )
        manager.signOut()
        verify(mockRepo).clearTokens()
        verify(mockRepo).setSubscription(null)
        verify(mockRepo).setEntitlements(emptyList())
        verify(mockRepo).removeLocalPurchasedAt()
    }

    @Test
    fun whenSignOutEmitFalseForIsSignedIn() = runTest {
        givenSubscriptionExists()
        givenUserIsSignedIn()

        subscriptionsManager.isSignedIn.test {
            assertTrue(awaitItem())
            subscriptionsManager.signOut()
            assertFalse(awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSignOutThenEmitUnknown() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionExists()
        whenever(playBillingManager.purchaseState).thenReturn(flowOf())

        val manager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )

        manager.subscriptionStatus.test {
            assertEquals(AUTO_RENEWABLE, awaitItem())
            manager.signOut()
            assertEquals(UNKNOWN, awaitItem())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSignOutThenEmitEmptyEntitlements() = runTest {
        givenSubscriptionExists()
        givenUserIsSignedIn()

        subscriptionsManager.entitlements.test {
            assertFalse(expectMostRecentItem().isEmpty())
            subscriptionsManager.signOut()
            assertTrue(expectMostRecentItem().isEmpty())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseIsSuccessfulThenPixelIsSent() = runTest {
        givenUserIsSignedIn()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()

        whenever(playBillingManager.purchaseState).thenReturn(flowOf(Purchased("any", "any")))

        subscriptionsManager.currentPurchaseState.test {
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)

            verify(pixelSender).reportPurchaseSuccess(isFreeTrial = false)
            verify(pixelSender).reportSubscriptionActivated()
            verifyNoMoreInteractions(pixelSender)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseIsSuccessfulWithFreeTrialThenPixelIsSentWithFreeTrialTrue() = runTest {
        givenUserIsSignedIn()
        givenConfirmPurchaseSucceedsWithFreeTrial()
        givenV2AccessTokenRefreshSucceeds()

        whenever(playBillingManager.purchaseState).thenReturn(flowOf(Purchased("any", "any")))

        subscriptionsManager.currentPurchaseState.test {
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)

            verify(pixelSender).reportPurchaseSuccess(isFreeTrial = true)
            verify(pixelSender).reportSubscriptionActivated()

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSubscriptionIsRestoredOnPurchaseAttemptThenPixelIsSent() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        givenSubscriptionSucceedsWithEntitlements()

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.Recovered)

            verify(pixelSender).reportRestoreAfterPurchaseAttemptSuccess()
            verify(pixelSender).reportSubscriptionActivated()
            verifyNoMoreInteractions(pixelSender)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseFailsThenPixelIsSent() = runTest {
        givenUserIsSignedIn()
        givenConfirmPurchaseFails()

        whenever(playBillingManager.purchaseState).thenReturn(flowOf(Purchased("validateToken", "packageName")))

        subscriptionsManager.currentPurchaseState.test {
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Waiting)
            assertEquals(WAITING.statusName, authDataStore.status)
            verify(pixelSender).reportPurchaseFailureBackend()
            verifyNoMoreInteractions(pixelSender)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseFlowIfCreateAccountFailsThenPixelIsSent() = runTest {
        givenUserIsNotSignedIn()
        givenCreateAccountFails()

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.Failure)

            verify(pixelSender).reportPurchaseFailureAccountCreation()
            verify(pixelSender).reportPurchaseFailureOther("PURCHASE_EXCEPTION", "An error happened")
            verifyNoMoreInteractions(pixelSender)

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenGetSubscriptionOfferThenReturnValue() = runTest {
        authRepository.setFeatures(MONTHLY_PLAN_US, setOf(NETP))
        authRepository.setFeatures(YEARLY_PLAN_US, setOf(NETP))
        givenPlansAvailable(MONTHLY_PLAN_US, YEARLY_PLAN_US)

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        with(subscriptionOffers) {
            assertTrue(any { it.planId == MONTHLY_PLAN_US })
            assertEquals("1$", find { it.planId == MONTHLY_PLAN_US }?.pricingPhases?.first()?.formattedPrice)
            assertTrue(any { it.planId == YEARLY_PLAN_US })
            assertEquals("1$", find { it.planId == YEARLY_PLAN_US }?.pricingPhases?.first()?.formattedPrice)
            assertEquals(setOf(NETP), first().features)
        }
    }

    @Test
    fun whenGetSubscriptionOfferAndNoFeaturesThenReturnEmptyList() = runTest {
        authRepository.setFeatures(MONTHLY_PLAN_US, emptySet())
        authRepository.setFeatures(YEARLY_PLAN_US, emptySet())
        givenPlansAvailable(MONTHLY_PLAN_US, YEARLY_PLAN_US)

        assertEquals(emptyList<SubscriptionOfferDetails>(), subscriptionsManager.getSubscriptionOffer())
    }

    @Test
    fun whenGetSubscriptionOfferAndRowPlansAvailableThenReturnValue() = runTest {
        authRepository.setFeatures(MONTHLY_PLAN_ROW, setOf(NETP))
        authRepository.setFeatures(YEARLY_PLAN_ROW, setOf(NETP))
        givenPlansAvailable(MONTHLY_PLAN_ROW, YEARLY_PLAN_ROW)

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        with(subscriptionOffers) {
            assertTrue(any { it.planId == MONTHLY_PLAN_ROW })
            assertEquals("1$", find { it.planId == MONTHLY_PLAN_ROW }?.pricingPhases?.first()?.formattedPrice)
            assertTrue(any { it.planId == YEARLY_PLAN_ROW })
            assertEquals("1$", find { it.planId == YEARLY_PLAN_ROW }?.pricingPhases?.first()?.formattedPrice)
            assertEquals(setOf(NETP), first().features)
        }
    }

    @Test
    fun whenGetSubscriptionOfferWithTierMessagingEnabledThenReturnEntitlementsFromV2() = runTest {
        givenTierMessagingEnabled(true)
        authRepository.setFeaturesV2(
            MONTHLY_PLAN_US,
            setOf(Entitlement(name = "plus", product = NETP)),
        )
        authRepository.setFeaturesV2(
            YEARLY_PLAN_US,
            setOf(Entitlement(name = "plus", product = NETP)),
        )
        givenPlansAvailable(MONTHLY_PLAN_US, YEARLY_PLAN_US)

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        with(subscriptionOffers) {
            assertTrue(isNotEmpty())
            assertTrue(any { it.planId == MONTHLY_PLAN_US })
            assertTrue(any { it.planId == YEARLY_PLAN_US })
            assertEquals("plus", first().tier)
            assertEquals(setOf(Entitlement(name = "plus", product = NETP)), first().entitlements)
            assertEquals(setOf(NETP), first().features)
        }
    }

    @Test
    fun whenGetSubscriptionOfferWithTierMessagingEnabledAndV2EmptyThenFallbackToV1() = runTest {
        givenTierMessagingEnabled(true)
        // V2 is empty, but V1 has data
        authRepository.setFeatures(MONTHLY_PLAN_US, setOf(NETP))
        authRepository.setFeatures(YEARLY_PLAN_US, setOf(NETP))
        givenPlansAvailable(MONTHLY_PLAN_US, YEARLY_PLAN_US)

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        with(subscriptionOffers) {
            assertTrue(isNotEmpty())
            assertTrue(any { it.planId == MONTHLY_PLAN_US })
            // When falling back to V1, tier defaults to "plus"
            assertEquals("plus", first().tier)
            // Entitlements are created from V1 features with name="plus"
            assertEquals(setOf(Entitlement(name = "plus", product = NETP)), first().entitlements)
            assertEquals(setOf(NETP), first().features)
        }
    }

    @Test
    fun whenGetSubscriptionOfferWithTierMessagingDisabledThenUseV1Features() = runTest {
        givenTierMessagingEnabled(false)
        authRepository.setFeatures(MONTHLY_PLAN_US, setOf(NETP))
        authRepository.setFeatures(YEARLY_PLAN_US, setOf(NETP))
        givenPlansAvailable(MONTHLY_PLAN_US, YEARLY_PLAN_US)

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        with(subscriptionOffers) {
            assertTrue(isNotEmpty())
            assertTrue(any { it.planId == MONTHLY_PLAN_US })
            // When flag OFF, tier defaults to "plus"
            assertEquals("plus", first().tier)
            // Entitlements created from V1 features
            assertEquals(setOf(Entitlement(name = "plus", product = NETP)), first().entitlements)
            assertEquals(setOf(NETP), first().features)
        }
    }

    @Test
    fun whenGetSubscriptionOfferWithTierMessagingEnabledAndBothStoragesEmptyThenReturnEmptyList() = runTest {
        givenTierMessagingEnabled(true)
        // Both V1 and V2 are empty
        givenPlansAvailable(MONTHLY_PLAN_US, YEARLY_PLAN_US)

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        assertTrue(subscriptionOffers.isEmpty())
    }

    @Test
    fun whenGetSubscriptionOfferWithProTierFlagEnabledThenReturnProPlans() = runTest {
        givenAllowProTierPurchase(true)
        authRepository.setFeatures(MONTHLY_PLAN_US, setOf(NETP))
        authRepository.setFeatures(YEARLY_PLAN_US, setOf(NETP))
        authRepository.setFeatures(MONTHLY_PRO_PLAN_US, setOf(NETP))
        authRepository.setFeatures(YEARLY_PRO_PLAN_US, setOf(NETP))
        givenPlansAvailableForProducts(
            basicPlanIds = arrayOf(MONTHLY_PLAN_US, YEARLY_PLAN_US),
            proPlanIds = arrayOf(MONTHLY_PRO_PLAN_US, YEARLY_PRO_PLAN_US),
        )

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        with(subscriptionOffers) {
            assertTrue(any { it.planId == MONTHLY_PLAN_US })
            assertTrue(any { it.planId == YEARLY_PLAN_US })
            assertTrue(any { it.planId == MONTHLY_PRO_PLAN_US })
            assertTrue(any { it.planId == YEARLY_PRO_PLAN_US })
            assertEquals("plus", find { it.planId == MONTHLY_PLAN_US }?.tier)
            assertEquals("pro", find { it.planId == MONTHLY_PRO_PLAN_US }?.tier)
        }
    }

    @Test
    fun whenGetSubscriptionOfferWithProTierFlagDisabledThenDoNotReturnProPlans() = runTest {
        givenAllowProTierPurchase(false)
        authRepository.setFeatures(MONTHLY_PLAN_US, setOf(NETP))
        authRepository.setFeatures(YEARLY_PLAN_US, setOf(NETP))
        authRepository.setFeatures(MONTHLY_PRO_PLAN_US, setOf(NETP))
        authRepository.setFeatures(YEARLY_PRO_PLAN_US, setOf(NETP))
        givenPlansAvailableForProducts(
            basicPlanIds = arrayOf(MONTHLY_PLAN_US, YEARLY_PLAN_US),
            proPlanIds = arrayOf(MONTHLY_PRO_PLAN_US, YEARLY_PRO_PLAN_US),
        )

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        with(subscriptionOffers) {
            assertTrue(any { it.planId == MONTHLY_PLAN_US })
            assertTrue(any { it.planId == YEARLY_PLAN_US })
            assertFalse(any { it.planId == MONTHLY_PRO_PLAN_US })
            assertFalse(any { it.planId == YEARLY_PRO_PLAN_US })
        }
    }

    @Test
    fun whenGetSubscriptionOfferWithProTierFlagEnabledAndOnlyProPlansAvailableThenReturnOnlyProPlans() = runTest {
        givenAllowProTierPurchase(true)
        authRepository.setFeatures(MONTHLY_PRO_PLAN_US, setOf(NETP))
        authRepository.setFeatures(YEARLY_PRO_PLAN_US, setOf(NETP))
        givenPlansAvailableForProducts(
            basicPlanIds = emptyArray(),
            proPlanIds = arrayOf(MONTHLY_PRO_PLAN_US, YEARLY_PRO_PLAN_US),
        )

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        with(subscriptionOffers) {
            assertEquals(2, size)
            assertTrue(any { it.planId == MONTHLY_PRO_PLAN_US })
            assertTrue(any { it.planId == YEARLY_PRO_PLAN_US })
            assertTrue(all { it.tier == "pro" })
        }
    }

    @Test
    fun whenGetSubscriptionOfferWithProTierFlagDisabledAndOnlyProPlansAvailableThenReturnEmptyList() = runTest {
        givenAllowProTierPurchase(false)
        authRepository.setFeatures(MONTHLY_PRO_PLAN_US, setOf(NETP))
        authRepository.setFeatures(YEARLY_PRO_PLAN_US, setOf(NETP))
        givenPlansAvailableForProducts(
            basicPlanIds = emptyArray(),
            proPlanIds = arrayOf(MONTHLY_PRO_PLAN_US, YEARLY_PRO_PLAN_US),
        )

        val subscriptionOffers = subscriptionsManager.getSubscriptionOffer()

        assertTrue(subscriptionOffers.isEmpty())
    }

    @Test
    fun whenCanSupportEncryptionThenReturnTrue() = runTest {
        assertTrue(subscriptionsManager.canSupportEncryption())
    }

    @Test
    fun whenCanSupportEncryptionIfCannotThenReturnFalse() = runTest {
        val authDataStore: SubscriptionsDataStore = FakeSubscriptionsDataStore(supportEncryption = false)
        val authRepository = RealAuthRepository(authDataStore, coroutineRule.testDispatcherProvider, serpPromo, lazy { subscriptionsFeature })
        whenever(playBillingManager.purchaseState).thenReturn(flowOf())
        subscriptionsManager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            coroutineRule.testDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )

        assertFalse(subscriptionsManager.canSupportEncryption())
    }

    @Test
    fun whenNotSignedInThenIsSignedInReturnsFalse() = runTest {
        givenUserIsNotSignedIn()
        assertFalse(subscriptionsManager.isSignedIn.first())
    }

    @Test
    fun whenSignedInThenIsSignedInReturnsTrue() = runTest {
        givenUserIsSignedIn()
        assertTrue(subscriptionsManager.isSignedIn.first())
    }

    @Test
    fun whenEntitlementsExistAndSubscriptionIsInactiveThenEntitlementsReturnsEmptyList() = runTest {
        givenSubscriptionExists(status = INACTIVE)

        subscriptionsManager.entitlements.test {
            val entitlements = expectMostRecentItem()
            assertTrue(entitlements.isEmpty())
        }
    }

    @Test
    fun whenSubscriptionIsActiveThenEntitlementSetEmitsRawEntitlements() = runTest {
        givenSubscriptionExists()

        subscriptionsManager.entitlementSet.test {
            assertEquals(
                setOf(Entitlement(name = "subscriber", product = NetP.value)),
                expectMostRecentItem(),
            )
        }
    }

    @Test
    fun whenSubscriptionIsInactiveThenEntitlementSetEmitsEmpty() = runTest {
        givenSubscriptionExists(status = INACTIVE)

        subscriptionsManager.entitlementSet.test {
            assertTrue(expectMostRecentItem().isEmpty())
        }
    }

    @Test
    fun whenSignOutThenEntitlementSetReEmitsEmpty() = runTest {
        givenSubscriptionExists()
        givenUserIsSignedIn()

        subscriptionsManager.entitlementSet.test {
            assertFalse(expectMostRecentItem().isEmpty())
            subscriptionsManager.signOut()
            assertTrue(expectMostRecentItem().isEmpty())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenMultipleEntitlementsExistThenAllAreEmittedInSet() = runTest {
        givenSubscriptionExists()
        authRepository.setEntitlements(
            listOf(
                Entitlement(name = "plus", product = NetP.value),
                Entitlement(name = "pro", product = "Duck.ai"),
            ),
        )

        subscriptionsManager.entitlementSet.test {
            assertEquals(
                setOf(
                    Entitlement(name = "plus", product = NetP.value),
                    Entitlement(name = "pro", product = "Duck.ai"),
                ),
                expectMostRecentItem(),
            )
        }
    }

    @Test
    fun whenSubscriptionIsActiveThenGetCurrentEntitlementsReturnsStoredEntitlements() = runTest {
        givenSubscriptionExists()

        assertEquals(
            setOf(Entitlement(name = "subscriber", product = NetP.value)),
            subscriptionsManager.getCurrentEntitlements(),
        )
    }

    @Test
    fun whenSubscriptionIsInactiveThenGetCurrentEntitlementsReturnsEmpty() = runTest {
        givenSubscriptionExists(status = INACTIVE)

        assertTrue(subscriptionsManager.getCurrentEntitlements().isEmpty())
    }

    @Test
    fun whenStoreChangesWithoutManagerEmittingThenGetCurrentEntitlementsReturnsStoredEntitlements() = runTest {
        // A queued io dispatcher keeps the flow's background refresh from running before its cached value is
        // served, which is what a process other than the one that wrote the store experiences.
        val queuedIoDispatcherProvider = object : DispatcherProvider by coroutineRule.testDispatcherProvider {
            private val io = StandardTestDispatcher(testScheduler)
            override fun io(): CoroutineDispatcher = io
        }
        val manager = RealSubscriptionsManager(
            subscriptionsService,
            authRepository,
            playBillingManager,
            context,
            TestScope(),
            queuedIoDispatcherProvider,
            pixelSender,
            lazy { subscriptionsFeature },
            authClient,
            authJwtValidator,
            pkceGenerator,
            timeProvider,
            backgroundTokenRefresh,
            crossProcessLock,
            subscriptionPurchaseWideEvent,
            tokenRefreshWideEvent,
            subscriptionSwitchWideEvent,
            subscriptionUndoCancellationWideEvent,
            freeTrialConversionWideEvent,
            subscriptionRestoreWideEvent,
            vpnReminderNotificationScheduler,
            featureTogglesInventory,
            subscriptionOnboardingExperiments,
            backupTokenManager,
        )
        givenSubscriptionExists(status = INACTIVE)
        assertTrue(manager.entitlementSet.first().isEmpty())

        authDataStore.status = AUTO_RENEWABLE.statusName

        assertEquals(
            setOf(Entitlement(name = "subscriber", product = NetP.value)),
            manager.getCurrentEntitlements(),
        )
    }

    @Test
    fun whenValidateTokenFailsThenPixelIsSent() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()

        whenever(authClient.getTokens(any<String>()))
            .thenReturn(TokenPair(FAKE_ACCESS_TOKEN_V2, FAKE_REFRESH_TOKEN_V2))
        whenever(authClient.getJwks()).thenReturn("fake jwks")
        whenever(authJwtValidator.validateAccessToken(any<String>(), any<String>())).thenThrow(RuntimeException::class.java)
        whenever(authJwtValidator.validateRefreshToken(any<String>(), any<String>())).thenThrow(RuntimeException::class.java)

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        verify(pixelSender).reportAuthV2TokenValidationError()
    }

    @Test
    fun whenRefreshedAccessTokenFailsValidationThenOnlyAccessTokenFailureIsReportedToWideEvent() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds()
        val reason = TokenValidationFailureReason.Expired(clockSkew = 10.seconds)
        whenever(authJwtValidator.validateAccessToken(any(), any())).thenThrow(TokenValidationException(reason))

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        verify(tokenRefreshWideEvent).onAccessTokenValidationFailed(reason)
        verify(tokenRefreshWideEvent, never()).onRefreshTokenValidationFailed(any())
        verify(tokenRefreshWideEvent, never()).onTokensValidated()
        verify(tokenRefreshWideEvent).onFailure(isA<TokenValidationException>())
        verify(pixelSender).reportAuthV2TokenValidationError()
    }

    @Test
    fun whenRefreshedRefreshTokenFailsValidationThenOnlyRefreshTokenFailureIsReportedToWideEvent() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds()
        val reason = TokenValidationFailureReason.InvalidSignature
        whenever(authJwtValidator.validateRefreshToken(any(), any())).thenThrow(TokenValidationException(reason))

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        verify(tokenRefreshWideEvent).onRefreshTokenValidationFailed(reason)
        verify(tokenRefreshWideEvent, never()).onAccessTokenValidationFailed(any())
        verify(tokenRefreshWideEvent, never()).onTokensValidated()
        verify(tokenRefreshWideEvent).onFailure(isA<TokenValidationException>())
        verify(pixelSender).reportAuthV2TokenValidationError()
    }

    @Test
    fun whenStoreLoginTokensFailValidationThenTokenRefreshWideEventIsNotNotified() = runTest {
        givenUserIsNotSignedIn()
        givenPurchaseStored()
        givenStoreLoginSucceeds()
        whenever(authJwtValidator.validateAccessToken(any(), any()))
            .thenThrow(TokenValidationException(TokenValidationFailureReason.KeyNotFound))

        val result = subscriptionsManager.recoverSubscriptionFromStore()

        assertTrue(result is RecoverSubscriptionResult.Failure)
        verify(pixelSender).reportAuthV2TokenValidationError()
        verify(tokenRefreshWideEvent, never()).onAccessTokenValidationFailed(any())
        verify(tokenRefreshWideEvent, never()).onRefreshTokenValidationFailed(any())
    }

    @Test
    fun whenSignInV2TokensFailValidationThenTokenRefreshWideEventIsNotNotified() = runTest {
        givenUserIsNotSignedIn()
        givenValidateV2TokensSucceeds()
        whenever(authJwtValidator.validateRefreshToken(any(), any()))
            .thenThrow(TokenValidationException(TokenValidationFailureReason.Malformed))

        val result = runCatching { subscriptionsManager.signInV2(FAKE_ACCESS_TOKEN_V2, FAKE_REFRESH_TOKEN_V2) }

        assertTrue(result.exceptionOrNull() is TokenValidationException)

        verify(pixelSender).reportAuthV2TokenValidationError()
        verify(tokenRefreshWideEvent, never()).onAccessTokenValidationFailed(any())
        verify(tokenRefreshWideEvent, never()).onRefreshTokenValidationFailed(any())
    }

    @Test
    fun whenStoringTokenFailsThenPixelIsSent() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds()
        authDataStore.simluateAccessTokenV2StoreError = true

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        verify(pixelSender).reportAuthV2TokenStoreError()
    }

    @Test
    fun whenRefreshStartsThenStatusPlatformAndBackupStateArePassedToWideEvent() = runTest {
        givenUserIsSignedIn(accountExternalId = "1234")
        givenSubscriptionExists()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds()
        whenever(backupTokenManager.getState(accountExternalId = "1234")).thenReturn(BackupTokenState.STALE)

        subscriptionsManager.getAccessToken()

        verify(tokenRefreshWideEvent).onStart(
            subscriptionStatus = AUTO_RENEWABLE,
            subscriptionPlatform = "google",
            backupTokenState = BackupTokenState.STALE,
        )
    }

    @Test
    fun whenRefreshSucceedsThenBackupMintIsRequestedWithTheSpentRefreshToken() = runTest {
        givenUserIsSignedIn(accountExternalId = "1234")
        givenAccessTokenIsExpired()
        val spentRefreshToken = authRepository.getRefreshTokenV2()!!
        givenV2AccessTokenRefreshSucceeds(newRefreshToken = "new refresh token")

        subscriptionsManager.getAccessToken()

        verify(backupTokenManager).mintIfNeeded(spentRefreshToken = spentRefreshToken, accountExternalId = "1234")
    }

    @Test
    fun whenRejectedRefreshTokenIsRecoveredThroughStoreLoginThenNoBackupMintIsRequested() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        givenPurchaseStored()
        givenStoreLoginSucceeds()

        subscriptionsManager.getAccessToken()

        verify(backupTokenManager, never()).mintIfNeeded(spentRefreshToken = any(), accountExternalId = any())
    }

    @Test
    fun whenNewTokensFailToSaveThenNoBackupMintIsRequested() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds()
        authDataStore.simulateTokenCommitFailure = true

        subscriptionsManager.getAccessToken()

        verify(backupTokenManager, never()).mintIfNeeded(spentRefreshToken = any(), accountExternalId = any())
    }

    @Test
    fun whenRefreshTokenIsRejectedAndBackupRecoversThenUserStaysSignedInWithTheRecoveredTokens() = runTest {
        givenUserIsSignedIn(accountExternalId = "1234")
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        val recovered = givenBackupRecovers(accountExternalId = "1234")

        val result = subscriptionsManager.getAccessToken()

        assertEquals(recovered.tokens.accessToken, (result as AccessTokenResult.Success).accessToken)
        assertEquals(recovered.tokens.refreshToken, authRepository.getRefreshTokenV2()?.jwt)
        assertTrue(subscriptionsManager.isSignedInV2())
        verify(playBillingManager, never()).getLatestPurchase()
        verify(tokenRefreshWideEvent).onBackupRecovery(recovered)
        verify(pixelSender).reportAuthV2InvalidRefreshTokenRecovered()
        verify(pixelSender, never()).reportAuthV2InvalidRefreshTokenSignedOut()
    }

    @Test
    fun whenBackupRecoversThenSpentBackupIsDeletedAndNewOneIsMintedFromIt() = runTest {
        givenUserIsSignedIn(accountExternalId = "1234")
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        val recovered = givenBackupRecovers(accountExternalId = "1234")
        val storedBackup = BackupRefreshToken(
            jwt = recovered.spentBackupRefreshToken.jwt,
            expiresAt = recovered.spentBackupRefreshToken.expiresAt,
            accountExternalId = "1234",
            issuedAt = timeProvider.currentTime,
        )
        authRepository.saveBackupRefreshToken(storedBackup)

        subscriptionsManager.getAccessToken()

        assertNull(authRepository.getBackupRefreshToken())
        verify(backupTokenManager).mintIfNeeded(spentRefreshToken = recovered.spentBackupRefreshToken, accountExternalId = "1234")
    }

    @Test
    fun whenBackupRecoveryHitsNetworkErrorThenUserStaysSignedInAndStoreLoginIsNotAttempted() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        whenever(backupTokenManager.recover(any())).thenReturn(BackupRecoveryResult.Failure.NetworkError)

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        assertTrue(subscriptionsManager.isSignedInV2())
        verify(playBillingManager, never()).getLatestPurchase()
        verify(tokenRefreshWideEvent).onBackupRecovery(BackupRecoveryResult.Failure.NetworkError)
        verify(backupTokenManager, never()).mintIfNeeded(spentRefreshToken = any(), accountExternalId = any())
    }

    @Test
    fun whenBackupIsRejectedThenStoreLoginStillRecoversTheSession() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        whenever(backupTokenManager.recover(any())).thenReturn(BackupRecoveryResult.Failure.Rejected)
        givenPurchaseStored()
        givenStoreLoginSucceeds(newAccessToken = "new access token")

        val result = subscriptionsManager.getAccessToken()

        assertEquals("new access token", (result as AccessTokenResult.Success).accessToken)
        verify(tokenRefreshWideEvent).onBackupRecovery(BackupRecoveryResult.Failure.Rejected)
        verify(tokenRefreshWideEvent).onPlayLoginSuccess(billingConnect = BillingConnect.FLAG_OFF)
    }

    @Test
    fun whenAccountNoLongerExistsThenBackupRecoveryIsNotAttempted() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "unknown_account")

        subscriptionsManager.getAccessToken()

        verify(backupTokenManager, never()).recover(any())
    }

    @Test
    fun whenSigningInThenBackupIsCheckedAgainstTheNewAccount() = runTest {
        givenValidateV2TokensSucceeds()

        subscriptionsManager.signInV2(accessToken = FAKE_ACCESS_TOKEN_V2, refreshToken = FAKE_REFRESH_TOKEN_V2)

        verify(backupTokenManager).deleteIfAccountChanged(newAccountExternalId = "1234")
    }

    @Test
    fun whenRefreshSucceedsThenTokenSaveAndSuccessAreReportedToWideEvent() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds()

        subscriptionsManager.getAccessToken()

        verify(tokenRefreshWideEvent).onTokensSaved()
        verify(tokenRefreshWideEvent).onSuccess()
    }

    @Test
    fun whenRefreshSucceedsThenEntitlementsAndAccountAreSavedWithTheTokens() = runTest {
        givenUserIsSignedIn(accountExternalId = "5678")
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds(newRefreshToken = "new refresh token")

        subscriptionsManager.getAccessToken()

        assertEquals("new refresh token", authDataStore.refreshTokenV2)
        assertEquals("1234", authDataStore.externalId)
        assertEquals(listOf(Entitlement(product = NetP.value, name = "subscriber")), authRepository.getEntitlements())
    }

    @Test
    fun whenRefreshTokenIsMissingThenTokenReadFailureIsReportedToWideEvent() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        authDataStore.refreshTokenV2 = null

        runCatching { subscriptionsManager.refreshAccessToken() }

        verify(tokenRefreshWideEvent).onTokenReadFailed()
        verify(tokenRefreshWideEvent).onFailure(any<TokenStoreException>())
    }

    @Test
    fun whenRefreshIsRejectedAndRecoverySignsOutThenWideEventIsToldAboutTheSignOut() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionExists()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "invalid_token")
        givenPurchaseStored()
        givenStoreLoginFails()

        subscriptionsManager.getAccessToken()

        assertFalse(subscriptionsManager.isSignedIn())
        verify(tokenRefreshWideEvent).onSignOut()
    }

    @Test
    fun whenRefreshFailsWithUnknownAccountThenWideEventIsToldAboutTheSignOut() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshFails(error = "unknown_account")

        subscriptionsManager.getAccessToken()

        assertFalse(subscriptionsManager.isSignedIn())
        verify(tokenRefreshWideEvent).onSignOut()
    }

    @Test
    fun whenTokenCommitFailsThenTokenSaveFailureIsReportedAndOldTokensAreKept() = runTest {
        givenUserIsSignedIn()
        givenAccessTokenIsExpired()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")
        authDataStore.simulateTokenCommitFailure = true

        val result = subscriptionsManager.getAccessToken()

        assertTrue(result is AccessTokenResult.Failure)
        assertEquals(FAKE_REFRESH_TOKEN_V2, authDataStore.refreshTokenV2)
        assertEquals("1234", authDataStore.externalId)
        verify(tokenRefreshWideEvent).onTokenSaveFailed()
        verify(tokenRefreshWideEvent, never()).onTokensSaved()
        verify(pixelSender).reportAuthV2TokenStoreError()
    }

    @Test
    fun whenSignOutThenWideEventIsToldAboutTheSignOut() = runTest {
        givenUserIsSignedIn()

        subscriptionsManager.signOut()

        verify(tokenRefreshWideEvent).onSignOut()
    }

    private suspend fun givenUrlPortalSucceeds() {
        whenever(subscriptionsService.portal()).thenReturn(PortalResponse("example.com"))
    }

    private suspend fun givenUrlPortalFails() {
        val exception = "failure".toResponseBody("text/json".toMediaTypeOrNull())
        whenever(subscriptionsService.portal()).thenThrow(HttpException(Response.error<String>(400, exception)))
    }

    private suspend fun givenSubscriptionFails(httpResponseCode: Int = 400) {
        val exception = "failure".toResponseBody("text/json".toMediaTypeOrNull())
        whenever(subscriptionsService.subscription()).thenThrow(HttpException(Response.error<String>(httpResponseCode, exception)))
    }

    private suspend fun givenSubscriptionSucceedsWithoutEntitlements(status: String = "Auto-Renewable") {
        whenever(subscriptionsService.subscription()).thenReturn(
            SubscriptionResponse(
                productId = MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1234,
                platform = "android",
                status = status,
                activeOffers = listOf(),
            ),
        )
    }

    private suspend fun givenSubscriptionSucceedsWithEntitlements(status: String = "Auto-Renewable") {
        whenever(subscriptionsService.subscription()).thenReturn(
            SubscriptionResponse(
                productId = MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1234,
                platform = "android",
                status = status,
                activeOffers = listOf(),
            ),
        )
    }

    private fun givenUserIsNotSignedIn() {
        authDataStore.accessToken = null
        authDataStore.authToken = null
        authDataStore.accessTokenV2 = null
        authDataStore.accessTokenV2ExpiresAt = null
        authDataStore.refreshTokenV2 = null
        authDataStore.refreshTokenV2ExpiresAt = null
    }

    private fun givenUserIsSignedIn(useAuthV2: Boolean = true, accountExternalId: String = "1234") {
        if (useAuthV2) {
            authDataStore.accessTokenV2 = FAKE_ACCESS_TOKEN_V2
            authDataStore.accessTokenV2ExpiresAt = timeProvider.currentTime + Duration.ofHours(4)
            authDataStore.refreshTokenV2 = FAKE_REFRESH_TOKEN_V2
            authDataStore.refreshTokenV2ExpiresAt = timeProvider.currentTime + Duration.ofDays(30)
        } else {
            authDataStore.accessToken = "accessToken"
            authDataStore.authToken = "authToken"
        }
        authDataStore.externalId = accountExternalId
    }

    private suspend fun givenCreateAccountFails() {
        val exception = "account_failure".toResponseBody("text/json".toMediaTypeOrNull())
        whenever(authClient.authorize(any())).thenThrow(HttpException(Response.error<String>(400, exception)))
        whenever(authClient.createAccount(any())).thenThrow(HttpException(Response.error<String>(400, exception)))
    }

    private suspend fun givenCreateAccountSucceeds() {
        whenever(authClient.authorize(any())).thenReturn("fake session id")
        whenever(authClient.createAccount(any())).thenReturn("fake authorization code")
        whenever(authClient.getTokens(any(), any(), any()))
            .thenReturn(TokenPair(FAKE_ACCESS_TOKEN_V2, FAKE_REFRESH_TOKEN_V2))

        givenValidateV2TokensSucceeds()
    }

    private fun givenSubscriptionExists(status: SubscriptionStatus = AUTO_RENEWABLE) {
        authDataStore.platform = "google"
        authDataStore.productId = "productId"
        authDataStore.entitlements = """[{"product":"Network Protection", "name":"subscriber"}]"""
        authDataStore.status = status.statusName
        authDataStore.billingPeriod = "Monthly"
        authDataStore.startedAt = 1000L
        authDataStore.expiresOrRenewsAt = 1000L
    }

    private suspend fun givenStoreLoginFails() {
        val exception = "failure".toResponseBody("text/json".toMediaTypeOrNull())
        whenever(authClient.authorize(any())).thenThrow(HttpException(Response.error<String>(400, exception)))
        whenever(authClient.storeLogin(any(), any(), any())).thenThrow(HttpException(Response.error<String>(400, exception)))
    }

    private suspend fun givenPurchaseStored() {
        val purchase: Purchase = mock {
            whenever(it.signature).thenReturn("signature")
            whenever(it.originalJson).thenReturn("originalJson")
        }
        whenever(playBillingManager.products).thenReturn(emptyList())
        givenLatestPurchase(result = LatestPurchaseResult.Present(purchase))
    }

    private suspend fun givenActivePurchase(billingConnect: BillingConnect? = BillingConnect.FLAG_OFF) {
        val purchase: Purchase = mock {
            whenever(it.signature).thenReturn("signature")
            whenever(it.originalJson).thenReturn("originalJson")
        }
        givenLatestPurchase(result = LatestPurchaseResult.Present(purchase), billingConnect = billingConnect)
    }

    private suspend fun givenNoActivePurchase(billingConnect: BillingConnect? = BillingConnect.FLAG_OFF) {
        givenLatestPurchase(result = LatestPurchaseResult.Absent, billingConnect = billingConnect)
    }

    private suspend fun givenPurchaseInfoUnknown(
        cause: String = "billing_client_not_ready",
        billingConnect: BillingConnect? = BillingConnect.FLAG_OFF,
    ) {
        givenLatestPurchase(result = LatestPurchaseResult.Unknown(cause = cause), billingConnect = billingConnect)
    }

    private suspend fun givenLatestPurchase(
        result: LatestPurchaseResult,
        billingConnect: BillingConnect? = BillingConnect.FLAG_OFF,
    ) {
        whenever(playBillingManager.getLatestPurchase()).thenReturn(LatestPurchaseLookup(result = result, billingConnect = billingConnect))
    }

    private suspend fun givenStoreLoginSucceeds(newAccessToken: String = FAKE_ACCESS_TOKEN_V2) {
        whenever(authClient.authorize(any())).thenReturn("fake session id")
        whenever(authClient.storeLogin(any(), any(), any())).thenReturn("fake authorization code")
        whenever(authClient.getTokens(any(), any(), any()))
            .thenReturn(TokenPair(newAccessToken, FAKE_REFRESH_TOKEN_V2))
        whenever(authClient.getJwks()).thenReturn("fake jwks")

        givenValidateV2TokensSucceeds()
    }

    private suspend fun givenV1AccessTokenExchangeSuccess() {
        whenever(authClient.authorize(any())).thenReturn("fake session id")
        whenever(authClient.exchangeV1AccessToken(any(), any())).thenReturn("fake authorization code")
        whenever(authClient.getTokens(any(), any(), any())).thenReturn(TokenPair(FAKE_ACCESS_TOKEN_V2, FAKE_REFRESH_TOKEN_V2))
        whenever(authClient.getJwks()).thenReturn("fake jwks")
        givenValidateV2TokensSucceeds()
    }

    private suspend fun givenV1AccessTokenExchangeFailsWithInvalidTokenError() {
        whenever(authClient.getJwks()).thenReturn("fake jwks")
        whenever(authClient.authorize(any())).thenReturn("fake session id")
        val errorResponseBody = """{"error":"invalid_token"}""".toResponseBody("text/json".toMediaTypeOrNull())
        whenever(authClient.exchangeV1AccessToken(any(), any())).thenThrow(HttpException(Response.error<String>(400, errorResponseBody)))
    }

    private suspend fun givenConfirmPurchaseFails() {
        val exception = "account_failure".toResponseBody("text/json".toMediaTypeOrNull())
        whenever(subscriptionsService.confirm(any())).thenThrow(HttpException(Response.error<String>(400, exception)))
    }

    private suspend fun givenConfirmPurchaseReturnsNotActive() {
        whenever(subscriptionsService.confirm(any())).thenReturn(
            ConfirmationResponse(
                email = "test@duck.com",
                entitlements = listOf(),
                subscription = SubscriptionResponse(
                    productId = "id",
                    billingPeriod = "Monthly",
                    platform = "google",
                    status = "Expired",
                    startedAt = 1000000L,
                    expiresOrRenewsAt = 1000000L,
                    activeOffers = listOf(),
                ),
            ),
        )
    }

    private suspend fun givenConfirmPurchaseSucceeds() {
        whenever(subscriptionsService.confirm(any())).thenReturn(
            ConfirmationResponse(
                email = "test@duck.com",
                entitlements = listOf(
                    ConfirmationEntitlement(NetP.value, NetP.value),
                ),
                subscription = SubscriptionResponse(
                    productId = "id",
                    billingPeriod = "Monthly",
                    platform = "google",
                    status = "Auto-Renewable",
                    startedAt = 1000000L,
                    expiresOrRenewsAt = 1000000L,
                    activeOffers = listOf(),
                ),
            ),
        )
    }

    private suspend fun givenConfirmPurchaseSucceedsWithFreeTrial() {
        whenever(subscriptionsService.confirm(any())).thenReturn(
            ConfirmationResponse(
                email = "test@duck.com",
                entitlements = listOf(
                    ConfirmationEntitlement(NetP.value, NetP.value),
                ),
                subscription = SubscriptionResponse(
                    productId = "id",
                    billingPeriod = "Monthly",
                    platform = "google",
                    status = "Auto-Renewable",
                    startedAt = 1000000L,
                    expiresOrRenewsAt = 1000000L,
                    activeOffers = listOf(ActiveOfferResponse("Trial")),
                ),
            ),
        )
    }

    private suspend fun givenConfirmPurchaseSucceedsWithPendingPlan() {
        whenever(subscriptionsService.confirm(any())).thenReturn(
            ConfirmationResponse(
                email = "test@duck.com",
                entitlements = listOf(
                    ConfirmationEntitlement(NetP.value, NetP.value),
                ),
                subscription = SubscriptionResponse(
                    productId = MONTHLY_PLAN_US,
                    billingPeriod = "Monthly",
                    platform = "google",
                    status = "Auto-Renewable",
                    startedAt = 1000000L,
                    expiresOrRenewsAt = 1000000L,
                    activeOffers = listOf(),
                    pendingPlans = listOf(
                        PendingPlanResponse(
                            productId = YEARLY_PLAN_US,
                            billingPeriod = "Yearly",
                            effectiveAt = 2000000L,
                            status = "scheduled",
                            tier = "plus",
                        ),
                    ),
                ),
            ),
        )
    }

    private suspend fun givenV2AccessTokenRefreshSucceeds(
        newAccessToken: String = FAKE_ACCESS_TOKEN_V2,
        newRefreshToken: String = FAKE_REFRESH_TOKEN_V2,
    ) {
        whenever(authClient.getTokens(any()))
            .thenReturn(TokenPair(newAccessToken, newRefreshToken))
        whenever(authClient.getJwks()).thenReturn("fake jwks")

        givenValidateV2TokensSucceeds()
    }

    private suspend fun givenV2AccessTokenRefreshFails(
        error: String? = null,
        errorBody: String? = error?.let { """{"error":"$it"}""" },
    ) {
        val exception = if (errorBody != null) {
            val responseBody = errorBody.toResponseBody("text/json".toMediaTypeOrNull())
            HttpException(Response.error<Void>(400, responseBody))
        } else {
            RuntimeException()
        }
        whenever(authClient.getTokens(any())).thenThrow(exception)
    }

    private suspend fun givenValidateV2TokensSucceeds() {
        whenever(authClient.getJwks()).thenReturn("fake jwks")

        whenever(authJwtValidator.validateAccessToken(any(), any())).thenReturn(
            AccessTokenClaims(
                expiresAt = Instant.now() + Duration.ofHours(4),
                accountExternalId = "1234",
                email = null,
                entitlements = listOf(Entitlement(product = NetP.value, name = "subscriber")),
            ),
        )

        whenever(authJwtValidator.validateRefreshToken(any(), any())).thenReturn(
            RefreshTokenClaims(
                expiresAt = Instant.now() + Duration.ofDays(30),
                accountExternalId = "1234",
            ),
        )
    }

    private suspend fun givenBackupRecovers(accountExternalId: String): BackupRecoveryResult.Recovered {
        val accessTokenClaims = AccessTokenClaims(
            expiresAt = timeProvider.currentTime + Duration.ofHours(4),
            accountExternalId = accountExternalId,
            email = null,
            entitlements = listOf(Entitlement(product = NetP.value, name = "subscriber")),
        )
        val refreshTokenClaims = RefreshTokenClaims(
            expiresAt = timeProvider.currentTime + Duration.ofDays(30),
            accountExternalId = accountExternalId,
        )
        val recoveredTokens = ValidatedTokenPair(
            accessToken = "recovered access token",
            accessTokenClaims = accessTokenClaims,
            refreshToken = "recovered refresh token",
            refreshTokenClaims = refreshTokenClaims,
        )
        val spentBackupRefreshToken = RefreshToken(
            jwt = "backup refresh token",
            expiresAt = timeProvider.currentTime + Duration.ofDays(20),
        )
        val recovered = BackupRecoveryResult.Recovered(
            tokens = recoveredTokens,
            spentBackupRefreshToken = spentBackupRefreshToken,
        )
        whenever(backupTokenManager.recover(accountExternalId)).thenReturn(recovered)
        return recovered
    }

    private suspend fun givenAccessTokenIsExpired() {
        val accessToken = authRepository.getAccessTokenV2() ?: return
        authRepository.setAccessTokenV2(accessToken.copy(expiresAt = timeProvider.currentTime - Duration.ofHours(1)))
    }

    private fun givenPlansAvailable(vararg basePlanIds: String) {
        givenPlansAvailableForProducts(
            basicPlanIds = basePlanIds.filter { it in SubscriptionsConstants.LIST_OF_PLUS_PLANS }.toTypedArray(),
            proPlanIds = basePlanIds.filter { it in SubscriptionsConstants.LIST_OF_PRO_PLANS }.toTypedArray(),
        )
    }

    private fun givenPlansAvailableForProducts(
        basicPlanIds: Array<out String> = emptyArray(),
        proPlanIds: Array<out String> = emptyArray(),
    ) {
        val products = mutableListOf<ProductDetails>()

        if (basicPlanIds.isNotEmpty()) {
            val basicProductDetails: ProductDetails = mock { productDetails ->
                whenever(productDetails.productId).thenReturn(SubscriptionsConstants.BASIC_SUBSCRIPTION)

                val mockPricingPhase: PricingPhase = mock {
                    on { priceAmountMicros } doReturn 1000000
                    on { priceCurrencyCode } doReturn "USD"
                    on { formattedPrice } doReturn "1$"
                    on { billingPeriod } doReturn "P1M"
                }

                val pricingPhaseList: List<PricingPhase> = listOf(mockPricingPhase)

                val pricingPhases: PricingPhases = mock { pricingPhases ->
                    whenever(pricingPhases.pricingPhaseList).thenReturn(pricingPhaseList)
                }

                val offers = basicPlanIds.map { basePlanId ->
                    mock<SubscriptionOfferDetails> { offer ->
                        whenever(offer.basePlanId).thenReturn(basePlanId)
                        whenever(offer.pricingPhases).thenReturn(pricingPhases)
                    }
                }

                whenever(productDetails.subscriptionOfferDetails).thenReturn(offers)
            }
            products.add(basicProductDetails)
        }

        if (proPlanIds.isNotEmpty()) {
            val proProductDetails: ProductDetails = mock { productDetails ->
                whenever(productDetails.productId).thenReturn(ADVANCED_SUBSCRIPTION)

                val mockPricingPhase: PricingPhase = mock {
                    on { priceAmountMicros } doReturn 2000000
                    on { priceCurrencyCode } doReturn "USD"
                    on { formattedPrice } doReturn "2$"
                    on { billingPeriod } doReturn "P1M"
                }

                val pricingPhaseList: List<PricingPhase> = listOf(mockPricingPhase)

                val pricingPhases: PricingPhases = mock { pricingPhases ->
                    whenever(pricingPhases.pricingPhaseList).thenReturn(pricingPhaseList)
                }

                val offers = proPlanIds.map { basePlanId ->
                    mock<SubscriptionOfferDetails> { offer ->
                        whenever(offer.basePlanId).thenReturn(basePlanId)
                        whenever(offer.pricingPhases).thenReturn(pricingPhases)
                    }
                }

                whenever(productDetails.subscriptionOfferDetails).thenReturn(offers)
            }
            products.add(proProductDetails)
        }

        whenever(playBillingManager.products).thenReturn(products)
    }

    @Test
    fun whenSwitchSubscriptionPlanWithNoActiveSubscriptionThenEmitFailure() = runTest {
        givenUserIsSignedIn()
        givenNoActiveSubscription()

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.switchSubscriptionPlan(
                activity = mock(),
                planId = YEARLY_PLAN_US,
                offerId = null,
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )

            val item = awaitItem()
            assertTrue(item is CurrentPurchase.Failure)
            assertEquals("No active subscription found for switch", (item as CurrentPurchase.Failure).message)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanWithChangeThenPassChangeToWideEvent() = runTest {
        givenUserIsSignedIn()
        givenActiveSubscription()

        subscriptionsManager.switchSubscriptionPlan(
            activity = mock(),
            planId = YEARLY_PLAN_US,
            offerId = null,
            replacementMode = SubscriptionReplacementMode.DEFERRED,
            origin = "origin",
            change = "crossgrade",
        )

        verify(subscriptionSwitchWideEvent).onSwitchFlowStarted(
            context = eq("origin"),
            fromPlan = any(),
            toPlan = eq(YEARLY_PLAN_US),
            change = eq("crossgrade"),
        )
    }

    @Test
    fun whenSwitchSubscriptionPlanWithNoPurchaseTokenThenEmitFailure() = runTest {
        givenUserIsSignedIn()
        givenActiveSubscription()

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.switchSubscriptionPlan(
                activity = mock(),
                planId = YEARLY_PLAN_US,
                offerId = null,
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )

            val item = awaitItem()
            assertTrue(item is CurrentPurchase.Failure)
            assertEquals("No current purchase token found for switch", (item as CurrentPurchase.Failure).message)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanWithNoAccountThenEmitFailure() = runTest {
        givenUserIsSignedIn()
        givenActiveSubscription()
        givenPurchaseStored()
        whenever(playBillingManager.getLatestPurchaseToken()).thenReturn("validToken")
        authRepository.setAccount(null)

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.switchSubscriptionPlan(
                activity = mock(),
                planId = YEARLY_PLAN_US,
                offerId = null,
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )

            val item = awaitItem()
            assertTrue(item is CurrentPurchase.Failure)
            assertEquals("No account found for switch", (item as CurrentPurchase.Failure).message)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanWithUserNotSignedInThenEmitFailure() = runTest {
        givenActiveSubscription()

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.switchSubscriptionPlan(
                activity = mock(),
                planId = YEARLY_PLAN_US,
                offerId = null,
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )

            val item = awaitItem()
            assertTrue(item is CurrentPurchase.Failure)
            assertEquals("User not signed in for switch", (item as CurrentPurchase.Failure).message)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanWithInvalidPlanIdThenEmitFailure() = runTest {
        givenUserIsSignedIn()
        givenActiveSubscription()
        givenPurchaseStored()
        whenever(playBillingManager.getLatestPurchaseToken()).thenReturn("validToken")
        authRepository.setAccount(Account("test@test.com", "1234"))
        authRepository.setFeatures(MONTHLY_PLAN_US, setOf(NETP))
        givenPlansAvailable(MONTHLY_PLAN_US)

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.switchSubscriptionPlan(
                activity = mock(),
                planId = "invalid_plan",
                offerId = null,
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )

            val item = awaitItem()
            assertTrue(item is CurrentPurchase.Failure)
            assertTrue((item as CurrentPurchase.Failure).message.contains("Target plan not found"))
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanWithValidDataThenLaunchesSubscriptionUpdate() = runTest {
        givenUserIsSignedIn()
        givenActiveSubscription()
        givenPurchaseStored()
        whenever(playBillingManager.getLatestPurchaseToken()).thenReturn("validToken")
        authRepository.setAccount(Account("test@test.com", "1234"))
        authRepository.setFeatures(YEARLY_PLAN_US, setOf(NETP))
        givenPlansAvailable(YEARLY_PLAN_US)

        subscriptionsManager.switchSubscriptionPlan(
            activity = mock(),
            planId = YEARLY_PLAN_US,
            offerId = null,
            replacementMode = SubscriptionReplacementMode.DEFERRED,
        )

        verify(playBillingManager).launchSubscriptionUpdate(
            activity = any(),
            newPlanId = eq(YEARLY_PLAN_US),
            externalId = eq("1234"),
            newOfferId = isNull(),
            oldPurchaseToken = eq("validToken"),
            replacementMode = eq(SubscriptionReplacementMode.DEFERRED),
        )
    }

    @Test
    fun whenSwitchSubscriptionPlanConfirmedThenReportsSwitchAndEmitsPlanSwitchSuccess() = runTest {
        givenUserIsSignedIn()
        givenActiveSubscription(productId = MONTHLY_PLAN_US)
        givenPurchaseStored()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()
        whenever(playBillingManager.getLatestPurchaseToken()).thenReturn("validToken")
        authRepository.setAccount(Account("test@test.com", "1234"))
        authRepository.setFeatures(MONTHLY_PRO_PLAN_US, setOf(NETP))
        givenAllowProTierPurchase(true)
        givenPlansAvailable(MONTHLY_PRO_PLAN_US)

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.switchSubscriptionPlan(
                activity = mock(),
                planId = MONTHLY_PRO_PLAN_US,
                offerId = null,
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertEquals(CurrentPurchase.Success(isFreeTrial = false, isPlanSwitch = true), awaitItem())

            verify(authClient).getTokens(FAKE_REFRESH_TOKEN_V2)
            verify(pixelSender).reportSubscriptionSwitch()
            verify(pixelSender, never()).reportPurchaseSuccess(any())
            verify(pixelSender, never()).reportSubscriptionActivated()
            verify(subscriptionSwitchWideEvent).onPlayBillingSwitchSuccess()
            verify(subscriptionSwitchWideEvent).onSwitchConfirmationSuccess()
            verify(subscriptionPurchaseWideEvent, never()).onBillingFlowPurchaseSuccess()
            verify(subscriptionPurchaseWideEvent, never()).onPurchaseConfirmationSuccess()

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanFailsThenDoesNotReportPurchaseWideEvent() = runTest {
        val purchaseStateFlow = givenPlanSwitchStarted()

        subscriptionsManager.currentPurchaseState.test {
            purchaseStateFlow.emit(Failure("error"))
            assertTrue(awaitItem() is CurrentPurchase.Failure)

            verify(subscriptionSwitchWideEvent).onSwitchFailed("error")
            verify(subscriptionPurchaseWideEvent, never()).onBillingFlowPurchaseFailure(any())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanThrowsThenReportsExceptionClassToSwitchWideEvent() = runTest {
        whenever(playBillingManager.getLatestPurchaseToken()).thenThrow(IllegalStateException("boom"))
        givenUserIsSignedIn()
        givenActiveSubscription(productId = MONTHLY_PLAN_US)
        givenPlansAvailable(MONTHLY_PRO_PLAN_US)

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.switchSubscriptionPlan(
                activity = mock(),
                planId = MONTHLY_PRO_PLAN_US,
                offerId = null,
                replacementMode = SubscriptionReplacementMode.DEFERRED,
            )

            assertTrue(awaitItem() is CurrentPurchase.Failure)
            verify(subscriptionSwitchWideEvent).onSwitchFailed("IllegalStateException")

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanCancelledThenDoesNotReportPurchaseWideEvent() = runTest {
        val purchaseStateFlow = givenPlanSwitchStarted()

        subscriptionsManager.currentPurchaseState.test {
            purchaseStateFlow.emit(Canceled)
            assertTrue(awaitItem() is CurrentPurchase.Canceled)

            verify(subscriptionSwitchWideEvent).onUserCancelled()
            verify(subscriptionPurchaseWideEvent, never()).onPurchaseCancelledByUser()

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanConfirmFailsThenKeepsStatusAndDoesNotReportPurchaseFailure() = runTest {
        givenConfirmPurchaseFails()
        val purchaseStateFlow = givenPlanSwitchStarted()

        subscriptionsManager.currentPurchaseState.test {
            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Waiting)

            assertEquals(AUTO_RENEWABLE, authRepository.getSubscription()?.status)
            verify(pixelSender, never()).reportPurchaseFailureBackend()
            verify(subscriptionSwitchWideEvent).onSwitchConfirmationFailure("confirm_request_failed")
            verify(subscriptionSwitchWideEvent, never()).onSwitchFailed(any())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanConfirmReturnsNotActiveThenReportsSwitchConfirmationFailure() = runTest {
        givenConfirmPurchaseReturnsNotActive()
        givenV2AccessTokenRefreshSucceeds()
        val purchaseStateFlow = givenPlanSwitchStarted()

        subscriptionsManager.currentPurchaseState.test {
            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Waiting)

            verify(subscriptionSwitchWideEvent).onSwitchConfirmationFailure("confirm_not_active")
            verify(subscriptionSwitchWideEvent, never()).onSwitchConfirmationSuccess()
            assertNotEquals(WAITING, authRepository.getSubscription()?.status)
            verify(pixelSender, never()).reportPurchaseFailureBackend()

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseCancelledThenDoesNotReportSwitchWideEvent() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Canceled)
            assertTrue(awaitItem() is CurrentPurchase.Canceled)

            verify(subscriptionPurchaseWideEvent).onPurchaseCancelledByUser()
            verify(subscriptionSwitchWideEvent, never()).onUserCancelled()

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseFailsThenDoesNotReportSwitchWideEvent() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Failure("error"))
            assertTrue(awaitItem() is CurrentPurchase.Failure)

            verify(subscriptionPurchaseWideEvent).onBillingFlowPurchaseFailure("error")
            verify(subscriptionSwitchWideEvent, never()).onSwitchFailed(any())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSwitchSubscriptionPlanCancelledThenNextBillingResultIsReportedAsPurchase() = runTest {
        val purchaseStateFlow = givenPlanSwitchStarted()

        subscriptionsManager.currentPurchaseState.test {
            purchaseStateFlow.emit(Canceled)
            assertTrue(awaitItem() is CurrentPurchase.Canceled)

            purchaseStateFlow.emit(Failure("error"))
            assertTrue(awaitItem() is CurrentPurchase.Failure)

            verify(subscriptionSwitchWideEvent).onUserCancelled()
            verify(subscriptionSwitchWideEvent, never()).onSwitchFailed(any())
            verify(subscriptionPurchaseWideEvent).onBillingFlowPurchaseFailure("error")

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenRefreshSubscriptionDataAndPlanChangedThenReportsPlanChangedToSwitchWideEvent() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements()
        subscriptionsManager.refreshSubscriptionData()
        clearInvocations(subscriptionSwitchWideEvent)
        givenSubscriptionSucceedsWithPendingPlans()

        subscriptionsManager.refreshSubscriptionData()

        verify(subscriptionSwitchWideEvent).onSubscriptionUpdated(
            oldStatus = eq(AUTO_RENEWABLE),
            newStatus = eq(AUTO_RENEWABLE),
            planChanged = eq(true),
        )
    }

    @Test
    fun whenRefreshSubscriptionDataAndPlanUnchangedThenReportsPlanNotChangedToSwitchWideEvent() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements()
        subscriptionsManager.refreshSubscriptionData()
        clearInvocations(subscriptionSwitchWideEvent)

        subscriptionsManager.refreshSubscriptionData()

        verify(subscriptionSwitchWideEvent).onSubscriptionUpdated(
            oldStatus = eq(AUTO_RENEWABLE),
            newStatus = eq(AUTO_RENEWABLE),
            planChanged = eq(false),
        )
    }

    @Test
    fun whenUndoCancellationAndFlagDisabledThenNotEligible() = runTest {
        givenUndoSubscriptionCancellationEnabled(false)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenOwnedPurchase()

        val result = subscriptionsManager.undoSubscriptionCancellation(mock())

        assertEquals(UndoCancellationResult.NotEligible, result)
        verify(playBillingManager, never()).launchCancellationUndoFlow(any(), any(), any(), any())
    }

    @Test
    fun whenUndoCancellationAndSubscriptionAutoRenewableThenNotEligible() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription(status = AUTO_RENEWABLE)
        givenOwnedPurchase()

        val result = subscriptionsManager.undoSubscriptionCancellation(mock())

        assertEquals(UndoCancellationResult.NotEligible, result)
        verify(playBillingManager, never()).launchCancellationUndoFlow(any(), any(), any(), any())
        verify(subscriptionUndoCancellationWideEvent, never()).onFlowStarted(any(), any(), any())
    }

    @Test
    fun whenUndoCancellationAndPlatformNotGoogleThenNotEligible() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription(platform = "stripe")
        givenOwnedPurchase()

        val result = subscriptionsManager.undoSubscriptionCancellation(mock())

        assertEquals(UndoCancellationResult.NotEligible, result)
        verify(playBillingManager, never()).launchCancellationUndoFlow(any(), any(), any(), any())
    }

    @Test
    fun whenUndoCancellationAndNoPlayPurchaseThenNotEligible() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenNoActivePurchase()

        val result = subscriptionsManager.undoSubscriptionCancellation(mock())

        assertEquals(UndoCancellationResult.NotEligible, result)
        verify(playBillingManager, never()).launchCancellationUndoFlow(any(), any(), any(), any())
        verify(subscriptionUndoCancellationWideEvent).onFlowStarted(planId = MONTHLY_PLAN_US, isFreeTrial = false, expiresAt = 1234L)
        verify(subscriptionUndoCancellationWideEvent).onEligibilityChecked(canUndoInApp = false)
    }

    @Test
    fun whenUndoCancellationAndPlayPurchaseFromOtherAccountThenNotEligible() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenOwnedPurchase(externalId = "other")

        val result = subscriptionsManager.undoSubscriptionCancellation(mock())

        assertEquals(UndoCancellationResult.NotEligible, result)
        verify(playBillingManager, never()).launchCancellationUndoFlow(any(), any(), any(), any())
    }

    @Test
    fun whenUndoCancellationAndPlayPurchaseForOtherProductThenNotEligible() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenOwnedPurchase(product = SubscriptionsConstants.ADVANCED_SUBSCRIPTION)

        val result = subscriptionsManager.undoSubscriptionCancellation(mock())

        assertEquals(UndoCancellationResult.NotEligible, result)
        verify(playBillingManager, never()).launchCancellationUndoFlow(any(), any(), any(), any())
    }

    @Test
    fun whenUndoCancellationAndEligibleThenReplacesCancelledPurchaseWithoutProration() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenOwnedPurchase()

        val result = subscriptionsManager.undoSubscriptionCancellation(mock())

        assertEquals(UndoCancellationResult.Launched, result)
        verify(playBillingManager).launchCancellationUndoFlow(
            activity = any(),
            planId = eq(MONTHLY_PLAN_US),
            externalId = eq("1234"),
            oldPurchaseToken = eq("owned_purchase_token"),
        )
        verify(playBillingManager, never()).launchBillingFlow(any(), any(), any(), anyOrNull())
        verify(playBillingManager, never()).launchSubscriptionUpdate(any(), any(), any(), anyOrNull(), any(), any())
        verify(subscriptionUndoCancellationWideEvent).onFlowStarted(planId = MONTHLY_PLAN_US, isFreeTrial = false, expiresAt = 1234L)
        verify(subscriptionUndoCancellationWideEvent).onEligibilityChecked(canUndoInApp = true)
    }

    @Test
    fun whenUndoCancellationConfirmedThenEmitsCancellationUndoSuccessWithoutPurchasePixels() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenOwnedPurchase()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()
        val localPurchasedAt = authRepository.getLocalPurchasedAt()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.undoSubscriptionCancellation(mock())

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertEquals(CurrentPurchase.Success(isFreeTrial = false, isCancellationUndo = true), awaitItem())

            verify(pixelSender, never()).reportPurchaseSuccess(any())
            verify(pixelSender, never()).reportSubscriptionActivated()
            verify(pixelSender, never()).reportSubscriptionSwitch()
            verify(subscriptionPurchaseWideEvent, never()).onBillingFlowPurchaseSuccess()
            verify(subscriptionPurchaseWideEvent, never()).onPurchaseConfirmationSuccess()
            verify(subscriptionSwitchWideEvent, never()).onPlayBillingSwitchSuccess()
            verify(subscriptionSwitchWideEvent, never()).onSwitchConfirmationSuccess()
            verify(subscriptionUndoCancellationWideEvent).onBillingFlowPurchaseSuccess()
            verify(subscriptionUndoCancellationWideEvent).onConfirmationSuccess()
            assertEquals(localPurchasedAt, authRepository.getLocalPurchasedAt())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenUndoCancellationConfirmedWithFreeTrialThenDoesNotStartFreeTrial() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenOwnedPurchase()
        givenConfirmPurchaseSucceedsWithFreeTrial()
        givenV2AccessTokenRefreshSucceeds()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.undoSubscriptionCancellation(mock())

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertEquals(CurrentPurchase.Success(isFreeTrial = true, isCancellationUndo = true), awaitItem())

            verify(freeTrialConversionWideEvent, never()).onFreeTrialStarted(any())

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenUndoCancellationFailsThenDoesNotReportPurchaseOrSwitchWideEvents() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenOwnedPurchase()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.undoSubscriptionCancellation(mock())

            purchaseStateFlow.emit(Failure("error"))
            assertTrue(awaitItem() is CurrentPurchase.Failure)

            verify(subscriptionPurchaseWideEvent, never()).onBillingFlowPurchaseFailure(any())
            verify(subscriptionSwitchWideEvent, never()).onSwitchFailed(any())
            verify(subscriptionUndoCancellationWideEvent).onBillingFlowPurchaseFailure("error")

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenUndoCancellationCancelledThenDoesNotReportPurchaseOrSwitchWideEvents() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenOwnedPurchase()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.undoSubscriptionCancellation(mock())

            purchaseStateFlow.emit(Canceled)
            assertTrue(awaitItem() is CurrentPurchase.Canceled)

            verify(subscriptionPurchaseWideEvent, never()).onPurchaseCancelledByUser()
            verify(subscriptionSwitchWideEvent, never()).onUserCancelled()
            verify(subscriptionUndoCancellationWideEvent).onUserCancelled()

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenUndoCancellationConfirmFailsThenKeepsStatusAndDoesNotReportPurchaseFailure() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenOwnedPurchase()
        givenConfirmPurchaseFails()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            subscriptionsManager.undoSubscriptionCancellation(mock())

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Waiting)

            assertEquals(NOT_AUTO_RENEWABLE, authRepository.getSubscription()?.status)
            verify(pixelSender, never()).reportPurchaseFailureBackend()
            verify(subscriptionUndoCancellationWideEvent).onConfirmationFailure("confirm_request_failed")
            verify(subscriptionUndoCancellationWideEvent, never()).onConfirmationSuccess()

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenRefreshSubscriptionDataThenReportsStatusChangeToUndoCancellationWideEvent() = runTest {
        givenUserIsSignedIn()
        givenCancelledGoogleSubscription()
        givenSubscriptionSucceedsWithoutEntitlements()

        subscriptionsManager.refreshSubscriptionData()

        verify(subscriptionUndoCancellationWideEvent).onSubscriptionUpdated(
            oldStatus = NOT_AUTO_RENEWABLE,
            newStatus = AUTO_RENEWABLE,
        )
    }

    @Test
    fun whenPurchaseConfirmedThenDoesNotReportUndoCancellationWideEvent() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()
        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertTrue(awaitItem() is CurrentPurchase.Success)

            verify(subscriptionUndoCancellationWideEvent, never()).onBillingFlowPurchaseSuccess()
            verify(subscriptionUndoCancellationWideEvent, never()).onConfirmationSuccess()

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPurchaseConfirmedThenDoesNotReportSwitch() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithoutEntitlements(status = "Expired")
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchase()
            assertTrue(awaitItem() is CurrentPurchase.PreFlowInProgress)
            assertTrue(awaitItem() is CurrentPurchase.PreFlowFinished)

            purchaseStateFlow.emit(Purchased(purchaseToken = "purchaseToken", packageName = "packageName"))
            assertTrue(awaitItem() is CurrentPurchase.InProgress)
            assertEquals(CurrentPurchase.Success(isFreeTrial = false, isPlanSwitch = false), awaitItem())

            verify(authClient).getTokens(FAKE_REFRESH_TOKEN_V2)
            verify(pixelSender, never()).reportSubscriptionSwitch()
            verify(pixelSender).reportPurchaseSuccess(isFreeTrial = false)
            verify(pixelSender).reportSubscriptionActivated()
            verify(subscriptionPurchaseWideEvent).onBillingFlowPurchaseSuccess()
            verify(subscriptionPurchaseWideEvent).onPurchaseConfirmationSuccess()
            verify(subscriptionSwitchWideEvent, never()).onPlayBillingSwitchSuccess()
            verify(subscriptionSwitchWideEvent, never()).onSwitchConfirmationSuccess()

            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenSyncPurchaseThenConfirmedOnceWithPackageNameAndTokenOnly() = runTest {
        nativeToggles = listOf(nativeExperiment(name = "nativeExperiment", cohort = "control"))
        givenFixedPayment()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")

        assertEquals(PurchaseSyncResult.SYNCED, subscriptionsManager.syncPurchase("owned_purchase_token"))

        verify(subscriptionsService).confirm(ConfirmationBody(packageName = "packageName", purchaseToken = "owned_purchase_token"))
        assertSubscriptionSynced()
    }

    @Test
    fun whenSyncPurchaseThenRunningCollectorsGetStatusAndEntitlementsOnlyAfterTokenRefresh() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()
        val tokenRequested = CompletableDeferred<Unit>()
        val tokenResponse = CompletableDeferred<TokenPair>()
        whenever(authClient.getTokens(any())).doSuspendableAnswer {
            tokenRequested.complete(Unit)
            tokenResponse.await()
        }

        turbineScope {
            val entitlements = subscriptionsManager.entitlements.testIn(backgroundScope)
            val statuses = subscriptionsManager.subscriptionStatus.testIn(backgroundScope)
            assertTrue(entitlements.awaitItem().isEmpty())
            assertEquals(INACTIVE, statuses.awaitItem())

            val sync = launch { subscriptionsManager.syncPurchase("owned_purchase_token") }
            tokenRequested.await()
            assertEquals(AUTO_RENEWABLE, authRepository.getStatus())
            entitlements.expectNoEvents()
            statuses.expectNoEvents()

            tokenResponse.complete(TokenPair(accessToken = "new access token", refreshToken = "new refresh token"))
            sync.join()
            assertEquals(listOf(NetP), entitlements.awaitItem())
            assertEquals(AUTO_RENEWABLE, statuses.awaitItem())
        }
    }

    @Test
    fun whenSyncPurchaseAndSignedOutThenNotConfirmed() = runTest {
        givenFixedPayment()
        givenUserIsNotSignedIn()

        assertEquals(PurchaseSyncResult.NOT_THIS_ACCOUNT, subscriptionsManager.syncPurchase("owned_purchase_token"))

        verify(subscriptionsService, never()).confirm(any())
    }

    @Test
    fun whenSyncPurchaseAndPurchaseFromOtherAccountThenNotConfirmed() = runTest {
        givenFixedPayment()
        givenOwnedPurchase(externalId = "other")

        assertEquals(PurchaseSyncResult.NOT_THIS_ACCOUNT, subscriptionsManager.syncPurchase("owned_purchase_token"))

        verify(subscriptionsService, never()).confirm(any())
    }

    @Test
    fun whenSyncPurchaseAndTokenIsNotTheLatestPurchaseThenNotConfirmed() = runTest {
        givenFixedPayment()

        assertEquals(PurchaseSyncResult.PURCHASE_NOT_FOUND, subscriptionsManager.syncPurchase("other_purchase_token"))

        verify(subscriptionsService, never()).confirm(any())
    }

    @Test
    fun whenSignedOutWhileConfirmingThenSyncStoresNothing() = runTest {
        givenFixedPayment()
        whenever(subscriptionsService.confirm(any())).thenAnswer {
            runBlocking { subscriptionsManager.signOut(invalidateTokens = false) }
            activeConfirmation()
        }

        assertEquals(PurchaseSyncResult.NOT_THIS_ACCOUNT, subscriptionsManager.syncPurchase("owned_purchase_token"))

        verify(subscriptionsService).confirm(any())
        assertNull(authRepository.getSubscription())
    }

    @Test
    fun whenAccountChangesWhileConfirmingThenSyncStoresNothing() = runTest {
        givenFixedPayment()
        whenever(subscriptionsService.confirm(any())).thenAnswer {
            authDataStore.externalId = "other"
            activeConfirmation()
        }

        assertEquals(PurchaseSyncResult.NOT_THIS_ACCOUNT, subscriptionsManager.syncPurchase("owned_purchase_token"))

        verify(subscriptionsService).confirm(any())
        assertEquals(INACTIVE, authRepository.getStatus())
    }

    @Test
    fun whenLatestPurchaseChangesBetweenAttemptsThenSyncStops() = runTest {
        givenFixedPayment()
        whenever(subscriptionsService.confirm(any())).thenAnswer {
            runBlocking { givenOwnedPurchase(externalId = "other") }
            throw RuntimeException()
        }

        assertEquals(PurchaseSyncResult.NOT_THIS_ACCOUNT, subscriptionsManager.syncPurchase("owned_purchase_token"))

        verify(subscriptionsService).confirm(any())
    }

    @Test
    fun whenSyncPurchaseAndConfirmFailsOnceThenRetriedAndSynced() = runTest {
        givenFixedPayment()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")
        whenever(subscriptionsService.confirm(any())).thenThrow(RuntimeException()).thenReturn(activeConfirmation())

        subscriptionsManager.syncPurchase("owned_purchase_token")

        verify(subscriptionsService, times(2)).confirm(any())
        assertSubscriptionSynced()
    }

    @Test
    fun whenSyncPurchaseAndConfirmAlwaysFailsThenStopsAfterThreeAttemptsAndStatusKept() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseFails()

        subscriptionsManager.currentPurchaseState.test {
            assertEquals(PurchaseSyncResult.FAILED, subscriptionsManager.syncPurchase("owned_purchase_token"))
            expectNoEvents()
        }

        verify(subscriptionsService, times(3)).confirm(any())
        assertEquals(INACTIVE, authRepository.getStatus())
        verifyNoInteractions(pixelSender)
    }

    @Test
    fun whenSyncPurchaseAndTokenRefreshFailsOnceThenRetriedAndEntitlementsArrive() = runTest {
        subscriptionsManager = managerWithSupervisedScope()
        givenFixedPayment()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()
        val newTokens = TokenPair(accessToken = "new access token", refreshToken = "new refresh token")
        whenever(authClient.getTokens(any())).thenThrow(RuntimeException()).thenReturn(newTokens)

        subscriptionsManager.entitlements.test {
            assertTrue(awaitItem().isEmpty())

            subscriptionsManager.syncPurchase("owned_purchase_token")

            assertEquals(listOf(NetP), awaitItem())
        }
        assertSubscriptionSynced()
    }

    @Test
    fun whenSyncPurchaseSucceedsThenNothingReportedAsPurchase() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseSucceedsWithFreeTrial()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")

        subscriptionsManager.syncPurchase("owned_purchase_token")

        assertSubscriptionSynced()
        verifyNoInteractions(pixelSender)
        verifyNoInteractions(subscriptionPurchaseWideEvent)
        verifyNoInteractions(subscriptionSwitchWideEvent)
        verifyNoInteractions(subscriptionUndoCancellationWideEvent)
        verifyNoInteractions(freeTrialConversionWideEvent)
    }

    @Test
    fun whenSyncPurchaseCalledTwiceAtOnceThenConfirmedOnce() = runTest {
        givenFixedPayment()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")
        val confirmation = CompletableDeferred<ConfirmationResponse>()
        whenever(subscriptionsService.confirm(any())).doSuspendableAnswer { confirmation.await() }

        val syncs = List(2) { async { subscriptionsManager.syncPurchase("owned_purchase_token") } }
        advanceUntilIdle()
        confirmation.complete(activeConfirmation())
        assertEquals(setOf(PurchaseSyncResult.SYNCED, PurchaseSyncResult.ALREADY_RUNNING), syncs.awaitAll().toSet())

        verify(subscriptionsService).confirm(any())
        assertSubscriptionSynced()
    }

    @Test
    fun whenCallerIsCancelledMidSyncThenSyncCompletes() = runTest {
        givenFixedPayment()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")
        val confirmRequested = CompletableDeferred<Unit>()
        val confirmation = CompletableDeferred<ConfirmationResponse>()
        whenever(subscriptionsService.confirm(any())).doSuspendableAnswer {
            confirmRequested.complete(Unit)
            confirmation.await()
        }

        val sync = launch { subscriptionsManager.syncPurchase("owned_purchase_token") }
        confirmRequested.await()
        sync.cancel()
        confirmation.complete(activeConfirmation())
        sync.join()
        advanceUntilIdle()

        assertSubscriptionSynced()
    }

    @Test
    fun whenRefreshAnswerArrivesAfterActiveSyncThenOldStatusIsDiscarded() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")
        val refreshAnswer = givenRefreshAnswerIsDelayed()

        subscriptionsManager.subscriptionStatus.test {
            assertEquals(INACTIVE, awaitItem())
            val refresh = launch { subscriptionsManager.refreshSubscriptionData() }
            advanceUntilIdle()
            subscriptionsManager.syncPurchase("owned_purchase_token")
            assertEquals(AUTO_RENEWABLE, awaitItem())

            refreshAnswer.complete(subscriptionResponse(status = "Inactive"))
            refresh.join()

            expectNoEvents()
        }
        assertSubscriptionSynced()
        verifyNoInteractions(subscriptionPurchaseWideEvent, freeTrialConversionWideEvent)
    }

    @Test
    fun whenRefreshStartsAfterActiveSyncThenItsStatusIsStored() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds()
        subscriptionsManager.syncPurchase("owned_purchase_token")
        givenSubscriptionSucceedsWithoutEntitlements(status = "Inactive")

        subscriptionsManager.refreshSubscriptionData()

        assertEquals(INACTIVE, authRepository.getStatus())
    }

    @Test
    fun whenRefreshAnswerArrivesAfterInactiveSyncThenItsStatusIsStored() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseReturnsNotActive()
        givenV2AccessTokenRefreshSucceeds()
        val refreshAnswer = givenRefreshAnswerIsDelayed()

        val refresh = launch { subscriptionsManager.refreshSubscriptionData() }
        advanceUntilIdle()
        subscriptionsManager.syncPurchase("owned_purchase_token")
        refreshAnswer.complete(subscriptionResponse(status = "Auto-Renewable"))
        refresh.join()

        assertEquals(AUTO_RENEWABLE, authRepository.getStatus())
    }

    @Test
    fun whenSyncFailsDuringRefreshThenRefreshStatusIsStored() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseFails()
        val refreshAnswer = givenRefreshAnswerIsDelayed()

        val refresh = launch { subscriptionsManager.refreshSubscriptionData() }
        advanceUntilIdle()
        subscriptionsManager.syncPurchase("owned_purchase_token")
        verify(subscriptionsService, times(3)).confirm(any())
        refreshAnswer.complete(subscriptionResponse(status = "Auto-Renewable"))
        refresh.join()

        assertEquals(AUTO_RENEWABLE, authRepository.getStatus())
    }

    @Test
    fun whenPaymentRecoveredThenSyncedWithoutPurchaseStatePixelsOrWideEvents() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")
        val purchaseStateFlow = MutableSharedFlow<PurchaseState>()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchaseStateFlow.emit(PurchaseState.PaymentRecovered(purchaseToken = "owned_purchase_token"))
            advanceUntilIdle()

            expectNoEvents()
        }

        verify(subscriptionsService).confirm(ConfirmationBody(packageName = "packageName", purchaseToken = "owned_purchase_token"))
        assertSubscriptionSynced()
        verifyNoInteractions(pixelSender, subscriptionPurchaseWideEvent)
    }

    @Test
    fun whenPaymentRecoveredAndConfirmAlwaysFailsThenStatusIsNotWaiting() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseFails()
        val purchaseStateFlow = MutableSharedFlow<PurchaseState>()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.currentPurchaseState.test {
            purchaseStateFlow.emit(PurchaseState.PaymentRecovered(purchaseToken = "owned_purchase_token"))
            advanceUntilIdle()

            expectNoEvents()
        }

        verify(subscriptionsService, times(3)).confirm(any())
        assertEquals(INACTIVE, authRepository.getStatus())
        verifyNoInteractions(pixelSender, subscriptionPurchaseWideEvent)
    }

    @Test
    fun whenPurchaseLookupAlwaysThrowsThenSyncReturnsAndNextSyncStillRuns() = runTest {
        givenFixedPayment()
        givenConfirmPurchaseSucceeds()
        givenV2AccessTokenRefreshSucceeds(newAccessToken = "new access token")
        val lookup = playBillingManager.getLatestPurchase()
        whenever(playBillingManager.getLatestPurchase())
            .thenThrow(RuntimeException(), RuntimeException(), RuntimeException())
            .thenReturn(lookup)

        assertEquals(PurchaseSyncResult.FAILED, subscriptionsManager.syncPurchase("owned_purchase_token"))
        verify(subscriptionsService, never()).confirm(any())

        subscriptionsManager.syncPurchase("owned_purchase_token")
        assertSubscriptionSynced()
    }

    @Test
    fun whenBlackFridayOfferAvailableWithFeatureFlagEnabledThenReturnTrue() = runTest {
        givenBlackFridayFeatureFlagEnabled(true)

        val result = subscriptionsManager.blackFridayOfferAvailable()

        assertTrue(result)
    }

    @Test
    fun whenBlackFridayOfferAvailableWithFeatureFlagDisabledThenReturnFalse() = runTest {
        givenBlackFridayFeatureFlagEnabled(false)

        val result = subscriptionsManager.blackFridayOfferAvailable()

        assertFalse(result)
    }

    @SuppressLint("DenyListedApi")
    private fun givenBlackFridayFeatureFlagEnabled(value: Boolean) {
        subscriptionsFeature.blackFridayOffer2025().setRawStoredState(State(remoteEnableState = value))
    }

    @SuppressLint("DenyListedApi")
    private fun givenSkipValidAccessTokenRefreshEnabled(value: Boolean) {
        subscriptionsFeature.skipValidAccessTokenRefresh().setRawStoredState(State(remoteEnableState = value))
    }

    @Test
    fun whenRefreshSubscriptionDataWithPendingPlansThenStoresPendingPlans() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithPendingPlans()

        subscriptionsManager.refreshSubscriptionData()

        val subscription = subscriptionsManager.getSubscription()
        assertNotNull(subscription)
        assertEquals(1, subscription!!.pendingPlans.size)
        assertEquals("ddg-privacy-pro-yearly-renews-us", subscription.pendingPlans[0].productId)
        assertEquals(SubscriptionTier.PLUS, subscription.pendingPlans[0].tier)
        assertTrue(subscription.hasPendingChange)
    }

    @Test
    fun whenRefreshSubscriptionDataWithPlanCountryThenStoresPlanCountry() = runTest {
        givenUserIsSignedIn()
        whenever(subscriptionsService.subscription()).thenReturn(
            SubscriptionResponse(
                productId = MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1234,
                platform = "stripe",
                status = "Auto-Renewable",
                activeOffers = listOf(),
                planCountry = "DE",
            ),
        )

        subscriptionsManager.refreshSubscriptionData()

        assertEquals("DE", subscriptionsManager.getSubscription()!!.planCountry)
    }

    @Test
    fun whenRefreshSubscriptionDataWithNoPendingPlansThenStoresEmptyList() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithNoPendingPlans()

        subscriptionsManager.refreshSubscriptionData()

        val subscription = subscriptionsManager.getSubscription()
        assertNotNull(subscription)
        assertTrue(subscription!!.pendingPlans.isEmpty())
        assertFalse(subscription.hasPendingChange)
    }

    @Test
    fun whenSubscriptionHasPendingPlanThenEffectiveTierReflectsPendingTier() = runTest {
        givenUserIsSignedIn()
        givenSubscriptionSucceedsWithPendingPlans()

        subscriptionsManager.refreshSubscriptionData()

        val subscription = subscriptionsManager.getSubscription()
        assertNotNull(subscription)
        // Current tier is based on productId
        assertEquals(SubscriptionTier.PLUS, subscription!!.tier)
        // Effective tier reflects the pending plan's tier
        assertEquals(SubscriptionTier.PLUS, subscription.effectiveTier)
    }

    private suspend fun givenSubscriptionSucceedsWithPendingPlans() {
        whenever(subscriptionsService.subscription()).thenReturn(
            SubscriptionResponse(
                productId = MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1234,
                platform = "android",
                status = "Auto-Renewable",
                activeOffers = listOf(),
                pendingPlans = listOf(
                    PendingPlanResponse(
                        productId = "ddg-privacy-pro-yearly-renews-us",
                        billingPeriod = "yearly",
                        effectiveAt = 1700000000000L,
                        status = "scheduled",
                        tier = "plus",
                    ),
                ),
            ),
        )
    }

    private suspend fun givenSubscriptionSucceedsWithNoPendingPlans() {
        whenever(subscriptionsService.subscription()).thenReturn(
            SubscriptionResponse(
                productId = MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1234,
                platform = "android",
                status = "Auto-Renewable",
                activeOffers = listOf(),
                pendingPlans = emptyList(),
            ),
        )
    }

    private suspend fun purchase(
        planId: String = "",
        offerId: String? = null,
        experiments: List<Experiment> = emptyList(),
        legacyExperiment: Experiment? = null,
    ) {
        subscriptionsManager.purchase(
            mock(),
            planId = planId,
            offerId = offerId,
            experiments = PurchaseExperiments(experiments = experiments, legacyExperiment = legacyExperiment),
            origin = null,
        )
    }

    @SuppressLint("DenyListedApi")
    private fun givenTierMessagingEnabled(value: Boolean) {
        subscriptionsFeature.tierMessagingEnabled().setRawStoredState(State(remoteEnableState = value))
    }

    @SuppressLint("DenyListedApi")
    private fun givenAllowProTierPurchase(value: Boolean) {
        subscriptionsFeature.allowProTierPurchase().setRawStoredState(State(remoteEnableState = value))
    }

    private suspend fun givenActiveSubscription(productId: String = "ddg_privacy_pro") {
        authRepository.setSubscription(
            Subscription(
                productId = productId,
                billingPeriod = "P1M",
                startedAt = 1234L,
                expiresOrRenewsAt = 1234L,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = emptyList(),
            ),
        )
    }

    @SuppressLint("DenyListedApi")
    private fun givenUndoSubscriptionCancellationEnabled(value: Boolean) {
        subscriptionsFeature.undoSubscriptionCancellationAllLanguages().setRawStoredState(State(remoteEnableState = value))
    }

    private suspend fun givenPlanSwitchStarted(): MutableSharedFlow<PurchaseState> {
        givenUserIsSignedIn()
        givenActiveSubscription(productId = MONTHLY_PLAN_US)
        givenPurchaseStored()
        whenever(playBillingManager.getLatestPurchaseToken()).thenReturn("validToken")
        authRepository.setAccount(Account("test@test.com", "1234"))
        authRepository.setFeatures(MONTHLY_PRO_PLAN_US, setOf(NETP))
        givenAllowProTierPurchase(true)
        givenPlansAvailable(MONTHLY_PRO_PLAN_US)

        val purchaseStateFlow: MutableSharedFlow<PurchaseState> = MutableSharedFlow()
        whenever(playBillingManager.purchaseState).thenReturn(purchaseStateFlow)

        subscriptionsManager.switchSubscriptionPlan(
            activity = mock(),
            planId = MONTHLY_PRO_PLAN_US,
            offerId = null,
            replacementMode = SubscriptionReplacementMode.DEFERRED,
        )
        return purchaseStateFlow
    }

    private suspend fun givenCancelledGoogleSubscription(
        status: SubscriptionStatus = NOT_AUTO_RENEWABLE,
        platform: String = "google",
    ) {
        authRepository.setSubscription(
            Subscription(
                productId = MONTHLY_PLAN_US,
                billingPeriod = "P1M",
                startedAt = 1234L,
                expiresOrRenewsAt = 1234L,
                status = status,
                platform = platform,
                activeOffers = emptyList(),
            ),
        )
    }

    private suspend fun givenOwnedPurchase(
        externalId: String = "1234",
        product: String = SubscriptionsConstants.BASIC_SUBSCRIPTION,
    ) {
        val identifiers: AccountIdentifiers = mock {
            whenever(it.obfuscatedAccountId).thenReturn(externalId)
        }
        val purchase: Purchase = mock {
            whenever(it.products).thenReturn(listOf(product))
            whenever(it.accountIdentifiers).thenReturn(identifiers)
            whenever(it.purchaseToken).thenReturn("owned_purchase_token")
        }
        givenLatestPurchase(result = LatestPurchaseResult.Present(purchase))
    }

    private suspend fun givenFixedPayment() {
        givenUserIsSignedIn()
        givenSubscriptionExists(status = INACTIVE)
        authDataStore.entitlements = "[]"
        givenOwnedPurchase()
    }

    private fun managerWithSupervisedScope() = RealSubscriptionsManager(
        subscriptionsService = subscriptionsService,
        authRepository = authRepository,
        playBillingManager = playBillingManager,
        context = context,
        coroutineScope = CoroutineScope(SupervisorJob() + coroutineRule.testDispatcher),
        dispatcherProvider = coroutineRule.testDispatcherProvider,
        pixelSender = pixelSender,
        subscriptionsFeature = lazy { subscriptionsFeature },
        authClient = authClient,
        authJwtValidator = authJwtValidator,
        pkceGenerator = pkceGenerator,
        timeProvider = timeProvider,
        backgroundTokenRefresh = backgroundTokenRefresh,
        crossProcessLock = crossProcessLock,
        subscriptionPurchaseWideEvent = subscriptionPurchaseWideEvent,
        tokenRefreshWideEvent = tokenRefreshWideEvent,
        subscriptionSwitchWideEvent = subscriptionSwitchWideEvent,
        subscriptionUndoCancellationWideEvent = subscriptionUndoCancellationWideEvent,
        freeTrialConversionWideEvent = freeTrialConversionWideEvent,
        subscriptionRestoreWideEvent = subscriptionRestoreWideEvent,
        vpnReminderNotificationScheduler = vpnReminderNotificationScheduler,
        featureTogglesInventory = featureTogglesInventory,
        subscriptionOnboardingExperiments = subscriptionOnboardingExperiments,
        backupTokenManager = backupTokenManager,
    )

    private suspend fun givenRefreshAnswerIsDelayed(): CompletableDeferred<SubscriptionResponse> {
        val answer = CompletableDeferred<SubscriptionResponse>()
        whenever(subscriptionsService.subscription()).doSuspendableAnswer { answer.await() }
        return answer
    }

    private fun subscriptionResponse(status: String) = SubscriptionResponse(
        productId = MONTHLY_PLAN_US,
        billingPeriod = "Monthly",
        platform = "google",
        status = status,
        startedAt = 1000000L,
        expiresOrRenewsAt = 1000000L,
        activeOffers = listOf(),
    )

    private fun activeConfirmation(): ConfirmationResponse {
        return ConfirmationResponse(
            email = "test@duck.com",
            entitlements = listOf(),
            subscription = subscriptionResponse(status = "Auto-Renewable"),
        )
    }

    private suspend fun assertSubscriptionSynced() {
        assertEquals(AUTO_RENEWABLE, authRepository.getStatus())
        assertEquals("new access token", authRepository.getAccessTokenV2()?.jwt)
        assertEquals(setOf(Entitlement(name = "subscriber", product = NetP.value)), subscriptionsManager.getCurrentEntitlements())
    }

    private suspend fun givenNoActiveSubscription() {
        authRepository.setSubscription(null)
    }

    private class FakeTimeProvider : CurrentTimeProvider {
        var currentTime: Instant = Instant.parse("2024-10-28T00:00:00Z")

        override fun elapsedRealtime(): Long = throw UnsupportedOperationException()
        override fun currentTimeMillis(): Long = currentTime.toEpochMilli()
        override fun localDateTimeNow(): LocalDateTime = throw UnsupportedOperationException()
    }

    // TimeoutCancellationException has an internal constructor, so a real instance is obtained via withTimeout
    private suspend fun timeoutCancellationException(): TimeoutCancellationException = try {
        withTimeout(1) { awaitCancellation() }
    } catch (e: TimeoutCancellationException) {
        e
    }

    private companion object {
        const val FAKE_ACCESS_TOKEN_V2 = "fake access token"
        const val FAKE_REFRESH_TOKEN_V2 = "fake refresh token"
    }
}

private class FakeLockHandle : Closeable {
    var closed = false
    override fun close() {
        closed = true
    }
}
