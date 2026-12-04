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

package com.duckduckgo.duckchat.impl.ui

import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.ModelLabel
import com.duckduckgo.duckchat.impl.models.ModelProvider
import com.duckduckgo.duckchat.impl.models.ModelState
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.models.UserTier
import com.duckduckgo.duckchat.impl.nativeinput.EffectiveModel
import com.duckduckgo.duckchat.impl.nativeinput.EffectiveModelProvider
import com.duckduckgo.duckchat.impl.nativeinput.RealEffectiveModelProvider
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.ModelPickerViewModel
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.PickerModelChange
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.PickerSurface
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.UpsellCommand
import com.duckduckgo.duckchat.store.impl.DuckAiChat
import com.duckduckgo.duckchat.store.impl.DuckAiChatStore
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class ModelPickerViewModelTest {

    @get:Rule
    @Suppress("unused")
    val coroutineRule = CoroutineTestRule()

    private val modelManager: DuckAiModelManager = mock()
    private val duckChatPixels: DuckChatPixels = mock()
    private val stateFlow = MutableStateFlow(ModelState())
    private val nativeInputState = MutableStateFlow(NativeInputState.zero())
    private val nativeInputStateProvider: NativeInputStateProvider = mock<NativeInputStateProvider>().also {
        whenever(it.state).thenReturn(nativeInputState)
    }
    private val chatsFlow = MutableStateFlow<List<DuckAiChat>>(emptyList())
    private val duckAiChatStore: DuckAiChatStore = mock<DuckAiChatStore>().also {
        whenever(it.getChatModelsFlow()).thenReturn(chatsFlow.map { chats -> chats.associate { it.chatId to it.model } })
    }
    private val duckChatInternal: DuckChatInternal = mock<DuckChatInternal>().also {
        whenever(it.showModelPickerEvents).thenReturn(emptyFlow())
    }

    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)

    private lateinit var testee: ModelPickerViewModel

    @Before
    fun setUp() {
        whenever(modelManager.modelState).thenReturn(stateFlow)
        testee = ModelPickerViewModel(
            modelManager = modelManager,
            duckChatPixels = duckChatPixels,
            nativeInputStateProvider = nativeInputStateProvider,
            duckAiChatStore = duckAiChatStore,
            effectiveModelProvider = RealEffectiveModelProvider(modelManager, nativeInputStateProvider, duckAiChatStore),
            duckChatFeature = duckChatFeature,
            duckChatInternal = duckChatInternal,
        )
    }

    @Test
    fun whenFetchModelsThenDelegatesToModelManager() = runTest {
        testee.fetchModels()

        verify(modelManager).fetchModels()
    }

    @Test
    fun whenUpdatedPickersEnabledThenSectionsSplitByAvailability() = runTest {
        duckChatFeature.updatedPickers().setRawStoredState(Toggle.State(enable = true))
        val state = ModelState(
            models = listOf(freeModel("f1"), plusModel("p"), freeModel("f2"), proModel("pr")),
            userTier = UserTier.FREE,
            isFreeTrialEligible = true,
        )

        val sections = testee.buildSections(state)

        assertEquals(2, sections.size)
        assertNull(sections[0].headerRes)
        assertEquals(listOf("f1", "f2"), sections[0].models.map { it.id })
        assertFalse(sections[0].gated)
        assertEquals(listOf("p", "pr"), sections[1].models.map { it.id })
        assertTrue(sections[1].gated)
    }

    @Test
    fun whenFreeTrialEligibleThenGatedHeaderOffersTheTrial() = runTest {
        duckChatFeature.updatedPickers().setRawStoredState(Toggle.State(enable = true))
        val state = ModelState(
            models = listOf(freeModel("f"), plusModel("p"), proModel("pr")),
            userTier = UserTier.FREE,
            isFreeTrialEligible = true,
        )

        val sections = testee.buildSections(state)

        assertEquals(R.string.duckAiModelPickerTryFreeTrial, sections[1].headerRes)
    }

    @Test
    fun whenTrialAlreadyUsedThenGatedHeaderIsSubscriberExclusive() = runTest {
        duckChatFeature.updatedPickers().setRawStoredState(Toggle.State(enable = true))
        val state = ModelState(
            models = listOf(freeModel("f"), plusModel("p"), proModel("pr")),
            userTier = UserTier.FREE,
            isFreeTrialEligible = false,
        )

        val sections = testee.buildSections(state)

        assertEquals(R.string.duckAiModelPickerSubscriberExclusive, sections[1].headerRes)
    }

    @Test
    fun whenEveryGatedModelNeedsProThenGatedHeaderIsProExclusive() = runTest {
        duckChatFeature.updatedPickers().setRawStoredState(Toggle.State(enable = true))
        val state = ModelState(
            models = listOf(freeModel("f"), plusModel("p", accessible = true), proModel("pr")),
            userTier = UserTier.PLUS,
            isFreeTrialEligible = false,
        )

        val sections = testee.buildSections(state)

        assertEquals(R.string.duckAiModelPickerProExclusive, sections[1].headerRes)
    }

    @Test
    fun whenTrialEligibleButEveryGatedModelNeedsProThenProWins() = runTest {
        duckChatFeature.updatedPickers().setRawStoredState(Toggle.State(enable = true))
        val state = ModelState(
            models = listOf(freeModel("f"), proModel("pr")),
            userTier = UserTier.FREE,
            isFreeTrialEligible = true,
        )

        val sections = testee.buildSections(state)

        assertEquals(R.string.duckAiModelPickerProExclusive, sections[1].headerRes)
    }

    @Test
    fun whenNothingIsGatedThenOnlyTheAvailableSectionIsBuilt() = runTest {
        duckChatFeature.updatedPickers().setRawStoredState(Toggle.State(enable = true))
        val state = ModelState(
            models = listOf(freeModel("f"), plusModel("p", accessible = true), proModel("pr", accessible = true)),
            userTier = UserTier.PRO,
        )

        val sections = testee.buildSections(state)

        assertEquals(1, sections.size)
        assertNull(sections[0].headerRes)
        assertFalse(sections[0].gated)
    }

    @Test
    fun whenModelHasNoPublicTierThenItStaysOutOfBothSections() = runTest {
        duckChatFeature.updatedPickers().setRawStoredState(Toggle.State(enable = true))
        val internalOnly = AIChatModel(
            id = "internal",
            name = "internal",
            displayName = "internal",
            shortName = "internal",
            accessTier = listOf("internal"),
            isAccessible = false,
        )
        val state = ModelState(models = listOf(freeModel("f"), internalOnly), userTier = UserTier.FREE)

        val sections = testee.buildSections(state)

        assertEquals(1, sections.size)
        assertEquals(listOf("f"), sections[0].models.map { it.id })
    }

    @Test
    fun whenModelCarriesALabelThenItMapsToTheMatchingSubline() {
        assertEquals(
            R.string.duckAiModelPickerLabelEverydayUse,
            testee.subtitleResFor(freeModel("f").copy(label = ModelLabel.EVERYDAY_USE)),
        )
        assertEquals(
            R.string.duckAiModelPickerLabelUsesLimitsFaster,
            testee.subtitleResFor(freeModel("f").copy(label = ModelLabel.USES_LIMITS_FASTER)),
        )
        assertNull(testee.subtitleResFor(freeModel("f").copy(label = ModelLabel.UNKNOWN)))
        assertNull(testee.subtitleResFor(freeModel("f")))
    }

    @Test
    fun whenMenuShowingDefaultThenFalse() {
        assertFalse(testee.menuShowing)
    }

    @Test
    fun whenFreeUserThenSectionsAreFreePlusPro() = runTest {
        val state = ModelState(
            models = listOf(freeModel("f"), plusModel("p"), proModel("pr")),
            userTier = UserTier.FREE,
        )

        val sections = testee.buildSections(state)

        assertEquals(3, sections.size)
        assertNull(sections[0].headerRes)
        assertEquals(R.string.duckAiModelPickerPlusModels, sections[1].headerRes)
        assertEquals(R.string.duckAiModelPickerProModels, sections[2].headerRes)
    }

    @Test
    fun whenPlusUserThenSectionsAreFreePlusPro() = runTest {
        val state = ModelState(
            models = listOf(freeModel("f"), plusModel("p", accessible = true), proModel("pr")),
            userTier = UserTier.PLUS,
        )

        val sections = testee.buildSections(state)

        assertEquals(3, sections.size)
        assertNull(sections[0].headerRes)
        assertEquals(R.string.duckAiModelPickerPlusModels, sections[1].headerRes)
        assertEquals(R.string.duckAiModelPickerProModels, sections[2].headerRes)
    }

    @Test
    fun whenProUserThenSectionsAreFreePlusPro() = runTest {
        val state = ModelState(
            models = listOf(freeModel("f"), plusModel("p", accessible = true), proModel("pr", accessible = true)),
            userTier = UserTier.PRO,
        )

        val sections = testee.buildSections(state)

        assertEquals(3, sections.size)
        assertNull(sections[0].headerRes)
        assertEquals(R.string.duckAiModelPickerPlusModels, sections[1].headerRes)
        assertEquals(R.string.duckAiModelPickerProModels, sections[2].headerRes)
    }

    @Test
    fun whenModelIsFreeTierThenPlacedInFreeSection() = runTest {
        val state = ModelState(
            models = listOf(freeModel("f1"), freeModel("f2")),
            userTier = UserTier.FREE,
        )

        val sections = testee.buildSections(state)

        assertEquals(1, sections.size)
        assertNull(sections[0].headerRes)
        assertEquals(listOf("f1", "f2"), sections[0].models.map { it.id })
    }

    @Test
    fun whenModelAccessTierContainsBothPlusAndProThenPlacedInPlusSection() = runTest {
        val state = ModelState(
            models = listOf(plusModel("p1")),
            userTier = UserTier.FREE,
        )

        val sections = testee.buildSections(state)

        assertEquals(1, sections.size)
        assertEquals(R.string.duckAiModelPickerPlusModels, sections[0].headerRes)
        assertEquals(listOf("p1"), sections[0].models.map { it.id })
    }

    @Test
    fun whenModelAccessTierIsProOnlyThenPlacedInProSection() = runTest {
        val state = ModelState(
            models = listOf(proModel("pr1")),
            userTier = UserTier.FREE,
        )

        val sections = testee.buildSections(state)

        assertEquals(1, sections.size)
        assertEquals(R.string.duckAiModelPickerProModels, sections[0].headerRes)
        assertEquals(listOf("pr1"), sections[0].models.map { it.id })
    }

    @Test
    fun whenModelAccessTierIsEmptyAndAccessibleThenPlacedInFreeSection() = runTest {
        val ubiquitous = AIChatModel(
            id = "u",
            name = "u",
            displayName = "u",
            shortName = "u",
            accessTier = emptyList(),
            isAccessible = true,
        )
        val state = ModelState(models = listOf(ubiquitous), userTier = UserTier.FREE)

        val sections = testee.buildSections(state)

        assertEquals(1, sections.size)
        assertNull(sections[0].headerRes)
    }

    @Test
    fun whenNoModelsThenNoSections() = runTest {
        val state = ModelState(models = emptyList(), userTier = UserTier.FREE)

        val sections = testee.buildSections(state)

        assertTrue(sections.isEmpty())
    }

    @Test
    fun whenAccessibleModelTappedThenSelectModelInvokedAndNoCommandEmitted() = runTest {
        val model = freeModel("f")

        testee.commands.test {
            testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)
            runCurrent()

            verify(modelManager).selectModel(model)
            expectNoEvents()
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenResetModelForNewChatsAndModelTappedInNewChatThenPickGoesToTheTabNotTheGlobalSelection() = runTest {
        duckChatFeature.resetModelForNewChats().setRawStoredState(Toggle.State(enable = true))
        val model = freeModel("f")

        testee.modelChanges.test {
            testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)
            runCurrent()

            assertEquals(PickerModelChange.PickNewChatModel("f"), awaitItem())
            verify(modelManager, never()).selectModel(any())
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenNewChatPickIsSetThenChipAndTickFollowIt() = runTest {
        val global = freeModel("global", shortName = "Global")
        val picked = freeModel("picked", shortName = "Picked")
        stateFlow.value = ModelState(models = listOf(global, picked), selectedModelId = "global", selectedModelShortName = "Global")

        nativeInputState.value = nativeInputState.value.copy(newChatModelId = "picked")
        runCurrent()

        assertEquals("picked", testee.effectiveModelId.value)
        assertEquals("Picked", testee.chipLabel.value)
        assertEquals("picked", testee.selectedModelIdForMenu())
    }

    @Test
    fun whenAccessibleModelTappedWithDifferentIdThenModelSelectedPixelFired() = runTest {
        whenever(modelManager.getSelectedModelId()).thenReturn("current")
        val model = freeModel("new")

        testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        runCurrent()

        verify(duckChatPixels).fireModelSelected(eq("new"), any())
    }

    @Test
    fun whenAccessibleModelTappedWithSameIdThenModelSelectedPixelNotFired() = runTest {
        whenever(modelManager.getSelectedModelId()).thenReturn("same")
        val model = freeModel("same")

        testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        runCurrent()

        verify(duckChatPixels, never()).fireModelSelected(any(), any())
    }

    @Test
    fun whenResetModelForNewChatsAndTheTabsPickIsTappedAgainThenModelSelectedPixelNotFired() = runTest {
        givenNewChatPick(global = "global", picked = "picked")

        testee.onModelTapped(freeModel("picked"), PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        runCurrent()

        verify(duckChatPixels, never()).fireModelSelected(any(), any())
    }

    @Test
    fun whenResetModelForNewChatsAndAModelOtherThanTheTabsPickIsTappedThenModelSelectedPixelFired() = runTest {
        givenNewChatPick(global = "global", picked = "picked")

        testee.onModelTapped(freeModel("global"), PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        runCurrent()

        verify(duckChatPixels).fireModelSelected(eq("global"), any())
    }

    private fun TestScope.givenNewChatPick(global: String, picked: String) {
        duckChatFeature.resetModelForNewChats().setRawStoredState(Toggle.State(enable = true))
        whenever(modelManager.getSelectedModelId()).thenReturn(global)
        stateFlow.value = ModelState(models = listOf(freeModel(global), freeModel(picked)), selectedModelId = global)
        nativeInputState.value = nativeInputState.value.copy(newChatModelId = picked)
        runCurrent()
    }

    @Test
    fun whenFreeUserTapsGatedPlusModelThenUpsellPixelFiredAndModelSelectedNotFired() = runTest {
        stateFlow.value = ModelState(userTier = UserTier.FREE, isSubscriptionEligible = true)
        val model = plusModel("p")

        testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        runCurrent()

        verify(duckChatPixels).fireSubscriptionUpsellTriggered(
            source = "model_picker",
            currentTier = "free",
            requiredTier = "plus",
            flowType = "purchase",
            origin = "funnel_addressbar_android__modelpicker",
        )
        verify(duckChatPixels, never()).fireModelSelected(any(), any())
    }

    @Test
    fun whenPickerShownWithGatedModelsThenUpsellImpressionFiresWithTheHeaderTheUserSaw() = runTest {
        duckChatFeature.updatedPickers().setRawStoredState(Toggle.State(enable = true))
        stateFlow.value = ModelState(
            models = listOf(freeModel("f"), plusModel("p"), proModel("pr")),
            userTier = UserTier.FREE,
            isFreeTrialEligible = true,
        )

        testee.onPickerShown(PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        runCurrent()

        verify(duckChatPixels).firePickerUpsellShown(
            source = "model_picker",
            header = "try_free_trial",
            currentTier = "free",
            origin = "funnel_addressbar_android__modelpicker",
        )
    }

    @Test
    fun whenPickerShownWithNothingGatedThenNoUpsellImpression() = runTest {
        duckChatFeature.updatedPickers().setRawStoredState(Toggle.State(enable = true))
        stateFlow.value = ModelState(
            models = listOf(freeModel("f")),
            userTier = UserTier.FREE,
        )

        testee.onPickerShown(PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        runCurrent()

        verify(duckChatPixels, never()).firePickerUpsellShown(any(), any(), any(), any())
    }

    @Test
    fun whenPickerShownFromAddressBarThenModelPickerShownFiredWithAddressBarOrigin() = runTest {
        testee.onPickerShown(PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        runCurrent()

        verify(duckChatPixels).fireModelPickerShown("funnel_addressbar_android__modelpicker")
    }

    @Test
    fun whenPickerShownFromDuckAiTabThenModelPickerShownFiredWithDuckAiOrigin() = runTest {
        testee.onPickerShown(PickerSurface.MODEL_PICKER_DUCK_AI_TAB)
        runCurrent()

        verify(duckChatPixels).fireModelPickerShown("funnel_duckai_android__modelpicker")
    }

    @Test
    fun whenPickerShownInModelChangeModeThenModelPickerShownFiredWithSwitchModelOrigin() = runTest {
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()

        testee.onPickerShown(PickerSurface.MODEL_PICKER_DUCK_AI_TAB)
        runCurrent()

        verify(duckChatPixels).fireModelPickerShown("funnel_duckai_android__switchmodel")
    }

    @Test
    fun whenGatedModelTappedInModelChangeModeThenUpsellFiredWithSwitchModelOrigin() = runTest {
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        stateFlow.value = ModelState(userTier = UserTier.FREE, isSubscriptionEligible = true)
        advanceUntilIdle()

        testee.onModelTapped(plusModel("p"), PickerSurface.MODEL_PICKER_DUCK_AI_TAB)
        runCurrent()

        verify(duckChatPixels).fireSubscriptionUpsellTriggered(
            source = "model_picker",
            currentTier = "free",
            requiredTier = "plus",
            flowType = "purchase",
            origin = "funnel_duckai_android__switchmodel",
        )
    }

    @Test
    fun whenAccessibleModelTappedInModelChangeModeThenChangeModelEmittedAndSelectModelNotCalled() = runTest {
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()
        val model = freeModel(id = "new-model", shortName = "New")

        testee.modelChanges.test {
            testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)
            assertEquals(PickerModelChange.ChangeModel("new-model"), awaitItem())
            cancelAndConsumeRemainingEvents()
        }
        verify(modelManager, never()).selectModel(any())
    }

    @Test
    fun whenAccessibleModelTappedInModelChangeModeThenModelSelectedPixelFired() = runTest {
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()
        val model = freeModel(id = "new-model", shortName = "New")

        testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)

        verify(duckChatPixels).fireModelSelected(eq("new-model"), any())
    }

    @Test
    fun whenAccessibleModelTappedInModelChangeModeThenSubmitChangeModelPixelFired() = runTest {
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()
        val model = freeModel(id = "new-model", shortName = "New")

        testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)

        verify(duckChatPixels).fireSubmitChangeModel(eq("new-model"), any())
    }

    @Test
    fun whenAccessibleModelTappedNotInModelChangeModeThenSelectModelCalled() = runTest {
        nativeInputState.value = nativeInputState.value.copy(chatId = null, modelChangeMode = false)
        advanceUntilIdle()
        val model = freeModel(id = "new-model", shortName = "New")

        testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        advanceUntilIdle()

        verify(modelManager).selectModel(model)
    }

    @Test
    fun whenFreeUserTapsPlusModelFromAddressBarThenLaunchPurchaseCommandEmittedWithAddressBarOrigin() = runTest {
        stateFlow.value = ModelState(userTier = UserTier.FREE, isSubscriptionEligible = true)
        val model = plusModel("p")

        testee.commands.test {
            testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)

            assertEquals(
                UpsellCommand.LaunchPurchase(PickerSurface.MODEL_PICKER_ADDRESS_BAR.origin),
                awaitItem(),
            )
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenFreeUserTapsProModelFromDuckAiTabThenLaunchPurchaseCommandEmittedWithDuckAiOrigin() = runTest {
        stateFlow.value = ModelState(userTier = UserTier.FREE, isSubscriptionEligible = true)
        val model = proModel("pr")

        testee.commands.test {
            testee.onModelTapped(model, PickerSurface.MODEL_PICKER_DUCK_AI_TAB)

            assertEquals(
                UpsellCommand.LaunchPurchase(PickerSurface.MODEL_PICKER_DUCK_AI_TAB.origin),
                awaitItem(),
            )
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPlusUserTapsProModelFromAddressBarThenLaunchUpgradeCommandEmittedWithAddressBarOrigin() = runTest {
        stateFlow.value = ModelState(userTier = UserTier.PLUS, isSubscriptionEligible = true)
        val model = proModel("pr")

        testee.commands.test {
            testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)

            assertEquals(
                UpsellCommand.LaunchUpgrade(PickerSurface.MODEL_PICKER_ADDRESS_BAR.origin),
                awaitItem(),
            )
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPlusUserTapsProModelFromDuckAiTabThenLaunchUpgradeCommandEmittedWithDuckAiOrigin() = runTest {
        stateFlow.value = ModelState(userTier = UserTier.PLUS, isSubscriptionEligible = true)
        val model = proModel("pr")

        testee.commands.test {
            testee.onModelTapped(model, PickerSurface.MODEL_PICKER_DUCK_AI_TAB)

            assertEquals(
                UpsellCommand.LaunchUpgrade(PickerSurface.MODEL_PICKER_DUCK_AI_TAB.origin),
                awaitItem(),
            )
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenNotEligibleUserTapsPlusModelThenNoCommandEmittedAndNoUpsellPixel() = runTest {
        stateFlow.value = ModelState(userTier = UserTier.FREE, isSubscriptionEligible = false)
        val model = plusModel("p")

        testee.commands.test {
            testee.onModelTapped(model, PickerSurface.MODEL_PICKER_ADDRESS_BAR)

            expectNoEvents()
            cancelAndConsumeRemainingEvents()
        }
        verify(duckChatPixels, never()).fireSubscriptionUpsellTriggered(any(), any(), any(), any(), any())
    }

    @Test
    fun whenInaccessibleModelHasNoPublicTierThenNoCommandEmitted() = runTest {
        stateFlow.value = ModelState(userTier = UserTier.FREE)
        val ghost = AIChatModel(
            id = "ghost",
            name = "ghost",
            displayName = "ghost",
            shortName = "ghost",
            accessTier = emptyList(),
            isAccessible = false,
        )

        testee.commands.test {
            testee.onModelTapped(ghost, PickerSurface.MODEL_PICKER_ADDRESS_BAR)

            expectNoEvents()
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenFreeUserTapsModelWithNonPublicAccessTierThenNoCommandEmitted() = runTest {
        stateFlow.value = ModelState(userTier = UserTier.FREE)
        val internalModel = AIChatModel(
            id = "internal-1",
            name = "internal-1",
            displayName = "internal-1",
            shortName = "internal-1",
            accessTier = listOf("internal"),
            isAccessible = false,
        )

        testee.commands.test {
            testee.onModelTapped(internalModel, PickerSurface.MODEL_PICKER_ADDRESS_BAR)

            expectNoEvents()
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenPlusUserTapsModelWithNonPublicAccessTierThenNoCommandEmitted() = runTest {
        stateFlow.value = ModelState(userTier = UserTier.PLUS)
        val internalModel = AIChatModel(
            id = "internal-1",
            name = "internal-1",
            displayName = "internal-1",
            shortName = "internal-1",
            accessTier = listOf("internal"),
            isAccessible = false,
        )

        testee.commands.test {
            testee.onModelTapped(internalModel, PickerSurface.MODEL_PICKER_DUCK_AI_TAB)

            expectNoEvents()
            cancelAndConsumeRemainingEvents()
        }
    }

    @Test
    fun whenModelAccessTierIsNonPublicOnlyThenNotPlacedInAnySection() = runTest {
        val internalModel = AIChatModel(
            id = "internal-1",
            name = "internal-1",
            displayName = "internal-1",
            shortName = "internal-1",
            accessTier = listOf("internal"),
            isAccessible = false,
        )
        val state = ModelState(
            models = listOf(freeModel("f1"), internalModel),
            userTier = UserTier.FREE,
        )

        val sections = testee.buildSections(state)

        assertEquals(1, sections.size)
        assertEquals(listOf("f1"), sections[0].models.map { it.id })
    }

    @Test
    fun whenModelProviderIsAnthropicThenClaudeIcon() {
        val model = freeModel(id = "claude-3-haiku", shortName = "Claude", provider = ModelProvider.ANTHROPIC)

        assertEquals(R.drawable.ic_ai_model_claude_16, testee.getIconResForModel(model))
    }

    @Test
    fun whenModelProviderIsOpenAiThenOpenAiIcon() {
        val model = freeModel(id = "gpt-5-mini", shortName = "GPT 5 mini", provider = ModelProvider.OPENAI)

        assertEquals(R.drawable.ic_ai_model_openai_16, testee.getIconResForModel(model))
    }

    @Test
    fun whenModelProviderIsMistralThenMistralIcon() {
        val model = freeModel(id = "mistralai/Mistral-Small", shortName = "Mistral Small", provider = ModelProvider.MISTRAL)

        assertEquals(R.drawable.ic_ai_model_mistral_16, testee.getIconResForModel(model))
    }

    @Test
    fun whenModelProviderIsMetaThenLlamaIcon() {
        val model = freeModel(id = "meta-llama/Llama-3", shortName = "Llama 3", provider = ModelProvider.META)

        assertEquals(R.drawable.ic_ai_model_llama_16, testee.getIconResForModel(model))
    }

    @Test
    fun whenModelProviderIsOssThenOssIcon() {
        val model = freeModel(id = "openai/gpt-oss-120b", shortName = "GPT-OSS", provider = ModelProvider.OSS)

        assertEquals(R.drawable.ic_ai_model_oss_16, testee.getIconResForModel(model))
    }

    @Test
    fun whenModelProviderIsUnknownThenOssIconFallback() {
        val model = freeModel(id = "some-other-model", shortName = "Other", provider = ModelProvider.UNKNOWN)

        assertEquals(R.drawable.ic_ai_model_oss_16, testee.getIconResForModel(model))
    }

    @Test
    fun whenNoModelSelectedThenEffectiveModelIsNull() {
        stateFlow.value = ModelState(models = listOf(freeModel("id1", "model1")), selectedModelId = null)

        assertNull(testee.effectiveModelId.value)
    }

    @Test
    fun whenModelSelectedThenEffectiveModelIsIt() {
        val model = freeModel("id1", "model1")
        stateFlow.value = ModelState(models = listOf(model), selectedModelId = "id1")

        assertEquals(model.id, testee.effectiveModelId.value)
    }

    @Test
    fun whenOngoingChatThenEffectiveModelIsChatModelNotGlobal() = runTest {
        stateFlow.value = ModelState(
            models = listOf(
                freeModel(id = "global-model", shortName = "Global", supportedTools = emptyList()),
                freeModel(id = "chat-model", shortName = "Chat", supportedTools = listOf(Tool.IMAGE_GENERATION)),
            ),
            selectedModelId = "global-model",
            selectedModelShortName = "Global",
        )
        whenever(duckAiChatStore.getChatById("c1")).thenReturn(
            DuckAiChat(chatId = "c1", title = "t", model = "chat-model", lastEdit = "now", pinned = false),
        )
        chatsFlow.value = listOf(DuckAiChat(chatId = "c1", title = "t", model = "chat-model", lastEdit = "now", pinned = false))
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1")
        advanceUntilIdle()

        assertEquals("chat-model", testee.effectiveModelId.value)
    }

    @Test
    fun whenOngoingChatThenChipLabelIsChatModelShortName() = runTest {
        stateFlow.value = ModelState(
            models = listOf(freeModel(id = "chat-model", shortName = "Chat Model")),
            selectedModelId = "global-model",
            selectedModelShortName = "Global Model",
        )
        whenever(duckAiChatStore.getChatById("c1")).thenReturn(
            DuckAiChat(chatId = "c1", title = "t", model = "chat-model", lastEdit = "now", pinned = false),
        )
        chatsFlow.value = listOf(DuckAiChat(chatId = "c1", title = "t", model = "chat-model", lastEdit = "now", pinned = false))
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1")
        advanceUntilIdle()

        assertEquals("Chat Model", testee.chipLabel.value)
    }

    @Test
    fun whenNewChatThenChipLabelIsGlobalShortName() = runTest {
        stateFlow.value = ModelState(
            models = listOf(freeModel(id = "global-model", shortName = "Global Model")),
            selectedModelId = "global-model",
            selectedModelShortName = "Global Model",
        )
        nativeInputState.value = nativeInputState.value.copy(chatId = null)
        advanceUntilIdle()

        assertEquals("Global Model", testee.chipLabel.value)
    }

    @Test
    fun whenChatModelNotInListThenChipLabelFallsBackToGlobal() = runTest {
        stateFlow.value = ModelState(
            models = listOf(freeModel(id = "global-model", shortName = "Global Model")),
            selectedModelId = "global-model",
            selectedModelShortName = "Global Model",
        )
        whenever(duckAiChatStore.getChatById("c1")).thenReturn(
            DuckAiChat(chatId = "c1", title = "t", model = "lost-access-model", lastEdit = "now", pinned = false),
        )
        chatsFlow.value = listOf(DuckAiChat(chatId = "c1", title = "t", model = "lost-access-model", lastEdit = "now", pinned = false))
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1")
        advanceUntilIdle()

        assertEquals("Global Model", testee.chipLabel.value)
    }

    @Test
    fun whenModelPickedInRecoveryThenChipLabelShowsPickedModelImmediately() = runTest {
        stateFlow.value = ModelState(
            models = listOf(freeModel(id = "new-model", shortName = "New Model")),
            selectedModelShortName = "Global Model",
        )
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()

        testee.onModelTapped(freeModel(id = "new-model", shortName = "New Model"), PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        advanceUntilIdle()

        assertEquals("New Model", testee.chipLabel.value)
    }

    @Test
    fun whenRecoveryEndsThenChipLabelRevertsFromPickedModel() = runTest {
        stateFlow.value = ModelState(
            models = listOf(freeModel(id = "new-model", shortName = "New Model")),
            selectedModelShortName = "Global Model",
        )
        nativeInputState.value = nativeInputState.value.copy(chatId = null, modelChangeMode = true)
        advanceUntilIdle()
        testee.onModelTapped(freeModel(id = "new-model", shortName = "New Model"), PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        advanceUntilIdle()
        assertEquals("New Model", testee.chipLabel.value)

        nativeInputState.value = nativeInputState.value.copy(modelChangeMode = false)
        advanceUntilIdle()

        assertEquals("Global Model", testee.chipLabel.value)
    }

    @Test
    fun whenANewRecoveryWindowOpensThenTheChipDoesNotShowThePreviousPick() = runTest {
        stateFlow.value = ModelState(
            models = listOf(freeModel(id = "new-model", shortName = "New Model")),
            selectedModelShortName = "Global Model",
        )
        nativeInputState.value = nativeInputState.value.copy(chatId = null, modelChangeMode = true)
        advanceUntilIdle()
        testee.onModelTapped(freeModel(id = "new-model", shortName = "New Model"), PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        advanceUntilIdle()
        nativeInputState.value = nativeInputState.value.copy(modelChangeMode = false)
        advanceUntilIdle()

        nativeInputState.value = nativeInputState.value.copy(modelChangeMode = true)
        advanceUntilIdle()

        assertEquals("Global Model", testee.chipLabel.value)
    }

    @Test
    fun whenTheModelWasResolvedForAnotherChatThenTheChipFallsBackToTheGlobalSelection() = runTest {
        stateFlow.value = ModelState(
            models = listOf(
                freeModel(id = "global-model", shortName = "Global"),
                freeModel(id = "other-chat-model", shortName = "Other"),
            ),
            selectedModelId = "global-model",
            selectedModelShortName = "Global",
        )
        // The previous tab's answer, still in flight when this tab's state arrives.
        val stale = MutableStateFlow<EffectiveModel>(EffectiveModel.Resolved(chatId = "chat-B", modelId = "other-chat-model"))
        val viewModel = ModelPickerViewModel(
            modelManager = modelManager,
            duckChatPixels = duckChatPixels,
            nativeInputStateProvider = nativeInputStateProvider,
            duckAiChatStore = duckAiChatStore,
            effectiveModelProvider = object : EffectiveModelProvider {
                override val effectiveModel: Flow<EffectiveModel> = stale
                override fun onRecoveryModelPicked(chatId: String?, modelId: String) = Unit
                override fun clearRecoveryModelPick(chatId: String?) = Unit
            },
            duckChatFeature = duckChatFeature,
            duckChatInternal = duckChatInternal,
        )
        nativeInputState.value = nativeInputState.value.copy(chatId = "chat-A")
        advanceUntilIdle()

        assertEquals("global-model", viewModel.effectiveModelId.value)
        assertEquals("Global", viewModel.chipLabel.value)
    }

    @Test
    fun whenNoRecoveryPickThenHasPendingRecoverySelectionFalse() = runTest {
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()

        assertFalse(testee.hasPendingRecoverySelection())
    }

    @Test
    fun whenModelPickedInRecoveryThenHasPendingRecoverySelectionTrue() = runTest {
        stateFlow.value = ModelState(models = listOf(freeModel(id = "new-model")))
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()

        testee.onModelTapped(freeModel(id = "new-model"), PickerSurface.MODEL_PICKER_ADDRESS_BAR)

        assertTrue(testee.hasPendingRecoverySelection())
    }

    @Test
    fun whenRecoveryEndsThenHasPendingRecoverySelectionFalse() = runTest {
        stateFlow.value = ModelState(models = listOf(freeModel(id = "new-model")))
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()
        testee.onModelTapped(freeModel(id = "new-model"), PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        assertTrue(testee.hasPendingRecoverySelection())

        nativeInputState.value = nativeInputState.value.copy(modelChangeMode = false)
        advanceUntilIdle()

        assertFalse(testee.hasPendingRecoverySelection())
    }

    @Test
    fun whenModelPickedInRecoveryThenSelectedModelIdForMenuIsPickedModel() = runTest {
        stateFlow.value = ModelState(models = listOf(freeModel(id = "new-model")))
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()

        testee.onModelTapped(freeModel(id = "new-model"), PickerSurface.MODEL_PICKER_ADDRESS_BAR)
        advanceUntilIdle()

        assertEquals("new-model", testee.selectedModelIdForMenu())
    }

    @Test
    fun whenInRecoveryAndNoPickThenSelectedModelIdForMenuIsChatModelNotGlobal() = runTest {
        stateFlow.value = ModelState(
            models = listOf(freeModel(id = "global-model")),
            selectedModelId = "global-model",
        )
        whenever(duckAiChatStore.getChatById("c1")).thenReturn(
            DuckAiChat(chatId = "c1", title = "t", model = "lost-access-model", lastEdit = "now", pinned = false),
        )
        chatsFlow.value = listOf(DuckAiChat(chatId = "c1", title = "t", model = "lost-access-model", lastEdit = "now", pinned = false))
        nativeInputState.value = nativeInputState.value.copy(chatId = "c1", modelChangeMode = true)
        advanceUntilIdle()

        assertEquals("lost-access-model", testee.selectedModelIdForMenu())
    }

    @Test
    fun whenNotInRecoveryThenSelectedModelIdForMenuIsGlobal() = runTest {
        stateFlow.value = ModelState(
            models = listOf(freeModel(id = "global-model")),
            selectedModelId = "global-model",
        )
        nativeInputState.value = nativeInputState.value.copy(chatId = null, modelChangeMode = false)
        advanceUntilIdle()

        assertEquals("global-model", testee.selectedModelIdForMenu())
    }

    private fun freeModel(
        id: String,
        shortName: String = id,
        provider: ModelProvider = ModelProvider.UNKNOWN,
        supportedTools: List<Tool> = emptyList(),
    ) = AIChatModel(
        id = id,
        name = id,
        displayName = id,
        shortName = shortName,
        accessTier = listOf("free"),
        isAccessible = true,
        provider = provider,
        supportedTools = supportedTools,
    )

    private fun plusModel(id: String, shortName: String = id, accessible: Boolean = false) = AIChatModel(
        id = id,
        name = id,
        displayName = id,
        shortName = shortName,
        accessTier = listOf("plus", "pro"),
        isAccessible = accessible,
    )

    private fun proModel(id: String, shortName: String = id, accessible: Boolean = false) = AIChatModel(
        id = id,
        name = id,
        displayName = id,
        shortName = shortName,
        accessTier = listOf("pro"),
        isAccessible = accessible,
    )
}
