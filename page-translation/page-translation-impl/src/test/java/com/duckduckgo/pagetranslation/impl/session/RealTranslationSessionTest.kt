/*
 * Copyright (c) 2026 DuckDuckGo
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

package com.duckduckgo.pagetranslation.impl.session

import android.webkit.WebView
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pagetranslation.impl.engine.BatchTranslation
import com.duckduckgo.pagetranslation.impl.engine.CacheScope
import com.duckduckgo.pagetranslation.impl.engine.EngineTemperature
import com.duckduckgo.pagetranslation.impl.engine.RealTranslationCache
import com.duckduckgo.pagetranslation.impl.engine.TranslationEngine
import com.duckduckgo.pagetranslation.impl.engine.TranslationUnit
import com.duckduckgo.pagetranslation.impl.error.Connectivity
import com.duckduckgo.pagetranslation.impl.error.TranslationError
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.DownloadRequest
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDirectories
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDownloadState
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackScheduler
import com.duckduckgo.pagetranslation.impl.messaging.PageReply
import com.duckduckgo.pagetranslation.impl.messaging.PageTranslationMessaging
import com.duckduckgo.pagetranslation.impl.messaging.PageUnit
import com.duckduckgo.pagetranslation.impl.messaging.UnitTranslation
import com.duckduckgo.pagetranslation.impl.offer.Detection
import com.duckduckgo.pagetranslation.impl.offer.TranslationOffer
import com.duckduckgo.pagetranslation.impl.offer.TranslationOfferRules
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixelNames
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.TranslationEntry
import com.duckduckgo.pagetranslation.impl.pixels.verifyCountAndDaily
import com.duckduckgo.pagetranslation.impl.session.SessionState.Downloading
import com.duckduckgo.pagetranslation.impl.session.SessionState.Idle
import com.duckduckgo.pagetranslation.impl.session.SessionState.PartlyTranslated
import com.duckduckgo.pagetranslation.impl.session.SessionState.Translated
import com.duckduckgo.pagetranslation.impl.session.SessionState.Translating
import com.duckduckgo.pagetranslation.impl.translate.LanguagePackDownloadPrompt
import com.duckduckgo.pagetranslation.impl.translationFeature
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class RealTranslationSessionTest {
    @get:Rule
    val coroutineRule = CoroutineTestRule(StandardTestDispatcher())

    private val messaging = FakePageTranslationMessaging()
    private val engine = FakeTranslationEngine()
    private val clock = TestTimeSource()
    private val isVisible = MutableStateFlow(true)
    private val state = MutableStateFlow<SessionState>(Idle)
    private val failures = mutableListOf<TranslationFailure>()
    private var installedPairs = setOf(PAIR)
    private val directories: LanguagePackDirectories = mock { on { getInstalledPairs() } doReturn installedPairs }
    private val downloadStates = MutableStateFlow<LanguagePackDownloadState>(LanguagePackDownloadState.InProgress(0, 0))
    private val scheduler: LanguagePackScheduler = mock {
        onBlocking { download(PAIR) } doReturn DownloadRequest.Queued(DOWNLOAD_ID)
        on { getDownloadStateFlow(DOWNLOAD_ID) } doReturn downloadStates
    }
    private val downloadPrompt: LanguagePackDownloadPrompt = mock { onBlocking { confirmDownload(PAIR) } doReturn true }
    private var online = true
    private val connectivity: Connectivity = mock { on { isOnline() } doAnswer { online } }
    private val errors = mutableListOf<Pair<TranslationError, LanguagePair>>()
    private val offerRules: TranslationOfferRules = mock()
    private val offers = mutableListOf<TranslationOffer>()
    private val pixel: Pixel = mock()
    private var cacheGeneration = 0
    private val session = RealTranslationSession(
        cacheScope = { CacheScope("site", cacheGeneration++) },
        timeOrigin = TIME_ORIGIN,
        messaging = messaging,
        engine = engine,
        planner = RealTranslationBatchPlanner(translationFeature()),
        directories = directories,
        scheduler = scheduler,
        downloadPrompt = downloadPrompt,
        offerRules = offerRules,
        connectivity = connectivity,
        pixels = PageTranslationPixels(pixel),
        isVisible = isVisible,
        onOffer = { offers += it },
        onStateChanged = { state.value = it },
        onFailed = { failures += it },
        onError = { error, pair -> errors += error to pair },
        scope = CoroutineScope(coroutineRule.testDispatcher),
        io = coroutineRule.testDispatcher,
        timeSource = clock,
    )

    @Test
    fun reportTheStartWithAnInstalledPack() = runSessionTest {
        session.translate(PAIR, TranslationEntry.Banner)
        runCurrent()

        pixel.verifyCountAndDaily("translate_started", mapOf("entry" to "banner", "downloaded" to "false", "pair" to PAIR.key))
    }

    @Test
    fun reportTheStartWhenAPackDownloadIsConfirmed() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())

        session.translate(PAIR, TranslationEntry.Retry)
        runCurrent()

        pixel.verifyCountAndDaily("translate_started", mapOf("entry" to "retry", "downloaded" to "true", "pair" to PAIR.key))
    }

    @Test
    fun reportTheOfferForTheDetectedLanguage() = runSessionTest {
        val detection = Detection.Reliable("es")
        val offer = TranslationOffer.Translate(PAIR, withBanner = false)
        whenever(offerRules.decide(TabContent.WebPage, detection, bannerSuppressed = true)).thenReturn(offer)

        session.detect(SAMPLE, TabContent.WebPage, isBannerSuppressed = true)
        engine.detection.complete(detection)
        runCurrent()

        assertEquals(listOf(SAMPLE), engine.detectedTexts)
        assertEquals(listOf(offer), offers)
    }

    @Test
    fun dropADetectionThatArrivesAfterTheSessionEnded() = runSessionTest {
        session.detect(SAMPLE, TabContent.WebPage, isBannerSuppressed = false)
        runCurrent()

        session.end()
        engine.detection.complete(Detection.Reliable("es"))
        runCurrent()

        assertTrue(offers.isEmpty())
    }

    @Test
    fun injectTheBundleIntoItsDocument() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))

        translate()

        assertEquals(listOf(TIME_ORIGIN), messaging.injected)
    }

    @Test
    fun applyTheViewportsBatchesFirstThenTheRestInPageOrder() = runSessionTest {
        messaging.units = listOf(
            createPlainUnit(0, "a"),
            createPlainUnit(1, "b", vp = true),
            createHtmlUnit(2, "<b>c</b>", vp = true),
            createPlainUnit(3, "d"),
        )

        translate()

        assertEquals(
            listOf(
                listOf(UnitTranslation(1, "B", isHtml = false)),
                listOf(UnitTranslation(2, "<B>C</B>", isHtml = true)),
                listOf(UnitTranslation(0, "A", isHtml = false), UnitTranslation(3, "D", isHtml = false)),
            ),
            messaging.applied,
        )
        assertEquals(Translated, state.value)
    }

    @Test
    fun reportTheShareOfUnitsDoneUntilTheWholePageIsTranslated() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, "b"), createPlainUnit(2, "c"), createPlainUnit(3, "d"))
        val held = engine.holdBatchStartingWith("b")

        translate()

        assertEquals(Translating(progress = 0.25f), state.value)

        held.complete(Unit)
        runCurrent()

        assertEquals(Translated, state.value)
    }

    @Test
    fun countTheFirstBatchAsTheViewportWhenNoUnitIsInIt() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a"), createHtmlUnit(1, FAILING))

        translate()

        assertEquals(PartlyTranslated, state.value)
        assertEquals(listOf(listOf(0)), messaging.appliedIds)
    }

    @Test
    fun timeTheViewportAndTheWholePageFromWhenThePackIsReady() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createPlainUnit(1, "b"))
        messaging.applyReply = {
            clock += if (it.single().id == 0) 2.seconds else 8.seconds
            PageReply.Replied(1)
        }

        translate()
        clock += 35.seconds
        downloadStates.value = LanguagePackDownloadState.Downloaded
        runCurrent()

        verify(pixel).enqueueFire(
            PageTranslationPixelNames.VIEWPORT_TRANSLATED,
            mapOf("pair" to PAIR.key, "duration" to "2-3", "engine" to "cold", "units" to "0-100"),
        )
        verify(pixel).enqueueFire(
            PageTranslationPixelNames.PAGE_TRANSLATED,
            mapOf("pair" to PAIR.key, "duration" to "10-20", "engine" to "cold", "units" to "0-100", "coverage" to "100"),
        )
        verify(pixel).enqueueFire(PageTranslationPixelNames.TRANSLATED, type = Pixel.PixelType.Unique())
    }

    @Test
    fun reportTheWholePageUnitsWithTheViewport() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true)) + List(150) { createPlainUnit(it + 1, "b") }
        messaging.applyReply = { PageReply.Replied(it.size) }

        translate()

        verify(pixel).enqueueFire(
            org.mockito.kotlin.eq(PageTranslationPixelNames.VIEWPORT_TRANSLATED),
            org.mockito.kotlin.argThat { get("units") == "100-500" },
            any(),
            any(),
        )
    }

    @Test
    fun reportTranslatedWhenThePageWritesFewerUnitsThanTheBatch() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createPlainUnit(1, "b", vp = true))
        messaging.applyReply = { PageReply.Replied(1) }

        translate()

        assertEquals(Translated, state.value)
        verify(pixel).enqueueFire(
            PageTranslationPixelNames.PAGE_TRANSLATED,
            mapOf("pair" to PAIR.key, "duration" to "0-5", "engine" to "cold", "units" to "0-100", "coverage" to "0-90"),
        )
    }

    @Test
    fun reportPartialCoverageWhenThePageWritesExactlyNinetyPercent() = runSessionTest {
        messaging.units = List(10) { createPlainUnit(it, "word", vp = true) }
        messaging.applyReply = { PageReply.Replied(9) }

        translate()

        verify(pixel).enqueueFire(
            PageTranslationPixelNames.PAGE_TRANSLATED,
            mapOf("pair" to PAIR.key, "duration" to "0-5", "engine" to "cold", "units" to "0-100", "coverage" to "90-100"),
        )
    }

    @Test
    fun leaveAUnitTheEngineCouldNotTranslateOutOfTheApply() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createPlainUnit(1, UNTRANSLATABLE, vp = true))

        translate()

        assertEquals(listOf(listOf(UnitTranslation(0, "A", isHtml = false))), messaging.applied)
    }

    @Test
    fun reportPartlyTranslatedAndStopWhenAViewportBatchFailsAfterOthersWereApplied() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, FAILING, vp = true), createPlainUnit(2, "c"))

        translate()

        assertEquals(PartlyTranslated, state.value)
        assertEquals(listOf(listOf(0)), messaging.appliedIds)
        assertEquals(listOf(TranslationFailure(PAIR, hasAppliedUnits = true, stage = TranslationFailureStage.Translate)), failures)
        pixel.verifyCountAndDaily("translation_failed", mapOf("pair" to PAIR.key, "partial" to "true", "stage" to "translate"))
        verify(pixel).enqueueFire(PageTranslationPixelNames.TRANSLATED, type = Pixel.PixelType.Unique())
    }

    @Test
    fun goBackToIdleWhenTheFirstViewportBatchFails() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, FAILING, vp = true), createPlainUnit(1, "b"))

        translate()

        assertEquals(Idle, state.value)
        assertEquals(emptyList<List<Int>>(), messaging.appliedIds)
        assertEquals(listOf(TranslationFailure(PAIR, hasAppliedUnits = false, stage = TranslationFailureStage.Translate)), failures)
        pixel.verifyCountAndDaily("translation_failed", mapOf("pair" to PAIR.key, "partial" to "false", "stage" to "translate"))
        verify(pixel, never()).enqueueFire(PageTranslationPixelNames.TRANSLATED, type = Pixel.PixelType.Unique())
    }

    @Test
    fun goBackToIdleWhenTheResultCannotBeSentToThePage() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))
        messaging.applyReply = { PageReply.NotSent }

        translate()

        assertEquals(Idle, state.value)
        assertEquals(listOf(TranslationFailure(PAIR, hasAppliedUnits = false, stage = TranslationFailureStage.Apply)), failures)
        pixel.verifyCountAndDaily("translation_failed", mapOf("pair" to PAIR.key, "partial" to "false", "stage" to "apply"))
    }

    @Test
    fun countUnitsAsAppliedWhenThePageDoesNotAnswerAnApply() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))
        messaging.applyReply = { PageReply.Unanswered }

        translate()

        assertEquals(PartlyTranslated, state.value)
        assertEquals(listOf(TranslationFailure(PAIR, hasAppliedUnits = true, stage = TranslationFailureStage.Apply)), failures)
        pixel.verifyCountAndDaily("translation_failed", mapOf("pair" to PAIR.key, "partial" to "false", "stage" to "apply"))
    }

    @Test
    fun goBackToIdleWhenThePageWritesNothingInTheViewport() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createPlainUnit(1, "b"))
        messaging.applyReply = { PageReply.Replied(0) }

        translate()

        assertEquals(Idle, state.value)
        assertEquals(listOf(listOf(0)), messaging.appliedIds)
        assertEquals(listOf(TranslationFailure(PAIR, hasAppliedUnits = false, stage = TranslationFailureStage.Apply)), failures)
        pixel.verifyCountAndDaily("translation_failed", mapOf("pair" to PAIR.key, "partial" to "false", "stage" to "apply"))
    }

    @Test
    fun reportNoProgressForAPageWithoutUnits() = runSessionTest {
        messaging.units = emptyList()
        val states = mutableListOf<SessionState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { state.collect { states += it } }

        translate()

        assertTrue(failures.isEmpty())
        verify(pixel, never()).enqueueFire(PageTranslationPixelNames.TRANSLATED, type = Pixel.PixelType.Unique())
        verify(pixel, never()).enqueueFire(org.mockito.kotlin.eq(PageTranslationPixelNames.VIEWPORT_TRANSLATED), any(), any(), any())
        verify(pixel, never()).enqueueFire(org.mockito.kotlin.eq(PageTranslationPixelNames.PAGE_TRANSLATED), any(), any(), any())
        assertTrue(states.filterIsInstance<Translating>().none { it.progress.isNaN() })
        assertEquals(Idle, state.value)
    }

    @Test
    fun goBackToIdleWhenThePageDoesNotExtract() = runSessionTest {
        messaging.units = null

        translate()

        assertEquals(Idle, state.value)
        assertEquals(listOf(TranslationFailure(PAIR, hasAppliedUnits = false, stage = TranslationFailureStage.Extract)), failures)
        pixel.verifyCountAndDaily("translation_failed", mapOf("pair" to PAIR.key, "partial" to "false", "stage" to "extract"))
    }

    @Test
    fun reportAFailureWithAppliedUnitsAndStopWhenABatchFailsAfterTheViewport() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, FAILING), createPlainUnit(2, "c"))

        translate()

        assertEquals(PartlyTranslated, state.value)
        assertEquals(listOf(listOf(0)), messaging.appliedIds)
        assertEquals(listOf(TranslationFailure(PAIR, hasAppliedUnits = true, stage = TranslationFailureStage.Translate)), failures)
        pixel.verifyCountAndDaily("translation_failed", mapOf("pair" to PAIR.key, "partial" to "true", "stage" to "translate"))
    }

    @Test
    fun continueAPartlyTranslatedPageFromTheBatchThatFailedWithoutExtractingAgain() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, "b"), createPlainUnit(2, "c"))
        engine.failingTexts += "b"
        translate()
        assertEquals(PartlyTranslated, state.value)

        engine.failingTexts.clear()
        translate()

        assertEquals(Translated, state.value)
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), messaging.appliedIds)
        assertEquals(listOf(TIME_ORIGIN), messaging.injected)
        assertEquals(1, messaging.extractCount)
    }

    @Test
    fun continueAfterTheBatchThePageDidNotAnswerSoItIsNotWrittenTwice() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, "b"), createPlainUnit(2, "c"))
        messaging.applyReply = { if (it.first().id == 1) PageReply.Unanswered else PageReply.Replied(it.size) }
        translate()

        translate()

        assertEquals(Translated, state.value)
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), messaging.appliedIds)
    }

    @Test
    fun continueWithoutExtractingAgainWhenTheOnlyViewportBatchWasNotAnswered() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, "b"))
        messaging.applyReply = { if (it.first().id == 0) PageReply.Unanswered else PageReply.Replied(it.size) }
        translate()

        translate()

        assertEquals(Translated, state.value)
        assertEquals(listOf(listOf(0), listOf(1)), messaging.appliedIds)
        assertEquals(1, messaging.extractCount)
    }

    @Test
    fun doNotContinueAPartlyTranslatedPageIntoAnotherPair() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, FAILING))
        translate()

        session.translate(LanguagePair("de", "en"))
        runCurrent()

        assertEquals(PartlyTranslated, state.value)
        assertEquals(listOf(listOf(0)), messaging.appliedIds)
    }

    @Test
    fun waitWhileHiddenThenContinueFromTheNextBatchAfterApplyingTheOneInFlight() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, "b"), createPlainUnit(2, "c"))
        val held = engine.holdBatchStartingWith("b")
        translate()

        isVisible.value = false
        held.complete(Unit)
        runCurrent()

        assertEquals(listOf(listOf(0), listOf(1)), messaging.appliedIds)

        isVisible.value = true
        runCurrent()

        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), messaging.appliedIds)
        assertEquals(3, engine.translatedTexts.size)
    }

    @Test
    fun cacheEveryBatchOfAPageUnderTheScopeReadBeforeItsText() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, "<b>b</b>", vp = true), createPlainUnit(2, "c"))

        translate()

        assertEquals(3, engine.cacheScopes.size)
        assertEquals(1, engine.cacheScopes.distinct().size)
    }

    @Test
    fun cacheUnderTheScopeReadWhenTheTranslationStarted() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))
        isVisible.value = false
        session.translate(PAIR)
        runCurrent()
        cacheGeneration = 7

        isVisible.value = true
        runCurrent()

        assertEquals(listOf(CacheScope("site", 0)), engine.cacheScopes)
    }

    @Test
    fun startNothingWhileTheTabIsHidden() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))
        isVisible.value = false

        session.translate(PAIR)
        runCurrent()

        assertEquals(Translating(progress = 0f), state.value)
        assertEquals(emptyList<String>(), engine.translatedTexts)
    }

    @Test
    fun tellTheEngineWhetherTheTabIsVisible() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))
        engine.holdBatchStartingWith("a")
        translate()

        assertTrue(engine.isVisible())
        isVisible.value = false
        assertFalse(engine.isVisible())
    }

    @Test
    fun dropTheLateResultsOfAnEndedSession() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))
        val held = engine.holdBatchStartingWith("a")
        translate()

        session.end()
        held.complete(Unit)
        runCurrent()

        assertEquals(Translating(progress = 0f), state.value)
        assertEquals(emptyList<List<Int>>(), messaging.appliedIds)
        assertEquals(1, messaging.cancelCount)
    }

    @Test
    fun translateADocumentOnlyOnce() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))
        translate()

        session.translate(PAIR)
        runCurrent()

        assertEquals(listOf(listOf(0)), messaging.appliedIds)
    }

    @Test
    fun translateAgainAfterAViewportFailureThatWroteNothing() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))
        messaging.applyReply = { PageReply.NotSent }
        translate()

        messaging.applyReply = { PageReply.Replied(it.size) }
        translate()

        assertEquals(Translated, state.value)
    }

    @Test
    fun stayIdleWithoutDownloadingWhenTheUserDeclinesTheDownload() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        whenever(downloadPrompt.confirmDownload(PAIR)).thenReturn(false)

        translate()

        verify(downloadPrompt).confirmDownload(PAIR)
        verify(scheduler, never()).download(PAIR)
        assertEquals(Idle, state.value)
        assertEquals(emptyList<Double>(), messaging.injected)
    }

    @Test
    fun reportOfflineWithoutAskingWhenThePackIsMissingAndTheDeviceIsOffline() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        online = false

        translate()

        assertEquals(listOf(TranslationError.OFFLINE to PAIR), errors)
        pixel.verifyCountAndDaily("download_failed", mapOf("pair" to PAIR.key, "reason" to "offline"))
        verify(downloadPrompt, never()).confirmDownload(PAIR)
        verify(scheduler, never()).download(PAIR)
        assertEquals(Idle, state.value)
    }

    @Test
    fun skipTranslatingFromGoingBackWhenThePackWasDeleted() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())

        session.translate(PAIR, TranslationEntry.Revisit)
        runCurrent()

        verify(downloadPrompt, never()).confirmDownload(PAIR)
        verify(scheduler, never()).download(PAIR)
        assertEquals(Idle, state.value)
    }

    @Test
    fun translateWhenThePackIsInstalledEvenIfTheDeviceIsOffline() = runSessionTest {
        online = false
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))

        translate()

        assertEquals(Translated, state.value)
        assertEquals(emptyList<Pair<TranslationError, LanguagePair>>(), errors)
    }

    @Test
    fun reportNothingWhenTheTabIsHiddenAndTheDeviceIsOffline() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        online = false
        isVisible.value = false

        translate()

        assertEquals(emptyList<Pair<TranslationError, LanguagePair>>(), errors)
    }

    @Test
    fun askNothingWhenTheTabIsHiddenOnceThePackTurnsOutMissing() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        isVisible.value = false

        translate()

        verify(downloadPrompt, never()).confirmDownload(PAIR)
        assertEquals(Idle, state.value)
    }

    @Test
    fun translateWithoutAskingWhenThePackIsInstalled() = runSessionTest {
        messaging.units = listOf(createPlainUnit(0, "a", vp = true))

        translate()

        verify(downloadPrompt, never()).confirmDownload(PAIR)
        verify(scheduler, never()).download(PAIR)
        assertEquals(Translated, state.value)
    }

    @Test
    fun downloadAndTranslationEachFillTheProgressFromZero() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        messaging.units = listOf(createPlainUnit(0, "a", vp = true), createHtmlUnit(1, "b"))
        engine.holdBatchStartingWith("b")

        translate()
        verify(scheduler).download(PAIR)
        assertEquals(Downloading(progress = 0f), state.value)

        downloadStates.value = LanguagePackDownloadState.InProgress(downloadedBytes = 50, totalBytes = 100)
        runCurrent()
        assertProgress(0.5f)

        downloadStates.value = LanguagePackDownloadState.Downloaded
        runCurrent()
        assertProgress(0.5f)
        assertEquals(listOf(listOf(0)), messaging.appliedIds)
    }

    @Test
    fun goBackToIdleWithoutAnErrorWhenDownloadingIsUnavailable() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        whenever(scheduler.download(PAIR)).thenReturn(DownloadRequest.Unavailable)

        translate()

        assertEquals(Idle, state.value)
        assertEquals(emptyList<Pair<TranslationError, LanguagePair>>(), errors)
    }

    @Test
    fun goBackToIdleAndReportTheErrorWhenTheDownloadCannotBeQueued() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        whenever(scheduler.download(PAIR)).thenReturn(DownloadRequest.Failed(IllegalStateException("private", IllegalArgumentException("private"))))

        translate()

        assertEquals(Idle, state.value)
        assertEquals(listOf(TranslationError.DOWNLOAD_FAILED to PAIR), errors)
        pixel.verifyCountAndDaily(
            "download_failed",
            mapOf("pair" to PAIR.key, "reason" to "queue", "error" to "IllegalStateException", "cause" to "IllegalArgumentException"),
        )
    }

    @Test
    fun reportNothingOnceTheSessionEndedWhileTheDownloadWasBeingQueued() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        val queuing = CompletableDeferred<Unit>()
        whenever(scheduler.download(PAIR)).doSuspendableAnswer {
            queuing.await()
            DownloadRequest.Failed(IllegalStateException("private", IllegalArgumentException("private")))
        }
        translate()

        session.end()
        queuing.complete(Unit)
        runCurrent()

        assertEquals(Downloading(progress = 0f), state.value)
        assertEquals(emptyList<Pair<TranslationError, LanguagePair>>(), errors)
    }

    @Test
    fun goBackToIdleWithoutAnErrorWhenTheDownloadIsCanceled() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        translate()

        downloadStates.value = LanguagePackDownloadState.Idle
        runCurrent()

        assertEquals(Idle, state.value)
        assertEquals(emptyList<Pair<TranslationError, LanguagePair>>(), errors)
    }

    @Test
    fun queueTheDownloadEvenWhenTheSessionEndsWhileItIsBeingQueued() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        val queuing = CompletableDeferred<Unit>()
        var queued = false
        whenever(scheduler.download(PAIR)).doSuspendableAnswer {
            queuing.await()
            queued = true
            DownloadRequest.Queued(DOWNLOAD_ID)
        }
        translate()

        session.end()
        queuing.complete(Unit)
        runCurrent()

        assertTrue(queued)
    }

    @Test
    fun goBackToIdleAndReportTheErrorWhenTheDownloadFails() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        translate()

        downloadStates.value = LanguagePackDownloadState.Failed(LanguagePackDownloadState.Failed.Reason.DOWNLOAD_ERROR)
        runCurrent()

        assertEquals(Idle, state.value)
        assertEquals(listOf(TranslationError.DOWNLOAD_FAILED to PAIR), errors)
        assertEquals(emptyList<Double>(), messaging.injected)
        assertEquals(emptyList<TranslationFailure>(), failures)
    }

    @Test
    fun reportNotEnoughStorageWhenTheDeviceRunsOutOfSpace() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        translate()

        downloadStates.value = LanguagePackDownloadState.Failed(LanguagePackDownloadState.Failed.Reason.NOT_ENOUGH_STORAGE)
        runCurrent()

        assertEquals(Idle, state.value)
        assertEquals(listOf(TranslationError.NOT_ENOUGH_STORAGE to PAIR), errors)
    }

    @Test
    fun reportNoErrorWhenTheSessionEndedBeforeTheDownloadFailed() = runSessionTest {
        whenever(directories.getInstalledPairs()).thenReturn(emptySet())
        translate()

        session.end()
        downloadStates.value = LanguagePackDownloadState.Failed(LanguagePackDownloadState.Failed.Reason.DOWNLOAD_ERROR)
        runCurrent()

        assertEquals(emptyList<Pair<TranslationError, LanguagePair>>(), errors)
    }

    @Test
    fun reportErrorsOnTheMainThread() {
        val mainExecutor = Executors.newSingleThreadExecutor { Thread(it, "test-main") }
        val ioExecutor = Executors.newSingleThreadExecutor { Thread(it, "test-io") }
        try {
            val main = mainExecutor.asCoroutineDispatcher()
            val io = ioExecutor.asCoroutineDispatcher()
            whenever(directories.getInstalledPairs()).thenReturn(emptySet())
            val dispatchers = object : DispatcherProvider {
                override fun main(): CoroutineDispatcher = main
                override fun io(): CoroutineDispatcher = io
            }
            val reportedOn = LinkedBlockingQueue<String>()
            val offlineSession = RealTranslationSessionFactory(
                messaging = messaging,
                engine = engine,
                cache = RealTranslationCache(),
                planner = RealTranslationBatchPlanner(translationFeature()),
                directories = directories,
                scheduler = scheduler,
                downloadPrompt = downloadPrompt,
                offerRules = offerRules,
                connectivity = mock { on { isOnline() } doReturn false },
                pixels = PageTranslationPixels(pixel),
                appScope = CoroutineScope(io),
                dispatchers = dispatchers,
            ).create(
                TIME_ORIGIN,
                "site",
                isVisible,
                onOffer = {},
                onStateChanged = {},
                onFailed = {},
                onError = { _, _ -> reportedOn.add(Thread.currentThread().name) },
            )

            offlineSession.translate(PAIR)

            val thread = reportedOn.poll(5, TimeUnit.SECONDS)
            assertTrue("reported on $thread", thread?.startsWith("test-main") == true)
        } finally {
            mainExecutor.shutdownNow()
            ioExecutor.shutdownNow()
        }
    }

    private fun assertProgress(expected: Float) {
        val progress = when (val current = state.value) {
            is Downloading -> current.progress
            is Translating -> current.progress
            else -> throw AssertionError("No progress in ${'$'}current")
        }
        assertEquals(expected, progress, 0.001f)
    }

    private fun runSessionTest(block: suspend TestScope.() -> Unit) = coroutineRule.testScope.runTest { block() }

    private fun TestScope.translate() {
        session.translate(PAIR)
        runCurrent()
    }

    private fun createPlainUnit(id: Int, text: String, vp: Boolean = false) = PageUnit(id, text, isHtml = false, isInViewport = vp)

    private fun createHtmlUnit(id: Int, text: String, vp: Boolean = false) = PageUnit(id, text, isHtml = true, isInViewport = vp)

    private class FakePageTranslationMessaging : PageTranslationMessaging {
        var units: List<PageUnit>? = emptyList()
        var applyReply: (List<UnitTranslation>) -> PageReply<Int> = { PageReply.Replied(it.size) }
        val injected = mutableListOf<Double>()
        val applied = mutableListOf<List<UnitTranslation>>()
        val appliedIds: List<List<Int>>
            get() = applied.map { batch -> batch.map { it.id } }
        var cancelCount = 0

        override fun register(webView: WebView) = Unit

        override fun cancel() {
            cancelCount++
        }

        override suspend fun inject(timeOrigin: Double) {
            injected += timeOrigin
        }

        var extractCount = 0

        override suspend fun extract(): PageReply<List<PageUnit>> {
            extractCount++
            return units?.let { PageReply.Replied(it) } ?: PageReply.Unanswered
        }

        override suspend fun apply(pair: LanguagePair, translations: List<UnitTranslation>): PageReply<Int> {
            applied += translations
            return applyReply(translations)
        }
    }

    // translates by uppercasing, fails a batch holding FAILING and can't translate UNTRANSLATABLE
    private class FakeTranslationEngine : TranslationEngine {
        val translatedTexts = mutableListOf<String>()
        val cacheScopes = mutableListOf<CacheScope>()
        val failingTexts = mutableSetOf<String>()
        lateinit var isVisible: () -> Boolean
        private val held = mutableMapOf<String, CompletableDeferred<Unit>>()

        fun holdBatchStartingWith(text: String) = CompletableDeferred<Unit>().also { held[text] = it }

        val detection = CompletableDeferred<Detection?>()
        val detectedTexts = mutableListOf<String>()

        override suspend fun detectLanguage(text: String, isVisible: () -> Boolean): Detection? {
            detectedTexts += text
            return detection.await()
        }

        override suspend fun translate(
            pair: LanguagePair,
            units: List<TranslationUnit>,
            cacheScope: CacheScope,
            isVisible: () -> Boolean,
        ): BatchTranslation {
            cacheScopes += cacheScope
            this.isVisible = isVisible
            held[units.first().text]?.await()
            translatedTexts += units.map { it.text }
            if (units.any { it.text == FAILING || it.text in failingTexts }) return BatchTranslation.Failed

            return BatchTranslation.Translated(units.map { if (it.text == UNTRANSLATABLE) null else it.text.uppercase() }, EngineTemperature.Cold)
        }

        override suspend fun replacePack(pair: LanguagePair, replace: () -> Boolean) = error("unused")
    }

    private companion object {
        val PAIR = LanguagePair("es", "en")
        const val TIME_ORIGIN = 1732634400123.456
        val DOWNLOAD_ID: UUID = UUID.fromString("00000000-0000-0000-0000-000000000001")
        const val FAILING = "failing"
        const val UNTRANSLATABLE = "untranslatable"
        const val SAMPLE = "Hola, mundo"
    }
}
