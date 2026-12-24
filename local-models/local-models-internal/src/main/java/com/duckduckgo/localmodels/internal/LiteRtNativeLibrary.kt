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

package com.duckduckgo.localmodels.internal

import android.content.Context
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.library.loader.LibraryLoader
import dev.zacsweers.metro.ContributesBinding
import logcat.logcat
import javax.inject.Inject

interface LiteRtNativeLibrary {
    /** Loads LiteRT-LM's JNI library; false when this device can't load it. */
    fun load(): Boolean
}

@ContributesBinding(AppScope::class)
class RealLiteRtNativeLibrary @Inject constructor(
    private val context: Context,
) : LiteRtNativeLibrary {
    override fun load(): Boolean = try {
        LibraryLoader.loadLibrary(context, JNI_LIBRARY)
        true
    } catch (e: UnsatisfiedLinkError) {
        logcat { "LocalModels: litert native library failed to load ${e.message}" }
        false
    }

    private companion object {
        // Same name LiteRT-LM's own loader uses before its first JNI call.
        const val JNI_LIBRARY = "litertlm_jni"
    }
}
