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

package com.duckduckgo.autofill.api

/**
 * The id of the device authentication scope that guards saved passwords. A feature that lists this scope as trusted
 * lets a recent verification in Passwords open the feature without a new prompt.
 */
const val PASSWORDS_AUTH_SCOPE_ID = "passwords"

/**
 * The id of the device authentication scope that guards autofilling saved passwords in the browser's tabs. A feature
 * that lists this scope as trusted lets a recent verification for autofill open the feature without a new prompt.
 */
const val IN_APP_AUTOFILL_AUTH_SCOPE_ID = "in-app-autofill"
