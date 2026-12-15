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

package com.duckduckgo.di.android

import android.app.Activity
import android.os.Process

/**
 * Handles an injection request in a process whose Application does not implement [HasInjector].
 *
 * The system starts the app this way while it runs a full backup or restore, and nothing can be injected there.
 * The process is killed so that the next start is a normal one. An Activity first hands its intent to
 * [RelaunchActivity], which runs in another process and starts it again once this one is gone.
 */
object ProcessWithoutInjector {

    @JvmStatic
    fun terminate(instance: Any?) {
        if (instance is Activity && !instance.intent.getBooleanExtra(RelaunchActivity.EXTRA_RELAUNCHED, false)) {
            instance.startActivity(RelaunchActivity.intentFor(instance, instance.intent))
        }
        Process.killProcess(Process.myPid())
    }
}
