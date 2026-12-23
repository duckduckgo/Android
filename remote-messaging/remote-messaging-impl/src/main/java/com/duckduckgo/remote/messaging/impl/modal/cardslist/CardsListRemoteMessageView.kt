/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.remote.messaging.impl.modal.cardslist

import android.content.Context
import android.util.AttributeSet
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
import com.duckduckgo.remote.messaging.impl.databinding.ViewCardsListRemoteMessageBinding
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

@InjectWith(ViewScope::class)
class CardsListRemoteMessageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    @Inject
    lateinit var cardsListAdapter: CardsListAdapter

    @Inject
    lateinit var viewModelFactory: ViewViewModelFactory

    @Inject
    lateinit var commandHandler: CardsListCommandHandler

    private val binding: ViewCardsListRemoteMessageBinding by viewBinding()

    private val viewModel: CardsListRemoteMessageViewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[CardsListRemoteMessageViewModel::class.java]
    }

    private val conflatedStateJob = ConflatedJob()
    private val conflatedCommandJob = ConflatedJob()

    var listener: CardsListRemoteMessageListener? = null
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
            .onEach { processCommand(it) }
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

    private fun processCommand(command: Command) {
        commandHandler.handle(context, command) { listener?.onDismiss() }
    }

    interface CardsListRemoteMessageListener {
        fun onDismiss()
    }
}
