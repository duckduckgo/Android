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

package com.duckduckgo.app.tabs.inactive

import android.content.Intent
import android.os.Bundle
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView.Adapter.StateRestorationPolicy
import com.duckduckgo.app.browser.AddressDisplayFormatter
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ActivityInactiveTabsBinding
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.app.browser.urldisplay.UrlDisplayRepository
import com.duckduckgo.app.tabs.inactive.InactiveTabsViewModel.Command
import com.duckduckgo.app.tabs.inactive.InactiveTabsViewModel.ViewState
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.ui.DefaultSnackbar
import com.duckduckgo.app.tabs.ui.GridViewColumnCalculator
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter
import com.duckduckgo.app.tabs.ui.TabSwitcherListener
import com.duckduckgo.app.tabs.ui.TrackerCountAnimator
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.dataclearing.api.fire.FireDialog
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemRenderer
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(InactiveTabsScreen::class, screenName = "inactiveTabs")
class InactiveTabsActivity : DuckDuckGoActivity(), TabSwitcherListener {

    @Inject lateinit var dispatchers: DispatcherProvider

    @Inject lateinit var gridViewColumnCalculator: GridViewColumnCalculator

    @Inject lateinit var webViewPreviewPersister: WebViewPreviewPersister

    @Inject lateinit var faviconManager: FaviconManager

    @Inject lateinit var trackerCountAnimator: TrackerCountAnimator

    @Inject lateinit var addressDisplayFormatter: AddressDisplayFormatter

    @Inject lateinit var duckAiTabGridItemRenderer: DuckAiTabGridItemRenderer

    @Inject lateinit var urlDisplayRepository: UrlDisplayRepository

    @Inject lateinit var fireDialogProvider: FireDialogProvider

    @Inject lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val viewModel: InactiveTabsViewModel by bindViewModel()

    private val binding: ActivityInactiveTabsBinding by viewBinding()

    private val headerAdapter by lazy {
        InactiveTabsHeaderAdapter(
            onSettingsClicked = viewModel::onSettingsClicked,
            onPromptDismissed = viewModel::onPromptDismissed,
            onPromptAccepted = viewModel::onPromptAccepted,
        )
    }

    private val tabsAdapter by lazy {
        TabSwitcherAdapter(
            itemClickListener = this,
            webViewPreviewPersister = webViewPreviewPersister,
            lifecycleOwner = this,
            faviconManager = faviconManager,
            dispatchers = dispatchers,
            trackerCountAnimator = trackerCountAnimator,
            addressDisplayFormatter = addressDisplayFormatter,
            duckAiTabGridItemRenderer = duckAiTabGridItemRenderer,
        ).apply {
            // Tabs arrive after the first layout, which would otherwise lose the scroll position on rotation.
            stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
        }
    }

    private var currentLayoutType: LayoutType? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        setupToolbar(binding.includeToolbar.toolbar)
        configureInsets()

        binding.inactiveTabsRecycler.adapter = ConcatAdapter(headerAdapter, tabsAdapter)
        binding.closeInactiveTabsButton.setOnClickListener { viewModel.onCloseTabsClicked() }
        binding.deleteInactiveTabsButton.setOnClickListener { viewModel.onFireButtonClicked() }

        listenToFireDialog()
        observeViewModel()
        if (savedInstanceState != null) viewModel.onViewRecreated()
    }

    private fun configureInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.inactiveTabsContainer, drawBehindGestureNav = true)

        val buttons = binding.inactiveTabsButtons
        val buttonsPadding = buttons.paddingBottom
        var gestureBarHeight = 0
        ViewCompat.setOnApplyWindowInsetsListener(buttons) { _, insets ->
            val navigationBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val tappable = insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom
            gestureBarHeight = (navigationBar - tappable).coerceAtLeast(0)
            buttons.updatePadding(bottom = buttonsPadding + gestureBarHeight)
            insets
        }
        buttons.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val recycler = binding.inactiveTabsRecycler
            val height = bottom - top
            if (recycler.paddingBottom != height) recycler.post { recycler.updatePadding(bottom = height) }
        }
    }

    private fun observeViewModel() {
        viewModel.viewState
            .filterNotNull()
            .flowWithLifecycle(lifecycle)
            .onEach(::render)
            .launchIn(lifecycleScope)

        viewModel.commands
            .flowWithLifecycle(lifecycle)
            .onEach(::processCommand)
            .launchIn(lifecycleScope)

        urlDisplayRepository.isFullUrlEnabled
            .flowWithLifecycle(lifecycle)
            .onEach { tabsAdapter.isFullUrlEnabled = it }
            .launchIn(lifecycleScope)
    }

    private fun render(state: ViewState) {
        applyLayoutType(state.layoutType)
        headerAdapter.update(state.thresholdDays, state.prompt)
        tabsAdapter.updateData(state.tabs)

        val tabCount = state.tabs.size
        binding.inactiveTabsRecycler.isVisible = tabCount > 0
        binding.inactiveTabsButtons.isVisible = tabCount > 0
        binding.closeInactiveTabsButton.text = resources.getQuantityString(R.plurals.inactiveTabsViewCloseTabs, tabCount, tabCount)
        // The button shrinks to its icon when it is attached before it has a label.
        binding.closeInactiveTabsButton.isExtended = true
        binding.deleteInactiveTabsButton.isVisible = state.isFireButtonVisible
        binding.deleteInactiveTabsButton.contentDescription =
            resources.getQuantityString(R.plurals.inactiveTabsViewDeleteTabs, tabCount, tabCount)
    }

    private fun applyLayoutType(layoutType: LayoutType) {
        if (layoutType == currentLayoutType) return
        currentLayoutType = layoutType
        binding.inactiveTabsRecycler.layoutManager = when (layoutType) {
            LayoutType.GRID -> gridLayoutManager()
            LayoutType.LIST -> LinearLayoutManager(this)
        }
        tabsAdapter.onLayoutTypeChanged(layoutType)
    }

    private fun gridLayoutManager(): GridLayoutManager {
        val columnCount = gridViewColumnCalculator.calculateNumberOfColumns(TAB_GRID_COLUMN_WIDTH_DP, TAB_GRID_MAX_COLUMN_COUNT)
        return GridLayoutManager(this, columnCount).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int = if (position < headerAdapter.itemCount) columnCount else 1
            }
        }
    }

    private fun processCommand(command: Command) {
        when (command) {
            is Command.Close -> {
                val result = Intent()
                    .putExtra(EXTRA_FIRE_ERROR_EVENT, command.fireErrorEvent)
                    .putExtra(EXTRA_UNDOABLE_TAB_ID, command.undoableTabId)
                setResult(RESULT_OK, result)
                finish()
            }
            is Command.CloseWithOpenedTab -> {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_OPENED_TAB_ID, command.tabId))
                finish()
            }
            is Command.CloseWithClosedTabs -> {
                setResult(RESULT_OK, Intent().putStringArrayListExtra(EXTRA_CLOSED_TAB_IDS, ArrayList(command.tabIds)))
                finish()
            }
            is Command.ShowUndoCloseTab -> showUndoCloseTab(command.tabId)
            is Command.ShowFireDialog -> showFireDialog(command.tabIds)
            is Command.ShowFireError -> showFireError(command.event)
            Command.ShowAutoCloseTurnedOn -> showSnackbar(R.string.inactiveTabsAutoCloseTurnedOn)
            Command.OpenSettings ->
                globalActivityStarter.start(this, InactiveTabsSettingsScreen(InactiveTabsSettingsSource.VIEW_EXPLAINER))
        }
    }

    private fun showFireDialog(tabIds: List<String>) {
        lifecycleScope.launch {
            val origin = FireDialogOrigin.InactiveTabs(tabIds, FireDialogOrigin.InactiveTabs.Source.INACTIVE_TABS_SCREEN)
            fireDialogProvider.createFireDialog(origin).show(supportFragmentManager)
        }
    }

    private fun listenToFireDialog() {
        supportFragmentManager.setFragmentResultListener(FireDialog.REQUEST_KEY, this) { _, bundle ->
            when (val event = bundle.getString(FireDialog.RESULT_KEY_EVENT)) {
                FireDialog.EVENT_ON_SHOW,
                FireDialog.EVENT_ON_CLEAR_STARTED,
                FireDialog.EVENT_CLEAR_WITHOUT_RESTART_STARTED,
                -> viewModel.onFireDialogShown()

                FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_ERROR,
                FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_FEATURE_NOT_SUPPORTED,
                -> viewModel.onFireDialogFinished(errorEvent = event)

                else -> viewModel.onFireDialogFinished()
            }
        }
    }

    private fun showFireError(event: String) {
        showSnackbar(
            if (event == FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_FEATURE_NOT_SUPPORTED) {
                R.string.singleTabFireDialogClearNotSupportedSnackbar
            } else {
                R.string.singleTabFireDialogClearErrorSnackbar
            },
        )
    }

    private fun showUndoCloseTab(tabId: String) {
        // Leaving with Back while Undo is on offer hands it to the caller.
        setResult(RESULT_OK, Intent().putExtra(EXTRA_UNDOABLE_TAB_ID, tabId))
        DefaultSnackbar(
            parentView = binding.root,
            message = getString(R.string.tabClosed),
            anchor = binding.inactiveTabsButtons,
            action = getString(R.string.tabClosedUndo),
            showAction = true,
            onAction = { onUndoCloseTabOver { viewModel.onUndoCloseTab(tabId) } },
            onDismiss = { onUndoCloseTabOver { viewModel.onUndoCloseTabExpired(tabId) } },
            // Another snackbar has taken its place. When that one offers to undo the next close, its result has to stay.
            onReplaced = { if (ownsClosedTab()) viewModel.onUndoCloseTabExpired(tabId) },
        ).show()
    }

    private fun onUndoCloseTabOver(block: () -> Unit) {
        if (!ownsClosedTab()) return
        setResult(RESULT_CANCELED)
        block()
    }

    /**
     * Once this activity is finishing the caller owns the closed tab, and once it is recreated the new one does. Their snackbar replaces
     * the one shown here, which must not delete the tab they still offer to bring back.
     */
    private fun ownsClosedTab() = !isFinishing && !isDestroyed

    private fun showSnackbar(messageId: Int) {
        Snackbar.make(binding.root, messageId, Snackbar.LENGTH_LONG)
            .setAnchorView(binding.inactiveTabsButtons)
            .show()
    }

    override fun onTabSelected(tabId: String) = viewModel.onTabSelected(tabId)

    override fun onTabDeleted(
        position: Int,
        deletedBySwipe: Boolean,
    ) {
        tabsAdapter.getTabSwitcherItem(position)?.let { viewModel.onTabCloseClicked(it.id) }
    }

    override fun onNewTabRequested(fromOverflowMenu: Boolean) = Unit

    override fun onTabMoved(
        from: Int,
        to: Int,
    ) = Unit

    private companion object {
        const val TAB_GRID_COLUMN_WIDTH_DP = 180
        const val TAB_GRID_MAX_COLUMN_COUNT = 4
    }
}
