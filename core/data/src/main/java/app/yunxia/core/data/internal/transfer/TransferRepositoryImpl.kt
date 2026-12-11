package app.yunxia.core.data.internal.transfer

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.Location
import app.yunxia.core.data.TransferDirection
import app.yunxia.core.data.TransferRepository
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.TransferTask
import app.yunxia.core.data.UploadItem
import app.yunxia.core.data.UploadOptions
import app.yunxia.core.data.internal.DownloadPolicy
import app.yunxia.core.data.internal.UploadNaming
import app.yunxia.core.data.internal.account.AccountRepositoryImpl
import app.yunxia.core.data.internal.error.appError
import app.yunxia.core.data.internal.objects.BackgroundOps
import app.yunxia.core.data.internal.objects.CopySpec
import app.yunxia.core.data.internal.objects.nameOf
import app.yunxia.core.data.internal.settings.SettingsRepositoryImpl
import app.yunxia.core.data.internal.store.AppJson
import app.yunxia.core.data.internal.store.UiErrorDto
import app.yunxia.core.data.internal.store.UploadOptionsDto
import app.yunxia.core.data.internal.store.toDto
import app.yunxia.core.data.internal.transfer.db.TransferDao
import app.yunxia.core.data.internal.transfer.db.TransferEntity
import app.yunxia.core.oss.BucketRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.util.UUID

@Serializable
internal data class UploadPayload(val targetPrefix: String, val baseName: String, val options: UploadOptionsDto)

@Serializable
internal data class DeletePayload(val keys: List<String>, val prefixes: List<String>)

@Serializable
internal data class CopySpecDto(val sourceKey: String, val targetKey: String)

@Serializable
internal data class CopyPayload(val specs: List<CopySpecDto>, val deleteSource: Boolean)

private val FINISHED = listOf(TransferStatus.Completed, TransferStatus.Cancelled, TransferStatus.Failed).map { it.name }

internal val ACTIVE = listOf(TransferStatus.Queued, TransferStatus.Running, TransferStatus.WaitingForWifi).map { it.name }

internal class TransferRepositoryImpl(
    private val context: Context,
    val dao: TransferDao,
    private val accounts: AccountRepositoryImpl,
    private val settings: SettingsRepositoryImpl,
    scope: CoroutineScope,
) : TransferRepository, BackgroundOps {

    private val workManager by lazy { WorkManager.getInstance(context) }
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val notifier by lazy { TransferNotifier(context) }
    val limiter = DynamicLimiter { settings.settings.value.concurrentTransfers }

    /** Completes once leftovers of a previous process were reconciled; workers wait for it. */
    val ready: Deferred<Unit> = scope.async(Dispatchers.IO) {
        // Nothing runs before this process's workers start, so "Running" rows are stale.
        dao.withStatus(listOf(TransferStatus.Running.name)).forEach {
            dao.transition(it.id, listOf(TransferStatus.Running.name), TransferStatus.Queued.name)
        }
    }

    init {
        scope.launch {
            var last = settings.settings.value.concurrentTransfers
            settings.settings.collect { if (it.concurrentTransfers != last) { last = it.concurrentTransfers; limiter.limitChanged() } }
        }
        runCatching {
            connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    scope.launch(Dispatchers.IO) {
                        ready.await()
                        if (unmetered) dao.moveWifiTasks(TransferStatus.WaitingForWifi.name, TransferStatus.Queued.name)
                        else dao.moveWifiTasks(TransferStatus.Queued.name, TransferStatus.WaitingForWifi.name)
                    }
                }
            })
        }
    }

    override val tasks: Flow<List<TransferTask>> = dao.observeAll().map { list -> list.map { it.toTask() } }

    // ---------- enqueue ----------

    override suspend fun enqueueUploads(items: List<UploadItem>, target: Location, options: UploadOptions): List<String> {
        if (items.isEmpty()) return emptyList()
        val accountId = requireAccount()
        val batchId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val entities = items.mapIndexed { i, item ->
            val id = UUID.randomUUID().toString()
            val sourceUri = withContext(Dispatchers.IO) { durableSource(id, Uri.parse(item.uri)) }
            val uri = Uri.parse(sourceUri)
            val size = if (item.size >= 0 && sourceUri == item.uri) item.size else withContext(Dispatchers.IO) { querySize(context, uri) }
            val name = UploadNaming.targetName(item.displayName, options.naming, now)
            TransferEntity(
                id = id,
                accountId = accountId,
                batchId = batchId,
                direction = TransferDirection.Upload.name,
                displayName = name,
                bucketName = target.bucket.name,
                bucketRegion = target.bucket.region,
                key = target.prefix + name,
                localUri = sourceUri,
                mimeType = item.mimeType ?: mimeOf(item.displayName),
                totalBytes = size.coerceAtLeast(0),
                doneBytes = 0,
                bytesPerSecond = 0,
                partsDone = null,
                partsTotal = null,
                status = TransferStatus.Queued.name,
                errorJson = null,
                copiedLink = null,
                payloadJson = AppJson.encodeToString(UploadPayload.serializer(), UploadPayload(target.prefix, name, options.toDto())),
                wifiOnly = false,
                // Keep the picked order: later items get later timestamps.
                createdAtMillis = now + i,
                finishedAtMillis = null,
            )
        }
        dao.insertAll(entities)
        entities.forEach { schedule(it) }
        settings.update { it.copy(uploadOptions = options, lastUploadLocation = target) }
        return entities.map { it.id }
    }

    /**
     * A source URI the worker can still read later, possibly in a new process after the activity is gone.
     * Picker / document URIs get a persistable grant. Others (share-sheet grants, which end with the
     * receiving activity) are copied into app storage first, removed again by [cleanup].
     */
    private fun durableSource(id: String, uri: Uri): String {
        if (uri.scheme != "content") return uri.toString()
        if (uri.authority?.startsWith(context.packageName) == true) return uri.toString() // own FileProvider
        val persisted = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.isSuccess
        if (persisted) return uri.toString()
        val copy = uploadSourceCopy(context, id)
        return try {
            copy.parentFile?.mkdirs()
            val input = context.contentResolver.openInputStream(uri) ?: return uri.toString()
            input.use { src -> copy.outputStream().use { src.copyTo(it, 256 * 1024) } }
            Uri.fromFile(copy).toString()
        } catch (e: Exception) {
            // Out of space or unreadable: fall back to the original URI (works while the grant lasts).
            copy.delete()
            uri.toString()
        }
    }

    override suspend fun enqueueDownload(file: FileItem.File): String {
        val accountId = requireAccount()
        val wifiOnly = DownloadPolicy.needsWifi(file.size, settings.settings.value)
        val entity = TransferEntity(
            id = UUID.randomUUID().toString(),
            accountId = accountId,
            batchId = null,
            direction = TransferDirection.Download.name,
            displayName = file.name,
            bucketName = file.bucket.name,
            bucketRegion = file.bucket.region,
            key = file.key,
            localUri = null,
            mimeType = mimeOf(file.name),
            totalBytes = file.size,
            doneBytes = 0,
            bytesPerSecond = 0,
            partsDone = null,
            partsTotal = null,
            status = initialStatus(wifiOnly).name,
            errorJson = null,
            copiedLink = null,
            payloadJson = null,
            wifiOnly = wifiOnly,
            createdAtMillis = System.currentTimeMillis(),
            finishedAtMillis = null,
        )
        dao.upsert(entity)
        schedule(entity)
        return entity.id
    }

    override suspend fun enqueueDelete(accountId: String, bucket: BucketRef, keys: List<String>, prefixes: List<String>): String {
        val all = keys + prefixes
        val entity = backgroundEntity(
            accountId, bucket, TransferDirection.Delete,
            displayName = if (all.size == 1) nameOf(all[0]) else "${all.size} 项",
            // The UI shows (and opens) the folder containing [key]; items come from one folder, so any one will do.
            key = all.first(),
            payload = AppJson.encodeToString(DeletePayload.serializer(), DeletePayload(keys, prefixes)),
        )
        dao.upsert(entity)
        schedule(entity)
        return entity.id
    }

    override suspend fun enqueueCopy(accountId: String, bucket: BucketRef, specs: List<CopySpec>, deleteSource: Boolean): String {
        val entity = backgroundEntity(
            accountId, bucket, TransferDirection.Copy,
            displayName = if (specs.size == 1) nameOf(specs[0].sourceKey) else "${specs.size} 项",
            // All targets share the target folder, which the UI derives from the key's containing folder.
            key = specs.first().targetKey,
            payload = AppJson.encodeToString(
                CopyPayload.serializer(),
                CopyPayload(specs.map { CopySpecDto(it.sourceKey, it.targetKey) }, deleteSource),
            ),
        )
        dao.upsert(entity)
        schedule(entity)
        return entity.id
    }

    private fun backgroundEntity(
        accountId: String, bucket: BucketRef, direction: TransferDirection, displayName: String, key: String, payload: String,
    ) = TransferEntity(
        id = UUID.randomUUID().toString(), accountId = accountId, batchId = null, direction = direction.name,
        displayName = displayName, bucketName = bucket.name, bucketRegion = bucket.region, key = key, localUri = null,
        mimeType = null, totalBytes = 0, doneBytes = 0, bytesPerSecond = 0, partsDone = null, partsTotal = null,
        status = TransferStatus.Queued.name, errorJson = null, copiedLink = null, payloadJson = payload,
        wifiOnly = false, createdAtMillis = System.currentTimeMillis(), finishedAtMillis = null,
    )

    // ---------- control ----------

    override fun shouldConfirmDownload(bytes: Long): Boolean =
        DownloadPolicy.shouldConfirm(bytes, settings.settings.value, isMetered())

    override suspend fun pause(id: String) {
        dao.transition(id, ACTIVE, TransferStatus.Paused.name)
        workManager.cancelUniqueWork(workName(id))
    }

    override suspend fun resume(id: String) = restart(id, setOf(TransferStatus.Paused, TransferStatus.WaitingForWifi, TransferStatus.Failed))

    override suspend fun retry(id: String) =
        restart(id, setOf(TransferStatus.Failed, TransferStatus.Paused, TransferStatus.Cancelled, TransferStatus.WaitingForWifi))

    private suspend fun restart(id: String, allowed: Set<TransferStatus>) {
        val e = dao.get(id) ?: return
        val status = TransferStatus.valueOf(e.status)
        if (status !in allowed) return
        // "立即下载" on a task waiting for Wi-Fi: the user accepts mobile data.
        val wifiOnly = e.wifiOnly && status != TransferStatus.WaitingForWifi
        val next = e.copy(
            status = initialStatus(wifiOnly).name, wifiOnly = wifiOnly, errorJson = null, finishedAtMillis = null,
            bytesPerSecond = 0,
        )
        dao.upsert(next)
        schedule(next)
    }

    override suspend fun cancel(id: String) {
        val e = dao.get(id) ?: return
        if (e.status in FINISHED) {
            // Nothing runs any more: "cancel" of a finished / failed task removes its record (swipe away).
            dao.delete(id)
            cleanup(id)
            return
        }
        dao.finish(id, TransferStatus.Cancelled.name, null, System.currentTimeMillis())
        workManager.cancelUniqueWork(workName(id))
        cleanup(id)
    }

    override suspend fun pauseAll() {
        dao.withStatus(ACTIVE).forEach { pause(it.id) }
    }

    override suspend fun resumeAll() {
        dao.withStatus(listOf(TransferStatus.Paused.name)).forEach { resume(it.id) }
    }

    override suspend fun clearFinished() {
        dao.deleteWithStatus(listOf(TransferStatus.Completed.name, TransferStatus.Cancelled.name))
    }

    /** Called when an account is removed: stop its tasks. */
    suspend fun forgetAccount(accountId: String) {
        dao.withStatus(ACTIVE + TransferStatus.Paused.name).filter { it.accountId == accountId }.forEach { cancel(it.id) }
    }

    // ---------- helpers ----------

    fun schedule(e: TransferEntity) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (e.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<TransferWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(TransferWorker.KEY_ID to e.id))
            .addTag(TransferWorker.TAG)
            .build()
        workManager.enqueueUniqueWork(workName(e.id), ExistingWorkPolicy.REPLACE, request)
    }

    fun cleanup(id: String) {
        runCatching { checkpointDir(context, id).deleteRecursively() }
        runCatching { compressedFile(context, id).delete() }
        runCatching { downloadTemp(context, id).delete() }
        runCatching { uploadSourceCopy(context, id).delete() }
    }

    fun isMetered(): Boolean = runCatching { connectivity?.isActiveNetworkMetered ?: false }.getOrDefault(false)

    private fun initialStatus(wifiOnly: Boolean): TransferStatus = if (wifiOnly && !hasUnmeteredNetwork()) TransferStatus.WaitingForWifi else TransferStatus.Queued

    private fun hasUnmeteredNetwork(): Boolean = runCatching {
        val cm = connectivity ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(false)

    private fun requireAccount(): String = accounts.session.value?.accountId
        ?: throw appError(ErrorKind.InvalidCredentials, "还没有添加账号", "请先添加一个阿里云账号。")

    companion object {
        fun workName(id: String) = "transfer-$id"
        fun checkpointDir(context: Context, id: String) = File(context.filesDir, "yunxia/transfers/$id")
        fun compressedFile(context: Context, id: String) = File(context.cacheDir, "yunxia/upload/$id.webp")
        fun downloadTemp(context: Context, id: String) = File(context.cacheDir, "yunxia/downloads/$id.part")
        /** Private copy of a shared file whose read grant would not outlive the activity. */
        fun uploadSourceCopy(context: Context, id: String) = File(context.filesDir, "yunxia/upload-src/$id")
        fun mimeOf(name: String): String? =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
    }
}

internal fun TransferEntity.toTask() = TransferTask(
    id = id,
    direction = runCatching { TransferDirection.valueOf(direction) }.getOrDefault(TransferDirection.Upload),
    displayName = displayName,
    bucket = BucketRef(bucketName, bucketRegion),
    key = key,
    localUri = localUri,
    totalBytes = totalBytes,
    doneBytes = doneBytes,
    bytesPerSecond = bytesPerSecond,
    partsDone = partsDone,
    partsTotal = partsTotal,
    status = runCatching { TransferStatus.valueOf(status) }.getOrDefault(TransferStatus.Failed),
    error = errorJson?.let { runCatching { AppJson.decodeFromString(UiErrorDto.serializer(), it).toModel() }.getOrNull() },
    copiedLink = copiedLink,
    createdAtMillis = createdAtMillis,
    finishedAtMillis = finishedAtMillis,
)
