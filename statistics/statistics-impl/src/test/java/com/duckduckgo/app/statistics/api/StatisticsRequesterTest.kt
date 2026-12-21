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

package com.duckduckgo.app.statistics.api

import com.duckduckgo.anrs.api.CrashLogger
import com.duckduckgo.app.statistics.model.Atb
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.StatisticsPixelName
import com.duckduckgo.app.statistics.store.StatisticsDataStore
import com.duckduckgo.app.statistics.user_segments.SegmentCalculation
import com.duckduckgo.app.statistics.user_segments.SegmentCalculation.ActivityType.SEARCH
import com.duckduckgo.app.statistics.user_segments.UsageHistory
import com.duckduckgo.app.statistics.user_segments.UserSegmentsPixelSender
import com.duckduckgo.autofill.api.email.EmailManager
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.InstantSchedulersRule
import com.duckduckgo.common.utils.device.DeviceInfo
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.experiments.api.VariantManager
import io.reactivex.Observable
import io.reactivex.subjects.PublishSubject
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyBlocking
import org.mockito.kotlin.whenever

class StatisticsRequesterTest {

    private var mockStatisticsStore: StatisticsDataStore = mock()
    private var mockService: StatisticsService = mock()
    private var mockResponseBody: ResponseBody = mock()
    private var mockVariantManager: VariantManager = mock()
    private val mockEmailManager: EmailManager = mock()
    private val mockDeviceInfo: DeviceInfo = mock()

    private val mockUsageHistory: UsageHistory = mock()
    private val mockSegmentCalculation: SegmentCalculation = mock()
    private val mockPixel: Pixel = mock()
    private val mockPlugin: AtbLifecyclePlugin = mock()

    @get:Rule
    val schedulers = InstantSchedulersRule()

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val userSegmentsPixelSender = UserSegmentsPixelSender(
        mockUsageHistory,
        mockSegmentCalculation,
        mockPixel,
        coroutineTestRule.testScope,
        coroutineTestRule.testDispatcherProvider,
        mock<CrashLogger>(),
    )

    private val plugins = object : PluginPoint<AtbLifecyclePlugin> {
        override fun getPlugins(): Collection<AtbLifecyclePlugin> {
            return listOf(mockPlugin, userSegmentsPixelSender)
        }
    }

    private var testee: StatisticsRequester = StatisticsRequester(
        mockStatisticsStore,
        mockService,
        mockVariantManager,
        plugins,
        mockEmailManager,
        TestScope(),
        coroutineTestRule.testDispatcherProvider,
        mockDeviceInfo,
    )

    @Before
    fun before() {
        whenever(mockVariantManager.getVariantKey()).thenReturn("ma")
        whenever(mockVariantManager.defaultVariantKey()).thenReturn("")
        whenever(mockDeviceInfo.formFactor()).thenReturn(DeviceInfo.FormFactor.PHONE)
        whenever(mockService.atb(any(), any(), any())).thenReturn(Observable.just(ATB))
        whenever(mockService.updateSearchAtb(any(), any(), any(), any(), any())).thenReturn(Observable.just(Atb(NEW_ATB)))
        whenever(mockService.updateDuckAiAtb(any(), any(), any(), any(), any())).thenReturn(Observable.just(Atb(NEW_ATB)))
        whenever(mockService.exti(any(), any(), any())).thenReturn(Observable.just(mockResponseBody))
        runBlocking {
            whenever(mockUsageHistory.getSearchUsageHistory()).thenReturn(listOf(NEW_ATB))
            whenever(mockSegmentCalculation.computeUserSegmentForActivityType(eq(SEARCH), any())).thenReturn(SEARCH_SEGMENT)
        }
    }

    @Test
    fun whenUpdateVersionPresentDuringRefreshSearchRetentionThenPreviousAtbIsReplacedWithUpdateVersion() {
        configureStoredStatistics()
        whenever(mockService.updateSearchAtb(any(), any(), any(), any(), eq(0))).thenReturn(Observable.just(UPDATE_ATB))
        testee.refreshSearchRetentionAtb()
        verify(mockStatisticsStore).atb = Atb(UPDATE_ATB.updateVersion!!)
    }

    @Test
    fun whenUpdateVersionPresentDuringRefreshSearchRetentionThenPreviousVariantIsReplacedWithDefaultVariant() {
        configureStoredStatistics()
        whenever(mockService.updateSearchAtb(any(), any(), any(), any(), eq(0))).thenReturn(Observable.just(UPDATE_ATB))
        testee.refreshSearchRetentionAtb()
        verify(mockStatisticsStore).variant = ""
    }

    @Test
    fun whenUpdateVersionPresentDuringRefreshAppRetentionThenPreviousAtbIsReplacedWithUpdateVersion() {
        configureStoredStatistics()
        whenever(mockService.updateAppAtb(any(), any(), any(), any(), eq(0))).thenReturn(Observable.just(UPDATE_ATB))
        testee.refreshAppRetentionAtb()
        verify(mockStatisticsStore).atb = Atb(UPDATE_ATB.updateVersion!!)
    }

    @Test
    fun whenUpdateVersionPresentDuringRefreshAppRetentionThenPreviousVariantIsReplacedWithDefaultVariant() {
        configureStoredStatistics()
        whenever(mockService.updateAppAtb(any(), any(), any(), any(), eq(0))).thenReturn(Observable.just(UPDATE_ATB))
        testee.refreshAppRetentionAtb()
        verify(mockStatisticsStore).variant = ""
    }

    @Test
    fun whenNoStatisticsStoredThenInitializeAtbInvokesExti() {
        configureNoStoredStatistics()
        testee.initializeAtb()
        verify(mockService).atb(any(), any(), eq(0))
        verify(mockService).exti(eq(ATB_WITH_VARIANT), any(), any())
        verify(mockStatisticsStore).saveAtb(ATB)
    }

    @Test
    fun whenStatisticsStoredThenInitializeAtbDoesNothing() {
        configureStoredStatistics()
        testee.initializeAtb()
        verify(mockService, never()).atb(any(), any(), any())
        verify(mockService, never()).exti(eq(ATB.version), any(), any())
    }

    @Test
    fun whenNoStatisticsStoredThenRefreshSearchRetentionRetrievesAtbAndInvokesExti() {
        configureNoStoredStatistics()
        testee.refreshSearchRetentionAtb()
        verify(mockService).atb(any(), any(), any())
        verify(mockService).exti(eq(ATB_WITH_VARIANT), any(), any())
        verify(mockStatisticsStore).saveAtb(ATB)
    }

    @Test
    fun whenNoStatisticsStoredThenRefreshAppRetentionRetrievesAtbAndInvokesExti() {
        configureNoStoredStatistics()
        testee.refreshAppRetentionAtb()
        verify(mockService).atb(any(), any(), any())
        verify(mockService).exti(eq(ATB_WITH_VARIANT), any(), any())
        verify(mockStatisticsStore).saveAtb(ATB)
    }

    @Test
    fun whenExtiFailsThenAtbCleared() {
        whenever(mockService.exti(any(), any(), any())).thenReturn(Observable.error(Throwable()))
        configureNoStoredStatistics()
        testee.initializeAtb()
        verify(mockStatisticsStore).saveAtb(ATB)
        verify(mockStatisticsStore).clearAtb()
    }

    @Test
    fun whenStatisticsStoredThenRefreshIncludesRefreshedAtb() {
        configureStoredStatistics()
        val retentionAtb = "foo"
        whenever(mockStatisticsStore.searchRetentionAtb).thenReturn(retentionAtb)
        testee.refreshSearchRetentionAtb()
        verify(mockService).updateSearchAtb(eq(ATB_WITH_VARIANT), eq(retentionAtb), any(), any(), any())
    }

    @Test
    fun whenStatisticsStoredThenRefreshUpdatesAtb() {
        configureStoredStatistics()
        testee.refreshSearchRetentionAtb()
        verify(mockService).updateSearchAtb(eq(ATB_WITH_VARIANT), eq(ATB.version), any(), any(), any())
        verify(mockStatisticsStore).searchRetentionAtb = NEW_ATB
        verify(mockStatisticsStore, never()).atb = any()
        verify(mockStatisticsStore, never()).appRetentionAtb = any()
        verify(mockStatisticsStore, never()).duckaiRetentionAtb = any()
    }

    @Test
    fun whenStatisticsStoredThenRefreshAppUpdatesAtb() {
        configureStoredStatistics()
        whenever(mockService.updateAppAtb(any(), any(), any(), any(), any())).thenReturn(Observable.just(Atb(NEW_ATB)))
        testee.refreshAppRetentionAtb()
        verify(mockService).updateAppAtb(eq(ATB_WITH_VARIANT), eq(ATB.version), any(), any(), any())
        verify(mockStatisticsStore).appRetentionAtb = NEW_ATB
        verify(mockStatisticsStore, never()).atb = any()
        verify(mockStatisticsStore, never()).searchRetentionAtb = any()
        verify(mockStatisticsStore, never()).duckaiRetentionAtb = any()
    }

    @Test
    fun whenStatisticsStoredThenRefreshDuckAiSendsDuckAiAndSearchRequests() {
        configureStoredStatistics()
        whenever(mockStatisticsStore.duckaiRetentionAtb).thenReturn(DUCKAI_RETENTION_ATB)
        whenever(mockStatisticsStore.searchRetentionAtb).thenReturn(SEARCH_RETENTION_ATB)

        testee.refreshDuckAiRetentionAtb()

        verify(mockService).updateDuckAiAtb(eq(ATB_WITH_VARIANT), eq(DUCKAI_RETENTION_ATB), any(), any(), any())
        verify(mockService).updateSearchAtb(eq(ATB_WITH_VARIANT), eq(SEARCH_RETENTION_ATB), any(), any(), any())
        verify(mockStatisticsStore).duckaiRetentionAtb = NEW_ATB
        verify(mockStatisticsStore).searchRetentionAtb = NEW_ATB
        verify(mockStatisticsStore, never()).atb = any()
        verify(mockStatisticsStore, never()).appRetentionAtb = any()
    }

    @Test
    fun whenStatisticsStoredAndNoRetentionAtbsThenRefreshDuckAiSendsInstallAtbAsRetentionAtb() {
        configureStoredStatistics()
        whenever(mockStatisticsStore.searchRetentionAtb).thenReturn(null)

        testee.refreshDuckAiRetentionAtb()

        verify(mockService).updateDuckAiAtb(eq(ATB_WITH_VARIANT), eq(ATB.version), any(), any(), any())
        verify(mockService).updateSearchAtb(eq(ATB_WITH_VARIANT), eq(ATB.version), any(), any(), any())
    }

    @Test
    fun whenRefreshDuckAiSucceedsThenDuckAiAndSearchPluginsAreEachNotifiedOnce() {
        configureStoredStatistics()
        val metadata = mapOf("key" to "value")

        testee.refreshDuckAiRetentionAtb(metadata)

        verify(mockPlugin, times(1)).onDuckAiRetentionAtbRefreshed(ATB.version, NEW_ATB, metadata)
        verify(mockPlugin, times(1)).onSearchRetentionAtbRefreshed(ATB.version, NEW_ATB)
        verify(mockPlugin, never()).onWebSearchRetentionAtbRefreshed(any(), any())
    }

    @Test
    fun whenRefreshDuckAiSucceedsThenSearchUsageSegmentsAreUpdatedOnce() {
        configureStoredStatistics()

        testee.refreshDuckAiRetentionAtb()

        verifyBlocking(mockUsageHistory, times(1)) { addSearchUsage(NEW_ATB) }
        verify(mockPixel).fire(
            pixelName = eq(StatisticsPixelName.RETENTION_SEGMENTS.pixelName),
            parameters = eq(SEARCH_SEGMENT.toPixelParams()),
            encodedParameters = any(),
            type = any(),
        )
    }

    @Test
    fun whenRefreshDuckAiAndSearchRequestFailsThenDuckAiAtbStillStoredAndNotified() {
        configureStoredStatistics()
        whenever(mockService.updateSearchAtb(any(), any(), any(), any(), any())).thenReturn(Observable.error(Throwable()))

        testee.refreshDuckAiRetentionAtb()

        verify(mockStatisticsStore).duckaiRetentionAtb = NEW_ATB
        verify(mockPlugin).onDuckAiRetentionAtbRefreshed(eq(ATB.version), eq(NEW_ATB), any())
        verify(mockStatisticsStore, never()).searchRetentionAtb = any()
        verifyBlocking(mockUsageHistory, never()) { addSearchUsage(any()) }
        verify(mockPlugin, never()).onSearchRetentionAtbRefreshed(any(), any())
    }

    @Test
    fun whenRefreshDuckAiAndDuckAiRequestFailsThenSearchAtbStillStoredAndSearchPluginsNotified() {
        configureStoredStatistics()
        whenever(mockService.updateDuckAiAtb(any(), any(), any(), any(), any())).thenReturn(Observable.error(Throwable()))

        testee.refreshDuckAiRetentionAtb()

        verify(mockStatisticsStore).searchRetentionAtb = NEW_ATB
        verifyBlocking(mockUsageHistory) { addSearchUsage(NEW_ATB) }
        verify(mockStatisticsStore, never()).duckaiRetentionAtb = any()
        verify(mockPlugin, never()).onDuckAiRetentionAtbRefreshed(any(), any(), any())
        verify(mockPlugin).onSearchRetentionAtbRefreshed(ATB.version, NEW_ATB)
    }

    @Test
    fun whenNoStatisticsStoredThenRefreshDuckAiOnlyInitializesAtb() {
        configureNoStoredStatistics()

        testee.refreshDuckAiRetentionAtb()

        verify(mockService, times(1)).atb(any(), any(), any())
        verify(mockService, never()).updateDuckAiAtb(any(), any(), any(), any(), any())
        verify(mockService, never()).updateSearchAtb(any(), any(), any(), any(), any())
    }

    @Test
    fun whenRefreshSearchSucceedsThenSearchPluginsAreNotifiedAndSegmentsUpdatedOnce() {
        configureStoredStatistics()

        testee.refreshSearchRetentionAtb()

        verify(mockPlugin).onSearchRetentionAtbRefreshed(ATB.version, NEW_ATB)
        verify(mockPlugin).onWebSearchRetentionAtbRefreshed(ATB.version, NEW_ATB)
        verifyBlocking(mockUsageHistory, times(1)) { addSearchUsage(NEW_ATB) }
        verify(mockService, never()).updateDuckAiAtb(any(), any(), any(), any(), any())
    }

    @Test
    fun whenSearchRequestInFlightThenPromptSearchRequestWaitsAndSendsTheStoredDay() {
        configureStoredStatistics()
        givenSearchRetentionAtbIsStored()
        val firstResponse = PublishSubject.create<Atb>()
        whenever(mockService.updateSearchAtb(any(), any(), any(), anyOrNull(), any()))
            .thenReturn(firstResponse, Observable.just(Atb(NEXT_DAY_ATB)))

        testee.refreshSearchRetentionAtb()
        testee.refreshDuckAiRetentionAtb()

        verify(mockService, times(1)).updateSearchAtb(any(), any(), any(), anyOrNull(), any())

        firstResponse.onNext(Atb(NEW_ATB))
        firstResponse.onComplete()

        val retentionAtbs = argumentCaptor<String>()
        verify(mockService, times(2)).updateSearchAtb(any(), retentionAtbs.capture(), any(), anyOrNull(), any())
        assertEquals(listOf(ATB.version, NEW_ATB), retentionAtbs.allValues)
        verify(mockPlugin).onSearchRetentionAtbRefreshed(ATB.version, NEW_ATB)
        verify(mockPlugin).onSearchRetentionAtbRefreshed(NEW_ATB, NEXT_DAY_ATB)
    }

    @Test
    fun whenSearchRequestInFlightFailsThenWaitingSearchRequestIsStillSent() {
        configureStoredStatistics()
        givenSearchRetentionAtbIsStored()
        val firstResponse = PublishSubject.create<Atb>()
        whenever(mockService.updateSearchAtb(any(), any(), any(), anyOrNull(), any()))
            .thenReturn(firstResponse, Observable.just(Atb(NEW_ATB)))

        testee.refreshSearchRetentionAtb()
        testee.refreshSearchRetentionAtb()
        firstResponse.onError(Throwable())

        val retentionAtbs = argumentCaptor<String>()
        verify(mockService, times(2)).updateSearchAtb(any(), retentionAtbs.capture(), any(), anyOrNull(), any())
        assertEquals(listOf(ATB.version, ATB.version), retentionAtbs.allValues)
        verify(mockPlugin, times(1)).onSearchRetentionAtbRefreshed(any(), any())
        verify(mockPlugin).onSearchRetentionAtbRefreshed(ATB.version, NEW_ATB)
    }

    @Test
    fun whenSearchResponseReplacesAtbThenWaitingSearchRequestSendsTheReplacement() {
        configureStoredStatistics()
        givenSearchRetentionAtbIsStored()
        var storedAtb = ATB
        whenever(mockStatisticsStore.atb).thenAnswer { storedAtb }
        doAnswer {
            storedAtb = it.getArgument(0)
            null
        }.whenever(mockStatisticsStore).atb = any()
        val firstResponse = PublishSubject.create<Atb>()
        whenever(mockService.updateSearchAtb(any(), any(), any(), anyOrNull(), any()))
            .thenReturn(firstResponse, Observable.just(Atb(NEW_ATB)))

        testee.refreshSearchRetentionAtb()
        testee.refreshSearchRetentionAtb()
        firstResponse.onNext(UPDATE_ATB)
        firstResponse.onComplete()

        val atbs = argumentCaptor<String>()
        verify(mockService, times(2)).updateSearchAtb(atbs.capture(), any(), any(), anyOrNull(), any())
        assertEquals(listOf(ATB_WITH_VARIANT, "v99-1ma"), atbs.allValues)
    }

    @Test
    fun whenSearchListenerThrowsThenErrorIsNotUncaughtAndNextSearchRefreshStillRuns() {
        configureStoredStatistics()
        val uncaught = mutableListOf<Throwable>()
        val throwingPlugin: AtbLifecyclePlugin = mock()
        whenever(throwingPlugin.onSearchRetentionAtbRefreshed(any(), any())).thenThrow(IllegalStateException())
        val testee = StatisticsRequester(
            mockStatisticsStore,
            mockService,
            mockVariantManager,
            object : PluginPoint<AtbLifecyclePlugin> {
                override fun getPlugins(): Collection<AtbLifecyclePlugin> = listOf(throwingPlugin)
            },
            mockEmailManager,
            CoroutineScope(SupervisorJob() + CoroutineExceptionHandler { _, e -> uncaught += e }),
            coroutineTestRule.testDispatcherProvider,
            mockDeviceInfo,
        )

        testee.refreshSearchRetentionAtb()
        testee.refreshSearchRetentionAtb()

        assertEquals(emptyList<Throwable>(), uncaught)
        verify(mockService, times(2)).updateSearchAtb(any(), any(), any(), anyOrNull(), any())
    }

    @Test
    fun whenAtbRequestThrowsBeforeItIsSentThenNextInitializationRequestsAtbAgain() {
        configureNoStoredStatistics()
        whenever(mockService.atb(any(), any(), any())).thenThrow(IllegalStateException()).thenReturn(Observable.just(ATB))

        runCatching { testee.initializeAtb() }
        testee.initializeAtb()

        verify(mockService, times(2)).atb(any(), any(), any())
    }

    @Test
    fun whenAlreadyInitializedWithLegacyAtbThenInitializationRemovesLegacyVariant() {
        configureStoredStatistics()
        whenever(mockVariantManager.defaultVariantKey()).thenReturn("")
        whenever(mockStatisticsStore.atb).thenReturn(Atb("v123ma"))
        testee.initializeAtb()
        verify(mockStatisticsStore).atb = Atb("v123")
        verify(mockStatisticsStore).variant = ""
    }

    @Test
    fun whenInitializeAtbAndEmailEnabledThenEmailSignalToTrue() {
        whenever(mockEmailManager.isSignedIn()).thenReturn(true)
        configureNoStoredStatistics()

        testee.initializeAtb()

        verify(mockService).atb(any(), any(), eq(1))
    }

    @Test
    fun whenRefreshSearchAtbAndEmailEnabledThenEmailSignalToTrue() {
        whenever(mockEmailManager.isSignedIn()).thenReturn(true)
        configureStoredStatistics()
        whenever(mockService.updateSearchAtb(any(), any(), any(), any(), eq(1))).thenReturn(Observable.just(UPDATE_ATB))

        testee.refreshSearchRetentionAtb()

        verify(mockService).updateSearchAtb(any(), any(), any(), any(), eq(1))
    }

    @Test
    fun whenRefreshAppRetentionAndEmailEnabledThenEmailSignalToTrue() {
        whenever(mockEmailManager.isSignedIn()).thenReturn(true)
        configureStoredStatistics()
        whenever(mockService.updateAppAtb(any(), any(), any(), any(), eq(1))).thenReturn(Observable.just(UPDATE_ATB))

        testee.refreshAppRetentionAtb()

        verify(mockService).updateAppAtb(any(), any(), any(), any(), eq(1))
    }

    @Test
    fun whenInitializeAtbAndDeviceIsTabletThenTabletSignalToTrue() {
        whenever(mockDeviceInfo.formFactor()).thenReturn(DeviceInfo.FormFactor.TABLET)
        configureNoStoredStatistics()

        testee.initializeAtb()

        verify(mockService).atb(eq(1), any(), any())
    }

    @Test
    fun whenInitializeAtbAndDeviceIsPhoneThenTabletSignalToFalse() {
        whenever(mockDeviceInfo.formFactor()).thenReturn(DeviceInfo.FormFactor.PHONE)
        configureNoStoredStatistics()

        testee.initializeAtb()

        verify(mockService).atb(eq(0), any(), any())
    }

    @Test
    fun whenAtbInitializationInFlightThenConcurrentRefreshesDoNotStartAnotherInstall() {
        configureNoStoredStatistics()
        val atbResponse = PublishSubject.create<Atb>()
        whenever(mockService.atb(any(), any(), any())).thenReturn(atbResponse)

        testee.refreshDuckAiRetentionAtb()
        testee.refreshSearchRetentionAtb()
        testee.initializeAtb()
        atbResponse.onNext(ATB)
        atbResponse.onComplete()

        verify(mockService, times(1)).atb(any(), any(), any())
        verify(mockService, times(1)).exti(eq(ATB_WITH_VARIANT), any(), any())
        verify(mockStatisticsStore, never()).clearAtb()
    }

    @Test
    fun whenAtbInitializationFailedThenNextInitializationRequestsAtbAgain() {
        configureNoStoredStatistics()
        val atbResponse = PublishSubject.create<Atb>()
        whenever(mockService.atb(any(), any(), any())).thenReturn(atbResponse)

        testee.initializeAtb()
        atbResponse.onError(Throwable())
        whenever(mockService.atb(any(), any(), any())).thenReturn(Observable.just(ATB))
        testee.initializeAtb()

        verify(mockStatisticsStore).clearAtb()
        verify(mockService, times(2)).atb(any(), any(), any())
        verify(mockService).exti(eq(ATB_WITH_VARIANT), any(), any())
        verify(mockStatisticsStore).saveAtb(ATB)
    }

    @Test
    fun whenAtbInitializationSucceededAndInstallationStatisticsMissingThenNextInitializationRequestsAtbAgain() {
        configureNoStoredStatistics()
        val atbResponse = PublishSubject.create<Atb>()
        whenever(mockService.atb(any(), any(), any())).thenReturn(atbResponse)

        testee.initializeAtb()
        atbResponse.onNext(ATB)
        atbResponse.onComplete()
        whenever(mockService.atb(any(), any(), any())).thenReturn(Observable.just(ATB))
        testee.initializeAtb()

        verify(mockService, times(2)).atb(any(), any(), any())
        verify(mockService, times(2)).exti(eq(ATB_WITH_VARIANT), any(), any())
    }

    @Test
    fun whenAtbInitializationCompletesBetweenConcurrentCallersStatisticsCheckAndGuardThenAnotherInstallIsNotStarted() {
        configureNoStoredStatistics()
        val firstAtbResponse = PublishSubject.create<Atb>()
        whenever(mockService.atb(any(), any(), any())).thenReturn(firstAtbResponse, Observable.error(Throwable()))
        var installationStatisticsReads = 0
        whenever(mockStatisticsStore.hasInstallationStatistics).thenAnswer {
            installationStatisticsReads++
            when (installationStatisticsReads) {
                1 -> false
                2 -> {
                    firstAtbResponse.onNext(ATB)
                    firstAtbResponse.onComplete()
                    false
                }
                else -> true
            }
        }

        testee.initializeAtb()
        testee.initializeAtb()
        firstAtbResponse.onNext(ATB)
        firstAtbResponse.onComplete()

        verify(mockService, times(1)).atb(any(), any(), any())
        verify(mockService, times(1)).exti(eq(ATB_WITH_VARIANT), any(), any())
        verify(mockStatisticsStore, never()).clearAtb()
    }

    @Test
    fun whenAtbAlreadyInitializedThenLaterInitializationWithoutStatisticsRequestsAtb() {
        configureStoredStatistics()
        testee.initializeAtb()

        configureNoStoredStatistics()
        testee.initializeAtb()

        verify(mockService).atb(any(), any(), any())
        verify(mockService).exti(eq(ATB_WITH_VARIANT), any(), any())
    }

    private fun configureNoStoredStatistics() {
        whenever(mockStatisticsStore.hasInstallationStatistics).thenReturn(false)
        whenever(mockStatisticsStore.atb).thenReturn(null)
        whenever(mockStatisticsStore.searchRetentionAtb).thenReturn(null)
    }

    private fun givenSearchRetentionAtbIsStored() {
        var storedSearchAtb: String? = ATB.version
        whenever(mockStatisticsStore.searchRetentionAtb).thenAnswer { storedSearchAtb }
        doAnswer {
            storedSearchAtb = it.getArgument(0)
            null
        }.whenever(mockStatisticsStore).searchRetentionAtb = any()
    }

    private fun configureStoredStatistics() {
        whenever(mockStatisticsStore.hasInstallationStatistics).thenReturn(true)
        whenever(mockStatisticsStore.atb).thenReturn(ATB)
        whenever(mockStatisticsStore.searchRetentionAtb).thenReturn(ATB.version)
    }

    companion object {
        private val ATB = Atb("v105-2")
        private val UPDATE_ATB = Atb("v105-2", updateVersion = "v99-1")
        private const val ATB_WITH_VARIANT = "v105-2ma"
        private const val NEW_ATB = "v105-4"
        private const val NEXT_DAY_ATB = "v105-5"
        private const val SEARCH_RETENTION_ATB = "v105-3"
        private const val DUCKAI_RETENTION_ATB = "v105-1"
        private val SEARCH_SEGMENT = SegmentCalculation.UserSegment(
            activityType = "search",
            cohortAtb = ATB.version,
            newSetAtb = NEW_ATB,
            countAsWau = true,
            countAsMau = "tttt",
            segmentsToday = listOf("first_month"),
            segmentsPrevWeek = emptyList(),
        )
    }
}
