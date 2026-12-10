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

import androidx.annotation.StringRes
import com.duckduckgo.common.ui.view.makeSnackbarWithNoBottomInset
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.pagetranslation.impl.AttachedWebView
import com.duckduckgo.pagetranslation.impl.R
import com.google.android.material.snackbar.Snackbar
import dev.zacsweers.metro.SingleIn
import javax.inject.Inject

/**
 * Tells the user why a translation did not happen, in a snackbar on the tab's WebView. An error that happens while the tab is not on screen
 * is shown once, when the tab is visible again.
 */
@SingleIn(FragmentScope::class)
class TranslationErrorPresenter @Inject constructor(
    private val attachedWebView: AttachedWebView,
) {
    private class Pending(val error: TranslationError, val retry: (() -> Unit)?)

    private var visible = false
    private var snackbar: Snackbar? = null
    private var pending: Pending? = null

    /**
     * @param retry what the "Retry" action does. Null shows the message alone.
     */
    fun show(error: TranslationError, retry: (() -> Unit)? = null) {
        if (attachedWebView.webView == null) return
        pending = Pending(error, retry)
        showPending()
    }

    /**
     * Drops the error on screen or waiting for the tab to be visible, because the document that raised it is gone.
     */
    fun dismiss() {
        pending = null
        snackbar?.dismiss()
    }

    fun onTabStateChanged(isVisible: Boolean) {
        visible = isVisible
        if (isVisible) showPending() else snackbar?.dismiss()
    }

    private fun showPending() {
        val webView = attachedWebView.webView?.takeIf { visible && it.isAttachedToWindow } ?: return
        val (error, retry) = pending?.let { it.error to it.retry } ?: return
        pending = null
        snackbar?.dismiss()
        val duration = if (retry != null) RETRY_DURATION_MS else Snackbar.LENGTH_LONG
        snackbar = webView.makeSnackbarWithNoBottomInset(error.message(), duration).apply {
            if (retry != null) setAction(R.string.pageTranslationLanguagePackDownloadRetry) { retry() }
            show()
        }
    }

    @StringRes
    private fun TranslationError.message() = when (this) {
        TranslationError.OFFLINE -> R.string.pageTranslationLanguagePackOffline
        TranslationError.DOWNLOAD_FAILED -> R.string.pageTranslationLanguagePackDownloadFailed
        TranslationError.NOT_ENOUGH_STORAGE -> R.string.pageTranslationLanguagePackNotEnoughStorage
        TranslationError.TRANSLATION_FAILED -> R.string.pageTranslationFailed
        TranslationError.PARTLY_TRANSLATED -> R.string.pageTranslationPartlyTranslated
    }

    private companion object {
        const val RETRY_DURATION_MS = 8_000
    }
}
