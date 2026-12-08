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

import android.webkit.WebView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.pagetranslation.impl.AttachedWebView
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixelNames
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.translate.LanguagePackDownloadPrompt
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CompletableDeferred
import javax.inject.Inject

/**
 * Asks for confirmation in a [LanguagePackSheetFragment] shown in the host's child fragment manager.
 */
@SingleIn(FragmentScope::class)
@ContributesBinding(FragmentScope::class, binding = binding<LanguagePackDownloadPrompt>())
class LanguagePackSheetPresenter @Inject constructor(
    private val attachedWebView: AttachedWebView,
    private val manifestStore: ModelsManifestStore,
    private val pixels: PageTranslationPixels,
) : LanguagePackDownloadPrompt {
    private var pending: PendingAnswer? = null

    /**
     * Listens for the sheet's answer. Call it on every attach, because the listener lives as long as the host's view.
     */
    fun listen(webView: WebView) {
        val fragment = hostFragment(webView) ?: return
        fragment.childFragmentManager.setFragmentResultListener(LanguagePackSheetFragment.RESULT_KEY, fragment.viewLifecycleOwner) { _, result ->
            val answer = pending?.takeIf { it.pair == LanguagePackSheetFragment.pairFromResult(result) } ?: return@setFragmentResultListener
            pending = null
            val confirmed = LanguagePackSheetFragment.isConfirmed(result)
            if (confirmed) pixels.fire(PageTranslationPixelNames.DOWNLOAD_SHEET_CONFIRMED, answer.pair)
            answer.confirmed.complete(confirmed)
        }
    }

    override suspend fun confirmDownload(pair: LanguagePair): Boolean {
        val sizeBytes = manifestStore.readManifest()?.getModel(pair)?.totalBytes
        val fragment = attachedWebView.webView?.let(::hostFragment) ?: return false
        val fragmentManager = fragment.childFragmentManager
        val canShow = fragment.isResumed && !fragmentManager.isStateSaved &&
            fragmentManager.findFragmentByTag(LanguagePackSheetFragment.TAG) == null
        if (!canShow) return false

        val answer = PendingAnswer(pair).also { pending = it }
        LanguagePackSheetFragment.newInstance(pair, sizeBytes).show(fragmentManager, LanguagePackSheetFragment.TAG)
        pixels.fire(PageTranslationPixelNames.DOWNLOAD_SHEET_SHOWN, pair)
        return try {
            answer.confirmed.await()
        } finally {
            // still pending here only when the caller was canceled before the user answered
            if (pending === answer) {
                pending = null
                (fragmentManager.findFragmentByTag(LanguagePackSheetFragment.TAG) as? DialogFragment)?.dismissAllowingStateLoss()
            }
        }
    }

    private fun hostFragment(webView: WebView): Fragment? = try {
        FragmentManager.findFragment<Fragment>(webView)
    } catch (e: IllegalStateException) {
        null
    }

    private class PendingAnswer(val pair: LanguagePair) {
        val confirmed = CompletableDeferred<Boolean>()
    }
}
