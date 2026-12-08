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

package com.duckduckgo.adblocking.api.scriptlet

sealed interface ScriptletValidationResult {
    data object Valid : ScriptletValidationResult
    sealed interface Invalid : ScriptletValidationResult {
        data object Encoding : Invalid
        data object SignatureFormat : Invalid
        data object SignatureVerificationFailed : Invalid
    }
}

/**
 * Verifies a scriptlet file downloaded from remote config against the scriptlet signing key.
 */
interface ScriptletSignatureValidator {
    /**
     * Checks that [content] is valid UTF-8 and that [signatureBase64], a base64 DER ECDSA P-256 signature,
     * verifies over it with SHA-256.
     */
    fun validate(content: ByteArray, signatureBase64: String): ScriptletValidationResult
}
