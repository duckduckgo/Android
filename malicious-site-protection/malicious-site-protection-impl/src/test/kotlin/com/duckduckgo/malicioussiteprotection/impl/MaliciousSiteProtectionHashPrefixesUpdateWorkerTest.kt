package com.duckduckgo.malicioussiteprotection.impl

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Data
import androidx.work.ListenableWorker.Result.retry
import androidx.work.ListenableWorker.Result.success
import androidx.work.testing.TestListenableWorkerBuilder
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.MALWARE
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.PHISHING
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.SCAM
import com.duckduckgo.malicioussiteprotection.impl.MaliciousSiteProtectionRCFeature.UpdateSettings
import com.duckduckgo.malicioussiteprotection.impl.data.MaliciousSiteRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class MaliciousSiteProtectionHashPrefixesUpdateWorkerTest {

    @get:Rule
    var coroutineRule = CoroutineTestRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val maliciousSiteRepository: MaliciousSiteRepository = mock()
    private val dispatcherProvider = coroutineRule.testDispatcherProvider
    private val maliciousSiteProtectionFeature: MaliciousSiteProtectionRCFeature = mock()
    private val worker = TestListenableWorkerBuilder<MaliciousSiteProtectionHashPrefixesUpdateWorker>(context = context)
        .setInputData(
            Data.Builder()
                .putStringArray("type", arrayOf(PHISHING.name, MALWARE.name))
                .build(),
        ).build()

    private val scamWorker = TestListenableWorkerBuilder<MaliciousSiteProtectionHashPrefixesUpdateWorker>(context = context)
        .setInputData(
            Data.Builder()
                .putStringArray("type", arrayOf(SCAM.name))
                .build(),
        ).build()

    @Before
    fun setup() {
        worker.maliciousSiteRepository = maliciousSiteRepository
        scamWorker.maliciousSiteRepository = maliciousSiteRepository
        worker.dispatcherProvider = dispatcherProvider
        scamWorker.dispatcherProvider = dispatcherProvider
        worker.maliciousSiteProtectionFeature = maliciousSiteProtectionFeature
        scamWorker.maliciousSiteProtectionFeature = maliciousSiteProtectionFeature
        whenever(maliciousSiteProtectionFeature.readUpdateSettings()).thenReturn(UpdateSettings(true, 720, 20))
    }

    @Test
    fun doWork_skipsUpdatesWhenDisabled() = runTest {
        whenever(maliciousSiteProtectionFeature.readUpdateSettings()).thenReturn(null)

        val result = worker.doWork()

        verify(maliciousSiteRepository, never()).loadHashPrefixes(any())
        assertEquals(success(), result)
    }

    @Test
    fun doWork_returnsSuccessWhenLoadHashPrefixesSucceeds() = runTest {
        val result = worker.doWork()

        assertEquals(success(), result)
        verify(maliciousSiteRepository).loadHashPrefixes(PHISHING, MALWARE)
    }

    @Test
    fun doWork_returnsRetryWhenLoadHashPrefixesFails() = runTest {
        whenever(maliciousSiteRepository.loadHashPrefixes(PHISHING, MALWARE)).thenReturn(Result.failure(Exception()))

        val result = worker.doWork()

        assertEquals(retry(), result)
    }

    @Test
    fun doWork_returnsSuccessWhenLoadHashPrefixesWithScamAndRCFlagDisabled() = runTest {
        whenever(maliciousSiteProtectionFeature.readUpdateSettings()).thenReturn(UpdateSettings(false, 720, 20))

        val result = scamWorker.doWork()

        assertEquals(success(), result)
        verify(maliciousSiteRepository, never()).loadHashPrefixes(SCAM)
    }

    @Test
    fun doWork_updatesScamWhenStoredSettingsEnableItBeforeInMemoryFlagsLoad() = runTest {
        assertEquals(success(), scamWorker.doWork())
        verify(maliciousSiteRepository).loadHashPrefixes(SCAM)
    }
}
