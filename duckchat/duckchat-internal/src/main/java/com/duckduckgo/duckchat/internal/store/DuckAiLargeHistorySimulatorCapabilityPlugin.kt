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

package com.duckduckgo.duckchat.internal.store

import android.app.AlertDialog
import android.content.Context
import android.widget.Toast
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.browsermode.api.RegularMode
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.internal.DuckAiDevCapabilityPlugin
import com.duckduckgo.duckchat.store.impl.DuckAiMigrationPrefs
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeChatEntity
import com.duckduckgo.duckchat.store.impl.store.DuckAiBridgeChatsDao
import dev.zacsweers.metro.ContributesIntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

/**
 * Adds report-sized chats (~24K chars each) to Regular-mode native storage to reproduce large-history slowness and
 * crashes. Seeded chat IDs share one prefix, so they can be told apart from real chats.
 */
@ContributesIntoSet(AppScope::class)
class DuckAiLargeHistorySimulatorCapabilityPlugin @Inject constructor(
    @param:RegularMode private val chatsDao: DuckAiBridgeChatsDao,
    private val migrationPrefs: DuckAiMigrationPrefs,
    private val dispatchers: DispatcherProvider,
    @param:AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : DuckAiDevCapabilityPlugin {

    override fun title(): String = "Simulate large history"

    override fun subtitle(): String = "Use with Sync off or a test account"

    override fun onCapabilityClicked(activityContext: Context) {
        val appContext = activityContext.applicationContext
        appCoroutineScope.launch(dispatchers.io()) {
            if (!migrationPrefs.isMigrationDone(DuckAiMigrationPrefs.CHATS_KEY)) {
                // Seeding before the FE migrates would leave its own chats behind once migration is marked done.
                showToast(appContext, "Native storage not migrated yet: open Duck.ai once, then try again")
                return@launch
            }
            withContext(dispatchers.main()) {
                AlertDialog.Builder(activityContext)
                    .setTitle(title())
                    .setItems(OPTIONS.map { it.first }.toTypedArray()) { _, which -> onOptionSelected(appContext, OPTIONS[which].second) }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
    }

    private fun onOptionSelected(appContext: Context, chatsToAdd: Int) {
        appCoroutineScope.launch(dispatchers.io()) {
            addSeededChats(chatsToAdd)
            showToast(appContext, "Added $chatsToAdd chats to native storage")
        }
    }

    private fun addSeededChats(count: Int) {
        val now = Instant.now().toString()
        chatsDao.upsertAll(
            List(count) { index ->
                val chatId = SEEDED_CHAT_ID_PREFIX + UUID.randomUUID().toString().drop(SEEDED_CHAT_ID_PREFIX.length)
                DuckAiBridgeChatEntity.fromJson(chatId = chatId, data = seededChat(chatId, index, now).toString())
            },
        )
    }

    private suspend fun showToast(appContext: Context, message: String) {
        withContext(dispatchers.main()) {
            Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun seededChat(chatId: String, index: Int, now: String): JSONObject {
        val messages = JSONArray()
        repeat(TURNS) { turn ->
            messages.put(
                JSONObject()
                    .put("role", "user")
                    .put("createdAt", now)
                    .put("content", "Question ${turn + 1}: tell me more about part ${turn + 1}."),
            )
            messages.put(
                JSONObject()
                    .put("role", "assistant")
                    .put("createdAt", now)
                    .put("content", "Answer ${turn + 1}.")
                    .put("model", MODEL)
                    .put("status", "active")
                    .put("origin", "text")
                    .put("parts", assistantParts(turn)),
            )
        }
        return JSONObject()
            .put("chatId", chatId)
            .put("title", "Seeded chat ${index + 1} ${chatId.takeLast(4)}")
            .put("model", MODEL)
            .put("lastEdit", now)
            .put("pinned", false)
            .put("messages", messages)
    }

    private fun assistantParts(turn: Int): JSONArray {
        val parts = JSONArray()
        parts.put(JSONObject().put("type", "reasoning").put("state", "done").put("summaryText", JSONArray()))
        repeat(TEXT_PARTS_PER_REPLY) { part ->
            parts.put(JSONObject().put("type", "text").put("text", "Answer ${turn + 1}, part ${part + 1}. $FILLER"))
        }
        return parts
    }

    private companion object {
        const val SEEDED_CHAT_ID_PREFIX = "5eed5eed-"
        private val OPTIONS = listOf(
            "Add 100 chats" to 100,
            "Add 500 chats" to 500,
            "Add 1,000 chats" to 1_000,
        )
        private const val TURNS = 4
        private const val TEXT_PARTS_PER_REPLY = 4
        private const val MODEL = "gpt-5-mini"
        private val FILLER = (
            "Lorem ipsum dolor sit amet, consectetur adipiscing elit, sed do eiusmod tempor incididunt ut labore et dolore magna " +
                "aliqua. Ut enim ad minim veniam, quis nostrud exercitation ullamco laboris nisi ut aliquip ex ea commodo consequat. " +
                "Duis aute irure dolor in reprehenderit in voluptate velit esse cillum dolore eu fugiat nulla pariatur. "
            ).repeat(4)
    }
}
