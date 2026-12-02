package com.duckduckgo.subscriptions.impl.ui

import android.annotation.SuppressLint
import android.app.Activity
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.FakeToggleStore
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.subscriptions.api.ActiveOfferType
import com.duckduckgo.subscriptions.api.SubscriptionStatus
import com.duckduckgo.subscriptions.api.SubscriptionStatus.AUTO_RENEWABLE
import com.duckduckgo.subscriptions.api.SubscriptionStatus.EXPIRED
import com.duckduckgo.subscriptions.api.SubscriptionStatus.NOT_AUTO_RENEWABLE
import com.duckduckgo.subscriptions.api.SubscriptionUnifiedFeedback
import com.duckduckgo.subscriptions.impl.CurrentPurchase
import com.duckduckgo.subscriptions.impl.R
import com.duckduckgo.subscriptions.impl.SubscriptionTier
import com.duckduckgo.subscriptions.impl.SubscriptionsConstants
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.SubscriptionsManager
import com.duckduckgo.subscriptions.impl.UndoCancellationResult
import com.duckduckgo.subscriptions.impl.onboarding.SubscriptionOnboardingProgress
import com.duckduckgo.subscriptions.impl.onboarding.experiment.SubscriptionOnboardingExperiments
import com.duckduckgo.subscriptions.impl.pixels.CancellationEntry
import com.duckduckgo.subscriptions.impl.pixels.DaysSincePurchaseBucket
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import com.duckduckgo.subscriptions.impl.repository.Account
import com.duckduckgo.subscriptions.impl.repository.PendingPlan
import com.duckduckgo.subscriptions.impl.repository.Subscription
import com.duckduckgo.subscriptions.impl.store.SubscriptionOnboardingStore
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.DismissWithdrawalDialog
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.FinishSignOut
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToActivationScreen
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToEditEmailScreen
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToPlayStoreSubscription
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToPortal
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.GoToWithdrawalHelp
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.LaunchCancellationFlow
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.ShowWithdrawalDialog
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.Command.ShowWithdrawalDialogError
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.PendingPlayStoreReturn
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.SubscriptionDuration.Monthly
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.SubscriptionDuration.Yearly
import com.duckduckgo.subscriptions.impl.ui.SubscriptionSettingsViewModel.ViewState.Ready
import com.duckduckgo.subscriptions.impl.withdrawal.Refund
import com.duckduckgo.subscriptions.impl.withdrawal.SubscriptionWithdrawal
import com.duckduckgo.subscriptions.impl.withdrawal.WithdrawalEligibility
import com.duckduckgo.subscriptions.impl.withdrawal.WithdrawalResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.math.BigDecimal
import java.util.Locale

@SuppressLint("DenyListedApi")
@RunWith(AndroidJUnit4::class)
class SubscriptionSettingsViewModelTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val subscriptionsManager: SubscriptionsManager = mock()
    private val pixelSender: SubscriptionPixelSender = mock()
    private val subscriptionUnifiedFeedback: SubscriptionUnifiedFeedback = mock()
    private val subscriptionsFeature = FakeFeatureToggleFactory.create(SubscriptionsFeature::class.java, FakeToggleStore())
    private val onboardingProgress: SubscriptionOnboardingProgress = mock()
    private val onboardingStore: SubscriptionOnboardingStore = mock()
    private val subscriptionOnboardingExperiments: SubscriptionOnboardingExperiments = mock()
    private val currentTimeProvider: CurrentTimeProvider = mock()
    private val subscriptionWithdrawal: SubscriptionWithdrawal = mock()
    private val appBuildConfig: AppBuildConfig = mock()
    private val currentPurchaseState = MutableSharedFlow<CurrentPurchase>()

    private lateinit var viewModel: SubscriptionSettingsViewModel

    @Before
    fun before() {
        runBlocking { whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(false) }
        whenever(subscriptionsManager.currentPurchaseState).thenReturn(currentPurchaseState)
        whenever(appBuildConfig.deviceLocale).thenReturn(Locale.US)
        viewModel = SubscriptionSettingsViewModel(
            subscriptionsManager,
            pixelSender,
            subscriptionUnifiedFeedback,
            subscriptionsFeature,
            onboardingProgress,
            onboardingStore,
            subscriptionOnboardingExperiments,
            currentTimeProvider,
            subscriptionWithdrawal,
            appBuildConfig,
        )
    }

    @Test
    fun whenRemoveFromDeviceThenFinishSignOut() = runTest {
        viewModel.commands().test {
            viewModel.removeFromDevice()
            assertTrue(awaitItem() is FinishSignOut)
        }
    }

    @Test
    fun whenUseUnifiedFeedbackThenViewStateShowFeeedbackTrue() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(true)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            assertTrue((awaitItem() as Ready).showFeedback)
        }
    }

    @Test
    fun whenSubscriptionThenFormatDateCorrectly() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            assertEquals("December 04, 2023", (awaitItem() as Ready).date)
        }
    }

    @Test
    fun whenSubscriptionMonthlyThenReturnMonthly() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            assertEquals(Monthly, (awaitItem() as Ready).duration)
        }
    }

    @Test
    fun whenSubscriptionYearlyThenReturnYearly() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.YEARLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            assertEquals(Yearly, (awaitItem() as Ready).duration)
        }
    }

    @Test
    fun whenGoToStripeIfNoUrlThenDoNothing() = runTest {
        whenever(subscriptionsManager.getPortalUrl()).thenReturn(null)

        viewModel.commands().test {
            viewModel.goToStripe()
            expectNoEvents()
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenGoToStripeIfNoUrlThenDoSendCommandWithUrl() = runTest {
        whenever(subscriptionsManager.getPortalUrl()).thenReturn("example.com")

        viewModel.commands().test {
            viewModel.goToStripe()
            val value = awaitItem() as GoToPortal
            assertEquals("example.com", value.url)
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun `when OnEditEmail button clicked then send GoToEditEmailScreen command`() = runTest {
        viewModel.commands().test {
            viewModel.onEditEmailButtonClicked()
            assertEquals(GoToEditEmailScreen, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when AddToDevice button clicked then send GoToActivationScreen command`() = runTest {
        viewModel.commands().test {
            viewModel.onAddToDeviceButtonClicked()
            assertEquals(GoToActivationScreen, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenRemoveFromDeviceThenPixelIsSent() = runTest {
        viewModel.removeFromDevice()
        verify(pixelSender).reportSubscriptionSettingsRemoveFromDeviceClick()
    }

    @Test
    fun whenProTierEnabledThenViewStateReflectsIt() = runTest {
        subscriptionsFeature.allowProTierPurchase().setRawStoredState(Toggle.State(enable = true))
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            assertTrue((awaitItem() as Ready).isProTierEnabled)
        }
    }

    @Test
    fun whenProTierDisabledThenViewStateReflectsIt() = runTest {
        subscriptionsFeature.allowProTierPurchase().setRawStoredState(Toggle.State(enable = false))
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            assertFalse((awaitItem() as Ready).isProTierEnabled)
        }
    }

    @Test
    fun whenSubscriptionIsPlusTierThenViewStateReflectsIt() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            assertEquals(SubscriptionTier.PLUS, (awaitItem() as Ready).subscriptionTier)
        }
    }

    @Test
    fun whenSubscriptionIsProTierThenViewStateReflectsIt() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PRO_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            assertEquals(SubscriptionTier.PRO, (awaitItem() as Ready).subscriptionTier)
        }
    }

    @Test
    fun whenSubscriptionHasPendingPlanThenViewStateIncludesPendingPlan() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)

        val pendingPlan = PendingPlan(
            productId = "ddg-privacy-pro-yearly-renews-us",
            billingPeriod = "yearly",
            effectiveAt = 1701694623000,
            status = "scheduled",
            tier = SubscriptionTier.PLUS,
        )

        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PRO_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
                pendingPlans = listOf(pendingPlan),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            val state = awaitItem() as Ready
            assertEquals(pendingPlan, state.pendingPlan)
            assertEquals("December 04, 2023", state.pendingEffectiveDate)
            assertEquals(SubscriptionTier.PLUS, state.effectiveTier)
        }
    }

    @Test
    fun whenPendingPlanIsTierDowngradeThenIsPendingDowngradeIsTrue() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)

        val pendingPlan = PendingPlan(
            productId = "ddg-privacy-pro-yearly-renews-us",
            billingPeriod = "yearly",
            effectiveAt = 1701694623000,
            status = "scheduled",
            tier = SubscriptionTier.PLUS,
        )

        // Current subscription is PRO, pending is PLUS - this is a downgrade
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PRO_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
                pendingPlans = listOf(pendingPlan),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            val state = awaitItem() as Ready
            assertEquals(true, state.isPendingDowngrade)
            assertEquals(R.string.planNamePlusYearly, state.pendingPlanDisplayNameResId)
        }
    }

    @Test
    fun whenPendingPlanIsTierUpgradeThenIsPendingDowngradeIsFalse() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)

        val pendingPlan = PendingPlan(
            productId = SubscriptionsConstants.MONTHLY_PRO_PLAN_US,
            billingPeriod = "yearly",
            effectiveAt = 1701694623000,
            status = "scheduled",
            tier = SubscriptionTier.PRO,
        )

        // Current subscription is PLUS, pending is PRO - this is an upgrade
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
                pendingPlans = listOf(pendingPlan),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            val state = awaitItem() as Ready
            assertEquals(false, state.isPendingDowngrade)
            assertEquals(R.string.planNameProYearly, state.pendingPlanDisplayNameResId)
        }
    }

    @Test
    fun whenPendingPlanIsBillingPeriodDowngradeThenIsPendingDowngradeIsTrue() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)

        val pendingPlan = PendingPlan(
            productId = "ddg-privacy-pro-monthly-renews-us",
            billingPeriod = "monthly",
            effectiveAt = 1701694623000,
            status = "scheduled",
            tier = SubscriptionTier.PLUS,
        )

        // Current subscription is Yearly PLUS, pending is Monthly PLUS - this is a downgrade
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.YEARLY_PLAN_US,
                billingPeriod = "Yearly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
                pendingPlans = listOf(pendingPlan),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            val state = awaitItem() as Ready
            assertEquals(true, state.isPendingDowngrade)
            assertEquals(R.string.planNamePlusMonthly, state.pendingPlanDisplayNameResId)
        }
    }

    @Test
    fun whenPendingPlanIsBillingPeriodUpgradeThenIsPendingDowngradeIsFalse() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)

        val pendingPlan = PendingPlan(
            productId = SubscriptionsConstants.YEARLY_PLAN_US,
            billingPeriod = "yearly",
            effectiveAt = 1701694623000,
            status = "scheduled",
            tier = SubscriptionTier.PLUS,
        )

        // Current subscription is Monthly PLUS, pending is Yearly PLUS - this is an upgrade
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
                pendingPlans = listOf(pendingPlan),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            val state = awaitItem() as Ready
            assertEquals(false, state.isPendingDowngrade)
            assertEquals(R.string.planNamePlusYearly, state.pendingPlanDisplayNameResId)
        }
    }

    @Test
    fun whenNoPendingPlanThenIsPendingDowngradeIsNull() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)

        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
                pendingPlans = emptyList(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            val state = awaitItem() as Ready
            assertEquals(null, state.isPendingDowngrade)
            assertEquals(null, state.pendingPlanDisplayNameResId)
        }
    }

    @Test
    fun whenSubscriptionHasNoPendingPlanThenViewStateHasNullPendingPlan() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
                pendingPlans = emptyList(),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            val state = awaitItem() as Ready
            assertEquals(null, state.pendingPlan)
            assertEquals(null, state.pendingEffectiveDate)
            assertEquals(SubscriptionTier.PLUS, state.effectiveTier)
        }
    }

    @Test
    fun whenSubscriptionHasMultiplePendingPlansThenViewStateUsesFirst() = runTest {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)

        val firstPendingPlan = PendingPlan(
            productId = SubscriptionsConstants.YEARLY_PLAN_US,
            billingPeriod = "yearly",
            effectiveAt = 1701694623000,
            status = "scheduled",
            tier = SubscriptionTier.PLUS,
        )
        val secondPendingPlan = PendingPlan(
            productId = SubscriptionsConstants.MONTHLY_PLAN_US,
            billingPeriod = "monthly",
            effectiveAt = 1702000000000,
            status = "pending",
            tier = SubscriptionTier.PRO,
        )

        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = SubscriptionsConstants.MONTHLY_PLAN_US,
                billingPeriod = "Monthly",
                startedAt = 1234,
                expiresOrRenewsAt = 1701694623000,
                status = AUTO_RENEWABLE,
                platform = "android",
                activeOffers = listOf(),
                pendingPlans = listOf(firstPendingPlan, secondPendingPlan),
            ),
        )

        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )

        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)

        viewModel.onCreate(mock())
        flowTest.emit(AUTO_RENEWABLE)
        viewModel.viewState.test {
            val state = awaitItem() as Ready
            // Should use the first pending plan
            assertEquals(firstPendingPlan, state.pendingPlan)
            assertEquals(SubscriptionTier.PLUS, state.effectiveTier)
        }
    }

    @Test
    fun whenOnboardingFeatureDisabledThenNoOnboardingEntryPoint() = runTest {
        stubReadySubscription()

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            assertEquals(null, (awaitItem() as Ready).onboardingEntryPoint)
        }
    }

    @Test
    fun whenOnboardingIncompleteAndWithinPurchaseWindowThenCardShownWithPercentage() = runTest {
        whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(true)
        stubReadySubscription(startedAt = 1_000L)
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(1_000L)
        whenever(onboardingProgress.completionPercentage()).thenReturn(50)

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            assertEquals(50, (awaitItem() as Ready).onboardingEntryPoint?.percentage)
        }
    }

    @Test
    fun whenOnboardingIncompleteAndPastPurchaseWindowThenNoCard() = runTest {
        whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(true)
        stubReadySubscription(startedAt = 0L)
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(FIFTEEN_DAYS_MILLIS)
        whenever(onboardingProgress.completionPercentage()).thenReturn(50)

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            assertEquals(null, (awaitItem() as Ready).onboardingEntryPoint)
        }
    }

    @Test
    fun whenOnboardingCompleteAndUnderViewCapThenCardShown() = runTest {
        whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(true)
        stubReadySubscription()
        whenever(onboardingProgress.completionPercentage()).thenReturn(100)
        whenever(onboardingStore.completedEntryPointViews()).thenReturn(0)

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            assertEquals(100, (awaitItem() as Ready).onboardingEntryPoint?.percentage)
        }
    }

    @Test
    fun whenOnboardingCompleteAndViewCapReachedThenNoCard() = runTest {
        whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(true)
        stubReadySubscription()
        whenever(onboardingProgress.completionPercentage()).thenReturn(100)
        whenever(onboardingStore.completedEntryPointViews()).thenReturn(2)

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            assertEquals(null, (awaitItem() as Ready).onboardingEntryPoint)
        }
    }

    @Test
    fun whenOnboardingCompleteAndOneViewUsedUnderCapThenCardShown() = runTest {
        whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(true)
        stubReadySubscription()
        whenever(onboardingProgress.completionPercentage()).thenReturn(100)
        // One view used, still under the cap → keep showing (even across app launches).
        whenever(onboardingStore.completedEntryPointViews()).thenReturn(1)

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            assertEquals(100, (awaitItem() as Ready).onboardingEntryPoint?.percentage)
        }
    }

    @Test
    fun whenCompletedCardShownThenViewIsCountedOnceAcrossResumeAndStatusEmission() = runTest {
        whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(true)
        stubReadySubscription()
        whenever(onboardingProgress.completionPercentage()).thenReturn(100)

        var views = 1
        whenever(onboardingStore.completedEntryPointViews()).thenAnswer { views }
        whenever(onboardingStore.incrementCompletedEntryPointViews()).thenAnswer {
            views++
            Unit
        }

        val status = MutableSharedFlow<SubscriptionStatus>()
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(status)

        viewModel.onCreate(mock())
        viewModel.onResume(mock())
        assertEquals(100, (viewModel.viewState.value as Ready).onboardingEntryPoint?.percentage)

        status.emit(AUTO_RENEWABLE)

        assertEquals(100, (viewModel.viewState.value as Ready).onboardingEntryPoint?.percentage)
        assertEquals(2, views)
    }

    @Test
    fun whenSubscriptionInactiveThenNoOnboardingEntryPoint() = runTest {
        whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(true)
        stubReadySubscription(status = EXPIRED)

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            assertEquals(null, (awaitItem() as Ready).onboardingEntryPoint)
        }
    }

    @Test
    fun whenContinueSetupClickedThenLaunchOnboarding() = runTest {
        viewModel.commands().test {
            viewModel.onContinueSetupClicked()
            assertTrue(awaitItem() is SubscriptionSettingsViewModel.Command.LaunchOnboarding)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenStripeSubscriptionEligibleForWithdrawalThenShowWithdrawalOption() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        stubReadySubscription(platform = "stripe")

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            val withdrawal = (expectMostRecentItem() as Ready).withdrawal
            assertNotNull(withdrawal)
            assertEquals("October 15, 2026", withdrawal!!.deadline)
            assertEquals(R.string.planTierNamePlus, withdrawal.tierNameResId)
        }
    }

    @Test
    fun whenStripeSubscriptionNotEligibleForWithdrawalThenHideWithdrawalOption() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(null)
        stubReadySubscription(platform = "stripe")

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            assertNull((expectMostRecentItem() as Ready).withdrawal)
        }
    }

    @Test
    fun whenSubscriptionNotWithdrawableThenDoNotCheckEligibility() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(false)
        stubReadySubscription(platform = "stripe")

        viewModel.onCreate(mock())
        viewModel.viewState.test {
            assertNull((expectMostRecentItem() as Ready).withdrawal)
        }
        verify(subscriptionWithdrawal, never()).getEligibility()
    }

    @Test
    fun whenWithdrawClickedThenShowWithdrawalDialog() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())
        viewModel.viewState.test { expectMostRecentItem() }

        viewModel.commands().test {
            viewModel.onWithdrawClicked()
            val command = awaitItem() as ShowWithdrawalDialog
            assertEquals(R.string.planTierNamePlus, command.tierNameResId)
            assertTrue(command.refundAmount.contains("9.99"))
        }
    }

    @Test
    fun whenWithdrawClickedWithoutWithdrawalOptionThenNoCommand() = runTest {
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())
        viewModel.viewState.test { expectMostRecentItem() }

        viewModel.commands().test {
            viewModel.onWithdrawClicked()
            expectNoEvents()
        }
    }

    @Test
    fun whenWithdrawalConfirmedAndSucceedsThenHideWithdrawalOption() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WITHDRAWAL_SUCCESS)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            assertNotNull((expectMostRecentItem() as Ready).withdrawal)
            viewModel.onWithdrawalConfirmed()
            assertNull((expectMostRecentItem() as Ready).withdrawal)
        }
        verify(subscriptionWithdrawal).withdraw()
    }

    @Test
    fun whenWithdrawalNoLongerEligibleThenHideWithdrawalOption() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.NotEligible)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            assertNotNull((expectMostRecentItem() as Ready).withdrawal)
            viewModel.onWithdrawalConfirmed()
            assertNull((expectMostRecentItem() as Ready).withdrawal)
        }
    }

    @Test
    fun whenWithdrawalFailsForOtherReasonThenKeepWithdrawalOption() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.Failed)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            assertNotNull((expectMostRecentItem() as Ready).withdrawal)
            viewModel.onWithdrawalConfirmed()
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull((viewModel.viewState.value as Ready).withdrawal)
    }

    @Test
    fun whenWithdrawalSucceedsThenDismissWithdrawalDialog() = runTest {
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WITHDRAWAL_SUCCESS)
        stubReadySubscription(platform = "stripe")

        viewModel.commands().test {
            viewModel.onWithdrawalConfirmed()
            assertEquals(DismissWithdrawalDialog, awaitItem())
        }
    }

    @Test
    fun whenWithdrawalNoLongerEligibleThenDismissWithdrawalDialog() = runTest {
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.NotEligible)
        stubReadySubscription(platform = "stripe")

        viewModel.commands().test {
            viewModel.onWithdrawalConfirmed()
            assertEquals(DismissWithdrawalDialog, awaitItem())
        }
    }

    @Test
    fun whenWithdrawalFailsForOtherReasonThenShowErrorInWithdrawalDialog() = runTest {
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.Failed)
        stubReadySubscription(platform = "stripe")

        viewModel.commands().test {
            viewModel.onWithdrawalConfirmed()
            assertEquals(ShowWithdrawalDialogError, awaitItem())
        }
    }

    @Test
    fun whenWithdrawalRetriedAfterFailureThenWithdrawAgain() = runTest {
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.Failed)
        stubReadySubscription(platform = "stripe")

        viewModel.onWithdrawalConfirmed()
        viewModel.onWithdrawalConfirmed()

        verify(subscriptionWithdrawal, times(2)).withdraw()
    }

    @Test
    fun whenWithdrawClickedThenWithdrawalClickAndDialogShownPixelsAreSent() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())
        viewModel.viewState.test { expectMostRecentItem() }

        viewModel.onWithdrawClicked()

        verify(pixelSender).reportSubscriptionSettingsWithdrawalClick()
        verify(pixelSender).reportSubscriptionSettingsWithdrawalDialogShown()
    }

    @Test
    fun whenWithdrawClickedWithoutWithdrawalOptionThenNoWithdrawalPixelsAreSent() = runTest {
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())
        viewModel.viewState.test { expectMostRecentItem() }

        viewModel.onWithdrawClicked()

        verify(pixelSender, never()).reportSubscriptionSettingsWithdrawalClick()
        verify(pixelSender, never()).reportSubscriptionSettingsWithdrawalDialogShown()
    }

    @Test
    fun whenWithdrawalConfirmedThenConfirmClickPixelIsSent() = runTest {
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.Failed)
        stubReadySubscription(platform = "stripe")

        viewModel.onWithdrawalConfirmed()

        verify(pixelSender).reportSubscriptionSettingsWithdrawalDialogConfirmClick()
    }

    @Test
    fun whenWithdrawalDialogDismissedThenDismissPixelIsSent() = runTest {
        viewModel.onWithdrawalDialogDismissed()

        verify(pixelSender).reportSubscriptionSettingsWithdrawalDialogDismissed()
    }

    @Test
    fun whenWithdrawalHelpLinkClickedThenGoToWithdrawalHelp() = runTest {
        viewModel.commands().test {
            viewModel.onWithdrawalHelpLinkClicked()
            assertEquals(GoToWithdrawalHelp, awaitItem())
        }
    }

    @Test
    fun whenWithdrawalSucceedsThenShowCompletedWithdrawal() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WITHDRAWAL_SUCCESS)
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(ELIGIBILITY.eligibleUntil)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            assertNull((expectMostRecentItem() as Ready).completedWithdrawal)
            viewModel.onWithdrawalConfirmed()
            val completedWithdrawal = (expectMostRecentItem() as Ready).completedWithdrawal
            assertEquals("October 06, 2026", completedWithdrawal?.date)
            assertTrue(completedWithdrawal!!.refundAmount!!.contains("9.99"))
        }
    }

    @Test
    fun whenWithdrawalSucceedsWithoutRefundThenShowCompletedWithdrawalWithoutAmount() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.Success(refund = null, requestedAtMillis = null))
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(ELIGIBILITY.eligibleUntil)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            expectMostRecentItem()
            viewModel.onWithdrawalConfirmed()
            val completedWithdrawal = (expectMostRecentItem() as Ready).completedWithdrawal
            assertNotNull(completedWithdrawal)
            assertNull(completedWithdrawal!!.refundAmount)
        }
    }

    @Test
    fun whenWithdrawalSucceedsWithoutRequestedAtThenShowCurrentDate() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.Success(refund = null, requestedAtMillis = null))
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(ELIGIBILITY.eligibleUntil)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            expectMostRecentItem()
            viewModel.onWithdrawalConfirmed()
            assertEquals("October 15, 2026", (expectMostRecentItem() as Ready).completedWithdrawal?.date)
        }
    }

    @Test
    fun whenWithdrawalNoLongerEligibleThenNoCompletedWithdrawal() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.NotEligible)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            expectMostRecentItem()
            viewModel.onWithdrawalConfirmed()
            cancelAndIgnoreRemainingEvents()
        }
        assertNull((viewModel.viewState.value as Ready).completedWithdrawal)
    }

    @Test
    fun whenWithdrawalSucceedsThenOnboardingEntryPointHidden() = runTest {
        whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(true)
        whenever(onboardingProgress.completionPercentage()).thenReturn(50)
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WITHDRAWAL_SUCCESS)
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(1_000L)
        stubReadySubscription(startedAt = 1_000L, platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            assertNotNull((expectMostRecentItem() as Ready).onboardingEntryPoint)
            viewModel.onWithdrawalConfirmed()
            assertNull((expectMostRecentItem() as Ready).onboardingEntryPoint)
        }
    }

    @Test
    fun whenWithdrawalNoLongerEligibleThenOnboardingEntryPointKept() = runTest {
        whenever(subscriptionOnboardingExperiments.isTreatment()).thenReturn(true)
        whenever(onboardingProgress.completionPercentage()).thenReturn(50)
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WithdrawalResult.NotEligible)
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(1_000L)
        stubReadySubscription(startedAt = 1_000L, platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            expectMostRecentItem()
            viewModel.onWithdrawalConfirmed()
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull((viewModel.viewState.value as Ready).onboardingEntryPoint)
    }

    @Test
    fun whenCompletedWithdrawalShownAndAccountSignedOutThenItStaysOnResume() = runTest {
        whenever(subscriptionWithdrawal.isWithdrawable(any())).thenReturn(true)
        whenever(subscriptionWithdrawal.getEligibility()).thenReturn(ELIGIBILITY)
        whenever(subscriptionWithdrawal.withdraw()).thenReturn(WITHDRAWAL_SUCCESS)
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(ELIGIBILITY.eligibleUntil)
        stubReadySubscription(platform = "stripe")
        viewModel.onCreate(mock())

        viewModel.viewState.test {
            expectMostRecentItem()
            viewModel.onWithdrawalConfirmed()
            expectMostRecentItem()
            whenever(subscriptionsManager.getAccount()).thenReturn(null)
            whenever(subscriptionsManager.getSubscription()).thenReturn(null)
            viewModel.onResume(mock())
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull((viewModel.viewState.value as Ready).completedWithdrawal)
    }

    @Test
    fun whenUndoCancellationEnabledAndGoogleSubscriptionCancelledThenShowUndoCancellation() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")

        viewModel.onCreate(mock())

        assertTrue((viewModel.viewState.value as Ready).showUndoCancellation)
    }

    @Test
    fun whenUndoCancellationDisabledThenDoNotShowUndoCancellation() = runTest {
        givenUndoSubscriptionCancellationEnabled(false)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")

        viewModel.onCreate(mock())

        assertFalse((viewModel.viewState.value as Ready).showUndoCancellation)
    }

    @Test
    fun whenSubscriptionAutoRenewableThenDoNotShowUndoCancellation() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")

        viewModel.onCreate(mock())

        assertFalse((viewModel.viewState.value as Ready).showUndoCancellation)
    }

    @Test
    fun whenCancelledSubscriptionNotFromGoogleThenDoNotShowUndoCancellation() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "stripe")

        viewModel.onCreate(mock())

        assertFalse((viewModel.viewState.value as Ready).showUndoCancellation)
    }

    @Test
    fun whenResumeWithCancelledGoogleSubscriptionThenRefreshSubscription() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")

        viewModel.onResume(mock())

        verify(subscriptionsManager).refreshSubscriptionData()
    }

    @Test
    fun whenResumeWithAutoRenewableSubscriptionThenDoNotRefreshSubscription() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")

        viewModel.onResume(mock())

        verify(subscriptionsManager, never()).refreshSubscriptionData()
    }

    @Test
    fun whenResumeDuringInAppUndoThenDoNotRefreshSubscription() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        whenever(subscriptionsManager.undoSubscriptionCancellation(any())).thenReturn(UndoCancellationResult.Launched)
        viewModel.onCreate(mock())
        viewModel.onKeepSubscriptionClicked(mock())

        viewModel.onResume(mock())

        verify(subscriptionsManager, never()).refreshSubscriptionData()
    }

    @Test
    fun whenResumeAfterInAppUndoConfirmFailsThenRefreshSubscription() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        whenever(subscriptionsManager.undoSubscriptionCancellation(any())).thenReturn(UndoCancellationResult.Launched)
        viewModel.onCreate(mock())
        viewModel.onKeepSubscriptionClicked(mock())
        currentPurchaseState.emit(CurrentPurchase.Waiting)

        viewModel.onResume(mock())

        verify(subscriptionsManager).refreshSubscriptionData()
    }

    @Test
    fun whenResumeAfterStoreFallbackThenRefreshSubscription() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        whenever(subscriptionsManager.undoSubscriptionCancellation(any())).thenReturn(UndoCancellationResult.NotEligible)
        viewModel.onCreate(mock())
        viewModel.onKeepSubscriptionClicked(mock())

        viewModel.onResume(mock())

        verify(subscriptionsManager).refreshSubscriptionData()
    }

    @Test
    fun whenKeepSubscriptionClickedThenUndoCancellation() = runTest {
        val activity: Activity = mock()
        whenever(subscriptionsManager.undoSubscriptionCancellation(any())).thenReturn(UndoCancellationResult.Launched)

        viewModel.onKeepSubscriptionClicked(activity)

        verify(subscriptionsManager).undoSubscriptionCancellation(activity)
    }

    @Test
    fun whenKeepSubscriptionNotEligibleThenGoToPlayStore() = runTest {
        whenever(subscriptionsManager.undoSubscriptionCancellation(any())).thenReturn(UndoCancellationResult.NotEligible)

        viewModel.commands().test {
            viewModel.onKeepSubscriptionClicked(mock())
            assertEquals(GoToPlayStoreSubscription(SubscriptionTier.PLUS), awaitItem())
        }
    }

    @Test
    fun whenKeepSubscriptionPurchaseFailsThenGoToPlayStore() = runTest {
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        whenever(subscriptionsManager.undoSubscriptionCancellation(any())).thenReturn(UndoCancellationResult.Launched)
        viewModel.onCreate(mock())

        viewModel.commands().test {
            viewModel.onKeepSubscriptionClicked(mock())
            currentPurchaseState.emit(CurrentPurchase.Failure("error"))
            assertEquals(GoToPlayStoreSubscription(SubscriptionTier.PLUS), awaitItem())
        }
    }

    @Test
    fun whenKeepSubscriptionCanceledByUserThenDoNotGoToPlayStore() = runTest {
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        whenever(subscriptionsManager.undoSubscriptionCancellation(any())).thenReturn(UndoCancellationResult.Launched)
        viewModel.onCreate(mock())

        viewModel.commands().test {
            viewModel.onKeepSubscriptionClicked(mock())
            currentPurchaseState.emit(CurrentPurchase.Canceled)
            expectNoEvents()
        }
    }

    @Test
    fun whenUndoCancellationShownThenReportShownPixelOnce() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google", activeOffers = listOf(ActiveOfferType.TRIAL))

        viewModel.onCreate(mock())
        viewModel.onResume(mock())

        verify(pixelSender, times(1)).reportSubscriptionSettingsUndoCancellationShown(isFreeTrial = true)
    }

    @Test
    fun whenUndoCancellationNotShownThenDoNotReportShownPixel() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")

        viewModel.onCreate(mock())

        verify(pixelSender, never()).reportSubscriptionSettingsUndoCancellationShown(any())
    }

    @Test
    fun whenKeepSubscriptionClickedThenReportClickPixel() = runTest {
        givenUndoSubscriptionCancellationEnabled(true)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        whenever(subscriptionsManager.undoSubscriptionCancellation(any())).thenReturn(UndoCancellationResult.Launched)
        viewModel.onCreate(mock())

        viewModel.onKeepSubscriptionClicked(mock())

        verify(pixelSender).reportSubscriptionSettingsUndoCancellationClick(isFreeTrial = false)
    }

    @Test
    fun whenPurchaseFailsWithoutKeepSubscriptionClickThenDoNotGoToPlayStore() = runTest {
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        viewModel.onCreate(mock())

        viewModel.commands().test {
            currentPurchaseState.emit(CurrentPurchase.Failure("error"))
            expectNoEvents()
        }
    }

    @Test
    fun whenCancellationFlowEnabledForAutoRenewableGoogleSubscriptionThenShowCancelSubscription() = runTest {
        givenCancellationFlowEnabled(true)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")

        viewModel.onCreate(mock())

        val state = viewModel.viewState.value as Ready
        assertTrue(state.isCancellationFlowAvailable)
        assertTrue(state.showCancelSubscription)
    }

    @Test
    fun whenCancellationFlowEnabledForCancelledGoogleSubscriptionThenShowManageButNotCancel() = runTest {
        givenCancellationFlowEnabled(true)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")

        viewModel.onCreate(mock())

        val state = viewModel.viewState.value as Ready
        assertTrue(state.isCancellationFlowAvailable)
        assertFalse(state.showCancelSubscription)
    }

    @Test
    fun whenCancellationFlowDisabledThenDoNotShowCancelSubscription() = runTest {
        givenCancellationFlowEnabled(false)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")

        viewModel.onCreate(mock())

        val state = viewModel.viewState.value as Ready
        assertFalse(state.isCancellationFlowAvailable)
        assertFalse(state.showCancelSubscription)
    }

    @Test
    fun whenCancellationFlowEnabledForNonGoogleSubscriptionThenDoNotShowCancelSubscription() = runTest {
        givenCancellationFlowEnabled(true)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "stripe")

        viewModel.onCreate(mock())

        val state = viewModel.viewState.value as Ready
        assertFalse(state.isCancellationFlowAvailable)
        assertFalse(state.showCancelSubscription)
    }

    @Test
    fun whenCancellationFlowEnabledAndLocaleIsNotEnUsThenDoNotShowCancelSubscription() = runTest {
        givenCancellationFlowEnabled(true)
        whenever(appBuildConfig.deviceLocale).thenReturn(Locale.UK)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")

        viewModel.onCreate(mock())

        val state = viewModel.viewState.value as Ready
        assertFalse(state.isCancellationFlowAvailable)
        assertFalse(state.showCancelSubscription)
    }

    @Test
    fun whenCancelSubscriptionClickedThenReportPixelAndLaunchCancellationFlow() = runTest {
        viewModel.commands().test {
            viewModel.onCancelSubscriptionClicked()
            assertEquals(LaunchCancellationFlow, awaitItem())
        }
        verify(pixelSender).reportCancellationFlowCancelClick()
    }

    @Test
    fun whenCancelSubscriptionClickedTwiceThenLaunchCancellationFlowOnce() = runTest {
        viewModel.commands().test {
            viewModel.onCancelSubscriptionClicked()
            viewModel.onCancelSubscriptionClicked()
            assertEquals(LaunchCancellationFlow, awaitItem())
            expectNoEvents()
        }
        verify(pixelSender, times(1)).reportCancellationFlowCancelClick()
    }

    @Test
    fun whenCancellationFlowFinishedRequestingStoreCancellationThenGoToPlayStore() = runTest {
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")

        viewModel.commands().test {
            viewModel.onCancellationFlowFinished(storeCancellationRequested = true)
            assertEquals(GoToPlayStoreSubscription(SubscriptionTier.PLUS), awaitItem())
        }
    }

    @Test
    fun whenCancellationFlowFinishedWithoutStoreCancellationThenDoNotGoToPlayStore() = runTest {
        viewModel.commands().test {
            viewModel.onCancellationFlowFinished(storeCancellationRequested = false)
            expectNoEvents()
        }
    }

    @Test
    fun whenCancellationFlowFinishedThenCancelSubscriptionCanBeClickedAgain() = runTest {
        viewModel.commands().test {
            viewModel.onCancelSubscriptionClicked()
            assertEquals(LaunchCancellationFlow, awaitItem())
            viewModel.onCancellationFlowFinished(storeCancellationRequested = false)
            viewModel.onCancelSubscriptionClicked()
            assertEquals(LaunchCancellationFlow, awaitItem())
        }
    }

    @Test
    fun whenCancellationFlowFinishesBeforeStateLoadedThenGoToPlayStoreWithSubscriptionTier() = runTest {
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google", productId = SubscriptionsConstants.MONTHLY_PRO_PLAN_US)
        assertEquals(SubscriptionSettingsViewModel.ViewState.Loading, viewModel.viewState.value)

        viewModel.commands().test {
            viewModel.onCancellationFlowFinished(storeCancellationRequested = true)
            assertEquals(GoToPlayStoreSubscription(SubscriptionTier.PRO), awaitItem())
        }
    }

    @Test
    fun whenManagePlayStoreSubscriptionClickedThenGoToPlayStore() = runTest {
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")

        viewModel.commands().test {
            viewModel.onManagePlayStoreSubscriptionClicked()
            assertEquals(GoToPlayStoreSubscription(SubscriptionTier.PLUS), awaitItem())
        }
    }

    @Test
    fun whenReturningFromPlayStoreOpenedByCancellationFlowAndSubscriptionCancelledThenReportCancelled() = runTest {
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(1234 + 3 * DAY_MILLIS)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google", activeOffers = listOf(ActiveOfferType.TRIAL))
        viewModel.onCreate(mock())
        viewModel.onCancellationFlowFinished(storeCancellationRequested = true)
        viewModel.onStop(mock())
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google", activeOffers = listOf(ActiveOfferType.TRIAL))

        viewModel.onResume(mock())

        verify(subscriptionsManager).refreshSubscriptionData()
        verify(pixelSender).reportCancellationFlowPlayStoreCancelled(
            entry = CancellationEntry.CANCELLATION,
            isFreeTrial = true,
            daysSincePurchase = DaysSincePurchaseBucket.D1_7,
        )
    }

    @Test
    fun whenReturningFromPlayStoreOpenedByManageAndSubscriptionCancelledThenReportCancelledWithManageEntry() = runTest {
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(1234 + 40 * DAY_MILLIS)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")
        viewModel.onCreate(mock())
        viewModel.onManagePlayStoreSubscriptionClicked()
        viewModel.onStop(mock())
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")

        viewModel.onResume(mock())

        verify(pixelSender).reportCancellationFlowPlayStoreCancelled(
            entry = CancellationEntry.MANAGE,
            isFreeTrial = false,
            daysSincePurchase = DaysSincePurchaseBucket.D31_PLUS,
        )
    }

    @Test
    fun whenReturningFromPlayStoreAndSubscriptionStillAutoRenewableThenDoNotReportCancelled() = runTest {
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")
        viewModel.onCreate(mock())
        viewModel.onManagePlayStoreSubscriptionClicked()
        viewModel.onStop(mock())

        viewModel.onResume(mock())

        verify(subscriptionsManager).refreshSubscriptionData()
        verify(pixelSender, never()).reportCancellationFlowPlayStoreCancelled(any(), any(), any())
    }

    @Test
    fun whenResumedBeforeLeavingForPlayStoreThenDoNotCheckCancellation() = runTest {
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")
        viewModel.onCreate(mock())
        viewModel.onCancellationFlowFinished(storeCancellationRequested = true)

        viewModel.onResume(mock())

        verify(subscriptionsManager, never()).refreshSubscriptionData()
    }

    @Test
    fun whenSubscriptionAlreadyCancelledBeforePlayStoreThenDoNotReportCancelled() = runTest {
        givenUndoSubscriptionCancellationEnabled(false)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        viewModel.onCreate(mock())
        viewModel.onManagePlayStoreSubscriptionClicked()
        viewModel.onStop(mock())

        viewModel.onResume(mock())

        verify(pixelSender, never()).reportCancellationFlowPlayStoreCancelled(any(), any(), any())
    }

    @Test
    fun whenRefreshFailsAfterReturningFromPlayStoreThenCheckAgainOnNextResume() = runTest {
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(1234)
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")
        viewModel.onCreate(mock())
        viewModel.onCancellationFlowFinished(storeCancellationRequested = true)
        viewModel.onStop(mock())
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        whenever(subscriptionsManager.refreshSubscriptionData()).thenThrow(RuntimeException()).thenReturn(Unit)

        viewModel.onResume(mock())
        verify(pixelSender, never()).reportCancellationFlowPlayStoreCancelled(any(), any(), any())

        viewModel.onResume(mock())
        verify(pixelSender).reportCancellationFlowPlayStoreCancelled(
            entry = CancellationEntry.CANCELLATION,
            isFreeTrial = false,
            daysSincePurchase = DaysSincePurchaseBucket.D0,
        )
    }

    @Test
    fun whenRefreshSucceedsAfterReturningFromPlayStoreThenDoNotCheckAgainOnNextResume() = runTest {
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google")
        viewModel.onCreate(mock())
        viewModel.onManagePlayStoreSubscriptionClicked()
        viewModel.onStop(mock())
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")

        viewModel.onResume(mock())
        viewModel.onResume(mock())

        verify(pixelSender, times(1)).reportCancellationFlowPlayStoreCancelled(any(), any(), any())
    }

    @Test
    fun whenPendingPlayStoreReturnRestoredAndSubscriptionCancelledThenReportCancelled() = runTest {
        whenever(currentTimeProvider.currentTimeMillis()).thenReturn(1234 + 10 * DAY_MILLIS)
        stubReadySubscription(status = NOT_AUTO_RENEWABLE, platform = "google")
        viewModel.onPendingPlayStoreReturnRestored(
            PendingPlayStoreReturn(entry = CancellationEntry.MANAGE, isFreeTrial = true, startedAt = 1234),
        )
        viewModel.onCreate(mock())

        viewModel.onResume(mock())

        verify(pixelSender).reportCancellationFlowPlayStoreCancelled(
            entry = CancellationEntry.MANAGE,
            isFreeTrial = true,
            daysSincePurchase = DaysSincePurchaseBucket.D8_30,
        )
    }

    @Test
    fun whenPendingPlayStoreReturnSavedThenItIsRestoredFromBundle() = runTest {
        stubReadySubscription(status = AUTO_RENEWABLE, platform = "google", activeOffers = listOf(ActiveOfferType.TRIAL))
        viewModel.onCancellationFlowFinished(storeCancellationRequested = true)

        val saved = viewModel.pendingPlayStoreReturn()!!

        assertEquals(
            PendingPlayStoreReturn(entry = CancellationEntry.CANCELLATION, isFreeTrial = true, startedAt = 1234),
            saved,
        )
        assertEquals(saved, PendingPlayStoreReturn.fromBundle(saved.toBundle()))
    }

    private fun givenCancellationFlowEnabled(enabled: Boolean) {
        subscriptionsFeature.subscriptionCancellationFlow().setRawStoredState(Toggle.State(enable = enabled))
    }

    private fun givenUndoSubscriptionCancellationEnabled(enabled: Boolean) {
        subscriptionsFeature.undoSubscriptionCancellationAllLanguages().setRawStoredState(Toggle.State(enable = enabled))
    }

    private suspend fun stubReadySubscription(
        startedAt: Long = 1234,
        status: SubscriptionStatus = AUTO_RENEWABLE,
        platform: String = "android",
        activeOffers: List<ActiveOfferType> = listOf(),
        productId: String = SubscriptionsConstants.MONTHLY_PLAN_US,
    ) {
        whenever(subscriptionUnifiedFeedback.shouldUseUnifiedFeedback(any())).thenReturn(false)
        whenever(subscriptionsManager.getSubscription()).thenReturn(
            Subscription(
                productId = productId,
                billingPeriod = "Monthly",
                startedAt = startedAt,
                expiresOrRenewsAt = 1701694623000,
                status = status,
                platform = platform,
                activeOffers = activeOffers,
            ),
        )
        whenever(subscriptionsManager.getAccount()).thenReturn(
            Account(email = null, externalId = "external_id"),
        )
        val flowTest: MutableSharedFlow<SubscriptionStatus> = MutableSharedFlow(replay = 1)
        flowTest.tryEmit(status)
        whenever(subscriptionsManager.subscriptionStatus).thenReturn(flowTest)
    }

    private companion object {
        private const val FIFTEEN_DAYS_MILLIS = 15L * 24 * 60 * 60 * 1000
        private const val DAY_MILLIS = 24L * 60 * 60 * 1000

        // Midday UTC so the formatted date is the same in any test machine timezone
        private val ELIGIBILITY = WithdrawalEligibility(
            eligibleUntil = 1792065600000,
            refundAmount = BigDecimal("9.99"),
            refundCurrency = "EUR",
        )
        private const val REQUESTED_AT_MILLIS = 1791288000000L
        private val WITHDRAWAL_SUCCESS = WithdrawalResult.Success(
            refund = Refund(amount = BigDecimal("9.99"), currency = "EUR"),
            requestedAtMillis = REQUESTED_AT_MILLIS,
        )
    }
}
