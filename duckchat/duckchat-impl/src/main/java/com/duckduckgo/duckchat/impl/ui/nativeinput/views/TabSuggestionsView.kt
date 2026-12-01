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

package com.duckduckgo.duckchat.impl.ui.nativeinput.views

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.view.listitem.OneLineListItem
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.impl.nativeinput.NativeInputHost
import com.duckduckgo.duckchat.impl.ui.AttachmentViewModel
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabSuggestion
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabSuggestionsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The open tabs offered while the caret of the native input sits in an `@` mention, one row per tab. */
@InjectWith(ViewScope::class)
class TabSuggestionsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : LinearLayout(context, attrs, defStyle) {

    @Inject lateinit var viewModelFactory: ViewViewModelFactory

    @Inject lateinit var faviconManager: FaviconManager

    private val viewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[TabSuggestionsViewModel::class.java]
    }

    // The ViewModel behind the chips, which this view shares with the attachment plugin through the widget's store owner.
    private val attachmentViewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[AttachmentViewModel::class.java]
    }

    private var suggestionsJob: Job? = null

    var host: NativeInputHost? = null

    init {
        orientation = VERTICAL
        isVisible = false
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        suggestionsJob?.cancel()
        suggestionsJob = scope.launch {
            // The mention's query changes on every keystroke, the tabs it matches far less often.
            viewModel.viewState.map { it.suggestions }.distinctUntilChanged().collectLatest { suggestions ->
                coroutineScope { render(suggestions) }
            }
        }
        host?.setInputChangedListener(::onInputChanged)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        host?.setInputChangedListener(null)
        suggestionsJob?.cancel()
        suggestionsJob = null
    }

    // Neither the edit screen nor the contextual sheet shows tab chips, so a mention typed there stays plain text. Asked of
    // the host each time, because it can learn which surface it is after this view was created.
    private fun offersTabs(): Boolean = host?.let { !it.isEditSurface() && !it.isContextualSurface() } == true

    private fun onInputChanged(
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
    ) {
        val inputTabId = host?.tabId() ?: return
        if (offersTabs()) viewModel.onInputChanged(inputTabId, text, selectionStart, selectionEnd)
    }

    private fun onSuggestionClicked(tab: TabAttachment) {
        val mention = viewModel.onSuggestionPicked(tab, attachmentViewModel::attachTab) ?: return
        host?.removeInputText(mention.atIndex, mention.end)
    }

    private fun CoroutineScope.render(suggestions: List<TabSuggestion>) {
        val show = offersTabs() && suggestions.isNotEmpty()
        isVisible = show
        (parent as? View)?.isVisible = show
        removeAllViews()
        if (!show) return
        suggestions.forEach { suggestion ->
            val row = OneLineListItem(context).apply {
                setPrimaryText(suggestion.tab.title)
                setPrimaryTextTruncation(true)
                setLeadingIconVisibility(true)
                contentDescription = suggestion.tab.title
                isEnabled = suggestion.enabled
                // The row takes the tap itself, so its description and its action sit on one accessibility node.
                if (suggestion.enabled) setOnClickListener { onSuggestionClicked(suggestion.tab) }
            }
            addView(row)
            launch { faviconManager.loadToViewFromLocalWithRetry(tabId = suggestion.tab.tabId, url = suggestion.tab.url, view = row.leadingIcon()) }
        }
    }
}
