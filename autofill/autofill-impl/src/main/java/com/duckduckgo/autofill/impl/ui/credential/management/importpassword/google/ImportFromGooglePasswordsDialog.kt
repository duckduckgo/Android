/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google

import android.content.Context
import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.ActivityResultLauncher
import androidx.core.os.BundleCompat
import androidx.core.view.isEmpty
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.autofill.api.AutofillImportLaunchSource
import com.duckduckgo.autofill.api.AutofillImportLaunchSource.BookmarksImportPromo
import com.duckduckgo.autofill.api.AutofillImportLaunchSource.PasswordManagementPromo
import com.duckduckgo.autofill.api.AutofillImportLaunchSource.Unknown
import com.duckduckgo.autofill.api.ImportPasswords
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsParams
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsRequest
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsResult
import com.duckduckgo.autofill.api.promotion.PasswordsImportScreenPromotionPlugin
import com.duckduckgo.autofill.impl.R
import com.duckduckgo.autofill.impl.databinding.ContentImportFromGooglePasswordDialogBinding
import com.duckduckgo.autofill.impl.importing.resolvePasswordsKeychainAnimationAsset
import com.duckduckgo.autofill.impl.ui.credential.dialog.animateClosed
import com.duckduckgo.autofill.impl.ui.credential.management.MAX_AUTH_SUPPRESSION
import com.duckduckgo.autofill.impl.ui.credential.management.SuppressesAuthDuringTrips
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.ImportPasswordsPixelSender
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialog.ImportPasswordsDialog.Companion.KEY_IMPORT_SUCCESS
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialog.ImportPasswordsDialog.Companion.KEY_TAB_ID
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialog.ImportPasswordsDialog.Companion.KEY_URL
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.Command
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.BrowserPromoPreImport
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.DeterminingFirstView
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.FlowTerminated
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.ImportError
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.ImportSuccess
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.Importing
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewMode.PreImport
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialogViewModel.ViewState
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.applyBottomSystemBarInsetPadding
import com.duckduckgo.common.ui.view.dialog.applyRebrandBottomSheetSpacing
import com.duckduckgo.common.ui.view.prependIconToText
import com.duckduckgo.common.utils.FragmentViewModelFactory
import com.duckduckgo.common.utils.extensions.html
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.FragmentScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import logcat.LogPriority.ERROR
import logcat.LogPriority.VERBOSE
import logcat.asLog
import logcat.logcat
import javax.inject.Inject
import com.google.android.material.R as MaterialR

@InjectWith(FragmentScope::class)
class ImportFromGooglePasswordsDialog : BottomSheetDialogFragment() {

    @Inject
    lateinit var importPasswordsPixelSender: ImportPasswordsPixelSender

    @Inject
    lateinit var faviconManager: FaviconManager

    @Inject
    lateinit var importPasswords: ImportPasswords

    @Inject
    lateinit var viewModelFactory: FragmentViewModelFactory

    private val viewModel by bindViewModel<ImportFromGooglePasswordsDialogViewModel>()

    private var _binding: ContentImportFromGooglePasswordDialogBinding? = null

    private val binding get() = _binding!!

    /**
     * To capture all the ways the BottomSheet can be dismissed, we might end up with onCancel being called when we don't want it
     * This flag is set to true when taking an action which dismisses the dialog, but should not be treated as a cancellation.
     */
    private var ignoreCancellationEvents = false

    private var successImport = false

    // Read on attach: a card may close this sheet while its trip still runs.
    private var tripHost: SuppressesAuthDuringTrips? = null

    private val promoCallback = object : PasswordsImportScreenPromotionPlugin.Callback {
        override fun dismissHost() {
            dismiss()
        }

        override suspend fun withSuppressedAuth(block: suspend () -> Unit) {
            tripHost?.withSuppressedAuth(MAX_AUTH_SUPPRESSION, block) ?: block()
        }
    }

    private lateinit var importLauncher: ActivityResultLauncher<ImportPasswordsRequest>

    override fun getTheme(): Int = R.style.AutofillBottomSheetDialogThemeEdgeToEdge

    override fun onAttach(context: Context) {
        AndroidSupportInjection.inject(this)
        super.onAttach(context)
        tripHost = activity as? SuppressesAuthDuringTrips
        importLauncher = registerForActivityResult(importPasswords.importContract(), ::finishImport)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState != null) {
            ignoreCancellationEvents = savedInstanceState.getBoolean(KEY_IGNORE_CANCELLATION_EVENTS)
            if (!viewModel.hasStarted) {
                reportImportFinished(findCorrectFragmentManager())
                dismiss()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_IGNORE_CANCELLATION_EVENTS, ignoreCancellationEvents)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = ContentImportFromGooglePasswordDialogBinding.inflate(inflater, container, false)
        configureViews(binding)
        with(binding.preImport) {
            root.applyRebrandBottomSheetSpacing(
                header = preImportIcon,
                title = preImportTitle,
                messages = listOf(preImportSubtitle),
                buttons = preImportButtons,
                close = binding.redesignCloseButton,
                sections = listOf(preImportTitle.parent as ViewGroup, preImportButtons),
            )
        }
        with(binding.browserPromoPreImport) {
            root.applyRebrandBottomSheetSpacing(
                header = browserPromoIllustration,
                title = browserPromoTitle,
                messages = listOf(browserPromoSubtitle),
                buttons = browserPromoButtons,
                secondary = listOf(browserPromoDeclineButton),
                close = binding.redesignCloseButton,
                sections = listOf(browserPromoTitle.parent as ViewGroup, browserPromoButtons),
            )
        }
        with(binding.importing) {
            root.applyRebrandBottomSheetSpacing(
                header = importingIcon,
                title = importingTitle,
                fullHeight = true,
                messages = listOf(importingSkeleton),
                buttons = importingButtons,
                secondary = listOf(importingCancelButton),
                close = binding.redesignCloseButton,
                sections = listOf(importingTitle.parent as ViewGroup, importingButtons),
            )
        }
        with(binding.importSuccess) {
            root.applyRebrandBottomSheetSpacing(
                header = successIcon,
                title = successTitle,
                fullHeight = true,
                messages = listOf(successResults),
                buttons = successButtons,
                secondary = listOf(successDoneSecondaryButton),
                close = binding.redesignCloseButton,
                sections = listOf(successTitle.parent as ViewGroup, successButtons),
            )
        }
        with(binding.importError) {
            root.applyRebrandBottomSheetSpacing(
                header = errorIcon,
                title = errorTitle,
                fullHeight = true,
                buttons = errorButtons,
                close = binding.redesignCloseButton,
                sections = listOf(errorTitle.parent as ViewGroup, errorButtons),
            )
        }
        binding.redesign.applyBottomSystemBarInsetPadding()
        observeViewModel()
        logcat { "Creating ImportFromGooglePasswordsDialog with launch source: ${getLaunchSource()}" }
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.commands().collect { processCommand(it) }
            }
        }
        if (savedInstanceState != null) return

        val launchSource = getLaunchSource()
        viewModel.determineInitialUi(launchSource, canShowPreImportDialog(launchSource))
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    override fun onCancel(dialog: DialogInterface) {
        logcat {
            "Cancelling ImportFromGooglePasswordsDialog, " +
                "successful import? $successImport. " +
                "ignore cancellation events: $ignoreCancellationEvents"
        }

        if (ignoreCancellationEvents) {
            logcat(VERBOSE) { "onCancel: Ignoring cancellation event" }
            return
        }

        importPasswordsPixelSender.onUserCancelledImportPasswordsDialog(getLaunchSource())
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        if (activity?.isChangingConfigurations == true) return
        logcat { "Dismissing ImportFromGooglePasswordsDialog, successful import? $successImport" }
        setResult(successImport)
    }

    private fun configureViews(binding: ContentImportFromGooglePasswordDialogBinding) {
        (dialog as BottomSheetDialog).behavior.state = BottomSheetBehavior.STATE_EXPANDED
        binding.redesignCloseButton.setOnClickListener { animateClosed() }
        binding.preImport.preImportButton.setOnClickListener { onImportGcmButtonClicked() }
        binding.browserPromoPreImport.browserPromoImportButton.setOnClickListener { onImportGcmButtonClicked() }
        binding.browserPromoPreImport.browserPromoDeclineButton.setOnClickListener { viewModel.onInBrowserPromoDismissed() }
        binding.importing.importingCancelButton.setOnClickListener { animateClosed() }
        binding.importSuccess.successDoneButton.setOnClickListener { dismiss() }
        binding.importSuccess.successDoneSecondaryButton.setOnClickListener { dismiss() }
        binding.importError.errorDoneButton.setOnClickListener { dismiss() }
    }

    private fun animateClosed() {
        (dialog as BottomSheetDialog).animateClosed()
    }

    private fun processCommand(command: Command) {
        when (command) {
            is Command.StartImport -> startImport(command.usesCredentialExchange)
        }
    }

    private fun observeViewModel() {
        viewModel.viewState.flowWithLifecycle(lifecycle, Lifecycle.State.CREATED)
            .onEach { viewState -> renderViewState(viewState) }
            .launchIn(viewLifecycleOwner.lifecycleScope)
    }

    private fun renderViewState(viewState: ViewState) {
        logcat { "Autofill-import: rendering ${viewState.viewMode}" }
        handleViewStateSideEffects(viewState)
        renderContentVisibility(viewState)
        renderRedesignViewState(viewState)
    }

    private fun handleViewStateSideEffects(viewState: ViewState) {
        when (viewState.viewMode) {
            // a cancel event from here on is the dialog closing after import started, not the user backing out of it
            is Importing -> ignoreCancellationEvents = true
            is ImportSuccess -> successImport = true
            else -> Unit
        }
    }

    private fun renderContentVisibility(viewState: ViewState) {
        val hasContent = viewState.viewMode !is DeterminingFirstView
        binding.redesign.isVisible = hasContent
        if (hasContent && viewState.viewMode.usesFullHeightSheet()) {
            expandToFullHeight()
        }
    }

    private fun ViewMode.usesFullHeightSheet() = this is Importing || this is ImportSuccess || this is ImportError

    private fun expandToFullHeight() {
        val bottomSheetDialog = dialog as BottomSheetDialog
        bottomSheetDialog.findViewById<View>(MaterialR.id.design_bottom_sheet)?.updateLayoutParams { height = ViewGroup.LayoutParams.MATCH_PARENT }
        bottomSheetDialog.behavior.skipCollapsed = true
        bottomSheetDialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun renderRedesignViewState(viewState: ViewState) {
        binding.redesignCloseButton.isInvisible = viewState.viewMode !is PreImport && viewState.viewMode !is BrowserPromoPreImport
        when (viewState.viewMode) {
            is PreImport -> redesignShowPreImportView(viewState.usesCredentialExchange)
            is BrowserPromoPreImport -> redesignShowInBrowserPromoPreImportView(
                viewState.usesCredentialExchange,
                viewState.isPictogramsEnabled,
            )
            is ImportError -> redesignSelectViewToShow(binding.importError.root)
            is ImportSuccess -> redesignShowImportSuccessView(viewState.viewMode)
            is Importing -> redesignSelectViewToShow(binding.importing.root)
            is DeterminingFirstView -> Unit
            is FlowTerminated -> dismiss()
        }
    }

    private fun redesignShowPreImportView(usesCredentialExchange: Boolean) {
        val subtitle = if (usesCredentialExchange) {
            R.string.importPasswordsChooseMethodDialogSubtitleDeviceAuth
        } else {
            R.string.importPasswordsChooseMethodDialogSubtitle
        }
        binding.preImport.preImportSubtitle.text = getString(subtitle)
        redesignSelectViewToShow(binding.preImport.root)
    }

    private fun redesignShowInBrowserPromoPreImportView(usesCredentialExchange: Boolean, isPictogramsEnabled: Boolean) {
        with(binding.browserPromoPreImport) {
            val (title, subtitle) = if (usesCredentialExchange) {
                R.string.passwords_import_promo_in_browser_title_device_auth to R.string.passwords_import_promo_subtitle_device_auth
            } else {
                R.string.passwords_import_promo_in_browser_title to R.string.passwords_import_promo_subtitle
            }
            browserPromoTitle.text = getString(title)
            browserPromoSubtitle.text = binding.root.context.prependIconToText(subtitle, R.drawable.ic_lock_solid_12)
            val animationAsset = resolvePasswordsKeychainAnimationAsset(isPictogramsEnabled)
            animationAsset.staticRes?.let { staticRes ->
                browserPromoIllustration.cancelAnimation()
                browserPromoIllustration.setImageResource(staticRes)
            } ?: run {
                browserPromoIllustration.setAnimation(animationAsset.animationRes)
                browserPromoIllustration.playAnimation()
            }
        }
        redesignSelectViewToShow(binding.browserPromoPreImport.root)
    }

    private fun redesignShowImportSuccessView(viewMode: ImportSuccess) {
        val result = viewMode.importResult
        with(binding.importSuccess) {
            val imported = getString(R.string.importPasswordsProcessingResultDialogResultPasswordsImported, result.savedCredentials)
            successTitle.text = imported.html(binding.root.context)
            val failed = getString(R.string.importPasswordsProcessingResultDialogResultDuplicatesSkipped, result.numberSkipped)
            successFailedRow.setPrimaryText(failed.html(binding.root.context))
            successResults.isVisible = result.numberSkipped > 0

            if (successPromoContainer.isEmpty()) {
                val promo = viewMode.promo?.createView(requireContext(), promoCallback)
                promo?.let(successPromoContainer::addView)
                successPromoContainer.isVisible = promo != null
            }
            val hasPromo = successPromoContainer.isVisible
            successIcon.isVisible = !hasPromo
            successDoneButton.isVisible = !hasPromo
            successDoneSecondaryButton.isVisible = hasPromo
        }
        redesignSelectViewToShow(binding.importSuccess.root)
    }

    private fun redesignSelectViewToShow(toShow: View) {
        listOf(
            binding.preImport.root,
            binding.browserPromoPreImport.root,
            binding.importing.root,
            binding.importSuccess.root,
            binding.importError.root,
        ).forEach { view -> view.isVisible = view == toShow }
    }

    private fun onImportGcmButtonClicked() {
        viewModel.onImportButtonClicked()
        importPasswordsPixelSender.onImportPasswordsDialogImportButtonClicked(getLaunchSource())
    }

    private fun startImport(usesCredentialExchange: Boolean) {
        if (!usesCredentialExchange) {
            // we don't want the eventual dismissal of this dialog to count as a cancellation
            ignoreCancellationEvents = true
        }

        reportImportStarted(findCorrectFragmentManager())
        lifecycleScope.launch {
            try {
                importPasswords.launchImport(ImportPasswordsParams(launchSource = getLaunchSource()), importLauncher)
            } catch (e: CancellationException) {
                finishImport(ImportPasswordsResult.UserCancelled)
                throw e
            }
        }
    }

    private fun finishImport(result: ImportPasswordsResult) {
        viewModel.onImportFinished(result, canShowPreImportDialog(getLaunchSource()))
        reportImportFinished(findCorrectFragmentManager())
    }

    private fun setResult(successImport: Boolean) {
        logcat { "Autofill-import: Setting result for ImportFromGooglePasswordsDialog, successful import? $successImport. tabId=${getTabId()}" }

        getTabId()?.let { tabId ->
            val result = Bundle().also {
                it.putBoolean(KEY_IMPORT_SUCCESS, successImport)
                it.putString(KEY_URL, getOriginalUrl())
            }

            val resultKey = ImportPasswordsDialog.resultKey(tabId)
            findCorrectFragmentManager()?.setFragmentResult(resultKey, result)
        }
    }

    private fun findCorrectFragmentManager(): FragmentManager? {
        val result = kotlin.runCatching {
            parentFragment?.parentFragmentManager ?: parentFragmentManager
        }.onFailure { logcat(ERROR) { "Autofill-import: Failed to find a valid fragment manager ${it.asLog()}" } }

        return result.getOrNull()
    }

    private fun getLaunchSource() =
        BundleCompat.getParcelable(arguments ?: Bundle(), KEY_LAUNCH_SOURCE, AutofillImportLaunchSource::class.java) ?: Unknown

    private fun getTabId(): String? = arguments?.getString(KEY_TAB_ID)

    private fun getOriginalUrl() = arguments?.getString(KEY_URL)

    private fun canShowPreImportDialog(launchSource: AutofillImportLaunchSource): Boolean {
        return when (launchSource) {
            PasswordManagementPromo, BookmarksImportPromo -> false
            else -> true
        }
    }

    private inline fun <reified V : ViewModel> bindViewModel() = lazy { ViewModelProvider(this, viewModelFactory)[V::class.java] }

    companion object {

        private const val KEY_LAUNCH_SOURCE = "launchSource"
        private const val IMPORT_STARTED_RESULT_KEY = "ImportFromGooglePasswordsDialog/ImportStarted"
        private const val IMPORT_FINISHED_RESULT_KEY = "ImportFromGooglePasswordsDialog/ImportFinished"
        private const val KEY_IGNORE_CANCELLATION_EVENTS = "ignoreCancellationEvents"

        internal fun listenForImports(
            fragmentManager: FragmentManager,
            owner: LifecycleOwner,
            onImportStarted: () -> Unit,
            onImportFinished: () -> Unit,
        ) {
            fragmentManager.setFragmentResultListener(IMPORT_STARTED_RESULT_KEY, owner) { _, _ -> onImportStarted() }
            fragmentManager.setFragmentResultListener(IMPORT_FINISHED_RESULT_KEY, owner) { _, _ -> onImportFinished() }
        }

        internal suspend fun reportImport(fragmentManager: FragmentManager?, import: suspend () -> Unit) {
            reportImportStarted(fragmentManager)
            try {
                import()
            } finally {
                reportImportFinished(fragmentManager)
            }
        }

        private fun reportImportStarted(fragmentManager: FragmentManager?) {
            fragmentManager?.setFragmentResult(IMPORT_STARTED_RESULT_KEY, Bundle())
        }

        internal fun reportImportFinished(fragmentManager: FragmentManager?) {
            fragmentManager?.setFragmentResult(IMPORT_FINISHED_RESULT_KEY, Bundle())
        }

        fun instance(importSource: AutofillImportLaunchSource, tabId: String? = null, originalUrl: String? = null): ImportFromGooglePasswordsDialog {
            val fragment = ImportFromGooglePasswordsDialog()
            fragment.arguments = Bundle().apply {
                putParcelable(KEY_LAUNCH_SOURCE, importSource)
                putString(KEY_TAB_ID, tabId)
                putString(KEY_URL, originalUrl)
            }
            return fragment
        }
    }

    interface ImportPasswordsDialog {

        companion object {

            fun resultKey(tabId: String) = "${prefix(tabId, TAG)}/Result"

            const val TAG = "ImportPasswordsDialog"
            const val KEY_URL = "url"
            const val KEY_IMPORT_SUCCESS = "importSuccess"
            const val KEY_TAB_ID = "tabId"

            private fun prefix(tabId: String, tag: String): String {
                return "$tabId/$tag"
            }
        }
    }
}
