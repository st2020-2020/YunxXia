package app.yunxia.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.yunxia.MainActivity
import app.yunxia.R
import app.yunxia.YunxiaApp
import java.util.concurrent.TimeUnit

internal const val SHOW_UPDATE = "app.yunxia.SHOW_UPDATE"
private const val CHECK = "yunxia.release.check"
private const val DOWNLOAD = "yunxia.release.download"
private const val CHANNEL = "app-updates"
private const val NOTIFICATION_ID = 41705

internal class UpdateWork(private val context: Context) {
    private val work by lazy { WorkManager.getInstance(context) }

    fun scheduleChecks(mode: UpdateMode) {
        if (mode == UpdateMode.Manual) {
            work.cancelUniqueWork(CHECK)
            dismissNotice()
            return
        }
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = PeriodicWorkRequestBuilder<ReleaseCheckWorker>(1, TimeUnit.DAYS)
            .setConstraints(constraints)
            .build()
        work.enqueueUniquePeriodicWork(CHECK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun scheduleDownload(record: UpdateRecord) {
        if (!record.autoDownload && !record.autoInstall) {
            work.cancelUniqueWork(DOWNLOAD)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .setRequiresStorageNotLow(true)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = OneTimeWorkRequestBuilder<AutomaticUpdateWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        work.enqueueUniqueWork(DOWNLOAD, ExistingWorkPolicy.KEEP, request)
    }

    fun dismissNotice() = context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)

    fun notify(record: UpdateRecord) {
        val release = record.release ?: return
        if (record.mode == UpdateMode.Manual || record.paused) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "应用更新", NotificationManager.IMPORTANCE_DEFAULT))
        val intent = Intent(context, MainActivity::class.java).setAction(SHOW_UPDATE)
        val open = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val message = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_update_notification)
            .setContentTitle("云匣 ${release.version}")
            .setContentText(if (record.ready) "已下载并校验，点按安装" else "有新版本，点按查看更新内容")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        try {
            manager.notify(NOTIFICATION_ID, message)
        } catch (_: SecurityException) {
            // The update also remains accessible in the app if notifications were revoked.
        }
    }
}

class ReleaseCheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val updates = (applicationContext as YunxiaApp).updates
        return if (updates.check(automatic = true) || runAttemptCount >= 2) Result.success() else Result.retry()
    }
}

class AutomaticUpdateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val updates = (applicationContext as YunxiaApp).updates
        if (updates.automaticUpdate()) return Result.success()
        // Being in the foreground or transferring files is not an installation failure.
        return if (updates.state.value.record.autoInstall || runAttemptCount < 3) Result.retry()
        else Result.success()
    }
}
