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

package com.duckduckgo.daxprompts.impl.ui

import android.app.Application
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.view.View
import android.view.View.MeasureSpec
import android.widget.ImageView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.ui.DuckDuckGoTheme
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.ui.store.ThemingDataStore
import com.duckduckgo.daxprompts.api.LaunchSource
import com.duckduckgo.daxprompts.impl.R
import com.duckduckgo.di.android.AndroidInjector
import com.duckduckgo.di.android.HasInjector
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import com.duckduckgo.mobile.android.R as CommonR

@ExperimentalCoroutinesApi
@RunWith(AndroidJUnit4::class)
@Config(application = DaxPromptBrowserComparisonActivityTest.TestApplication::class, qualifiers = "w393dp-h760dp-port-mdpi")
class DaxPromptBrowserComparisonActivityTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    @Test
    fun whenBrandDesignEnabledThenBrandLayoutWiresButtonsAndBack() {
        checkLayoutAndActions(brandDesign = true)
    }

    @Test
    fun whenBrandDesignEnabledAndCloseClickedThenActivityFinishes() {
        val application = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TestApplication
        application.toggles.browserComparisonPrompt().setRawStoredState(State(enable = true))
        application.useRealCommandFlow = true

        Robolectric.buildActivity(DaxPromptBrowserComparisonActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            assertFalse(activity.isFinishing)

            assertTrue(activity.findViewById<View>(R.id.daxPromptBrowserComparisonCloseButton).performClick())
            coroutineTestRule.testScope.runCurrent()

            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun whenAppThemeDarkAndSystemLightThenBrandLayoutShowsDarkBackground() {
        val application = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TestApplication
        application.toggles.browserComparisonPrompt().setRawStoredState(State(enable = true))
        application.theme = DuckDuckGoTheme.DARK

        Robolectric.buildActivity(DaxPromptBrowserComparisonActivity::class.java).setup().use { controller ->
            val background = controller.get().findViewById<ImageView>(R.id.daxPromptBrowserComparisonBackground)

            assertEquals(CommonR.drawable.onboarding_background_horizon_dark, shadowOf(background.drawable).createdFromResId)
        }
    }

    @Test
    fun whenBrandDesignDisabledThenLegacyLayoutWiresButtonsAndBack() {
        checkLayoutAndActions(brandDesign = false)
    }

    private fun checkLayoutAndActions(brandDesign: Boolean) {
        val application = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TestApplication
        application.toggles.browserComparisonPrompt().setRawStoredState(State(enable = brandDesign))

        Robolectric.buildActivity(DaxPromptBrowserComparisonActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val brandScrollView = activity.findViewById<View>(R.id.daxPromptBrowserComparisonScrollView)
            val legacyMessage = activity.findViewById<View>(R.id.daxPromptBrowserComparisonMessageContainer)
            val secondaryButtonId = if (brandDesign) {
                assertNotNull(brandScrollView)
                assertNull(legacyMessage)
                checkBrandCloseButtonGeometry(activity)
                R.id.daxPromptBrowserComparisonSecondaryButton
            } else {
                assertNull(brandScrollView)
                assertNotNull(legacyMessage)
                R.id.daxPromptBrowserComparisonGhostButton
            }

            assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.requestedOrientation)
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity.onConfigurationChanged(
                Configuration(activity.resources.configuration).apply { orientation = Configuration.ORIENTATION_LANDSCAPE },
            )
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.requestedOrientation)

            verify(application.viewModel).onPromptShown()

            assertTrue(activity.findViewById<View>(R.id.daxPromptBrowserComparisonCloseButton).performClick())
            verify(application.viewModel).onCloseButtonClicked()

            assertTrue(activity.findViewById<View>(R.id.daxPromptBrowserComparisonPrimaryButton).performClick())
            verify(application.viewModel).onPrimaryButtonClicked()

            assertTrue(activity.findViewById<View>(secondaryButtonId).performClick())
            verify(application.viewModel).onGhostButtonClicked()

            activity.onBackPressedDispatcher.onBackPressed()

            verify(application.viewModel).onBackNavigation()
            assertTrue(activity.isFinishing)
        }
    }

    private fun checkBrandCloseButtonGeometry(activity: DaxPromptBrowserComparisonActivity) {
        val root = activity.findViewById<View>(R.id.daxPromptBrowserComparisonContainer)
        root.measure(
            MeasureSpec.makeMeasureSpec(393, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(760, MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)

        val close = activity.findViewById<View>(R.id.daxPromptBrowserComparisonCloseButton)
        val card = activity.findViewById<View>(R.id.daxPromptBrowserComparisonCard)
        val inset = Rect().also { close.background.getPadding(it) }
        assertEquals(48, close.width)
        assertEquals(48, close.height)
        assertEquals(32, close.width - inset.left - inset.right)
        assertEquals(32, close.height - inset.top - inset.bottom)
        assertEquals(card.top - 4, close.top + inset.top)
        assertEquals(card.right + 4, close.right - inset.right)
        assertEquals(16, close.width - close.paddingLeft - close.paddingRight)
        assertEquals(16, close.height - close.paddingTop - close.paddingBottom)
    }

    class TestApplication :
        Application(),
        HasInjector,
        AndroidInjector.Factory<DaxPromptBrowserComparisonActivity, TestApplication>,
        AndroidInjector<DaxPromptBrowserComparisonActivity> {

        val toggles = FakeFeatureToggleFactory.create(AppBrandDesignUpdateToggles::class.java)
        var useRealCommandFlow = false
        var theme = DuckDuckGoTheme.LIGHT
        lateinit var viewModel: DaxPromptBrowserComparisonViewModel
            private set

        override fun injectorFactoryFor(key: Class<*>): AndroidInjector.Factory<*, *> = this

        override fun create(instance: DaxPromptBrowserComparisonActivity): TestApplication = this

        override fun inject(instance: DaxPromptBrowserComparisonActivity) {
            instance.appBrandDesignUpdateToggles = toggles
            instance.themingDataStore = mock<ThemingDataStore>().also {
                whenever(it.theme).thenReturn(theme)
            }
            instance.edgeToEdgeHandler = mock()
            instance.daxPromptBrowserComparisonViewModelFactory = object : DaxPromptBrowserComparisonViewModel.Factory {
                override fun create(launchSource: LaunchSource): DaxPromptBrowserComparisonViewModel {
                    return spy(
                        DaxPromptBrowserComparisonViewModel(
                            launchSource = launchSource,
                            defaultRoleBrowserDialog = mock(),
                            defaultBrowserDetector = mock(),
                            daxPromptsRepository = mock(),
                            pixel = mock(),
                            applicationContext = this@TestApplication,
                            youTubeShortcutExperimentMetrics = mock(),
                            appBrandDesignUpdateToggles = toggles,
                        ),
                    ).also {
                        if (!useRealCommandFlow) {
                            doReturn(emptyFlow<DaxPromptBrowserComparisonViewModel.Command>()).whenever(it).commands()
                        }
                        viewModel = it
                    }
                }
            }
        }
    }
}
