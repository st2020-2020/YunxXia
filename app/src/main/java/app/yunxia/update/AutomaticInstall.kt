package app.yunxia.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.os.Build
import androidx.annotation.RequiresApi
import app.yunxia.YunxiaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Only for an explicitly opted-in self-update. The OS may still require confirmation.
 * Keep the app package pinned and check eligibility again after staging the bytes.
 */
@RequiresApi(31)
internal suspend fun installWhileIdle(
    context: Context,
    file: File,
    record: UpdateRecord,
    canCommit: suspend () -> Boolean,
): Boolean = withContext(Dispatchers.IO) {
    val installer = context.packageManager.packageInstaller
    val params = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(context.packageName)
        setSize(file.length())
        setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
    }
    val id = installer.createSession(params)
    var committed = false
    try {
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0L, file.length()).use { stream ->
                val hash = file.inputStream().use { copyAndHash(it, stream, checkNotNull(record.release).size) }
                if (hash != record.verifiedHash) throw UpdateFailure("安装包已失效，请重新下载")
                session.fsync(stream)
            }
            if (!canCommit()) return@withContext false
            ensureActive()
            val callback = Intent(context, UpdateInstallReceiver::class.java)
                .putExtra("version", record.release?.version)
            // PackageInstaller supplies the status extras. This is an explicit, private receiver.
            val result = PendingIntent.getBroadcast(context, id, callback, PendingIntent.FLAG_MUTABLE)
            session.commit(result.intentSender)
            committed = true
        }
        true
    } finally {
        if (!committed) installer.discard(id)
    }
}

private fun PackageInstaller.discard(id: Int) {
    try {
        abandonSession(id)
    } catch (_: SecurityException) {
        // A terminal callback can race with system cleanup of the same session.
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_SUCCESS) return
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Never open an activity over another app. Manual installation uses a fresh system prompt.
            val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
            if (id >= 0) context.packageManager.packageInstaller.discard(id)
        }
        val updates = (context.applicationContext as YunxiaApp).updates
        updates.requireConfirmation(intent.getStringExtra("version"))
    }
}
