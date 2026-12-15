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

package com.duckduckgo.app.anr.ndk

interface CrashpadInitializer {
    /**
     * Initialises Crashpad for this process.
     *
     * @param extraAnnotations key/value pairs embedded in every minidump
     * @param dynamicAnnotationKeys keys whose values are supplied later through [setAnnotation]
     * @param onCrash invoked on the next launch if the previous session crashed
     * @return true if Crashpad started successfully
     */
    fun initialize(
        extraAnnotations: Map<String, String>,
        dynamicAnnotationKeys: Set<String>,
        onCrash: (() -> Unit)?,
    ): Boolean

    /**
     * Sets the value of a key declared in `dynamicAnnotationKeys`. Has no effect before a successful [initialize].
     */
    fun setAnnotation(
        key: String,
        value: String,
    )
}
