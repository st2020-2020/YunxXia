package app.yunxia.update

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import app.yunxia.core.data.hasPendingTransfers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class TransferGuardTest {
    @Test fun onlyUnfinishedFileTransfersBlockInstallation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scheduler = WorkManager.getInstance(context)
        val update = OneTimeWorkRequestBuilder<TestWork>().setInitialDelay(1, TimeUnit.HOURS).build()
        val upload = OneTimeWorkRequestBuilder<TestWork>()
            .addTag("yunxia-transfer")
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        try {
            scheduler.enqueue(update).result.get(10, TimeUnit.SECONDS)
            assertFalse(context.hasPendingTransfers())
            scheduler.enqueue(upload).result.get(10, TimeUnit.SECONDS)
            assertTrue(context.hasPendingTransfers())
            scheduler.cancelWorkById(upload.id).result.get(10, TimeUnit.SECONDS)
            assertFalse(context.hasPendingTransfers())
        } finally {
            scheduler.cancelWorkById(upload.id).result.get(10, TimeUnit.SECONDS)
            scheduler.cancelWorkById(update.id).result.get(10, TimeUnit.SECONDS)
        }
    }

    class TestWork(context: Context, params: WorkerParameters) : Worker(context, params) {
        override fun doWork(): Result = Result.success()
    }
}
