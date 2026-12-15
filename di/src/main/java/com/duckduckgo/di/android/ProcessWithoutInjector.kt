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
 * During a full backup or restore the system starts the app without our Application, so nothing can be injected.
 * Killing the process makes the next start a normal one, and [RelaunchActivity] replays the Activity intent from outside it.
 * The Activity is finished first, otherwise the system restarts it in a new process that is still in backup mode, in a loop.
 */
object ProcessWithoutInjector {

    @JvmStatic
    fun terminate(instance: Any?) {
        if (instance is Activity) {
            if (!instance.intent.getBooleanExtra(RelaunchActivity.EXTRA_RELAUNCHED, false)) {
                instance.startActivity(RelaunchActivity.intentFor(instance, instance.intent))
            }
            instance.finish()
        }
        Process.killProcess(Process.myPid())
    }
}
