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
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process

/**
 * Starts an intent again once the process that was running it is gone.
 *
 * It runs in its own process so that it survives the death of the main one, and it only carries primitive extras
 * because forwarding a nested [Intent] trips the intent redirection checks.
 */
class RelaunchActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra(EXTRA_PID, -1)
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        val poll = object : Runnable {
            override fun run() {
                if (isRunning(pid) && System.currentTimeMillis() < deadline) {
                    handler.postDelayed(this, POLL_MS)
                } else {
                    startActivity(target())
                    finish()
                }
            }
        }
        poll.run()
    }

    private fun isRunning(pid: Int): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.runningAppProcesses.orEmpty().any { it.pid == pid }
    }

    private fun target(): Intent {
        return Intent()
            .setClassName(packageName, intent.getStringExtra(EXTRA_COMPONENT).orEmpty())
            .setAction(intent.getStringExtra(EXTRA_ACTION))
            .setData(intent.getStringExtra(EXTRA_DATA)?.let(Uri::parse))
            .apply { intent.getBundleExtra(EXTRA_EXTRAS)?.let { copyPrimitives(it) } }
            .putExtra(EXTRA_RELAUNCHED, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun Intent.copyPrimitives(extras: Bundle) {
        runCatching {
            extras.keySet().forEach { key ->
                @Suppress("DEPRECATION")
                when (val value = extras.get(key)) {
                    is String -> putExtra(key, value)
                    is Boolean -> putExtra(key, value)
                    is Int -> putExtra(key, value)
                    is Long -> putExtra(key, value)
                    is Float -> putExtra(key, value)
                    is Double -> putExtra(key, value)
                }
            }
        }
    }

    companion object {
        const val EXTRA_RELAUNCHED = "com.duckduckgo.di.android.RELAUNCHED"
        private const val EXTRA_PID = "pid"
        private const val EXTRA_COMPONENT = "component"
        private const val EXTRA_ACTION = "action"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_EXTRAS = "extras"
        private const val POLL_MS = 50L
        private const val TIMEOUT_MS = 3_000L

        fun intentFor(context: Context, source: Intent): Intent {
            return Intent(context, RelaunchActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_PID, Process.myPid())
                .putExtra(EXTRA_COMPONENT, source.component?.className)
                .putExtra(EXTRA_ACTION, source.action)
                .putExtra(EXTRA_DATA, source.dataString)
                .putExtra(EXTRA_EXTRAS, source.extras)
        }
    }
}
