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

package com.duckduckgo.app.browser.chatpages

import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Message
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.duckduckgo.app.browser.BrowserWebViewClient
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ItemChatPageRowBinding
import com.duckduckgo.app.browser.databinding.ViewChatPagesOverlayBinding
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.common.ui.view.PopupMenuItemView
import com.duckduckgo.common.ui.view.PopupMenuItemView.PopupMenuItemType
import com.duckduckgo.common.ui.view.divider.HorizontalDivider
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.ui.view.toPx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.duckduckgo.mobile.android.R as CommonR

/**
 * Owns the pages one Duck.ai chat tab opened: their WebViews, the container that shows them over the chat,
 * and the floating button with its menu. [ChatPagesState] decides; this class only renders.
 */
class ChatPagesController(
    private val chatTabId: String,
    private val pagesContainer: FrameLayout,
    private val overlay: ViewChatPagesOverlayBinding,
    private val scope: CoroutineScope,
    private val faviconManager: FaviconManager,
    private val newWebViewClient: () -> BrowserWebViewClient,
    private val prepareWebView: (WebView) -> Boolean,
    private val listener: Listener,
) {
    interface Listener {
        /** The page showing changed between a page and the chat. */
        fun onShowingPageChanged(showingPage: Boolean)

        fun onOpenInBrowser(url: String)

        /** Space the floating button keeps free under it over the chat, for the chat's input. */
        fun chatBottomInset(): Int
    }

    private val context = pagesContainer.context
    private val webViews = mutableMapOf<Long, WebView>()
    private val clients = mutableMapOf<Long, BrowserWebViewClient>()
    private val titles = mutableMapOf<Long, String>()
    private var nextId = 1L
    private var menuOpen = false
    private var fabAllowed = true

    var state = ChatPagesState()
        private set

    val isShowingPage: Boolean get() = state.isShowingPage

    private val followChatInput = ViewTreeObserver.OnGlobalLayoutListener { if (overlay.root.isVisible) positionColumn() }

    init {
        overlay.chatPagesFab.setOnClickListener { setMenuOpen(!menuOpen) }
        overlay.chatPagesScrim.setOnClickListener { setMenuOpen(false) }
        overlay.root.viewTreeObserver.addOnGlobalLayoutListener(followChatInput)
    }

    /** Takes the new window a chat link asked for and shows it as a page. Returns false when it couldn't. */
    fun open(message: Message): Boolean {
        val transport = message.obj as? WebView.WebViewTransport ?: return false
        val id = nextId++
        val webView = createWebView(id) ?: return false
        transport.webView = webView
        message.sendToTarget()
        update(state.open(id))
        return true
    }

    fun toChat() = update(state.toChat())

    fun closeAll() = update(state.closeAll())

    /** Back on a page goes back in its history first, then to the chat. Returns false when no page shows. */
    fun onBackPressed(): Boolean {
        if (menuOpen) {
            menuOpen = false
            renderOverlay()
            return true
        }
        val showing = state.showing ?: return false
        val webView = webViews[showing.id]
        if (webView?.canGoBack() == true) webView.goBack() else toChat()
        return true
    }

    /** Hides the floating button while the chat is not the place showing, as it belongs to Duck.ai. */
    fun setFabAllowed(allowed: Boolean) {
        if (fabAllowed == allowed) return
        fabAllowed = allowed
        if (!allowed) menuOpen = false
        renderOverlay()
    }

    fun destroy() {
        overlay.root.viewTreeObserver.removeOnGlobalLayoutListener(followChatInput)
        webViews.keys.toList().forEach(::destroyPage)
        state = ChatPagesState()
    }

    private fun createWebView(id: Long): WebView? {
        val webView = WebView(context)
        if (!prepareWebView(webView)) {
            webView.destroy()
            return null
        }
        val client = newWebViewClient()
        client.webViewClientListener = ChatPageWebViewClientListener(
            pageTabId = "$chatTabId-page-$id",
            isShowing = { state.showingId == id },
            onUrl = { url -> update(state.urlChanged(id, url)) },
            onTitle = { title -> onTitle(id, title) },
            onMaliciousSite = { url -> moveToBrowser(id, url) },
        )
        webView.webViewClient = client
        webView.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView, title: String?) {
                if (!title.isNullOrBlank()) onTitle(id, title)
            }
        }
        webView.isVisible = false
        pagesContainer.addView(webView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        webViews[id] = webView
        clients[id] = client
        return webView
    }

    private fun onTitle(id: Long, title: String) {
        if (titles[id] == title) return
        titles[id] = title
        if (menuOpen) renderOverlay()
    }

    private fun moveToBrowser(id: Long, url: Uri) {
        update(state.openInBrowser(id))
        listener.onOpenInBrowser(url.toString())
    }

    private fun openInBrowser() {
        val page = state.showing ?: return
        val url = webViews[page.id]?.url ?: page.url ?: return
        update(state.openInBrowser(page.id))
        listener.onOpenInBrowser(url)
    }

    private fun update(newState: ChatPagesState) {
        val wasShowingPage = state.isShowingPage
        val removed = state.pages.map { it.id } - newState.pages.map { it.id }.toSet()
        state = newState
        removed.forEach(::destroyPage)
        if (newState.pages.isEmpty()) menuOpen = false
        renderPages()
        renderOverlay()
        if (wasShowingPage != newState.isShowingPage) listener.onShowingPageChanged(newState.isShowingPage)
    }

    private fun destroyPage(id: Long) {
        titles.remove(id)
        clients.remove(id)?.destroy()
        webViews.remove(id)?.let { webView ->
            pagesContainer.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
    }

    private fun renderPages() {
        webViews.forEach { (id, webView) ->
            val showing = id == state.showingId
            webView.isVisible = showing
            if (showing) webView.onResume() else webView.onPause()
        }
        pagesContainer.isVisible = state.isShowingPage
    }

    private fun setMenuOpen(open: Boolean) {
        menuOpen = open && state.pages.isNotEmpty()
        renderOverlay()
    }

    private fun renderOverlay() {
        val visible = fabAllowed && state.pages.isNotEmpty()
        overlay.root.isVisible = visible
        if (!visible) return
        overlay.chatPagesScrim.isVisible = menuOpen
        overlay.chatPagesMenu.isVisible = menuOpen
        if (menuOpen) renderMenu()
        renderFab()
        positionColumn()
    }

    private fun positionColumn() {
        val inset = if (state.isShowingPage) 0 else listener.chatBottomInset()
        val bottomMargin = inset + context.resources.getDimensionPixelSize(CommonR.dimen.keyline_4)
        val params = overlay.chatPagesColumn.layoutParams as FrameLayout.LayoutParams
        if (params.bottomMargin != bottomMargin) {
            overlay.chatPagesColumn.updateLayoutParams<FrameLayout.LayoutParams> { this.bottomMargin = bottomMargin }
        }
    }

    private fun renderFab() {
        val favicons = overlay.chatPagesFavicons
        favicons.removeAllViews()
        val stacked = state.pages.takeLast(MAX_STACKED_FAVICONS)
        val overlap = if (stacked.size == 3) 18 else 16
        stacked.forEachIndexed { index, page ->
            val icon = ImageView(context).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                if (index > 0) rotation = -8f
            }
            favicons.addView(
                icon,
                LinearLayout.LayoutParams(20.toPx(context), 20.toPx(context)).apply {
                    marginStart = if (index > 0) (7 - overlap).toPx(context) else 0
                },
            )
            loadFavicon(page, icon)
        }
        val more = state.pages.size - stacked.size
        overlay.chatPagesMore.isVisible = more > 0
        overlay.chatPagesMore.text = context.getString(R.string.chatPagesMoreCount, more)
        overlay.chatPagesFab.contentDescription = context.getString(R.string.chatPagesButtonDescription, state.pages.size)
    }

    private fun renderMenu() {
        val items = overlay.chatPagesMenuItems
        items.removeAllViews()
        val accent = context.getColorFromAttr(CommonR.attr.daxColorAccentBlue)
        if (state.isShowingPage) {
            items.addView(
                menuItem(R.string.chatPagesBackToChat, CommonR.drawable.ic_ai_chat_24) { toChat() }.apply { setLeadingIconTint(accent) },
            )
            items.addView(HorizontalDivider(context))
        }
        items.addView(
            DaxTextView(context).apply {
                setTypography(DaxTextView.Typography.Caption)
                setTextColorStateList(DaxTextView.TextType.Secondary)
                text = context.getString(R.string.chatPagesHeading)
                setPadding(20.toPx(context), 12.toPx(context), 20.toPx(context), 6.toPx(context))
            },
        )
        state.pages.forEach { page -> items.addView(pageRow(page, accent)) }
        items.addView(HorizontalDivider(context))
        if (state.isShowingPage) {
            items.addView(menuItem(R.string.chatPagesOpenInBrowser, CommonR.drawable.ic_open_in_24) { openInBrowser() })
        }
        items.addView(
            menuItem(R.string.chatPagesCloseAll, null) { closeAll() }.apply { setPrimaryTextType(PopupMenuItemType.DESTRUCTIVE) },
        )
    }

    private fun menuItem(label: Int, icon: Int?, onClick: () -> Unit): PopupMenuItemView =
        PopupMenuItemView(context).apply {
            setPrimaryText(context.getString(label))
            if (icon != null) setLeadingIconResource(icon) else setLeadingIconVisibility(false)
            setOnClickListener {
                menuOpen = false
                onClick()
                renderOverlay()
            }
        }

    private fun pageRow(page: ChatPage, accent: Int): View {
        val row = ItemChatPageRowBinding.inflate(LayoutInflater.from(context), overlay.chatPagesMenuItems, false)
        val name = nameOf(page)
        val showing = page.id == state.showingId
        row.chatPageRowTitle.text = name
        if (showing) {
            row.root.background = GradientDrawable().apply {
                cornerRadius = 12.toPx(context).toFloat()
                setColor(ColorUtils.setAlphaComponent(accent, SHOWING_ROW_ALPHA))
            }
            row.chatPageRowTitle.setTextColor(accent)
        }
        row.chatPageRowClose.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.getColorFromAttr(if (showing) CommonR.attr.daxColorSurface else CommonR.attr.daxColorLines))
        }
        row.chatPageRowClose.contentDescription = context.getString(R.string.chatPagesClosePage, name)
        row.chatPageRowShow.setOnClickListener {
            menuOpen = false
            update(state.show(page.id))
        }
        row.chatPageRowClose.setOnClickListener { update(state.close(page.id)) }
        loadFavicon(page, row.chatPageRowFavicon)
        return row.root
    }

    private fun nameOf(page: ChatPage): String {
        titles[page.id]?.let { return it }
        val url = webViews[page.id]?.url ?: page.url ?: return ""
        return Uri.parse(url).host?.removePrefix("www.") ?: url
    }

    private fun loadFavicon(page: ChatPage, view: ImageView) {
        val url = webViews[page.id]?.url ?: page.url
        if (url == null) {
            view.setImageResource(CommonR.drawable.ic_globe_24)
            return
        }
        scope.launch { faviconManager.loadToViewMaybeFromRemoteWithPlaceholder(url, view) }
    }

    private companion object {
        const val MAX_STACKED_FAVICONS = 3
        const val SHOWING_ROW_ALPHA = 0x1F
    }
}
