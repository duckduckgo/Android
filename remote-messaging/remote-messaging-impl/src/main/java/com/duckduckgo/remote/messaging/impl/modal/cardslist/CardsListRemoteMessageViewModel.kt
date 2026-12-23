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

package com.duckduckgo.remote.messaging.impl.modal.cardslist

import android.annotation.SuppressLint
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.widget.WidgetType
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.remote.messaging.api.Action
import com.duckduckgo.remote.messaging.api.CardItem
import com.duckduckgo.remote.messaging.api.Content
import com.duckduckgo.remote.messaging.api.RemoteMessage
import com.duckduckgo.remote.messaging.api.RemoteMessageModel
import com.duckduckgo.remote.messaging.api.Surface
import com.duckduckgo.remote.messaging.impl.RemoteMessagingRepository
import com.duckduckgo.remote.messaging.impl.YouTubeShortcutExperimentMetrics
import com.duckduckgo.remote.messaging.impl.modal.cardslist.RealCardsListRemoteMessagePixelHelper.Companion.PARAM_NAME_CARD_ID
import com.duckduckgo.remote.messaging.impl.modal.cardslist.RealCardsListRemoteMessagePixelHelper.Companion.PARAM_NAME_DISMISS_TYPE
import com.duckduckgo.remote.messaging.impl.modal.cardslist.RealCardsListRemoteMessagePixelHelper.Companion.PARAM_VALUE_CLOSE_BUTTON
import com.duckduckgo.remote.messaging.impl.pixels.RemoteMessagingPixelName
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed class ImageLoadSource {
    data object Header : ImageLoadSource()
    data class CardItem(val cardId: String) : ImageLoadSource()
}

@SuppressLint("NoLifecycleObserver")
@ContributesViewModel(ViewScope::class)
class CardsListRemoteMessageViewModel @Inject constructor(
    private val remoteMessagingRepository: RemoteMessagingRepository,
    private val remoteMessagingModel: RemoteMessageModel,
    private val commandActionMapper: CommandActionMapper,
    private val dispatchers: DispatcherProvider,
    private val cardsListPixelHelper: CardsListRemoteMessagePixelHelper,
    private val pixel: Pixel,
    private val youTubeShortcutExperimentMetrics: YouTubeShortcutExperimentMetrics,
) : ViewModel(), DefaultLifecycleObserver, CardItemClickListener {

    private val _viewState = MutableStateFlow<ViewState?>(null)
    private val _command = Channel<Command>(1, BufferOverflow.DROP_OLDEST)

    val commands: Flow<Command> = _command.receiveAsFlow()
    val viewState: Flow<ViewState?> = _viewState.asStateFlow()

    private var lastRemoteMessageSeen: RemoteMessage? = null
    private var launchedFromSettings = false

    fun init(messageId: String?, launchedFromSettings: Boolean) {
        this.launchedFromSettings = launchedFromSettings
        if (messageId == null) {
            viewModelScope.launch {
                _command.send(Command.DismissMessage)
            }
            return
        }

        viewModelScope.launch(dispatchers.io()) {
            val message = remoteMessagingRepository.getMessageById(messageId)
            val newMessage = message?.id != lastRemoteMessageSeen?.id
            if (newMessage) {
                lastRemoteMessageSeen = message
            }
            val cardsList = message?.content as? Content.CardsList
            val imageFile = remoteMessagingModel.getRemoteMessageImageFile(Surface.MODAL)
            if (cardsList != null) {
                _viewState.value = buildViewState(message, cardsList, imageFile)
            } else {
                _command.send(Command.DismissMessage)
            }
        }
    }

    fun onMessageShown() {
        val message = lastRemoteMessageSeen ?: return
        viewModelScope.launch {
            remoteMessagingModel.onMessageShown(message)
            _viewState.value?.modalListItems
                ?.filterIsInstance<ModalListItem.CardListItem>()
                ?.forEach { item ->
                    cardsListPixelHelper.fireCardItemShownPixel(message, item.cardItem)
                }
        }
    }

    fun onCloseButtonClicked() {
        val message = lastRemoteMessageSeen ?: return
        viewModelScope.launch {
            _command.send(Command.DismissMessage)
            val customParams = mapOf(
                PARAM_NAME_DISMISS_TYPE to PARAM_VALUE_CLOSE_BUTTON,
            )
            withContext(dispatchers.io()) {
                cardsListPixelHelper.dismissCardsListMessage(message.id, customParams)
            }
        }
    }

    fun onActionButtonClicked() {
        val message = lastRemoteMessageSeen ?: return
        viewModelScope.launch {
            val action = _viewState.value?.primaryAction
            action?.let {
                val command = commandActionMapper.asCommand(it)
                _command.send(command)
                remoteMessagingModel.onPrimaryActionClicked(message)
                // A message reopened from Settings was not shown by the Modal Coordinator, so it is not a prompt.
                if (!launchedFromSettings) youTubeShortcutExperimentMetrics.onPromptCtaTapped()
            }
        }
    }

    private suspend fun buildViewState(
        message: RemoteMessage,
        cardsList: Content.CardsList,
        imageFilePath: String?,
    ): ViewState {
        val items = mutableListOf<ModalListItem>()

        items.add(
            ModalListItem.Header(
                titleText = cardsList.titleText,
                placeholder = cardsList.placeholder,
                imageUrl = cardsList.imageUrl,
                imageFilePath = imageFilePath,
            ),
        )

        items.addAll(
            cardsList.listItems.map { cardItem ->
                val itemImagePath = if (cardItem is CardItem.ListItem && !cardItem.imageUrl.isNullOrEmpty()) {
                    remoteMessagingRepository.getItemImageFilePath(message, cardItem.id)
                } else {
                    null
                }
                ModalListItem.CardListItem(id = cardItem.id, cardItem = cardItem, imageFilePath = itemImagePath)
            },
        )

        return ViewState(
            modalListItems = items,
            primaryActionText = cardsList.primaryActionText,
            primaryAction = cardsList.primaryAction,
        )
    }

    fun onImageLoadFailed(source: ImageLoadSource) {
        val (pixelName, params) = when (source) {
            is ImageLoadSource.Header ->
                RemoteMessagingPixelName.REMOTE_MESSAGE_IMAGE_LOAD_FAILED to
                    mapOf(Pixel.PixelParameter.MESSAGE_SHOWN to lastRemoteMessageSeen?.id.orEmpty())
            is ImageLoadSource.CardItem ->
                RemoteMessagingPixelName.REMOTE_MESSAGE_CARD_IMAGE_LOAD_FAILED to
                    mapOf(
                        Pixel.PixelParameter.MESSAGE_SHOWN to lastRemoteMessageSeen?.id.orEmpty(),
                        PARAM_NAME_CARD_ID to source.cardId,
                    )
        }
        pixel.fire(pixelName, params)
    }

    fun onImageLoadSuccess(source: ImageLoadSource) {
        val (pixelName, params) = when (source) {
            is ImageLoadSource.Header ->
                RemoteMessagingPixelName.REMOTE_MESSAGE_IMAGE_LOAD_SUCCESS to
                    mapOf(Pixel.PixelParameter.MESSAGE_SHOWN to lastRemoteMessageSeen?.id.orEmpty())
            is ImageLoadSource.CardItem ->
                RemoteMessagingPixelName.REMOTE_MESSAGE_CARD_IMAGE_LOAD_SUCCESS to
                    mapOf(
                        Pixel.PixelParameter.MESSAGE_SHOWN to lastRemoteMessageSeen?.id.orEmpty(),
                        PARAM_NAME_CARD_ID to source.cardId,
                    )
        }
        pixel.fire(pixelName, params)
    }

    override fun onItemClicked(item: CardItem.ListItem) {
        item.primaryAction?.let { action ->
            viewModelScope.launch {
                val message = lastRemoteMessageSeen ?: return@launch
                val command = commandActionMapper.asCommand(action)
                _command.send(command)
                cardsListPixelHelper.fireCardItemClickedPixel(message, item)
            }
        }
    }

    data class ViewState(
        val modalListItems: List<ModalListItem>,
        val primaryActionText: String,
        val primaryAction: Action?,
    )

    sealed class Command {
        data object DismissMessage : Command()
        data class LaunchPlayStore(val appPackage: String) : Command()
        data class SubmitUrl(val url: String) : Command()
        data class SubmitUrlInContext(val url: String) : Command()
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
}
