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

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.subscriptions.api.SubscriptionFailedPaymentMessage
import com.duckduckgo.subscriptions.impl.billing.InAppMessageResponse
import com.duckduckgo.subscriptions.impl.billing.PlayBillingManager
import com.duckduckgo.subscriptions.impl.billing.ShowInAppMessagesResult
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageEligibilityResult.Eligible
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageEligibilityResult.Failure
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import logcat.logcat
import javax.inject.Inject

@ContributesBinding(ActivityScope::class)
class RealSubscriptionFailedPaymentMessage @Inject constructor(
    private val activity: AppCompatActivity,
    private val eligibility: FailedPaymentMessageEligibility,
    private val playBillingManager: PlayBillingManager,
    private val dispatcherProvider: DispatcherProvider,
) : SubscriptionFailedPaymentMessage {

    override suspend fun showInAppMessages() {
        when (val result = eligibility.checkEligibility()) {
            is Eligible -> {
                awaitContentAttachedToWindow()
                requestAndRecord(result)
            }
            is Failure -> logcat { "Failed payment message: not requested, $result" }
        }
    }

    private suspend fun awaitContentAttachedToWindow() = withContext(dispatcherProvider.main()) {
        val content = activity.findViewById<View>(android.R.id.content)
        content.awaitAttachedToWindow()
    }

    private suspend fun requestAndRecord(eligible: Eligible) {
        val result = playBillingManager.showInAppMessages(activity = activity, onResponse = ::logResponse)
        if (result is ShowInAppMessagesResult.Requested) {
            withContext(NonCancellable) { eligibility.recordRequest(eligible) }
        }
    }
}

private fun logResponse(response: InAppMessageResponse) {
    val responseKind = when (response) {
        InAppMessageResponse.NoActionNeeded -> "no action needed"
        is InAppMessageResponse.SubscriptionStatusUpdated -> "subscription status updated"
    }
    logcat(tag = "SubscriptionFailedPaymentMessage") { "Failed payment message: Google Play answered, $responseKind" }
}

private suspend fun View.awaitAttachedToWindow() {
    if (isAttachedToWindow) return

    val attached = CompletableDeferred<Unit>()
    val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            attached.complete(Unit)
        }

        override fun onViewDetachedFromWindow(v: View) = Unit
    }
    addOnAttachStateChangeListener(attachListener)
    try {
        attached.await()
    } finally {
        removeOnAttachStateChangeListener(attachListener)
    }
}
