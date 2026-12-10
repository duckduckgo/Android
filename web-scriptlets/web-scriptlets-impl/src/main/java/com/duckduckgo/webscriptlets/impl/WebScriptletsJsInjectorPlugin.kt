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

package com.duckduckgo.webscriptlets.impl

import android.webkit.WebView
import androidx.annotation.UiThread
import androidx.core.net.toUri
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.browser.api.JsInjectorPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import logcat.logcat
import javax.inject.Inject

/**
 * Injects the web scriptlets bundle into the top frame of pages that at least one config rule applies to.
 * The bundle runs every rule that applies to the page, so it gets all the rules.
 */
@SingleIn(AppScope::class)
@ContributesIntoSet(AppScope::class)
class WebScriptletsJsInjectorPlugin @Inject constructor(
    private val feature: WebScriptletsFeature,
    repository: WebScriptletsRepository,
    configProvider: WebScriptletsConfigProvider,
    @AppCoroutineScope appScope: CoroutineScope,
) : JsInjectorPlugin {

    private val injection: StateFlow<WebScriptletsInjection?> = combine(
        repository.mainScriptletFlow(),
        configProvider.settings.map { it?.rules.orEmpty() }.distinctUntilChanged(),
    ) { script, rules ->
        script?.let { WebScriptletsInjection(rules = rules, script = wrapScript(it, rules)) }
    }.stateIn(appScope, SharingStarted.Eagerly, initialValue = null)

    @UiThread
    override fun onPageStarted(
        webView: WebView,
        url: String?,
        isDesktopMode: Boolean?,
        activeExperiments: List<Toggle>,
    ) {
        if (!feature.self().isEnabled()) return
        val injection = injection.value ?: return
        val host = url?.toUri()?.host ?: return
        if (injection.rules.none { it.appliesTo(host) }) return

        logcat { "WebScriptlets: injecting" }
        webView.evaluateJavascript(injection.script, null)
    }

    override fun onPageFinished(webView: WebView, url: String?, site: Site?) = Unit

    private data class WebScriptletsInjection(
        val rules: List<WebScriptletRule>,
        val script: String,
    )
}

private val rulesAdapter: JsonAdapter<List<WebScriptletRule>> by lazy {
    Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Types.newParameterizedType(List::class.java, WebScriptletRule::class.java))
}

/**
 * Wraps the verified bundle so it receives [rules] as its `rules` parameter.
 */
internal fun wrapScript(script: String, rules: List<WebScriptletRule>): String =
    "(function (rules) {\n$script\n})(${rulesAdapter.toJson(rules)});"
