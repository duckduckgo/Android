/*
 * Copyright (c) 2017 DuckDuckGo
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

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Message
import android.print.PrintDocumentAdapter
import android.util.AttributeSet
import android.util.SparseArray
import android.view.ActionMode
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.autofill.AutofillValue
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.DownloadListener
import android.webkit.WebBackForwardList
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.graphics.Insets
import androidx.core.view.NestedScrollingChild3
import androidx.core.view.NestedScrollingChildHelper
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewCompat.WebMessageListener
import com.duckduckgo.app.browser.navigation.safeCopyBackForwardList
import com.duckduckgo.app.browser.uilock.BrowserUiLockFeature
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.api.DuckAiTextSelectionDecorator
import com.duckduckgo.settings.api.IncognitoKeyboard
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.asLog
import logcat.logcat
import javax.inject.Inject

/**
 * WebView subclass which allows the WebView to
 *   - hide the toolbar when placed in a CoordinatorLayout
 *   - add the flag so that users' typing isn't used for personalisation, while the incognito keyboard is enabled
 *
 * Originally based on https://github.com/takahirom/webview-in-coordinatorlayout for scrolling behaviour
 */
@InjectWith(ViewScope::class)
class DuckDuckGoWebView :
    WebView,
    NestedScrollingChild3 {
    private var lastClampedTopY: Boolean = true // when created we are always at the top
    private var contentAllowsSwipeToRefresh: Boolean = true
    private var enableSwipeRefreshCallback: ((Boolean) -> Unit)? = null
    private var hasGestureFinished = true
    private var canSwipeToRefresh = true
    private var systemAutofillCallback: (() -> Unit)? = null
    private var bottomPullListener: BottomPullListener? = null
    private var pullPointerId = MotionEvent.INVALID_POINTER_ID
    private val bottomPull = BottomPullTracker(
        touchSlopPx = ViewConfiguration.get(context).scaledTouchSlop,
        longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong(),
    )

    private var lastY: Int = 0
    private var lastDeltaY: Int = 0
    private val scrollOffset = IntArray(2)
    private val scrollConsumed = IntArray(2)
    private var nestedOffsetY: Int = 0
    private var nestedScrollHelper: NestedScrollingChildHelper = NestedScrollingChildHelper(this)
    private val helper = CoordinatorLayoutHelper()

    private var isDestroyed: Boolean = false
    private var isSafeWebViewEnabled: Boolean = true
    private var stripImeInsetsEnabled: Boolean = false
    private var stripSystemBarInsetsEnabled: Boolean = false

    @Inject
    lateinit var dispatcherProvider: DispatcherProvider

    @Inject
    lateinit var browserUiLockFeature: BrowserUiLockFeature

    @Inject
    lateinit var duckAiTextSelectionDecorator: DuckAiTextSelectionDecorator

    @Inject
    lateinit var incognitoKeyboard: IncognitoKeyboard

    @Inject
    lateinit var browserMode: BrowserMode

    constructor(context: Context) : this(context, null)
    constructor(
        context: Context,
        attrs: AttributeSet?,
    ) : super(context, attrs) {
        isNestedScrollingEnabled = true
    }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? =
        super.startActionMode(decorate(callback))

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
        super.startActionMode(decorate(callback), type)

    private fun decorate(callback: ActionMode.Callback?): ActionMode.Callback? =
        if (::duckAiTextSelectionDecorator.isInitialized) duckAiTextSelectionDecorator.decorate(callback, pageUrl = url) else callback

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()
        helper.onViewAttached(this)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        var adjustedInsets = if (stripImeInsetsEnabled) stripImeInsets(insets) else insets
        if (stripSystemBarInsetsEnabled) adjustedInsets = stripSystemBarInsets(adjustedInsets)
        return super.onApplyWindowInsets(adjustedInsets)
    }

    // Zero any IME inset passed to the WebView to avoid double-padding if the IME padding is handled by the surrounding layout.
    // Reference https://developer.android.com/develop/ui/views/layout/webapps/understand-window-insets
    private fun stripImeInsets(insets: WindowInsets): WindowInsets {
        val windowInsetsCompat = WindowInsetsCompat.toWindowInsetsCompat(insets, this)

        if (windowInsetsCompat.getInsets(WindowInsetsCompat.Type.ime()) == Insets.NONE) return insets

        return WindowInsetsCompat.Builder(windowInsetsCompat)
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
            .build()
            .toWindowInsets() ?: insets
    }

    private fun stripSystemBarInsets(insets: WindowInsets): WindowInsets {
        return WindowInsetsCompat.toWindowInsetsCompat(insets, this).withoutSystemBarInsets().toWindowInsets() ?: insets
    }

    override fun destroy() {
        isDestroyed = true && isSafeWebViewEnabled
        super.destroy()
    }

    override fun stopLoading() {
        if (!isDestroyed) {
            super.stopLoading()
        }
    }

    override fun onPause() {
        if (!isDestroyed) {
            super.onPause()
        }
    }

    override fun onResume() {
        if (!isDestroyed) {
            super.onResume()
        }
    }

    override fun loadUrl(url: String) {
        if (!isDestroyed) {
            super.loadUrl(url)
        }
    }

    override fun loadUrl(
        url: String,
        additionalHttpHeaders: Map<String, String>,
    ) {
        if (!isDestroyed) {
            super.loadUrl(url, additionalHttpHeaders)
        }
    }

    override fun reload() {
        if (!isDestroyed) {
            super.reload()
        }
    }

    override fun goForward() {
        if (!isDestroyed) {
            super.goForward()
        }
    }

    override fun goBackOrForward(steps: Int) {
        if (!isDestroyed) {
            super.goBackOrForward(steps)
        }
    }

    override fun findAllAsync(find: String) {
        if (!isDestroyed) {
            super.findAllAsync(find)
        }
    }

    override fun findNext(forward: Boolean) {
        if (!isDestroyed) {
            super.findNext(forward)
        }
    }

    override fun clearSslPreferences() {
        if (!isDestroyed) {
            super.clearSslPreferences()
        }
    }

    override fun setDownloadListener(listener: DownloadListener?) {
        if (!isDestroyed) {
            super.setDownloadListener(listener)
        }
    }

    override fun requestFocusNodeHref(hrefMsg: Message?) {
        if (!isDestroyed) {
            super.requestFocusNodeHref(hrefMsg)
        }
    }

    override fun setWebChromeClient(client: WebChromeClient?) {
        if (!isDestroyed) {
            super.setWebChromeClient(client)
        }
    }

    override fun setWebViewClient(client: WebViewClient) {
        if (!isDestroyed) {
            super.setWebViewClient(client)
        }
    }

    override fun setFindListener(listener: FindListener?) {
        if (!isDestroyed) {
            super.setFindListener(listener)
        }
    }

    override fun autofill(value: AutofillValue?) {
        if (!isDestroyed) {
            super.autofill(value)
            systemAutofillCallback?.invoke()
        }
    }

    override fun autofill(values: SparseArray<AutofillValue?>) {
        if (!isDestroyed) {
            super.autofill(values)
            systemAutofillCallback?.invoke()
        }
    }

    override fun getUrl(): String? {
        if (isDestroyed) return null
        return super.getUrl()
    }

    fun safeCopyBackForwardList(): WebBackForwardList? {
        if (isDestroyed) return null
        return (this as WebView).safeCopyBackForwardList()
    }

    fun createSafePrintDocumentAdapter(documentName: String): PrintDocumentAdapter? {
        if (isDestroyed) return null
        return createPrintDocumentAdapter(documentName)
    }

    val safeSettings: WebSettings?
        get() {
            if (isDestroyed) return null
            return getSettings()
        }

    val safeHitTestResult: HitTestResult?
        get() {
            if (isDestroyed) return null
            return getHitTestResult()
        }

    fun setBottomMatchingBehaviourEnabled(value: Boolean) {
        helper.setBottomMatchingBehaviourEnabled(value)
    }

    /**
     * Enable when the surrounding layout already resizes for the keyboard, so IME insets are
     * zeroed out before reaching the WebView and it does not additionally shrink its visual
     * viewport for them.
     */
    fun setStripImeInsetsEnabled(value: Boolean) {
        stripImeInsetsEnabled = value
    }

    /**
     * Enable when the surrounding layout already keeps the WebView clear of the system bars and display
     * cutout, so pages do not get a `safe-area-inset-*` for them.
     */
    fun setStripSystemBarInsetsEnabled(value: Boolean) {
        if (stripSystemBarInsetsEnabled == value) return
        stripSystemBarInsetsEnabled = value
        // The WebView may already have received the insets
        ViewCompat.requestApplyInsets(this)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val inputConnection = super.onCreateInputConnection(outAttrs) ?: return null

        if (isIncognitoKeyboardEnabled()) {
            outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }

        return inputConnection
    }

    // The keyboard only connects to an attached view, so injection has run; if it somehow hasn't, keep the safe default.
    private fun isIncognitoKeyboardEnabled(): Boolean {
        if (!::incognitoKeyboard.isInitialized || !::browserMode.isInitialized) return true
        return incognitoKeyboard.shouldRequestIncognitoKeyboard(browserMode)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)

        val returnValue: Boolean

        val event = MotionEvent.obtain(ev)
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            nestedOffsetY = 0
        }
        val viewTop = (event.rawY - event.y).toInt()
        trackBottomPull(event, viewTop)
        val pullOffset = bottomPull.touchOffset(viewTop)
        val eventY = event.y.toInt() + pullOffset
        event.offsetLocation(0f, (nestedOffsetY + pullOffset).toFloat())

        when (action) {
            MotionEvent.ACTION_UP -> {
                hasGestureFinished = true
                returnValue = super.onTouchEvent(event)
                stopNestedScroll()
            }

            MotionEvent.ACTION_MOVE -> {
                var deltaY = lastY - eventY

                lastClampedTopY = deltaY <= 0

                if (dispatchNestedPreScroll(0, deltaY, scrollConsumed, scrollOffset)) {
                    deltaY -= scrollConsumed[1]
                    lastY = eventY - scrollOffset[1]
                    event.offsetLocation(0f, (-scrollOffset[1]).toFloat())
                    nestedOffsetY += scrollOffset[1]
                }

                returnValue = super.onTouchEvent(event)

                if (dispatchNestedScroll(0, scrollOffset[1], 0, deltaY, scrollOffset)) {
                    event.offsetLocation(0f, scrollOffset[1].toFloat())
                    nestedOffsetY += scrollOffset[1]
                    lastY -= scrollOffset[1]
                }

                lastDeltaY = deltaY
            }

            MotionEvent.ACTION_DOWN -> {
                hasGestureFinished = false
                // disable swipeRefresh until we can be sure it should be enabled
                enableSwipeRefresh(false)

                returnValue = super.onTouchEvent(event)
                lastY = eventY
                startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL)
            }

            else -> {
                returnValue = super.onTouchEvent(event)
                stopNestedScroll()
            }
        }

        return returnValue
    }

    private fun trackBottomPull(event: MotionEvent, viewTop: Int) {
        val wasPulling = bottomPull.isPulling
        val timeMs = event.eventTime
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pullPointerId = event.getPointerId(0)
                bottomPull.onDown(event.screenY(0), timeMs)
            }
            MotionEvent.ACTION_MOVE -> if (bottomPull.onMove(event.pullPointerScreenY(), timeMs, viewTop)) {
                bottomPullListener?.onPull(bottomPull.distance)
            }
            MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == pullPointerId) {
                val nextIndex = if (event.actionIndex == 0) 1 else 0
                pullPointerId = event.getPointerId(nextIndex)
                bottomPull.onPointerChanged(event.screenY(nextIndex), timeMs)
            }
            MotionEvent.ACTION_UP -> if (wasPulling) {
                bottomPull.onUp(event.pullPointerScreenY(), timeMs)
                bottomPullListener?.onPullReleased(bottomPull.releaseVelocity())
            }
            MotionEvent.ACTION_CANCEL -> {
                bottomPull.freeze()
                if (wasPulling) bottomPullListener?.onPullCancelled()
            }
        }
    }

    private fun MotionEvent.pullPointerScreenY(): Int = screenY(findPointerIndex(pullPointerId).coerceAtLeast(0))

    // every pointer shares the view's offset on screen.
    private fun MotionEvent.screenY(pointerIndex: Int): Int = (getY(pointerIndex) + rawY - y).toInt()

    override fun setNestedScrollingEnabled(enabled: Boolean) {
        nestedScrollHelper.isNestedScrollingEnabled = enabled
    }

    override fun stopNestedScroll() {
        nestedScrollHelper.stopNestedScroll()
    }

    override fun isNestedScrollingEnabled(): Boolean = nestedScrollHelper.isNestedScrollingEnabled

    override fun startNestedScroll(
        axes: Int,
        type: Int,
    ): Boolean = nestedScrollHelper.startNestedScroll(axes)

    override fun startNestedScroll(axes: Int): Boolean = nestedScrollHelper.startNestedScroll(axes)

    override fun stopNestedScroll(type: Int) {
        nestedScrollHelper.stopNestedScroll()
    }

    override fun hasNestedScrollingParent(): Boolean = nestedScrollHelper.hasNestedScrollingParent()

    override fun dispatchNestedScroll(
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        offsetInWindow: IntArray?,
        type: Int,
        consumed: IntArray,
    ) {
        nestedScrollHelper.dispatchNestedScroll(dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, offsetInWindow)
    }

    override fun hasNestedScrollingParent(type: Int): Boolean = nestedScrollHelper.hasNestedScrollingParent()

    override fun dispatchNestedScroll(
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        offsetInWindow: IntArray?,
        type: Int,
    ): Boolean = nestedScrollHelper.dispatchNestedScroll(dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, offsetInWindow)

    override fun dispatchNestedScroll(
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        offsetInWindow: IntArray?,
    ): Boolean = nestedScrollHelper.dispatchNestedScroll(dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, offsetInWindow)

    override fun dispatchNestedPreScroll(
        dx: Int,
        dy: Int,
        consumed: IntArray?,
        offsetInWindow: IntArray?,
        type: Int,
    ): Boolean = nestedScrollHelper.dispatchNestedPreScroll(dx, dy, consumed, offsetInWindow)

    override fun dispatchNestedPreScroll(
        dx: Int,
        dy: Int,
        consumed: IntArray?,
        offsetInWindow: IntArray?,
    ): Boolean = nestedScrollHelper.dispatchNestedPreScroll(dx, dy, consumed, offsetInWindow)

    override fun dispatchNestedFling(
        velocityX: Float,
        velocityY: Float,
        consumed: Boolean,
    ): Boolean = nestedScrollHelper.dispatchNestedFling(velocityX, velocityY, consumed)

    override fun dispatchNestedPreFling(
        velocityX: Float,
        velocityY: Float,
    ): Boolean = nestedScrollHelper.dispatchNestedPreFling(velocityX, velocityY)

    override fun onOverScrolled(
        scrollX: Int,
        scrollY: Int,
        clampedX: Boolean,
        clampedY: Boolean,
    ) {
        // taking into account lastDeltaY since we are only interested whether we clamped at the top
        lastClampedTopY = clampedY && lastDeltaY <= 0

        if (!lastClampedTopY) {
            canSwipeToRefresh = false // disable because user scrolled down so we need a new gesture
        }

        if (lastClampedTopY && hasGestureFinished) {
            canSwipeToRefresh = true // only enable if at the top and gestured finished
        }

        enableSwipeRefresh(canSwipeToRefresh && clampedY && scrollY == 0 && (lastDeltaY <= 0 || nestedOffsetY == 0))
        bottomPull.onOverScrolled(clampedY, canScrollDown = canScrollVertically(1)) { bottomPullListener?.canStartPull() == true }
        super.onOverScrolled(scrollX, scrollY, clampedX, clampedY)
    }

    fun setBottomPullListener(listener: BottomPullListener) {
        bottomPullListener = listener
    }

    fun removeBottomPullListener() {
        bottomPullListener = null
    }

    fun setEnableSwipeRefreshCallback(callback: (Boolean) -> Unit) {
        enableSwipeRefreshCallback = callback
    }

    fun removeEnableSwipeRefreshCallback() {
        enableSwipeRefreshCallback = null
    }

    fun setSystemAutofillCallback(callback: () -> Unit) {
        systemAutofillCallback = callback
    }

    fun removeSystemAutofillCallback() {
        systemAutofillCallback = null
    }

    private fun enableSwipeRefresh(enable: Boolean) {
        enableSwipeRefreshCallback?.invoke(enable && contentAllowsSwipeToRefresh)
    }

    internal fun setContentAllowsSwipeToRefresh(allowed: Boolean) {
        contentAllowsSwipeToRefresh = allowed
        if (!allowed || (::browserUiLockFeature.isInitialized && browserUiLockFeature.self().isEnabled())) {
            enableSwipeRefresh(allowed)
        }
    }

    fun isDestroyed(): Boolean = isDestroyed

    @SuppressLint("RequiresFeature", "AddWebMessageListenerUsage")
    suspend fun safeAddWebMessageListener(
        jsObjectName: String,
        allowedOriginRules: Set<String>,
        listener: WebMessageListener,
    ) = runCatching {
        if (!isDestroyed) {
            if (::dispatcherProvider.isInitialized) {
                withContext(dispatcherProvider.main()) {
                    if (!isActive) return@withContext
                    WebViewCompat.addWebMessageListener(
                        this@DuckDuckGoWebView,
                        jsObjectName,
                        allowedOriginRules,
                        listener,
                    )
                }
            }
        }
    }.getOrElse { exception ->
        logcat(ERROR) { "Error adding WebMessageListener: $jsObjectName: ${exception.asLog()}" }
    }

    @SuppressLint("RequiresFeature", "RemoveWebMessageListenerUsage")
    suspend fun safeRemoveWebMessageListener(jsObjectName: String) =
        runCatching {
            if (!isDestroyed) {
                if (::dispatcherProvider.isInitialized) {
                    withContext(dispatcherProvider.main()) {
                        if (!isActive) return@withContext
                        WebViewCompat.removeWebMessageListener(
                            this@DuckDuckGoWebView,
                            jsObjectName,
                        )
                    }
                }
            }
        }.getOrElse { exception ->
            logcat(ERROR) { "Error removing WebMessageListener: $jsObjectName: ${exception.asLog()}" }
        }

    @SuppressLint("RequiresFeature", "AddDocumentStartJavaScriptUsage")
    suspend fun safeAddDocumentStartJavaScript(
        script: String,
        allowedOriginRules: Set<String>,
    ): ScriptHandler? {
        return runCatching {
            if (!isDestroyed) {
                if (::dispatcherProvider.isInitialized) {
                    return withContext(dispatcherProvider.main()) {
                        if (!isActive) return@withContext null
                        return@withContext WebViewCompat.addDocumentStartJavaScript(
                            this@DuckDuckGoWebView,
                            script,
                            allowedOriginRules,
                        )
                    }
                }
            }
            null
        }.getOrElse { e ->
            logcat(ERROR) { "Error calling addDocumentStartJavaScript: ${e.asLog()}" }
            null
        }
    }

    @SuppressLint("RequiresFeature", "PostMessageUsage")
    suspend fun safePostMessage(
        replyProxy: JavaScriptReplyProxy,
        subscriptionEvent: String,
    ) {
        runCatching {
            if (!isDestroyed) {
                if (::dispatcherProvider.isInitialized) {
                    return withContext(dispatcherProvider.main()) {
                        if (!isActive) return@withContext
                        replyProxy.postMessage(subscriptionEvent)
                    }
                }
            }
            null
        }.getOrElse { e ->
            logcat(ERROR) { "Error calling addDocumentStartJavaScript: ${e.asLog()}" }
        }
    }
}

/**
 * Zeroes the system bar and cutout insets, which the WebView exposes to pages as `env(safe-area-inset-*)`, and leaves the
 * others (such as the IME's) as they are.
 *
 * Does nothing before Android 11, where the system bar and IME insets can't be told apart.
 */
internal fun WindowInsetsCompat.withoutSystemBarInsets(): WindowInsetsCompat {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return this

    val types = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
    if (getInsets(types) == Insets.NONE) return this

    return WindowInsetsCompat.Builder(this)
        .setInsets(types, Insets.NONE)
        .setDisplayCutout(null)
        .build()
}
