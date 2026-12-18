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

package com.duckduckgo.sync.impl.promotion.passwords

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.autofill.api.promotion.PasswordsScreenPromotionPlugin
import com.duckduckgo.autofill.api.promotion.PasswordsScreenPromotionPlugin.Callback
import com.duckduckgo.autofill.api.promotion.PasswordsScreenPromotionPlugin.Companion.PRIORITY_KEY_SYNC_MULTI_DEVICE_PROMO
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.codegen.annotations.PriorityKey
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.sync.api.SyncActivityStartSyncFlow
import com.duckduckgo.sync.impl.ConnectedDevicesRepository
import com.duckduckgo.sync.impl.databinding.ViewSyncPasswordsMultiDevicePromotionBinding
import com.duckduckgo.sync.impl.pixels.SyncPixelName
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters
import com.duckduckgo.sync.impl.promotion.SyncDesktopAppPromotionLauncher
import com.duckduckgo.sync.impl.promotion.SyncGetOnOtherPlatformsLaunchSource
import com.duckduckgo.sync.impl.promotion.SyncPromotionDataStore
import com.duckduckgo.sync.impl.promotion.SyncPromotionDataStore.PromotionType.PasswordsScreenMultiDevice
import com.duckduckgo.sync.impl.promotion.passwords.SyncPasswordsMultiDevicePromotionViewModel.Command
import com.duckduckgo.sync.impl.promotion.passwords.SyncPasswordsMultiDevicePromotionViewModel.Command.DismissPromotion
import com.duckduckgo.sync.impl.promotion.passwords.SyncPasswordsMultiDevicePromotionViewModel.Command.LaunchGetDesktopApp
import com.duckduckgo.sync.impl.promotion.passwords.SyncPasswordsMultiDevicePromotionViewModel.Command.LaunchSyncSettings
import dev.zacsweers.metro.ContributesIntoMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesIntoMap(scope = AppScope::class)
@PriorityKey(PRIORITY_KEY_SYNC_MULTI_DEVICE_PROMO)
class SyncPasswordsMultiDevicePromotionPlugin @Inject constructor(
    private val promotion: SyncPasswordsMultiDevicePromotion,
    private val brandDesign: AppBrandDesignUpdateToggles,
) : PasswordsScreenPromotionPlugin {

    override suspend fun getView(context: Context, numberSavedPasswords: Int): View? {
        return if (promotion.canShowPromotion(numberSavedPasswords)) {
            SyncPasswordsMultiDevicePromotionView(context, brandDesign.miniMessage().isEnabled())
        } else {
            null
        }
    }
}

@InjectWith(ViewScope::class)
class SyncPasswordsMultiDevicePromotionView(
    context: Context,
    useMiniMessage: Boolean,
) : FrameLayout(context) {

    @Inject
    lateinit var viewModelFactory: ViewViewModelFactory

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var syncDesktopAppPromotionLauncher: SyncDesktopAppPromotionLauncher

    private val binding: ViewSyncPasswordsMultiDevicePromotionBinding by viewBinding()

    private val viewModel: SyncPasswordsMultiDevicePromotionViewModel by lazy {
        ViewModelProvider(findViewTreeViewModelStoreOwner()!!, viewModelFactory)[SyncPasswordsMultiDevicePromotionViewModel::class.java]
    }

    private var job: ConflatedJob = ConflatedJob()

    init {
        val connect = { viewModel.syncPasswords() }
        val getApp = { viewModel.getDesktopApp() }
        val dismiss = { viewModel.dismissPromotion() }

        if (useMiniMessage) {
            binding.promoMessage.isVisible = false
            binding.miniMessage.apply {
                isVisible = true
                onPrimaryButtonClicked(connect)
                onSecondaryButtonClicked(getApp)
                onCloseButtonClicked(dismiss)
            }
        } else {
            binding.promoMessage.apply {
                onPrimaryButtonClicked(connect)
                onSecondaryButtonClicked(getApp)
                onCloseButtonClicked(dismiss)
            }
        }
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()

        job += viewModel.commands
            .onEach { processCommand(it) }
            .launchIn(findViewTreeLifecycleOwner()?.lifecycleScope!!)

        viewModel.recordImpression()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        job.cancel()
    }

    private suspend fun processCommand(command: Command) {
        when (command) {
            DismissPromotion -> (context as? Callback)?.onPromotionDismissed()
            LaunchSyncSettings -> launchSyncSettings()
            LaunchGetDesktopApp -> launchGetDesktopApp()
        }
    }

    private fun launchSyncSettings() {
        val callback = context as? Callback
        context.openSyncAndAwaitReturn(globalActivityStarter, SyncActivityStartSyncFlow(source = "promotion_passwords_multi_device")) { trip ->
            callback?.withSuppressedAuth(trip) ?: trip()
        }
    }

    private suspend fun launchGetDesktopApp() {
        syncDesktopAppPromotionLauncher.launch(context, SyncGetOnOtherPlatformsLaunchSource.SOURCE_PROMOTION_PASSWORDS)
    }
}

@ContributesViewModel(ViewScope::class)
class SyncPasswordsMultiDevicePromotionViewModel @Inject constructor(
    private val connectedDevicesRepository: ConnectedDevicesRepository,
    private val promotionDataStore: SyncPromotionDataStore,
    private val pixel: Pixel,
) : ViewModel() {
    private val _commands = Channel<Command>()

    val commands = _commands.receiveAsFlow()

    private var actionJob: Job? = null

    init {
        viewModelScope.launch {
            // We only invite users syncing with this device alone, so another device joining or this device leaving ends the promotion.
            connectedDevicesRepository.latestConnectedDeviceCountFlow().firstOrNull { it != 1 }
            _commands.send(DismissPromotion)
        }
    }

    fun recordImpression() {
        pixel.fire(SyncPixelName.SYNC_FEATURE_PROMOTION_DISPLAYED, pixelParams())
        viewModelScope.launch { promotionDataStore.recordPromoImpression(PasswordsScreenMultiDevice) }
    }

    fun syncPasswords() {
        if (actionJob?.isActive == true) return

        actionJob = viewModelScope.launch {
            pixel.fire(SyncPixelName.SYNC_FEATURE_PROMOTION_CONFIRMED, pixelParams())
            _commands.send(LaunchSyncSettings)
        }
    }

    fun getDesktopApp() {
        if (actionJob?.isActive == true) return

        actionJob = viewModelScope.launch {
            _commands.send(LaunchGetDesktopApp)
        }
    }

    fun dismissPromotion() {
        if (actionJob?.isActive == true) return

        actionJob = viewModelScope.launch {
            pixel.fire(SyncPixelName.SYNC_FEATURE_PROMOTION_DISMISSED, pixelParams())
            promotionDataStore.recordPromoDismissed(PasswordsScreenMultiDevice)
            _commands.send(DismissPromotion)
        }
    }

    private fun pixelParams() = mapOf(SyncPixelParameters.SYNC_FEATURE_PROMOTION_SOURCE to PIXEL_SOURCE)

    sealed interface Command {
        data object DismissPromotion : Command
        data object LaunchSyncSettings : Command
        data object LaunchGetDesktopApp : Command
    }

    private companion object {
        const val PIXEL_SOURCE = "passwords_multi_device"
    }
}
