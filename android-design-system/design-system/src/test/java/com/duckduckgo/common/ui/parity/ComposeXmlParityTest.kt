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

package com.duckduckgo.common.ui.parity

import android.content.Context
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import com.dropbox.differ.SimpleImageComparator
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.mobile.android.R
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.ThresholdValidator
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import kotlin.math.sqrt

// A pixel differs when its RGBA distance is above this, about 3 out of 255 on one channel. That is how far the View and Compose rasterisers
// round anti-aliased edges and disabled label alpha apart.
internal const val MAX_DISTANCE = 0.012f

// The View and Compose vector rasterisers flatten the arcs of a curved icon differently, which moves 33 pixels of a 350x180 button by up
// to 0.2. The borders of a secondary button at a 2.0 font scale move about a dozen. The measured maximum is 0.052%. A wrong fill, text or
// border colour changes whole regions, several percent of the pixels.
internal const val MAX_DIFFERING_PIXELS_RATIO = 0.0006f

/**
 * Base class for Compose vs XML parity tests. Every subclass runs once in light and once in dark mode.
 *
 * [assertMatchesXml] records the XML view as the reference `build/outputs/roborazzi/parity/<name>_xml_<light|dark>.png`, then verifies the Compose
 * content against it, so any difference fails a plain `testDebugUnitTest`. Both are drawn on the theme's `daxColorBackground` so transparent
 * components compare against the same backdrop.
 *
 * A non-null [assertMatchesXml] `width` lays both sides out inside a parent of that exact width, as a screen or dialog would: the XML view is
 * measured by a parent with an EXACTLY width (the view's own layout params then decide, `wrap_content` giving AT_MOST) and the Compose content
 * sits in a Box with a fixed width (loose constraints, as for `wrap_content`). Without it both sides are measured unbounded.
 *
 * A non-null `fontScale` is applied before either side is built, so both render at that scale.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h640dp-xxhdpi")
abstract class ComposeXmlParityTest(protected val isDark: Boolean) {

    companion object {
        @JvmStatic
        @Parameters(name = "dark={0}")
        fun modes() = listOf(false, true)
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * [maxDistance] and [maxDifferingPixelsRatio] should be overridden only with a measured reason.
     */
    protected fun assertMatchesXml(
        name: String,
        width: Dp? = null,
        fontScale: Float? = null,
        xml: (Context) -> View,
        compose: @Composable () -> Unit,
        maxDistance: Float = MAX_DISTANCE,
        maxDifferingPixelsRatio: Float = MAX_DIFFERING_PIXELS_RATIO,
    ) {
        fontScale?.let { RuntimeEnvironment.setFontScale(it) }
        val reference = "build/outputs/roborazzi/parity/${name}_xml_${if (isDark) "dark" else "light"}.png"
        val themedContext = ContextThemeWrapper(
            composeRule.activity,
            if (isDark) R.style.Theme_DuckDuckGo_Dark else R.style.Theme_DuckDuckGo_Light,
        )
        val background = TypedValue().also { themedContext.theme.resolveAttribute(R.attr.daxColorBackground, it, true) }.data
        val widthPx = width?.let { (it.value * themedContext.resources.displayMetrics.density).roundToInt() }
        val host = object : FrameLayout(themedContext) {
            // The capture re-attaches the host with wrap_content, so the bounded parent width is imposed here.
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = super.onMeasure(
                widthPx?.let { View.MeasureSpec.makeMeasureSpec(it, View.MeasureSpec.EXACTLY) } ?: widthMeasureSpec,
                heightMeasureSpec,
            )
        }
        host.apply {
            setBackgroundColor(background)
            val view = xml(themedContext)
            addView(view, view.layoutParams ?: FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            layout(0, 0, measuredWidth, measuredHeight)
        }.captureRoboImage(reference, RoborazziOptions(taskType = RoborazziTaskType.Record))

        composeRule.setContent {
            CompositionLocalProvider(LocalContext provides themedContext) {
                DuckDuckGoTheme(isDarkTheme = isDark) {
                    val size = if (width == null) Modifier else Modifier.width(width)
                    Box(Modifier.testTag("parity").then(size).background(DuckDuckGoTheme.colors.backgrounds.background)) { compose() }
                }
            }
        }
        val compareOptions = RoborazziOptions.CompareOptions(
            imageComparator = SimpleImageComparator(maxDistance = maxDistance),
            resultValidator = ThresholdValidator(maxDifferingPixelsRatio),
        )
        val verify = RoborazziOptions(taskType = RoborazziTaskType.Verify, compareOptions = compareOptions)
        try {
            composeRule.onNodeWithTag("parity").captureRoboImage(reference, verify)
        } catch (e: AssertionError) {
            throw AssertionError("${e.message}\n${differenceReport(reference, maxDistance, maxDifferingPixelsRatio)}", e)
        }
    }

    // Roborazzi's failure carries no numbers and CI only keeps its HTML reports, so the message is the one place to read the residual from.
    private fun differenceReport(reference: String, maxDistance: Float, maxDifferingPixelsRatio: Float): String {
        val expected = ImageIO.read(File(reference))
        val actual = ImageIO.read(File(reference.removeSuffix(".png") + "_actual.png"))
        if (expected.width != actual.width || expected.height != actual.height) {
            return "Parity size: expected ${expected.width}x${expected.height}, actual ${actual.width}x${actual.height}"
        }
        // Same formula as SimpleImageComparator: Euclidean distance over RGBA scaled to 0..1.
        val distances = FloatArray(expected.width * expected.height) { i ->
            val x = i % expected.width
            val y = i / expected.width
            val e = expected.getRGB(x, y)
            val a = actual.getRGB(x, y)
            var sum = 0f
            for (shift in intArrayOf(0, 8, 16, 24)) {
                val d = (((e ushr shift) and 0xFF) - ((a ushr shift) and 0xFF)) / 255f
                sum += d * d
            }
            sqrt(sum)
        }
        fun ratioAbove(distance: Float) = distances.count { it > distance }.toFloat() / distances.size
        val candidates = listOf(0.012f, 0.02f, 0.03f, 0.05f).joinToString(" ") { "$it=${ratioAbove(it)}" }
        return "Parity ratio=${ratioAbove(maxDistance)} limit=$maxDifferingPixelsRatio at maxDistance=$maxDistance, " +
            "maxPixelDistance=${distances.max()}, ratioAtDistance: $candidates"
    }
}
