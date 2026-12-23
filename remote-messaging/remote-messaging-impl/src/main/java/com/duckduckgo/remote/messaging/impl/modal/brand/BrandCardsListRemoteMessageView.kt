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

package com.duckduckgo.remote.messaging.impl.modal.brand

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.TouchDelegate
import android.widget.FrameLayout
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.remote.messaging.impl.databinding.ViewBrandCardsListRemoteMessageBinding
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListCommandHandler
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel
import com.duckduckgo.remote.messaging.impl.modal.cardslist.ImageLoadListener
import com.duckduckgo.remote.messaging.impl.modal.cardslist.ImageLoadSource
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

/**
 * Brand design version of the What's New cards list. Shares [CardsListRemoteMessageViewModel] with the legacy view,
 * so items, actions, pixels and dismissal are the same; only the presentation differs.
 */
@InjectWith(ViewScope::class)
class BrandCardsListRemoteMessageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    @Inject
    lateinit var cardsListAdapter: BrandCardsListAdapter

    @Inject
    lateinit var viewModelFactory: ViewViewModelFactory

    @Inject
    lateinit var commandHandler: CardsListCommandHandler

    private val binding: ViewBrandCardsListRemoteMessageBinding by viewBinding()

    init {
        binding.closeButtonTouchTarget.addOnLayoutChangeListener { target, _, _, _, _, _, _, _, _ ->
            target.touchDelegate = TouchDelegate(Rect(0, 0, target.width, target.height), binding.closeButton)
        }
    }

    private val viewModel: CardsListRemoteMessageViewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[CardsListRemoteMessageViewModel::class.java]
    }

    private val conflatedStateJob = ConflatedJob()
    private val conflatedCommandJob = ConflatedJob()

    var listener: BrandCardsListRemoteMessageListener? = null
    var messageId: String? = null
    var launchedFromSettings: Boolean = false

    /**
     * Insets the content clear of the system bars while the full-bleed background still reaches every edge
     * ([binding.root] carries the background). Call from the hosting activity when edge-to-edge is enabled.
     */
    fun applyEdgeToEdgeInsets(edgeToEdgeHandler: EdgeToEdgeHandler) {
        edgeToEdgeHandler.applySystemBarInsets(binding.root)
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()

        findViewTreeLifecycleOwner()?.lifecycle?.addObserver(viewModel)

        val coroutineScope = findViewTreeLifecycleOwner()?.lifecycleScope

        setupUi()
        viewModel.init(messageId, launchedFromSettings)

        conflatedStateJob += viewModel.viewState
            .onEach { render(it) }
            .launchIn(coroutineScope!!)

        conflatedCommandJob += viewModel.commands
            .onEach { commandHandler.handle(context, it) { listener?.onDismiss() } }
            .launchIn(coroutineScope!!)
    }

    override fun onDetachedFromWindow() {
        conflatedStateJob.cancel()
        conflatedCommandJob.cancel()
        super.onDetachedFromWindow()
    }

    private fun setupUi() {
        cardsListAdapter.setListener(viewModel)
        cardsListAdapter.imageLoadListener = object : ImageLoadListener {
            override fun onImageLoadSuccess(source: ImageLoadSource) {
                viewModel.onImageLoadSuccess(source)
            }

            override fun onImageLoadFailed(source: ImageLoadSource) {
                viewModel.onImageLoadFailed(source)
            }
        }
        binding.cardItemsRecyclerView.adapter = cardsListAdapter

        binding.closeButton.setOnClickListener {
            viewModel.onCloseButtonClicked()
        }
        binding.actionButton.setOnClickListener {
            viewModel.onActionButtonClicked()
        }
    }

    private fun render(viewState: CardsListRemoteMessageViewModel.ViewState?) {
        viewState?.let {
            cardsListAdapter.submitList(it.modalListItems)
            binding.actionButton.text = it.primaryActionText
            viewModel.onMessageShown()
        }
    }

    interface BrandCardsListRemoteMessageListener {
        fun onDismiss()
    }
}
