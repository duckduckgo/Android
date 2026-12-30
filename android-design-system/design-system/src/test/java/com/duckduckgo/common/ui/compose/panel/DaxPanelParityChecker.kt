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

package com.duckduckgo.common.ui.compose.panel

import android.content.Context
import android.text.Annotation
import android.text.SpannableString
import android.text.Spanned
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.duckduckgo.common.ui.isRebrandAreaEnabled
import com.duckduckgo.common.ui.parity.MAX_DIFFERING_PIXELS_RATIO
import com.duckduckgo.common.ui.parity.MAX_DISTANCE
import com.duckduckgo.common.ui.view.InfoPanel
import com.duckduckgo.mobile.android.R
import org.robolectric.Robolectric

internal const val SHORT_TEXT = "Info panel"
internal const val WRAPPED_TEXT = "This panel has a text that is long enough to wrap onto a second line."
internal const val LONG_TEXT = "This panel has a much longer text. It can be used to show important information to the user, and it " +
    "keeps going until it fills at least three lines on a narrow screen."
internal const val LINK_TEXT = "This panel has a link. Visit the settings to learn more about it."
internal const val LINK = "the settings"

// The View and Compose vector rasterisers draw the edge of the 16dp icon circle differently: 123 to 175 pixels by up to 0.19, in every
// case. A panel of one or two lines is small enough for them to be up to 0.111% of its pixels on macOS. The text matches pixel for pixel.
internal const val ICON_EDGE_MAX_DIFFERING_PIXELS_RATIO = 0.0015f

/**
 * Builds the XML [InfoPanel] and one Compose panel with the same body, and passes both to the test's `assertMatchesXml`. A test class
 * builds one with its variant's XML background and icon and its composable.
 *
 * The info panels rebrand is pinned off on both sides: the harness theme carries no info panels rebrand overlay, and the Compose panels
 * have no rebrand path. Not covered: the rebrand panel, which Compose does not draw, and the pressed state of a link, which neither side
 * draws.
 */
internal class DaxPanelParityChecker(
    private val variantName: String,
    private val assertMatchesXml: (
        name: String,
        width: Dp?,
        fontScale: Float?,
        xml: (Context) -> View,
        compose: @Composable () -> Unit,
        maxDistance: Float,
        maxDifferingPixelsRatio: Float,
    ) -> Unit,
    private val xmlBackground: String,
    private val xmlIcon: String,
    private val composePanel: @Composable (body: AnnotatedString) -> Unit,
) {

    fun check(
        case: String,
        text: String,
        link: String? = null,
        fontScale: Float? = null,
        maxDifferingPixelsRatio: Float = MAX_DIFFERING_PIXELS_RATIO,
    ) = assertMatchesXml(
        "${variantName}_$case",
        SCREEN_WIDTH,
        fontScale,
        { ctx ->
            check(!ctx.isRebrandAreaEnabled(R.attr.daxRebrandInfoPanels)) { "The info panels rebrand must be off on both sides" }
            xmlPanel(
                context = ctx,
                text = text,
                link = link,
            )
        },
        { composePanel(composeBody(text = text, link = link)) },
        MAX_DISTANCE,
        maxDifferingPixelsRatio,
    )

    // Without an explicit panelBackground the panel resolves another background from the theme, so both attributes are always set.
    private fun xmlPanel(
        context: Context,
        text: String,
        link: String?,
    ): InfoPanel {
        val attributes = Robolectric.buildAttributeSet()
            .addAttribute(R.attr.panelBackground, xmlBackground)
            .addAttribute(R.attr.panelDrawable, xmlIcon)
            .build()
        val panel = InfoPanel(context, attributes)
        panel.layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        if (link == null) {
            panel.setText(text)
            return panel
        }
        val linkStart = text.indexOf(link)
        val spannableText = SpannableString(text)
        spannableText.setSpan(
            Annotation(LINK_ANNOTATION_KEY, LINK_ANNOTATION),
            linkStart,
            linkStart + link.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        panel.setClickableLink(
            annotation = LINK_ANNOTATION,
            spannableFullText = spannableText,
            onClick = {},
        )
        return panel
    }

    private fun composeBody(text: String, link: String?): AnnotatedString {
        if (link == null) return AnnotatedString(text)
        val linkStart = text.indexOf(link)
        return buildAnnotatedString {
            append(text)
            addLink(
                clickable = LinkAnnotation.Clickable(tag = LINK_ANNOTATION, linkInteractionListener = {}),
                start = linkStart,
                end = linkStart + link.length,
            )
        }
    }

    private companion object {
        val SCREEN_WIDTH = 360.dp
        const val LINK_ANNOTATION_KEY = "link"
        const val LINK_ANNOTATION = "settings_link"
    }
}
