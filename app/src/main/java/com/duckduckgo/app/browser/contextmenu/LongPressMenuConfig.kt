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

package com.duckduckgo.app.browser.contextmenu

import android.webkit.URLUtil
import android.webkit.WebView.HitTestResult.IMAGE_TYPE
import android.webkit.WebView.HitTestResult.SRC_ANCHOR_TYPE
import android.webkit.WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE

enum class LongPressMenuShape { LINK, IMAGE, IMAGE_LINK }

/** What the user long-pressed when a menu offers "Ask Duck.ai". */
enum class AskDuckAiTarget(private val pixelValue: String) {
    IMAGE("image"),
    IMAGE_LINK("image_link"),
    ;

    fun pixelParams(): Map<String, String> = mapOf("target" to pixelValue)
}

/** Returns null when [hitTestType] is not an image, because "Ask Duck.ai" is only offered on images. */
fun askDuckAiTargetFor(hitTestType: Int): AskDuckAiTarget? = when (hitTestType) {
    IMAGE_TYPE -> AskDuckAiTarget.IMAGE
    SRC_IMAGE_ANCHOR_TYPE -> AskDuckAiTarget.IMAGE_LINK
    else -> null
}

/**
 * The app downloads and decodes the image itself, so a `blob:` image, and an SVG cannot be asked about.
 */
fun canAskDuckAiAboutImageAt(imageUrl: String?): Boolean = when {
    imageUrl == null -> false
    URLUtil.isNetworkUrl(imageUrl) -> !SVG_PATH.containsMatchIn(imageUrl.substringBefore('#').substringBefore('?'))
    URLUtil.isDataUrl(imageUrl) -> DECODABLE_DATA_IMAGE.containsMatchIn(imageUrl)
    else -> false
}

private val SVG_PATH = Regex("\\.svgz?$", RegexOption.IGNORE_CASE)

// Only base64 data the image decoder reads; anything else in a `data:` URL can't be attached.
private val DECODABLE_DATA_IMAGE = Regex("^data:image/(png|jpe?g|gif|webp|bmp|heic|heif|avif)(;[^;,]*)*;base64,", RegexOption.IGNORE_CASE)

data class LongPressMenuConfig(
    val shape: LongPressMenuShape,
    val primaryRowIsFireTab: Boolean,
    val showDedicatedFireTabRow: Boolean,
    /** Null hides the "Ask Duck.ai" row. */
    val askDuckAiTarget: AskDuckAiTarget?,
)

/**
 * Decides which branded long-press popup to show for a given hit-test type and browser mode.
 * Returns null for unsupported hit-test types (caller falls back to the native context menu).
 */
fun longPressMenuConfigFor(
    hitTestType: Int,
    isFireMode: Boolean,
    canAskAboutImage: Boolean,
): LongPressMenuConfig? {
    val shape = when (hitTestType) {
        SRC_ANCHOR_TYPE -> LongPressMenuShape.LINK
        IMAGE_TYPE -> LongPressMenuShape.IMAGE
        SRC_IMAGE_ANCHOR_TYPE -> LongPressMenuShape.IMAGE_LINK
        else -> return null
    }
    val hasLinkActions = shape != LongPressMenuShape.IMAGE
    return LongPressMenuConfig(
        shape = shape,
        primaryRowIsFireTab = hasLinkActions && isFireMode,
        showDedicatedFireTabRow = hasLinkActions && !isFireMode,
        askDuckAiTarget = askDuckAiTargetFor(hitTestType).takeIf { canAskAboutImage },
    )
}
