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

import app.cash.turbine.test
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.remote.messaging.api.Action
import com.duckduckgo.remote.messaging.api.CardItem
import com.duckduckgo.remote.messaging.api.CardItemType
import com.duckduckgo.remote.messaging.api.Content
import com.duckduckgo.remote.messaging.api.Content.Placeholder
import com.duckduckgo.remote.messaging.api.RemoteMessage
import com.duckduckgo.remote.messaging.api.RemoteMessageModel
import com.duckduckgo.remote.messaging.api.Surface
import com.duckduckgo.remote.messaging.impl.RemoteMessagingRepository
import com.duckduckgo.remote.messaging.impl.YouTubeShortcutExperimentMetrics
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command
import com.duckduckgo.remote.messaging.impl.pixels.RemoteMessagingPixelName
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class CardsListRemoteMessageViewModelTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private lateinit var viewModel: CardsListRemoteMessageViewModel
    private val remoteMessagingRepository: RemoteMessagingRepository = mock()
    private val remoteMessagingModel: RemoteMessageModel = mock()
    private val commandActionMapper: CommandActionMapper = mock()
    private val cardsListPixelHelper: CardsListRemoteMessagePixelHelper = mock()
    private val pixel: Pixel = mock()
    private val youTubeShortcutExperimentMetrics: YouTubeShortcutExperimentMetrics = mock()

    @Before
    fun setup() {
        viewModel = CardsListRemoteMessageViewModel(
            remoteMessagingRepository = remoteMessagingRepository,
            remoteMessagingModel = remoteMessagingModel,
            commandActionMapper = commandActionMapper,
            dispatchers = coroutineTestRule.testDispatcherProvider,
            cardsListPixelHelper = cardsListPixelHelper,
            pixel = pixel,
            youTubeShortcutExperimentMetrics = youTubeShortcutExperimentMetrics,
        )
    }

    @Test
    fun whenInitCalledWithNullMessageIdThenDismissMessageCommandEmitted() = runTest {
        viewModel.commands.test {
            viewModel.init(null, launchedFromSettings = false)

            val command = awaitItem()
            assertTrue(command is Command.DismissMessage)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenInitCalledWithNullMessageIdThenViewStateRemainsNull() = runTest {
        viewModel.viewState.test {
            assertNull(awaitItem()) // Initial state

            viewModel.init(null, launchedFromSettings = false)

            // Wait briefly for any potential state updates
            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenInitCalledWithValidMessageIdThenViewStateUpdatedWithCardsListContent() = runTest {
        val messageId = "message-123"
        val cardItem = CardItem.ListItem(
            id = "id",
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Placeholder.CRITICAL_UPDATE,
            titleText = "Card 1",
            descriptionText = "Description 1",
            primaryAction = Action.Dismiss,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Placeholder.DDG_ANNOUNCE,
            listItems = listOf(cardItem),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.viewState.test {
            assertNull(awaitItem()) // Initial state

            viewModel.init(messageId, launchedFromSettings = false)

            val viewState = awaitItem()
            assertNotNull(viewState)

            // Verify header is first item
            val header = viewState?.modalListItems?.firstOrNull() as? ModalListItem.Header
            assertNotNull(header)
            assertEquals("Test Cards", header?.titleText)
            assertEquals(Placeholder.DDG_ANNOUNCE, header?.placeholder)
            assertNull(header?.imageFilePath)

            // Verify card items
            val cardItems = viewState?.modalListItems?.filterIsInstance<ModalListItem.CardListItem>()
            assertEquals(1, cardItems?.size)
            assertEquals(cardItem, cardItems?.first()?.cardItem)

            // Verify action
            assertEquals("Dismiss", viewState?.primaryActionText)
            assertEquals(Action.Dismiss, viewState?.primaryAction)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenInitCalledWithValidMessageIdAndExistingImageFileThenViewStateUpdatedWithCardsListContent() = runTest {
        val messageId = "message-123"
        val cardItem = CardItem.ListItem(
            id = "id",
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Content.Placeholder.CRITICAL_UPDATE,
            titleText = "Card 1",
            descriptionText = "Description 1",
            primaryAction = Action.Dismiss,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = listOf(cardItem),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)
        whenever(remoteMessagingModel.getRemoteMessageImageFile(Surface.MODAL)).thenReturn("imageFile")

        viewModel.viewState.test {
            assertNull(awaitItem()) // Initial state

            viewModel.init(messageId, launchedFromSettings = false)

            val viewState = awaitItem()
            assertNotNull(viewState)

            // Verify header is first item with image file path
            val header = viewState?.modalListItems?.firstOrNull() as? ModalListItem.Header
            assertNotNull(header)
            assertEquals("Test Cards", header?.titleText)
            assertEquals(Placeholder.DDG_ANNOUNCE, header?.placeholder)
            assertEquals("imageFile", header?.imageFilePath)

            // Verify card items
            val cardItems = viewState?.modalListItems?.filterIsInstance<ModalListItem.CardListItem>()
            assertEquals(1, cardItems?.size)
            assertEquals(cardItem, cardItems?.first()?.cardItem)

            // Verify action
            assertEquals("Dismiss", viewState?.primaryActionText)
            assertEquals(Action.Dismiss, viewState?.primaryAction)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenInitCalledWithNonCardsListContentThenViewStateRemainsNull() = runTest {
        val messageId = "message-123"
        val message = RemoteMessage(
            id = messageId,
            content = Content.Small(titleText = "Small Message", descriptionText = "Description"),
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.viewState.test {
            assertNull(awaitItem()) // Initial state

            viewModel.init(messageId, launchedFromSettings = false)

            // View state should remain null for non-CardsList content
            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenInitCalledWithNonExistentMessageIdThenViewStateRemainsNull() = runTest {
        val messageId = "non-existent"
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(null)

        viewModel.viewState.test {
            assertNull(awaitItem()) // Initial state

            viewModel.init(messageId, launchedFromSettings = false)

            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnMessageShownWithNullMessageThenNoPixelsFired() = runTest {
        viewModel.onMessageShown()

        verify(remoteMessagingModel, never()).onMessageShown(any())
        verify(cardsListPixelHelper, never()).fireCardItemShownPixel(any(), any())
    }

    @Test
    fun whenOnMessageShownWithValidMessageThenPixelsFiredForAllItems() = runTest {
        val messageId = "message-123"
        val cardItem1 = CardItem.ListItem(
            id = "item1",
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            titleText = "Card 1",
            descriptionText = "Description 1",
            primaryAction = Action.Dismiss,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardItem2 = CardItem.ListItem(
            id = "item2",
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Content.Placeholder.CRITICAL_UPDATE,
            titleText = "Card 2",
            descriptionText = "Description 2",
            primaryAction = Action.Dismiss,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = listOf(cardItem1, cardItem2),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.init(messageId, launchedFromSettings = false)

        viewModel.onMessageShown()

        verify(remoteMessagingModel).onMessageShown(eq(message))
        verify(cardsListPixelHelper).fireCardItemShownPixel(eq(message), eq(cardItem1))
        verify(cardsListPixelHelper).fireCardItemShownPixel(eq(message), eq(cardItem2))
    }

    @Test
    fun whenOnCloseButtonClickedWithNullMessageThenOnlyDismissCommandEmitted() = runTest {
        viewModel.commands.test {
            viewModel.onCloseButtonClicked()

            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnCloseButtonClickedWithValidMessageThenDismissMessageCommandEmittedAndPixelFired() = runTest {
        val messageId = "message-123"
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = emptyList(),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.init(messageId, launchedFromSettings = false)

        viewModel.commands.test {
            viewModel.onCloseButtonClicked()

            val command = awaitItem()
            assertTrue(command is Command.DismissMessage)

            cancelAndIgnoreRemainingEvents()
        }

        verify(cardsListPixelHelper).dismissCardsListMessage(eq(messageId), any())
        verify(youTubeShortcutExperimentMetrics, never()).onPromptCtaTapped()
    }

    @Test
    fun whenOnActionButtonClickedWithNullViewStateThenNoCommandEmitted() = runTest {
        viewModel.commands.test {
            viewModel.onActionButtonClicked()

            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnActionButtonClickedWithValidActionThenCommandEmittedAndModelUpdated() = runTest {
        val messageId = "message-123"
        val primaryAction = Action.Url("https://example.com")
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            listItems = emptyList(),
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            primaryAction = primaryAction,
            primaryActionText = "Action",
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        val expectedCommand = Command.SubmitUrl("https://example.com")
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)
        whenever(commandActionMapper.asCommand(eq(primaryAction))).thenReturn(expectedCommand)

        // Initialize view state
        viewModel.init(messageId, launchedFromSettings = false)

        viewModel.commands.test {
            viewModel.onActionButtonClicked()

            val command = awaitItem()
            assertTrue(command is Command.SubmitUrl)
            assertEquals("https://example.com", (command as Command.SubmitUrl).url)

            cancelAndIgnoreRemainingEvents()
        }

        verify(remoteMessagingModel).onPrimaryActionClicked(eq(message))
        verify(youTubeShortcutExperimentMetrics).onPromptCtaTapped()
    }

    @Test
    fun whenOnActionButtonClickedFromSettingsThenCommandEmittedAndPromptCtaTappedMetricNotSent() = runTest {
        val messageId = "message-123"
        val primaryAction = Action.Url("https://example.com")
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            listItems = emptyList(),
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            primaryAction = primaryAction,
            primaryActionText = "Action",
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        val expectedCommand = Command.SubmitUrl("https://example.com")
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)
        whenever(commandActionMapper.asCommand(eq(primaryAction))).thenReturn(expectedCommand)

        viewModel.init(messageId, launchedFromSettings = true)

        viewModel.commands.test {
            viewModel.onActionButtonClicked()

            val command = awaitItem()
            assertTrue(command is Command.SubmitUrl)
            assertEquals("https://example.com", (command as Command.SubmitUrl).url)

            cancelAndIgnoreRemainingEvents()
        }

        verify(remoteMessagingModel).onPrimaryActionClicked(eq(message))
        verify(youTubeShortcutExperimentMetrics, never()).onPromptCtaTapped()
    }

    @Test
    fun whenOnItemClickedWithNullMessageThenCommandEmittedButNoPixel() = runTest {
        val itemAction = Action.PlayStore("com.example.app")
        val cardItem = CardItem.ListItem(
            id = "id",
            titleText = "Test Card",
            descriptionText = "Description",
            primaryAction = itemAction,
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            type = CardItemType.TWO_LINE_LIST_ITEM,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val expectedCommand = Command.LaunchPlayStore("com.example.app")
        whenever(commandActionMapper.asCommand(eq(itemAction))).thenReturn(expectedCommand)

        viewModel.commands.test {
            viewModel.onItemClicked(cardItem)

            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnItemClickedWithValidMessageThenCommandEmittedAndPixelFired() = runTest {
        val messageId = "message-123"
        val itemAction = Action.PlayStore("com.example.app")
        val cardItem = CardItem.ListItem(
            id = "item1",
            titleText = "Test Card",
            descriptionText = "Description",
            primaryAction = itemAction,
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            type = CardItemType.TWO_LINE_LIST_ITEM,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = listOf(cardItem),
            primaryActionText = "Action",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        val expectedCommand = Command.LaunchPlayStore("com.example.app")
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)
        whenever(commandActionMapper.asCommand(eq(itemAction))).thenReturn(expectedCommand)

        viewModel.init(messageId, launchedFromSettings = false)

        viewModel.commands.test {
            viewModel.onItemClicked(cardItem)

            val command = awaitItem()
            assertTrue(command is Command.LaunchPlayStore)
            assertEquals("com.example.app", (command as Command.LaunchPlayStore).appPackage)

            cancelAndIgnoreRemainingEvents()
        }

        verify(cardsListPixelHelper).fireCardItemClickedPixel(eq(message), eq(cardItem))
    }

    @Test
    fun whenOnItemClickedWithNullPrimaryActionThenNoCommandEmittedAndNoPixelFired() = runTest {
        val messageId = "message-123"
        val cardItem = CardItem.ListItem(
            id = "item1",
            titleText = "Test Card",
            descriptionText = "Description",
            primaryAction = null,
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            type = CardItemType.TWO_LINE_LIST_ITEM,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = listOf(cardItem),
            primaryActionText = "Action",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.init(messageId, launchedFromSettings = false)

        viewModel.commands.test {
            viewModel.onItemClicked(cardItem)

            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }

        verify(commandActionMapper, never()).asCommand(any())
        verify(cardsListPixelHelper, never()).fireCardItemClickedPixel(any(), any())
    }

    @Test
    fun whenOnItemClickedMultipleTimesThenMultipleCommandsEmittedAndPixelsFired() = runTest {
        val messageId = "message-123"
        val itemAction1 = Action.Url("https://example1.com")
        val itemAction2 = Action.Url("https://example2.com")
        val cardItem1 = CardItem.ListItem(
            id = "id1",
            titleText = "Card 1",
            descriptionText = "Description 1",
            primaryAction = itemAction1,
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardItem2 = CardItem.ListItem(
            id = "id2",
            titleText = "Card 2",
            descriptionText = "Description 2",
            primaryAction = itemAction2,
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = listOf(cardItem1, cardItem2),
            primaryActionText = "Action",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)
        whenever(commandActionMapper.asCommand(eq(itemAction1))).thenReturn(Command.SubmitUrl("https://example1.com"))
        whenever(commandActionMapper.asCommand(eq(itemAction2))).thenReturn(Command.SubmitUrl("https://example2.com"))

        viewModel.init(messageId, launchedFromSettings = false)

        viewModel.commands.test {
            viewModel.onItemClicked(cardItem1)
            val command1 = awaitItem()
            assertEquals("https://example1.com", (command1 as Command.SubmitUrl).url)

            viewModel.onItemClicked(cardItem2)
            val command2 = awaitItem()
            assertEquals("https://example2.com", (command2 as Command.SubmitUrl).url)

            cancelAndIgnoreRemainingEvents()
        }

        verify(cardsListPixelHelper).fireCardItemClickedPixel(eq(message), eq(cardItem1))
        verify(cardsListPixelHelper).fireCardItemClickedPixel(eq(message), eq(cardItem2))
    }

    @Test
    fun whenCommandActionMapperCalledThenVerifyCorrectActionPassed() = runTest {
        val messageId = "message-123"
        val action = Action.DefaultBrowser
        val cardItem = CardItem.ListItem(
            id = "id",
            titleText = "Set Default Browser",
            descriptionText = "Make DDG your default",
            primaryAction = action,
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = listOf(cardItem),
            primaryActionText = "Action",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)
        whenever(commandActionMapper.asCommand(eq(action))).thenReturn(Command.LaunchDefaultBrowser)

        viewModel.init(messageId, launchedFromSettings = false)

        viewModel.onItemClicked(cardItem)

        verify(commandActionMapper).asCommand(eq(action))
    }

    @Test
    fun whenInitCalledWithCardItemsWithoutImageUrlThenNoImagePathResolution() = runTest {
        val messageId = "message-123"
        val cardItem = CardItem.ListItem(
            id = "item1",
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Placeholder.CRITICAL_UPDATE,
            titleText = "Card 1",
            descriptionText = "Description 1",
            primaryAction = Action.Dismiss,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
        )
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Placeholder.DDG_ANNOUNCE,
            listItems = listOf(cardItem),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.viewState.test {
            assertNull(awaitItem()) // Initial state

            viewModel.init(messageId, launchedFromSettings = false)

            val viewState = awaitItem()
            assertNotNull(viewState)

            val cardItems = viewState?.modalListItems?.filterIsInstance<ModalListItem.CardListItem>()
            assertEquals(1, cardItems?.size)
            assertNull(cardItems?.get(0)?.imageFilePath)

            verify(remoteMessagingRepository, never()).getItemImageFilePath(any(), any())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenInitCalledWithCardItemImagesThenViewStateIncludesImagePaths() = runTest {
        val messageId = "message-123"
        val cardItem1 = CardItem.ListItem(
            id = "item1",
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Placeholder.IMAGE_AI,
            titleText = "Card 1",
            descriptionText = "Description 1",
            primaryAction = Action.Dismiss,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            imageUrl = "https://example.com/image1.png",
        )
        val cardItem2 = CardItem.ListItem(
            id = "item2",
            type = CardItemType.TWO_LINE_LIST_ITEM,
            placeholder = Placeholder.RADAR,
            titleText = "Card 2",
            descriptionText = "Description 2",
            primaryAction = Action.Dismiss,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            imageUrl = "https://example.com/image2.png",
        )
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Placeholder.DDG_ANNOUNCE,
            listItems = listOf(cardItem1, cardItem2),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)
        whenever(remoteMessagingRepository.getItemImageFilePath(eq(message), eq("item1"))).thenReturn("/path/to/item1.png")
        whenever(remoteMessagingRepository.getItemImageFilePath(eq(message), eq("item2"))).thenReturn(null)

        viewModel.viewState.test {
            assertNull(awaitItem()) // Initial state

            viewModel.init(messageId, launchedFromSettings = false)

            val viewState = awaitItem()
            assertNotNull(viewState)

            val cardItems = viewState?.modalListItems?.filterIsInstance<ModalListItem.CardListItem>()
            assertEquals(2, cardItems?.size)
            assertEquals("/path/to/item1.png", cardItems?.get(0)?.imageFilePath)
            assertNull(cardItems?.get(1)?.imageFilePath)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenRemoteImageLoadSuccessThenPixelFired() = runTest {
        val messageId = "message-123"
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = emptyList(),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.init(messageId, launchedFromSettings = false)
        viewModel.onImageLoadSuccess(ImageLoadSource.Header)

        verify(pixel).fire(
            RemoteMessagingPixelName.REMOTE_MESSAGE_IMAGE_LOAD_SUCCESS,
            mapOf(Pixel.PixelParameter.MESSAGE_SHOWN to messageId),
        )
    }

    @Test
    fun whenRemoteImageLoadFailedThenPixelFired() = runTest {
        val messageId = "message-123"
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = emptyList(),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.init(messageId, launchedFromSettings = false)
        viewModel.onImageLoadFailed(ImageLoadSource.Header)

        verify(pixel).fire(
            RemoteMessagingPixelName.REMOTE_MESSAGE_IMAGE_LOAD_FAILED,
            mapOf(Pixel.PixelParameter.MESSAGE_SHOWN to messageId),
        )
    }

    @Test
    fun whenCardImageLoadSuccessThenCardPixelFired() = runTest {
        val messageId = "message-123"
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = emptyList(),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.init(messageId, launchedFromSettings = false)
        viewModel.onImageLoadSuccess(ImageLoadSource.CardItem("card-1"))

        verify(pixel).fire(
            RemoteMessagingPixelName.REMOTE_MESSAGE_CARD_IMAGE_LOAD_SUCCESS,
            mapOf(Pixel.PixelParameter.MESSAGE_SHOWN to messageId, "card" to "card-1"),
        )
    }

    @Test
    fun whenCardImageLoadFailedThenCardPixelFired() = runTest {
        val messageId = "message-123"
        val cardsList = Content.CardsList(
            titleText = "Test Cards",
            descriptionText = "Description",
            placeholder = Content.Placeholder.DDG_ANNOUNCE,
            listItems = emptyList(),
            primaryActionText = "Dismiss",
            primaryAction = Action.Dismiss,
        )
        val message = RemoteMessage(
            id = messageId,
            content = cardsList,
            matchingRules = emptyList(),
            exclusionRules = emptyList(),
            surfaces = listOf(Surface.MODAL),
        )
        whenever(remoteMessagingRepository.getMessageById(eq(messageId))).thenReturn(message)

        viewModel.init(messageId, launchedFromSettings = false)
        viewModel.onImageLoadFailed(ImageLoadSource.CardItem("card-1"))

        verify(pixel).fire(
            RemoteMessagingPixelName.REMOTE_MESSAGE_CARD_IMAGE_LOAD_FAILED,
            mapOf(Pixel.PixelParameter.MESSAGE_SHOWN to messageId, "card" to "card-1"),
        )
    }
}
