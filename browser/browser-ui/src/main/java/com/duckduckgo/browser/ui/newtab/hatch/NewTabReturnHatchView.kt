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

package com.duckduckgo.browser.ui.newtab.hatch

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.AttrRes
import androidx.annotation.DrawableRes
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.browser.api.ui.BrowserScreens.TabSwitcherScreenNoParams
import com.duckduckgo.browser.ui.R
import com.duckduckgo.browser.ui.databinding.ViewNewTabHatchBinding
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.menu.PopupMenu
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.listitem.TwoLineListItem
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ViewScope::class)
class NewTabReturnHatchView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : FrameLayout(context, attrs, defStyle) {

    interface HatchListener {
        fun onHatchPressed()
        fun onIdleReturnSettled()
        fun onBurnTabPressed()
        fun onAfterInactivityPressed()

        // The host shows the "tab closed" snackbar so it can parent it to the activity content
        // (above the floating native input) and anchor it to the omnibar, matching the burn-tab
        // snackbar. onUndo restores the tab; onCommit commits the deletion.
        fun onTabClosed(
            tabId: String,
            onUndo: () -> Unit,
            onCommit: () -> Unit,
        )
    }

    @Inject
    lateinit var viewModelFactory: ViewViewModelFactory

    @Inject
    lateinit var faviconManager: FaviconManager

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var appBrandDesignUpdateToggles: AppBrandDesignUpdateToggles

    private val binding: ViewNewTabHatchBinding by viewBinding()

    private val viewStateJob = ConflatedJob()
    private val faviconJob = ConflatedJob()

    private var hatchHatchListener: HatchListener? = null

    private val viewModel: NewTabReturnHatchViewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[NewTabReturnHatchViewModel::class.java]
    }

    private val popupMenu by lazy {
        PopupMenu(
            layoutInflater = LayoutInflater.from(context),
            resourceId = R.layout.popup_hatch_menu,
            width = resources.getDimensionPixelSize(R.dimen.hatchMenuWidth),
        )
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()

        findViewTreeLifecycleOwner()?.lifecycle?.addObserver(viewModel)

        viewStateJob += viewModel.viewState
            .onEach { render(it) }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope!!)

        viewModel.commands
            .onEach { processCommand(it) }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope!!)

        initPopupMenu()
    }

    private fun processCommand(command: NewTabReturnHatchViewModel.Command) {
        when (command) {
            NewTabReturnHatchViewModel.Command.LaunchTabSwitcher ->
                globalActivityStarter.start(context, TabSwitcherScreenNoParams)

            is NewTabReturnHatchViewModel.Command.ShowTabClosedSnackbar ->
                hatchHatchListener?.onTabClosed(
                    command.tabId,
                    onUndo = { viewModel.onUndoCloseTab(command.tabId) },
                    onCommit = { viewModel.onTabClosedSnackbarDismissed(command.tabId) },
                )
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        findViewTreeLifecycleOwner()?.lifecycle?.removeObserver(viewModel)
        viewStateJob.cancel()
        faviconJob.cancel()
    }

    val tabId: String
        get() = viewModel.viewState.value.tabId

    val targetMode: BrowserMode
        get() = viewModel.viewState.value.mode

    val isDuckChat: Boolean
        get() = viewModel.viewState.value.isDuckChat

    fun render(state: NewTabReturnHatchViewModel.ViewState) {
        faviconJob.cancel()
        if (state.shouldShow) {
            when (state.mode) {
                BrowserMode.FIRE -> {
                    binding.returnHatchSiteTitle.text = context.getString(R.string.newTabReturnHatchFireTabTitle)
                    binding.returnHatchFavicon.setImageResource(resolveThemedDrawableAttr(CommonR.attr.daxDrawableFireWindowPhone))
                }

                BrowserMode.REGULAR -> {
                    binding.returnHatchSiteTitle.text = state.titleOrPlaceholder()
                    if (state.isDuckChat) {
                        if (appBrandDesignUpdateToggles.daxLogo().isEnabled()) {
                            binding.returnHatchFavicon.setImageResource(CommonR.drawable.ic_duck_ai_color_24)
                        } else {
                            binding.returnHatchFavicon.setImageResource(CommonR.drawable.duckduckgo_duckai_96)
                        }
                    } else {
                        faviconJob += viewModel.viewModelScope.launch {
                            faviconManager.loadToViewFromLocalWithRetry(state.tabId, state.url, binding.returnHatchFavicon)
                        }
                    }
                }
            }

            if (state.showTabsButton) {
                binding.returnHatchTabsMenu.count = state.tabs
                binding.returnHatchTabsMenu.show()
            } else {
                binding.returnHatchTabsMenu.gone()
            }
            state.afterInactivityEntry()
            binding.returnHatchRoot.show()
        } else {
            binding.returnHatchRoot.gone()
        }
        if (state.isIdleReturnSettled) hatchHatchListener?.onIdleReturnSettled()
    }

    private fun initPopupMenu() {
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.hatchMenuReturnToTab)) {
            viewModel.onHatchPressed()
            hatchHatchListener?.onHatchPressed()
        }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.hatchMenuCloseTab)) {
            viewModel.closeTab()
        }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.hatchMenuHideShortcut)) {
            viewModel.onDontShowThisPressed()
        }
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.hatchMenuAfterInactivity)) {
            viewModel.onAfterInactivityPressed()
            hatchHatchListener?.onAfterInactivityPressed()
        }
    }

    private fun NewTabReturnHatchViewModel.ViewState.titleOrPlaceholder(): String {
        if (tabTitle.isNotEmpty()) return tabTitle
        if (isDuckChat) return context.getString(R.string.newTabReturnHatchDuckChatPlaceholderTitle)
        if (isSerp) return context.getString(R.string.newTabReturnHatchSerpPlaceholderTitle)
        return tabTitle
    }

    private fun NewTabReturnHatchViewModel.ViewState.afterInactivityEntry() {
        val visibility = if (this.showAfterInactivityEntry) VISIBLE else GONE
        popupMenu.contentView.findViewById<View>(R.id.hatchMenuAfterInactivity).visibility = visibility
        popupMenu.contentView.findViewById<View>(R.id.hatchMenuAfterInactivityTopDivider).visibility = visibility
        if (!this.showAfterInactivityEntry) return

        val summaryText = when (this.afterInactivityDestinationSummary) {
            is NewTabReturnHatchViewModel.AfterInactivityDestinationSummary.TextRes -> context.getString(this.afterInactivityDestinationSummary.resId)
            is NewTabReturnHatchViewModel.AfterInactivityDestinationSummary.Url -> this.afterInactivityDestinationSummary.url
        }
        val hatchMenuAfterInactivity = popupMenu.contentView.findViewById<TwoLineListItem>(R.id.hatchMenuAfterInactivity)
        hatchMenuAfterInactivity.setSecondaryText(summaryText)
        hatchMenuAfterInactivity.contentDescription = context.getString(
            R.string.hatchMenuAfterInactivityContentDescription,
            context.getString(R.string.hatchMenuAfterInactivitySettings),
            summaryText,
        )
    }

    fun setHatchListener(hatchListener: HatchListener) {
        hatchHatchListener = hatchListener
        binding.returnHatchRoot.setOnClickListener {
            hatchHatchListener?.onHatchPressed()
        }
        binding.returnHatchFireButton.setOnClickListener {
            viewModel.onBurnTabPressed()
            hatchHatchListener?.onBurnTabPressed()
        }
        binding.returnHatchOptions.setOnClickListener { view ->
            popupMenu.show(binding.root, view)
        }
        binding.returnHatchTabsMenu.setOnClickListener { view ->
            viewModel.onTabManagerPressed()
        }
    }

    @DrawableRes
    private fun resolveThemedDrawableAttr(
        @AttrRes attr: Int,
    ): Int {
        val typedValue = TypedValue()
        context.theme.resolveAttribute(attr, typedValue, true)
        return typedValue.resourceId
    }
}
