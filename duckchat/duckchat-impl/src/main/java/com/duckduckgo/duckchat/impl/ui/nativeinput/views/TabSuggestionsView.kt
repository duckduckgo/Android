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
import android.graphics.Rect
import android.net.Uri
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.menu.applyMenuRadiusClipping
import com.duckduckgo.common.ui.view.divider.HorizontalDivider
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.databinding.ItemTabSuggestionRowBinding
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

/**
 * The open tabs offered while the caret of the native input sits in an `@` mention, one row per tab. The rows are shown in a
 * floating card above the input when it sits at the bottom of the screen, and below it when it sits at the top.
 */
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

    private var popup: PopupWindow? = null

    private var shownAt: Placement? = null

    // The input can slide into place after the list opens, so the list is moved with it on every frame it moves.
    private val followInput = ViewTreeObserver.OnPreDrawListener {
        popup?.let(::position)
        true
    }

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
        // Before super, while the input's window still holds the listener that moves the list.
        dismissPopup()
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
        if (!offersTabs() || suggestions.isEmpty()) {
            dismissPopup()
            return
        }
        val card = (popup?.contentView as? ScrollView) ?: ScrollView(context).apply {
            addView(LinearLayout(context).apply { orientation = VERTICAL })
            setBackgroundResource(com.duckduckgo.mobile.android.R.drawable.popup_menu_bg)
            applyMenuRadiusClipping()
            isVerticalScrollBarEnabled = false
        }
        val rows = card.getChildAt(0) as LinearLayout
        rows.removeAllViews()
        suggestions.forEachIndexed { index, suggestion ->
            if (index > 0) rows.addView(HorizontalDivider(context))
            val row = ItemTabSuggestionRowBinding.inflate(LayoutInflater.from(context), rows, false)
            row.tabSuggestionRowTitle.text = suggestion.tab.title
            row.tabSuggestionRowHost.text = Uri.parse(suggestion.tab.url).host ?: suggestion.tab.url
            row.root.contentDescription = suggestion.tab.title
            row.root.isEnabled = suggestion.enabled
            row.root.alpha = if (suggestion.enabled) 1f else DISABLED_ALPHA
            // The row takes the tap itself, so its description and its action sit on one accessibility node.
            if (suggestion.enabled) row.root.setOnClickListener { onSuggestionClicked(suggestion.tab) }
            rows.addView(row.root)
            launch {
                faviconManager.loadToViewFromLocalWithRetry(
                    tabId = suggestion.tab.tabId,
                    url = suggestion.tab.url,
                    view = row.tabSuggestionRowFavicon,
                )
            }
        }
        card.scrollTo(0, 0)
        popup?.let { position(it, force = true) } ?: showPopup(card)
    }

    private fun showPopup(content: ScrollView) {
        val card = inputCard()
        val window = PopupWindow(content, card.width, LayoutParams.WRAP_CONTENT, false).apply {
            elevation = resources.getDimension(R.dimen.modelPickerMenuElevation)
            // Not focusable and not dismissed by outside taps, so the user keeps typing in the input while the list is open.
            isOutsideTouchable = false
        }
        popup = window
        val placement = placement(card, content)
        shownAt = placement
        window.height = placement.height
        window.showAtLocation(
            card,
            if (isInputAtBottom()) Gravity.BOTTOM or Gravity.START else Gravity.TOP or Gravity.START,
            placement.x,
            placement.y,
        )
        card.viewTreeObserver.addOnPreDrawListener(followInput)
        host?.setTabSuggestionsShowing(true)
    }

    private fun position(
        window: PopupWindow,
        force: Boolean = false,
    ) {
        val placement = placement(inputCard(), window.contentView)
        if (!force && placement == shownAt) return
        shownAt = placement
        window.update(placement.x, placement.y, placement.width, placement.height)
    }

    // Offsets are in the input's window, which is what the popup is laid out in, so they hold in split screen too. The height
    // is capped to the room between the input and the edge of the visible window, keyboard excluded, and the rows scroll
    // when they don't fit, so the card never slides over the input. With no room at all the card has no height until the
    // input moves and the next frame makes room.
    private fun placement(
        card: View,
        content: View,
    ): Placement {
        val inWindow = IntArray(2).also { card.getLocationInWindow(it) }
        val onScreen = IntArray(2).also { card.getLocationOnScreen(it) }
        val visible = Rect().also { card.getWindowVisibleDisplayFrame(it) }
        val gap = resources.getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_1)
        val windowHeight = card.rootView.height
        val atBottom = isInputAtBottom()
        val room = if (atBottom) onScreen[1] - gap - visible.top else visible.bottom - (onScreen[1] + card.height + gap)
        content.measure(MeasureSpec.makeMeasureSpec(card.width, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        val height = minOf(content.measuredHeight, room.coerceAtLeast(0))
        val y = if (atBottom) windowHeight - inWindow[1] + gap else inWindow[1] + card.height + gap
        return Placement(x = inWindow[0], y = y, width = card.width, height = height)
    }

    private data class Placement(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
    )

    private fun isInputAtBottom(): Boolean = host?.tabId()?.let(viewModel::isInputAtBottom) ?: true

    // The list lines up with the input's card, which is an ancestor of this view's container.
    private fun inputCard(): View {
        var candidate = parent
        while (candidate != null) {
            if (candidate is NativeInputLayout) return candidate
            candidate = candidate.parent
        }
        return (parent as? View) ?: this
    }

    private fun dismissPopup() {
        val window = popup ?: return
        inputCard().viewTreeObserver.removeOnPreDrawListener(followInput)
        window.dismiss()
        popup = null
        host?.setTabSuggestionsShowing(false)
    }

    private companion object {
        const val DISABLED_ALPHA = 0.4f
    }
}
