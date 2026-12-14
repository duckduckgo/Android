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

package com.duckduckgo.sync.impl.ui.pairing.show

import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.os.BundleCompat
import androidx.core.os.bundleOf
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoFragment
import com.duckduckgo.common.ui.view.dialog.CustomAlertDialogBuilder
import com.duckduckgo.common.ui.view.dialog.DaxAlertDialog
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.ShareAction
import com.duckduckgo.sync.impl.databinding.DialogSyncCheckOtherDeviceBinding
import com.duckduckgo.sync.impl.databinding.DialogSyncConnectingBinding
import com.duckduckgo.sync.impl.databinding.FragmentDisplayQrCodeBinding
import com.duckduckgo.sync.impl.pixels.SyncPixels.PeerKind
import com.duckduckgo.sync.impl.setup.SyncPairingUrl
import com.duckduckgo.sync.impl.setup.SyncPairingUrlFeature
import com.duckduckgo.sync.impl.ui.SyncEntryPoint
import com.duckduckgo.sync.impl.ui.pairing.SyncPairingResult
import com.duckduckgo.sync.impl.ui.pairing.exchangeV2ConfirmationMessage
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.Command
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.Command.Close
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.Command.SetPairingResult
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.Command.ShareCode
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.Command.ShowMessage
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.Command.ShowV2Error
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.DialogType
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.Factory
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.Factory.Provider
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeViewModel.ViewState
import com.duckduckgo.sync.impl.ui.pairing.showExchangeV2PairingError
import com.duckduckgo.sync.impl.ui.pairing.showLeadingProgressSpinner
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(FragmentScope::class)
class DisplayQrCodeFragment : DuckDuckGoFragment() {

    interface Host {
        /**
         * Whether the code is the page the user chose. The code-showing session runs only while this is true,
         * and each time it turns true a new session shows a new code.
         */
        val isQrCodePageActive: Flow<Boolean>

        fun onPairingResult(result: SyncPairingResult)

        fun onCloseRequested()
    }

    @Inject
    lateinit var syncPairingUrlFeature: SyncPairingUrlFeature

    @Inject
    lateinit var vmFactory: Factory

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var shareAction: ShareAction

    private var _binding: FragmentDisplayQrCodeBinding? = null
    private val binding
        get() = requireNotNull(_binding) {
            "Fragment $this tried to access ViewBinding outside of View's lifecycle."
        }

    private val host: Host
        get() = requireActivity() as Host

    private val syncEntryPoint: SyncEntryPoint
        get() = requireNotNull(BundleCompat.getSerializable(requireArguments(), ENTRY_POINT_ARG, SyncEntryPoint::class.java)) {
            "Missing fragment argument: '$ENTRY_POINT_ARG'"
        }

    private val launchSource: String
        get() = requireNotNull(requireArguments().getString(LAUNCH_SOURCE_ARG)) {
            "Missing fragment argument: '$LAUNCH_SOURCE_ARG'"
        }

    private val isTabPage: Boolean
        get() = requireArguments().getBoolean(IS_TAB_PAGE_ARG)

    private val viewModel by viewModels<DisplayQrCodeViewModel> {
        Provider(vmFactory, syncEntryPoint, launchSource)
    }

    private var visibleDialog: DaxAlertDialog? = null
    private var visibleDialogType: DialogType? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val layoutInflater = if (isTabPage) {
            inflater.cloneInContext(ContextThemeWrapper(inflater.context, R.style.ThemeOverlay_Sync_QrCodeTab))
        } else {
            inflater
        }
        _binding = FragmentDisplayQrCodeBinding.inflate(layoutInflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)

        if (isTabPage) {
            // The pairing screen pads its pager for the navigation bar, and its pages sit on the surface colour.
            binding.root.setBackgroundColor(requireContext().getColorFromAttr(CommonR.attr.daxColorSurface))
            binding.contentScrollView.fitQrCode(
                qrCode = binding.qrCodeImage,
                minSize = resources.getDimensionPixelSize(R.dimen.qrBarcodeMinSize),
                maxSize = resources.getDimensionPixelSize(R.dimen.qrBarcodeSize),
            )
        } else {
            edgeToEdgeHandler.applyScrollableNavigationBarInsets(binding.contentScrollView)
        }
        configureInstructions()
        configureCodeButtons()

        observeViewModel()
    }

    override fun onDestroyView() {
        visibleDialog?.dismiss()
        visibleDialog = null
        visibleDialogType = null
        _binding = null
        super.onDestroyView()
    }

    private fun configureInstructions() {
        if (isTabPage) {
            binding.pairingHeader.setHeadline(R.string.sync_simplified_qr_code_header_headline_v2)
        }
        if (syncPairingUrlFeature.isEnabled) {
            val body = if (isTabPage) {
                R.string.sync_simplified_qr_code_header_body_pairing_url_v2
            } else {
                R.string.sync_simplified_qr_code_header_body_pairing_url
            }
            binding.pairingHeader.setBody(body, SyncPairingUrl.INSTRUCTIONS_URL)
        }
    }

    private fun configureCodeButtons() {
        if (isTabPage) {
            binding.shareButton.setText(R.string.sync_simplified_qr_code_share_button_v2)
            binding.copyCodeButton.setText(R.string.sync_simplified_qr_code_copy_button_v2)
        } else {
            binding.codeButtons.isStackForced = true
        }
        binding.copyCodeButton.setOnClickListener { viewModel.onCopyCodeClicked() }
        binding.shareButton.setOnClickListener { viewModel.onShareCodeClicked() }
    }

    private fun observeViewModel() {
        val viewLifecycle = viewLifecycleOwner.lifecycle
        val viewScope = viewLifecycleOwner.lifecycleScope

        // Not tied to started or resumed: sharing the code pauses the screen, and the shared code must stay valid.
        host
            .isQrCodePageActive
            .onEach { viewModel.onPageActiveChanged(it) }
            .launchIn(viewScope)

        viewModel
            .viewState
            .flowWithLifecycle(viewLifecycle)
            .onEach { render(it) }
            .launchIn(viewScope)

        viewModel
            .commands
            .flowWithLifecycle(viewLifecycle, Lifecycle.State.CREATED)
            .onEach { processCommand(it) }
            .launchIn(viewScope)
    }

    private fun render(viewState: ViewState) {
        val bitmapWrapper = viewState.bitmap
        if (bitmapWrapper != null) {
            binding.qrCodeImage.setImageBitmap(bitmapWrapper.bitmap)
            binding.qrCodeText.text = bitmapWrapper.displayCode
        }
        binding.loadingIndicator.isGone = bitmapWrapper != null
        binding.qrCodeContent.isVisible = bitmapWrapper != null

        renderDialog(viewState.dialog)
    }

    private fun renderDialog(dialogType: DialogType?) {
        if (dialogType == visibleDialogType) return

        visibleDialogType = dialogType
        visibleDialog?.dismiss()
        visibleDialog = when (dialogType) {
            is DialogType.HostConfirmation -> showHostConfirmationDialog(dialogType.peerName, dialogType.peerKind)
            is DialogType.JoinerConfirmation -> showJoinerConfirmationDialog(dialogType.peerName, dialogType.peerKind)
            is DialogType.Connecting -> showConnectingDialog()
            is DialogType.CheckOtherDevice -> showCheckOtherDeviceDialog()
            null -> null
        }
    }

    private fun processCommand(command: Command) {
        when (command) {
            is ShowMessage -> showMessage(command.message)
            is ShareCode -> shareText(command.code)
            is SetPairingResult -> host.onPairingResult(command.result)
            is ShowV2Error -> showV2Error(command)
            is Close -> host.onCloseRequested()
        }
    }

    private fun showHostConfirmationDialog(peerName: String?, peerKind: PeerKind?): DaxAlertDialog {
        val dialog = TextAlertDialogBuilder(requireContext())
            .setTitle(R.string.sync_simplified_pairing_dialog_host_title)
            .setMessage(requireContext().exchangeV2ConfirmationMessage(peerName, peerKind))
            .setPositiveButton(R.string.sync_simplified_pairing_dialog_host_primary_button)
            .setNegativeButton(R.string.sync_simplified_pairing_dialog_host_secondary_button)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onHostConfirmed()
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onHostDenied()
                    }
                },
            )
        dialog.show()
        return dialog
    }

    private fun showJoinerConfirmationDialog(peerName: String?, peerKind: PeerKind?): DaxAlertDialog {
        val dialog = TextAlertDialogBuilder(requireContext())
            .setTitle(R.string.sync_simplified_pairing_dialog_joiner_title)
            .setMessage(requireContext().exchangeV2ConfirmationMessage(peerName, peerKind))
            .setPositiveButton(R.string.sync_simplified_pairing_dialog_joiner_primary_button)
            .setNegativeButton(R.string.sync_simplified_pairing_dialog_joiner_secondary_button)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onJoinerConfirmed()
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onJoinerDenied()
                    }
                },
            )
        dialog.show()
        return dialog
    }

    private fun showConnectingDialog(): DaxAlertDialog {
        val content = DialogSyncConnectingBinding.inflate(layoutInflater)
        content.connectingLabel.showLeadingProgressSpinner()

        val dialog = CustomAlertDialogBuilder(requireContext())
            .setTitle(R.string.sync_simplified_pairing_dialog_connecting_title)
            .setView(content)
            .setNegativeButton(CommonR.string.cancel)
            .addEventListener(
                object : CustomAlertDialogBuilder.EventListener() {
                    override fun onNegativeButtonClicked() {
                        viewModel.onConnectingCancelled()
                    }
                },
            )
        dialog.show()
        return dialog
    }

    private fun showCheckOtherDeviceDialog(): DaxAlertDialog {
        val content = DialogSyncCheckOtherDeviceBinding.inflate(layoutInflater)
        content.checkOtherDeviceLabel.showLeadingProgressSpinner()

        val dialog = CustomAlertDialogBuilder(requireContext())
            .setTitle(R.string.sync_simplified_pairing_dialog_check_other_device_title)
            .setView(content)
            .setNegativeButton(CommonR.string.cancel)
            .addEventListener(
                object : CustomAlertDialogBuilder.EventListener() {
                    override fun onNegativeButtonClicked() {
                        viewModel.onCheckOtherDeviceCancelled()
                    }
                },
            )
        dialog.show()
        return dialog
    }

    private fun showMessage(@StringRes message: Int) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
    }

    private fun shareText(text: String) {
        shareAction.shareText(requireContext(), text)
    }

    private fun showV2Error(error: ShowV2Error) {
        requireContext().showExchangeV2PairingError(error.content) {
            viewModel.onErrorDialogDismissed()
        }
    }

    companion object {
        private const val ENTRY_POINT_ARG = "entry_point"
        private const val LAUNCH_SOURCE_ARG = "launch_source"
        private const val IS_TAB_PAGE_ARG = "is_tab_page"

        fun instance(
            syncEntryPoint: SyncEntryPoint,
            launchSource: String,
            isTabPage: Boolean,
        ) = DisplayQrCodeFragment().apply {
            arguments = bundleOf(
                ENTRY_POINT_ARG to syncEntryPoint,
                LAUNCH_SOURCE_ARG to launchSource,
                IS_TAB_PAGE_ARG to isTabPage,
            )
        }
    }
}
