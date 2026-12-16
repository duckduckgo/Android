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

package com.duckduckgo.duckchat.impl.contextual.suggestions

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.core.content.res.use
import androidx.core.view.children
import androidx.core.view.doOnAttach
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.databinding.ItemContextualSuggestionBinding
import com.duckduckgo.duckchat.impl.ui.AttachmentViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ViewScope::class)
class ContextualSuggestionsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : LinearLayout(context, attrs, defStyle) {

    @Inject
    lateinit var viewModelFactory: ViewViewModelFactory

    private val viewModel: ContextualSuggestionsViewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[ContextualSuggestionsViewModel::class.java]
    }

    private val attachmentViewModel: AttachmentViewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[AttachmentViewModel::class.java]
    }

    var onSuggestionSelected: ((ContextualSuggestedPrompt) -> Unit)? = null

    var onContentChanged: (() -> Unit)? = null

    var onSendingBlockedChanged: ((Boolean) -> Unit)? = null

    private var sendingBlocked = false

    private val loadingView = ContextualSuggestionsLoadingView(context)
    private val cardsContainer = LinearLayout(context).apply { orientation = VERTICAL }

    private val viewStateJob = ConflatedJob()
    private val attachmentsJob = ConflatedJob()

    @DrawableRes
    private val suggestionBackgroundRes: Int = context.obtainStyledAttributes(attrs, R.styleable.ContextualSuggestionsView).use {
        it.getResourceId(R.styleable.ContextualSuggestionsView_suggestionBackground, CommonR.drawable.duck_ai_prompt_background)
    }

    init {
        orientation = VERTICAL
        loadingView.setBackgroundResource(suggestionBackgroundRes)
        addView(
            loadingView,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = LOADING_MARGIN_BOTTOM_DP.toPx() },
        )
        addView(cardsContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        loadingView.gone()
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        viewStateJob += viewModel.viewState
            .onEach { render(it) }
            .launchIn(scope)
        attachmentsJob += attachmentViewModel.attachmentState
            .onEach { state ->
                updateSendingBlocked(state.blocksSending)
                val others = state.files.size + if (state.pageContext != null) 1 else 0
                viewModel.onAttachmentsChanged(
                    textSelections = state.textSelections.size,
                    images = state.images.size + if (state.isImageLoading) 1 else 0,
                    otherAttachments = others,
                    textSelectionsTabId = attachmentViewModel.textSelectionsTabId,
                )
            }
            .launchIn(scope)
    }

    override fun onDetachedFromWindow() {
        viewStateJob.cancel()
        attachmentsJob.cancel()
        super.onDetachedFromWindow()
    }

    fun load() {
        doOnAttach {
            viewModel.load()
        }
    }

    fun onPageContextUpdated(serializedPageContext: String) {
        doOnAttach {
            viewModel.onPageContextUpdated(serializedPageContext)
        }
    }

    fun clear() {
        doOnAttach {
            viewModel.clear()
        }
    }

    fun setReservedQuickActionSlots(count: Int) {
        doOnAttach {
            viewModel.onReservedQuickActionSlotsChanged(count)
        }
    }

    fun currentPageType(): SuggestionsPageType {
        if (!isAttachedToWindow) return SuggestionsPageType.NONE
        return viewModel.currentPageType()
    }

    fun hasContent(): Boolean = loadingView.isVisible || cardsContainer.isNotEmpty()

    private fun render(viewState: ContextualSuggestionsViewModel.ViewState) {
        if (viewState.loading) loadingView.show() else loadingView.gone()

        cardsContainer.removeAllViews()
        if (!viewState.loading && viewState.suggestions.isNotEmpty()) {
            val inflater = LayoutInflater.from(context)
            viewState.suggestions.forEach { suggestion ->
                val itemBinding = ItemContextualSuggestionBinding.inflate(inflater, cardsContainer, false)
                itemBinding.suggestionLabel.setBackgroundResource(suggestionBackgroundRes)
                itemBinding.suggestionLabel.text = suggestion.label
                itemBinding.suggestionLabel.setCompoundDrawablesRelativeWithIntrinsicBounds(iconResFor(suggestion.icon), 0, 0, 0)
                itemBinding.root.setOnClickListener {
                    viewModel.onSuggestionSelected(suggestion.id)
                    onSuggestionSelected?.invoke(suggestion)
                }
                itemBinding.root.renderSendingBlocked()
                cardsContainer.addView(itemBinding.root)
            }
        }
        onContentChanged?.invoke()
    }

    // Suggestions send the input's attachments, so they're disabled whenever the send button is.
    private fun updateSendingBlocked(blocked: Boolean) {
        if (blocked == sendingBlocked) return
        sendingBlocked = blocked
        cardsContainer.children.forEach { it.renderSendingBlocked() }
        onSendingBlockedChanged?.invoke(blocked)
    }

    private fun View.renderSendingBlocked() {
        isEnabled = !sendingBlocked
        alpha = if (sendingBlocked) DISABLED_ALPHA else ENABLED_ALPHA
    }

    @DrawableRes
    private fun iconResFor(icon: String?): Int = when (icon) {
        "summary" -> R.drawable.ic_summarize_16
        "translate" -> R.drawable.ic_translate_16
        else -> R.drawable.ic_idea_16
    }

    private companion object {
        const val LOADING_MARGIN_BOTTOM_DP = 8
        const val ENABLED_ALPHA = 1f
        const val DISABLED_ALPHA = 0.4f
    }
}
