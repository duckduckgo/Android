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

package com.duckduckgo.pagetranslation.impl.error

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.pagetranslation.impl.AttachedWebView
import com.duckduckgo.pagetranslation.impl.sheet.SheetTestActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import com.google.android.material.R as MaterialR

@RunWith(AndroidJUnit4::class)
class TranslationErrorPresenterTest {

    @SuppressLint("NoFragment")
    class HostFragment : Fragment() {
        val webView by lazy { WebView(requireContext()) }

        override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
            FrameLayout(inflater.context).apply { addView(webView) }
    }

    private val activityController = Robolectric.buildActivity(SheetTestActivity::class.java).setup()
    private val hostFragment = HostFragment()
    private val attachedWebView = AttachedWebView()
    private val testee = TranslationErrorPresenter(attachedWebView)

    @Before
    fun setup() {
        activityController.get().supportFragmentManager.beginTransaction().add(android.R.id.content, hostFragment, "host").commitNow()
    }

    private fun attachVisibleTab() {
        attachedWebView.attach(hostFragment.webView)
        testee.onTabStateChanged(isVisible = true)
    }

    private fun root(): View = activityController.get().window.decorView

    private fun snackbarText(): String? {
        shadowOf(Looper.getMainLooper()).idle()
        return root().findViewById<TextView>(MaterialR.id.snackbar_text)?.text?.toString()
    }

    private fun snackbarAction(): TextView? = root().findViewById(MaterialR.id.snackbar_action)

    @Test
    fun whenOfflineThenShowsGoOnlineMessageWithoutAction() {
        attachVisibleTab()

        testee.show(TranslationError.OFFLINE)

        assertEquals("Go online to download the language pack", snackbarText())
        assertEquals(View.GONE, snackbarAction()!!.visibility)
    }

    @Test
    fun whenDownloadFailedWithRetryThenShowsMessageAndRetryAction() {
        attachVisibleTab()

        testee.show(TranslationError.DOWNLOAD_FAILED) {}

        assertEquals("Language pack couldn't be downloaded", snackbarText())
        assertEquals("Retry", snackbarAction()!!.text.toString())
    }

    @Test
    fun whenErrorHasRetryThenSnackbarStaysUpForEightSeconds() {
        attachVisibleTab()
        testee.show(TranslationError.DOWNLOAD_FAILED) {}
        snackbarText()

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(7))
        assertEquals("Language pack couldn't be downloaded", snackbarText())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertNull(snackbarText())
    }

    @Test
    fun whenErrorHasNoRetryThenSnackbarUsesTheLongDuration() {
        attachVisibleTab()
        testee.show(TranslationError.OFFLINE)
        snackbarText()

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))

        assertNull(snackbarText())
    }

    @Test
    fun whenNotEnoughStorageThenShowsStorageMessageWithoutAction() {
        attachVisibleTab()

        testee.show(TranslationError.NOT_ENOUGH_STORAGE)

        assertEquals("Not enough storage. Free up space and try again.", snackbarText())
        assertEquals(View.GONE, snackbarAction()!!.visibility)
    }

    @Test
    fun whenTabIsHiddenThenShowsNothingUntilItIsVisibleAgain() {
        attachedWebView.attach(hostFragment.webView)
        testee.onTabStateChanged(isVisible = false)

        testee.show(TranslationError.OFFLINE)
        assertNull(snackbarText())

        testee.onTabStateChanged(isVisible = true)
        assertEquals("Go online to download the language pack", snackbarText())
    }

    @Test
    fun whenErrorWasShownOnReturnThenItIsNotShownAgainOnTheNextReturn() {
        attachedWebView.attach(hostFragment.webView)
        testee.onTabStateChanged(isVisible = false)
        testee.show(TranslationError.OFFLINE)
        testee.onTabStateChanged(isVisible = true)
        snackbarText()
        testee.onTabStateChanged(isVisible = false)

        testee.onTabStateChanged(isVisible = true)

        assertNull(snackbarText())
    }

    @Test
    fun whenSeveralErrorsHappenWhileHiddenThenOnlyTheLatestIsShownOnReturn() {
        attachedWebView.attach(hostFragment.webView)
        testee.onTabStateChanged(isVisible = false)
        testee.show(TranslationError.OFFLINE)
        testee.show(TranslationError.NOT_ENOUGH_STORAGE)

        testee.onTabStateChanged(isVisible = true)

        assertEquals("Not enough storage. Free up space and try again.", snackbarText())
    }

    @Test
    fun whenErrorHappenedOnAnotherTabThenThisTabShowsNothing() {
        val otherTab = TranslationErrorPresenter(AttachedWebView().also { it.attach(hostFragment.webView) })
        otherTab.onTabStateChanged(isVisible = false)
        otherTab.show(TranslationError.OFFLINE)
        attachVisibleTab()

        assertNull(snackbarText())
    }

    @Test
    fun whenNoWebViewIsAttachedThenShowsNothing() {
        testee.onTabStateChanged(isVisible = true)

        testee.show(TranslationError.OFFLINE)

        assertNull(snackbarText())
    }

    @Test
    fun whenRetryIsTappedThenRetriesOnceAndDismisses() {
        attachVisibleTab()
        var retries = 0
        testee.show(TranslationError.DOWNLOAD_FAILED) { retries++ }
        snackbarText()

        snackbarAction()!!.performClick()

        assertEquals(1, retries)
        assertNull(snackbarText())
    }

    @Test
    fun whenTabIsHiddenWhileShownThenDismisses() {
        attachVisibleTab()
        testee.show(TranslationError.OFFLINE)
        snackbarText()

        testee.onTabStateChanged(isVisible = false)

        assertNull(snackbarText())
    }

    @Test
    fun whenAnotherErrorFollowsThenOnlyTheLatestIsShown() {
        attachVisibleTab()
        testee.show(TranslationError.OFFLINE)
        testee.show(TranslationError.NOT_ENOUGH_STORAGE)

        assertEquals("Not enough storage. Free up space and try again.", snackbarText())
    }

    @Test
    fun whenDismissedThenTheErrorOnScreenGoes() {
        attachVisibleTab()
        testee.show(TranslationError.OFFLINE)
        snackbarText()

        testee.dismiss()

        assertNull(snackbarText())
    }

    @Test
    fun whenDismissedWhileHiddenThenNothingIsShownOnReturn() {
        attachedWebView.attach(hostFragment.webView)
        testee.onTabStateChanged(isVisible = false)
        testee.show(TranslationError.OFFLINE)

        testee.dismiss()
        testee.onTabStateChanged(isVisible = true)

        assertNull(snackbarText())
    }
}
