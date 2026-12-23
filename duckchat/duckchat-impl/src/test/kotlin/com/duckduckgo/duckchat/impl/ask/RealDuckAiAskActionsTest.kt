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

package com.duckduckgo.duckchat.impl.ask

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.browsermode.api.BrowserModeStateHolder
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.AskAboutImageResult
import com.duckduckgo.duckchat.api.AskAboutTabsResult
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.clienttools.CachedTabPages
import com.duckduckgo.duckchat.impl.clienttools.FakeTabPageContextRepository
import com.duckduckgo.duckchat.impl.contextual.ContextualChatInProgress
import com.duckduckgo.duckchat.impl.contextual.RealContextualPendingImages
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.helper.PendingChatAttachment
import com.duckduckgo.duckchat.impl.helper.RealPendingChatAttachmentsStore
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.ModelState
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.RealTabAttachmentRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachmentResolver
import com.duckduckgo.duckchat.store.impl.DuckAiChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class RealDuckAiAskActionsTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val duckChat: DuckChatInternal = mock {
        on { isEnabled() } doReturn true
        on { isNativeChatInputEnabled() } doReturn true
        on { isImageUploadEnabled() } doReturn true
    }
    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)
    private val textModel = model("text", supportsImageUpload = false)
    private val imageModel = model("image", supportsImageUpload = true)
    private val models = MutableStateFlow(ModelState(models = listOf(textModel, imageModel), selectedModelId = imageModel.id))
    private val modelManager: DuckAiModelManager = mock { on { modelState } doReturn models }
    private val image = ImageAttachment(id = "image", bitmap = mock(), base64Data = "", format = "png")
    private val imageFetcher: AskImageFetcher = mock()
    private val pendingAttachments = RealPendingChatAttachmentsStore()
    private val regularTabs: TabRepository = mock()
    private val fireTabs: TabRepository = mock()
    private val tabRepositoryProvider = object : BrowserModeDataProvider<TabRepository> {
        override fun forMode(mode: BrowserMode): TabRepository = if (mode == BrowserMode.FIRE) fireTabs else regularTabs
    }
    private val pageContexts = FakeTabPageContextRepository()
    private val launchIntent = Intent()
    private val browserNav: BrowserNav = mock { on { openDuckChat(any(), any(), anyOrNull(), any()) } doReturn launchIntent }
    private val context: Context = mock()
    private val contextualPendingImages = RealContextualPendingImages()
    private val contextualChatInProgress: ContextualChatInProgress = mock()
    private val chatStore: DuckAiChatStore = mock()

    private val activeMode = MutableStateFlow(BrowserMode.FIRE)
    private val browserModeStateHolder: BrowserModeStateHolder = mock { on { currentMode } doReturn activeMode }

    private val testee = RealDuckAiAskActions(
        duckChat = duckChat,
        duckChatFeature = duckChatFeature,
        modelManager = modelManager,
        imageFetcher = imageFetcher,
        pendingAttachments = pendingAttachments,
        tabAttachmentResolver = TabAttachmentResolver(CachedTabPages(lazy { tabRepositoryProvider }, pageContexts, duckChat), mock()),
        tabAttachmentRepository = RealTabAttachmentRepository(duckChatFeature),
        contextualPendingImages = contextualPendingImages,
        contextualChatInProgress = contextualChatInProgress,
        chatStore = chatStore,
        browserNav = browserNav,
        context = context,
        browserMode = BrowserMode.FIRE,
        browserModeStateHolder = browserModeStateHolder,
        dispatchers = coroutineRule.testDispatcherProvider,
        appCoroutineScope = coroutineRule.testScope,
    )

    @Before
    fun setUp() = runTest {
        duckChatFeature.askDuckAiLongPress().setRawStoredState(State(enable = true))
        duckChatFeature.chatTabAttachments().setRawStoredState(State(enable = true))
        duckChatFeature.askDuckAiTabs().setRawStoredState(State(enable = true))
        whenever(imageFetcher.fetch(IMAGE_URL, BrowserMode.FIRE, isDesktop = false)).thenReturn(image)
    }

    @Test
    fun whenEverythingIsEnabledAndAModelAcceptsImagesThenCanAskAboutImage() {
        assertTrue(testee.canAskAboutImage())
    }

    @Test
    fun whenDuckAiIsDisabledThenCannotAskAboutImage() {
        whenever(duckChat.isEnabled()).thenReturn(false)

        assertFalse(testee.canAskAboutImage())
    }

    @Test
    fun whenNativeChatInputIsDisabledThenCannotAskAboutImage() {
        whenever(duckChat.isNativeChatInputEnabled()).thenReturn(false)

        assertFalse(testee.canAskAboutImage())
    }

    @Test
    fun whenImageUploadIsDisabledThenCannotAskAboutImage() {
        whenever(duckChat.isImageUploadEnabled()).thenReturn(false)

        assertFalse(testee.canAskAboutImage())
    }

    @Test
    fun whenFlagIsDisabledThenCannotAskAboutImage() {
        duckChatFeature.askDuckAiLongPress().setRawStoredState(State(enable = false))

        assertFalse(testee.canAskAboutImage())
    }

    @Test
    fun whenNoModelAcceptsImagesThenCannotAskAboutImage() {
        models.value = ModelState(models = listOf(textModel), selectedModelId = textModel.id)

        assertFalse(testee.canAskAboutImage())
    }

    @Test
    fun whenTheOnlyModelThatAcceptsImagesIsLockedThenCannotAskAboutImage() {
        models.value = ModelState(models = listOf(textModel, imageModel.copy(isAccessible = false)), selectedModelId = textModel.id)

        assertFalse(testee.canAskAboutImage())
    }

    @Test
    fun whenModelsAreNotLoadedThenCanAskAboutImage() {
        models.value = ModelState()

        assertTrue(testee.canAskAboutImage())
    }

    @Test
    fun whenAskedThenNewChatOpensWithATokenForTheDownloadAndTheModel() = runTest {
        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        val pending = pendingImage()
        assertEquals(BrowserMode.FIRE, pending.mode)
        assertEquals(image, pending.image.await())
        assertEquals(imageModel, pending.model.await())
        verify(context).startActivity(launchIntent)
        assertTrue(launchIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun whenAskedFromADesktopTabThenTheImageIsFetchedAsDesktop() = runTest {
        whenever(imageFetcher.fetch(IMAGE_URL, BrowserMode.FIRE, isDesktop = true)).thenReturn(image)

        testee.askAboutImage(IMAGE_URL, isDesktop = true, TAB_ID)

        assertEquals(image, pendingImage().image.await())
    }

    @Test
    fun whenAskedThenNewChatOpensBeforeTheImageIsFetched() = runTest {
        whenever(imageFetcher.fetch(IMAGE_URL, BrowserMode.FIRE, isDesktop = false)).doSuspendableAnswer { awaitCancellation() }

        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        val pending = pendingImage()
        assertTrue(pending.image.isActive)
        pending.image.cancel()
    }

    @Test
    fun whenAskedThenNewChatOpensBeforeTheModelsAreLoaded() = runTest {
        models.value = ModelState()
        whenever(modelManager.fetchModels()).doSuspendableAnswer { awaitCancellation() }

        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        val pending = pendingImage()
        assertTrue(pending.model.isActive)
        pending.model.cancel()
    }

    @Test
    fun whenAskedThenTheEntryIsReported() = runTest {
        testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID)

        verify(duckChat).reportDuckChatEntry(DuckChatEntryPoint.IMAGE_LONG_PRESS, opensNewTab = true, hasPrompt = false)
    }

    @Test
    fun whenImageCannotBeFetchedThenTheChatStillOpensAndItsDownloadEndsEmpty() = runTest {
        whenever(imageFetcher.fetch(IMAGE_URL, BrowserMode.FIRE, isDesktop = false)).thenReturn(null)

        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertNull(pendingImage().image.await())
    }

    @Test
    fun whenAskingAboutImagesIsOffThenNotAskedAndNothingIsFetchedOrOpened() = runTest {
        duckChatFeature.askDuckAiLongPress().setRawStoredState(State(enable = false))

        assertEquals(AskAboutImageResult.NotAsked, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        verifyNoInteractions(imageFetcher, browserNav, context)
    }

    @Test
    fun whenModelsAreNotLoadedThenTheyAreLoadedBeforeTheModelIsPicked() = runTest {
        val loaded = models.value
        models.value = ModelState()
        whenever(modelManager.fetchModels()).thenAnswer { models.value = loaded }

        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertEquals(imageModel, pendingImage().model.await())
    }

    @Test
    fun whenModelsCannotBeLoadedThenTheChatOpensWithNoModelForTheImage() = runTest {
        models.value = ModelState()

        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertNull(pendingImage().model.await())
    }

    @Test
    fun whenNoModelAcceptsImagesThenTheChatOpensWithNoModelForTheImage() = runTest {
        models.value = ModelState(models = listOf(textModel), selectedModelId = textModel.id)

        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertNull(pendingImage().model.await())
        verify(context).startActivity(launchIntent)
    }

    @Test
    fun whenAskedThenTheModelIsLeftToTheChatsInput() = runTest {
        models.value = models.value.copy(selectedModelId = textModel.id)

        testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID)

        verify(modelManager, never()).selectModel(any())
    }

    @Test
    fun whenTheContextualSheetIsAvailableThenTheImageWaitsForTheTabsContextualChatAndNoTabOpens() = runTest {
        enableContextualSheet()

        assertEquals(AskAboutImageResult.AttachedToContextualChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        val token = contextualPendingImages.take(TAB_ID)!!
        val pending = pendingAttachments.take(token, BrowserMode.FIRE) as PendingChatAttachment.Image
        assertEquals(image, pending.image.await())
        assertEquals(imageModel, pending.model.await())
        verifyNoInteractions(browserNav, context)
    }

    @Test
    fun whenTheTabsContextualChatIsOnAModelThatCannotReadImagesThenTheImageOpensInANewChatTab() = runTest {
        enableContextualSheet()
        givenContextualChatOn(textModel)

        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertFalse(contextualPendingImages.has(TAB_ID))
        verify(context).startActivity(launchIntent)
        verify(duckChat).reportDuckChatEntry(DuckChatEntryPoint.IMAGE_LONG_PRESS, opensNewTab = true, hasPrompt = false)
    }

    @Test
    fun whenTheTabsContextualChatIsOnAModelThatReadsImagesThenTheImageJoinsIt() = runTest {
        enableContextualSheet()
        givenContextualChatOn(imageModel)

        assertEquals(AskAboutImageResult.AttachedToContextualChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertTrue(contextualPendingImages.has(TAB_ID))
        assertFalse(contextualPendingImages.startsNewChat(TAB_ID))
        verifyNoInteractions(browserNav, context)
    }

    @Test
    fun whenTheTabsContextualChatWasDeletedThenTheImageWaitsForANewContextualChat() = runTest {
        enableContextualSheet()
        givenContextualChatOn(imageModel)
        whenever(chatStore.getChatById("chat")).thenReturn(null)

        assertEquals(AskAboutImageResult.AttachedToContextualChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertTrue(contextualPendingImages.startsNewChat(TAB_ID))
        verifyNoInteractions(browserNav, context)
    }

    @Test
    fun whenTheTabsContextualChatModelIsUnknownThenTheImageJoinsIt() = runTest {
        enableContextualSheet()
        givenContextualChatOn(model("unknown", supportsImageUpload = false), listed = false)

        assertEquals(AskAboutImageResult.AttachedToContextualChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertTrue(contextualPendingImages.has(TAB_ID))
    }

    @Test
    fun whenTheModelListLoadsAfterAColdStartThenAChatOnAModelWithoutImagesOpensANewTab() = runTest {
        enableContextualSheet()
        givenContextualChatOn(textModel)
        val loaded = models.value
        models.value = ModelState(models = emptyList(), selectedModelId = null)
        whenever(modelManager.fetchModels()).doSuspendableAnswer {
            delay(500)
            models.value = loaded
        }

        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertFalse(contextualPendingImages.has(TAB_ID))
    }

    @Test
    fun whenTheModelListDoesNotLoadInTimeAfterAColdStartThenTheImageJoinsTheChat() = runTest {
        enableContextualSheet()
        givenContextualChatOn(textModel)
        models.value = ModelState(models = emptyList(), selectedModelId = null)
        whenever(modelManager.fetchModels()).doSuspendableAnswer { awaitCancellation() }

        assertEquals(AskAboutImageResult.AttachedToContextualChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertEquals(1_000L, currentTime)
        val token = contextualPendingImages.take(TAB_ID)!!
        (pendingAttachments.take(token, BrowserMode.FIRE) as PendingChatAttachment.Image).model.cancel()
    }

    @Test
    fun whenAskedInTheContextualSheetThenNoDuckAiTabEntryIsReported() = runTest {
        enableContextualSheet()

        testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID)

        verify(duckChat, never()).reportDuckChatEntry(any(), any(), any(), any())
    }

    @Test
    fun whenTheContextualSheetHasNoNativeInputThenANewChatOpens() = runTest {
        whenever(duckChat.isDuckChatContextualModeEnabled()).thenReturn(true)

        assertEquals(AskAboutImageResult.OpenedNewChat, testee.askAboutImage(IMAGE_URL, isDesktop = false, TAB_ID))

        assertFalse(contextualPendingImages.has(TAB_ID))
        verify(context).startActivity(launchIntent)
    }

    private suspend fun givenContextualChatOn(model: AIChatModel, listed: Boolean = true) {
        whenever(duckChat.isDuckChatUrl(any())).thenReturn(true)
        whenever(contextualChatInProgress.chatUrl(TAB_ID)).thenReturn("https://duckduckgo.com/?ia=chat&chatID=chat")
        whenever(chatStore.getChatById("chat")).thenReturn(DuckAiChat(chatId = "chat", title = "", model = model.id, lastEdit = "", pinned = false))
        if (!listed) models.value = models.value.copy(models = models.value.models - model)
    }

    private fun enableContextualSheet() {
        whenever(duckChat.isDuckChatContextualModeEnabled()).thenReturn(true)
        whenever(duckChat.isContextualNativeInputEnabled()).thenReturn(true)
    }

    private fun pendingImage() = pendingAttachments.take(openedLaunch().token, BrowserMode.FIRE) as PendingChatAttachment.Image

    @Test
    fun whenATabHasACachedPageThenCanAskAboutTabs() = runTest {
        givenTabsOnCachedPages(fireTabs, "tab-a")

        assertTrue(testee.canAskAboutTabs(listOf("tab-uncached", "tab-a")))
    }

    @Test
    fun whenMoreTabsCanBeAttachedThanOneChatTakesThenCannotAskAboutTabs() = runTest {
        duckChatFeature.chatTabAttachments().setRawStoredState(State(enable = true, settings = """{"maxTabs":2}"""))
        givenTabsOnCachedPages(fireTabs, "tab-a", "tab-b", "tab-c")

        assertTrue(testee.canAskAboutTabs(listOf("tab-a", "tab-b")))
        assertFalse(testee.canAskAboutTabs(listOf("tab-a", "tab-b", "tab-c")))
    }

    @Test
    fun whenNoTabHasACachedPageThenCannotAskAboutTabs() = runTest {
        whenever(fireTabs.getTab("tab-uncached")).thenReturn(TabEntity(tabId = "tab-uncached", url = "https://example.com/tab-uncached"))

        assertFalse(testee.canAskAboutTabs(listOf("tab-uncached")))
    }

    @Test
    fun whenTabIsOpenInAnotherBrowserModeThenCannotAskAboutIt() = runTest {
        givenTabsOnCachedPages(regularTabs, "tab-regular")

        assertFalse(testee.canAskAboutTabs(listOf("tab-regular")))
    }

    @Test
    fun whenDuckAiIsDisabledThenCannotAskAboutTabs() = runTest {
        givenTabsOnCachedPages(fireTabs, "tab-a")
        whenever(duckChat.isEnabled()).thenReturn(false)

        assertFalse(testee.canAskAboutTabs(listOf("tab-a")))
    }

    @Test
    fun whenNativeChatInputIsDisabledThenCannotAskAboutTabs() = runTest {
        givenTabsOnCachedPages(fireTabs, "tab-a")
        whenever(duckChat.isNativeChatInputEnabled()).thenReturn(false)

        assertFalse(testee.canAskAboutTabs(listOf("tab-a")))
    }

    @Test
    fun whenTabAttachmentsAreDisabledThenCannotAskAboutTabs() = runTest {
        givenTabsOnCachedPages(fireTabs, "tab-a")
        duckChatFeature.chatTabAttachments().setRawStoredState(State(enable = false))

        assertFalse(testee.canAskAboutTabs(listOf("tab-a")))
    }

    @Test
    fun whenTabsFlagIsDisabledThenCannotAskAboutTabs() = runTest {
        givenTabsOnCachedPages(fireTabs, "tab-a")
        duckChatFeature.askDuckAiTabs().setRawStoredState(State(enable = false))

        assertFalse(testee.canAskAboutTabs(listOf("tab-a")))
    }

    @Test
    fun whenAskingAboutTabsThenNewChatOpensWithATokenForTheAttachableOnesInTheGivenOrder() = runTest {
        givenTabsOnCachedPages(fireTabs, "tab-a", "tab-b")

        assertEquals(
            AskAboutTabsResult.Opened,
            testee.askAboutTabs(listOf("tab-b", "tab-uncached", "tab-a"), DuckChatEntryPoint.TAB_SWITCHER_SELECT_MODE),
        )

        val launch = openedLaunch()
        assertEquals(PendingChatAttachment.Tabs(listOf("tab-b", "tab-a"), BrowserMode.FIRE), pendingAttachments.take(launch.token, BrowserMode.FIRE))
        verify(context).startActivity(launchIntent)
        assertTrue(launchIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun whenMoreTabsCanBeAttachedThanOneChatTakesThenTooManyAndNothingOpens() = runTest {
        duckChatFeature.chatTabAttachments().setRawStoredState(State(enable = true, settings = """{"maxTabs":2}"""))
        givenTabsOnCachedPages(fireTabs, "tab-a", "tab-b", "tab-c")

        assertEquals(
            AskAboutTabsResult.TooMany,
            testee.askAboutTabs(listOf("tab-a", "tab-b", "tab-c"), DuckChatEntryPoint.TAB_SWITCHER_SELECT_MODE),
        )

        verifyNoInteractions(browserNav, context)
    }

    @Test
    fun whenOnlyTabsThatCannotBeAttachedGoPastTheLimitThenTheChatOpens() = runTest {
        duckChatFeature.chatTabAttachments().setRawStoredState(State(enable = true, settings = """{"maxTabs":2}"""))
        givenTabsOnCachedPages(fireTabs, "tab-a", "tab-b")

        assertEquals(
            AskAboutTabsResult.Opened,
            testee.askAboutTabs(listOf("tab-a", "tab-uncached", "tab-b"), DuckChatEntryPoint.TAB_SWITCHER_SELECT_MODE),
        )
    }

    @Test
    fun whenAskingAboutTabsThenTheGivenEntryPointIsReported() = runTest {
        givenTabsOnCachedPages(fireTabs, "tab-a")

        testee.askAboutTabs(listOf("tab-a"), DuckChatEntryPoint.TAB_SWITCHER_LONG_PRESS)

        verify(duckChat).reportDuckChatEntry(DuckChatEntryPoint.TAB_SWITCHER_LONG_PRESS, opensNewTab = true, hasPrompt = false)
    }

    @Test
    fun whenNoTabCanBeAttachedThenNothingAttachableAndNothingOpens() = runTest {
        givenTabsOnCachedPages(regularTabs, "tab-regular")

        assertEquals(
            AskAboutTabsResult.NothingAttachable,
            testee.askAboutTabs(listOf("tab-regular", "tab-unknown"), DuckChatEntryPoint.TAB_SWITCHER_LONG_PRESS),
        )

        verifyNoInteractions(browserNav, context)
        verify(duckChat, never()).reportDuckChatEntry(any(), any(), any(), any())
    }

    @Test
    fun whenTheBrowserModeChangedBeforeTheLaunchThenNothingAttachableAndNothingOpens() = runTest {
        givenTabsOnCachedPages(fireTabs, "tab-a")
        activeMode.value = BrowserMode.REGULAR

        assertEquals(AskAboutTabsResult.NothingAttachable, testee.askAboutTabs(listOf("tab-a"), DuckChatEntryPoint.TAB_SWITCHER_LONG_PRESS))

        verifyNoInteractions(browserNav, context)
        verify(duckChat, never()).reportDuckChatEntry(any(), any(), any(), any())
    }

    @Test
    fun whenAskingAboutTabsIsOffThenNothingAttachableAndNothingOpens() = runTest {
        givenTabsOnCachedPages(fireTabs, "tab-a")
        duckChatFeature.askDuckAiTabs().setRawStoredState(State(enable = false))

        assertEquals(AskAboutTabsResult.NothingAttachable, testee.askAboutTabs(listOf("tab-a"), DuckChatEntryPoint.TAB_SWITCHER_LONG_PRESS))

        verifyNoInteractions(browserNav, context)
    }

    private suspend fun givenTabsOnCachedPages(
        tabs: TabRepository,
        vararg tabIds: String,
    ) {
        tabIds.forEach { tabId ->
            val url = "https://example.com/$tabId"
            whenever(tabs.getTab(tabId)).thenReturn(TabEntity(tabId = tabId, url = url))
            pageContexts.storePageContext(tabId, url, JSONObject().put("title", tabId).put("url", url).put("content", "content").toString())
        }
    }

    private fun openedLaunch(): DuckChatLaunch.Attachments {
        val launch = argumentCaptor<DuckChatLaunch>()
        verify(browserNav).openDuckChat(any(), any(), anyOrNull(), launch.capture())
        return launch.firstValue as DuckChatLaunch.Attachments
    }

    private fun model(id: String, supportsImageUpload: Boolean) = AIChatModel(
        id = id,
        name = id,
        displayName = id,
        shortName = id,
        accessTier = listOf("free"),
        isAccessible = true,
        supportsImageUpload = supportsImageUpload,
    )

    private companion object {
        const val IMAGE_URL = "https://example.com/image.png"
        const val TAB_ID = "tab"
    }
}
