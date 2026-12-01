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

package com.duckduckgo.pagetranslation.impl.session

/**
 * What the translation session of a tab is doing. A failed translation is [Idle] again.
 */
sealed interface SessionState {
    /**
     * Nothing is running and the page is shown in its original language.
     */
    data object Idle : SessionState

    /**
     * The language pack for the pair is being downloaded, so translating cannot start yet. [progress] is how much of the progress
     * bar is filled: the download fills it up to 0.8.
     */
    data class Downloading(val progress: Float) : SessionState

    /**
     * The page content is being translated. [progress] is how much of the progress bar is filled, from 0 to 1, with a download
     * that came first counted in.
     */
    data class Translating(val progress: Float) : SessionState

    /**
     * The page is shown translated. Translating has finished, or stopped after part of the page was written, so some of it
     * can still be in its original language.
     */
    data object Translated : SessionState
}
