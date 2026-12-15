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

package com.duckduckgo.browser.api

/**
 * An activity that opens the app to its own destination. When this activity's start opens the app,
 * the browser skips its launch landing and doesn't add or select another tab.
 * The browser decides when the activity starts, so it skips the landing even if the activity then only brings the app forward,
 * for example through the launcher intent. The app then opens on the tab that was selected.
 * The activity must reach onStart before it finishes. If it finishes in onCreate, Android skips onStart and the browser applies the launch landing.
 */
interface SkipsLaunchLanding
