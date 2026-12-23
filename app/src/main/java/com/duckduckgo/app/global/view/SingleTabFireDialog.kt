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

package com.duckduckgo.app.global.view

import android.animation.Animator
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.provider.Settings
import android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ReplacementSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.graphics.withTranslation
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.airbnb.lottie.RenderMode
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.SheetFireSingleTabBinding
import com.duckduckgo.app.firebutton.DataClearingSettingsScreenNoParams
import com.duckduckgo.app.global.view.SingleTabFireDialogViewModel.Command
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.view.dialog.applyRebrandBottomSheetSpacing
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.setAndPropagateUpFitsSystemWindows
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.utils.FragmentViewModelFactory
import com.duckduckgo.common.utils.extensions.preventWidows
import com.duckduckgo.dataclearing.api.fire.FireDialog
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin.InactiveTabs
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt
import com.duckduckgo.mobile.android.R as CommonR
import com.google.android.material.R as MaterialR

private const val ANIMATION_MAX_SPEED = 1.4f
private const val ANIMATION_SPEED_INCREMENT = 0.15f
private const val BOTTOM_SHEET_MAX_WIDTH_DP = 640
private const val NO_MAX_WIDTH = -1
private const val ARG_ORIGIN = "origin"
private const val ARG_TAB_ID = "tabId"
private const val ARG_SELECTED_CHAT_URLS = "selectedChatUrls"
private const val ARG_CHAT_URL = "chatUrl"
private const val ARG_INACTIVE_TAB_IDS = "inactiveTabIds"
private const val ARG_INACTIVE_TABS_SOURCE = "inactiveTabsSource"
internal const val ORIGIN_BROWSER = "Browser"
internal const val ORIGIN_SETTINGS = "Settings"
internal const val ORIGIN_TAB_SWITCHER = "TabSwitcher"
internal const val ORIGIN_DUCK_AI_CONTEXTUAL_CHAT = "DuckAiContextualChat"
internal const val ORIGIN_HATCH = "Hatch"
internal const val ORIGIN_CHAT_HISTORY = "ChatHistory"
internal const val ORIGIN_CHAT_AUTOCOMPLETE = "ChatAutocomplete"
internal const val ORIGIN_INACTIVE_TABS = "InactiveTabs"
private const val ICON_PLACEHOLDER = "\uFFFC"

@InjectWith(FragmentScope::class)
class SingleTabFireDialog : BottomSheetDialogFragment(), FireDialog {
    @Inject lateinit var settingsDataStore: SettingsDataStore

    @Inject lateinit var appBuildConfig: AppBuildConfig

    @Inject lateinit var clearDataAction: ClearDataAction

    @Inject lateinit var viewModelFactory: FragmentViewModelFactory

    @Inject lateinit var globalActivityStarter: GlobalActivityStarter

    private val viewModel: SingleTabFireDialogViewModel by lazy {
        ViewModelProvider(this, viewModelFactory)[SingleTabFireDialogViewModel::class.java]
    }

    private var _binding: SheetFireSingleTabBinding? = null
    private val binding get() = _binding!!

    private val accelerateAnimatorUpdateListener = object : ValueAnimator.AnimatorUpdateListener {
        override fun onAnimationUpdate(animation: ValueAnimator) {
            _binding?.fireAnimationView?.let {
                it.speed += ANIMATION_SPEED_INCREMENT
                if (it.speed > ANIMATION_MAX_SPEED) {
                    it.removeUpdateListener(this)
                }
            }
        }
    }

    private var animationEnabled = false
    private var canFinish = false
    private var pendingFragmentResultEvent: String? = null

    override fun show(fragmentManager: FragmentManager, tag: String?) {
        // FragmentManager.commit() inside DialogFragment.show() throws after onSaveInstanceState.
        // Callers may invoke show() across a coroutine suspension; skip silently if state is saved.
        if (fragmentManager.isStateSaved) return
        super.show(fragmentManager, tag)
    }

    override fun onAttach(context: Context) {
        AndroidSupportInjection.inject(this)
        super.onAttach(context)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return BottomSheetDialog(requireContext(), CommonR.style.Widget_DuckDuckGo_FireDialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = SheetFireSingleTabBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.fireDialogRootView.applyRebrandBottomSheetSpacing(
            header = binding.fireIcon,
            title = binding.dialogTitle,
            messages = listOf(binding.dialogSubtitle),
            buttons = binding.buttonsContainer,
            secondary = listOf(binding.deleteAllSecondaryButton),
            content = binding.headerContainer.parent as ViewGroup,
            sections = listOf(binding.headerContainer, binding.buttonsContainer),
        )
        super.onViewCreated(view, savedInstanceState)

        viewModel.setOrigin(readOriginFromArguments())

        setupLayout()
        configureBottomSheet()
        observeViewModel()

        if (appBuildConfig.sdkInt < 30) {
            dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        }

        removeTopPadding()
        addBottomPaddingToButtons()

        // A single Duck.ai chat delete confirms without the burn animation, as on iOS.
        animationEnabled = isAnimationEnabled() && readOriginFromArguments() !is FireDialogProvider.FireDialogOrigin.ChatAutocomplete
        canFinish = !animationEnabled
        if (animationEnabled) {
            configureFireAnimationView()
        }
    }

    override fun onCancel(dialog: DialogInterface) {
        super.onCancel(dialog)
        viewModel.onCancel()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setupLayout() {
        binding.deleteAllPrimaryButton.setOnClickListener {
            hideDialog()
            dispatchDeleteAll()
        }
        binding.deleteAllSecondaryButton.setOnClickListener {
            hideDialog()
            dispatchDeleteAll()
        }
        binding.deleteThisTabButton.setOnClickListener {
            hideDialog()
            viewModel.onDeleteThisTabClicked()
        }
        binding.dataClearingSettingsButton.setOnClickListener {
            globalActivityStarter.start(requireContext(), DataClearingSettingsScreenNoParams)
            viewModel.onCancel()
        }
    }

    private fun dispatchDeleteAll() {
        when (arguments?.getString(ARG_ORIGIN)) {
            ORIGIN_CHAT_HISTORY -> viewModel.onDeleteSelectedChatsClicked()
            ORIGIN_CHAT_AUTOCOMPLETE -> viewModel.onDeleteSingleChatClicked()
            ORIGIN_INACTIVE_TABS -> viewModel.onDeleteInactiveTabsClicked()
            else -> viewModel.onDeleteAllClicked()
        }
    }

    private fun configureBottomSheet() {
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            maxWidth = BOTTOM_SHEET_MAX_WIDTH_DP.toPx()
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.viewState.collectLatest { state ->
                    if (state is SingleTabFireDialogViewModel.ViewState.Loaded) {
                        render(state)
                    }
                }
            }
        }

        viewModel.commands()
            .onEach { handleCommand(it) }
            .launchIn(viewLifecycleOwner.lifecycleScope)
    }

    private fun handleCommand(command: Command) {
        when (command) {
            is Command.PlayAnimation -> {
                if (animationEnabled) {
                    playAnimation()
                } else {
                    canFinish = true
                }
            }
            is Command.ClearingComplete -> onClearAllEvent(ClearAllEvent.ClearingFinished)
            is Command.OnShow -> sendFragmentResult(FireDialog.EVENT_ON_SHOW)
            is Command.OnCancel -> {
                sendFragmentResult(FireDialog.EVENT_ON_CANCEL, arguments?.getString(ARG_ORIGIN))
                dismissAllowingStateLoss()
            }
            is Command.OnClearStarted -> {
                if (viewModel.shouldRestartAfterClearing) {
                    sendFragmentResult(FireDialog.EVENT_ON_CLEAR_STARTED)
                } else {
                    sendFragmentResult(FireDialog.EVENT_CLEAR_WITHOUT_RESTART_STARTED)
                }
            }
            is Command.OnFireTabsClearComplete -> {
                pendingFragmentResultEvent = FireDialog.EVENT_ON_FIRE_TABS_CLEARING_COMPLETE
                onClearAllEvent(ClearAllEvent.ClearingFinished)
            }
            is Command.OnSingleTabClearComplete -> {
                pendingFragmentResultEvent = FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_COMPLETE
                onClearAllEvent(ClearAllEvent.ClearingFinished)
            }
            is Command.OnChatClearComplete -> {
                pendingFragmentResultEvent = FireDialog.EVENT_ON_CHAT_CLEAR_COMPLETE
                onClearAllEvent(ClearAllEvent.ClearingFinished)
            }
            is Command.OnSingleTabClearFeatureNotSupported -> {
                pendingFragmentResultEvent = FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_FEATURE_NOT_SUPPORTED
                onClearAllEvent(ClearAllEvent.ClearingFinished)
            }
            is Command.OnSingleTabClearError -> {
                pendingFragmentResultEvent = FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_ERROR
                onClearAllEvent(ClearAllEvent.ClearingFinished)
            }
        }
    }

    private fun sendFragmentResult(event: String, origin: String? = null) {
        parentFragmentManager.setFragmentResult(
            FireDialog.REQUEST_KEY,
            Bundle().apply {
                putString(FireDialog.RESULT_KEY_EVENT, event)
                origin?.let { putString(FireDialog.RESULT_KEY_ORIGIN, it) }
            },
        )
    }

    private fun render(state: SingleTabFireDialogViewModel.ViewState.Loaded) {
        if (state.stateData.isFirePictogramVisible) {
            binding.fireIcon.setAnimation(R.raw.fire_dialog_animation_brand_design)
            binding.fireIcon.playAnimation()
        } else {
            binding.fireIcon.gone()
        }

        binding.dialogTitle.text = when (val source = state.stateData.titleSource) {
            is SingleTabFireDialogViewModel.TitleSource.Static -> requireContext().getString(source.resId)
            is SingleTabFireDialogViewModel.TitleSource.Plural ->
                resources.getQuantityString(source.pluralsId, source.count, source.count)
        }

        if (state.isDeleteThisTabButtonVisible) {
            binding.deleteThisTabButton.show()
            if (state.stateData.isDuckAiTab) {
                binding.deleteThisTabButton.text = requireContext().getString(R.string.singleTabFireDialogDeleteChat)
            }
        } else {
            binding.deleteThisTabButton.gone()
        }

        if (state.isDeleteAllButtonVisible) {
            if (state.isDeleteThisTabButtonVisible) {
                binding.deleteAllSecondaryButton.show()
                binding.deleteAllPrimaryButton.gone()
            } else {
                binding.deleteAllPrimaryButton.show()
                binding.deleteAllSecondaryButton.gone()
            }
            if (state.isInChatSelectionMode) {
                binding.deleteAllPrimaryButton.text =
                    requireContext().getString(R.string.singleTabFireDialogDeleteChats)
            } else if (state.isSingleChatDeletion || state.isInactiveTabsDeletion) {
                binding.deleteAllPrimaryButton.text =
                    requireContext().getString(com.duckduckgo.mobile.android.R.string.delete)
            }
        } else {
            binding.deleteAllPrimaryButton.gone()
            binding.deleteAllSecondaryButton.gone()
        }

        val subtitleParts = buildList<CharSequence> {
            if (state.isSiteDataSubtitleVisible) {
                add(getString(R.string.singleTabFireDialogSubtitleSiteData).preventWidows())
            }
            if (state.isDownloadsSubtitleVisible) {
                add(getString(R.string.singleTabFireDialogSubtitleDownloads).preventWidows())
            }
            if (state.isChatsSubtitleVisible) {
                add(chatsSubtitleWithSettingsIcon())
            }
        }
        if (subtitleParts.isNotEmpty()) {
            binding.dialogSubtitle.text = subtitleParts.reduce { text, part -> TextUtils.concat(text, "\n", part) }
            binding.dialogSubtitle.show()
        } else {
            binding.dialogSubtitle.gone()
        }
        binding.dialogSubtitle.contentDescription = if (state.isChatsSubtitleVisible) {
            getString(R.string.singleTabFireDialogSubtitleChatsNotDeletedTapSettings, getString(R.string.dataClearingActivityTitle))
        } else {
            null
        }
        binding.dataClearingSettingsButton.isVisible = state.isDataClearingSettingsButtonVisible
    }

    private fun chatsSubtitleWithSettingsIcon(): CharSequence {
        val text = getString(R.string.singleTabFireDialogSubtitleChatsNotDeletedTapSettings, ICON_PLACEHOLDER).preventWidows()
        val iconStart = text.indexOf(ICON_PLACEHOLDER)
        if (iconStart < 0) return text
        val size = binding.dialogSubtitle.textSize.roundToInt()
        val icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_customize_16)?.apply {
            setBounds(0, 0, size, size)
        } ?: return text
        return SpannableString(text).apply {
            setSpan(XHeightCenteredIconSpan(icon), iconStart, iconStart + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun removeTopPadding() {
        dialog?.findViewById<View>(MaterialR.id.design_bottom_sheet)?.apply {
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                view.updatePadding(top = 0)
                insets
            }
        }
    }

    private fun addBottomPaddingToButtons() {
        binding.fireDialogRootView.apply {
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                view.updatePadding(bottom = insets.getInsets(Type.systemBars()).bottom)
                insets
            }
        }
    }

    private fun configureFireAnimationView() {
        binding.fireAnimationView.apply {
            setAnimation(settingsDataStore.selectedFireAnimation.resId)
            setAndPropagateUpFitsSystemWindows(false)
            renderMode = RenderMode.SOFTWARE
            enableMergePathsForKitKatAndAbove(true)
        }
    }

    private fun isAnimationEnabled() = settingsDataStore.fireAnimationEnabled && isAnimatorDurationEnabled()

    private fun isAnimatorDurationEnabled(): Boolean {
        val animatorScale = Settings.Global.getFloat(requireContext().contentResolver, ANIMATOR_DURATION_SCALE, 1.0f)
        return animatorScale != 0.0f
    }

    private fun hideDialog() {
        binding.fireDialogRootView.gone()
        binding.dataClearingSettingsButton.gone()
        // lift the 640dp cap so the burn animation fills the screen on tablets
        (dialog as? BottomSheetDialog)?.behavior?.maxWidth = NO_MAX_WIDTH
    }

    private fun playAnimation() {
        dialog?.window?.apply {
            WindowInsetsControllerCompat(this, binding.root).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
            setDimAmount(0f)
        }
        isCancelable = false
        binding.fireAnimationView.show()
        binding.fireAnimationView.playAnimation()
        binding.fireAnimationView.addAnimatorListener(
            object : Animator.AnimatorListener {
                override fun onAnimationRepeat(animation: Animator) {}
                override fun onAnimationCancel(animation: Animator) {}
                override fun onAnimationStart(animation: Animator) {}
                override fun onAnimationEnd(animation: Animator) {
                    onClearAllEvent(ClearAllEvent.AnimationFinished)
                }
            },
        )
    }

    @Synchronized
    private fun onClearAllEvent(event: ClearAllEvent) {
        if (!canFinish && _binding != null) {
            canFinish = true
            if (event is ClearAllEvent.ClearingFinished) {
                binding.fireAnimationView.addAnimatorUpdateListener(accelerateAnimatorUpdateListener)
            } else {
                binding.clearingProgressIndicator.show()
            }
        } else {
            if (viewModel.shouldRestartAfterClearing) {
                val loaded = viewModel.viewState.value as? SingleTabFireDialogViewModel.ViewState.Loaded
                clearDataAction.killAndRestartProcess(
                    notifyDataCleared = false,
                    enableTransitionAnimation = false,
                    deletedTabCount = loaded?.stateData?.tabCount ?: 0,
                )
            } else {
                pendingFragmentResultEvent?.let { sendFragmentResult(it, arguments?.getString(ARG_ORIGIN)) }
                pendingFragmentResultEvent = null

                dismissSingleTabClear()
            }
        }
    }

    private fun dismissSingleTabClear() {
        _binding?.fireAnimationView?.removeAllAnimatorListeners()
        _binding?.fireAnimationView?.removeUpdateListener(accelerateAnimatorUpdateListener)
        _binding?.fireAnimationView?.cancelAnimation()

        dialog?.window?.decorView?.animate()
            ?.alpha(0f)
            ?.setDuration(300)
            ?.withEndAction {
                if (!isAdded) return@withEndAction
                isCancelable = true
                dismissAllowingStateLoss()
            }
            ?.start()
    }

    private sealed class ClearAllEvent {
        data object AnimationFinished : ClearAllEvent()
        data object ClearingFinished : ClearAllEvent()
    }

    private fun readOriginFromArguments(): FireDialogProvider.FireDialogOrigin {
        val tag = arguments?.getString(ARG_ORIGIN) ?: ORIGIN_BROWSER
        return when (tag) {
            ORIGIN_SETTINGS -> FireDialogProvider.FireDialogOrigin.Settings
            ORIGIN_TAB_SWITCHER -> FireDialogProvider.FireDialogOrigin.TabSwitcher
            ORIGIN_DUCK_AI_CONTEXTUAL_CHAT -> FireDialogProvider.FireDialogOrigin.DuckAiContextualChat
            ORIGIN_HATCH -> {
                val tabId = arguments?.getString(ARG_TAB_ID)
                if (tabId != null) {
                    FireDialogProvider.FireDialogOrigin.Hatch(tabId)
                } else {
                    FireDialogProvider.FireDialogOrigin.Browser
                }
            }
            ORIGIN_CHAT_HISTORY -> {
                val urls = arguments?.getStringArrayList(ARG_SELECTED_CHAT_URLS)?.toSet().orEmpty()
                FireDialogProvider.FireDialogOrigin.ChatHistory(selectedChatUrls = urls)
            }
            ORIGIN_CHAT_AUTOCOMPLETE -> {
                val chatUrl = arguments?.getString(ARG_CHAT_URL)
                if (chatUrl != null) {
                    FireDialogProvider.FireDialogOrigin.ChatAutocomplete(chatUrl)
                } else {
                    FireDialogProvider.FireDialogOrigin.Browser
                }
            }
            ORIGIN_INACTIVE_TABS -> {
                InactiveTabs(
                    tabIds = requireArguments().getStringArrayList(ARG_INACTIVE_TAB_IDS).orEmpty(),
                    source = InactiveTabs.Source.valueOf(requireArguments().getString(ARG_INACTIVE_TABS_SOURCE).orEmpty()),
                )
            }
            else -> FireDialogProvider.FireDialogOrigin.Browser
        }
    }

    companion object {
        fun newInstance(origin: FireDialogProvider.FireDialogOrigin): SingleTabFireDialog {
            return SingleTabFireDialog().apply {
                arguments = bundleOf(
                    ARG_ORIGIN to origin.tag(),
                    ARG_TAB_ID to (origin as? FireDialogProvider.FireDialogOrigin.Hatch)?.tabId,
                    ARG_SELECTED_CHAT_URLS to (origin as? FireDialogProvider.FireDialogOrigin.ChatHistory)
                        ?.selectedChatUrls?.let { ArrayList(it) },
                    ARG_CHAT_URL to (origin as? FireDialogProvider.FireDialogOrigin.ChatAutocomplete)?.chatUrl,
                    ARG_INACTIVE_TAB_IDS to (origin as? InactiveTabs)?.tabIds?.let { ArrayList(it) },
                    ARG_INACTIVE_TABS_SOURCE to (origin as? InactiveTabs)?.source?.name,
                )
            }
        }

        private fun FireDialogProvider.FireDialogOrigin.tag(): String = when (this) {
            FireDialogProvider.FireDialogOrigin.Browser -> ORIGIN_BROWSER
            FireDialogProvider.FireDialogOrigin.Settings -> ORIGIN_SETTINGS
            FireDialogProvider.FireDialogOrigin.TabSwitcher -> ORIGIN_TAB_SWITCHER
            FireDialogProvider.FireDialogOrigin.DuckAiContextualChat -> ORIGIN_DUCK_AI_CONTEXTUAL_CHAT
            is FireDialogProvider.FireDialogOrigin.Hatch -> ORIGIN_HATCH
            is FireDialogProvider.FireDialogOrigin.ChatHistory -> ORIGIN_CHAT_HISTORY
            is FireDialogProvider.FireDialogOrigin.ChatAutocomplete -> ORIGIN_CHAT_AUTOCOMPLETE
            is InactiveTabs -> ORIGIN_INACTIVE_TABS
        }
    }
}

/** Centres the icon on the lowercase letters, which make up most of a line; centred on the capitals it reads as sitting high. */
private class XHeightCenteredIconSpan(private val icon: Drawable) : ReplacementSpan() {
    private val xBounds = Rect()

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int = icon.bounds.right

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        paint.getTextBounds("x", 0, 1, xBounds)
        canvas.withTranslation(x, y + xBounds.exactCenterY() - icon.bounds.exactCenterY()) { icon.draw(this) }
    }
}
