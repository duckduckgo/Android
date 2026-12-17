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
package com.duckduckgo.duckchat.impl.responseready.optincard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.responseready.optincard.ResponseReadyOptInCardViewModel.ViewState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

/** Offers response-ready notifications above the Duck.ai input of the tab given by [tabId]. Sets its own and its slot's visibility. */
@InjectWith(ViewScope::class)
class ResponseReadyOptInCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    @Inject lateinit var viewModelFactory: ViewViewModelFactory

    var tabId: String? = null

    private val viewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[ResponseReadyOptInCardViewModel::class.java]
    }

    private val offer: View by lazy { findViewById(R.id.responseReadyOptInCardOffer) }
    private val confirmation: View by lazy { findViewById(R.id.responseReadyOptInCardConfirmation) }
    private val allow: View by lazy { findViewById(R.id.responseReadyOptInCardAllow) }
    private val dontAllow: View by lazy { findViewById(R.id.responseReadyOptInCardDontAllow) }
    private var stateJob: Job? = null

    init {
        inflate(context, R.layout.view_response_ready_opt_in_card, this)
        isVisible = false
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        val tabId = tabId ?: return
        allow.setOnClickListener { viewModel.onAllowTapped(tabId) }
        dontAllow.setOnClickListener { viewModel.onDontAllowTapped(tabId) }
        stateJob?.cancel()
        stateJob = viewModel.viewState(tabId).onEach(::render).launchIn(scope)
    }

    override fun onDetachedFromWindow() {
        stateJob?.cancel()
        stateJob = null
        super.onDetachedFromWindow()
    }

    private fun render(state: ViewState) {
        val visible = state != ViewState.Hidden
        isVisible = visible
        (parent as? View)?.isVisible = visible
        offer.isVisible = state is ViewState.Offer
        confirmation.isVisible = state == ViewState.Confirmation
        val buttonsEnabled = (state as? ViewState.Offer)?.buttonsEnabled == true
        allow.isEnabled = buttonsEnabled
        dontAllow.isEnabled = buttonsEnabled
    }
}
