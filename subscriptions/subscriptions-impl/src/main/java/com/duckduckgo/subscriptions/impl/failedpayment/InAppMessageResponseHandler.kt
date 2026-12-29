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

package com.duckduckgo.subscriptions.impl.failedpayment

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.subscriptions.impl.SubscriptionsManager
import com.duckduckgo.subscriptions.impl.billing.InAppMessageResponse
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.logcat
import javax.inject.Inject

class InAppMessageResponseHandler @Inject constructor(
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val subscriptionsManager: SubscriptionsManager,
    private val store: FailedPaymentMessageStore,
    private val pixelSender: SubscriptionPixelSender,
) {

    fun onResponse(response: InAppMessageResponse) {
        logResponseKind(response)

        val statusUpdated = response as? InAppMessageResponse.SubscriptionStatusUpdated ?: return
        reportPaymentFixed()
        val purchaseToken = statusUpdated.purchaseToken ?: return
        appCoroutineScope.launch { subscriptionsManager.syncPurchase(purchaseToken) }
    }

    private fun reportPaymentFixed() {
        val hadPaymentProblem = store.firstSeenDay != null
        if (hadPaymentProblem) {
            pixelSender.reportPaymentFixedSuccess()
        }
    }

    private fun logResponseKind(response: InAppMessageResponse) {
        val responseKind = when (response) {
            InAppMessageResponse.NoActionNeeded -> "no action needed"
            is InAppMessageResponse.SubscriptionStatusUpdated -> "subscription status updated"
        }
        logcat(tag = "SubscriptionFailedPaymentMessage") { "Failed payment message: Google Play answered, $responseKind" }
    }
}
