/*
 * Copyright (c) 2023 DuckDuckGo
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

package com.duckduckgo.contentscopescripts.impl.messaging

import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.annotation.MainThread
import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.extensions.toTldPlusOne
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.contentscopescripts.api.ContentScopeJsMessageHandlersPlugin
import com.duckduckgo.contentscopescripts.impl.ContentScopeScriptsFeature
import com.duckduckgo.contentscopescripts.impl.CoreContentScopeScripts
import com.duckduckgo.contentscopescripts.impl.messaging.ContentScopeScriptsMessagingPixelName.INBOUND_QUEUE_FULL
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.js.messaging.api.JsCallbackData
import com.duckduckgo.js.messaging.api.JsErrorDetails
import com.duckduckgo.js.messaging.api.JsMessage
import com.duckduckgo.js.messaging.api.JsMessageCallback
import com.duckduckgo.js.messaging.api.JsMessageHelper
import com.duckduckgo.js.messaging.api.JsMessaging
import com.duckduckgo.js.messaging.api.JsRequestResponse
import com.duckduckgo.js.messaging.api.SubscriptionEvent
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.squareup.moshi.Moshi
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import logcat.LogPriority.ERROR
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Named

// Per feature lane. Backstop against unbounded growth, not a tuning parameter: observed depth on real pages is 0-1.
internal const val MAX_QUEUED_MESSAGES = 512

internal const val LANE_ADMISSION_TIMEOUT_MILLIS = 1_000L

@ContributesBinding(ActivityScope::class)
@Named("ContentScopeScripts")
class ContentScopeScriptsJsMessaging @Inject constructor(
    private val jsMessageHelper: JsMessageHelper,
    private val dispatcherProvider: DispatcherProvider,
    private val coreContentScopeScripts: CoreContentScopeScripts,
    private val handlers: PluginPoint<ContentScopeJsMessageHandlersPlugin>,
    private val contentScopeScriptsFeature: ContentScopeScriptsFeature,
    private val pixel: Pixel,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val currentTimeProvider: CurrentTimeProvider,
) : JsMessaging {
    private val moshi = Moshi.Builder().add(JSONObjectAdapter()).build()

    @VisibleForTesting
    internal var laneAdmissionTimeoutMillis = LANE_ADMISSION_TIMEOUT_MILLIS

    /**
     * The WebView and callback a message must be routed against, published as one object so a reader gets a consistent
     * pair rather than the WebView of one registration and the callback of the next. Queued messages carry the instance
     * they arrived under, which is what lets [handle] recognise a message belonging to a WebView that is already gone —
     * draining the queue in [register] cannot do that on its own, because the consumer may already have taken a message
     * out of it.
     */
    private class Registration(
        val webView: WebView,
        val jsMessageCallback: JsMessageCallback,
    )

    @Volatile
    private var registration: Registration? = null

    /**
     * The producer/consumer handoff for one feature's inbound messages. [process] is the producer: it runs on the WebView
     * JavaBridge thread and only enqueues. [ensureQueueConsumerRunning] starts the lane's consumer, of which there is at
     * most one, so that a handler keeps seeing its feature's messages one at a time and in the order the page sent them.
     * Order is kept within a feature only. Handlers that forward to the JsMessageCallback hand off to coroutines, which
     * never kept order across features, and native readers of a feature's state observe it rather than reacting to
     * another feature's message. So features get separate lanes, and a slow handler only holds up its own feature. The
     * consumer stops once the lane drains, which keeps it from outliving the WebView.
     *
     * Bounded because enqueueing removed the backpressure the synchronous JavaBridge call used to provide: the page's JS
     * thread no longer waits for a message to be handled, so nothing else limits how many can pile up behind a slow
     * handler.
     */
    private class Lane(
        val reportedFeature: String,
    ) {
        val queue = LinkedBlockingQueue<QueuedMessage>(MAX_QUEUED_MESSAGES)
        val consumerActive = AtomicBoolean(false)

        /**
         * Set when a message waited for a slot and was dropped. Until the consumer drains the lane, a message that finds
         * it full is dropped without waiting, so a stuck handler blocks the process-wide JavaBridge thread once per
         * episode rather than once per message, and the episode is reported once. Reset when the consumer drains, so a
         * later episode waits and is reported again.
         */
        val stuck = AtomicBoolean(false)

        /**
         * When the consumer started on its current message, kept so a drop can say whether the lane filled because the
         * consumer was stuck on one message or because messages arrived faster than they could be handled.
         */
        @Volatile
        var handlingSinceMillis: Long? = null
    }

    // Keyed by registered feature only: feature names come from the page, so anything else shares one lane rather than
    // letting the page create lanes without bound. addDebugFlag shares that lane too, whatever its feature: the callback
    // appends every feature's flag to the same list, so those messages must stay one at a time across features.
    private val lanes = ConcurrentHashMap<String, Lane>()

    private class QueuedMessage(
        val registration: Registration,
        val jsMessage: JsMessage,
    )

    /**
     * Handler lookup by feature name and method, so routing a message doesn't have to build every registered handler.
     * The plugins are a fixed multibinding and their `featureName`/`methods` are constants, so the index is built once;
     * the matched handler is still rebuilt per message because `allowedDomains` isn't constant.
     */
    private val handlersByFeatureAndMethod: Map<String, Map<String, List<ContentScopeJsMessageHandlersPlugin>>> by lazy {
        val index = mutableMapOf<String, MutableMap<String, MutableList<ContentScopeJsMessageHandlersPlugin>>>()
        handlers.getPlugins().forEach { plugin ->
            val handler = plugin.getJsMessageHandler()
            handler.methods.forEach { method ->
                index
                    .getOrPut(handler.featureName) { mutableMapOf() }
                    .getOrPut(method) { mutableListOf() }
                    .add(plugin)
            }
        }
        index
    }

    /**
     * Features with at least one domain restricted handler, so we know whether a message needs its sending document's url
     * without scanning handlers on the JavaBridge thread. Whether `allowedDomains` is empty is fixed per handler even
     * though its contents are not, so this can be cached.
     */
    private val domainRestrictedFeatures: Set<String> by lazy {
        handlersByFeatureAndMethod
            .filterValues { methods ->
                methods.values.flatten().any { it.getJsMessageHandler().allowedDomains.isNotEmpty() }
            }.keys
    }

    // Sampled when the interface is attached rather than per message: the JavaBridge thread should not be reading
    // feature state on every inbound message, and a flag change takes effect on the next WebView anyway.
    @Volatile
    private var optimizedProcessing: Boolean = false

    // Sampled at attach for the same reason as optimizedProcessing.
    @Volatile
    private var checkSenderHost: Boolean = true

    override val context: String = "contentScopeScripts"
    override val callbackName: String = coreContentScopeScripts.callbackName
    override val secret: String = coreContentScopeScripts.secret
    override val allowedDomains: List<String> = emptyList()

    private val bridge = JavascriptBridge()

    override fun process(
        message: String,
        secret: String,
    ) {
        bridge.process(message, secret)
    }

    internal inner class JavascriptBridge {
        @JavascriptInterface
        fun process(
            message: String,
            secret: String,
        ): Int {
            if (optimizedProcessing) return processOptimized(message, secret)

            processLegacy(message, secret)
            return NO_IMMEDIATE_ERROR
        }
    }

    private fun processOptimized(
        message: String,
        secret: String,
    ): Int {
        if (this.secret != secret) return NO_IMMEDIATE_ERROR
        val jsMessage = parseJsMessage(message) ?: return NO_IMMEDIATE_ERROR
        if (context != jsMessage.context) return NO_IMMEDIATE_ERROR
        val registration = this.registration ?: return NO_IMMEDIATE_ERROR

        if (jsMessage.method != ADD_DEBUG_FLAG_METHOD && jsMessage.featureName in domainRestrictedFeatures) {
            processLegacy(message, secret)
            return NO_IMMEDIATE_ERROR
        }

        val lane = laneFor(jsMessage)
        if (!admit(lane, QueuedMessage(registration, jsMessage))) {
            logcat(WARN) { "Inbound queue full, dropping ${jsMessage.featureName}.${jsMessage.method}" }
            // The JavaScript transport rejects the pending request on the bridge return, without posting a main-thread reply.
            return if (jsMessage.id == null) NO_IMMEDIATE_ERROR else QUEUE_FULL_ERROR_CODE
        }
        ensureQueueConsumerRunning(lane)
        return NO_IMMEDIATE_ERROR
    }

    private fun admit(
        lane: Lane,
        message: QueuedMessage,
    ): Boolean {
        if (lane.queue.offer(message)) return true
        if (lane.stuck.get()) return false
        val admitted =
            try {
                lane.queue.offer(message, laneAdmissionTimeoutMillis, MILLISECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
        if (!admitted && lane.stuck.compareAndSet(false, true)) {
            if (lane.queue.isEmpty()) lane.stuck.set(false)
            reportDrop(lane)
        }
        return admitted
    }

    private fun laneFor(jsMessage: JsMessage): Lane {
        val key =
            when {
                jsMessage.method == ADD_DEBUG_FLAG_METHOD -> SHARED_LANE
                jsMessage.featureName in handlersByFeatureAndMethod -> jsMessage.featureName
                else -> SHARED_LANE
            }
        return lanes.computeIfAbsent(key) { Lane(toReportedFeature(it)) }
    }

    /**
     * Reported so the kill-switch decision doesn't depend on a logcat nobody is reading on a release build: a drop is
     * something the synchronous JavaBridge call could not do.
     */
    private fun reportDrop(lane: Lane) {
        val handlingSince = lane.handlingSinceMillis
        val handlingTime = handlingSince?.let { handlingTimeBucket(currentTimeProvider.elapsedRealtime() - it) }
        val parameters =
            mapOf(
                PARAM_FEATURE to lane.reportedFeature,
                PARAM_HANDLING_STAGE to (handlingSince?.let { HANDLER } ?: NONE),
                PARAM_HANDLING_TIME to (handlingTime ?: NONE),
            )
        pixel.fire(INBOUND_QUEUE_FULL, parameters = parameters, type = Daily())
    }

    // Feature names come from the page, so anything outside the set registered in the pixel definition is collapsed.
    private fun toReportedFeature(featureName: String): String = if (featureName in REPORTED_FEATURES) featureName else OTHER

    private fun handlingTimeBucket(millis: Long): String =
        when {
            millis < 1_000 -> "under_1s"
            millis < 10_000 -> "1s_to_10s"
            millis < 60_000 -> "10s_to_60s"
            else -> "over_60s"
        }

    private fun parseJsMessage(message: String): JsMessage? =
        runCatching {
            val json = JSONObject(message)
            val featureName = json.optString("featureName")
            val method = json.optString("method")
            when {
                featureName.isEmpty() || method.isEmpty() -> null
                else ->
                    JsMessage(
                        context = json.optString("context"),
                        featureName = featureName,
                        method = method,
                        params = json.optJSONObject("params") ?: JSONObject(),
                        id = if (json.isNull("id")) null else json.optString("id").takeUnless { it.isEmpty() },
                    )
            }
        }.onFailure { logcat(ERROR) { "Exception is ${it.asLog()}" } }
            .getOrNull()

    private fun ensureQueueConsumerRunning(lane: Lane) {
        if (!lane.consumerActive.compareAndSet(false, true)) return
        appCoroutineScope.launch(dispatcherProvider.io()) {
            while (true) {
                try {
                    while (true) {
                        ensureActive()
                        val queued = lane.queue.poll()
                        if (queued == null) {
                            lane.stuck.set(false)
                            break
                        }
                        lane.handlingSinceMillis = currentTimeProvider.elapsedRealtime()
                        try {
                            handle(queued)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            logcat(ERROR) { "Exception is ${e.asLog()}" }
                        } finally {
                            lane.handlingSinceMillis = null
                        }
                    }
                } finally {
                    lane.consumerActive.set(false)
                }
                if (lane.queue.isEmpty()) return@launch
                if (!lane.consumerActive.compareAndSet(false, true)) return@launch
            }
        }
    }

    private fun handle(queued: QueuedMessage) {
        if (queued.registration !== this.registration) return
        val jsMessage = queued.jsMessage
        val webView = queued.registration.webView
        val jsMessageCallback = queued.registration.jsMessageCallback

        if (jsMessage.featureName == "webEvents" && jsMessage.method == "webEvent") {
            val nativeData = JSONObject()
            nativeData.put("webViewId", System.identityHashCode(webView).toString())
            jsMessage.params.put("nativeData", nativeData)
        }
        if (jsMessage.method == ADD_DEBUG_FLAG_METHOD) {
            // If method is addDebugFlag, we want to handle it for all features
            jsMessageCallback.process(
                featureName = jsMessage.featureName,
                method = jsMessage.method,
                id = jsMessage.id,
                data = jsMessage.params,
            )
            return
        }

        val handler =
            handlersByFeatureAndMethod[jsMessage.featureName]
                ?.get(jsMessage.method)
                ?.firstNotNullOfOrNull { plugin ->
                    plugin.getJsMessageHandler().takeIf { it.allowedDomains.isEmpty() }
                }

        if (handler == null) {
            jsMessage.id?.let { id -> sendMethodNotFoundError(jsMessage, id, webView) }
            return
        }
        handler.process(jsMessage, this, jsMessageCallback)
    }

    // Every message takes this path when optimizeContentScopeMessaging is disabled, and domain restricted features take it
    // when it is enabled.
    private fun processLegacy(
        message: String,
        secret: String,
    ) {
        try {
            val registration = this.registration ?: return
            val webView = registration.webView
            val jsMessageCallback = registration.jsMessageCallback
            val adapter = moshi.adapter(JsMessage::class.java)
            val jsMessage = adapter.fromJson(message)
            val domain =
                runBlocking(dispatcherProvider.main()) {
                    if (checkSenderHost && jsMessage != null && jsMessage.featureName in domainRestrictedFeatures) {
                        webView.senderHost()
                    } else {
                        webView.url?.toUri()?.host
                    }
                }
            jsMessage?.let {
                if (this.secret == secret && context == jsMessage.context && isUrlAllowed(allowedDomains, domain)) {
                    if (jsMessage.featureName == "webEvents" && jsMessage.method == "webEvent") {
                        val nativeData = JSONObject()
                        nativeData.put("webViewId", System.identityHashCode(webView).toString())
                        jsMessage.params.put("nativeData", nativeData)
                    }
                    if (jsMessage.method == "addDebugFlag") {
                        // If method is addDebugFlag, we want to handle it for all features
                        jsMessageCallback.process(
                            featureName = jsMessage.featureName,
                            method = jsMessage.method,
                            id = jsMessage.id,
                            data = jsMessage.params,
                        )
                    } else {
                        handlers
                            .getPlugins()
                            .map { it.getJsMessageHandler() }
                            .firstOrNull {
                                it.methods.contains(jsMessage.method) && it.featureName == jsMessage.featureName &&
                                    isUrlAllowed(it.allowedDomains, domain)
                            }?.process(jsMessage, this, jsMessageCallback) ?: run {
                            jsMessage.id?.let { id -> sendMethodNotFoundError(jsMessage, id, webView) }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            logcat(ERROR) { "Exception is ${e.asLog()}" }
        }
    }

    override fun register(
        webView: WebView,
        jsMessageCallback: JsMessageCallback?,
    ) {
        if (jsMessageCallback == null) throw Exception("Callback cannot be null")
        this.registration = Registration(webView, jsMessageCallback)
        drainQueue()
        this.optimizedProcessing = contentScopeScriptsFeature.optimizeContentScopeMessaging().isEnabled()
        this.checkSenderHost = contentScopeScriptsFeature.bridgeOriginCheck().isEnabled()
        webView.addJavascriptInterface(bridge, coreContentScopeScripts.javascriptInterface)

        appCoroutineScope.launch(dispatcherProvider.io()) { domainRestrictedFeatures }
    }

    private fun drainQueue() {
        lanes.values.forEach { lane ->
            lane.queue.clear()
            lane.stuck.set(false)
        }
    }

    override fun sendSubscriptionEvent(subscriptionEventData: SubscriptionEventData) {
        val subscriptionEvent =
            SubscriptionEvent(
                context,
                subscriptionEventData.featureName,
                subscriptionEventData.subscriptionName,
                subscriptionEventData.params,
            )
        registration?.webView?.let {
            jsMessageHelper.sendSubscriptionEvent(subscriptionEvent, callbackName, secret, it)
        }
    }

    override fun onResponse(response: JsCallbackData) {
        val jsResponse =
            JsRequestResponse.Success(
                context = context,
                featureName = response.featureName,
                method = response.method,
                id = response.id,
                result = response.params,
            )
        registration?.webView?.let {
            jsMessageHelper.sendJsResponse(jsResponse, callbackName, secret, it)
        }
    }

    private fun isUrlAllowed(
        allowedDomains: List<String>,
        url: String?,
    ): Boolean {
        if (allowedDomains.isEmpty()) return true
        val host = url ?: return false
        val eTld = host.toTldPlusOne()
        return allowedDomains.contains(host) || (eTld != null && allowedDomains.contains(eTld))
    }

    /**
     * The host of the document sending messages, or null when the WebView can't tell. While a navigation is pending,
     * [WebView.getUrl] can already report its destination even though the previous document is still running and still
     * sending messages; the committed back/forward entry keeps naming that previous document until the navigation
     * commits. Only a host both agree on is the sender's.
     */
    @MainThread
    private fun WebView.senderHost(): String? {
        val host = url?.toUri()?.host ?: return null
        val committedHost = copyBackForwardList().currentItem?.url?.toUri()?.host
        return host.takeIf { it == committedHost }
    }

    private fun sendMethodNotFoundError(
        jsMessage: JsMessage,
        id: String,
        webView: WebView,
    ) {
        jsMessageHelper.sendJsResponse(
            JsRequestResponse.Error(
                context = context,
                featureName = jsMessage.featureName,
                method = jsMessage.method,
                id = id,
                error = JsErrorDetails(
                    code = METHOD_NOT_FOUND_ERROR_CODE,
                    message = METHOD_NOT_FOUND_ERROR_MESSAGE,
                ),
            ),
            callbackName,
            secret,
            webView,
        )
    }

    companion object {
        private const val METHOD_NOT_FOUND_ERROR_CODE = -32601
        private const val METHOD_NOT_FOUND_ERROR_MESSAGE = "Method not found"

        private const val NO_IMMEDIATE_ERROR = 0
        internal const val QUEUE_FULL_ERROR_CODE = -32000

        private const val SHARED_LANE = ""
        private const val ADD_DEBUG_FLAG_METHOD = "addDebugFlag"

        private const val PARAM_FEATURE = "feature"
        private const val PARAM_HANDLING_STAGE = "handling_stage"
        private const val PARAM_HANDLING_TIME = "handling_time"
        private const val NONE = "none"
        private const val HANDLER = "handler"
        private const val OTHER = "other"

        // Must match the feature enum of m_content_scope_scripts_inbound_queue_full.
        private val REPORTED_FEATURES =
            setOf(
                "aiChat",
                "breakageReporting",
                "browserUiLock",
                "duckAiNativeStorage",
                "duckPlayer",
                "internalFeedback",
                "pageContext",
                "serp",
                "serpSettings",
                "subscriptions",
                "webCompat",
                "webEvents",
            )
    }
}
