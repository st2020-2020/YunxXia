package app.yunxia.update

import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import app.yunxia.core.data.hasPendingTransfers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** One queue for manual requests, startup and WorkManager. Only completed files survive a restart. */
internal class AppUpdates(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val operations = Mutex()
    private val github by lazy { GitHub() }
    private val files = UpdatePackage(app)
    private val work = UpdateWork(app)
    private val preferences = app.getSharedPreferences("app_updates", 0)
    private val current = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
    private val restored = preferences.getString("state", null)?.let {
        runCatching { Json.decodeFromString<UpdateRecord>(it) }.getOrNull()
    } ?: UpdateRecord(current)
    private val mutable = MutableStateFlow(UpdateState(restored.restored(current, files.apk.isFile)))
    val state = mutable.asStateFlow()
    val hint = state.map { it.hint }.distinctUntilChanged()
    val announcement = state.map {
        val r = it.record
        r.release?.version?.takeIf { r.mode != UpdateMode.Manual && !r.announced && !r.paused }
    }.distinctUntilChanged()

    private val record get() = mutable.value.record
    private val foreground get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    private var downloadJob: Job? = null
    private var lastStartup = 0L

    init {
        if (restored.current != current) work.dismissNotice()
        scope.launch {
            operations.withLock {
                if (!record.ready) withContext(Dispatchers.IO) { files.clear() }
            }
        }
    }

    private fun save(value: UpdateRecord) {
        preferences.edit { putString("state", Json.encodeToString(value)) }
        mutable.update { it.copy(record = value) }
    }

    fun onOpen() {
        if (record.mode == UpdateMode.Install && !app.packageManager.canRequestPackageInstalls()) {
            // Honor system revocation. Re-enabling installation always requires another explicit choice.
            setMode(UpdateMode.Download)
        }
        val now = System.currentTimeMillis()
        if (now - lastStartup in 0 until TimeUnit.HOURS.toMillis(1)) return
        lastStartup = now
        work.scheduleChecks(record.mode)
        work.scheduleDownload(record)
        if (record.due(now)) scope.launch { check(automatic = true) }
    }

    fun setMode(mode: UpdateMode) {
        if (record.mode == mode) return
        message(null)
        save(record.copy(mode = mode, paused = false, attemptedInstall = false))
        work.scheduleChecks(mode)
        work.scheduleDownload(record)
    }

    fun seen() {
        if (record.release != null && !record.announced) save(record.copy(announced = true))
        work.dismissNotice()
    }

    fun message(text: String?) {
        mutable.update { it.copy(error = text) }
    }

    fun refresh() {
        if (!mutable.value.busy) scope.launch { check(automatic = false) }
    }

    suspend fun check(automatic: Boolean): Boolean = withContext(Dispatchers.Main.immediate) {
        operations.withLock {
            if (automatic && !record.due(System.currentTimeMillis())) return@withLock true
            runOperation(UpdatePhase.Checking, quiet = automatic) {
                val release = withContext(Dispatchers.IO) { github.latest(current) }
                if (automatic && record.mode == UpdateMode.Manual) return@runOperation
                val changed = release?.sameFile(record.release) != true
                if (changed) {
                    withContext(Dispatchers.IO) { files.clear() }
                    work.dismissNotice()
                }
                val result = record.checked(release, System.currentTimeMillis())
                save(if (automatic) result else result.copy(announced = true))
                if (automatic && changed && !foreground) work.notify(record)
                work.scheduleDownload(record)
            }
        }
    }

    fun download() {
        if (mutable.value.busy) return
        scope.launch { operations.withLock { downloadLocked(automatic = false) } }
    }

    fun cancelDownload() {
        if (record.release == null || record.ready) return
        save(record.copy(paused = true))
        work.scheduleDownload(record)
        downloadJob?.cancel()
    }

    private suspend fun downloadLocked(automatic: Boolean): Boolean {
        val release = record.release ?: return true
        if (record.ready || (automatic && !record.autoDownload)) return true
        if (!automatic) save(record.copy(paused = false))
        downloadJob = currentCoroutineContext().job
        return try {
            runOperation(UpdatePhase.Downloading) {
                val target = withContext(Dispatchers.IO) { files.stagingFile(release.size) }
                val hash = withContext(Dispatchers.IO) {
                    github.download(release, target) { bytes -> mutable.update { it.copy(received = bytes) } }
                }
                mutable.update { it.copy(phase = UpdatePhase.Verifying) }
                withContext(Dispatchers.IO) { files.publish(release) }
                save(record.copy(verifiedHash = hash))
                if (!foreground && !record.autoInstall) work.notify(record)
                if (!automatic && record.autoInstall) work.scheduleDownload(record)
            }
        } finally {
            downloadJob = null
            if (!record.ready) withContext(NonCancellable + Dispatchers.IO) { files.clear() }
        }
    }

    suspend fun automaticUpdate(): Boolean = withContext(Dispatchers.Main.immediate) {
        operations.withLock {
            if (!downloadLocked(automatic = true)) return@withLock record.paused
            if (!record.autoInstall) return@withLock true
            if (Build.VERSION.SDK_INT < 31 || !app.packageManager.canRequestPackageInstalls()) {
                requireConfirmation(record.release?.version)
                return@withLock true
            }
            if (!canInstall()) return@withLock false
            var committed = false
            val ok = runOperation(UpdatePhase.Installing) {
                verify()
                val snapshot = record
                committed = installWhileIdle(app, files.apk, snapshot) {
                    withContext(Dispatchers.Main.immediate) { canInstall() }
                }
                if (committed) save(record.copy(attemptedInstall = true))
            }
            if (!ok) requireConfirmation(record.release?.version)
            !ok || committed
        }
    }

    private suspend fun canInstall(): Boolean =
        !app.hasPendingTransfers() && !foreground && record.autoInstall && app.packageManager.canRequestPackageInstalls()

    fun requireConfirmation(version: String?) {
        if (version == null || record.release?.version != version || !record.ready) return
        save(record.copy(attemptedInstall = true))
        work.notify(record)
    }

    /** Called from the visible update screen, never by a notification or an exported intent. */
    suspend fun install(open: (Intent) -> Unit) {
        operations.withLock {
            if (!record.ready) return@withLock
            runOperation(UpdatePhase.Verifying) {
                verify()
                if (app.hasPendingTransfers()) throw UpdateFailure("请先完成或暂停文件传输，再安装更新")
                save(record.copy(attemptedInstall = true))
                open(files.installIntent())
            }
        }
    }

    private suspend fun verify() {
        val snapshot = record
        try {
            withContext(Dispatchers.IO) { files.verify(snapshot) }
        } catch (e: IOException) {
            save(record.copy(verifiedHash = null, paused = true))
            withContext(Dispatchers.IO) { files.clear() }
            throw e
        }
    }

    private suspend fun runOperation(
        phase: UpdatePhase,
        quiet: Boolean = false,
        block: suspend () -> Unit,
    ): Boolean {
        mutable.update { it.copy(phase = phase, received = 0, error = null) }
        return try {
            block()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            // A corrupt/mismatched package needs a new release or an explicit retry, not repeated downloads.
            if (phase == UpdatePhase.Downloading && e is UpdateFailure) save(record.copy(paused = true))
            if (!quiet) {
                message(
                    when (e) {
                        is UpdateFailure -> e.message
                        is SocketTimeoutException -> "连接超时，请稍后重试"
                        is UnknownHostException -> "无法连接 GitHub，请检查网络后重试"
                        is IOException -> when (phase) {
                            UpdatePhase.Checking -> "无法连接 GitHub，请检查网络后重试"
                            UpdatePhase.Downloading -> "无法完成下载，请检查网络和存储空间后重试"
                            else -> "无法读取安装包，请重新下载"
                        }
                        else -> "更新未完成，可稍后重试或查看发布页"
                    },
                )
            }
            false
        } finally {
            mutable.update { it.copy(phase = UpdatePhase.Idle) }
        }
    }
}
