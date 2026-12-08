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

package com.duckduckgo.app.browser.newtab

import android.annotation.SuppressLint
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.browser.remotemessage.CommandActionMapper
import com.duckduckgo.app.cta.db.DismissedCtaDao
import com.duckduckgo.app.cta.model.CtaId
import com.duckduckgo.app.cta.ui.CtaViewModel
import com.duckduckgo.app.generalsettings.showonapplaunch.rmf.AfterIdleMessageTriggerProvider
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.widget.WidgetType
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.playstore.PlayStoreUtils
import com.duckduckgo.mobile.android.app.tracking.AppTrackingProtection
import com.duckduckgo.promptscoordinator.api.PromptExposureReporter
import com.duckduckgo.promptscoordinator.api.PromptType
import com.duckduckgo.promptscoordinator.api.PromptsCoordinator
import com.duckduckgo.remote.messaging.api.Action
import com.duckduckgo.remote.messaging.api.Content
import com.duckduckgo.remote.messaging.api.RemoteMessage
import com.duckduckgo.remote.messaging.api.RemoteMessageModel
import com.duckduckgo.remote.messaging.api.Surface
import com.duckduckgo.remote.messaging.impl.pixels.RemoteMessagingPixelName
import com.duckduckgo.savedsites.api.SavedSitesRepository
import com.duckduckgo.savedsites.api.models.SavedSite.Favorite
import com.duckduckgo.sync.api.engine.SyncEngine
import com.duckduckgo.sync.api.engine.SyncEngine.SyncTrigger.FEATURE_READ
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("NoLifecycleObserver") // we don't observe app lifecycle
@OptIn(ExperimentalCoroutinesApi::class)
class NewTabPageViewModel @AssistedInject constructor(
    @Assisted private val showDaxLogo: Boolean,
    @Assisted private val tabNextStepsState: TabNextStepsState,
    private val dispatchers: DispatcherProvider,
    private val remoteMessagingModel: RemoteMessageModel,
    private val afterIdleMessageTriggerProvider: AfterIdleMessageTriggerProvider,
    private val playStoreUtils: PlayStoreUtils,
    private val savedSitesRepository: SavedSitesRepository,
    private val syncEngine: SyncEngine,
    private val commandActionMapper: CommandActionMapper,
    private val dismissedCtaDao: DismissedCtaDao,
    private val settingsDataStore: SettingsDataStore,
    private val lowPriorityMessagingModel: LowPriorityMessagingModel,
    private val appTrackingProtection: AppTrackingProtection,
    private val pixel: Pixel,
    private val ctaViewModel: CtaViewModel,
    private val promptsCoordinator: PromptsCoordinator,
    private val promptExposureReporter: PromptExposureReporter,
    browserMode: BrowserMode,
) : ViewModel(), DefaultLifecycleObserver {

    data class ViewState(
        private val showDaxLogo: Boolean,
        private val appTpEnabled: Boolean = false,
        val isFireMode: Boolean = false,
        val message: RemoteMessage? = null,
        val messageImageFilePath: String? = null,
        val newMessage: Boolean = false,
        val onboardingComplete: Boolean = false,
        val favourites: List<Favorite>? = null,
        val lowPriorityMessage: LowPriorityMessage? = null,
        /** The tab's input card sits at the Duck.ai composer, where favourites give way to the Duck.ai logo. */
        val favouritesYieldToDuckAi: Boolean = false,
    ) {

        private val isLoadingContent = favourites == null
        val showFavourites = !favouritesYieldToDuckAi && favourites?.isNotEmpty() == true
        private val hasContentThatDisplacesHomeLogo = onboardingComplete &&
            message != null ||
            showFavourites
        private val hasLowPriorityMessage = lowPriorityMessage != null

        val showFireTabEmptyState = isFireMode
        val showNextSteps = onboardingComplete && message?.content is Content.ActionableItems
        val shouldShowLogo = !isFireMode && !isLoadingContent && !hasContentThatDisplacesHomeLogo && showDaxLogo
        val hasContent = isFireMode ||
            isLoadingContent ||
            (shouldShowLogo || hasContentThatDisplacesHomeLogo || appTpEnabled || hasLowPriorityMessage)
    }

    private data class ViewStateSnapshot(
        val favourites: List<Favorite>,
        val remoteMessage: RemoteMessage?,
        val hiddenForThisTab: Boolean,
    )

    sealed class Command {
        data object DismissMessage : Command()
        data class LaunchPlayStore(val appPackage: String) : Command()
        data class SubmitUrl(val url: String) : Command()
        data object LaunchDefaultBrowser : Command()
        data object LaunchAppTPOnboarding : Command()
        data class SharePromoLinkRMF(
            val url: String,
            val shareTitle: String,
        ) : Command()

        data class LaunchScreen(
            val screen: String,
            val payload: String,
        ) : Command()

        data object LaunchDefaultCredentialProvider : Command()
        data class LaunchAddWidget(val widgetType: WidgetType) : Command()
    }

    private var lastRemoteMessageSeen: RemoteMessage? = null
    private var lastRemoteMessageReportedId: String? = null
    private val _viewState = MutableStateFlow(
        ViewState(showDaxLogo = showDaxLogo, isFireMode = browserMode == BrowserMode.FIRE),
    )
    val viewState = _viewState.asStateFlow()

    private val command = Channel<Command>(1, BufferOverflow.DROP_OLDEST)
    internal fun commands(): Flow<Command> = command.receiveAsFlow()

    override fun onStart(owner: LifecycleOwner) {
        super.onStart(owner)

        viewModelScope.launch(dispatchers.io()) {
            combine(
                savedSitesRepository.getFavorites(),
                afterIdleMessageTriggerProvider.activeTrigger()
                    .flatMapLatest { trigger ->
                        remoteMessagingModel.observeActiveMessages(trigger)
                    }
                    .map { message ->
                        if (message?.surfaces?.contains(Surface.NEW_TAB_PAGE) == true) message else null
                    },
                tabNextStepsState.nextStepsAllowed,
            ) { favorites, activeMessage, nextStepsAllowed ->
                if (favorites.isNotEmpty()) {
                    syncEngine.triggerSync(FEATURE_READ)
                }
                val hiddenForThisTab = !nextStepsAllowed && activeMessage?.content is Content.ActionableItems
                val message = activeMessage.takeUnless { hiddenForThisTab }
                ViewStateSnapshot(favorites, message, hiddenForThisTab)
            }
                .flowOn(dispatchers.io())
                .onEach { snapshot ->
                    // The card shares the NTP prompt surface with modals, so it renders only while
                    // holding a claim, and re-checks on the next render when refused.
                    val remoteMessage = snapshot.remoteMessage
                    val message = remoteMessage?.takeIf { promptsCoordinator.tryClaim(PromptType.NTP_CARD) }
                    // A card hidden only for this tab is still active and may be on screen in another tab,
                    // so releasing here would start the quiet gap and hide it everywhere.
                    if (remoteMessage == null && !snapshot.hiddenForThisTab) {
                        promptsCoordinator.onClaimDone(PromptType.NTP_CARD)
                    }

                    // A card waiting for the surface has not gone away: clearing the baseline would
                    // re-report it to RMF as newly shown, and anything filling the slot meanwhile
                    // would keep it hidden on return.
                    val awaitingSurface = remoteMessage != null && message == null
                    val newMessage = !awaitingSurface && message?.id != lastRemoteMessageSeen?.id
                    if (newMessage) {
                        lastRemoteMessageSeen = message
                    }

                    withContext(dispatchers.io()) {
                        val messageImageFilePath = remoteMessagingModel.getRemoteMessageImageFile(Surface.NEW_TAB_PAGE)
                        val onboardingComplete = isHomeOnboardingComplete()
                        reportRemoteMessageCardExposure(message, onboardingComplete)
                        _viewState.emit(
                            viewState.value.copy(
                                message = message,
                                messageImageFilePath = messageImageFilePath,
                                newMessage = newMessage,
                                favourites = snapshot.favourites,
                                onboardingComplete = onboardingComplete,
                                lowPriorityMessage = if (!newMessage && !awaitingSurface) lowPriorityMessagingModel.getMessage() else null,
                            ),
                        )
                    }
                }
                .flowOn(dispatchers.main())
                .launchIn(viewModelScope)
        }

        viewModelScope.launch {
            _viewState.update {
                it.copy(appTpEnabled = appTrackingProtection.isEnabled())
            }
        }
    }

    fun onFavouritesYieldToDuckAi(yieldToDuckAi: Boolean) {
        _viewState.update { it.copy(favouritesYieldToDuckAi = yieldToDuckAi) }
    }

    private fun reportRemoteMessageCardExposure(message: RemoteMessage?, onboardingComplete: Boolean) {
        if (message == null || !onboardingComplete || message.id == lastRemoteMessageReportedId) return
        lastRemoteMessageReportedId = message.id
        promptExposureReporter.reportNewTabPageCardShown(message.id)
    }

    // We only want to show New Tab when the Home CTAs from Onboarding has finished
    // https://app.asana.com/0/1157893581871903/1207769731595075/f
    private suspend fun isHomeOnboardingComplete(): Boolean {
        return ctaViewModel.areBubbleDaxDialogsCompleted() ||
            settingsDataStore.hideTips ||
            dismissedCtaDao.exists(CtaId.ADD_WIDGET)
    }

    fun onMessageShown() {
        val message = lastRemoteMessageSeen ?: return
        viewModelScope.launch {
            remoteMessagingModel.onMessageShown(message)
        }
    }

    fun onMessageCloseButtonClicked() {
        val message = lastRemoteMessageSeen ?: return
        viewModelScope.launch {
            remoteMessagingModel.onMessageDismissed(message)
            remoteMessagingModel.clearMessageImage(Surface.NEW_TAB_PAGE)
        }
    }

    fun onMessagePrimaryButtonClicked() {
        val message = lastRemoteMessageSeen ?: return
        viewModelScope.launch {
            val action = remoteMessagingModel.onPrimaryActionClicked(message) ?: return@launch
            remoteMessagingModel.clearMessageImage(Surface.NEW_TAB_PAGE)
            val tabCommand = commandActionMapper.asNewTabCommand(action)
            command.send(tabCommand)
        }
    }

    fun onMessageSecondaryButtonClicked() {
        val message = lastRemoteMessageSeen ?: return
        viewModelScope.launch {
            val action = remoteMessagingModel.onSecondaryActionClicked(message) ?: return@launch
            remoteMessagingModel.clearMessageImage(Surface.NEW_TAB_PAGE)
            val tabCommand = commandActionMapper.asNewTabCommand(action)
            command.send(tabCommand)
        }
    }

    fun onMessageActionButtonClicked() {
        val message = lastRemoteMessageSeen ?: return
        viewModelScope.launch {
            val action = remoteMessagingModel.onActionClicked(message) ?: return@launch
            if (action !is Action.Share) {
                remoteMessagingModel.clearMessageImage(Surface.NEW_TAB_PAGE)
            }
            val tabCommand = commandActionMapper.asNewTabCommand(action)
            command.send(tabCommand)
        }
    }

    fun openPlayStore(appPackage: String) {
        playStoreUtils.launchPlayStore(appPackage)
    }

    fun onLowPriorityMessagePrimaryButtonClicked() {
        viewModelScope.launch {
            lowPriorityMessagingModel.getPrimaryButtonCommand()?.let { command.send(it) }
        }
    }

    fun onRemoteImageLoadFailed() {
        pixel.fire(
            RemoteMessagingPixelName.REMOTE_MESSAGE_IMAGE_LOAD_FAILED,
            mapOf(Pixel.PixelParameter.MESSAGE_SHOWN to lastRemoteMessageSeen?.id.orEmpty()),
        )
    }

    fun onRemoteImageLoadSuccess() {
        pixel.fire(
            RemoteMessagingPixelName.REMOTE_MESSAGE_IMAGE_LOAD_SUCCESS,
            mapOf(Pixel.PixelParameter.MESSAGE_SHOWN to lastRemoteMessageSeen?.id.orEmpty()),
        )
    }

    class NewTabPageViewModelProviderFactory(
        private val assistedFactory: NewTabPageViewModelFactory,
        private val showDaxLogo: Boolean,
        private val tabNextStepsState: TabNextStepsState,
    ) : ViewModelProvider.Factory {

        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return assistedFactory.create(showDaxLogo, tabNextStepsState) as T
        }
    }

    @AssistedFactory
    interface NewTabPageViewModelFactory {
        fun create(
            showDaxLogo: Boolean,
            tabNextStepsState: TabNextStepsState,
        ): NewTabPageViewModel
    }
}
