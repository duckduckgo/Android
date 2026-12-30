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
package com.duckduckgo.inactivetabs.impl.ui

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup.MarginLayoutParams
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.core.view.marginTop
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.browser.ui.GridViewColumnCalculator
import com.duckduckgo.browser.ui.tabs.card.TabCardBinder
import com.duckduckgo.browser.ui.urldisplay.AddressDisplayFormatter
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.inactivetabs.api.InactiveTabsScreen
import com.duckduckgo.inactivetabs.impl.R
import com.duckduckgo.inactivetabs.impl.databinding.ActivityInactiveTabsBinding
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsViewModel.Command
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsViewModel.ViewState
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(InactiveTabsScreen::class)
class InactiveTabsActivity : DuckDuckGoActivity() {

    @Inject lateinit var dispatchers: DispatcherProvider

    @Inject lateinit var gridViewColumnCalculator: GridViewColumnCalculator

    @Inject lateinit var webViewPreviewPersister: WebViewPreviewPersister

    @Inject lateinit var faviconManager: FaviconManager

    @Inject lateinit var addressDisplayFormatter: AddressDisplayFormatter

    @Inject lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val viewModel: InactiveTabsViewModel by bindViewModel()

    private val binding: ActivityInactiveTabsBinding by viewBinding()

    private val explainerAdapter = InactiveTabsExplainerAdapter()

    private val tabCardBinder by lazy {
        TabCardBinder(
            lifecycleOwner = this,
            webViewPreviewPersister = webViewPreviewPersister,
            faviconManager = faviconManager,
            dispatchers = dispatchers,
            addressDisplayFormatter = addressDisplayFormatter,
        )
    }

    private val cardsAdapter by lazy {
        InactiveTabCardsAdapter(
            binder = tabCardBinder,
            onTabSelected = viewModel::onTabSelected,
            onTabCloseClicked = viewModel::onTabCloseClicked,
        ).apply {
            // The tabs arrive after the first layout, which would otherwise lose the scroll position on rotation.
            stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        }
    }

    private var currentLayoutType: LayoutType? = null

    private var undoableTabId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        setupToolbar(binding.includeToolbar.toolbar)
        configureInsets()

        binding.inactiveTabsRecycler.adapter = ConcatAdapter(explainerAdapter, cardsAdapter)
        binding.closeInactiveTabsButton.setOnClickListener { viewModel.onCloseTabsClicked() }

        observeViewModel()
    }

    private fun configureInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.inactiveTabsContainer, drawBehindGestureNav = true)

        val button = binding.closeInactiveTabsButton
        val initialMargin = button.marginBottom
        ViewCompat.setOnApplyWindowInsetsListener(button) { _, insets ->
            val navigationBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val tappable = insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom
            // The container already makes room for the tappable part.
            val gestureBar = (navigationBar - tappable).coerceAtLeast(0)
            button.updateLayoutParams<MarginLayoutParams> { bottomMargin = initialMargin + gestureBar }
            insets
        }
        button.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val recycler = binding.inactiveTabsRecycler
            val coveredHeight = button.marginTop + (bottom - top) + button.marginBottom
            if (recycler.paddingBottom != coveredHeight) recycler.post { recycler.updatePadding(bottom = coveredHeight) }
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
    }

    private fun render(state: ViewState) {
        applyLayoutType(state.layoutType)
        explainerAdapter.days = state.days
        tabCardBinder.isFullUrlEnabled = state.isFullUrlEnabled
        cardsAdapter.submitList(state.cards)

        val tabCount = state.cards.size
        with(binding.closeInactiveTabsButton) {
            text = resources.getQuantityString(R.plurals.inactiveTabsCloseTabs, tabCount, tabCount)
            // The button shrinks to its icon when it is attached before it has a label.
            isExtended = true
            isVisible = true
        }
    }

    private fun applyLayoutType(layoutType: LayoutType) {
        if (layoutType == currentLayoutType) return
        currentLayoutType = layoutType
        binding.inactiveTabsRecycler.layoutManager = when (layoutType) {
            LayoutType.GRID -> gridLayoutManager()
            LayoutType.LIST -> LinearLayoutManager(this)
        }
    }

    private fun gridLayoutManager(): GridLayoutManager {
        val columnCount = gridViewColumnCalculator.calculateNumberOfColumns(TAB_GRID_COLUMN_WIDTH_DP, TAB_GRID_MAX_COLUMN_COUNT)
        return GridLayoutManager(this, columnCount).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int = if (position < explainerAdapter.itemCount) columnCount else 1
            }
        }
    }

    private fun processCommand(command: Command) {
        when (command) {
            // Keeps the result, because the last tab closed can still be on offer to undo.
            Command.Close -> finish()
            is Command.CloseWithClosedTabs -> {
                setClosedTabsResult(command.tabIds)
                finish()
            }
            is Command.CloseWithOpenedTab -> {
                setResult(RESULT_OK, Intent().putExtra(InactiveTabsScreen.RESULT_OPENED_TAB_ID, command.tabId))
                finish()
            }
            is Command.ShowUndoCloseTab -> showUndoCloseTab(command.tabId)
        }
    }

    private fun setClosedTabsResult(tabIds: List<String>) {
        setResult(RESULT_OK, Intent().putStringArrayListExtra(InactiveTabsScreen.RESULT_CLOSED_TAB_IDS, ArrayList(tabIds)))
    }

    private fun showUndoCloseTab(tabId: String) {
        // Leaving while Undo is on offer hands it to the caller.
        undoableTabId = tabId
        setClosedTabsResult(listOf(tabId))

        Snackbar.make(binding.root, R.string.inactiveTabsTabClosed, UNDO_DURATION_MS)
            .setAnchorView(binding.closeInactiveTabsButton)
            .setAnimationMode(BaseTransientBottomBar.ANIMATION_MODE_SLIDE)
            .setTextMaxLines(1)
            .setAction(CommonR.string.undo) {
                // Handled in onDismissed.
            }
            .addCallback(
                object : Snackbar.Callback() {
                    override fun onDismissed(
                        transientBottomBar: Snackbar?,
                        event: Int,
                    ) {
                        when (event) {
                            DISMISS_EVENT_ACTION -> onUndoOver(tabId, viewModel::onUndoCloseTab)
                            DISMISS_EVENT_SWIPE, DISMISS_EVENT_TIMEOUT -> onUndoOver(tabId, viewModel::onUndoCloseTabExpired)
                        }
                    }
                },
            )
            .show()
    }

    private fun onUndoOver(
        tabId: String,
        action: (tabId: String) -> Unit,
    ) {
        // The caller owns the closed tab by now, and can still offer to bring it back.
        if (isFinishing || isDestroyed) return
        // A snackbar reports its end after its animation, when another tab may already be on offer.
        if (undoableTabId == tabId) {
            undoableTabId = null
            setResult(RESULT_CANCELED)
        }
        action(tabId)
    }

    private companion object {
        const val TAB_GRID_COLUMN_WIDTH_DP = 180
        const val TAB_GRID_MAX_COLUMN_COUNT = 4
        const val UNDO_DURATION_MS = 3500
    }
}
