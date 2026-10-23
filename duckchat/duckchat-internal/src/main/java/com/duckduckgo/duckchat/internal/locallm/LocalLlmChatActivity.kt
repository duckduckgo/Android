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

package com.duckduckgo.duckchat.internal.locallm

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.doOnAttach
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.duckduckgo.anvil.annotations.ContributeToActivityStarter
import com.duckduckgo.anvil.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.impl.contextual.LocalModelChatParams
import com.duckduckgo.duckchat.internal.R
import com.duckduckgo.duckchat.internal.databinding.ActivityLocalLlmChatBinding
import com.duckduckgo.duckchat.internal.locallm.LocalLlmChatViewModel.ViewState
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(LocalModelChatParams::class)
class LocalLlmChatActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var dispatchers: DispatcherProvider

    private val binding: ActivityLocalLlmChatBinding by viewBinding()
    private val viewModel: LocalLlmChatViewModel by bindViewModel()
    private val adapter = LocalLlmChatAdapter(onCopy = ::copyToClipboard)
    private var stopItem: MenuItem? = null
    private var newChatItem: MenuItem? = null
    private var renderedMessageCount = 0

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@registerForActivityResult
        lifecycleScope.launch {
            val photo = withContext(dispatchers.io()) { loadPhoto(uri) } ?: return@launch
            viewModel.onImagePicked(photo.first, photo.second)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.appBar)
        edgeToEdgeHandler.applyNavigationBarInsetsAsMargin(binding.bottomContainer)
        setupToolbar(binding.toolbar)
        title = ""

        binding.messages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        binding.messages.adapter = adapter
        binding.modelPicker.setOnClickListener { selectNextModel() }
        binding.chipPhoto.setOnClickListener {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.chipSummarize.setOnClickListener { viewModel.onSummarizeClicked() }
        binding.chipSuggest.setOnClickListener { viewModel.onSuggestPromptsClicked() }
        binding.chipGroupTabs.setOnClickListener { viewModel.onGroupTabsClicked() }
        binding.chipGroupBookmarks.setOnClickListener { viewModel.onGroupBookmarksClicked() }

        with(binding.input) {
            // The edit configuration is the widget's standalone mode: its own state key, no browser state.
            configureForEdit(INPUT_STATE_KEY)
            hideMainButtons()
            onChatSent = { prompt ->
                viewModel.onPromptSubmitted(prompt)
                text = ""
            }
        }

        viewModel.viewState
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { render(it) }
            .launchIn(lifecycleScope)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_local_llm_chat, menu)
        stopItem = menu.findItem(R.id.localLlmStop).apply { isVisible = viewModel.viewState.value.isBusy }
        newChatItem = menu.findItem(R.id.localLlmNewChat).apply { isVisible = !viewModel.viewState.value.isBusy }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.localLlmStop -> viewModel.onStopClicked()
            R.id.localLlmNewChat -> viewModel.onNewChatClicked()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun render(state: ViewState) {
        binding.modelPicker.text = state.selectedModel?.nameWithoutExtension ?: getString(R.string.localLlmChatNoModel)
        binding.emptyState.isVisible = state.messages.isEmpty()
        binding.emptySubtitle.text = if (state.models.isEmpty()) {
            getString(R.string.localLlmChatNoModels, state.modelsDir)
        } else {
            getString(R.string.localLlmChatEmptySubtitle, state.modelsDir)
        }
        stopItem?.isVisible = state.isBusy
        newChatItem?.isVisible = !state.isBusy

        val canRun = !state.isBusy && state.selectedModel != null
        listOf(binding.chipGroupTabs, binding.chipGroupBookmarks).forEach { it.isEnabled = canRun }
        listOf(binding.chipSummarize, binding.chipSuggest).forEach {
            it.isEnabled = canRun && state.page != null
            it.alpha = if (it.isEnabled) 1f else DISABLED_ALPHA
        }
        listOf(binding.chipGroupTabs, binding.chipGroupBookmarks).forEach { it.alpha = if (it.isEnabled) 1f else DISABLED_ALPHA }
        binding.chipPhoto.isVisible = state.selectedModelHasVision
        binding.chipPhoto.isEnabled = canRun
        binding.chipPhoto.alpha = if (canRun) 1f else DISABLED_ALPHA

        adapter.submitList(state.messages) {
            if (state.messages.size != renderedMessageCount || state.isBusy) {
                renderedMessageCount = state.messages.size
                binding.messages.scrollToPosition(adapter.itemCount - 1)
            }
        }
        applyHint(if (state.messages.isEmpty()) R.string.localLlmChatHint else R.string.localLlmChatReplyHint)
    }

    /** The widget owns its hint and has no setter for it, so the spike reaches into its field. */
    private fun applyHint(hintRes: Int) {
        binding.input.asView().doOnAttach { view ->
            view.findViewById<EditText>(com.duckduckgo.duckchat.impl.R.id.inputField)?.hint = getString(hintRes)
        }
    }

    private fun selectNextModel() {
        val state = viewModel.viewState.value
        if (state.models.isEmpty() || state.isBusy) return
        viewModel.onModelSelected((state.models.indexOf(state.selectedModel) + 1) % state.models.size)
    }

    /**
     * Decodes the picked photo at most [MAX_PHOTO_SIDE] px on its long side and re-encodes it as JPEG for the model,
     * plus a small thumbnail for the chat. Neither is written to disk.
     */
    private fun loadPhoto(uri: Uri): Pair<ByteArray, Bitmap>? = runCatching {
        val source = ImageDecoder.createSource(contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longSide = maxOf(info.size.width, info.size.height)
            if (longSide > MAX_PHOTO_SIDE) {
                val scale = MAX_PHOTO_SIDE.toFloat() / longSide
                decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val jpeg = ByteArrayOutputStream().use {
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
            it.toByteArray()
        }
        jpeg to bitmap
    }.getOrNull()

    private fun copyToClipboard(text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("message", text))
        Toast.makeText(this, R.string.localLlmChatCopied, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val INPUT_STATE_KEY = "localLlmChat"
        private const val DISABLED_ALPHA = 0.4f

        // LFM2-VL tiles anything larger than its 512 px input into several slices, each a full encoder pass.
        private const val MAX_PHOTO_SIDE = 512
        private const val JPEG_QUALITY = 90

        fun intent(context: Context): Intent = Intent(context, LocalLlmChatActivity::class.java)
    }
}
