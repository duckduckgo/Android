/*
 * Copyright (c) 2018 DuckDuckGo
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

package com.duckduckgo.app.tabs.ui

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.appcompat.app.AppCompatDelegate.FEATURE_SUPPORT_ACTION_BAR
import androidx.appcompat.widget.Toolbar
import androidx.core.text.HtmlCompat
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.GridLayoutManager.SpanSizeLookup
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.OnScrollListener
import androidx.transition.Fade
import androidx.transition.TransitionManager
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.api.OmnibarRepository
import com.duckduckgo.app.browser.databinding.ActivityTabSwitcherBinding
import com.duckduckgo.app.browser.databinding.PopupInactiveTabsBannerMenuBinding
import com.duckduckgo.app.browser.databinding.PopupTabsMenuBinding
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.navigation.bar.view.BrowserNavigationBarObserver
import com.duckduckgo.app.browser.navigation.bar.view.BrowserNavigationBarView
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionConfigProvider
import com.duckduckgo.app.browser.tabs.transition.PendingNewTabTransitions
import com.duckduckgo.app.browser.tabs.transition.PendingSwitcherOpen
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenCapture
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenMotion
import com.duckduckgo.app.browser.tabs.transition.capturePicture
import com.duckduckgo.app.browser.tabs.transition.cardPreviewFitted
import com.duckduckgo.app.pixels.BrowserModeSwitchSource
import com.duckduckgo.app.settings.SettingsActivity
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.tabs.model.TabSwitcherData.LayoutType
import com.duckduckgo.app.tabs.ui.TabSwitcherAdapter.TabSwitcherViewHolder.InactiveTabsBannerViewHolder
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.InactiveTabsBanner
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.DuckAiTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.NormalTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.Tab.SelectableTab
import com.duckduckgo.app.tabs.ui.TabSwitcherItem.TrackersAnimationInfoPanel
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.BookmarkTabsRequest
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.Close
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.CloseAllTabsRequest
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.CloseAndShowUndoMessage
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.CloseTabsRequest
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.DismissAnimatedTileDismissalDialog
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.ShareLink
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.ShareLinks
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.ShowAnimatedTileDismissalDialog
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.ShowUndoBookmarkMessage
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.Command.ShowUndoDeleteTabsMessage
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode
import com.duckduckgo.app.tabs.ui.TabSwitcherViewModel.ViewState.Mode.Selection
import com.duckduckgo.app.tabs.ui.transition.SwitcherOpenPlan
import com.duckduckgo.app.tabs.ui.transition.SwitcherOpenPlayer
import com.duckduckgo.app.tabs.ui.transition.coverPlan
import com.duckduckgo.app.tabs.ui.transition.planFor
import com.duckduckgo.browser.api.ui.BrowserScreens.TabSwitcherScreenNoParams
import com.duckduckgo.browser.api.ui.BrowserScreens.TabSwitcherScreenWithParams
import com.duckduckgo.browser.ui.GridViewColumnCalculator
import com.duckduckgo.browser.ui.tabs.card.TabCardType
import com.duckduckgo.browser.ui.tabs.card.TabCardViewHolder
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.menu.PopupMenu
import com.duckduckgo.common.ui.view.applyRmfCloseButtonStyle
import com.duckduckgo.common.ui.view.button.ButtonType
import com.duckduckgo.common.ui.view.button.ButtonType.DESTRUCTIVE
import com.duckduckgo.common.ui.view.button.ButtonType.GHOST
import com.duckduckgo.common.ui.view.button.ButtonType.GHOST_ALT
import com.duckduckgo.common.ui.view.dialog.DaxAlertDialog
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.hide
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin.TabSwitcher
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.downloads.api.DownloadsScreens.DownloadsScreenNoParams
import com.duckduckgo.duckchat.api.DuckAiChatsMenu
import com.duckduckgo.duckchat.api.DuckChatHistorySource
import com.duckduckgo.duckchat.api.tabswitcher.DuckAiTabGridItemRenderer
import com.duckduckgo.inactivetabs.api.InactiveTabsScreen
import com.duckduckgo.inactivetabs.api.InactiveTabsSettingsScreen
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.getActivityParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlin.math.max
import com.duckduckgo.browser.ui.R as BrowserUiR
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(TabSwitcherScreenNoParams::class, screenName = "tabSwitcher")
@ContributeToActivityStarter(TabSwitcherScreenWithParams::class, screenName = "tabSwitcherWithParams")
class TabSwitcherActivity :
    DuckDuckGoActivity(),
    TabSwitcherListener,
    CoroutineScope {
    override val coroutineContext: CoroutineContext
        get() = SupervisorJob() + dispatchers.main()

    @Inject
    lateinit var dispatchers: DispatcherProvider

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    @Inject
    lateinit var gridViewColumnCalculator: GridViewColumnCalculator

    @Inject
    lateinit var webViewPreviewPersister: WebViewPreviewPersister

    @Inject
    lateinit var faviconManager: FaviconManager

    @Inject
    lateinit var trackerCountAnimator: TrackerCountAnimator

    @Inject
    lateinit var addressDisplayFormatter: com.duckduckgo.browser.ui.urldisplay.AddressDisplayFormatter

    @Inject
    lateinit var duckAiTabGridItemRenderer: DuckAiTabGridItemRenderer

    @Inject
    lateinit var urlDisplayRepository: com.duckduckgo.browser.ui.urldisplay.UrlDisplayRepository

    @Inject
    lateinit var fireDialogProvider: FireDialogProvider

    @Inject
    lateinit var omnibarRepository: OmnibarRepository

    @Inject
    lateinit var currentBrowserMode: BrowserMode

    override val applyFireTheme: Boolean
        get() = currentBrowserMode == BrowserMode.FIRE

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var duckAiChatsMenu: Lazy<DuckAiChatsMenu>

    @Inject
    lateinit var newTabTransitionConfigProvider: NewTabTransitionConfigProvider

    @Inject
    lateinit var pendingNewTabTransitions: PendingNewTabTransitions

    @Inject
    lateinit var pendingSwitcherOpen: PendingSwitcherOpen

    private val viewModel: TabSwitcherViewModel by bindViewModel()

    private val tabsAdapter: TabSwitcherAdapter by lazy {
        TabSwitcherAdapter(
            itemClickListener = this,
            webViewPreviewPersister = webViewPreviewPersister,
            lifecycleOwner = this,
            faviconManager = faviconManager,
            dispatchers = dispatchers,
            trackerCountAnimator = trackerCountAnimator,
            addressDisplayFormatter = addressDisplayFormatter,
            duckAiTabGridItemRenderer = duckAiTabGridItemRenderer,
        )
    }

    private val onScrolledListener =
        object : OnScrollListener() {
            override fun onScrolled(
                recyclerView: RecyclerView,
                dx: Int,
                dy: Int,
            ) {
                super.onScrolled(recyclerView, dx, dy)
                checkTrackerAnimationPanelVisibility()
            }

            override fun onScrollStateChanged(
                recyclerView: RecyclerView,
                newState: Int,
            ) {
                super.onScrollStateChanged(recyclerView, newState)
                // Record the top item so a later grid<->list toggle can restore it
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    captureScrollAnchorPosition()?.let { savedScrollAnchorPosition = it }
                    if (inactiveTabsReveal == InactiveTabsReveal.SMOOTH_SCROLL) recyclerView.postInvalidateOnAnimation()
                } else if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    // User is scrolling, reset the toggle anchor
                    pendingToggleScrollAnchor = null
                    if (inactiveTabsReveal != null) resetInactiveTabsReveal()
                }
            }
        }

    // we need to scroll to show selected tab, but only if it is the first time loading the tabs
    private var firstTimeLoadingTabsList = true
    private var currentLayoutType: LayoutType? = null
    private var savedScrollAnchorPosition = RecyclerView.NO_POSITION
    private var pendingToggleScrollAnchor: Int? = null
    private var inactiveTabsReveal: InactiveTabsReveal? = null
    private var anchorRepinDeadlineMs = 0L

    private val tabsPreDrawListener =
        ViewTreeObserver.OnPreDrawListener {
            val anchor = pendingToggleScrollAnchor
            if (anchor != null) {
                if (SystemClock.uptimeMillis() > anchorRepinDeadlineMs) {
                    pendingToggleScrollAnchor = null
                } else {
                    val layoutManager = tabsRecycler.layoutManager as? LinearLayoutManager
                    val first = layoutManager?.findFirstVisibleItemPosition() ?: RecyclerView.NO_POSITION
                    // Re-pin if the layout drifted the anchor below the top. Tolerance of one
                    // position allows the 2-column grid's row-leader pairing
                    if (first != RecyclerView.NO_POSITION && first < anchor - 1) {
                        layoutManager?.scrollToPositionWithOffset(anchor, 0)
                    }
                }
            }
            revealInactiveTabsBannerWhenLaidOut()
            true
        }

    private var isOnScrolledListenerAttached = false

    private var skipTabPurge: Boolean = false

    private lateinit var tabTouchHelper: TabTouchHelper
    private lateinit var tabsRecycler: RecyclerView
    private lateinit var tabsContainer: FrameLayout
    private lateinit var tabItemDecorator: TabItemDecorator
    private lateinit var toolbar: Toolbar

    private var layoutTypeMenuItem: MenuItem? = null
    private var tabSwitcherAnimationTileRemovalDialog: DaxAlertDialog? = null
    private var isTrackerAnimationPanelVisible = false
    private var browserModeToggle: BrowserModeToggleView? = null

    private var fadingOutForRecreate = false
    private var fadingInAfterRecreate = false
    private var fadeInAnimationStarted = false
    private var switchedModeFromDrag = false

    private var finishingAfterModeSwitch = false

    private val newTabTransition by lazy {
        TabSwitcherNewTabTransition(lifecycleScope, pendingNewTabTransitions) { lifecycleScope.async { window.capturePicture() } }
    }

    private var lastSnackbar: DefaultSnackbar? = null
    private var inactiveTabsUndoSnackbar: DefaultSnackbar? = null

    private val inactiveTabsLauncher = registerForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.getStringArrayListExtra(InactiveTabsScreen.RESULT_CLOSED_TAB_IDS)?.let(viewModel::onInactiveTabsClosed)
            result.data?.getStringExtra(InactiveTabsScreen.RESULT_OPENED_TAB_ID)?.let(viewModel::onInactiveTabOpened)
        }
    }

    private var switcherOpen: SwitcherOpen? = null
    private val switcherOpenTimeout = Runnable { playSwitcherOpen(timedOut = true) }
    private val switcherOpenHandler = Handler(Looper.getMainLooper())
    private var tabContextMenu: PopupMenu? = null

    private val binding: ActivityTabSwitcherBinding by viewBinding()
    private val popupMenu by lazy {
        if (settingsDataStore.omnibarType == OmnibarType.SINGLE_TOP) {
            PopupMenu(layoutInflater, R.layout.popup_tabs_menu)
        } else {
            PopupMenu(layoutInflater, R.layout.popup_tabs_menu_bottom)
        }
    }

    private val snackbarAnchorView by lazy {
        when (settingsDataStore.omnibarType) {
            OmnibarType.SINGLE_BOTTOM -> {
                toolbar
            }

            OmnibarType.SINGLE_TOP -> {
                null
            }
            OmnibarType.SPLIT -> {
                binding.navigationBar
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (switchToRequestedModeIfNeeded(savedInstanceState)) return

        val barStyle = if (isDarkThemeEnabled()) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)

        setContentView(binding.root)

        fadingInAfterRecreate = savedInstanceState?.getBoolean(KEY_FADE_IN_AFTER_RECREATE) == true
        switchedModeFromDrag = savedInstanceState?.getBoolean(KEY_MODE_SWITCH_FROM_DRAG) == true

        tabsAdapter.setAnimationTileCloseClickListener {
            viewModel.onTrackerAnimationInfoPanelClicked()
        }

        binding.fireTabsPromoBanner.firePromoText.text = HtmlCompat.fromHtml(
            getString(R.string.fireTabsPromoTabSwitcherText),
            HtmlCompat.FROM_HTML_MODE_LEGACY,
        )
        binding.fireTabsPromoBanner.firePromoClose.applyRmfCloseButtonStyle()
        binding.fireTabsPromoBanner.firePromoClose.setOnClickListener {
            viewModel.onFireTabsPromoDismissed()
        }

        configureViewReferences()
        setupToolbar(toolbar)
        configureRecycler()
        with(binding.inactiveTabsTip) {
            inactiveTabsShowMe.setOnClickListener { showInactiveTabsBanner() }
            inactiveTabsTipDismiss.setOnClickListener { viewModel.onInactiveTabsTipDismissed() }
        }
        configureNavigationBar()
        configureFireTabsEmptyState()

        configureEdgeToEdgeInsets()
        coverWithSwitcherOpenCapture()

        configureObservers()
        if (savedInstanceState != null) viewModel.onTabSwitcherRecreated()
        observeBrowserModeChanges()
        configureOnBackPressedListener()

        initMenuClickListeners()
    }

    /**
     * When launched via [TabSwitcherScreenWithParams] with a mode different from the active one, switch to that
     * mode and recreate so the activity — and its tab repository — resolve for it. Returns true when a
     * recreation was triggered, so [onCreate] aborts and lets the recreated instance render the requested mode.
     *
     * Applied only on a fresh launch ([savedInstanceState] == null). The params extra persists across
     * recreate(), so re-reading it on every onCreate would re-apply the launch mode and undo any later mode
     * toggle — trapping the user in the launch mode.
     */
    private fun switchToRequestedModeIfNeeded(savedInstanceState: Bundle?): Boolean {
        if (savedInstanceState != null) return false

        val requestedMode = intent.getActivityParams(TabSwitcherScreenWithParams::class.java)?.browserMode ?: return false
        if (requestedMode == currentBrowserMode) return false

        viewModel.onBrowserModeToggled(requestedMode, BrowserModeSwitchSource.PROMOTION)

        // only recreate when it actually switched, otherwise we'd pointlessly recreate into the same mode.
        if (viewModel.currentMode.value != requestedMode) return false

        // Recreate explicitly here (rather than via observeBrowserModeChanges): this runs before that observer
        // is registered, and must recreate before rendering so the launch screen never shows the previous mode.
        recreate()
        return true
    }

    private fun observeBrowserModeChanges() {
        lifecycleScope.launch {
            viewModel.currentMode
                .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
                .collect { mode ->
                    if (mode != currentBrowserMode && !finishingAfterModeSwitch) {
                        recreate()
                    }
                }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (fadingOutForRecreate) {
            outState.putBoolean(KEY_FADE_IN_AFTER_RECREATE, true)
            outState.putBoolean(KEY_MODE_SWITCH_FROM_DRAG, switchedModeFromDrag)
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { newTabTransition.enabled = newTabTransitionConfigProvider.enabledConfig() != null }

        // Bail when onCreate aborted before wiring up views to recreate into the launch-requested mode.
        if (!::tabsRecycler.isInitialized) return

        // Safety net: a recreate()/animation race must never leave the tabs recycler permanently hidden.
        // If we're "fading in" but no fade-in is running and tabs exist, force it back to visible.
        val hasTabs = tabsAdapter.itemCount > 0
        val recyclerNotVisible = tabsRecycler.visibility != View.VISIBLE || tabsRecycler.alpha < 1f
        if (fadingInAfterRecreate && !fadeInAnimationStarted && hasTabs && recyclerNotVisible) {
            fadingInAfterRecreate = false
            tabsRecycler.animate().cancel()
            tabsRecycler.alpha = 1f
            tabsRecycler.show()
            tabsRecycler.itemAnimator = DefaultItemAnimator()
        }
    }

    override fun onPause() {
        if (inactiveTabsReveal != null) resetInactiveTabsReveal()
        super.onPause()
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        applyDisplayCutoutMode(resources.configuration.orientation)

        when (settingsDataStore.omnibarType) {
            OmnibarType.SINGLE_TOP -> {
                edgeToEdgeHandler.applyStatusBarInsets(binding.tabSwitcherToolbarTop.root)
                edgeToEdgeHandler.applyNavigationBarInsets(tabsContainer, drawBehindGestureNav = true)
            }
            OmnibarType.SINGLE_BOTTOM -> {
                edgeToEdgeHandler.applyStatusBarInsets(tabsContainer)
                edgeToEdgeHandler.applyNavigationBarInsets(binding.tabSwitcherToolbarBottom.appBarLayout)
                binding.tabSwitcherToolbarBottom.appBarLayout.setBackgroundColor(
                    getColorFromAttr(com.duckduckgo.mobile.android.R.attr.daxColorToolbar),
                )
            }
            OmnibarType.SPLIT -> {
                edgeToEdgeHandler.applyStatusBarInsets(binding.tabSwitcherToolbarTop.root)
                edgeToEdgeHandler.applyNavigationBarInsets(binding.navigationBar)
            }
        }
    }

    private fun configureNavigationBar() {
        if (omnibarRepository.omnibarType == OmnibarType.SPLIT) {
            binding.navigationBar.browserNavigationBarObserver =
                object : BrowserNavigationBarObserver {
                    override fun onMenuButtonClicked() {
                        showPopupMenu(binding.navigationBar.popupMenuAnchor.id)
                    }

                    override fun onNewTabButtonClicked() {
                        viewModel.onNewTabRequested(newTabRequestId = newTabTransition.onNewTabTap())
                    }

                    override fun onFireButtonClicked() {
                        viewModel.onFireButtonTapped()
                    }
                }
            binding.navigationBar.setViewMode(BrowserNavigationBarView.ViewMode.TabManager)
            binding.navigationBar.show()
        } else {
            binding.navigationBar.gone()
        }
    }

    private fun configureFireTabsEmptyState() {
        binding.fireTabsEmptyState.newFireTabButton.setOnClickListener {
            onNewTabRequested(fromOverflowMenu = false)
        }
    }

    private fun configureViewReferences() {
        tabsRecycler = findViewById(R.id.tabsRecycler)

        when (settingsDataStore.omnibarType) {
            OmnibarType.SINGLE_TOP -> {
                binding.root.removeView(binding.tabSwitcherToolbarBottom.root)
            }
            OmnibarType.SINGLE_BOTTOM -> {
                binding.root.removeView(binding.tabSwitcherToolbarTop.root)
            }
            OmnibarType.SPLIT -> {
                binding.root.removeView(binding.tabSwitcherToolbarBottom.root)
            }
        }

        toolbar = findViewById(R.id.toolbar)

        tabsContainer = findViewById(R.id.tabsContainer)
    }

    private fun configureRecycler() {
        val numberColumns = gridViewColumnCalculator.calculateNumberOfColumns(TAB_GRID_COLUMN_WIDTH_DP, TAB_GRID_MAX_COLUMN_COUNT)

        // the tabs recycler view is initially hidden until we know what type of layout to show
        tabsRecycler.gone()
        tabsRecycler.adapter = tabsAdapter
        tabsRecycler.viewTreeObserver.addOnPreDrawListener(tabsPreDrawListener)

        if (fadingInAfterRecreate) {
            tabsRecycler.alpha = 0f
            // Suppress per-item add animations during the post-recreate diff so the new mode's
            // items don't shimmer in on top of the container fade-in. Restored once fade-in ends.
            tabsRecycler.itemAnimator = null
        }

        tabTouchHelper =
            TabTouchHelper(
                numberGridColumns = numberColumns,
                touchSlop = ViewConfiguration.get(this).scaledTouchSlop,
                onTabSwiped = { position -> this.onTabDeleted(position, true) },
                onInactiveTabsSwiped = viewModel::onCloseInactiveTabs,
                onTabMoved = this::onTabMoved,
                onTabDraggingStarted = this::onTabDraggingStarted,
                onTabLongPressed = this::showTabContextMenu,
                onTabDragged = this::onTabDragged,
                onTabDraggingFinished = this::onTabDraggingFinished,
            )

        val swipeListener = ItemTouchHelper(tabTouchHelper)
        swipeListener.attachToRecyclerView(tabsRecycler)

        tabItemDecorator = TabItemDecorator(context = this)
        tabsRecycler.addItemDecoration(tabItemDecorator)

        tabsRecycler.setHasFixedSize(true)

        handleSelectionModeCancellation()

        viewModel.viewState.value.layoutType?.let {
            applyLayoutType(it)
            tabsRecycler.show()
        }
    }

    private fun handleSelectionModeCancellation() {
        tabsRecycler.addOnItemTouchListener(
            object : RecyclerView.OnItemTouchListener {
                private var lastEventAction: Int? = null

                override fun onInterceptTouchEvent(
                    rv: RecyclerView,
                    e: MotionEvent,
                ): Boolean {
                    if (e.action == MotionEvent.ACTION_DOWN && tabsRecycler.findChildViewUnder(e.x, e.y) == null ||
                        e.action == MotionEvent.ACTION_MOVE
                    ) {
                        lastEventAction = e.action
                    } else if (e.action == MotionEvent.ACTION_UP) {
                        if (lastEventAction == MotionEvent.ACTION_DOWN) {
                            viewModel.onEmptyAreaClicked()
                        }
                        lastEventAction = null
                    }
                    return false
                }

                override fun onTouchEvent(
                    rv: RecyclerView,
                    e: MotionEvent,
                ) {
                    // no-op
                }

                override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
                    // no-op
                }
            },
        )
    }

    private fun configureBrowserModeToggle(viewState: TabSwitcherViewModel.ViewState) {
        if (browserModeToggle != null || !viewState.isBrowserModeToggleVisible) return

        val toggle = BrowserModeToggleView(this).also { browserModeToggle = it }
        toolbar.addView(
            toggle,
            Toolbar.LayoutParams(
                Toolbar.LayoutParams.WRAP_CONTENT,
                Toolbar.LayoutParams.WRAP_CONTENT,
                Gravity.START or Gravity.CENTER_VERTICAL,
            ),
        )
        toggle.setOnModeChangedListener { mode, fromDrag ->
            fadeOutTabsThenRecreate(mode, fromDrag = fromDrag)
        }

        if (fadingInAfterRecreate && !switchedModeFromDrag) {
            val previousMode = when (currentBrowserMode) {
                BrowserMode.FIRE -> BrowserMode.REGULAR
                BrowserMode.REGULAR -> BrowserMode.FIRE
            }
            toggle.setMode(previousMode)
        }
    }

    private fun applyToolbarViewState(state: TabSwitcherViewModel.ViewState) {
        browserModeToggle?.setMode(state.browserMode)
        state.regularTabCount?.let { browserModeToggle?.setRegularTabCount(it) }
        updateToolbarTitle(state.mode, state.tabs.size)
        browserModeToggle?.setFireSegmentHighlighted(state.browserMode == BrowserMode.REGULAR && state.isFireTabsPromoVisible)
        binding.fireTabsPromoBanner.root.isVisible = state.browserMode == BrowserMode.REGULAR && state.isFireTabsPromoVisible
    }

    private fun fadeOutTabsThenRecreate(
        newMode: BrowserMode,
        fromUser: Boolean = true,
        fromDrag: Boolean = false,
    ) {
        if (fadingOutForRecreate) return
        // Ignore user taps while the previous switch is still settling on the recreated activity, so we don't
        // stack recreate()/overlapping fades (which freezes the UI). Programmatic switches are mandatory and bypass.
        if (fromUser && fadingInAfterRecreate) return
        fadingOutForRecreate = true
        switchedModeFromDrag = fromDrag

        // In the Fire tabs empty state the recycler is hidden and empty, so there is nothing to fade out.
        // Just toggle the mode; observeBrowserModeChanges() recreates as a consequence. The recreated
        // activity still fades the new mode's tabs in via the saved fadingInAfterRecreate flag.
        if (tabsRecycler.visibility != View.VISIBLE) {
            viewModel.onBrowserModeToggled(newMode, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE)
            return
        }

        tabsRecycler.animate()
            .alpha(0f)
            .setDuration(MODE_SWITCH_FADE_OUT_MS)
            .withEndAction {
                tabsRecycler.visibility = View.INVISIBLE
                viewModel.onBrowserModeToggled(newMode, BrowserModeSwitchSource.TAB_SWITCHER_TOGGLE)
            }
            .start()
    }

    private fun showFireTabsEmptyState() {
        val emptyState = binding.fireTabsEmptyState.root
        if (emptyState.isVisible) return

        if (tabsRecycler.isVisible && tabsAdapter.itemCount > 0) {
            TransitionManager.beginDelayedTransition(binding.tabsContainer, Fade())
        }
        emptyState.show()
        tabsRecycler.gone()
    }

    private fun updateToolbarTitle(
        mode: Mode,
        tabCount: Int,
    ) {
        val toggle = browserModeToggle
        val showToggle = toggle != null && mode !is Selection

        toggle?.visibility = if (showToggle) View.VISIBLE else View.GONE

        supportActionBar?.title =
            when {
                mode is Selection ->
                    if (mode.selectedTabs.isEmpty()) {
                        getString(R.string.selectTabsMenuItem)
                    } else {
                        getString(R.string.tabSelectionTitle, mode.selectedTabs.size)
                    }
                showToggle -> ""
                else -> resources.getQuantityString(R.plurals.tabSwitcherTitle, tabCount, tabCount)
            }
    }

    private fun checkTrackerAnimationPanelVisibility() {
        val layoutManager = tabsRecycler.layoutManager as? LinearLayoutManager ?: return
        val firstVisible = layoutManager.findFirstVisibleItemPosition()
        val lastVisible = layoutManager.findLastVisibleItemPosition()

        val panelIndex = viewModel.tabSwitcherItems.indexOfFirst { it is TrackersAnimationInfoPanel }
        if (panelIndex == -1) {
            isTrackerAnimationPanelVisible = false
            return
        }

        val isPanelCurrentlyVisible = panelIndex in firstVisible..lastVisible
        if (!isPanelCurrentlyVisible) {
            isTrackerAnimationPanelVisible = false
            return
        }

        val viewHolder = tabsRecycler.findViewHolderForAdapterPosition(panelIndex) ?: return
        val itemView = viewHolder.itemView

        val itemHeight = itemView.height
        val visibleHeight =
            itemHeight - max(0, -itemView.top) -
                max(0, itemView.bottom - tabsRecycler.height)

        val isEnoughVisible = visibleHeight > itemHeight * 0.75

        if (isEnoughVisible && !isTrackerAnimationPanelVisible) {
            viewModel.onTrackerAnimationInfoPanelVisible()
            isTrackerAnimationPanelVisible = true
        } else if (!isEnoughVisible) {
            isTrackerAnimationPanelVisible = false
        }
    }

    private fun configureObservers() {
        lifecycleScope.launch {
            viewModel.viewState.flowWithLifecycle(lifecycle).collectLatest {
                if (it.showFireTabsEmptyState && !fadingOutForRecreate) {
                    showFireTabsEmptyState()

                    // No fade-in runs in the empty state, so settle the post-recreate flags here; otherwise
                    // fadingInAfterRecreate stays true forever and the mode toggle (guarded on it) is stuck disabled.
                    if (fadingInAfterRecreate) {
                        fadingInAfterRecreate = false
                        fadeInAnimationStarted = false
                        tabsRecycler.itemAnimator = DefaultItemAnimator()
                    }
                } else {
                    binding.fireTabsEmptyState.root.gone()

                    it.layoutType?.let(::updateLayoutType)

                    tabsRecycler.invalidateItemDecorations()

                    val shouldTryScroll = it.tabs.isNotEmpty() &&
                        (firstTimeLoadingTabsList || fadingInAfterRecreate)

                    tabsAdapter.updateData(it.tabSwitcherItems) {
                        pendingToggleScrollAnchor?.let { anchor -> scrollPositionToTop(anchor) }

                        val scrolled = shouldTryScroll && scrollToActiveTab(it.tabSwitcherItems)
                        if (scrolled) firstTimeLoadingTabsList = false
                        if (scrolled && switcherOpen != null) whenRecyclerLaidOut { playSwitcherOpen(timedOut = false) }

                        if (fadingInAfterRecreate && !fadeInAnimationStarted && it.tabs.isNotEmpty()) {
                            fadeInAnimationStarted = true
                            tabsRecycler.show()
                            tabsRecycler.animate()
                                .alpha(1f)
                                .setDuration(MODE_SWITCH_FADE_IN_MS)
                                .withEndAction {
                                    fadingInAfterRecreate = false
                                    tabsRecycler.itemAnimator = DefaultItemAnimator()
                                }
                                .start()
                        }
                    }
                }

                configureBrowserModeToggle(it)
                applyToolbarViewState(it)

                tabTouchHelper.mode = it.mode

                invalidateOptionsMenu()
            }
        }

        lifecycleScope.launch {
            urlDisplayRepository.isFullUrlEnabled.flowWithLifecycle(lifecycle).collect {
                tabsAdapter.isFullUrlEnabled = it
            }
        }

        lifecycleScope.launch {
            viewModel.inactiveTabsTipCount.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED).collect { count ->
                val tip = binding.inactiveTabsTip
                if (count == null) {
                    resetInactiveTabsReveal()
                    tip.root.gone()
                    viewModel.onInactiveTabsTipDismissed()
                } else {
                    tip.inactiveTabsTipTitle.text = resources.getQuantityString(R.plurals.inactiveTabsTipTitle, count, count)
                    tip.root.show()
                    tip.root.doOnPreDraw { recordInactiveTabsTipIfVisible() }
                }
            }
        }

        viewModel.command.observe(this) {
            processCommand(it)
        }
    }

    private fun recordInactiveTabsTipIfVisible() {
        if (switcherOpen == null && binding.inactiveTabsTip.root.isShown && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            viewModel.onInactiveTabsTipShown()
        }
    }

    private fun showInactiveTabsBanner() {
        val position = tabsAdapter.inactiveTabsBannerPosition
        if (position == RecyclerView.NO_POSITION || inactiveTabsReveal != null) return

        pendingToggleScrollAnchor = null
        tabsRecycler.stopScroll()
        with(binding.inactiveTabsTip) {
            inactiveTabsShowMe.isEnabled = false
            inactiveTabsTipDismiss.isEnabled = false
        }
        if (ValueAnimator.areAnimatorsEnabled()) {
            inactiveTabsReveal = InactiveTabsReveal.SMOOTH_SCROLL
            tabsRecycler.smoothScrollToPosition(position)
        } else {
            inactiveTabsReveal = InactiveTabsReveal.READY_TO_DISMISS
            scrollPositionToTop(position)
        }
        tabsRecycler.postInvalidateOnAnimation()
    }

    private fun revealInactiveTabsBannerWhenLaidOut() {
        val reveal = inactiveTabsReveal ?: return
        if (reveal == InactiveTabsReveal.FADING_TIP || tabsRecycler.isLayoutRequested) return
        if (tabsRecycler.scrollState != RecyclerView.SCROLL_STATE_IDLE || tabsRecycler.layoutManager?.isSmoothScrolling == true) return

        val banner = visibleInactiveTabsBanner()
        if (banner == null) {
            resetInactiveTabsReveal()
            return
        }
        if (reveal == InactiveTabsReveal.READY_TO_DISMISS) {
            inactiveTabsReveal = null
            binding.inactiveTabsTip.root.gone()
            viewModel.onInactiveTabsTipDismissed()
            return
        }

        inactiveTabsReveal = InactiveTabsReveal.FADING_TIP
        binding.inactiveTabsTip.root.animate()
            .translationY(banner.bottom.toFloat())
            .alpha(0f)
            .setDuration(INACTIVE_TABS_REVEAL_MS)
            .withEndAction {
                inactiveTabsReveal = InactiveTabsReveal.READY_TO_DISMISS
                tabsRecycler.postInvalidateOnAnimation()
            }
            .start()
        ObjectAnimator.ofPropertyValuesHolder(
            banner,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.04f, 0.995f, 1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.04f, 0.995f, 1f),
        ).apply {
            duration = INACTIVE_TABS_REVEAL_MS
            start()
        }
    }

    private fun visibleInactiveTabsBanner(): View? {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || switcherOpen != null || tabsRecycler.alpha == 0f) return null
        val position = tabsAdapter.inactiveTabsBannerPosition
        val holder = tabsRecycler.findViewHolderForAdapterPosition(position) as? InactiveTabsBannerViewHolder ?: return null
        return holder.itemView.takeIf { it.isShown && it.alpha > 0f && it.getGlobalVisibleRect(Rect()) }
    }

    private fun resetInactiveTabsReveal() {
        val wasSmoothScrolling = inactiveTabsReveal == InactiveTabsReveal.SMOOTH_SCROLL
        inactiveTabsReveal = null
        if (wasSmoothScrolling && tabsRecycler.scrollState != RecyclerView.SCROLL_STATE_DRAGGING) tabsRecycler.stopScroll()
        with(binding.inactiveTabsTip) {
            root.animate().cancel()
            root.translationY = 0f
            root.alpha = 1f
            inactiveTabsShowMe.isEnabled = true
            inactiveTabsTipDismiss.isEnabled = true
        }
    }

    private enum class InactiveTabsReveal {
        SMOOTH_SCROLL,
        FADING_TIP,
        READY_TO_DISMISS,
    }

    private fun updateLayoutType(layoutType: LayoutType) {
        if (layoutType == currentLayoutType) {
            attachOnScrolledListener()
            tabsRecycler.show()
            return
        }

        // Preserve the user's scroll position across the grid<->list swap
        if (savedScrollAnchorPosition == RecyclerView.NO_POSITION) {
            savedScrollAnchorPosition = captureScrollAnchorPosition() ?: RecyclerView.NO_POSITION
        }
        val anchorPosition = savedScrollAnchorPosition.takeIf { it != RecyclerView.NO_POSITION }

        resetInactiveTabsReveal()
        tabsRecycler.hide()
        detachOnScrolledListener()

        applyLayoutType(layoutType)

        if (anchorPosition != null) {
            pendingToggleScrollAnchor = anchorPosition
            anchorRepinDeadlineMs = SystemClock.uptimeMillis() + ANCHOR_REPIN_WINDOW_MS
            scrollPositionToTop(anchorPosition)
        } else {
            pendingToggleScrollAnchor = null
            scrollToActiveTab(viewModel.viewState.value.tabSwitcherItems)
        }
        attachOnScrolledListener()

        tabsRecycler.show()
    }

    private fun attachOnScrolledListener() {
        if (isOnScrolledListenerAttached) return

        tabsRecycler.addOnScrollListener(onScrolledListener)
        isOnScrolledListenerAttached = true
    }

    private fun detachOnScrolledListener() {
        if (!isOnScrolledListenerAttached) return

        tabsRecycler.removeOnScrollListener(onScrolledListener)
        isOnScrolledListenerAttached = false
    }

    private fun applyLayoutType(layoutType: LayoutType) {
        when (layoutType) {
            LayoutType.GRID -> {
                val columnCount = gridViewColumnCalculator.calculateNumberOfColumns(TAB_GRID_COLUMN_WIDTH_DP, TAB_GRID_MAX_COLUMN_COUNT)
                tabsRecycler.layoutManager = getGridLayoutManager(columnCount)
            }
            LayoutType.LIST -> {
                tabsRecycler.layoutManager = LinearLayoutManager(this@TabSwitcherActivity)
            }
        }
        tabsAdapter.onLayoutTypeChanged(layoutType)
        tabTouchHelper.onLayoutTypeChanged(layoutType)
        currentLayoutType = layoutType
    }

    private fun getGridLayoutManager(columnCount: Int): GridLayoutManager =
        GridLayoutManager(
            this,
            columnCount,
        ).apply {
            spanSizeLookup =
                object : SpanSizeLookup() {
                    override fun getSpanSize(position: Int): Int =
                        if (tabsAdapter.getTabSwitcherItem(position).let {
                                it is TrackersAnimationInfoPanel || it is InactiveTabsBanner
                            }
                        ) {
                            columnCount
                        } else {
                            1
                        }
                }
        }

    private fun showGridLayoutButton() {
        layoutTypeMenuItem?.let { viewModeMenuItem ->
            viewModeMenuItem.setIcon(com.duckduckgo.mobile.android.R.drawable.ic_view_grid_24)
            viewModeMenuItem.title = getString(R.string.tabSwitcherGridViewMenu)
            viewModeMenuItem.setVisible(true)
        }
    }

    private fun showListLayoutButton() {
        layoutTypeMenuItem?.let { viewModeMenuItem ->
            viewModeMenuItem.setIcon(com.duckduckgo.mobile.android.R.drawable.ic_view_list_24)
            viewModeMenuItem.title = getString(R.string.tabSwitcherListViewMenu)
            viewModeMenuItem.setVisible(true)
        }
    }

    private fun scrollToActiveTab(items: List<TabSwitcherItem>): Boolean {
        val index = items.indexOfFirst {
            (it is NormalTab && it.isActive) || (it is DuckAiTab && it.isActive)
        }
        if (index == -1) return false
        scrollToPosition(index)
        return true
    }

    // Aligns the given item to the top
    private fun scrollPositionToTop(index: Int) {
        val layoutManager = tabsRecycler.layoutManager as? LinearLayoutManager ?: return
        val innerHeight = tabsRecycler.height - tabsRecycler.paddingTop - tabsRecycler.paddingBottom
        if (innerHeight <= 0) {
            tabsRecycler.doOnPreDraw { scrollPositionToTop(index) }
            return
        }
        layoutManager.scrollToPositionWithOffset(index, 0)
    }

    private fun scrollToPosition(index: Int) {
        val layoutManager = tabsRecycler.layoutManager as? LinearLayoutManager ?: return
        val innerHeight = tabsRecycler.height - tabsRecycler.paddingTop - tabsRecycler.paddingBottom
        if (innerHeight <= 0) {
            tabsRecycler.doOnPreDraw { scrollToPosition(index) }
            return
        }
        val rowHeight = tabsRecycler.children.firstOrNull {
            val pos = tabsRecycler.getChildAdapterPosition(it)
            pos != RecyclerView.NO_POSITION && tabsAdapter.getTabSwitcherItem(pos).let { item ->
                item !is TrackersAnimationInfoPanel && item !is InactiveTabsBanner
            }
        }?.height ?: 0
        val centerOffset = (innerHeight - rowHeight) / 2
        val offset = if (rowHeight > 0) {
            val gridLayoutManager = layoutManager as? GridLayoutManager
            val spanCount = gridLayoutManager?.spanCount ?: 1
            val spanSizeLookup = gridLayoutManager?.spanSizeLookup
            val itemCount = tabsRecycler.adapter?.itemCount ?: 0
            val targetRow = spanSizeLookup?.getSpanGroupIndex(index, spanCount) ?: index
            val lastRow = if (itemCount > 0) {
                spanSizeLookup?.getSpanGroupIndex(itemCount - 1, spanCount) ?: (itemCount - 1)
            } else {
                targetRow
            }
            val rowsBelow = lastRow - targetRow
            val pinToBottomOffset = innerHeight - (rowsBelow + 1) * rowHeight - 20.toPx()
            maxOf(centerOffset, pinToBottomOffset)
        } else {
            centerOffset
        }
        layoutManager.scrollToPositionWithOffset(index, offset.coerceAtLeast(0))
    }

    // Returns the first fully visible item to use as the scroll anchor for a grid<->list swap
    private fun captureScrollAnchorPosition(): Int? {
        val layoutManager = tabsRecycler.layoutManager as? LinearLayoutManager ?: return null
        val completelyVisible = layoutManager.findFirstCompletelyVisibleItemPosition()
        if (completelyVisible != RecyclerView.NO_POSITION) return completelyVisible
        return layoutManager.findFirstVisibleItemPosition().takeIf { it != RecyclerView.NO_POSITION }
    }

    private fun processCommand(command: Command) {
        when (command) {
            Close, is Command.CloseAndSelectTab, is CloseAndShowUndoMessage, Command.SwitchToRegularModeAndClose, is Command.CloseToNewTab ->
                endSwitcherOpen()
            else -> Unit
        }
        when (command) {
            Close -> {
                newTabTransition.onClose()
                finishAfterTransition()
            }
            is Command.CloseAndSelectTab -> {
                newTabTransition.onClose()
                setResult(RESULT_OK, Intent().putExtra(EXTRA_KEY_SELECTED_TAB_ID, command.tabId))
                finishAfterTransition()
            }
            is CloseAndShowUndoMessage -> {
                newTabTransition.onClose()
                skipTabPurge = true
                setResult(
                    RESULT_OK,
                    Intent().apply {
                        putStringArrayListExtra(EXTRA_KEY_DELETED_TAB_IDS, ArrayList(command.deletedTabIds))
                    },
                )
                finishAfterTransition()
            }
            is CloseAllTabsRequest -> showCloseAllTabsConfirmation(command.numTabs)
            is ShareLinks -> launchShareMultipleLinkChooser(command.links)
            is ShareLink -> launchShareLinkChooser(command.link, command.title)
            is BookmarkTabsRequest -> showBookmarkTabsConfirmation(command.tabIds)
            is ShowUndoBookmarkMessage -> showBookmarkSnackbarWithUndo(command.numBookmarks)
            is CloseTabsRequest -> showCloseSelectedTabsConfirmation(command.tabIds, command.isClosingOtherTabs)
            is ShowUndoDeleteTabsMessage -> showTabsDeletedSnackbar(command)
            ShowAnimatedTileDismissalDialog -> showAnimatedTileDismissalDialog()
            DismissAnimatedTileDismissalDialog -> tabSwitcherAnimationTileRemovalDialog!!.dismiss()
            Command.ShowFireBottomSheet -> onFireButtonClicked()
            Command.DismissSnackbar -> lastSnackbar?.dismiss()
            Command.SwitchToRegularModeAndClose -> {
                newTabTransition.onClose()
                finishingAfterModeSwitch = true
                viewModel.onBrowserModeToggled(BrowserMode.REGULAR, BrowserModeSwitchSource.TAB_SWITCHER_EXIT)
                finishAfterTransition()
            }
            Command.ShowDuckAiChatsMenu -> showDuckAiChatsMenu()
            Command.ResetInactiveTabsSwipe -> {
                val position = tabsAdapter.inactiveTabsBannerPosition
                if (position != RecyclerView.NO_POSITION) tabsAdapter.notifyItemChanged(position)
            }
            Command.OpenInactiveTabs -> globalActivityStarter.startForResult(this, InactiveTabsScreen, inactiveTabsLauncher)
            Command.OpenInactiveTabsSettings ->
                globalActivityStarter.start(this, InactiveTabsSettingsScreen(InactiveTabsSettingsScreen.Source.BANNER_MENU))
            is Command.CloseToNewTab -> newTabTransition.closeToNewTab(command.requestId, command.tabId, command.motion) { animated ->
                if (animated) finishWithoutAnimation() else finishAfterTransition()
            }
        }
    }

    private fun finishWithoutAnimation() {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            finish()
        } else {
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun showDuckAiChatsMenu() {
        lifecycleScope.launch {
            duckAiChatsMenu.value.show(
                anchorView = findViewById(R.id.duckAIToolbarButton),
                options = DuckAiChatsMenu.Options(
                    chatHistorySource = DuckChatHistorySource.TAB_SWITCHER,
                    menuStyle = DuckAiChatsMenu.ChatsMenuStyle.COMPACT,
                ),
                listener = object : DuckAiChatsMenu.Listener {
                    override fun onNewChatSelected() {
                        viewModel.onDuckAiNewChatSelected(newTabRequestId = newTabTransition.onNewTabTap())
                    }

                    override fun onChatSelected(chatUrl: String) {
                        viewModel.onDuckAiChatSelected(chatUrl, newTabRequestId = newTabTransition.onNewTabTap())
                    }
                },
            )
        }
    }

    private fun showBookmarkSnackbarWithUndo(numBookmarks: Int) {
        val message = resources.getQuantityString(R.plurals.tabSwitcherBookmarkToast, numBookmarks, numBookmarks)
        lastSnackbar = DefaultSnackbar(
            parentView = binding.root,
            message = message,
            anchor = snackbarAnchorView,
            action = getString(R.string.undoSnackbarAction),
            showAction = numBookmarks > 0,
            actionTextColor = getColorFromAttr(CommonR.attr.daxColorAccentBlue),
            onAction = viewModel::undoBookmarkAction,
            onDismiss = viewModel::finishBookmarkAction,
        )
        lastSnackbar?.show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_tab_switcher_activity, menu)

        val popupBinding = PopupTabsMenuBinding.bind(popupMenu.contentView)
        val viewState = viewModel.viewState.value

        val numSelectedTabs = viewModel.viewState.value.numSelectedTabs
        menu.createDynamicInterface(
            numSelectedTabs = numSelectedTabs,
            popupMenu = popupBinding,
            toolbar = toolbar,
            dynamicMenu = viewState.dynamicInterface,
            navigationBar = binding.navigationBar,
        )

        if (viewState.isDuckAiChatsMenuEnabled) {
            menu.findItem(R.id.duckAIToolbarButton).setIcon(CommonR.drawable.ic_chats_24)
            // Creating the menu starts loading recent chats, so the popup opens without waiting on the read.
            duckAiChatsMenu.value
        }

        menu.findItem(R.id.newTabToolbarButton).setTitle(
            when (currentBrowserMode) {
                BrowserMode.FIRE -> R.string.fireTabsNewTabButton
                BrowserMode.REGULAR -> BrowserUiR.string.newTabMenuItem
            },
        )

        return true
    }

    private fun initMenuClickListeners() {
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.gridLayoutMenuItem)) { viewModel.onGridLayoutSelected() }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.listLayoutMenuItem)) { viewModel.onListLayoutSelected() }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.selectAllMenuItem)) { viewModel.onSelectAllTabs() }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.deselectAllMenuItem)) { viewModel.onDeselectAllTabs() }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.shareSelectedLinksMenuItem)) { viewModel.onShareSelectedTabs() }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.bookmarkSelectedTabsMenuItem)) { viewModel.onBookmarkSelectedTabs() }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.selectTabsMenuItem)) { viewModel.onSelectionModeRequested() }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.closeSelectedTabsMenuItem)) {
            viewModel.onCloseSelectedTabsRequested(
                fromOverflowMenu = true,
            )
        }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.closeOtherTabsMenuItem)) { viewModel.onCloseOtherTabsRequested() }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.closeAllTabsMenuItem)) { viewModel.onCloseAllTabsRequested() }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.fireToolbarButton -> viewModel.onFireButtonTapped()
            R.id.popupMenuToolbarButton -> showPopupMenu(item.itemId)
            R.id.newTabToolbarButton -> onNewTabRequested(fromOverflowMenu = false)
            R.id.duckAIToolbarButton -> {
                val chatsMenuEnabled = viewModel.viewState.value.isDuckAiChatsMenuEnabled
                viewModel.onDuckAIButtonClicked(newTabRequestId = newTabTransition.onDuckAiButtonTap(chatsMenuEnabled))
            }
            android.R.id.home -> {
                viewModel.onUpButtonPressed()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun showPopupMenu(itemId: Int) {
        val anchorView = findViewById<View>(itemId)
        popupMenu.show(binding.root, anchorView)
        viewModel.onMenuOpened()
    }

    override fun onMenuOpened(
        featureId: Int,
        menu: Menu,
    ): Boolean {
        if (featureId == FEATURE_SUPPORT_ACTION_BAR) {
            viewModel.onMenuOpened()
        }
        return super.onMenuOpened(featureId, menu)
    }

    private fun onFireButtonClicked() {
        lifecycleScope.launch {
            val dialog = fireDialogProvider.createFireDialog(TabSwitcher)
            dialog.show(supportFragmentManager)
        }
    }

    override fun onNewTabRequested(fromOverflowMenu: Boolean) {
        val newTabRequestId = newTabTransition.onNewTabTap()
        // clear observers early to stop view updates
        removeObservers()

        viewModel.onNewTabRequested(fromOverflowMenu, newTabRequestId)
    }

    override fun onTabSelected(tabId: String) {
        launch { viewModel.onTabSelected(tabId) }
    }

    override fun onTabDeleted(
        position: Int,
        deletedBySwipe: Boolean,
    ) {
        tabsAdapter.getTabSwitcherItem(position)?.let { tab ->
            when (tab) {
                is NormalTab -> {
                    viewModel.onTabCloseInNormalModeRequested(tab, swipeGestureUsed = deletedBySwipe)
                }
                is DuckAiTab -> {
                    viewModel.onTabCloseInNormalModeRequested(tab, swipeGestureUsed = deletedBySwipe)
                }
                is TrackersAnimationInfoPanel, is InactiveTabsBanner -> Unit
                is SelectableTab -> Unit
            }
        }
    }

    override fun onTabMoved(
        from: Int,
        to: Int,
    ) {
        val canSwapFromIndex = viewModel.tabSwitcherItems.indexOfFirst { it is TabSwitcherItem.Tab }.coerceAtLeast(0)
        val tabSwitcherItemCount = viewModel.tabSwitcherItems.size

        val canSwap = from in canSwapFromIndex..<tabSwitcherItemCount && to in canSwapFromIndex..<tabSwitcherItemCount
        if (canSwap) {
            tabsAdapter.onTabMoved(from, to)
            // Adjust indices to account for any leading non-Tab header items (e.g. TrackerAnimationInfoPanel)
            viewModel.onTabMoved(from - canSwapFromIndex, to - canSwapFromIndex)
        }
    }

    override fun onInactiveTabsBannerClicked() = viewModel.onInactiveTabsBannerClicked()

    override fun onInactiveTabsBannerLongClicked(anchor: View, banner: InactiveTabsBanner) {
        tabContextMenu = PopupMenu(
            layoutInflater,
            R.layout.popup_inactive_tabs_banner_menu,
            width = resources.getDimensionPixelSize(R.dimen.inactiveTabsBannerMenuWidth),
        ).apply {
            val menu = PopupInactiveTabsBannerMenuBinding.bind(contentView)
            menu.restoreInactiveTabsMenuItem.setPrimaryText(
                resources.getQuantityString(R.plurals.restoreInactiveTabsMenuItem, banner.count, banner.count),
            )
            menu.closeInactiveTabsMenuItem.setPrimaryText(resources.getQuantityString(R.plurals.closeTabsMenuItem, banner.count, banner.count))
            onMenuItemClicked(menu.restoreInactiveTabsMenuItem) { viewModel.onRestoreInactiveTabs(banner) }
            onMenuItemClicked(menu.closeInactiveTabsMenuItem) { viewModel.onCloseInactiveTabs(banner) }
            onMenuItemClicked(menu.inactiveTabsSettingsMenuItem) { viewModel.onInactiveTabsSettingsClicked() }
            showNextToTab(binding.root, anchor, cornerRadius = resources.getDimension(R.dimen.inactiveTabsBannerCornerRadius))
        }
    }

    private fun onTabDraggingStarted() {
        viewModel.onTabDraggingStarted()
        tabsAdapter.onDraggingStarted()

        // remove the tab selection border while dragging because it doesn't scale well
        while (tabsRecycler.itemDecorationCount > 1) {
            tabsRecycler.removeItemDecorationAt(1)
        }
    }

    private fun onTabDraggingFinished() {
        viewModel.onTabDraggingFinished()
        tabsAdapter.onDraggingFinished()

        tabsRecycler.addItemDecoration(tabItemDecorator)
    }

    private fun showTabContextMenu(viewHolder: RecyclerView.ViewHolder): Boolean {
        val tabId = tabsAdapter.getTabSwitcherItem(viewHolder.bindingAdapterPosition)?.id ?: return false
        val menu = viewModel.tabContextMenu(tabId) ?: return false
        tabContextMenu = PopupMenu(layoutInflater, R.layout.popup_tab_context_menu).apply {
            bindTabContextMenu(menu) { action -> viewModel.onTabContextMenuItemClicked(menu.tabId, action) }
            showNextToTab(binding.root, viewHolder.itemView)
        }
        viewModel.onTabContextMenuShown()
        return true
    }

    private fun onTabDragged() {
        tabContextMenu?.dismiss()
        viewModel.onTabDragged()
    }

    private fun showTabsDeletedSnackbar(offer: ShowUndoDeleteTabsMessage) {
        val tabIds = offer.tabIds
        val retainForRotation = viewModel.isInactiveTabsUndo(offer)
        val snackbar = DefaultSnackbar(
            parentView = binding.root,
            message = resources.getQuantityString(R.plurals.tabSwitcherCloseTabsSnackbar, tabIds.size, tabIds.size),
            anchor = snackbarAnchorView,
            action = getString(R.string.tabClosedUndo),
            showAction = true,
            onAction = {
                launch {
                    if (!retainForRotation || viewModel.isInactiveTabsUndo(offer)) viewModel.onUndoDeleteTabs(tabIds)
                }
            },
            onDismiss = {
                launch {
                    if (!retainForRotation || (!isChangingConfigurations && !isDestroyed && viewModel.isInactiveTabsUndo(offer))) {
                        viewModel.onUndoDeleteSnackbarDismissed(tabIds)
                    }
                }
            },
        )
        inactiveTabsUndoSnackbar = snackbar.takeIf { retainForRotation }
        lastSnackbar = snackbar
        snackbar.show()
    }

    private fun launchShareLinkChooser(
        url: String,
        title: String,
    ) {
        val intent =
            Intent(Intent.ACTION_SEND).also {
                it.type = "text/plain"
                it.putExtra(Intent.EXTRA_TEXT, url)
                it.putExtra(Intent.EXTRA_SUBJECT, title)
                it.putExtra(Intent.EXTRA_TITLE, title)
            }
        try {
            startActivity(Intent.createChooser(intent, null))
        } catch (e: ActivityNotFoundException) {
            logcat(WARN) { "Activity not found: ${e.asLog()}" }
        }
    }

    private fun launchShareMultipleLinkChooser(urls: List<String>) {
        val title = getString(R.string.shareMultipleLinksTitle, urls.size)
        val intent =
            Intent(Intent.ACTION_SEND).also {
                it.type = "text/plain"
                it.putExtra(Intent.EXTRA_TEXT, urls.mapIndexed { index, url -> "${index + 1}. $url" }.joinToString("\n"))
                it.putExtra(Intent.EXTRA_SUBJECT, title)
                it.putExtra(Intent.EXTRA_TITLE, title)
            }
        try {
            startActivity(Intent.createChooser(intent, null))
        } catch (e: ActivityNotFoundException) {
            logcat(WARN) { "Activity not found: ${e.asLog()}" }
        }
    }

    private fun closeAllTabs() {
        viewModel.onCloseAllTabsRequested()
    }

    private fun showDownloads() {
        globalActivityStarter.start(this, DownloadsScreenNoParams)
        viewModel.onDownloadsMenuPressed()
    }

    private fun showSettings() {
        startActivity(SettingsActivity.intent(this))
        viewModel.onSettingsMenuPressed()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) endSwitcherOpen()
        return super.dispatchTouchEvent(event)
    }

    override fun onStop() {
        endSwitcherOpen()
        super.onStop()
    }

    private fun coverWithSwitcherOpenCapture() {
        val motion = lifecycleScope.async { newTabTransitionConfigProvider.switcherOpenMotion() }
        lifecycleScope.launch { tabsAdapter.crossfadeFirstPreview = motion.await() == null }
        val capture = pendingSwitcherOpen.consume() ?: return
        val windowSize = windowSize()
        if (!coverPlan(capture, windowSize.x, windowSize.y)) return

        val content = findViewById<FrameLayout>(android.R.id.content)
        val overlays = List(2) {
            ImageView(this).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
                .also { content.addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)) }
        }
        val player = SwitcherOpenPlayer(backdrop = overlays[0], page = overlays[1])
        player.cover(capture)
        switcherOpenReveal().forEach { it.alpha = 0f }
        if (capture.cardPreview != null) {
            val cornerRadius = resources.getDimension(CommonR.dimen.smallShapeCornerRadius)
            tabsAdapter.showPreviewFromMemory(capture.tabId) { width, height ->
                cardPreviewFitted(capture.window, capture.page, width, height, cornerRadius)
            }
        }
        tabsAdapter.setPreviewHidden(capture.tabId, hidden = true)
        switcherOpen = SwitcherOpen(capture, player, overlays, motion)
        switcherOpenHandler.postDelayed(switcherOpenTimeout, SWITCHER_OPEN_CARD_TIMEOUT_MS)
    }

    private fun playSwitcherOpen(timedOut: Boolean) {
        val open = switcherOpen?.takeIf { !it.playing } ?: return
        open.playing = true
        switcherOpenHandler.removeCallbacks(switcherOpenTimeout)
        lifecycleScope.launch {
            val motion = open.motion.await()
            if (switcherOpen !== open) return@launch
            if (motion == null) {
                endSwitcherOpen()
                return@launch
            }
            val tabId = open.capture.tabId
            val plan = planFor(
                capture = open.capture,
                activeTabId = activeTabId(),
                isGrid = currentLayoutType == LayoutType.GRID,
                activeCard = activeCardPreviewRect(tabId),
                recyclerVisible = Rect().also { tabsRecycler.getGlobalVisibleRect(it) },
                timedOut = timedOut,
            )
            when (plan) {
                is SwitcherOpenPlan.Zoom -> open.player.zoom(
                    target = plan.target,
                    clip = plan.clip,
                    cornerRadius = resources.getDimension(CommonR.dimen.smallShapeCornerRadius),
                    reveal = switcherOpenReveal(),
                    motion = motion,
                    onEnd = ::endSwitcherOpen,
                )
                SwitcherOpenPlan.Fade -> open.player.fade(switcherOpenReveal(), motion, onEnd = ::endSwitcherOpen)
                SwitcherOpenPlan.None -> endSwitcherOpen()
            }
        }
    }

    private fun endSwitcherOpen() {
        val open = switcherOpen ?: return
        switcherOpen = null
        switcherOpenHandler.removeCallbacks(switcherOpenTimeout)
        open.player.finish()
        switcherOpenReveal().forEach { it.alpha = 1f }
        tabsAdapter.setPreviewHidden(open.capture.tabId, hidden = false)
        tabsAdapter.releasePreviewSource()
        open.overlays.forEach { (it.parent as? FrameLayout)?.removeView(it) }
        recordInactiveTabsTipIfVisible()
    }

    private fun whenRecyclerLaidOut(action: () -> Unit) {
        tabsRecycler.doOnPreDraw { if (tabsRecycler.isLayoutRequested) whenRecyclerLaidOut(action) else action() }
    }

    private fun switcherOpenReveal(): List<View> = listOf(
        binding.tabSwitcherToolbarTop.root,
        binding.tabSwitcherToolbarBottom.root,
        tabsContainer,
        binding.fireTabsPromoBanner.root,
        binding.navigationBar,
    )

    private fun activeTabId(): String? = viewModel.viewState.value.tabSwitcherItems
        .firstOrNull { (it is NormalTab && it.isActive) || (it is DuckAiTab && it.isActive) }
        ?.id

    private fun activeCardPreviewRect(tabId: String): Rect? {
        val position = tabsAdapter.getAdapterPositionForTab(tabId).takeIf { it != RecyclerView.NO_POSITION } ?: return null
        val holder = tabsRecycler.findViewHolderForAdapterPosition(position) as? TabCardViewHolder
        val preview = holder?.takeIf { it.type == TabCardType.GRID }?.tabPreview ?: return null
        val location = IntArray(2).also { preview.getLocationInWindow(it) }
        return Rect(location[0], location[1], location[0] + preview.width, location[1] + preview.height)
    }

    private fun windowSize(): Point =
        if (Build.VERSION.SDK_INT >= 30) {
            windowManager.currentWindowMetrics.bounds.let { Point(it.width(), it.height()) }
        } else {
            @Suppress("DEPRECATION")
            Point().also { windowManager.defaultDisplay.getRealSize(it) }
        }

    private class SwitcherOpen(
        val capture: SwitcherOpenCapture,
        val player: SwitcherOpenPlayer,
        val overlays: List<ImageView>,
        val motion: Deferred<SwitcherOpenMotion?>,
    ) {
        var playing = false
    }

    override fun finish() {
        removeObservers()
        super.finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        removeObservers()
        tabContextMenu?.dismiss()
        if (::tabsRecycler.isInitialized) {
            inactiveTabsReveal = null
            binding.inactiveTabsTip.root.animate().cancel()
        }
        if (isChangingConfigurations) inactiveTabsUndoSnackbar?.dismiss()

        // we don't want to purge during device rotation
        if (isFinishing) {
            launch {
                if (!skipTabPurge) {
                    viewModel.purgeDeletableTabs()
                }
            }
        }
    }

    private fun removeObservers() {
        viewModel.tabSwitcherItemsLiveData.removeObservers(this)
    }

    private fun showCloseAllTabsConfirmation(numTabs: Int) {
        val title = resources.getQuantityString(R.plurals.tabSwitcherCloseAllTabsDialogTitle, numTabs, numTabs)
        val message = resources.getQuantityString(R.plurals.tabSwitcherCloseAllTabsDialogDescription, numTabs, numTabs)
        val closeTabButton = resources.getQuantityString(R.plurals.closeTabsConfirmationDialogCloseTabs, numTabs, numTabs)
        TextAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(closeTabButton, DESTRUCTIVE)
            .setNegativeButton(R.string.closeAppTabsConfirmationDialogCancel, GHOST_ALT)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onCloseAllTabsConfirmed()
                    }
                },
            ).show()
    }

    private fun showCloseSelectedTabsConfirmation(
        tabIds: List<String>,
        isClosingOtherTabs: Boolean,
    ) {
        val numTabs = tabIds.size
        val title =
            if (isClosingOtherTabs) {
                resources.getQuantityString(R.plurals.tabSwitcherCloseOtherTabsDialogTitle, numTabs, numTabs)
            } else {
                resources.getQuantityString(R.plurals.tabSwitcherCloseTabsDialogTitle, numTabs, numTabs)
            }
        val description = resources.getQuantityString(R.plurals.tabSwitcherCloseTabsDialogDescription, numTabs, numTabs)
        val closeTabButton = resources.getQuantityString(R.plurals.closeTabsConfirmationDialogCloseTabs, numTabs, numTabs)
        TextAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(description)
            .setPositiveButton(closeTabButton, DESTRUCTIVE)
            .setNegativeButton(R.string.closeAppTabsConfirmationDialogCancel, GHOST_ALT)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onCloseTabsConfirmed(tabIds)
                    }
                },
            ).show()
    }

    private fun showCloseAllTabsConfirmation() {
        TextAlertDialogBuilder(this)
            .setTitle(R.string.closeAppTabsConfirmationDialogTitle)
            .setMessage(R.string.closeAppTabsConfirmationDialogDescription)
            .setPositiveButton(R.string.closeAppTabsConfirmationDialogClose, DESTRUCTIVE)
            .setNegativeButton(R.string.closeAppTabsConfirmationDialogCancel, GHOST_ALT)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onCloseAllTabsConfirmed()
                    }
                },
            ).show()
    }

    private fun showBookmarkTabsConfirmation(tabIds: List<String>) {
        val numTabs = tabIds.size
        val title = resources.getQuantityString(R.plurals.tabSwitcherBookmarkDialogTitle, numTabs, numTabs)
        TextAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(R.string.tabSwitcherBookmarkDialogDescription)
            .setPositiveButton(R.string.tabSwitcherBookmarkDialogPositiveButton, ButtonType.PRIMARY)
            .setNegativeButton(R.string.cancel, GHOST_ALT)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onBookmarkTabsConfirmed(tabIds)
                    }
                },
            ).show()
    }

    private fun showAnimatedTileDismissalDialog() {
        tabSwitcherAnimationTileRemovalDialog =
            TextAlertDialogBuilder(this)
                .setTitle(R.string.tabSwitcherAnimationTileRemovalDialogTitle)
                .setMessage(R.string.tabSwitcherAnimationTileRemovalDialogBody)
                .setPositiveButton(R.string.tabSwitcherAnimationTileRemovalDialogPositiveButton)
                .setNegativeButton(R.string.tabSwitcherAnimationTileRemovalDialogNegativeButton, GHOST)
                .setCancellable(true)
                .addEventListener(
                    object : TextAlertDialogBuilder.EventListener() {
                        override fun onNegativeButtonClicked() {
                            viewModel.onTrackerAnimationTileNegativeButtonClicked()
                        }

                        override fun onPositiveButtonClicked() {
                            viewModel.onTrackerAnimationTilePositiveButtonClicked()
                        }
                    },
                ).build()
                .also { dialog ->
                    dialog.show()
                }
    }

    private fun configureOnBackPressedListener() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    endSwitcherOpen()
                    viewModel.onBackButtonPressed()
                }
            },
        )
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, TabSwitcherActivity::class.java)

        const val EXTRA_KEY_DELETED_TAB_IDS = "deletedTabIds"
        const val EXTRA_KEY_SELECTED_TAB_ID = "selectedTabId"
        const val EXTRA_KEY_DUCK_AI_URL = "duckAIUrl"

        private const val TAB_GRID_COLUMN_WIDTH_DP = 180
        private const val TAB_GRID_MAX_COLUMN_COUNT = 4
        private const val MODE_SWITCH_FADE_OUT_MS = 180L
        private const val MODE_SWITCH_FADE_IN_MS = 220L
        private const val INACTIVE_TABS_REVEAL_MS = 350L
        private const val SWITCHER_OPEN_CARD_TIMEOUT_MS = 500L

        private const val ANCHOR_REPIN_WINDOW_MS = 1000L
        private const val KEY_FADE_IN_AFTER_RECREATE = "fadeInAfterModeSwitchRecreate"
        private const val KEY_MODE_SWITCH_FROM_DRAG = "modeSwitchFromDrag"
    }
}
