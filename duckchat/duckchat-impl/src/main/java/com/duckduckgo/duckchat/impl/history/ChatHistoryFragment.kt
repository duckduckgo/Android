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

package com.duckduckgo.duckchat.impl.history

import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoFragment
import com.duckduckgo.common.ui.menu.PopupMenu
import com.duckduckgo.common.ui.view.PopupMenuItemView
import com.duckduckgo.common.ui.view.SearchBar
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.FragmentViewModelFactory
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.common.utils.extensions.hideKeyboard
import com.duckduckgo.dataclearing.api.fire.FireDialog
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.downloads.api.DownloadsScreens
import com.duckduckgo.duckchat.api.DuckChatHistoryParams
import com.duckduckgo.duckchat.api.DuckChatHistorySource
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.databinding.FragmentChatHistoryBinding
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.getActivityParams
import com.duckduckgo.settings.api.IncognitoKeyboard
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.logcat
import javax.inject.Inject

@InjectWith(FragmentScope::class)
class ChatHistoryFragment : DuckDuckGoFragment(R.layout.fragment_chat_history) {

    @Inject
    lateinit var viewModelFactory: FragmentViewModelFactory

    @Inject
    lateinit var fireDialogProvider: FireDialogProvider

    @Inject
    lateinit var chatHistoryReader: ChatHistoryReader

    @Inject
    lateinit var duckChatFeature: DuckChatFeature

    @Inject
    lateinit var dispatchers: DispatcherProvider

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var browserNav: BrowserNav

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var incognitoKeyboard: IncognitoKeyboard

    @Inject
    lateinit var browserMode: BrowserMode

    private val binding: FragmentChatHistoryBinding by viewBinding()
    private val viewModel: ChatHistoryViewModel by lazy {
        ViewModelProvider(this, viewModelFactory)[ChatHistoryViewModel::class.java]
    }

    // The widget, tab switcher and deeplink open this list away from any tab, so a selected Duck.ai tab isn't one the user came from.
    private val openedFromDuckAiTab: Boolean by lazy {
        requireActivity().intent.getActivityParams(DuckChatHistoryParams::class.java)?.source in OPENED_FROM_DUCK_AI_TAB_SOURCES
    }

    private val adapter = ChatHistoryAdapter(
        onChatClicked = { item -> viewModel.onChatRowClicked(item.chatId, openedFromDuckAiTab) },
        onChatFireClicked = { item -> viewModel.onDeleteSingleChat(item.chatId) },
        onChatMoreClicked = { item, anchor -> showRowPopup(item, anchor) },
        onChatLongClicked = { item -> viewModel.onChatRowLongClicked(item.chatId) },
    )

    private val onBackPressedCallback = object : OnBackPressedCallback(enabled = false) {
        override fun handleOnBackPressed() {
            when {
                binding.searchBar.isVisible -> hideSearchBar()
                viewModel.isSelectMode() -> viewModel.onSelectModeCancelled()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewLifecycleOwner.lifecycleScope.launch { chatHistoryReader.refresh() }
    }

    override fun onDestroyView() {
        chatHistoryReader.tearDown()
        super.onDestroyView()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.appBarLayout)
        edgeToEdgeHandler.applyScrollableNavigationBarInsets(binding.chatHistoryList)

        binding.toolbar.setNavigationIcon(com.duckduckgo.mobile.android.R.drawable.ic_arrow_left_24)
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.toolbar.setTitle(R.string.duck_ai_chat_history_title)
        binding.toolbar.inflateMenu(R.menu.menu_chat_history_default)
        binding.toolbar.setOnMenuItemClickListener(::onMenuItemClicked)

        binding.chatHistoryList.layoutManager = LinearLayoutManager(requireContext())
        binding.chatHistoryList.adapter = adapter

        binding.chatHistorySelectAll.root.setOnClickListener { viewModel.onSelectAllToggled() }

        binding.chatHistoryEmptyState.setOnPrimaryCtaClickListener { viewModel.onOpenDuckAiClicked() }

        binding.searchBar.bindIncognitoKeyboard { incognitoKeyboard.shouldRequestIncognitoKeyboard(browserMode) }
        binding.searchBar.onAction { action ->
            when (action) {
                is SearchBar.Action.PerformUpAction -> hideSearchBar()
                is SearchBar.Action.PerformSearch -> viewModel.onSearchQueryChanged(action.searchText)
            }
        }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, onBackPressedCallback)

        childFragmentManager.setFragmentResultListener(FireDialog.REQUEST_KEY, viewLifecycleOwner) { _, bundle ->
            val event = bundle.getString(FireDialog.RESULT_KEY_EVENT)
            val confirmation = (viewModel.uiState.value as? ChatHistoryUiState.Loaded)?.confirmation
            when (event) {
                FireDialog.EVENT_ON_CLEAR_STARTED,
                FireDialog.EVENT_CLEAR_WITHOUT_RESTART_STARTED,
                -> when (confirmation) {
                    is ChatHistoryUiState.PendingConfirmation.FireAll -> viewModel.onFireAllConfirmed()
                    is ChatHistoryUiState.PendingConfirmation.DeleteSelected -> viewModel.onDeleteSelectedConfirmed()
                    is ChatHistoryUiState.PendingConfirmation.DeleteSingle -> viewModel.onDeleteSingleConfirmed()
                    null -> Unit
                }
                FireDialog.EVENT_ON_CANCEL -> viewModel.onConfirmationCancelled()
            }
        }

        viewModel.uiState
            .flowWithLifecycle(viewLifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .onEach(::render)
            .launchIn(viewLifecycleOwner.lifecycleScope)

        viewModel.navigationEvents
            .flowWithLifecycle(viewLifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .onEach(::onNavigationEvent)
            .launchIn(viewLifecycleOwner.lifecycleScope)

        viewModel.messageEvents
            .flowWithLifecycle(viewLifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .onEach(::onMessageEvent)
            .launchIn(viewLifecycleOwner.lifecycleScope)
    }

    private suspend fun onNavigationEvent(event: ChatHistoryViewModel.NavigationEvent) {
        when (event) {
            is ChatHistoryViewModel.NavigationEvent.OpenChat ->
                startActivity(browserNav.openInNewTab(requireContext(), event.url, event.sourceTabId))
            is ChatHistoryViewModel.NavigationEvent.OpenExistingTab ->
                startActivity(browserNav.openExistingTab(requireContext(), event.tabId))
            is ChatHistoryViewModel.NavigationEvent.OpenRename -> openRenameScreen(event.chatId, event.currentTitle)
            is ChatHistoryViewModel.NavigationEvent.ShowDownloadComplete -> showDownloadCompleteSnackbar(event.fileName)
            is ChatHistoryViewModel.NavigationEvent.ShowBulkDownloadComplete -> showBulkDownloadCompleteSnackbar(event.count)
            ChatHistoryViewModel.NavigationEvent.ShowExportError ->
                Snackbar.make(binding.root, R.string.duck_ai_chat_history_download_error, Snackbar.LENGTH_SHORT).show()
            ChatHistoryViewModel.NavigationEvent.ShowBulkDownloadError ->
                Snackbar.make(binding.root, R.string.duck_ai_chat_history_bulk_download_error, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun onMessageEvent(event: ChatHistoryViewModel.MessageEvent) {
        when (event) {
            is ChatHistoryViewModel.MessageEvent.PinToggled -> showPinToggledSnackbar(event)
        }
    }

    private fun openRenameScreen(chatId: String, currentTitle: String) {
        parentFragmentManager.beginTransaction()
            .replace(R.id.chatHistoryFragmentContainer, RenameChatFragment.newInstance(chatId, currentTitle))
            .addToBackStack(null)
            .commit()
    }

    private fun showDownloadCompleteSnackbar(fileName: String) {
        val message = getString(R.string.duck_ai_chat_history_download_complete, fileName)
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
            .setAction(R.string.duck_ai_chat_history_download_view) {
                globalActivityStarter.start(requireContext(), DownloadsScreens.DownloadsScreenNoParams)
            }
            .show()
    }

    private fun showBulkDownloadCompleteSnackbar(count: Int) {
        val message = resources.getQuantityString(R.plurals.duck_ai_chat_history_bulk_download_complete, count, count)
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
            .setAction(R.string.duck_ai_chat_history_download_view) {
                globalActivityStarter.start(requireContext(), DownloadsScreens.DownloadsScreenNoParams)
            }
            .show()
    }

    private fun showPinToggledSnackbar(event: ChatHistoryViewModel.MessageEvent.PinToggled) {
        val messageRes = if (event.wasPinned) {
            R.string.duck_ai_chat_history_unpin_snackbar
        } else {
            R.string.duck_ai_chat_history_pin_snackbar
        }
        Snackbar.make(binding.root, messageRes, Snackbar.LENGTH_LONG)
            .setAction(R.string.duck_ai_chat_history_undo) {
                viewModel.onUndoTogglePin(event.chatId, restorePinned = event.wasPinned)
            }
            .show()
    }

    private fun render(state: ChatHistoryUiState) {
        logcat { "ChatHistory: render ${state::class.simpleName}" }
        binding.chatHistoryList.isVisible = state is ChatHistoryUiState.Loaded
        binding.chatHistoryEmptyState.isVisible = state is ChatHistoryUiState.Empty
        when (state) {
            ChatHistoryUiState.Loading -> {
                applyDefaultToolbar()
                setFireActionVisible(false)
            }
            ChatHistoryUiState.Empty -> {
                adapter.submitList(emptyList())
                applyDefaultToolbar()
                setFireActionVisible(false)
            }
            is ChatHistoryUiState.Loaded -> {
                val selectMode = state.mode as? ChatHistoryUiState.Mode.Selecting
                adapter.submitList(buildEntries(state, selectMode))
                if (selectMode != null) {
                    applySelectModeToolbar(selectMode.selectedChatIds.size)
                    setFireActionVisible(true)
                } else {
                    applyDefaultToolbar()
                    // Fire-all wipes every chat including Pinned — show whenever any chat is present.
                    setFireActionVisible(state.pinned.isNotEmpty() || state.recent.isNotEmpty())
                }
                renderConfirmation(state.confirmation)
            }
        }
        renderSelectAllHeader(state)
        // Re-derive every render so a transition out of Loaded (e.g. last chat deleted externally)
        // can't leave us intercepting back presses with no overlay to dismiss.
        onBackPressedCallback.isEnabled = shouldInterceptBack(state)
    }

    private fun shouldInterceptBack(state: ChatHistoryUiState): Boolean {
        if (binding.searchBar.isVisible) return true
        val loaded = state as? ChatHistoryUiState.Loaded ?: return false
        return loaded.mode is ChatHistoryUiState.Mode.Selecting
    }

    private fun applyDefaultToolbar() {
        binding.toolbar.setNavigationIcon(com.duckduckgo.mobile.android.R.drawable.ic_arrow_left_24)
        binding.toolbar.navigationContentDescription = null
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.toolbar.setTitle(R.string.duck_ai_chat_history_title)
        binding.toolbar.menu.findItem(R.id.chat_history_action_new)?.isVisible = true
        binding.toolbar.menu.findItem(R.id.chat_history_action_search)?.isVisible = true
        binding.toolbar.menu.findItem(R.id.chat_history_action_download_selected)?.isVisible = false
    }

    private fun applySelectModeToolbar(count: Int) {
        binding.toolbar.setNavigationIcon(com.duckduckgo.mobile.android.R.drawable.ic_arrow_left_24)
        binding.toolbar.navigationContentDescription =
            getString(R.string.duck_ai_chat_history_exit_select_mode_content_description)
        binding.toolbar.setNavigationOnClickListener { viewModel.onSelectModeCancelled() }
        binding.toolbar.title = count.toString()
        binding.toolbar.menu.findItem(R.id.chat_history_action_new)?.isVisible = false
        binding.toolbar.menu.findItem(R.id.chat_history_action_search)?.isVisible = false
        binding.toolbar.menu.findItem(R.id.chat_history_action_download_selected)?.isVisible = true
    }

    private fun renderSelectAllHeader(state: ChatHistoryUiState) {
        val loaded = state as? ChatHistoryUiState.Loaded
        val selectMode = loaded?.mode as? ChatHistoryUiState.Mode.Selecting
        if (loaded == null || selectMode == null) {
            setSelectAllHeaderVisible(false)
            return
        }
        val visibleIds = (loaded.pinned + loaded.recent).map { it.chatId }.toSet()
        val allSelected = visibleIds.isNotEmpty() && selectMode.selectedChatIds == visibleIds
        binding.chatHistorySelectAll.root.isSelected = allSelected
        binding.chatHistorySelectAll.chatHistorySelectAllLabel.setText(
            if (allSelected) R.string.duck_ai_chat_history_unselect_all else R.string.duck_ai_chat_history_select_all,
        )
        setSelectAllHeaderVisible(true)
    }

    private fun setSelectAllHeaderVisible(visible: Boolean) {
        binding.chatHistorySelectAll.root.isVisible = visible
        binding.chatHistorySelectAllDivider.isVisible = visible
    }

    private fun buildEntries(
        state: ChatHistoryUiState.Loaded,
        selectMode: ChatHistoryUiState.Mode.Selecting?,
    ): List<ChatHistoryListEntry> = buildList {
        if (state.pinned.isNotEmpty()) {
            if (!state.searchActive) add(ChatHistoryListEntry.Header(R.string.duck_ai_chat_history_section_pinned))
            state.pinned.forEach { item ->
                val selected = selectMode != null && item.chatId in selectMode.selectedChatIds
                add(ChatHistoryListEntry.Row(item = item, selected = selected, selectMode = selectMode != null))
            }
        }
        if (state.recent.isNotEmpty()) {
            if (!state.searchActive) add(ChatHistoryListEntry.Header(R.string.duck_ai_chat_history_section_recent))
            state.recent.forEach { item ->
                val selected = selectMode != null && item.chatId in selectMode.selectedChatIds
                add(ChatHistoryListEntry.Row(item = item, selected = selected, selectMode = selectMode != null))
            }
        }
    }

    private fun renderConfirmation(confirmation: ChatHistoryUiState.PendingConfirmation?) {
        if (confirmation == null) return
        if (childFragmentManager.findFragmentByTag(FIRE_DIALOG_TAG) != null) return

        val selectedChatUrls = viewModel.chatUrlsForDialog().orEmpty()
        // A single chat reuses the "Delete this chat?" dialog shown when burning a recent-chat suggestion.
        val origin = if (confirmation is ChatHistoryUiState.PendingConfirmation.DeleteSingle && selectedChatUrls.size == 1) {
            FireDialogProvider.FireDialogOrigin.ChatAutocomplete(chatUrl = selectedChatUrls.single())
        } else {
            FireDialogProvider.FireDialogOrigin.ChatHistory(selectedChatUrls = selectedChatUrls)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val dialog = fireDialogProvider.createFireDialog(origin)
            if (childFragmentManager.findFragmentByTag(FIRE_DIALOG_TAG) != null) return@launch
            dialog.show(childFragmentManager, FIRE_DIALOG_TAG)
        }
    }

    private fun setFireActionVisible(visible: Boolean) {
        binding.toolbar.menu.findItem(R.id.chat_history_action_fire)?.isVisible = visible
    }

    private fun onMenuItemClicked(item: MenuItem): Boolean = when (item.itemId) {
        R.id.chat_history_action_new -> {
            viewModel.onNewChatRequested()
            true
        }
        R.id.chat_history_action_search -> {
            showSearchBar()
            true
        }
        R.id.chat_history_action_fire -> {
            viewModel.onFireIconClicked()
            true
        }
        R.id.chat_history_action_download_selected -> {
            viewModel.onDownloadSelectedRequested()
            true
        }
        else -> false
    }

    private fun showSearchBar() {
        onBackPressedCallback.isEnabled = true
        binding.toolbar.gone()
        binding.searchBar.handle(SearchBar.Event.ShowSearchBar)
        viewModel.onSearchActivated()
    }

    private fun hideSearchBar() {
        binding.searchBar.handle(SearchBar.Event.DismissSearchBar)
        requireActivity().hideKeyboard()
        binding.toolbar.show()
        viewModel.onSearchClosed()
        // onBackPressedCallback.isEnabled is reset by render() — select mode may still be active.
    }

    private fun showRowPopup(item: ChatHistoryItem, anchor: View) {
        viewLifecycleOwner.lifecycleScope.launch {
            val isRenameEnabled = withContext(dispatchers.io()) { duckChatFeature.renameChat().isEnabled() }
            val popup = PopupMenu(layoutInflater, R.layout.popup_chat_history_row)
            val view = popup.contentView
            val pinAction = view.findViewById<PopupMenuItemView>(R.id.pin)
            val pinLabel = if (item.pinned) R.string.duck_ai_chat_history_action_unpin else R.string.duck_ai_chat_history_action_pin
            pinAction.setPrimaryText(getString(pinLabel))
            popup.onMenuItemClicked(pinAction) { viewModel.onTogglePin(item.chatId) }
            val renameAction = view.findViewById<PopupMenuItemView>(R.id.rename)
            if (isRenameEnabled) {
                renameAction.show()
                popup.onMenuItemClicked(renameAction) {
                    viewModel.onRenameRequested(item.chatId, item.displayTitle)
                }
            } else {
                renameAction.gone()
            }
            popup.onMenuItemClicked(view.findViewById(R.id.download)) {
                viewModel.onDownloadRequested(item.chatId)
            }
            popup.onMenuItemClicked(view.findViewById(R.id.delete)) { viewModel.onDeleteSingleChat(item.chatId) }
            popup.show(binding.root, anchor)
        }
    }

    companion object {
        private const val FIRE_DIALOG_TAG = "chat_history_fire_dialog"

        fun newInstance(): ChatHistoryFragment = ChatHistoryFragment()

        private val OPENED_FROM_DUCK_AI_TAB_SOURCES = setOf(
            DuckChatHistorySource.BROWSER_MENU,
            DuckChatHistorySource.ADDRESS_BAR,
            DuckChatHistorySource.SIDEBAR,
        )
    }
}
