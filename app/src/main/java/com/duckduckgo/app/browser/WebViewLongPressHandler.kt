/*
 * Copyright (c) 2018 DuckDuckGo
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

package com.duckduckgo.app.browser

import android.content.Context
import android.view.ContextMenu
import android.view.MenuItem
import android.webkit.URLUtil
import android.webkit.WebView
import com.duckduckgo.app.browser.LongPressHandler.RequiredAction
import com.duckduckgo.app.browser.LongPressHandler.RequiredAction.*
import com.duckduckgo.app.browser.contextmenu.AskDuckAiTarget
import com.duckduckgo.app.browser.contextmenu.askDuckAiTargetFor
import com.duckduckgo.app.browser.contextmenu.canAskDuckAiAboutImageAt
import com.duckduckgo.app.browser.model.LongPressTarget
import com.duckduckgo.app.pixels.AppPixelName.*
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter.BROWSER_MODE
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.duckchat.api.DuckAiAskActions
import logcat.LogPriority.VERBOSE
import logcat.logcat
import javax.inject.Inject

interface LongPressHandler {
    fun handleLongPress(
        longPressTargetType: Int,
        longPressTargetUrl: String?,
        menu: ContextMenu,
        longPressTargetImageUrl: String? = longPressTargetUrl,
    )

    fun userSelectedMenuItem(
        longPressTarget: LongPressTarget,
        item: MenuItem,
    ): RequiredAction

    sealed class RequiredAction {
        data object None : RequiredAction()
        class OpenInNewTab(val url: String) : RequiredAction()
        class OpenInNewBackgroundTab(val url: String) : RequiredAction()
        class OpenInFireTab(val url: String) : RequiredAction()
        class DownloadFile(val url: String) : RequiredAction()
        class ShareLink(val url: String) : RequiredAction()
        class CopyLink(val url: String) : RequiredAction()
        class AskDuckAiAboutImage(val url: String) : RequiredAction()
    }
}

class WebViewLongPressHandler @Inject constructor(
    private val context: Context,
    private val pixel: Pixel,
    private val customTabDetector: CustomTabDetector,
    private val browserMode: BrowserMode,
    private val duckAiAskActions: DuckAiAskActions,
) : LongPressHandler {

    override fun handleLongPress(
        longPressTargetType: Int,
        longPressTargetUrl: String?,
        menu: ContextMenu,
        longPressTargetImageUrl: String?,
    ) {
        menu.setHeaderTitle(longPressTargetUrl?.take(MAX_TITLE_LENGTH) ?: context.getString(R.string.options))

        var menuShown = true
        when (longPressTargetType) {
            WebView.HitTestResult.IMAGE_TYPE -> {
                if (isLinkSupported(longPressTargetUrl)) {
                    addDownloadImageMenuOptions(menu)
                    if (!URLUtil.isDataUrl(longPressTargetUrl) && !customTabDetector.isCustomTab()) {
                        addImageMenuOpenInTabOptions(menu)
                    }
                    addAskDuckAiMenuOption(menu, AskDuckAiTarget.IMAGE, longPressTargetUrl)
                }
            }
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                if (isLinkSupported(longPressTargetUrl)) {
                    addDownloadImageMenuOptions(menu)
                    addAskDuckAiMenuOption(menu, AskDuckAiTarget.IMAGE_LINK, longPressTargetImageUrl)
                    if (!URLUtil.isDataUrl(longPressTargetUrl)) {
                        if (!customTabDetector.isCustomTab()) {
                            addImageMenuOpenInTabOptions(menu)
                            addLinkMenuOpenInTabOptions(menu)
                        }
                        addLinkMenuCopyLinkAddressOption(menu)
                        addLinkMenuShareLinkOption(menu)
                    }
                }
            }
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                if (isLinkSupported(longPressTargetUrl)) {
                    if (!customTabDetector.isCustomTab()) {
                        addLinkMenuOpenInTabOptions(menu)
                    }
                    addLinkMenuCopyLinkAddressOption(menu)
                    addLinkMenuCopyLinkTextOptions(menu)
                    addLinkMenuShareLinkOption(menu)
                }
            }
            else -> {
                logcat(VERBOSE) { "App does not yet handle target type: $longPressTargetType" }
                menuShown = false
            }
        }

        if (menuShown) {
            pixel.fire(LONG_PRESS, mapOf(BROWSER_MODE to browserMode.name.lowercase()))
        }
    }

    private fun addDownloadImageMenuOptions(menu: ContextMenu) {
        menu.add(0, CONTEXT_MENU_ID_DOWNLOAD_IMAGE, CONTEXT_MENU_ID_DOWNLOAD_IMAGE, R.string.downloadImage)
    }

    private fun addImageMenuOpenInTabOptions(menu: ContextMenu) {
        menu.add(0, CONTEXT_MENU_ID_OPEN_IMAGE_IN_NEW_BACKGROUND_TAB, CONTEXT_MENU_ID_OPEN_IMAGE_IN_NEW_BACKGROUND_TAB, R.string.openImageInNewTab)
    }

    private fun addAskDuckAiMenuOption(menu: ContextMenu, target: AskDuckAiTarget, imageUrl: String?) {
        if (customTabDetector.isCustomTab() || !canAskDuckAiAboutImageAt(imageUrl) || !duckAiAskActions.canAskAboutImage()) return
        menu.add(0, CONTEXT_MENU_ID_ASK_DUCK_AI, CONTEXT_MENU_ID_ASK_DUCK_AI, R.string.askDuckAiMenuItem)
        pixel.fire(LONG_PRESS_ASK_DUCK_AI_SHOWN, target.pixelParams())
    }

    private fun addLinkMenuOpenInTabOptions(menu: ContextMenu) {
        menu.add(0, CONTEXT_MENU_ID_OPEN_IN_NEW_TAB, CONTEXT_MENU_ID_OPEN_IN_NEW_TAB, R.string.openInNewTab)
        menu.add(0, CONTEXT_MENU_ID_OPEN_IN_NEW_BACKGROUND_TAB, CONTEXT_MENU_ID_OPEN_IN_NEW_BACKGROUND_TAB, R.string.openInNewBackgroundTab)
    }

    private fun addLinkMenuCopyLinkAddressOption(menu: ContextMenu) {
        menu.add(0, CONTEXT_MENU_ID_COPY, CONTEXT_MENU_ID_COPY, R.string.copyUrl)
    }

    private fun addLinkMenuShareLinkOption(menu: ContextMenu) {
        menu.add(0, CONTEXT_MENU_ID_SHARE_LINK, CONTEXT_MENU_ID_SHARE_LINK, R.string.shareLink)
    }

    private fun addLinkMenuCopyLinkTextOptions(menu: ContextMenu) {
        menu.add(0, CONTEXT_MENU_ID_COPY_TEXT, CONTEXT_MENU_ID_COPY_TEXT, R.string.copyLinkText)
    }

    private fun isLinkSupported(longPressTargetUrl: String?) = URLUtil.isNetworkUrl(longPressTargetUrl) || URLUtil.isDataUrl(longPressTargetUrl)

    override fun userSelectedMenuItem(
        longPressTarget: LongPressTarget,
        item: MenuItem,
    ): RequiredAction {
        val browserModeParams = mapOf(BROWSER_MODE to browserMode.name.lowercase())
        return when (item.itemId) {
            CONTEXT_MENU_ID_OPEN_IN_NEW_TAB -> {
                pixel.fire(LONG_PRESS_NEW_TAB, browserModeParams)
                val url = longPressTarget.url ?: return None
                return OpenInNewTab(url)
            }
            CONTEXT_MENU_ID_OPEN_IN_NEW_BACKGROUND_TAB -> {
                pixel.fire(LONG_PRESS_NEW_BACKGROUND_TAB, browserModeParams)
                val url = longPressTarget.url ?: return None
                return OpenInNewBackgroundTab(url)
            }
            CONTEXT_MENU_ID_DOWNLOAD_IMAGE -> {
                pixel.fire(LONG_PRESS_DOWNLOAD_IMAGE)
                val url = longPressTarget.imageUrl ?: return None
                return DownloadFile(url)
            }
            CONTEXT_MENU_ID_OPEN_IMAGE_IN_NEW_BACKGROUND_TAB -> {
                pixel.fire(LONG_PRESS_OPEN_IMAGE_IN_BACKGROUND_TAB)
                val url = longPressTarget.imageUrl ?: return None
                return OpenInNewBackgroundTab(url)
            }
            CONTEXT_MENU_ID_SHARE_LINK -> {
                pixel.fire(LONG_PRESS_SHARE)
                val url = longPressTarget.url ?: return None
                return ShareLink(url)
            }
            CONTEXT_MENU_ID_COPY -> {
                pixel.fire(LONG_PRESS_COPY_URL)
                val url = longPressTarget.url ?: return None
                return CopyLink(url)
            }
            CONTEXT_MENU_ID_ASK_DUCK_AI -> {
                val target = askDuckAiTargetFor(longPressTarget.type) ?: return None
                pixel.fire(LONG_PRESS_ASK_DUCK_AI_CLICKED, target.pixelParams())
                val url = longPressTarget.imageUrl ?: return None
                return AskDuckAiAboutImage(url)
            }
            else -> None
        }
    }

    companion object {
        const val CONTEXT_MENU_ID_OPEN_IN_NEW_TAB = 1
        const val CONTEXT_MENU_ID_OPEN_IN_NEW_BACKGROUND_TAB = 2
        const val CONTEXT_MENU_ID_COPY = 3
        const val CONTEXT_MENU_ID_COPY_TEXT = 4
        const val CONTEXT_MENU_ID_SHARE_LINK = 5
        const val CONTEXT_MENU_ID_DOWNLOAD_IMAGE = 6
        const val CONTEXT_MENU_ID_OPEN_IMAGE_IN_NEW_BACKGROUND_TAB = 7
        const val CONTEXT_MENU_ID_ASK_DUCK_AI = 8

        private const val MAX_TITLE_LENGTH = 100
    }
}
