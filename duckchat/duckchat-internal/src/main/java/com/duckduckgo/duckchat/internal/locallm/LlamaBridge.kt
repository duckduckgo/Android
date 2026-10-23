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

package com.duckduckgo.duckchat.internal.locallm

/** Called from native code on the generating thread. */
interface GenerationCallback {
    fun onPromptProcessed(promptTokens: Int, reusedTokens: Int)

    /** @return false to stop generating */
    fun onToken(piece: String): Boolean
}

object LlamaBridge {
    init {
        System.loadLibrary("local-llm")
    }

    /** @return a native handle, or 0 if the model or context could not be created */
    external fun nativeLoad(modelPath: String, contextSize: Int): Long

    /** Generates the next assistant turn for a conversation given as parallel [roles] and [contents]. */
    external fun nativeChat(
        handle: Long,
        roles: Array<String>,
        contents: Array<String>,
        maxNewTokens: Int,
        callback: GenerationCallback,
    ): String

    /** Loads the vision projector (an mmproj GGUF) for the loaded model; @return false if it could not be loaded */
    external fun nativeLoadVision(handle: Long, projectorPath: String): Boolean

    /** Like [nativeChat], but the last message carries [image] (JPEG/PNG bytes) at its media marker. */
    external fun nativeChatWithImage(
        handle: Long,
        roles: Array<String>,
        contents: Array<String>,
        image: ByteArray,
        maxNewTokens: Int,
        callback: GenerationCallback,
    ): String

    /** Labels each item separately under [grammar]; reports "n: label" per item through [callback]. */
    external fun nativeClassify(
        handle: Long,
        instruction: String,
        items: Array<String>,
        grammar: String,
        callback: GenerationCallback,
    ): String

    external fun nativeFree(handle: Long)
}
