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

package com.duckduckgo.subscriptions.api

/**
 * Google Play's in-app message for a subscription whose renewal payment failed.
 * Provided in ActivityScope. The message shows over the activity that injects it.
 */
interface SubscriptionFailedPaymentMessage {

    /**
     * Asks Google Play to show its payment message, when the user should see it now.
     * Does nothing otherwise, and returns without waiting for the user to act on the message.
     */
    suspend fun showInAppMessages()
}
