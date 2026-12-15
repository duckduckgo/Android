package com.duckduckgo.autofill.impl.importing

import com.duckduckgo.autofill.api.AutofillFeature
import com.duckduckgo.autofill.impl.importing.RealInBrowserImportPromo.Companion.MAX_PROMO_SHOWN_COUNT
import com.duckduckgo.autofill.impl.importing.capability.PasswordImportAvailability
import com.duckduckgo.autofill.impl.store.InternalAutofillStore
import com.duckduckgo.autofill.impl.store.NeverSavedSiteRepository
import com.duckduckgo.autofill.impl.time.TimeProvider
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.mockito.Mockito.mock
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.whenever
import java.util.concurrent.TimeUnit

@RunWith(Parameterized::class)
class RealInBrowserImportPromoParameterizedTest(
    private val testCase: CanShowPromoTestCase,
) {
    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val autofillFeature = FakeFeatureToggleFactory.create(AutofillFeature::class.java)

    private val autofillStore: InternalAutofillStore = mock()
    private val neverSavedSiteRepository: NeverSavedSiteRepository = mock()
    private val passwordImportAvailability: PasswordImportAvailability = mock()
    private val inBrowserPromoPreviousPromptsStore: InBrowserPromoPreviousPromptsStore = mock()

    private val testee = RealInBrowserImportPromo(
        autofillStore = autofillStore,
        dispatchers = coroutineTestRule.testDispatcherProvider,
        neverSavedSiteRepository = neverSavedSiteRepository,
        autofillFeature = autofillFeature,
        passwordImportAvailability = passwordImportAvailability,
        inBrowserPromoPreviousPromptsStore = inBrowserPromoPreviousPromptsStore,
        timeProvider = object : TimeProvider {
            override fun currentTimeMillis(): Long = NOW
        },
    )

    @Before
    fun setup() = runTest {
        whenever(autofillStore.hasEverImportedPasswords).thenReturn(testCase.hasEverImportedPasswords)
        whenever(autofillStore.hasDeclinedInBrowserPasswordImportPromo).thenReturn(testCase.hasDeclinedPromo)
        whenever(autofillStore.getCredentialCount()).thenReturn(flowOf(testCase.credentialCount))
        whenever(autofillStore.inBrowserImportPromoShownCount).thenReturn(testCase.promoShownCount)
        whenever(autofillStore.inBrowserImportPromoLastShownTimestamp).thenReturn(testCase.promoLastShownTimestamp)
        whenever(neverSavedSiteRepository.isInNeverSaveList(EXAMPLE_URL)).thenReturn(false)
        whenever(neverSavedSiteRepository.isInNeverSaveList(NEVER_SAVE_URL)).thenReturn(true)
        autofillFeature.canPromoteImportGooglePasswordsInBrowser().setRawStoredState(State(enable = testCase.inBrowserPromoFeatureEnabled))
        autofillFeature.self().setRawStoredState(State(enable = testCase.autofillFeatureEnabled))
        whenever(passwordImportAvailability.canImport()).thenReturn(testCase.webViewSupportsImportingPasswords)
        whenever(inBrowserPromoPreviousPromptsStore.hasPromoBeenDisplayed(anyOrNull())).thenReturn(testCase.promoPreviouslyShownForUrl)
    }

    @Test
    fun inBrowserPromoRules() = runTest {
        val result = testee.canShowPromo(testCase.credentialsAvailableForCurrentPage, testCase.url, testCase.browserMode)
        assertEquals(testCase.description, testCase.expected, result)
    }

    companion object {

        @JvmStatic
        @Parameterized.Parameters(name = "{index}: {0}")
        fun data(): List<CanShowPromoTestCase> {
            return listOf(
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    expected = true,
                    description = "eligible: all conditions met",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = true,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: credentials available for current page",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = false,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: can import password feature disabled",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = false,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: autofill feature disabled",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = true,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: has ever imported passwords",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = true,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: user has declined promo",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(RealInBrowserImportPromo.MAX_CREDENTIALS_FOR_PROMO - 1),
                    promoShownCount = 0,
                    expected = true,
                    description = "eligible: credentialCount just below max",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(RealInBrowserImportPromo.MAX_CREDENTIALS_FOR_PROMO),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: credential count at max limit",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(RealInBrowserImportPromo.MAX_CREDENTIALS_FOR_PROMO + 1),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: credentialCount just above max",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = MAX_PROMO_SHOWN_COUNT - 1,
                    expected = true,
                    description = "eligible: promoShownCount just below max",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = MAX_PROMO_SHOWN_COUNT,
                    expected = false,
                    description = "ineligible: promo shown count at max limit",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = MAX_PROMO_SHOWN_COUNT + 1,
                    expected = false,
                    description = "ineligible: promoShownCount just above max",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = NEVER_SAVE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: url in never save list",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = null,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: url is null",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = true,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = false,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = true,
                    hasDeclinedPromo = true,
                    credentialCount = Result.success(RealInBrowserImportPromo.MAX_CREDENTIALS_FOR_PROMO),
                    promoShownCount = MAX_PROMO_SHOWN_COUNT,
                    expected = false,
                    description = "ineligible: multiple disqualifying conditions",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    webViewSupportsImportingPasswords = false,
                    expected = false,
                    description = "ineligible: webview does not support importing",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    webViewSupportsImportingPasswords = true,
                    promoPreviouslyShownForUrl = true,
                    expected = false,
                    description = "ineligible: promo previously shown for url",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    webViewSupportsImportingPasswords = true,
                    promoPreviouslyShownForUrl = false,
                    expected = true,
                    description = "eligible: promo not previously shown for url",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = "https://duckduckgo.com/email/login",
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    webViewSupportsImportingPasswords = true,
                    promoPreviouslyShownForUrl = false,
                    expected = false,
                    description = "ineligible: promo won't show for Email Protection URLs",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.failure(Exception("test")),
                    promoShownCount = 0,
                    expected = false,
                    description = "ineligible: couldn't retrieve credentials count",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 0,
                    browserMode = BrowserMode.FIRE,
                    expected = false,
                    description = "ineligible: fire mode active",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 3,
                    promoLastShownTimestamp = null,
                    expected = true,
                    description = "eligible: shown 3 times",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 4,
                    promoLastShownTimestamp = null,
                    expected = false,
                    description = "ineligible: shown 4 times",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 1,
                    promoLastShownTimestamp = null,
                    expected = true,
                    description = "eligible: shown before but no last shown time saved",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 1,
                    promoLastShownTimestamp = NOW - TimeUnit.DAYS.toMillis(1),
                    expected = false,
                    description = "ineligible: last shown 1 day ago",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 1,
                    promoLastShownTimestamp = NOW - TimeUnit.DAYS.toMillis(2) + 1,
                    expected = false,
                    description = "ineligible: last shown just under 2 days ago",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 1,
                    promoLastShownTimestamp = NOW - TimeUnit.DAYS.toMillis(2),
                    expected = true,
                    description = "eligible: last shown exactly 2 days ago",
                ),
                CanShowPromoTestCase(
                    credentialsAvailableForCurrentPage = false,
                    url = EXAMPLE_URL,
                    inBrowserPromoFeatureEnabled = true,
                    autofillFeatureEnabled = true,
                    hasEverImportedPasswords = false,
                    hasDeclinedPromo = false,
                    credentialCount = Result.success(0),
                    promoShownCount = 1,
                    promoLastShownTimestamp = NOW - TimeUnit.DAYS.toMillis(3),
                    expected = true,
                    description = "eligible: last shown 3 days ago",
                ),
            )
        }

        private const val EXAMPLE_URL = "https://example.com"
        private const val NEVER_SAVE_URL = "https://neversave.example.com"
        private val NOW = TimeUnit.DAYS.toMillis(100)
    }

    override fun toString(): String {
        return testCase.description
    }
}

data class CanShowPromoTestCase(
    val credentialsAvailableForCurrentPage: Boolean,
    val url: String?,
    val inBrowserPromoFeatureEnabled: Boolean,
    val autofillFeatureEnabled: Boolean,
    val hasEverImportedPasswords: Boolean,
    val hasDeclinedPromo: Boolean,
    val credentialCount: Result<Int>,
    val promoShownCount: Int,
    val promoLastShownTimestamp: Long? = null,
    val webViewSupportsImportingPasswords: Boolean = true,
    val promoPreviouslyShownForUrl: Boolean = false,
    val browserMode: BrowserMode = BrowserMode.REGULAR,
    val expected: Boolean,
    val description: String,
) {
    override fun toString() = description
}
