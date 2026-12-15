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
 * Marks an activity that opens the app to its own destination. When its start opens the app, the browser skips the launch
 * landing and keeps the selected tab, even if the activity then only falls back to the launcher intent.
 * The activity must reach onStart before it finishes. Finishing in onCreate skips onStart, and the browser applies the landing.
 */
interface SkipsLaunchLanding
