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
package com.duckduckgo.pagetranslation.impl.sheet

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.pagetranslation.impl.AttachedWebView
import com.duckduckgo.pagetranslation.impl.R
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifest
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.pixels.verifyCountAndDaily
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class LanguagePackSheetPresenterTest {

    @SuppressLint("NoFragment")
    class HostFragment : Fragment() {
        val webView by lazy { WebView(requireContext()) }

        override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
            FrameLayout(inflater.context).apply { addView(webView) }
    }

    private val pair = LanguagePair("es", "en")
    private val manifestStore: ModelsManifestStore = mock { onBlocking { readManifest() } doReturn manifestOf(totalBytes = 23_000_000L) }
    private val activityController = Robolectric.buildActivity(SheetTestActivity::class.java).setup()
    private val hostFragment = HostFragment()
    private val attachedWebView = AttachedWebView()
    private val pixel: Pixel = mock()
    private val testee = LanguagePackSheetPresenter(attachedWebView, manifestStore, PageTranslationPixels(pixel))

    @Before
    fun setup() {
        activityController.get().supportFragmentManager.beginTransaction().add(android.R.id.content, hostFragment, "host").commitNow()
    }

    private fun manifestOf(totalBytes: Long) = ModelsManifest(
        schemaVersion = 1,
        baseUrl = "https://example.com",
        models = mapOf(
            pair.key to ModelsManifest.TranslationModel(
                sourceLanguage = pair.source,
                targetLanguage = pair.target,
                version = "1",
                architecture = "base",
                totalBytes = totalBytes,
                files = emptyMap(),
            ),
        ),
    )

    private fun sizeText() = findSheet()!!.requireView().findViewById<TextView>(R.id.languagePackSheetSize)

    private fun attach(webView: WebView) {
        attachedWebView.attach(webView)
        testee.listen(webView)
    }

    private fun attachHost() = attach(hostFragment.webView)

    private fun findSheet() = hostFragment.childFragmentManager.findFragmentByTag(LanguagePackSheetFragment.TAG) as DialogFragment?

    private fun TestScope.confirmDownload(): Deferred<Boolean> =
        async { testee.confirmDownload(pair) }.also { hostFragment.childFragmentManager.executePendingTransactions() }

    private fun tap(id: Int) {
        findSheet()!!.requireView().findViewById<View>(id).performClick()
        hostFragment.childFragmentManager.executePendingTransactions()
    }

    private fun runSheetTest(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { block() }

    @Test
    fun showTheSheetAndWaitForTheAnswer() = runSheetTest {
        attachHost()

        val answer = confirmDownload()

        assertNotNull(findSheet())
        assertTrue(answer.isActive)
        pixel.verifyCountAndDaily("download_sheet_shown", mapOf("pair" to "es-en"))
        answer.cancel()
    }

    @Test
    fun showTheDownloadSizeFromTheManifest() = runSheetTest {
        attachHost()
        val answer = confirmDownload()

        assertEquals(View.VISIBLE, sizeText().visibility)
        assertTrue(sizeText().text.contains("23"))
        answer.cancel()
    }

    @Test
    fun hideTheDownloadSizeWhenTheManifestHasNoModelForThePair() = runSheetTest {
        whenever(manifestStore.readManifest()).thenReturn(null)
        attachHost()
        val answer = confirmDownload()

        assertEquals(View.GONE, sizeText().visibility)
        answer.cancel()
    }

    @Test
    fun answerYesWhenTheUserConfirms() = runSheetTest {
        attachHost()
        val answer = confirmDownload()

        tap(R.id.languagePackSheetButton)

        assertTrue(answer.await())
        pixel.verifyCountAndDaily("download_sheet_confirmed", mapOf("pair" to "es-en"))
        assertNull(findSheet())
    }

    @Test
    fun answerNoWhenTheUserClosesTheSheet() = runSheetTest {
        attachHost()
        val answer = confirmDownload()

        tap(R.id.languagePackSheetClose)

        assertFalse(answer.await())
        assertNull(findSheet())
    }

    @Test
    fun answerNoWhenTheUserCancelsTheSheet() = runSheetTest {
        attachHost()
        val answer = confirmDownload()

        findSheet()!!.requireDialog().cancel()
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(answer.await())
    }

    @Test
    fun closeTheSheetWhenTheCallerStopsWaiting() = runSheetTest {
        attachHost()
        val answer = confirmDownload()

        answer.cancel()
        hostFragment.childFragmentManager.executePendingTransactions()

        assertNull(findSheet())
    }

    @Test
    fun answerNoWithoutAHost() = runSheetTest {
        assertFalse(confirmDownload().await())
        assertNull(findSheet())
    }

    @Test
    fun answerNoWhenTheHostIsDetached() = runSheetTest {
        attachHost()
        attachedWebView.detach(hostFragment.webView)

        assertFalse(confirmDownload().await())
        assertNull(findSheet())
    }

    @Test
    fun answerNoWhenTheAttachedWebViewIsNotInAFragment() = runSheetTest {
        attach(WebView(activityController.get()))

        assertFalse(confirmDownload().await())
        assertNull(findSheet())
    }

    @Test
    fun answerNoWhenTheHostStateIsSaved() = runSheetTest {
        attachHost()
        activityController.pause().saveInstanceState(Bundle())

        assertFalse(confirmDownload().await())
        assertNull(findSheet())
    }

    @Test
    fun answerNoWhenTheHostStateIsSavedWhileReadingTheManifest() = runSheetTest {
        val manifestRead = CompletableDeferred<ModelsManifest?>()
        whenever(manifestStore.readManifest()).doSuspendableAnswer { manifestRead.await() }
        attachHost()

        val answer = confirmDownload()
        activityController.pause().saveInstanceState(Bundle())
        manifestRead.complete(manifestOf(totalBytes = 23_000_000L))
        hostFragment.childFragmentManager.executePendingTransactions()

        assertFalse(answer.await())
        assertNull(findSheet())
    }

    @Test
    fun answerNoAndKeepTheOpenSheetWhenOneIsAlreadyShown() = runSheetTest {
        attachHost()
        val first = confirmDownload()
        val sheet = findSheet()

        assertFalse(confirmDownload().await())
        assertSame(sheet, findSheet())
        assertTrue(first.isActive)
        first.cancel()
    }
}
