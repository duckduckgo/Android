/*
 * Copyright (c) 2017 DuckDuckGo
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

@file:SuppressLint("NoImplImportsInAppModule")

package com.duckduckgo.app.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.Intent.EXTRA_TEXT
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.View.IMPORTANT_FOR_AUTOFILL_YES
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.postDelayed
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.Lifecycle.State.STARTED
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.widget.MarginPageTransformer
import androidx.viewpager2.widget.ViewPager2
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebViewFeature
import com.duckduckgo.app.browser.BrowserViewModel.Command
import com.duckduckgo.app.browser.databinding.ActivityBrowserBinding
import com.duckduckgo.app.browser.databinding.IncludeOmnibarToolbarMockupBinding
import com.duckduckgo.app.browser.databinding.IncludeOmnibarToolbarMockupBottomBinding
import com.duckduckgo.app.browser.defaultbrowsing.prompts.ui.DefaultBrowserBottomSheetDialog
import com.duckduckgo.app.browser.defaultbrowsing.prompts.ui.DefaultBrowserBottomSheetDialog.EventListener
import com.duckduckgo.app.browser.mode.AppShortcutDuckAi
import com.duckduckgo.app.browser.mode.BrowserLaunchSource
import com.duckduckgo.app.browser.mode.DuckAiPinShortcut
import com.duckduckgo.app.browser.mode.DuckAiWidget
import com.duckduckgo.app.browser.mode.InAppNavigation
import com.duckduckgo.app.browser.mode.SearchWidgetDuckAi
import com.duckduckgo.app.browser.nativeinput.NativeInputLaunch
import com.duckduckgo.app.browser.omnibar.OmnibarEntryConverter
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.browser.omnibar.applyAddressBarRebrandRadius
import com.duckduckgo.app.browser.shortcut.ShortcutBuilder
import com.duckduckgo.app.browser.state.IdleReturnLandingGate
import com.duckduckgo.app.browser.state.ModeSwitchRecreateSignal
import com.duckduckgo.app.browser.tabs.TabManager
import com.duckduckgo.app.browser.tabs.TabManager.TabModel
import com.duckduckgo.app.browser.tabs.TabReuseDistanceReporter
import com.duckduckgo.app.browser.tabs.adapter.TabPagerAdapter
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionConfig
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionConfigProvider
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionCoordinator
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionPlayer
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionState
import com.duckduckgo.app.browser.tabs.transition.PendingNewTabTransition
import com.duckduckgo.app.browser.tabs.transition.PendingNewTabTransitions
import com.duckduckgo.app.browser.tabs.transition.TabPagerSwipeGate
import com.duckduckgo.app.browser.tabs.transition.capturePicture
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.fire.DataClearer
import com.duckduckgo.app.fire.DataClearerForegroundAppRestartPixel
import com.duckduckgo.app.global.ApplicationClearDataState
import com.duckduckgo.app.global.intentText
import com.duckduckgo.app.global.rating.PromptCount
import com.duckduckgo.app.global.sanitize
import com.duckduckgo.app.global.view.ORIGIN_CHAT_AUTOCOMPLETE
import com.duckduckgo.app.global.view.ORIGIN_DUCK_AI_CONTEXTUAL_CHAT
import com.duckduckgo.app.global.view.ORIGIN_HATCH
import com.duckduckgo.app.global.view.renderIfChanged
import com.duckduckgo.app.onboarding.orchestrator.NewUserBrowserOnboardingViewModel
import com.duckduckgo.app.onboarding.ui.OnboardingActivity
import com.duckduckgo.app.onboarding.ui.page.DefaultBrowserPage
import com.duckduckgo.app.permissions.PermissionsScreenNoParams
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.pixels.AppPixelName.FIRE_DIALOG_CANCEL
import com.duckduckgo.app.pixels.AppReturnPixelSender
import com.duckduckgo.app.pixels.BrowserModeSwitchSource
import com.duckduckgo.app.pixels.LaunchSourceValues
import com.duckduckgo.app.pixels.toPixelLaunchSourceValue
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.ui.DefaultSnackbar
import com.duckduckgo.app.tabs.ui.TabSwitcherActivity
import com.duckduckgo.autofill.api.emailprotection.EmailProtectionLinkVerifier
import com.duckduckgo.browser.api.ui.BrowserScreens.BookmarksScreenNoParams
import com.duckduckgo.browser.api.ui.BrowserScreens.BrowserScreenNoParams
import com.duckduckgo.browser.api.ui.BrowserScreens.SettingsScreenNoParams
import com.duckduckgo.browser.api.ui.BrowserScreens.TabSwitcherScreenWithParams
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.tabs.SwipingTabsFeatureProvider
import com.duckduckgo.common.ui.view.addBottomShadow
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.isFullScreen
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.common.utils.playstore.PlayStoreUtils
import com.duckduckgo.dataclearing.api.fire.FireDialog
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin.Browser
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin.DuckAiContextualChat
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.downloads.api.DownloadsScreens.DownloadsScreenNoParams
import com.duckduckgo.duckchat.api.DuckAiEntryCallback
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.DuckChatHistoryParams
import com.duckduckgo.duckchat.api.DuckChatHistorySource
import com.duckduckgo.duckchat.api.InputMode
import com.duckduckgo.duckchat.api.viewmodel.DuckChatSharedViewModel
import com.duckduckgo.feedback.api.FeedbackScreenNoParams
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.getActivityParams
import com.duckduckgo.savedsites.impl.bookmarks.BookmarksActivity.Companion.SAVED_SITE_URL_EXTRA
import com.duckduckgo.site.permissions.impl.feature.SitePermissionsDialogRedesignFeature
import com.duckduckgo.site.permissions.impl.ui.SitePermissionScreenNoParams
import com.duckduckgo.sync.api.SyncActivityFromSetupUrl
import com.duckduckgo.sync.api.setup.SyncUrlIdentifier
import dev.zacsweers.metro.HasMemberInjections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.LogPriority.INFO
import logcat.LogPriority.VERBOSE
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

private fun BrowserLaunchSource.toDuckChatEntryPoint(): DuckChatEntryPoint? = when (this) {
    AppShortcutDuckAi, DuckAiPinShortcut -> DuckChatEntryPoint.ICON_SHORTCUT
    SearchWidgetDuckAi -> DuckChatEntryPoint.WIDGET_QUICK_ACTIONS
    DuckAiWidget -> DuckChatEntryPoint.WIDGET_DUCK_AI
    else -> null
}

// open class so that we can test BrowserApplicationStateInfo
@HasMemberInjections
@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(BrowserScreenNoParams::class)
open class BrowserActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    @Inject
    lateinit var androidBrowserConfigFeature: AndroidBrowserConfigFeature

    @Inject
    lateinit var dataClearer: DataClearer

    @Inject
    lateinit var pixel: Pixel

    @Inject
    lateinit var playStoreUtils: PlayStoreUtils

    @Inject
    lateinit var dataClearerForegroundAppRestartPixel: DataClearerForegroundAppRestartPixel

    @Inject
    lateinit var appReturnPixelSender: AppReturnPixelSender

    @Inject
    lateinit var serviceWorkerClientCompat: ServiceWorkerClientCompat

    @Inject
    lateinit var emailProtectionLinkVerifier: EmailProtectionLinkVerifier

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var sitePermissionsDialogRedesignFeature: SitePermissionsDialogRedesignFeature

    @Inject
    @AppCoroutineScope
    lateinit var appCoroutineScope: CoroutineScope

    @Inject lateinit var duckAiEntryCallback: Lazy<DuckAiEntryCallback>

    @Inject lateinit var dispatcherProvider: DispatcherProvider

    @Inject lateinit var modeSwitchRecreateSignal: ModeSwitchRecreateSignal

    @Inject lateinit var idleReturnLandingGate: IdleReturnLandingGate

    @Inject
    lateinit var swipingTabsFeature: SwipingTabsFeatureProvider

    @Inject
    lateinit var tabManager: TabManager

    @Inject
    lateinit var tabReuseDistanceReporter: TabReuseDistanceReporter

    @Inject
    lateinit var duckChat: DuckChat

    @Inject
    lateinit var duckAiFeatureState: DuckAiFeatureState

    @Inject
    lateinit var syncUrlIdentifier: SyncUrlIdentifier

    @Inject
    lateinit var omnibarEntryConverter: OmnibarEntryConverter

    @Inject
    lateinit var fireDialogProvider: FireDialogProvider

    @Inject
    lateinit var currentBrowserMode: BrowserMode

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var newTabTransitionConfigProvider: NewTabTransitionConfigProvider

    @Inject
    lateinit var pendingNewTabTransitions: PendingNewTabTransitions

    @Inject
    lateinit var newTabTransitionState: NewTabTransitionState

    override val applyFireTheme: Boolean
        get() = currentBrowserMode == BrowserMode.FIRE

    private val lastActiveTabs = TabList()

    private var currentTabRef: BrowserTabFragment? = null
    private var releaseFirstFrameHold: (() -> Unit)? = null
    private var launchIntentOpensTab = false
    private var intentLanding: IntentLanding? = null
    private var intentLandingId = 0
    private var currentTab: BrowserTabFragment?
        get() {
            return if (swipingTabsFeature.isEnabled) {
                val selectedTabId = tabManager.getSelectedTabId()
                supportFragmentManager.fragments
                    .filterIsInstance<BrowserTabFragment>()
                    .firstOrNull { it.tabId == selectedTabId }
            } else {
                currentTabRef
            }
        }
        set(value) {
            currentTabRef = value
        }

    private val viewModel: BrowserViewModel by bindViewModel()
    private val onboardingHostViewModel: NewUserBrowserOnboardingViewModel by bindViewModel()
    private val duckChatViewModel: DuckChatSharedViewModel by viewModels()

    private var instanceStateBundles: CombinedInstanceState? = null

    /**
     * The launch source extra from a genuinely new [Intent] delivery (fresh launch or [onNewIntent]),
     * consumed by the next [onResume]. Not read off [getIntent] directly, since after process death the
     * system replays the original Intent extras on recreation and a mutated (extra-removed) copy is never
     * persisted for that replay.
     */
    private var pendingLaunchSource: String? = null

    /**
     * Holds an [Intent] that arrived in [onNewIntent] while [dataClearer] was still clearing,
     * deferred until it finishes. Read once by [BrowserStateRenderer.showWebContent] and cleared.
     */
    private var lastIntent: Intent? = null

    /**
     * Holds an action deferred across a browser-mode switch. Switching mode recreates the activity
     * (see [observeBrowserModeChanges]), which cancels [lifecycleScope], so the action is stashed
     * here, carried across the recreate via [onSaveInstanceState], and replayed on the recreated,
     * target-mode instance by [BrowserStateRenderer.showWebContent]. See [switchModeThen].
     */
    private var pendingModeSwitch: PendingModeSwitch? = null

    // we don't store isExternal in the tab model, as it's only meant for the first time the tab is loaded.
    private val externalLaunchTabIds = mutableSetOf<String>()

    // Only meaningful for the tab the external intent created, so it is not persisted in the tab model.
    private val launchingAppPackages = mutableMapOf<String, String>()

    private val pendingInputModeTargets = mutableMapOf<String, InputMode>()

    private val pendingNativeInputLaunches = mutableMapOf<String, NativeInputLaunch>()

    private lateinit var renderer: BrowserStateRenderer

    private val binding: ActivityBrowserBinding by viewBinding()

    private val tabPager: ViewPager2 by lazy {
        binding.tabPager
    }

    private val tabPagerAdapter by lazy {
        TabPagerAdapter(this, tabReuseDistanceReporter)
    }

    private val tabPagerSwipeGate by lazy {
        TabPagerSwipeGate(tabPager)
    }

    private val newTabTransitionCoordinator by lazy {
        NewTabTransitionCoordinator(
            NewTabTransitionPlayer(binding.newTabTransitionCover, newTabTransitionState),
            pendingNewTabTransitions,
            newTabTransitionState,
        ) { running -> tabPagerSwipeGate.pausedByTransition = running }
    }

    private var newTabTransitionConfig: NewTabTransitionConfig? = null

    private lateinit var omnibarToolbarMockupBinding: IncludeOmnibarToolbarMockupBinding
    private lateinit var omnibarToolbarMockupBottomBinding: IncludeOmnibarToolbarMockupBottomBinding

    private var openMessageInNewTabJob: Job? = null

    private val onTabPageChangeListener =
        object : ViewPager2.OnPageChangeCallback() {
            private val TOUCH_DELAY_MS = 200L
            private var wasSwipingStarted = false

            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                if (wasSwipingStarted) {
                    wasSwipingStarted = false

                    onTabPageSwiped(position)
                    enableWebViewScrolling()
                }
            }

            private fun enableWebViewScrolling() {
                // ViewPager2 requires an artificial tap to disable intercepting touch events and enable nested scrolling
                val time = SystemClock.uptimeMillis()
                val motionEvent = MotionEvent.obtain(time, time + 1, MotionEvent.ACTION_DOWN, 0f, 0f, 0)

                tabPager.postDelayed(TOUCH_DELAY_MS) {
                    tabPager.dispatchTouchEvent(motionEvent)
                }
            }

            override fun onPageScrollStateChanged(state: Int) {
                super.onPageScrollStateChanged(state)
                if (state == ViewPager2.SCROLL_STATE_DRAGGING) {
                    wasSwipingStarted = true
                }
            }
        }

    @VisibleForTesting
    var destroyedByBackPress: Boolean = false

    var isDataClearingInProgress: Boolean = false
    var isDuckChatVisible: Boolean = false

    // One-shot carried from an "open Duck.ai for image generation" launch. The Duck.ai tab this
    // launch creates doesn't exist yet, so the flag is held here and consumed by that tab's fragment
    // the first time it shows the native input (see BrowserTabFragment.consumeDuckAiForceImageGeneration).
    private var pendingDuckChatForceImageGeneration: Boolean = false

    // Same one-shot as above, for a launch that starts the new chat on a chosen model.
    private var pendingDuckChatOverrideModelId: String? = null

    private val startBookmarksActivityForResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
            if (result.resultCode == RESULT_OK) {
                result.data?.getStringExtra(SAVED_SITE_URL_EXTRA)?.let {
                    viewModel.onBookmarksActivityResult(it)
                }
            }
        }

    private val startDefaultBrowserSystemDialogForResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
            if (result.resultCode == RESULT_OK) {
                viewModel.onSystemDefaultBrowserDialogSuccess()
            } else {
                viewModel.onSystemDefaultBrowserDialogCanceled()
            }
        }

    private val startDefaultAppsSystemActivityForResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            viewModel.onSystemDefaultAppsActivityClosed()
        }

    private var setAsDefaultBrowserDialog: DefaultBrowserBottomSheetDialog? = null

    private val displayedTabId: String?
        get() = if (swipingTabsFeature.isEnabled) {
            tabPagerAdapter.getTabIdAtPosition(tabPager.currentItem)
        } else {
            currentTabRef?.takeIf { it.isAdded && !it.isHidden }?.tabId
        }

    @SuppressLint("MissingSuperCall")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.injectDependencies()

        val savedMode = savedInstanceState?.getString(KEY_SAVED_BROWSER_MODE)
        val modeChangedSinceSave = savedMode != null && savedMode != currentBrowserMode.name
        if (modeChangedSinceSave) {
            savedInstanceState?.remove(KEY_TAB_PAGER_STATE)
        }

        intent?.sanitize()
        if (savedInstanceState == null && intent != null && !intent.launchedFromRecents) {
            trackDuckAiLaunchIntent(intent)
            launchIntentOpensTab = intent.opensTab()
        }
        logcat(INFO) { "onCreate called. freshAppLaunch: ${dataClearer.isFreshAppLaunch}, savedInstanceState: $savedInstanceState" }
        if (savedInstanceState == null) {
            pendingLaunchSource = intent?.launchSourcePixelValue()
        }
        dataClearerForegroundAppRestartPixel.registerIntent(intent)
        renderer = BrowserStateRenderer()
        val newInstanceState = if (dataClearer.isFreshAppLaunch) null else savedInstanceState
        instanceStateBundles = CombinedInstanceState(originalInstanceState = savedInstanceState, newInstanceState = newInstanceState)
        pendingModeSwitch = newInstanceState?.getBundle(KEY_PENDING_MODE_SWITCH)?.toPendingModeSwitch()

        super.onCreate(savedInstanceState = newInstanceState, injectDependencies = false)

        if (modeChangedSinceSave) {
            // remove restored VM and fragments
            viewModelStore.clear()
            removeStaleTabFragments()
        }

        bindMockupToolbars()

        configureEdgeToEdge()

        setContentView(binding.root)

        initializeTabs(savedInstanceState)

        setupFireDialogListener()

        viewModel.viewState
            .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
            .onEach { renderer.renderBrowserViewState(it) }
            .launchIn(lifecycleScope)

        observeDuckChatSharedCommands()
        observeOnboardingHost()
        observeBrowserModeChanges()

        viewModel.awaitClearDataFinishedNotification()
        if (savedInstanceState == null && !intent.launchedFromRecents && dataClearer.dataClearerState.value != ApplicationClearDataState.FINISHED) {
            deferForRestart(intent)
        }
        initializeServiceWorker()

        intent?.getStringExtra(LAUNCH_FROM_NOTIFICATION_PIXEL_NAME)?.let {
            viewModel.onLaunchedFromNotification(it)
        }
        configureOnBackPressedListener()
        checkForLanscapeOrientation()

        if (savedInstanceState == null) {
            val deletedTabCount = intent?.getIntExtra(DELETED_TAB_COUNT_EXTRA, 0) ?: 0
            if (deletedTabCount > 0) {
                val message = resources.getQuantityString(
                    R.plurals.tabsClearedSnackbarMessage,
                    deletedTabCount,
                    deletedTabCount,
                )
                showSnackbar(message)
                intent?.removeExtra(DELETED_TAB_COUNT_EXTRA)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SAVED_BROWSER_MODE, currentBrowserMode.name)
        if (swipingTabsFeature.isEnabled) {
            outState.putParcelable(KEY_TAB_PAGER_STATE, tabPagerAdapter.saveState())
        }
        pendingModeSwitch?.let { outState.putBundle(KEY_PENDING_MODE_SWITCH, it.toBundle()) }
    }

    private suspend fun configureFlowCollectors() {
        repeatOnLifecycle(STARTED) {
            launch {
                viewModel.tabsFlow.collectLatest {
                    tabManager.onTabsChanged(it)
                }
            }

            launch {
                viewModel.selectedTabFlow.collectLatest {
                    tabManager.onSelectedTabChanged(it)
                }
            }

            launch {
                viewModel.lastAccessedTabFlow.collectLatest {
                    tabManager.onTabAccessed(it)
                }
            }

            launch {
                if (viewModel.isSelectedTabDebounceRemoved) {
                    viewModel.tabIdToMoveTo.collectLatest { onMoveToTabRequested(it) }
                } else {
                    viewModel.selectedTabIndex.collectLatest { onMoveToTabRequested(it) }
                }
            }
        }
    }

    private fun setupFireDialogListener() {
        supportFragmentManager.setFragmentResultListener(FireDialog.REQUEST_KEY, this) { _, bundle ->
            when (bundle.getString(FireDialog.RESULT_KEY_EVENT)) {
                FireDialog.EVENT_ON_SHOW -> {
                    currentTab?.onFireDialogVisibilityChanged(isVisible = true)
                }
                FireDialog.EVENT_ON_CANCEL -> {
                    pendingDuckAiOnboardingFire = false
                    pixel.fire(FIRE_DIALOG_CANCEL)
                    if (bundle.getString(FireDialog.RESULT_KEY_ORIGIN) == ORIGIN_CHAT_AUTOCOMPLETE) {
                        currentTab?.onChatDeleteCancelled()
                    }
                    currentTab?.onFireDialogVisibilityChanged(isVisible = false)
                }
                FireDialog.EVENT_ON_CLEAR_STARTED -> {
                    isDataClearingInProgress = true
                    removeObservers()
                }
                FireDialog.EVENT_CLEAR_WITHOUT_RESTART_STARTED -> {
                    currentTab?.onFireDialogVisibilityChanged(isVisible = false)
                    if (pendingDuckAiOnboardingFire) {
                        currentTab?.dismissDuckAiFireOnboardingCta()
                    }
                }
                FireDialog.EVENT_ON_CHAT_CLEAR_COMPLETE -> {
                    if (bundle.getString(FireDialog.RESULT_KEY_ORIGIN) == ORIGIN_CHAT_AUTOCOMPLETE) {
                        currentTab?.onChatDeleteConfirmed()
                        currentTab?.refreshAutoComplete()
                    }
                }
                FireDialog.EVENT_ON_FIRE_TABS_CLEARING_COMPLETE -> {
                    // All Fire tabs were burned; land the user on the (now empty) Fire tab switcher
                    globalActivityStarter.start(this, TabSwitcherScreenWithParams(BrowserMode.FIRE))
                }
                FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_COMPLETE -> {
                    val origin = bundle.getString(FireDialog.RESULT_KEY_ORIGIN)
                    val isDuckAiContextual = origin == ORIGIN_DUCK_AI_CONTEXTUAL_CHAT
                    val message = if (isDuckAiContextual) {
                        getString(R.string.duckAiChatDeletedSnackbar)
                    } else {
                        resources.getQuantityString(R.plurals.tabsClearedSnackbarMessage, 1, 1)
                    }
                    showSnackbar(message)
                    if (isDuckAiContextual) currentTab?.onContextualSheetFireComplete()
                    // Burning a tab from the return hatch closes the tab the user is on and opens a
                    // fresh new tab, so they land on a clean tab rather than back on the burned one.
                    if (origin == ORIGIN_HATCH) {
                        currentTab?.closeCurrentTab()
                        launchNewTab()
                    }
                    if (pendingDuckAiOnboardingFire) {
                        pendingDuckAiOnboardingFire = false
                        closeDuckChatFullScreen()
                        onboardingHostViewModel.onDuckAiFireCompleted()
                    }
                }
                FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_FEATURE_NOT_SUPPORTED -> {
                    showSnackbar(R.string.singleTabFireDialogClearNotSupportedSnackbar)
                    if (pendingDuckAiOnboardingFire) {
                        pendingDuckAiOnboardingFire = false
                        closeDuckChatFullScreen()
                        onboardingHostViewModel.onDuckAiFireCompleted()
                    }
                }
                FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_ERROR -> {
                    showSnackbar(R.string.singleTabFireDialogClearErrorSnackbar)
                    if (pendingDuckAiOnboardingFire) {
                        pendingDuckAiOnboardingFire = false
                        closeDuckChatFullScreen()
                        onboardingHostViewModel.onDuckAiFireCompleted()
                    }
                }
            }
        }
    }

    private fun showSnackbar(messageResId: Int) {
        showSnackbar(getString(messageResId))
    }

    private fun showSnackbar(message: String) {
        lifecycleScope.launch {
            delay(500)

            val omnibarType = withContext(dispatcherProvider.io()) {
                settingsDataStore.omnibarType
            }
            val anchorView = when (omnibarType) {
                OmnibarType.SINGLE_TOP -> null
                OmnibarType.SINGLE_BOTTOM -> currentTab?.getOmnibar()?.omnibarView?.toolbar
                    ?: binding.fragmentContainer

                OmnibarType.SPLIT -> currentTab?.navigationBar ?: binding.fragmentContainer
            }
            DefaultSnackbar(
                parentView = binding.fragmentContainer,
                message = message,
                anchor = anchorView,
            ).show()
        }
    }

    // Same parent + omnibar anchor as showSnackbar, but with an undo action. Used by the new-tab-page
    // return hatch so its "tab closed" snackbar clears the keyboard and the floating native input,
    // which it can't do when shown from inside the hatch view's own (lower) view subtree.
    fun showUndoableSnackbar(
        message: String,
        actionLabel: String,
        onAction: () -> Unit,
        onDismiss: () -> Unit,
    ) {
        lifecycleScope.launch {
            val omnibarType = withContext(dispatcherProvider.io()) {
                settingsDataStore.omnibarType
            }
            val anchorView = when (omnibarType) {
                OmnibarType.SINGLE_TOP -> null
                OmnibarType.SINGLE_BOTTOM -> currentTab?.getOmnibar()?.omnibarView?.toolbar
                    ?: binding.fragmentContainer

                OmnibarType.SPLIT -> currentTab?.navigationBar ?: binding.fragmentContainer
            }
            DefaultSnackbar(
                parentView = binding.fragmentContainer,
                message = message,
                anchor = anchorView,
                action = actionLabel,
                showAction = true,
                onAction = onAction,
                onDismiss = onDismiss,
            ).show()
        }
    }

    override fun onStart() {
        // Before super: the tab flows resume inside it and may show the tab manager's new tab straight away.
        if (viewModel.currentMode.value == currentBrowserMode) {
            newTabTransitionCoordinator.onBrowserStarting(if (swipingTabsFeature.isEnabled) tabPager else binding.fragmentContainer)
        } else {
            // The browser is about to be recreated for the other mode; mode switches aren't animated.
            pendingNewTabTransitions.clear()
        }
        super.onStart()

        // The intent's tab replaces the landing tab, so waiting for the landing tab would only hit the timeout.
        if (launchIntentOpensTab) {
            idleReturnLandingGate.open()
        } else if (idleReturnLandingGate.state != IdleReturnLandingGate.State.Open) {
            holdFirstFrameUntilRequiredTabLanded()
        }
        launchIntentOpensTab = false
    }

    private fun Intent.opensTab(): Boolean =
        intentText != null ||
            launchNewSearch(this) ||
            getBooleanExtra(OPEN_DUCK_CHAT, false) ||
            getStringExtra(OPEN_EXISTING_TAB_ID_EXTRA) != null

    private fun Intent.launchSourcePixelValue(): String? =
        getStringExtra(LAUNCH_SOURCE_PIXEL_VALUE)
            ?: getActivityParams(BrowserScreenNoParams::class.java)?.let { InAppNavigation.toPixelLaunchSourceValue() }

    private fun holdFirstFrameUntilRequiredTabLanded() {
        val decorView = window.decorView
        val releaseFrame = object : ViewTreeObserver.OnPreDrawListener, Runnable {
            override fun onPreDraw(): Boolean {
                if (!hasRequiredTabLanded()) return false
                release()
                return true
            }

            override fun run() {
                release()
            }

            fun release() {
                decorView.viewTreeObserver.removeOnPreDrawListener(this)
                decorView.removeCallbacks(this)
                releaseFirstFrameHold = null
                intentLanding = null
                idleReturnLandingGate.open()
            }
        }
        releaseFirstFrameHold = releaseFrame::release
        decorView.viewTreeObserver.addOnPreDrawListener(releaseFrame)
        decorView.postDelayed(releaseFrame, IDLE_RETURN_FIRST_FRAME_TIMEOUT_MS)
    }

    private fun hasRequiredTabLanded(): Boolean {
        when (val landing = intentLanding) {
            null -> Unit
            IntentLanding.Processing, IntentLanding.Opening -> return false
            is IntentLanding.Landed -> return landing.tabId == null || landing.tabId == displayedTabId
        }
        return when (val state = idleReturnLandingGate.state) {
            IdleReturnLandingGate.State.Open -> true
            IdleReturnLandingGate.State.Pending -> false
            is IdleReturnLandingGate.State.AwaitingTab -> state.tabId == displayedTabId && state.isReady
        }
    }

    private fun onIntentOpening(): Int {
        if (intentLanding != null) intentLanding = IntentLanding.Opening
        return intentLandingId
    }

    // A tab opened for an earlier intent can finish after a newer intent has arrived, so it must not become the target.
    private fun onIntentLanded(tabId: String?, landingId: Int = intentLandingId) {
        if (intentLanding != null && landingId == intentLandingId) intentLanding = IntentLanding.Landed(tabId)
    }

    private sealed interface IntentLanding {
        data object Processing : IntentLanding
        data object Opening : IntentLanding
        data class Landed(val tabId: String?) : IntentLanding
    }

    fun onIdleReturnHatchSettled(tabId: String) {
        idleReturnLandingGate.onHatchSettled(tabId)
    }

    override fun onResume() {
        super.onResume()
        newTabTransitionCoordinator.onBrowserResumed()
        lifecycleScope.launch { newTabTransitionConfig = newTabTransitionConfigProvider.enabledConfig() }
        appReturnPixelSender.fireIfNeeded(pendingLaunchSource ?: LaunchSourceValues.STANDARD)
        pendingLaunchSource = null
    }

    override fun onPause() {
        tabReuseDistanceReporter.onBrowserPaused()

        super.onPause()
    }

    override fun onStop() {
        openMessageInNewTabJob?.cancel()
        releaseFirstFrameHold?.invoke()
        newTabTransitionCoordinator.cancel()
        newTabTransitionCoordinator.onBrowserStopped()
        pendingNewTabTransitions.clear()

        super.onStop()
    }

    override fun onDestroy() {
        currentTab = null

        if (swipingTabsFeature.isEnabled) {
            binding.tabPager.adapter = null
            binding.tabPager.unregisterOnPageChangeCallback(onTabPageChangeListener)
        }

        // we don't want to purge during device rotation
        if (isFinishing) {
            viewModel.purgeDeletableTabs()
        }

        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        logcat(INFO) { "onNewIntent: $intent" }

        intent.sanitize()
        trackDuckAiLaunchIntent(intent)
        setIntent(intent)
        if (releaseFirstFrameHold != null && intent.opensTab()) {
            // onNewIntent comes after onStart, so the hold is already waiting for the idle landing, which the intent overrides.
            intentLanding = IntentLanding.Processing
            intentLandingId++
        }
        pendingLaunchSource = intent.launchSourcePixelValue()

        intent.getStringExtra(LAUNCH_FROM_NOTIFICATION_PIXEL_NAME)?.let {
            viewModel.onLaunchedFromNotification(it)
        }

        dataClearerForegroundAppRestartPixel.registerIntent(intent)

        if (dataClearer.dataClearerState.value == ApplicationClearDataState.FINISHED) {
            logcat(INFO) { "Automatic data clearer has finished, so processing intent now" }
            launchNewSearchOrQuery(intent)
        } else {
            logcat(INFO) { "Automatic data clearer not yet finished, so deferring processing of intent" }
            lastIntent = intent
            deferForRestart(intent)
        }
    }

    private fun initializeServiceWorker() {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE)) {
            try {
                ServiceWorkerControllerCompat.getInstance().setServiceWorkerClient(serviceWorkerClientCompat)
            } catch (e: Throwable) {
                logcat(WARN) { e.localizedMessage }
            }
        }
    }

    private fun openNewTab(
        tabId: String,
        url: String? = null,
        skipHome: Boolean,
        isExternal: Boolean,
        launchingAppPackage: String? = null,
    ): BrowserTabFragment {
        logcat(INFO) { "Opening new tab, url: $url, tabId: $tabId" }
        val fragment = BrowserTabFragment.newInstance(tabId, url, skipHome, isExternal, launchingAppPackage)
        fragment.inputModeTarget = consumeInputModeTargetForTab(tabId)
        fragment.nativeInputLaunch = consumeNativeInputLaunchForTab(tabId)
        addOrReplaceNewTab(fragment, tabId)
        currentTab = fragment
        return fragment
    }

    private fun addOrReplaceNewTab(
        fragment: BrowserTabFragment,
        tabId: String,
    ) {
        if (supportFragmentManager.isStateSaved) {
            return
        }
        val transaction = supportFragmentManager.beginTransaction()
        val tab = currentTab
        if (tab == null) {
            transaction.replace(R.id.fragmentContainer, fragment, tabId)
        } else {
            transaction.hide(tab)
            transaction.add(R.id.fragmentContainer, fragment, tabId)
        }
        transaction.commit()
    }

    fun consumeExternalLaunchForTab(tabId: String): Boolean {
        return externalLaunchTabIds.remove(tabId)
    }

    fun consumeLaunchingAppForTab(tabId: String): String? {
        return launchingAppPackages.remove(tabId)
    }

    fun consumeInputModeTargetForTab(tabId: String): InputMode? {
        return pendingInputModeTargets.remove(tabId)
    }

    fun consumeNativeInputLaunchForTab(tabId: String): NativeInputLaunch? {
        return pendingNativeInputLaunches.remove(tabId)
    }

    private fun selectTab(tab: TabEntity?) {
        logcat(VERBOSE) { "Select tab: $tab" }

        if (tab == null) return

        if (tab.tabId == currentTab?.tabId) return

        lastActiveTabs.add(tab.tabId)

        viewModel.onTabActivated(tab.tabId)

        newTabTransitionCoordinator.onTabShowing(tab.tabId, binding.fragmentContainer)
        val fragment = supportFragmentManager.findFragmentByTag(tab.tabId) as? BrowserTabFragment
        if (fragment == null) {
            openNewTab(
                tab.tabId,
                tab.url,
                tab.skipHome,
                isExternal = consumeExternalLaunchForTab(tab.tabId),
                launchingAppPackage = consumeLaunchingAppForTab(tab.tabId),
            )
            return
        }
        val transaction = supportFragmentManager.beginTransaction()
        currentTab?.let {
            transaction.hide(it)
        }
        transaction.show(fragment)
        transaction.commit()
        currentTab = fragment
    }

    private fun registerNewTabTransition(
        tabId: String,
        transition: PendingNewTabTransition,
    ) {
        // An add that returns after the browser has stopped no longer matches what the user tapped on.
        if (!lifecycle.currentState.isAtLeast(STARTED)) return
        pendingNewTabTransitions.register(tabId, transition)
        if (swipingTabsFeature.isEnabled) {
            onSwipingNewTabTransitionRegistered(tabId)
            // The tab list can get there before the picture, which then decides whether the tab is still hidden to cover.
            if (!transition.picture.isCompleted) {
                lifecycleScope.launch {
                    transition.picture.await()
                    if (pendingNewTabTransitions.peek(tabId) === transition) onSwipingNewTabTransitionRegistered(tabId)
                }
            }
        } else {
            newTabTransitionCoordinator.onTabRegistered(
                tabId,
                listedTabIds = emptyList(),
                visibleTabId = currentTab?.tabId,
                container = binding.fragmentContainer,
            )
        }
    }

    private fun onSwipingNewTabTransitionRegistered(tabId: String) {
        newTabTransitionCoordinator.onTabRegistered(
            tabId,
            listedTabIds = (0 until tabPagerAdapter.itemCount).mapNotNull { tabPagerAdapter.getTabIdAtPosition(it) },
            visibleTabId = tabPagerAdapter.getTabIdAtPosition(tabPager.currentItem),
            container = tabPager,
        )
    }

    /**
     * A new tab asked for by an intent grows in only if [fromTabId] is the tab on screen. The browser is paused while it gets
     * the intent, so STARTED is enough. An intent held back until data clearing finished may come from before the browser was
     * on screen, so it opens without the transition.
     */
    private fun startIntentNewTabTransition(
        intent: Intent,
        fromTabId: String?,
    ): PendingNewTabTransition? {
        if (intent === lastIntent || !newTabTransitionCoordinator.isShowing(fromTabId)) return null
        return startNewTabTransition(onScreenFrom = Lifecycle.State.STARTED)
    }

    private fun startNewTabTransition(onScreenFrom: Lifecycle.State = Lifecycle.State.RESUMED): PendingNewTabTransition? {
        val config = newTabTransitionConfig ?: return null
        if (!lifecycle.currentState.isAtLeast(onScreenFrom)) return null
        return PendingNewTabTransition(
            picture = lifecycleScope.async { window.capturePicture() },
            motion = config.motionFor(config.browserOrigin),
        )
    }

    private fun removeTabs(fragments: List<BrowserTabFragment>) {
        val transaction = supportFragmentManager.beginTransaction()
        fragments.forEach {
            transaction.remove(it)
            lastActiveTabs.remove(it.tabId)
        }
        transaction.commit()
    }

    override fun onKeyLongPress(
        keyCode: Int,
        event: KeyEvent?,
    ): Boolean =
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            currentTab?.onLongPressBackButton()
            true
        } else {
            super.onKeyLongPress(keyCode, event)
        }

    private fun trackDuckAiLaunchIntent(intent: Intent) {
        duckAiEntryCallback.value.onLaunchIntentReceived(
            opensDuckAi = intent.getBooleanExtra(OPEN_DUCK_CHAT, false) ||
                intent.intentText?.let { duckChat.isDuckChatUrl(it.toUri()) } == true,
        )
    }

    private fun launchNewSearchOrQuery(intent: Intent?) {
        logcat(INFO) { "launchNewSearchOrQuery: $intent" }

        if (intent == null) {
            return
        }

        // Intents stamped with LAUNCH_REQUIRES_REGULAR_MODE must reach BrowserActivity in REGULAR
        // mode. Switch first (recreating the activity) and process the intent on the REGULAR instance.
        val requiresRegularBrowserMode = intent.getBooleanExtra(LAUNCH_REQUIRES_REGULAR_MODE, false)
        if (requiresRegularBrowserMode && currentBrowserMode != BrowserMode.REGULAR) {
            logcat(INFO) { "Intent requires REGULAR mode while in a non-regular mode — switching before processing" }
            switchModeThen(BrowserMode.REGULAR, PendingAction.ProcessIntent(intent), BrowserModeSwitchSource.EXTERNAL_LAUNCH)
            return
        }

        val targetMode = intent.getStringExtra(LAUNCH_TARGET_MODE)?.let { name -> BrowserMode.entries.firstOrNull { it.name == name } }
        if (targetMode != null) {
            switchModeThen(targetMode, PendingAction.ProcessIntent(intent), BrowserModeSwitchSource.OPEN_TAB)
            return
        }

        processIntent(intent)
    }

    private fun deferForRestart(intent: Intent) {
        dataClearer.deferredQuery = restartQuery(intent)
        dataClearer.deferredExistingTabUrl = restartExistingTabUrl(intent)
    }

    private fun skipIntent() {
        if (intentLanding == IntentLanding.Processing) onIntentLanded(displayedTabId)
        duckAiEntryCallback.value.onLaunchIntentHandled()
    }

    private fun processIntent(intent: Intent) {
        try {
            processLaunchIntent(intent)
            if (intentLanding == IntentLanding.Processing) onIntentLanded(displayedTabId)
        } finally {
            duckAiEntryCallback.value.onLaunchIntentHandled()
        }
    }

    private fun processLaunchIntent(intent: Intent) {
        if (intent.getBooleanExtra(LAUNCH_FROM_DEFAULT_BROWSER_DIALOG, false)) {
            logcat(INFO) { "launch from default browser" }
            setResult(DefaultBrowserPage.DEFAULT_BROWSER_RESULT_CODE_DIALOG_INTERNAL)
            finish()
            return
        }

        if (intent.getBooleanExtra(NOTIFY_DATA_CLEARED_EXTRA, false)) {
            logcat(INFO) { "Should notify data cleared" }
            Toast.makeText(applicationContext, R.string.fireDataCleared, Toast.LENGTH_LONG).show()
        }

        // ensure any open browser menu is dismissed before processing the intent, to avoid out to date menu being shown after the intent is processed
        currentTab?.dismissBrowserMenu()

        if (emailProtectionLinkVerifier.shouldDelegateToInContextView(intent.intentText, currentTab?.inContextEmailProtectionShowing)) {
            currentTab?.showEmailProtectionInContextWebFlow(intent.intentText)
            logcat(VERBOSE) { "Verification link was consumed, so don't allow it to open in a new tab" }
            return
        }

        intent.intentText?.let {
            if (syncUrlIdentifier.shouldDelegateToSyncSetup(it)) {
                globalActivityStarter.start(this, SyncActivityFromSetupUrl(it))
                logcat { "Sync setup link was consumed, so don't allow it to open in a new tab" }
                return
            }
        }

        // the BrowserActivity will automatically clear its stack of activities when being brought to the foreground, so this can no longer be true
        currentTab?.inContextEmailProtectionShowing = false

        if (launchNewSearch(intent)) {
            logcat(WARN) { "new tab requested" }
            launchNewTab()
            return
        }

        if (intent.getBooleanExtra(OPEN_DUCK_CHAT_HISTORY, false)) {
            globalActivityStarter.start(this, DuckChatHistoryParams(DuckChatHistorySource.WIDGET))
            return
        }

        if (intent.getBooleanExtra(OPEN_DUCK_CHAT, false)) {
            val textSelection = intent.getStringExtra(DUCK_CHAT_TEXT_SELECTION)
            if (intent.getBooleanExtra(DUCK_CHAT_CONTEXTUAL, false)) {
                currentTab?.launchContextualDuckAi(textSelection)
                return
            }
            if (intent.getBooleanExtra(DUCK_CHAT_VOICE, false)) {
                // openVoiceDuckChat reports the entry and relaunches this activity with the voice URL.
                val entryPoint = intent.getStringExtra(DUCK_CHAT_ENTRY_POINT_EXTRA)
                    ?.let { runCatching { DuckChatEntryPoint.valueOf(it) }.getOrNull() }
                    ?: DuckChatEntryPoint.DEEP_LINK_OTHER
                duckChat.openVoiceDuckChat(entryPoint)
                return
            }
            val files = intent.clipData?.let { clip -> (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } }.orEmpty()
            val sourceTabId = intent.getStringExtra(SOURCE_TAB_ID_EXTRA)
            pendingDuckChatForceImageGeneration = intent.getBooleanExtra(DUCK_CHAT_FORCE_IMAGE_GENERATION, false)
            pendingDuckChatOverrideModelId = intent.getStringExtra(DUCK_CHAT_OVERRIDE_MODEL_ID)
            val attachments = intent.getStringExtra(DUCK_CHAT_ATTACHMENTS_TOKEN)?.let { token -> DuckChatLaunch.Attachments(token) }
            val entryPoint = intent.getStringExtra(DUCK_CHAT_ENTRY_POINT_EXTRA)?.let { runCatching { DuckChatEntryPoint.valueOf(it) }.getOrNull() }
            val duckChatUrl = intent.getStringExtra(DUCK_CHAT_URL)
            // Only in-app launches animate, so a widget or another app beside the browser doesn't.
            val newTabTransition = if (intent.getBooleanExtra(IN_APP_NAVIGATION_EXTRA, false)) {
                startIntentNewTabTransition(intent, fromTabId = currentTab?.tabId)
            } else {
                null
            }
            launchDuckAi(
                url = duckChatUrl,
                sourceTabId = sourceTabId,
                newTabTransition = newTabTransition,
                nativeInputLaunch = intent.nativeInputLaunch(),
                textSelection = textSelection,
                files = files,
                attachments = attachments,
                entryPoint = entryPoint,
                reuseEmptyTab = duckChatUrl == null && entryPoint == DuckChatEntryPoint.WIDGET_DUCK_AI,
            )
            return
        }

        if (intent.getBooleanExtra(CLOSE_DUCK_CHAT, false)) {
            if (currentTab?.isInDuckAiMode() == true) {
                closeDuckChatFullScreen()
            }
            return
        }

        val existingTabId = intent.getStringExtra(OPEN_EXISTING_TAB_ID_EXTRA)
        if (existingTabId != null) {
            val fallbackUrl = intent.getStringExtra(OPEN_EXISTING_TAB_FALLBACK_URL_EXTRA)
            if (fallbackUrl == null) {
                onIntentLanded(existingTabId)
                openExistingTab(existingTabId)
                return
            }
            val landingId = onIntentOpening()
            lifecycleScope.launch {
                // A clear may have deleted the tab since the intent was built.
                if (viewModel.hasTab(existingTabId)) {
                    onIntentLanded(existingTabId, landingId)
                    openExistingTab(existingTabId)
                } else {
                    val tabId = if (swipingTabsFeature.isEnabled) {
                        tabManager.openNewTab(query = fallbackUrl, skipHome = true)
                    } else {
                        viewModel.onOpenInNewTabRequested(query = fallbackUrl, skipHome = true)
                    }
                    onIntentLanded(tabId, landingId)
                }
            }
            return
        }

        val sharedText = intent.intentText
        if (sharedText != null) {
            isDuckChatVisible = false
            if (intent.getBooleanExtra(ShortcutBuilder.SHORTCUT_EXTRA_ARG, false)) {
                logcat { "Shortcut opened with url $sharedText" }
                val landingId = onIntentOpening()
                lifecycleScope.launch { onIntentLanded(viewModel.onOpenShortcut(sharedText), landingId) }
            } else if (intent.getBooleanExtra(LAUNCH_FROM_FAVORITES_WIDGET, false)) {
                logcat { "Favorite clicked from widget $sharedText" }
                if (duckChat.isDuckChatUrl(sharedText.toUri())) {
                    duckChat.reportDuckChatEntry(
                        DuckChatEntryPoint.WIDGET_FAVORITE,
                        opensNewTab = true,
                        hasPrompt = hasAutoSubmittedPrompt(sharedText),
                    )
                }
                val landingId = onIntentOpening()
                lifecycleScope.launch { onIntentLanded(viewModel.onOpenFavoriteFromWidget(query = sharedText), landingId) }
            } else if (intent.getBooleanExtra(OPEN_IN_CURRENT_TAB_EXTRA, false)) {
                logcat(WARN) { "open in current tab requested" }
                if (currentTab != null) {
                    currentTab?.submitQuery(sharedText)
                } else {
                    logcat(WARN) { "can't use current tab, opening in new tab instead" }
                    if (swipingTabsFeature.isEnabled) {
                        launchNewTab(query = sharedText, skipHome = true)
                    } else {
                        val landingId = onIntentOpening()
                        lifecycleScope.launch { onIntentLanded(viewModel.onOpenInNewTabRequested(query = sharedText, skipHome = true), landingId) }
                    }
                }
            } else {
                val isExternal = intent.getBooleanExtra(LAUNCH_FROM_EXTERNAL_EXTRA, false)
                val launchingAppPackage = intent.getStringExtra(LAUNCHING_APP_PACKAGE_EXTRA).takeIf { isExternal }
                val interstitialScreen = intent.getBooleanExtra(LAUNCH_FROM_INTERSTITIAL_EXTRA, false)
                if (isExternal && duckChat.isDuckChatUrl(sharedText.toUri())) {
                    duckChat.reportDuckChatEntry(
                        DuckChatEntryPoint.DEEP_LINK_OTHER,
                        opensNewTab = true,
                        hasPrompt = hasAutoSubmittedPrompt(sharedText),
                    )
                }
                logcat(WARN) { "opening in new tab requested for $sharedText isExternal $isExternal interstitial $interstitialScreen" }
                if (!interstitialScreen) {
                    logcat(WARN) { "not launching from interstitial screen" }
                    viewModel.launchFromThirdParty()
                }
                val selectedText = intent.getBooleanExtra(SELECTED_TEXT_EXTRA, false)
                val requestedSourceTabId = intent.getStringExtra(SOURCE_TAB_ID_EXTRA)
                val sourceTabId = requestedSourceTabId ?: if (selectedText) currentTab?.tabId else null
                val skipHome = !selectedText && sourceTabId == null
                val newTabTransition = if (!isExternal) startIntentNewTabTransition(intent, fromTabId = requestedSourceTabId) else null
                if (swipingTabsFeature.isEnabled) {
                    val query =
                        if (isExternal) {
                            omnibarEntryConverter.convertQueryToUrl(searchQuery = sharedText, extractUrlFromQuery = true)
                        } else {
                            sharedText
                        }
                    openNewTabInCurrentMode(
                        query,
                        sourceTabId,
                        skipHome,
                        isExternal,
                        newTabTransition = newTabTransition,
                        launchingAppPackage = launchingAppPackage,
                    )
                } else {
                    val landingId = onIntentOpening()
                    lifecycleScope.launch {
                        val tabId = viewModel.onOpenInNewTabRequested(sourceTabId = sourceTabId, query = sharedText, skipHome = skipHome)
                        onIntentLanded(tabId, landingId)
                        newTabTransition?.let { registerNewTabTransition(tabId, it) }
                        if (isExternal) {
                            externalLaunchTabIds.add(tabId)
                            launchingAppPackage?.let { launchingAppPackages[tabId] = it }
                        }
                    }
                }
            }
        }
    }

    private fun configureEdgeToEdge() {
        val toolbarColor = getColorFromAttr(com.duckduckgo.mobile.android.R.attr.daxColorToolbar)
        val barStyle = if (isDarkThemeEnabled()) {
            SystemBarStyle.dark(toolbarColor)
        } else {
            SystemBarStyle.light(toolbarColor, toolbarColor)
        }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        edgeToEdgeHandler.applyStatusBarAndHorizontalInsets(
            binding.root,
            installScrim = false,
            isFullScreen = { isFullScreen() },
        )
        edgeToEdgeHandler.applyNavigationBarInsets(binding.navigationBarMockup.root)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.bottomMockupToolbar.appBarLayoutMockup)
        applyDisplayCutoutMode(resources.configuration.orientation)
    }

    private fun configureObservers() {
        viewModel.commands
            .flowWithLifecycle(lifecycle, Lifecycle.State.CREATED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)

        if (!swipingTabsFeature.isEnabled) {
            // when swiping is enabled, the state is controlled be flows initialized in configureFlowCollectors()
            viewModel.selectedTab.observe(this) {
                if (it != null) {
                    selectTab(it) // this updates lastAccesstime
                }
            }

            viewModel.tabs.observe(this) {
                clearStaleTabs(it)
                removeOldTabs()
                lifecycleScope.launch { viewModel.onTabsUpdated(it) }
            }
        }
    }

    private fun removeObservers() {
        if (!swipingTabsFeature.isEnabled) {
            viewModel.selectedTab.removeObservers(this)
            viewModel.tabs.removeObservers(this)
        }
    }

    private fun clearStaleTabs(updatedTabs: List<TabEntity>?) {
        if (updatedTabs == null) {
            return
        }

        val stale =
            supportFragmentManager
                .fragments
                .mapNotNull { it as? BrowserTabFragment }
                .filter { fragment -> updatedTabs.none { it.tabId == fragment.tabId } }

        if (stale.isNotEmpty()) {
            removeTabs(stale)
        }
    }

    private fun removeOldTabs() {
        val candidatesToRemove = lastActiveTabs.dropLast(MAX_ACTIVE_TABS)
        if (candidatesToRemove.isEmpty()) return

        val tabsToRemove =
            supportFragmentManager.fragments
                .mapNotNull { it as? BrowserTabFragment }
                .filter { candidatesToRemove.contains(it.tabId) }

        if (tabsToRemove.isNotEmpty()) {
            removeTabs(tabsToRemove)
        }
    }

    private fun processCommand(command: Command) {
        logcat(INFO) { "Processing command: $command" }
        when (command) {
            is Command.Query -> currentTab?.submitQuery(command.query)
            is Command.LaunchPlayStore -> launchPlayStore()
            is Command.ShowAppEnjoymentPrompt -> showAppEnjoymentDialog(command.promptCount)
            is Command.ShowAppRatingPrompt -> showAppRatingDialog(command.promptCount)
            is Command.ShowAppFeedbackPrompt -> showGiveFeedbackDialog(command.promptCount)
            is Command.LaunchFeedbackView -> globalActivityStarter.start(this, FeedbackScreenNoParams)
            is Command.SwitchToTab -> openExistingTab(command.tabId)
            is Command.OpenInNewTab -> launchNewTab(command.url)
            is Command.OpenSavedSite -> currentTab?.openSavedSite(command.url)
            is Command.ShowSetAsDefaultBrowserDialog -> showSetAsDefaultBrowserDialog()
            is Command.DismissSetAsDefaultBrowserDialog -> dismissSetAsDefaultBrowserDialog()
            is Command.DoNotAskAgainSetAsDefaultBrowserDialog -> dismissSetAsDefaultBrowserDialog()
            is Command.ShowSystemDefaultAppsActivity -> showSystemDefaultAppsActivity(command.intent)
            is Command.ShowSystemDefaultBrowserDialog -> showSystemDefaultBrowserDialog(command.intent)
            is Command.ShowUndoDeleteTabsMessage -> showTabsDeletedSnackbar(command.tabIds)
            Command.LaunchTabSwitcher -> currentTab?.launchTabSwitcherAfterTabsUndeleted()
        }
    }

    private fun showTabsDeletedSnackbar(tabIds: List<String>) {
        lifecycleScope.launch {
            // allow the tab fragment to initialize for the snackbar
            delay(500)

            val anchorView =
                when (settingsDataStore.omnibarType) {
                    OmnibarType.SINGLE_TOP -> null
                    OmnibarType.SINGLE_BOTTOM -> currentTab?.getOmnibar()?.omnibarView?.toolbar ?: binding.fragmentContainer
                    OmnibarType.SPLIT -> currentTab?.navigationBar ?: binding.fragmentContainer
                }
            DefaultSnackbar(
                parentView = binding.fragmentContainer,
                message = resources.getQuantityString(R.plurals.tabSwitcherCloseTabsSnackbar, tabIds.size, tabIds.size),
                anchor = anchorView,
                action = getString(R.string.tabClosedUndo),
                showAction = true,
                onAction = { viewModel.undoDeletableTabs(tabIds) },
                onDismiss = { viewModel.purgeDeletableTabs() },
            ).show()
        }
    }

    private fun launchNewSearch(intent: Intent): Boolean = intent.getBooleanExtra(NEW_SEARCH_EXTRA, false)

    fun onTabsDeletedInTabSwitcher(tabIds: List<String>) {
        viewModel.onTabsDeletedInTabSwitcher(tabIds)
    }

    fun clearTabsAndRecreate() {
        tabPagerAdapter.clearFragments()
        recreate()
    }

    private var pendingDuckAiOnboardingFire = false

    fun launchFire(launchedFromFocusedNtp: Boolean = false, isDuckAiOnboarding: Boolean = false) {
        pendingDuckAiOnboardingFire = isDuckAiOnboarding
        val params = mapOf(
            PixelParameter.FROM_FOCUSED_NTP to launchedFromFocusedNtp.toString(),
            PixelParameter.BROWSER_MODE to currentBrowserMode.name.lowercase(),
        )
        pixel.fire(AppPixelName.FORGET_ALL_PRESSED_BROWSING, params)
        pixel.fire(AppPixelName.FORGET_ALL_PRESSED_BROWSING_DAILY, params, type = Daily())

        lifecycleScope.launch {
            val dialog = fireDialogProvider.createFireDialog(Browser)
            dialog.show(supportFragmentManager)
        }
    }

    fun launchSettings() {
        globalActivityStarter.start(this, SettingsScreenNoParams)
    }

    fun launchSitePermissionsSettings() {
        val screen = if (sitePermissionsDialogRedesignFeature.permissionSettingsRedesign().isEnabled()) {
            PermissionsScreenNoParams
        } else {
            SitePermissionScreenNoParams
        }
        globalActivityStarter.start(this, screen)
    }

    fun launchBookmarks() {
        globalActivityStarter.startIntent(this, BookmarksScreenNoParams)?.let { intent ->
            startBookmarksActivityForResult.launch(intent)
        } ?: logcat(ERROR) { "Could not create intent to launch bookmarks" }
    }

    fun launchDownloads() {
        globalActivityStarter.start(this, DownloadsScreenNoParams)
    }

    private val pendingDuckChatAttachments = mutableMapOf<String, Pair<String?, List<Uri>>>()
    fun consumeDuckChatAttachmentsForTab(tabId: String): Pair<String?, List<Uri>> = pendingDuckChatAttachments.remove(tabId) ?: (null to emptyList())

    private val pendingDuckChatAttachmentsLaunches = mutableMapOf<String, DuckChatLaunch.Attachments>()
    fun consumeDuckChatAttachmentsLaunchForTab(tabId: String): DuckChatLaunch.Attachments? = pendingDuckChatAttachmentsLaunches.remove(tabId)

    private fun Intent.nativeInputLaunch(): NativeInputLaunch? = NativeInputLaunch.fromName(getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))

    private fun launchDuckAi(
        url: String?,
        sourceTabId: String? = null,
        newTabTransition: PendingNewTabTransition? = null,
        nativeInputLaunch: NativeInputLaunch? = null,
        entryPoint: DuckChatEntryPoint? = null,
        reuseEmptyTab: Boolean = false,
        textSelection: String? = null,
        files: List<Uri> = emptyList(),
        attachments: DuckChatLaunch.Attachments? = null,
    ) {
        if (reuseEmptyTab) {
            // Held open so the first-frame gate waits for the reused tab instead of settling on the current one.
            val landingId = onIntentOpening()
            lifecycleScope.launch {
                val emptyTabId = viewModel.findEmptyDuckAiTabId()
                if (emptyTabId == null) {
                    launchDuckAi(
                        url,
                        sourceTabId,
                        newTabTransition,
                        nativeInputLaunch,
                        entryPoint,
                        reuseEmptyTab = false,
                        textSelection,
                        files,
                        attachments,
                    )
                    return@launch
                }
                entryPoint?.let { duckChat.reportDuckChatEntry(it, opensNewTab = false, hasPrompt = false) }
                // The launch below delivers the image action itself, so the one-shot flag must not outlive it.
                consumeDuckChatForceImageGeneration()
                isDuckChatVisible = true
                // Swiping tabs tag their fragments by adapter id, so the tab id is matched on the fragment itself.
                val fragment = supportFragmentManager.fragments.filterIsInstance<BrowserTabFragment>().firstOrNull { it.tabId == emptyTabId }
                if (nativeInputLaunch != null && fragment == null) pendingNativeInputLaunches[emptyTabId] = nativeInputLaunch
                openExistingTab(emptyTabId).join()
                onIntentLanded(emptyTabId, landingId)
                if (nativeInputLaunch != null) fragment?.applyNativeInputLaunch(nativeInputLaunch)
            }
            return
        }
        entryPoint?.let { duckChat.reportDuckChatEntry(it, opensNewTab = true, hasPrompt = false) }
        isDuckChatVisible = true
        // The tab to return to when this Duck.ai tab is closed.
        // Use to the current tab if no explicit tab id is passed.
        // Falls back to NTP otherwise.
        val returnTabId = sourceTabId ?: currentTab?.tabId
        val fullScreenUrl = url ?: duckChat.getDuckChatUrl("", false)
        if (swipingTabsFeature.isEnabled) {
            openNewTabInCurrentMode(
                fullScreenUrl,
                returnTabId,
                skipHome = false,
                isExternal = false,
                newTabTransition = newTabTransition,
                nativeInputLaunch = nativeInputLaunch,
                duckChatTextSelection = textSelection,
                duckChatFiles = files,
                duckChatAttachments = attachments,
            )
        } else {
            val landingId = onIntentOpening()
            lifecycleScope.launch {
                val tabId = viewModel.onOpenInNewTabRequested(query = fullScreenUrl, sourceTabId = returnTabId, skipHome = false)
                if (textSelection != null || files.isNotEmpty()) pendingDuckChatAttachments[tabId] = textSelection to files
                if (attachments != null) pendingDuckChatAttachmentsLaunches[tabId] = attachments
                onIntentLanded(tabId, landingId)
                newTabTransition?.let { registerNewTabTransition(tabId, it) }
                if (nativeInputLaunch != null) {
                    pendingNativeInputLaunches[tabId] = nativeInputLaunch
                }
            }
        }
    }

    private fun hasAutoSubmittedPrompt(url: String): Boolean = runCatching {
        val uri = url.toUri()
        uri.getQueryParameter("prompt") == "1" && !uri.getQueryParameter("q").isNullOrBlank()
    }.getOrDefault(false)

    /**
     * Returns whether the Duck.ai tab being opened should preselect image generation, clearing the
     * one-shot so later native-input shows behave normally. Consumed by the Duck.ai tab's fragment.
     */
    fun consumeDuckChatForceImageGeneration(): Boolean =
        pendingDuckChatForceImageGeneration.also { pendingDuckChatForceImageGeneration = false }

    /** The model the Duck.ai tab being opened should start its new chat on, if any. One-shot, like [consumeDuckChatForceImageGeneration]. */
    fun consumeDuckChatOverrideModelId(): String? =
        pendingDuckChatOverrideModelId.also { pendingDuckChatOverrideModelId = null }

    fun closeDuckChatFullScreen() {
        isDuckChatVisible = false
        currentTab?.closeCurrentTab()
    }

    private fun configureOnBackPressedListener() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (currentTab?.onBackPressed() != true) {
                        // signal user press back button to exit the app so that BrowserApplicationStateInfo
                        // can call the right callback
                        destroyedByBackPress = true
                        isEnabled = false
                        this@BrowserActivity.onBackPressedDispatcher.onBackPressed()
                    }
                }
            },
        )
    }

    private val tabSwitcherActivityResult =
        registerForActivityResult(StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                // Handle any result data if needed
                result.data?.let { intent ->
                    logcat { "Duck.ai: tabSwitcherActivityResult ${intent.extras}" }
                    if (intent.hasExtra(TabSwitcherActivity.EXTRA_KEY_DUCK_AI_URL)) {
                        val duckAIUrl = intent.getStringExtra(TabSwitcherActivity.EXTRA_KEY_DUCK_AI_URL)
                        if (!duckAIUrl.isNullOrEmpty()) {
                            currentTab?.submitQuery(duckAIUrl)
                        }
                    }
                    intent.extras?.let { extras ->
                        val deletedTabIds = extras.getStringArrayList(TabSwitcherActivity.EXTRA_KEY_DELETED_TAB_IDS)
                        if (!deletedTabIds.isNullOrEmpty()) {
                            onTabsDeletedInTabSwitcher(deletedTabIds)
                        }
                    }
                }
            }
        }

    fun requestNativeInputFocus(tabId: String) {
        supportFragmentManager.fragments
            .filterIsInstance<BrowserTabFragment>()
            .firstOrNull { it.tabId == tabId }
            ?.requestNativeInputFocus()
    }

    private fun observeDuckChatSharedCommands() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                duckChatViewModel.command.collect { command ->
                    when (command) {
                        DuckChatSharedViewModel.Command.LaunchFire -> launchFire()
                        DuckChatSharedViewModel.Command.LaunchContextualChatFire -> {
                            lifecycleScope.launch {
                                val dialog = fireDialogProvider.createFireDialog(DuckAiContextualChat)
                                dialog.show(supportFragmentManager)
                            }
                        }
                        DuckChatSharedViewModel.Command.LaunchTabSwitcher -> {
                            val intent = TabSwitcherActivity.intent(this@BrowserActivity)
                            tabSwitcherActivityResult.launch(intent)
                        }

                        is DuckChatSharedViewModel.Command.SearchRequested -> {
                            isDuckChatVisible = false
                            currentTab?.submitQuery(command.query)
                        }

                        is DuckChatSharedViewModel.Command.OpenTab -> {
                            openExistingTab(command.tabId)
                        }
                    }
                }
            }
        }
    }

    private fun observeOnboardingHost() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                onboardingHostViewModel.commands.collect { command ->
                    when (command) {
                        NewUserBrowserOnboardingViewModel.Command.HandOffToOnboardingActivity -> {
                            startActivity(OnboardingActivity.intent(this@BrowserActivity))
                            finish()
                        }
                        is NewUserBrowserOnboardingViewModel.Command.OpenDuckAiOnboardingDemo -> {
                            duckChat.reportDuckChatEntry(
                                DuckChatEntryPoint.ONBOARDING,
                                opensNewTab = true,
                                hasPrompt = hasAutoSubmittedPrompt(command.url),
                            )
                            launchDuckAi(url = command.url)
                        }
                    }
                }
            }
        }
    }

    /**
     * Recreates the activity whenever the user switches browser mode. The activity is built for
     * one mode at a time. The previous mode's tab state is stripped from the saved bundle, and any
     * stale tab fragments are removed after restoration.
     */
    private fun observeBrowserModeChanges() {
        lifecycleScope.launch {
            viewModel.currentMode
                .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
                .collect { mode ->
                    if (mode != currentBrowserMode) {
                        // Only needed on the old path: with recreateAwareLifecycle on,
                        // the recreate's onOpen is suppressed so FirstScreenHandler never runs
                        if (!androidBrowserConfigFeature.recreateAwareLifecycle().isEnabled()) {
                            modeSwitchRecreateSignal.markPending()
                        }
                        recreate()
                    }
                }
        }
    }

    private fun removeStaleTabFragments() {
        val staleFragments = supportFragmentManager.fragments.filterIsInstance<BrowserTabFragment>()
        if (staleFragments.isEmpty()) return
        val transaction = supportFragmentManager.beginTransaction()
        staleFragments.forEach { transaction.remove(it) }
        // The activity is still in pre-onResume territory here; commitNowAllowingStateLoss is
        // the right tool — synchronous and tolerant of an in-progress save/restore.
        transaction.commitNowAllowingStateLoss()
    }

    override fun onAttachFragment(fragment: androidx.fragment.app.Fragment) {
        super.onAttachFragment(fragment)
        hideMockupOmnibar()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        newTabTransitionCoordinator.cancel()
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            viewModel.sendPixelEventForLandscapeOrientation()
        }
    }

    private fun hideMockupOmnibar() {
        // Delaying this code to avoid race condition when fragment and activity recreated
        Handler(Looper.getMainLooper()).postDelayed(
            {
                if (this::omnibarToolbarMockupBinding.isInitialized) {
                    omnibarToolbarMockupBinding.appBarLayoutMockup.visibility = View.GONE
                }
                if (this::omnibarToolbarMockupBottomBinding.isInitialized) {
                    omnibarToolbarMockupBottomBinding.appBarLayoutMockup.visibility = View.GONE
                }
                binding.navigationBarMockup.root.gone()
            },
            300,
        )
    }

    override fun toggleFullScreen() {
        super.toggleFullScreen()

        // Fullscreen state is owned here, so re-apply insets to pick up the new state.
        ViewCompat.requestApplyInsets(binding.root)

        if (swipingTabsFeature.isEnabled) {
            viewModel.onFullScreenModeChanged(isFullScreen())
        }
    }

    companion object {
        /**
         * The query to reopen if an automatic clear restarts the app before [intent] is handled.
         * Null for a Fire tab, because every automatic clear deletes all Fire tabs and Fire chats.
         */
        @VisibleForTesting
        internal fun restartQuery(intent: Intent): String? = intent.intentText.takeUnless { intent.targetsFireMode() }

        /**
         * The URL of the existing tab [intent] opens, to reopen if an automatic clear deletes that tab and restarts the app
         * before [intent] is handled. Null for a Fire tab, for the same reason as [restartQuery].
         */
        @VisibleForTesting
        internal fun restartExistingTabUrl(intent: Intent): String? =
            intent.getStringExtra(OPEN_EXISTING_TAB_FALLBACK_URL_EXTRA).takeUnless { intent.targetsFireMode() }

        private fun Intent.targetsFireMode(): Boolean =
            getStringExtra(LAUNCH_TARGET_MODE).let { it != null && it != BrowserMode.REGULAR.name }

        fun intent(
            context: Context,
            launchSource: BrowserLaunchSource,
            queryExtra: String? = null,
            newSearch: Boolean = false,
            notifyDataCleared: Boolean = false,
            openInCurrentTab: Boolean = false,
            selectedText: Boolean = false,
            sourceTabId: String? = null,
            isExternal: Boolean = false,
            interstitialScreen: Boolean = false,
            openExistingTabId: String? = null,
            openExistingTabFallbackUrl: String? = null,
            openDuckChat: Boolean = false,
            duckChatContextual: Boolean = false,
            duckChatTextSelection: String? = null,
            closeDuckChat: Boolean = false,
            duckChatUrl: String? = null,
            duckChatSessionActive: Boolean = false,
            duckChatForceImageGeneration: Boolean = false,
            duckChatVoice: Boolean = false,
            openDuckChatHistory: Boolean = false,
            duckChatOverrideModelId: String? = null,
            duckChatAttachmentsToken: String? = null,
            deletedTabCount: Int = 0,
            launchingAppPackage: String? = null,
            nativeInputLaunch: NativeInputLaunch? = null,
            targetMode: BrowserMode? = null,
        ): Intent {
            val intent = Intent(context, BrowserActivity::class.java)
            intent.putExtra(EXTRA_TEXT, queryExtra)
            intent.putExtra(NEW_SEARCH_EXTRA, newSearch)
            intent.putExtra(NOTIFY_DATA_CLEARED_EXTRA, notifyDataCleared)
            intent.putExtra(OPEN_IN_CURRENT_TAB_EXTRA, openInCurrentTab)
            intent.putExtra(SELECTED_TEXT_EXTRA, selectedText)
            intent.putExtra(SOURCE_TAB_ID_EXTRA, sourceTabId)
            intent.putExtra(LAUNCH_FROM_EXTERNAL_EXTRA, isExternal)
            intent.putExtra(LAUNCHING_APP_PACKAGE_EXTRA, launchingAppPackage)
            intent.putExtra(LAUNCH_FROM_INTERSTITIAL_EXTRA, interstitialScreen)
            intent.putExtra(OPEN_EXISTING_TAB_ID_EXTRA, openExistingTabId)
            intent.putExtra(OPEN_EXISTING_TAB_FALLBACK_URL_EXTRA, openExistingTabFallbackUrl)
            intent.putExtra(OPEN_DUCK_CHAT, openDuckChat)
            intent.putExtra(DUCK_CHAT_CONTEXTUAL, duckChatContextual)
            intent.putExtra(DUCK_CHAT_TEXT_SELECTION, duckChatTextSelection)
            intent.putExtra(DUCK_CHAT_ENTRY_POINT_EXTRA, launchSource.toDuckChatEntryPoint()?.name)
            intent.putExtra(CLOSE_DUCK_CHAT, closeDuckChat)
            intent.putExtra(DUCK_CHAT_URL, duckChatUrl)
            intent.putExtra(DUCK_CHAT_SESSION_ACTIVE, duckChatSessionActive)
            intent.putExtra(DUCK_CHAT_FORCE_IMAGE_GENERATION, duckChatForceImageGeneration)
            intent.putExtra(DUCK_CHAT_VOICE, duckChatVoice)
            intent.putExtra(OPEN_DUCK_CHAT_HISTORY, openDuckChatHistory)
            intent.putExtra(DUCK_CHAT_OVERRIDE_MODEL_ID, duckChatOverrideModelId)
            intent.putExtra(DUCK_CHAT_ATTACHMENTS_TOKEN, duckChatAttachmentsToken)
            intent.putExtra(DELETED_TAB_COUNT_EXTRA, deletedTabCount)
            intent.putExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA, nativeInputLaunch?.name)
            intent.putExtra(LAUNCH_REQUIRES_REGULAR_MODE, launchSource.requiresRegularMode)
            intent.putExtra(LAUNCH_TARGET_MODE, targetMode?.name)
            intent.putExtra(IN_APP_NAVIGATION_EXTRA, launchSource == InAppNavigation)
            intent.putExtra(LAUNCH_SOURCE_PIXEL_VALUE, launchSource.toPixelLaunchSourceValue())
            return intent
        }

        const val NEW_SEARCH_EXTRA = "NEW_SEARCH_EXTRA"
        const val NOTIFY_DATA_CLEARED_EXTRA = "NOTIFY_DATA_CLEARED_EXTRA"
        const val LAUNCH_FROM_DEFAULT_BROWSER_DIALOG = "LAUNCH_FROM_DEFAULT_BROWSER_DIALOG"
        const val LAUNCH_FROM_FAVORITES_WIDGET = "LAUNCH_FROM_FAVORITES_WIDGET"
        const val LAUNCH_FROM_NOTIFICATION_PIXEL_NAME = "LAUNCH_FROM_NOTIFICATION_PIXEL_NAME"
        const val OPEN_IN_CURRENT_TAB_EXTRA = "OPEN_IN_CURRENT_TAB_EXTRA"
        const val SELECTED_TEXT_EXTRA = "SELECTED_TEXT_EXTRA"
        const val SOURCE_TAB_ID_EXTRA = "SOURCE_TAB_ID_EXTRA"
        private const val LAUNCH_FROM_INTERSTITIAL_EXTRA = "INTERSTITIAL_SCREEN_EXTRA"
        const val OPEN_EXISTING_TAB_ID_EXTRA = "OPEN_EXISTING_TAB_ID_EXTRA"
        const val OPEN_EXISTING_TAB_FALLBACK_URL_EXTRA = "OPEN_EXISTING_TAB_FALLBACK_URL_EXTRA"

        const val LAUNCH_FROM_EXTERNAL_EXTRA = "LAUNCH_FROM_EXTERNAL_EXTRA"

        const val LAUNCHING_APP_PACKAGE_EXTRA = "LAUNCHING_APP_PACKAGE_EXTRA"

        /**
         * Stamped by entry points that must reach BrowserActivity in [BrowserMode.REGULAR].
         */
        const val LAUNCH_REQUIRES_REGULAR_MODE = "LAUNCH_REQUIRES_REGULAR_MODE"

        /**
         * The [BrowserMode] name the intent's tab must open in. Unlike [LAUNCH_REQUIRES_REGULAR_MODE], the intent is dropped
         * if that mode is unavailable.
         */
        const val LAUNCH_TARGET_MODE = "LAUNCH_TARGET_MODE"
        private const val IN_APP_NAVIGATION_EXTRA = "IN_APP_NAVIGATION_EXTRA"

        /**
         * The [BrowserLaunchSource], pre-mapped to its [LaunchSourceValues] pixel string. Read by
         * [AppReturnPixelSender] for the `m_app_return` pixel's `launch_source` param.
         */
        const val LAUNCH_SOURCE_PIXEL_VALUE = "LAUNCH_SOURCE_PIXEL_VALUE"

        private const val IDLE_RETURN_FIRST_FRAME_TIMEOUT_MS = 500L
        private const val OPEN_DUCK_CHAT = "OPEN_DUCK_CHAT_EXTRA"
        const val OPEN_DUCK_CHAT_HISTORY = "OPEN_DUCK_CHAT_HISTORY_EXTRA"
        private const val DUCK_CHAT_CONTEXTUAL = "DUCK_CHAT_CONTEXTUAL_EXTRA"
        private const val DUCK_CHAT_TEXT_SELECTION = "DUCK_CHAT_TEXT_SELECTION_EXTRA"
        private const val DUCK_CHAT_ENTRY_POINT_EXTRA = "DUCK_CHAT_ENTRY_POINT_EXTRA"
        private const val CLOSE_DUCK_CHAT = "CLOSE_DUCK_CHAT_EXTRA"
        private const val DUCK_CHAT_URL = "DUCK_CHAT_URL"
        private const val DUCK_CHAT_SESSION_ACTIVE = "DUCK_CHAT_SESSION_ACTIVE"
        private const val DUCK_CHAT_FORCE_IMAGE_GENERATION = "DUCK_CHAT_FORCE_IMAGE_GENERATION"
        private const val DUCK_CHAT_VOICE = "DUCK_CHAT_VOICE"
        private const val NATIVE_INPUT_LAUNCH_ACTION_EXTRA = "NATIVE_INPUT_LAUNCH_ACTION_EXTRA"
        private const val DUCK_CHAT_OVERRIDE_MODEL_ID = "DUCK_CHAT_OVERRIDE_MODEL_ID"
        private const val DUCK_CHAT_ATTACHMENTS_TOKEN = "DUCK_CHAT_ATTACHMENTS_TOKEN"

        private const val MAX_ACTIVE_TABS = 40
        private const val KEY_TAB_PAGER_STATE = "tabPagerState"
        private const val KEY_SAVED_BROWSER_MODE = "savedBrowserMode"

        private const val KEY_PENDING_MODE_SWITCH = "pendingModeSwitch"

        private const val DISABLE_SWIPING_DELAY = 1000L

        private const val DELETED_TAB_COUNT_EXTRA = "DELETED_TAB_COUNT_EXTRA"
    }

    inner class BrowserStateRenderer {
        private var lastSeenBrowserState: BrowserViewModel.ViewState? = null
        private var processedOriginalIntent = false

        fun renderBrowserViewState(viewState: BrowserViewModel.ViewState) {
            renderIfChanged(viewState, lastSeenBrowserState) {
                lastSeenBrowserState = viewState

                if (viewState.hideWebContent) {
                    hideWebContent()
                } else {
                    showWebContent()
                }

                if (swipingTabsFeature.isEnabled) {
                    if (!viewState.isTabSwipingEnabled) {
                        lifecycleScope.launch {
                            // delay disabling of the swiping to allow the swipe animation to finish
                            delay(DISABLE_SWIPING_DELAY)
                            tabPagerSwipeGate.allowedByBrowser = false
                        }
                    } else {
                        tabPagerSwipeGate.allowedByBrowser = true
                    }
                }
            }
        }

        private fun showWebContent() {
            logcat { "BrowserActivity can now start displaying web content. instance state is $instanceStateBundles" }
            configureObservers()
            binding.clearingInProgressView.gone()

            pendingModeSwitch?.let { pending ->
                logcat(INFO) { "Action deferred across mode-switch recreate; handling now" }
                pendingModeSwitch = null
                processedOriginalIntent = true
                switchModeThen(pending.targetMode, pending.action, pending.source)
                return
            }

            if (lastIntent != null) {
                logcat(INFO) { "There was a deferred intent to process; handling now" }
                launchNewSearchOrQuery(lastIntent)
                lastIntent = null
                return
            }

            if (!processedOriginalIntent && instanceStateBundles?.originalInstanceState == null && !intent.launchedFromRecents) {
                logcat(INFO) { "Original instance state is null, so will inspect intent for actions to take. $intent" }
                launchNewSearchOrQuery(intent)
                processedOriginalIntent = true
            }
        }
    }

    private fun initializeTabs(savedInstanceState: Bundle?) {
        lifecycleScope.launch {
            val tabRestorationFixEnabled = withContext(dispatcherProvider.io()) {
                androidBrowserConfigFeature.tabStateRestorationFix().isEnabled()
            }
            if (swipingTabsFeature.isEnabled) {
                tabManager.registerCallbacks(
                    onTabsUpdated = {
                        onTabsUpdated(it, savedInstanceState, tabRestorationFixEnabled)
                    },
                )

                tabPager.adapter = tabPagerAdapter
                tabPager.registerOnPageChangeCallback(onTabPageChangeListener)
                tabPager.setPageTransformer(
                    MarginPageTransformer(
                        resources.getDimension(com.duckduckgo.mobile.android.R.dimen.keyline_1)
                            .toPx()
                            .toInt(),
                    ),
                )

                configureViewPagerForSystemAutofill(tabPager)

                if (!tabRestorationFixEnabled) {
                    savedInstanceState?.getBundle(KEY_TAB_PAGER_STATE)?.let {
                        tabPagerAdapter.restore(it)
                    }
                }
            }

            binding.fragmentContainer.isVisible = !swipingTabsFeature.isEnabled
            tabPager.isVisible = swipingTabsFeature.isEnabled

            if (swipingTabsFeature.isEnabled) {
                // LiveData observers are restarted on each showWebContent() call; we want to subscribe to
                // flows only once, so a separate initialization is necessary
                configureFlowCollectors()
            }
        }
    }

    private fun configureViewPagerForSystemAutofill(viewPager: ViewPager2) {
        lifecycleScope.launch {
            val applyAutofillFix =
                withContext(dispatcherProvider.io()) {
                    swipingTabsFeature.applyAutofillFixEnabled()
                }

            // Configure the internal RecyclerView - wait for layout to complete
            if (applyAutofillFix) {
                logcat(VERBOSE) { "Applying autofill fix to ViewPager2" }

                viewPager.post {
                    (viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView)?.let {
                        it.importantForAutofill = IMPORTANT_FOR_AUTOFILL_YES
                    }
                }
            }
        }
    }

    private val Intent.launchedFromRecents: Boolean
        get() = (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY

    private fun canShowFeedbackDialog(): Boolean = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private fun showAppEnjoymentDialog(promptCount: PromptCount) {
        if (!canShowFeedbackDialog()) return

        TextAlertDialogBuilder(this)
            .setTitle(R.string.appEnjoymentDialogTitle)
            .setMessage(R.string.appEnjoymentDialogMessage)
            .setCancellable(true)
            .setPositiveButton(R.string.appEnjoymentDialogPositiveButton)
            .setNegativeButton(R.string.appEnjoymentDialogNegativeButton)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onUserSelectedAppIsEnjoyed(promptCount)
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onUserSelectedAppIsNotEnjoyed(promptCount)
                    }

                    override fun onDialogShown() {
                        viewModel.onAppEnjoymentDialogShown(promptCount)
                    }

                    override fun onDialogCancelled() {
                        viewModel.onUserCancelledAppEnjoymentDialog(promptCount)
                    }
                },
            ).show()
    }

    private fun showAppRatingDialog(promptCount: PromptCount) {
        if (!canShowFeedbackDialog()) return

        TextAlertDialogBuilder(this)
            .setTitle(R.string.rateAppDialogTitle)
            .setMessage(R.string.rateAppDialogMessage)
            .setCancellable(true)
            .setPositiveButton(R.string.rateAppDialogPositiveButton)
            .setNegativeButton(R.string.rateAppDialogNegativeButton)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onUserSelectedToRateApp(promptCount)
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onUserDeclinedToRateApp(promptCount)
                    }

                    override fun onDialogShown() {
                        viewModel.onAppRatingDialogShown(promptCount)
                    }

                    override fun onDialogCancelled() {
                        viewModel.onUserCancelledRateAppDialog(promptCount)
                    }
                },
            ).show()
    }

    private fun showGiveFeedbackDialog(promptCount: PromptCount) {
        if (!canShowFeedbackDialog()) return

        TextAlertDialogBuilder(this)
            .setTitle(R.string.giveFeedbackDialogTitle)
            .setMessage(R.string.giveFeedbackDialogMessage)
            .setCancellable(true)
            .setPositiveButton(R.string.giveFeedbackDialogPositiveButton)
            .setNegativeButton(R.string.giveFeedbackDialogNegativeButton)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onUserSelectedToGiveFeedback(promptCount)
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onUserDeclinedToGiveFeedback(promptCount)
                    }

                    override fun onDialogShown() {
                        viewModel.onGiveFeedbackDialogShown(promptCount)
                    }

                    override fun onDialogCancelled() {
                        viewModel.onUserCancelledGiveFeedbackDialog(promptCount)
                    }
                },
            ).show()
    }

    private fun hideWebContent() {
        logcat { "Hiding web view content" }
        removeObservers()
        binding.clearingInProgressView.show()
    }

    private fun launchPlayStore() {
        playStoreUtils.launchPlayStore()
    }

    private fun onMoveToTabRequested(index: Int) {
        tabPager.post {
            tabPagerAdapter.currentTabIndex = index
            tabPagerAdapter.getTabIdAtPosition(index)?.let { newTabTransitionCoordinator.onTabShowing(it, tabPager) }
            tabPager.setCurrentItem(index, false)
        }
    }

    private fun onMoveToTabRequested(tabId: String) {
        tabPager.post {
            // Resolved at post time because the adapter may already hold a newer tab list than the one the selection was combined with.
            val index = tabPagerAdapter.getPositionOfTab(tabId).takeIf { it != -1 } ?: return@post
            tabPagerAdapter.currentTabIndex = index
            newTabTransitionCoordinator.onTabShowing(tabId, tabPager)
            tabPager.setCurrentItem(index, false)
        }
    }

    private fun onTabPageSwiped(newPosition: Int) {
        currentTab?.onTabSwipedAway()
        viewModel.onTabsSwiped()

        lifecycleScope.launch {
            val tabId = tabPagerAdapter.getTabIdAtPosition(newPosition)
            if (tabId != null) {
                val tab = tabManager.getTabById(tabId)
                duckAiEntryCallback.value.onTabSwiped(tabId, tab?.url)
                tabManager.switchToTab(tabId)
            }
        }
    }

    private fun onTabsUpdated(
        updatedTabIds: List<TabModel>,
        savedInstanceState: Bundle?,
        tabRestorationFixEnabled: Boolean,
    ) {
        newTabTransitionCoordinator.onTabsChanged(updatedTabIds.map { it.tabId }, tabPager)
        tabPagerAdapter.onTabsUpdated(updatedTabIds)

        if (tabRestorationFixEnabled) {
            savedInstanceState?.getBundle(KEY_TAB_PAGER_STATE)?.let {
                tabPagerAdapter.restore(it)
            }
            savedInstanceState?.remove(KEY_TAB_PAGER_STATE)
        }
    }

    fun launchNewTab(
        query: String? = null,
        sourceTabId: String? = null,
        skipHome: Boolean = false,
        isExternal: Boolean = false,
        browserMode: BrowserMode = currentBrowserMode,
        inputModeTarget: InputMode? = null,
        animated: Boolean = false,
        launchingAppPackage: String? = null,
    ) {
        if (inputModeTarget == InputMode.SEARCH) {
            isDuckChatVisible = false
        }
        switchModeThen(
            browserMode,
            PendingAction.OpenNewTab(query, sourceTabId, skipHome, isExternal, inputModeTarget, launchingAppPackage),
            BrowserModeSwitchSource.NEW_TAB,
            animated,
        )
    }

    /**
     * Switches to [targetMode] (in either direction) and then runs [action]. If [targetMode] is
     * already current, the action runs immediately. Otherwise switchToMode — a synchronous mutation
     * of the app-scoped mode holder — recreates the activity in the target mode (see
     * [observeBrowserModeChanges]), cancelling [lifecycleScope], so the action is stashed in
     * [pendingModeSwitch], carried across the recreate via [onSaveInstanceState], and replayed by
     * [BrowserStateRenderer.showWebContent].
     *
     * The replay calls this same method, so it is self-correcting: on the recreated instance the
     * mode matches and the action runs; were it ever to run before the recreate, it simply re-stashes.
     *
     * @param source The UI origin of the switch, reported on the mode-switched pixel.
     * @param animated Whether a new tab opened by [action] grows in. Only when no switch is needed: a switch recreates the activity.
     */
    private fun switchModeThen(
        targetMode: BrowserMode,
        action: PendingAction,
        source: BrowserModeSwitchSource,
        animated: Boolean = false,
    ) {
        if (targetMode == currentBrowserMode) {
            runAction(action, animated)
            return
        }
        if (viewModel.switchToMode(targetMode, source)) {
            pendingModeSwitch = PendingModeSwitch(targetMode, action, source)
        } else if (action is PendingAction.ProcessIntent && action.intent.getStringExtra(LAUNCH_TARGET_MODE) != null) {
            // Switch rejected. An intent bound to a mode never runs in the other one.
            skipIntent()
        } else {
            // Switch rejected (e.g. Fire mode unavailable); run the action in the current mode.
            runAction(action)
        }
    }

    private fun runAction(
        action: PendingAction,
        animated: Boolean = false,
    ) {
        when (action) {
            // Security invariant: a carried Intent is only ever *consumed* here (its extras read by
            // processIntent), never re-launched via startActivity/startService. Launching an Intent
            // sourced from our (externally reachable) launch Intent would be an intent-redirection
            // sink — see https://developer.android.com/privacy-and-security/risks/intent-redirection.
            // Any future PendingAction that needs to launch a target must allowlist it first.
            is PendingAction.ProcessIntent -> processIntent(action.intent)
            is PendingAction.OpenNewTab -> openNewTabInCurrentMode(
                action.query,
                action.sourceTabId,
                action.skipHome,
                action.isExternal,
                action.inputModeTarget,
                newTabTransition = if (animated) startNewTabTransition() else null,
                launchingAppPackage = action.launchingAppPackage,
            )
            is PendingAction.OpenExistingTab -> openExistingTab(action.tabId)
        }
    }

    private fun openNewTabInCurrentMode(
        query: String?,
        sourceTabId: String?,
        skipHome: Boolean,
        isExternal: Boolean,
        inputModeTarget: InputMode? = null,
        newTabTransition: PendingNewTabTransition? = null,
        launchingAppPackage: String? = null,
        nativeInputLaunch: NativeInputLaunch? = null,
        duckChatTextSelection: String? = null,
        duckChatFiles: List<Uri> = emptyList(),
        duckChatAttachments: DuckChatLaunch.Attachments? = null,
    ) {
        val landingId = onIntentOpening()
        lifecycleScope.launch {
            if (swipingTabsFeature.isEnabled) {
                val tabId = tabManager.openNewTab(query, sourceTabId, skipHome)
                onIntentLanded(tabId, landingId)
                newTabTransition?.let { registerNewTabTransition(tabId, it) }
                if (isExternal) {
                    externalLaunchTabIds.add(tabId)
                    launchingAppPackage?.let { launchingAppPackages[tabId] = it }
                }
                // Stash before the tab-list observer fires and TabPagerAdapter builds the fragment, so
                // the target is available at createFragment (mirrors externalLaunchTabIds above).
                if (inputModeTarget != null) {
                    pendingInputModeTargets[tabId] = inputModeTarget
                }
                if (nativeInputLaunch != null) {
                    pendingNativeInputLaunches[tabId] = nativeInputLaunch
                }
                if (duckChatTextSelection != null || duckChatFiles.isNotEmpty()) {
                    pendingDuckChatAttachments[tabId] = duckChatTextSelection to duckChatFiles
                }
                if (duckChatAttachments != null) {
                    pendingDuckChatAttachmentsLaunches[tabId] = duckChatAttachments
                }
            } else {
                val tabId = viewModel.onNewTabRequested()
                onIntentLanded(tabId, landingId)
                newTabTransition?.let { registerNewTabTransition(tabId, it) }
                if (inputModeTarget != null) {
                    pendingInputModeTargets[tabId] = inputModeTarget
                }
                if (nativeInputLaunch != null) {
                    pendingNativeInputLaunches[tabId] = nativeInputLaunch
                }
            }
        }
    }

    fun openInNewTab(
        query: String,
        sourceTabId: String?,
        animated: Boolean = false,
    ) {
        val newTabTransition = if (animated) startNewTabTransition() else null
        lifecycleScope.launch {
            val tabId = viewModel.onOpenInNewTabRequested(query = query, sourceTabId = sourceTabId)
            newTabTransition?.let { registerNewTabTransition(tabId, it) }
        }
    }

    fun openMessageInNewTab(
        message: Message,
        sourceTabId: String?,
    ) {
        val newTabTransition = startNewTabTransition()
        openMessageInNewTabJob =
            lifecycleScope.launch {
                if (swipingTabsFeature.isEnabled) {
                    // Set the pending message BEFORE creating the tab to avoid race conditions
                    if (sourceTabId != null) {
                        tabPagerAdapter.setMessageForNewFragment(sourceTabId, message)
                    }
                    val tabId = tabManager.openNewTab(sourceTabId = sourceTabId)
                    newTabTransition?.let { registerNewTabTransition(tabId, it) }
                } else {
                    val tabId = viewModel.onNewTabRequested(sourceTabId = sourceTabId)
                    // This tab is added here rather than through selectTab, so its transition starts here too.
                    newTabTransition?.let { registerNewTabTransition(tabId, it) }
                    newTabTransitionCoordinator.onTabShowing(tabId, binding.fragmentContainer)
                    val fragment = openNewTab(tabId, null, false, intent?.getBooleanExtra(LAUNCH_FROM_EXTERNAL_EXTRA, false) ?: false)
                    fragment.messageFromPreviousTab = message
                }
            }
    }

    /**
     * Leaves a Duck.ai chat for Search without closing it: lands on an open New Tab Page, or a new one, with the input on Search.
     */
    fun openSearchNewTabPage() {
        lifecycleScope.launch {
            val emptyTabId = viewModel.findEmptyNewTabPageTabId()
            if (emptyTabId == null) {
                launchNewTab(inputModeTarget = InputMode.SEARCH, animated = true)
                return@launch
            }
            isDuckChatVisible = false
            // Swiping tabs tag their fragments by adapter id, so the tab id is matched on the fragment itself.
            val fragment = supportFragmentManager.fragments.filterIsInstance<BrowserTabFragment>().firstOrNull { it.tabId == emptyTabId }
            if (fragment == null) pendingInputModeTargets[emptyTabId] = InputMode.SEARCH else fragment.armInputModeTarget(InputMode.SEARCH)
            openExistingTab(emptyTabId)
        }
    }

    fun openExistingTab(tabId: String) =
        lifecycleScope.launch {
            if (swipingTabsFeature.isEnabled) {
                tabManager.switchToTab(tabId)
            } else {
                viewModel.onTabSelected(tabId)
            }
        }

    fun openExistingTabInMode(mode: BrowserMode, tabId: String, source: BrowserModeSwitchSource) =
        switchModeThen(mode, PendingAction.OpenExistingTab(tabId), source)

    fun onEditModeChanged(isInEditMode: Boolean) {
        viewModel.onOmnibarEditModeChanged(isInEditMode)
    }

    private data class CombinedInstanceState(
        val originalInstanceState: Bundle?,
        val newInstanceState: Bundle?,
    )

    private fun showSetAsDefaultBrowserDialog() {
        val dialog = DefaultBrowserBottomSheetDialog(context = this)
        dialog.eventListener =
            object : EventListener {
                override fun onShown() {
                    viewModel.onSetDefaultBrowserDialogShown()
                }

                override fun onCanceled() {
                    viewModel.onSetDefaultBrowserDialogCanceled()
                }

                override fun onSetBrowserButtonClicked() {
                    viewModel.onSetDefaultBrowserConfirmationButtonClicked()
                }

                override fun onDoNotAskAgainButtonClicked() {
                    viewModel.onSetDefaultBrowserDoNotAskAgainButtonClicked()
                }
            }
        dialog.show()
        setAsDefaultBrowserDialog = dialog
    }

    private fun dismissSetAsDefaultBrowserDialog() {
        setAsDefaultBrowserDialog?.dismiss()
        setAsDefaultBrowserDialog = null
    }

    private fun showSystemDefaultAppsActivity(intent: Intent) {
        try {
            startDefaultAppsSystemActivityForResult.launch(intent)
        } catch (ex: Exception) {
            logcat(ERROR) { ex.asLog() }
        }
    }

    private fun showSystemDefaultBrowserDialog(intent: Intent) {
        try {
            startDefaultBrowserSystemDialogForResult.launch(intent)
            viewModel.onSystemDefaultBrowserDialogShown()
        } catch (ex: Exception) {
            logcat(ERROR) { ex.asLog() }
        }
    }

    private fun bindMockupToolbars() {
        val isAddressBarRebrandEnabled = appBrandDesignUpdateToggles.addressBar().isEnabled()
        val rebrandInputRadius = resources.getDimension(CommonR.dimen.rebrandInputRadius)
        val legacyInputRadius = resources.getDimension(CommonR.dimen.largeShapeCornerRadius)

        when (settingsDataStore.omnibarType) {
            OmnibarType.SINGLE_TOP, OmnibarType.SPLIT -> {
                binding.bottomMockupToolbar.appBarLayoutMockup.gone()
                omnibarToolbarMockupBinding = binding.topMockupToolbar
                applyAddressBarRebrandRadius(
                    isAddressBarRebrandEnabled,
                    rebrandInputRadius,
                    legacyInputRadius,
                    omnibarToolbarMockupBinding.mockOmniBarContainerShadow,
                    omnibarToolbarMockupBinding.omniBarContainerMockup,
                )

                if (!duckAiFeatureState.showOmnibarShortcutOnNtpAndOnFocus.value) {
                    omnibarToolbarMockupBinding.aiChatIconMockup.isVisible = false
                }

                omnibarToolbarMockupBinding.mockOmniBarContainerShadow.addBottomShadow()

                if (settingsDataStore.omnibarType == OmnibarType.SPLIT) {
                    binding.topMockupToolbar.tabsMenu.gone()
                    binding.topMockupToolbar.browserMenu.gone()
                    binding.topMockupToolbar.fireIconMenu.gone()
                    binding.navigationBarMockup.root.show()
                }
            }

            OmnibarType.SINGLE_BOTTOM -> {
                binding.topMockupToolbar.appBarLayoutMockup.gone()
                omnibarToolbarMockupBottomBinding = binding.bottomMockupToolbar
                applyAddressBarRebrandRadius(
                    isAddressBarRebrandEnabled,
                    rebrandInputRadius,
                    legacyInputRadius,
                    omnibarToolbarMockupBottomBinding.mockOmniBarContainerShadow,
                    omnibarToolbarMockupBottomBinding.omniBarContainerMockup,
                )

                if (!duckAiFeatureState.showOmnibarShortcutOnNtpAndOnFocus.value) {
                    omnibarToolbarMockupBottomBinding.aiChatIconMockup.isVisible = false
                }

                omnibarToolbarMockupBottomBinding.mockOmniBarContainerShadow.addBottomShadow()
            }
        }
    }

    private fun checkForLanscapeOrientation() {
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            viewModel.sendPixelEventForLandscapeOrientation()
        }
    }
}

// Temporary class to keep track of latest visited tabs, keeping unique ids.
private class TabList : ArrayList<String>() {
    override fun add(element: String): Boolean {
        if (this.contains(element)) {
            this.remove(element)
        }
        return super.add(element)
    }
}
