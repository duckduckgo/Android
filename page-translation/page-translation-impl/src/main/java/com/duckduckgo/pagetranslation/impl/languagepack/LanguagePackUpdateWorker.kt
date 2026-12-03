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

package com.duckduckgo.pagetranslation.impl.languagepack

import android.content.Context
import android.net.ConnectivityManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.duckduckgo.codegen.annotations.ContributesWorker
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pagetranslation.impl.PageTranslationFeature
import com.duckduckgo.pagetranslation.impl.engine.TranslationEngine
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackDownloadWorker.Companion.PAIR_KEY
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackFetcher.FetchResult.SUCCESS
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.asLog
import logcat.logcat
import java.io.File
import javax.inject.Inject

@ContributesWorker(AppScope::class)
internal class LanguagePackUpdateWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    @Inject
    lateinit var feature: PageTranslationFeature

    @Inject
    lateinit var store: ModelsManifestStore

    @Inject
    lateinit var fetcher: Lazy<LanguagePackFetcher>

    @Inject
    lateinit var installer: Lazy<LanguagePackInstaller>

    @Inject
    lateinit var engine: Lazy<TranslationEngine>

    @Inject
    lateinit var directories: LanguagePackDirectories

    @Inject
    lateinit var dispatchers: DispatcherProvider

    override suspend fun doWork(): Result = withContext(dispatchers.io()) {
        val pair = inputData.getString(PAIR_KEY)?.let(LanguagePair::fromKey) ?: return@withContext Result.success()

        val isDone = try {
            update(pair)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(ERROR) { "Page translation language pack update failed: ${e.asLog()}" }
            false
        }

        // a failed work fails every operation queued after it in the pair's chain, so an update that keeps failing gives up instead
        when {
            isDone || runAttemptCount + 1 >= MAX_ATTEMPTS -> Result.success()
            else -> Result.retry()
        }
    }

    /** Returns false when the update should be tried again. */
    private suspend fun update(pair: LanguagePair): Boolean {
        val packDirectory = directories.getPackDirectory(pair)
        val replacedDirectory = directories.getReplacedDirectory(pair)
        // a process killed mid-swap leaves the replaced pack, before or after the new one moved into place
        if (replacedDirectory.exists()) {
            if (packDirectory.exists()) replacedDirectory.deleteRecursively() else replacedDirectory.renameTo(packDirectory)
        }

        if (!feature.self().isEnabled() || !feature.translation().isEnabled()) return true

        // a pack deleted or removed after the update was queued must stay uninstalled
        if (!packDirectory.exists()) return true

        // the next manifest fetch queues the update again
        if (isNetworkMetered()) return true

        val manifest = store.readManifest() ?: return true
        val model = manifest.getModel(pair) ?: return true
        if (installer.value.getInstalledVersion(packDirectory) == model.version) return true

        val stagingDirectory = directories.getStagingDirectory(pair)
        if (fetcher.value.fetch(manifest.baseUrl, model, stagingDirectory) {} != SUCCESS) return false

        return installer.value.install(pair, model, stagingDirectory) {
            engine.value.replacePack(pair) { swap(stagingDirectory, packDirectory, replacedDirectory) }
        }
    }

    private fun isNetworkMetered(): Boolean = applicationContext.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    private fun swap(stagingDirectory: File, packDirectory: File, replacedDirectory: File): Boolean {
        replacedDirectory.deleteRecursively()
        if (!packDirectory.renameTo(replacedDirectory)) return false
        if (!stagingDirectory.renameTo(packDirectory)) {
            replacedDirectory.renameTo(packDirectory)
            return false
        }

        replacedDirectory.deleteRecursively()
        return true
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
