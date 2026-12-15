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

package com.duckduckgo.duckchat.impl.nativeinput.footer

import android.content.Context
import android.view.View
import com.duckduckgo.common.utils.plugins.ActivePluginPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

class NativeInputFooterCoordinator @Inject constructor(
    private val plugins: ActivePluginPoint<NativeInputFooterPlugin>,
) {
    /** [footers] are the visible footers, highest priority (lowest value) first. */
    data class State(
        val footers: List<NativeInputFooter> = emptyList(),
        val blocksComposer: Boolean = false,
    ) {
        val rows: List<View> get() = footers.map { it.view }
    }

    private class Entry(
        val priority: Int,
        val category: FooterCategory?,
        val footer: NativeInputFooter,
    )

    fun state(
        context: Context,
        hostContext: StateFlow<NativeInputFooterContext>,
        host: NativeInputFooterHost,
    ): Flow<State> = flow {
        val footers = plugins.getPlugins()
            .map { plugin -> Entry(plugin.priority, plugin.category, plugin.createFooter(context, hostContext, host)) }

        if (footers.isEmpty()) {
            emit(State())
            return@flow
        }

        emitAll(
            combine(footers.map { it.footer.state }) { states ->
                val visible = applyErrorRules(states.indices.filter { states[it].visible }, states, footers)
                // A category shows only its highest priority visible footer; footers without one all show.
                val shown = (
                    visible.filter { footers[it].category == null } +
                        visible.filter { footers[it].category != null }
                            .groupBy { footers[it].category }
                            .values
                            .map { sameCategory -> sameCategory.minBy { footers[it].priority } }
                    ).sortedBy { footers[it].priority }

                State(
                    footers = shown.map { footers[it].footer },
                    blocksComposer = shown.any { states[it].blocksComposer },
                )
            },
        )
    }

    /**
     * At most one error shows. A persistent error shows alone, unless a Required footer blocks the composer, which it then waits behind.
     * A temporary error stacks under the Required footers and replaces the rest.
     */
    private fun applyErrorRules(
        visible: List<Int>,
        states: Array<NativeInputFooterState>,
        footers: List<Entry>,
    ): List<Int> {
        val errors = visible.filter { states[it].type.isError }
        val error = errors.minByOrNull { footers[it].priority } ?: return visible
        val others = visible - errors.toSet()
        return when (states[error].type) {
            FooterType.PERSISTENT_ERROR ->
                if (others.any { states[it].type == FooterType.REQUIRED && states[it].blocksComposer }) others else listOf(error)
            else -> others.filter { states[it].type == FooterType.REQUIRED } + error
        }
    }
}
