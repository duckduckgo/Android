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

package com.duckduckgo.sync.impl.ui.dashboard

import android.Manifest
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.CompoundButton
import android.widget.CompoundButton.OnCheckedChangeListener
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.viewModels
import androidx.core.app.ActivityCompat
import androidx.core.os.BundleCompat
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.plusAssign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.recyclerview.widget.LinearLayoutManager
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.spans.DuckDuckGoClickableSpan
import com.duckduckgo.common.ui.view.addClickableSpan
import com.duckduckgo.common.ui.view.button.ButtonType.DESTRUCTIVE
import com.duckduckgo.common.ui.view.button.ButtonType.DESTRUCTIVE_SECONDARY
import com.duckduckgo.common.ui.view.button.ButtonType.SECONDARY
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.getActivityParams
import com.duckduckgo.settings.api.SettingsWebViewScreenWithParams
import com.duckduckgo.sync.api.SyncActivityFromSetupUrl
import com.duckduckgo.sync.api.SyncActivityStartSyncFlow
import com.duckduckgo.sync.api.SyncActivityWithEmptyParams
import com.duckduckgo.sync.api.SyncActivityWithSource
import com.duckduckgo.sync.api.SyncMessagePlugin
import com.duckduckgo.sync.api.SyncSettingsPlugin
import com.duckduckgo.sync.impl.ConnectedDevice
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.ShareAction
import com.duckduckgo.sync.impl.auth.AuthPromptRenderer
import com.duckduckgo.sync.impl.databinding.ActivitySyncBinding
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_DEEP_LINK
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_SETTINGS_PAGE
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_UNKNOWN
import com.duckduckgo.sync.impl.promotion.SyncDesktopAppPromotionLauncher
import com.duckduckgo.sync.impl.ui.DeviceUnsupportedActivity
import com.duckduckgo.sync.impl.ui.SyncEntryPoint
import com.duckduckgo.sync.impl.ui.auditlog.SyncAuditLogScreenParams
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AddAnotherDevice
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskDeleteServerData
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskEditDevice
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskOpenNotificationSettings
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskSetupSyncDeepLink
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskSyncWithDesktop
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskTurnOffSync
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskTurnOffThisDevice
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.CheckIfUserHasStoragePermission
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.DeepLinkIntoSetup
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.IntroCreateAccount
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.IntroRecoverSyncData
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.LaunchDeviceActivity
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.LaunchLearnMore
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.LaunchOriginalFlow
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.LaunchSyncGetOnOtherPlatforms
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.OpenNotificationSettings
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.RecoveryCodePDFSuccess
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.RequestNotificationPermission
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.ShowDeviceUnsupported
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.ShowError
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.ShowMessage
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.ShowPreviousSessionReady
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.SyncWithAnotherDevice
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.NewLoginNotificationsViewState
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.SetupFlows.CreateAccountFlow
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.SetupFlows.SignInFlow
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.ViewState
import com.duckduckgo.sync.impl.ui.dashboard.TurnOffSyncBottomSheetDialog.Choice
import com.duckduckgo.sync.impl.ui.devices.EditDeviceContract
import com.duckduckgo.sync.impl.ui.devices.ParcelableDevice
import com.duckduckgo.sync.impl.ui.pairing.SyncPairingResult
import com.duckduckgo.sync.impl.ui.pairing.process.ProcessSyncCodeContract
import com.duckduckgo.sync.impl.ui.pairing.process.SyncCodeSource
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeContract
import com.duckduckgo.sync.impl.ui.pairing.recover.RecoverSyncedDataContract
import com.duckduckgo.sync.impl.ui.qrcode.SyncBarcodeUrl
import com.duckduckgo.sync.impl.ui.recoverycode.RecoveryCodeContract
import com.duckduckgo.sync.impl.ui.setup.PreviousSessionReadyContract
import com.duckduckgo.sync.impl.ui.setup.SyncThisDeviceContract
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(SyncActivityWithEmptyParams::class, screenName = "sync")
@ContributeToActivityStarter(SyncActivityWithSource::class)
@ContributeToActivityStarter(SyncActivityStartSyncFlow::class)
@ContributeToActivityStarter(SyncActivityStartSyncFlowInternal::class)
@ContributeToActivityStarter(SyncActivityFromSetupUrl::class)
class SyncActivity : DuckDuckGoActivity() {
    private val binding by viewBinding<ActivitySyncBinding>()

    private val viewModel by viewModels<SyncActivityViewModel> {
        SyncActivityViewModel.Factory.Provider(vmFactory, launchSource)
    }

    @Inject
    lateinit var syncSettingsPlugin: Map<Int, SyncSettingsPlugin>

    @Inject
    lateinit var syncDesktopAppPromotionLauncher: SyncDesktopAppPromotionLauncher

    @Inject
    lateinit var syncMessagesPlugin: Set<SyncMessagePlugin>

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var appBuildConfig: AppBuildConfig

    @Inject
    lateinit var shareAction: ShareAction

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var authPromptRenderer: AuthPromptRenderer

    @Inject
    lateinit var vmFactory: SyncActivityViewModel.Factory

    private val startSyncFlowParams: SyncActivityStartSyncFlowInternal?
        get() = intent.getActivityParams(SyncActivityStartSyncFlowInternal::class.java)
            ?: intent.getActivityParams(SyncActivityStartSyncFlow::class.java)?.let { params ->
                SyncActivityStartSyncFlowInternal(source = params.source, joinExistingAccount = params.joinExistingAccount)
            }

    private val launchSource: String
        get() {
            val startSyncFlow = startSyncFlowParams
            val settingsSource = intent.getActivityParams(SyncActivityWithSource::class.java)?.source
            return when {
                startSyncFlow != null -> startSyncFlow.source ?: LAUNCH_SOURCE_UNKNOWN
                settingsSource != null -> settingsSource
                syncSetupUrl != null -> LAUNCH_SOURCE_DEEP_LINK
                else -> LAUNCH_SOURCE_SETTINGS_PAGE
            }
        }

    private val syncSetupUrl
        get() = intent.getActivityParams(SyncActivityFromSetupUrl::class.java)?.url

    private val backUpNewAccountLauncher = registerForActivityResult(
        SyncThisDeviceContract(),
    ) { output ->
        when (output) {
            is SyncThisDeviceContract.Output.BackedUp -> {
                viewModel.onDeviceConnected()
                showRecoveryCodeLauncher.launch(
                    RecoveryCodeContract.Input(
                        deviceName = output.device.deviceName,
                    ),
                )
            }

            is SyncThisDeviceContract.Output.SyncedWithAnotherDevice -> {
                handlePairingResult(output.result)
            }

            is SyncThisDeviceContract.Output.Dismissed -> {
                viewModel.onSyncThisDeviceCanceled()
                viewModel.onConnectionCancelled()
            }
        }
    }

    private val syncWithAnotherDeviceLauncher = registerForActivityResult(
        ReadSyncCodeContract(),
    ) { output ->
        when (output) {
            is ReadSyncCodeContract.Output.SyncCompleted -> {
                handlePairingResult(output.result)
            }

            is ReadSyncCodeContract.Output.Dismissed -> viewModel.onPairingDismissed()
        }
    }

    private val recoverSyncedDataLauncher = registerForActivityResult(
        RecoverSyncedDataContract(),
    ) { output ->
        when (output) {
            is RecoverSyncedDataContract.Output.SyncCompleted -> {
                handlePairingResult(output.result)
            }

            is RecoverSyncedDataContract.Output.Dismissed -> viewModel.onPairingDismissed()
        }
    }

    private val restoreSavedAccountLauncher = registerForActivityResult(
        PreviousSessionReadyContract(),
    ) { output ->
        when (output) {
            is PreviousSessionReadyContract.Output.Resume -> {
                processSyncCodeLauncher.launch(
                    ProcessSyncCodeContract.Input(
                        codeSource = SyncCodeSource.Restored(output.recoveryCode),
                        launchSource = output.launchSource,
                    ),
                )
            }

            is PreviousSessionReadyContract.Output.ContinueSetup -> {
                viewModel.onContinueSetupAfterSkipRestore(output.syncEntryPoint, output.launchSource)
            }

            is PreviousSessionReadyContract.Output.Dismissed -> {
                viewModel.onSyncThisDeviceCanceled()
                viewModel.onConnectionCancelled()
            }
        }
    }

    private val showRecoveryCodeLauncher = registerForActivityResult(
        RecoveryCodeContract(),
    ) { isSuccess ->
        if (!isSuccess) {
            viewModel.onSyncThisDeviceCanceled()
            viewModel.onConnectionCancelled()
        }
    }

    private val processSyncCodeLauncher = registerForActivityResult(
        ProcessSyncCodeContract(),
    ) { output ->
        when (output) {
            is ProcessSyncCodeContract.Output.SyncCompleted -> {
                handlePairingResult(output.result)
            }

            is ProcessSyncCodeContract.Output.Dismissed -> {
                viewModel.onSyncThisDeviceCanceled()
                viewModel.onConnectionCancelled()
            }
        }
    }

    private val editDeviceLauncher = registerForActivityResult(
        EditDeviceContract(),
    ) { result ->
        when (result) {
            is EditDeviceContract.Output.DeviceEdited -> {
                viewModel.onDevicesUpdated()
            }

            is EditDeviceContract.Output.RemoveDeviceConfirmed -> {
                viewModel.onRemoveDeviceConfirmed(result.device)
            }

            is EditDeviceContract.Output.TurnOffSyncConfirmed -> {
                viewModel.onTurnOffSyncConfirmed(result.device)
            }

            is EditDeviceContract.Output.Dismissed -> Unit
        }
    }

    private val downloadPdfPermissionLauncher = registerForActivityResult(
        RequestPermission(),
    ) { isGranted ->
        if (isGranted) {
            viewModel.generateRecoveryCode(this)
        } else {
            Snackbar.make(binding.root, R.string.sync_simplified_settings_storage_permission_message, Snackbar.LENGTH_LONG).show()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        RequestPermission(),
    ) {
        viewModel.onNotificationPermissionResult()
    }

    private val syncedDeviceAdapter = SyncedDeviceAdapter(
        object : SyncedDeviceAdapter.Listener {
            override fun onDeviceClicked(device: ConnectedDevice) {
                viewModel.onEditDeviceClicked(device)
            }
        },
    )

    private val syncThisDeviceListener = OnCheckedChangeListener { _, isChecked ->
        if (isChecked) viewModel.onSyncThisDevice()
    }

    private val autoRestoreListener = OnCheckedChangeListener { _, isChecked ->
        viewModel.onAutoRestoreToggleChanged(isChecked)
    }

    private val newLoginNotificationsListener = object : OnCheckedChangeListener {
        override fun onCheckedChanged(buttonView: CompoundButton, isChecked: Boolean) {
            // The view state decides what the switch shows. A tap that leaves that state unchanged (turned on while the app
            // cannot post) emits nothing, so we undo the tap here and let the next state set the switch.
            binding.includeEnabledView.newLoginNotificationsItem.quietlySetIsChecked(!isChecked, this)
            viewModel.onNewLoginNotificationsToggled(isChecked, shouldShowNotificationPermissionRationale())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        configureEdgeToEdgeInsets()

        configureToolbar()
        configureSyncThisDeviceCta()
        configureSyncWithAnotherDeviceCta()
        configureRecoverDataCta()
        configureDevicesRecyclerView()
        configureBookmarksSection()
        configureWarningMessages()
        configureRecoverySection()
        configureDeviceActivityItem()
        configureNewDeviceBanner()
        configureNewLoginNotificationsCard()
        configureGetOnOtherPlatformsItem()
        configureDataExpirationNotice()
        configureDataDeletionItem()
        configureTurnOffSyncResultListener()
        configureSyncWithDesktopResultListener()

        observeViewModel()
        authPromptRenderer.bind(viewModel.authPrompts)

        if (savedInstanceState == null) {
            viewModel.onScreenOpened()
            val setupUrl = syncSetupUrl
            val startSyncFlow = startSyncFlowParams
            when {
                setupUrl != null -> viewModel.processSetupDeepLink(setupUrl)
                startSyncFlow != null -> {
                    // The Sync flow opens only after a background check, so we hide the settings to stop them from flashing until it does.
                    // We can't rely solely on the view state for that, because it arrives asynchronously and misses the first frame.
                    binding.root.isInvisible = viewModel.processSourceDeepLink(
                        joinExistingAccount = startSyncFlow.joinExistingAccount,
                        offerDesktopApp = startSyncFlow.offerDesktopApp,
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.onScreenExit()
    }

    private fun observeViewModel() {
        viewModel.viewState()
            .flowWithLifecycle(lifecycle)
            .onEach { viewState -> renderViewState(viewState) }
            .launchIn(lifecycleScope)

        viewModel.commands()
            .flowWithLifecycle(lifecycle, Lifecycle.State.CREATED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)
    }

    private fun renderViewState(viewState: ViewState) {
        binding.root.isInvisible = viewState.isContentHidden
        binding.notifyMeContainer.isVisible = viewState.showNotifyMe
        binding.syncHeader.setState(
            isSyncEnabled = viewState.showAccount,
            isDuckAiAvailable = viewState.aiChatSyncEnabled,
        )
        renderNewDeviceBanner(viewState.newDeviceBanner)
        renderNewLoginNotifications(viewState.newLoginNotifications)
        renderEnabledState(viewState)
        renderDisabledState(viewState)
    }

    private fun renderNewDeviceBanner(banner: NewDeviceBanner?) {
        binding.includeEnabledView.includeNewDeviceBanner.apply {
            root.isVisible = banner != null
            if (banner == null) return
            newDeviceBannerTitle.text = banner.title(resources)
            newDeviceBannerBody.text = banner.body(resources)
        }
    }

    private fun renderNewLoginNotifications(state: NewLoginNotificationsViewState?) {
        binding.includeEnabledView.includeNewLoginNotificationsCard.root.isVisible = state?.showCard == true
        binding.includeEnabledView.newLoginNotificationsItem.apply {
            isVisible = state != null
            if (state != null) quietlySetIsChecked(state.switchOn, newLoginNotificationsListener)
        }
    }

    private fun renderEnabledState(viewState: ViewState) {
        syncedDeviceAdapter.submitList(viewState.syncedDevices)
        binding.includeEnabledView.apply {
            root.isVisible = viewState.showAccount
            getOnOtherPlatformsItem.setState(
                isNewDesktopBrowserAvailable = viewState.newDesktopBrowserSettingEnabled,
            )
            deviceActivitySection.isVisible = viewState.showDeviceActivity
            restoreOnReinstallItem.isVisible = viewState.showAutoRestoreToggle
            if (viewState.showAutoRestoreToggle) {
                restoreOnReinstallItem.quietlySetIsChecked(viewState.autoRestoreEnabled, autoRestoreListener)
                restoreOnReinstallItem.setLeadingIconResource(
                    if (viewState.autoRestoreEnabled) R.drawable.device_default_24 else R.drawable.device_soft_alert_24,
                )
            }
        }
    }

    private fun renderDisabledState(viewState: ViewState) {
        binding.includeDisabledView.apply {
            root.isGone = viewState.showAccount
            syncThisDeviceToggle.quietlySetIsChecked(viewState.isThisDeviceSyncing, syncThisDeviceListener)
            getOnOtherPlatformsItem.setState(
                isNewDesktopBrowserAvailable = viewState.newDesktopBrowserSettingEnabled,
            )
            syncWithAnotherDeviceButton.isEnabled = CreateAccountFlow !in viewState.disabledSetupFlows
            syncThisDeviceToggle.isEnabled = CreateAccountFlow !in viewState.disabledSetupFlows
            recoverDataItem.isEnabled = SignInFlow !in viewState.disabledSetupFlows
        }
    }

    private fun processCommand(command: Command) {
        when (command) {
            is AddAnotherDevice -> {
                syncWithAnotherDeviceLauncher.launch(
                    ReadSyncCodeContract.Input(
                        syncEntryPoint = SyncEntryPoint.ADD_DEVICE,
                        launchSource = command.launchSource,
                    ),
                )
            }

            is AskDeleteServerData -> {
                askDeleteServerData()
            }

            is AskOpenNotificationSettings -> {
                askOpenNotificationSettings()
            }

            is OpenNotificationSettings -> {
                startActivity(command.intent)
            }

            is RequestNotificationPermission -> {
                if (Build.VERSION.SDK_INT >= 33) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }

            is AskEditDevice -> {
                editDeviceLauncher.launch(
                    EditDeviceContract.Input(device = command.device),
                )
            }

            is AskSetupSyncDeepLink -> {
                askSetupSyncDeepLink(command.syncBarcodeUrl, command.launchSource)
            }

            is AskSyncWithDesktop -> {
                lifecycleScope.launch { withStarted { askSyncWithDesktop() } }
            }

            is AskTurnOffSync -> {
                askTurnOffSync(command)
            }

            is AskTurnOffThisDevice -> {
                askTurnOffThisDevice(command.device)
            }

            is CheckIfUserHasStoragePermission -> {
                if (appBuildConfig.sdkInt < 30) {
                    downloadPdfPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    viewModel.generateRecoveryCode(this)
                }
            }

            is DeepLinkIntoSetup -> {
                val syncEntryPoint = if (command.isSignedIn) {
                    SyncEntryPoint.ADD_DEVICE
                } else {
                    SyncEntryPoint.SYNC_NEW_ACCOUNT
                }
                processSyncCodeLauncher.launch(
                    ProcessSyncCodeContract.Input(
                        codeSource = SyncCodeSource.DeepLink(command.barcodeSyncUrl.asUrl(), syncEntryPoint),
                        launchSource = command.launchSource,
                    ),
                )
            }

            is IntroCreateAccount -> {
                backUpNewAccountLauncher.launch(
                    SyncThisDeviceContract.Input(
                        launchSource = command.launchSource,
                        isAuthRequired = true,
                    ),
                )
            }

            is IntroRecoverSyncData -> {
                recoverSyncedDataLauncher.launch(
                    RecoverSyncedDataContract.Input(
                        launchSource = command.launchSource,
                        isAuthRequired = true,
                    ),
                )
            }

            is LaunchDeviceActivity -> {
                globalActivityStarter.start(this, SyncAuditLogScreenParams())
            }

            is LaunchLearnMore -> {
                globalActivityStarter.start(
                    this,
                    SettingsWebViewScreenWithParams(
                        url = command.url,
                        screenTitle = getString(R.string.sync_simplified_settings_learn_more_screen_title),
                    ),
                )
            }

            is LaunchOriginalFlow -> {
                when (command.syncEntryPoint) {
                    SyncEntryPoint.SYNC_NEW_ACCOUNT -> {
                        backUpNewAccountLauncher.launch(
                            SyncThisDeviceContract.Input(
                                launchSource = command.launchSource,
                                isAuthRequired = command.isAuthRequired,
                            ),
                        )
                    }

                    SyncEntryPoint.ADD_DEVICE -> {
                        syncWithAnotherDeviceLauncher.launch(
                            ReadSyncCodeContract.Input(
                                // The view model is shared between the legacy and simplified UI, so we can't change the VM
                                // logic for the simplified flow without breaking the legacy logic. Once the legacy flow is
                                // removed we can fix the root cause and not hardcode SYNC_NEW_ACCOUNT below.
                                syncEntryPoint = SyncEntryPoint.SYNC_NEW_ACCOUNT,
                                launchSource = command.launchSource,
                            ),
                        )
                    }

                    SyncEntryPoint.RECOVER_SYNCED_DATA -> {
                        recoverSyncedDataLauncher.launch(
                            RecoverSyncedDataContract.Input(
                                launchSource = command.launchSource,
                                isAuthRequired = command.isAuthRequired,
                            ),
                        )
                    }
                }
            }

            is LaunchSyncGetOnOtherPlatforms -> {
                lifecycleScope.launch { syncDesktopAppPromotionLauncher.launch(this@SyncActivity, command.source) }
            }

            is RecoveryCodePDFSuccess -> {
                shareAction.shareFile(this, command.recoveryCodePDFFile)
            }

            is ShowDeviceUnsupported -> {
                startActivity(DeviceUnsupportedActivity.intent(this))
                finish()
            }

            is ShowError -> {
                showError(command)
            }

            is ShowMessage -> {
                Snackbar.make(binding.root, command.message, Snackbar.LENGTH_LONG).show()
            }

            is ShowPreviousSessionReady -> {
                restoreSavedAccountLauncher.launch(
                    PreviousSessionReadyContract.Input(syncEntryPoint = command.syncEntryPoint, launchSource = command.launchSource),
                )
            }

            is SyncWithAnotherDevice -> {
                syncWithAnotherDeviceLauncher.launch(
                    ReadSyncCodeContract.Input(
                        syncEntryPoint = SyncEntryPoint.SYNC_NEW_ACCOUNT,
                        launchSource = command.launchSource,
                    ),
                )
            }
        }
    }

    private fun handlePairingResult(result: SyncPairingResult) {
        when (result) {
            is SyncPairingResult.Success -> {
                viewModel.onDeviceConnected()
                when (result.syncEntryPoint) {
                    SyncEntryPoint.SYNC_NEW_ACCOUNT, SyncEntryPoint.RECOVER_SYNCED_DATA -> {
                        showRecoveryCodeLauncher.launch(
                            RecoveryCodeContract.Input(
                                deviceName = result.device.name,
                            ),
                        )
                    }

                    SyncEntryPoint.ADD_DEVICE -> Unit
                }
            }

            is SyncPairingResult.Failure -> {
                viewModel.onSyncThisDeviceCanceled()
                viewModel.onConnectionCancelled()
            }
        }
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyScrollableNavigationBarInsets(binding.contentScrollView)
    }

    private fun configureToolbar() {
        setSupportActionBar(binding.includeToolbar.toolbar)
        binding.includeToolbar.toolbar.setNavigationIcon(CommonR.drawable.ic_arrow_left_24)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
    }

    private fun configureSyncThisDeviceCta() {
        binding.includeDisabledView.syncThisDeviceToggle.setOnCheckedChangeListener(syncThisDeviceListener)
    }

    private fun configureSyncWithAnotherDeviceCta() {
        binding.includeDisabledView.syncWithAnotherDeviceButton.setOnClickListener {
            viewModel.onSyncWithAnotherDevice()
        }
        binding.includeEnabledView.syncWithAnotherDeviceItem.setOnClickListener {
            viewModel.onAddAnotherDevice()
        }
    }

    private fun configureRecoverDataCta() {
        binding.includeDisabledView.recoverDataItem.setOnClickListener {
            viewModel.onRecoverYourSyncedData()
        }
    }

    private fun configureDevicesRecyclerView() {
        binding.includeEnabledView.devicesRecycler.apply {
            layoutManager = LinearLayoutManager(this@SyncActivity)
            adapter = syncedDeviceAdapter
        }
    }

    private fun configureBookmarksSection() {
        binding.includeEnabledView.apply {
            val hasPlugins = syncSettingsPlugin.isNotEmpty()
            bookmarksSectionHeader.isVisible = hasPlugins
            bookmarksSectionContainer.isVisible = hasPlugins
            bookmarksSectionDivider.isVisible = hasPlugins

            if (hasPlugins) {
                syncSettingsPlugin.toSortedMap().forEach { (_, plugin) ->
                    bookmarksSectionContainer += plugin.getView(this@SyncActivity)
                }
            }
        }
    }

    private fun configureWarningMessages() {
        binding.includeEnabledView.apply {
            val hasPlugins = syncMessagesPlugin.isNotEmpty()
            warningsContainer.isVisible = hasPlugins

            if (hasPlugins) {
                syncMessagesPlugin.forEach { plugin ->
                    warningsContainer += plugin.getView(this@SyncActivity)
                }
            }
        }
    }

    private fun configureDeviceActivityItem() {
        binding.includeEnabledView.deviceActivityItem.setOnClickListener {
            viewModel.onDeviceActivityClicked()
        }
    }

    private fun configureNewLoginNotificationsCard() {
        binding.includeEnabledView.includeNewLoginNotificationsCard.apply {
            newLoginNotificationsCardEnable.setOnClickListener {
                viewModel.onEnableNotificationsClicked(shouldShowNotificationPermissionRationale())
            }
            newLoginNotificationsCardClose.setOnClickListener { viewModel.onEnableNotificationsCardCloseClicked() }
        }
    }

    private fun shouldShowNotificationPermissionRationale(): Boolean =
        Build.VERSION.SDK_INT >= 33 && ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.POST_NOTIFICATIONS)

    private fun configureNewDeviceBanner() {
        binding.includeEnabledView.includeNewDeviceBanner.apply {
            newDeviceBannerReview.setOnClickListener { viewModel.onNewDeviceBannerReviewClicked() }
            newDeviceBannerClose.setOnClickListener { viewModel.onNewDeviceBannerCloseClicked() }
        }
    }

    private fun configureRecoverySection() {
        binding.includeEnabledView.apply {
            restoreOnReinstallItem.setOnCheckedChangeListener(autoRestoreListener)
            downloadRecoveryCodeItem.setOnClickListener {
                viewModel.onSaveRecoveryCodeClicked()
            }
            copyRecoveryCodeItem.setOnClickListener {
                viewModel.onCopyRecoveryCodeClicked()
            }
        }
    }

    private fun configureGetOnOtherPlatformsItem() {
        binding.includeEnabledView.getOnOtherPlatformsItem.setListener(
            object : GetOnOtherPlatformsListItem.Listener {
                override fun onClickGetDesktopBrowser() {
                    viewModel.onGetOnOtherPlatformsClickedWhenSyncEnabled()
                }

                override fun onClickGetOnOtherPlatforms() {
                    viewModel.onGetOnOtherPlatformsClickedWhenSyncEnabled()
                }
            },
        )
        binding.includeDisabledView.getOnOtherPlatformsItem.setListener(
            object : GetOnOtherPlatformsListItem.Listener {
                override fun onClickGetDesktopBrowser() {
                    viewModel.onGetOnOtherPlatformsClickedWhenSyncDisabled()
                }

                override fun onClickGetOnOtherPlatforms() {
                    viewModel.onGetOnOtherPlatformsClickedWhenSyncDisabled()
                }
            },
        )
    }

    private fun configureDataExpirationNotice() {
        binding.includeEnabledView.expirationNoticeLabel.addClickableSpan(
            textSequence = getText(R.string.sync_simplified_settings_data_expiration_notice),
            spans = listOf(
                "learn_more_link" to object : DuckDuckGoClickableSpan() {
                    override fun onClick(widget: View) {
                        viewModel.onLearnMoreClicked()
                    }
                },
            ),
        )
    }

    private fun configureTurnOffSyncResultListener() {
        supportFragmentManager.setFragmentResultListener(TurnOffSyncBottomSheetDialog.REQUEST_KEY, this) { _, bundle ->
            BundleCompat.getParcelable(bundle, TurnOffSyncBottomSheetDialog.RESULT_KEY_CHOICE, Choice::class.java)?.let { choice ->
                when (choice) {
                    is Choice.TurnOffThisDevice -> {
                        viewModel.onTurnOffThisDeviceClicked(choice.device.toConnectedDevice())
                    }
                    is Choice.TurnOffAndDeleteServerData -> {
                        viewModel.onTurnOffAndDeleteServerDataClicked()
                    }
                }
            }
        }
    }

    private fun configureSyncWithDesktopResultListener() {
        supportFragmentManager.setFragmentResultListener(SyncWithDesktopBottomSheetDialog.REQUEST_KEY, this) { _, bundle ->
            val choice = BundleCompat.getSerializable(
                bundle,
                SyncWithDesktopBottomSheetDialog.RESULT_KEY_CHOICE,
                SyncWithDesktopBottomSheetDialog.Choice::class.java,
            )
            when (choice) {
                SyncWithDesktopBottomSheetDialog.Choice.SyncWithDesktop -> viewModel.onSyncWithDesktopSelected()
                SyncWithDesktopBottomSheetDialog.Choice.NoDesktopApp -> viewModel.onNoDesktopAppSelected()
                null -> Unit
            }
        }
    }

    private fun configureDataDeletionItem() {
        val color = ColorStateList.valueOf(getColorFromAttr(CommonR.attr.daxColorDestructive))
        binding.includeEnabledView.deleteAccountItem.apply {
            leadingIcon().imageTintList = color
            setPrimaryTextColorStateList(color)
            setOnClickListener { viewModel.onDeleteAccountClicked() }
        }
    }

    private fun askOpenNotificationSettings() {
        TextAlertDialogBuilder(this)
            .setTitle(R.string.syncNewLoginNotificationsSettingsDialogTitle)
            .setMessage(R.string.syncNewLoginNotificationsSettingsDialogMessage)
            .setPositiveButton(R.string.syncNewLoginNotificationsSettingsDialogConfirm)
            .setNegativeButton(CommonR.string.cancel, SECONDARY)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onOpenNotificationSettingsConfirmed()
                    }
                },
            )
            .setCancellable(true)
            .show()
    }

    private fun askDeleteServerData() {
        TextAlertDialogBuilder(this)
            .setTitle(R.string.sync_simplified_settings_delete_server_data_dialog_title_v2)
            .setMessage(getString(R.string.sync_simplified_settings_delete_server_data_dialog_body_v2))
            .setPositiveButton(R.string.sync_simplified_settings_delete_server_data_dialog_primary_button_v2, DESTRUCTIVE)
            .setNegativeButton(R.string.sync_simplified_settings_delete_server_data_dialog_secondary_button_v2, SECONDARY)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onDialogShown() {
                        viewModel.onDeleteServerDataConfirmationShown()
                    }

                    override fun onPositiveButtonClicked() {
                        viewModel.onDeleteServerDataConfirmed()
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onDeleteServerDataCancelled()
                    }

                    override fun onDialogCancelled() {
                        viewModel.onDeleteServerDataCancelled()
                    }
                },
            )
            .setCancellable(true)
            .show()
    }

    private fun askTurnOffThisDevice(device: ConnectedDevice) {
        val deviceName = device.deviceName
        TextAlertDialogBuilder(this)
            .setTitle(getString(R.string.sync_simplified_settings_turn_off_device_dialog_title, deviceName))
            .setMessage(getString(R.string.sync_simplified_settings_turn_off_device_dialog_body, deviceName))
            .setPositiveButton(R.string.sync_simplified_settings_turn_off_device_dialog_primary_button, DESTRUCTIVE_SECONDARY)
            .setNegativeButton(R.string.sync_simplified_settings_turn_off_device_dialog_secondary_button, SECONDARY)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onTurnOffSyncConfirmed(device)
                    }
                },
            )
            .setCancellable(true)
            .show()
    }

    private fun askSyncWithDesktop() {
        if (supportFragmentManager.findFragmentByTag(SyncWithDesktopBottomSheetDialog.TAG) != null) return

        SyncWithDesktopBottomSheetDialog
            .newInstance()
            .show(supportFragmentManager, SyncWithDesktopBottomSheetDialog.TAG)
    }

    private fun askTurnOffSync(command: AskTurnOffSync) {
        if (supportFragmentManager.findFragmentByTag(TurnOffSyncBottomSheetDialog.TAG) != null) return

        TurnOffSyncBottomSheetDialog
            .newInstance(
                thisDevice = ParcelableDevice.fromConnectedDevice(command.thisDevice),
                allDevices = command.allDevices.map(ParcelableDevice::fromConnectedDevice),
            )
            .show(supportFragmentManager, TurnOffSyncBottomSheetDialog.TAG)
    }

    private fun askSetupSyncDeepLink(barcodeSyncUrl: SyncBarcodeUrl, launchSource: String) {
        TextAlertDialogBuilder(this)
            .setTitle(R.string.sync_simplified_deep_link_confirmation_dialog_title)
            .setMessage(getString(R.string.sync_simplified_deep_link_confirmation_dialog_body, barcodeSyncUrl.deviceName))
            .setPositiveButton(R.string.sync_simplified_deep_link_confirmation_dialog_primary_button)
            .setNegativeButton(R.string.sync_simplified_deep_link_confirmation_dialog_secondary_button)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onUserAgreedToDeepLinkIntoSync(barcodeSyncUrl, launchSource)
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onUserDeclinedDeepLinkIntoSync()
                    }
                },
            )
            .show()
    }

    private fun showError(error: ShowError) {
        TextAlertDialogBuilder(this)
            .setTitle(R.string.sync_simplified_error_dialog_title)
            .setMessage(getString(error.message) + "\n" + error.reason)
            .setPositiveButton(R.string.sync_simplified_error_dialog_primary_button)
            .show()
    }
}
