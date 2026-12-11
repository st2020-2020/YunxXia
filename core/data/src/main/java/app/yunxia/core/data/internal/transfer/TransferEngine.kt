package app.yunxia.core.data.internal.transfer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import app.yunxia.core.data.ConflictPolicy
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.LinkFormatter
import app.yunxia.core.data.TransferDirection
import app.yunxia.core.data.TransferStatus
import app.yunxia.core.data.UiError
import app.yunxia.core.data.internal.DefaultDataGraph
import app.yunxia.core.data.internal.SharePolicy
import app.yunxia.core.data.internal.UploadNaming
import app.yunxia.core.data.internal.account.AccountRepositoryImpl
import app.yunxia.core.data.internal.bucket.AclCache
import app.yunxia.core.data.internal.bucket.isPublic
import app.yunxia.core.data.internal.error.ErrorContext
import app.yunxia.core.data.internal.error.ErrorMapper
import app.yunxia.core.data.internal.objects.PageCache
import app.yunxia.core.data.internal.objects.parentPrefixOf
import app.yunxia.core.data.internal.settings.SettingsRepositoryImpl
import app.yunxia.core.data.internal.store.AppJson
import app.yunxia.core.data.internal.store.UiErrorDto
import app.yunxia.core.data.internal.store.toDto
import app.yunxia.core.data.internal.transfer.db.TransferEntity
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.OssErrorKind
import app.yunxia.core.oss.OssException
import app.yunxia.core.oss.OssGateway
import app.yunxia.core.oss.ProgressListener
import app.yunxia.core.oss.UploadRequest
import app.yunxia.core.oss.UploadSource
import app.yunxia.core.oss.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** WorkManager entry point; all logic lives in [TransferEngine]. */
internal class TransferWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_ID) ?: return Result.success()
        return DefaultDataGraph.get(applicationContext).transferEngine.run(id, this)
    }

    override suspend fun getForegroundInfo() =
        DefaultDataGraph.get(applicationContext).transferRepository.notifier.foregroundInfo()

    companion object {
        const val KEY_ID = "taskId"
        const val TAG = "yunxia-transfer"
    }
}

/** Progress written by gateway callbacks (any thread), sampled by a coroutine ≤ 2×/s. */
internal class ProgressSink(@Volatile var done: Long, @Volatile var total: Long) {
    @Volatile var partsDone: Int? = null
    @Volatile var partsTotal: Int? = null
    /** Bytes completed by earlier steps (e.g. previous objects of a folder copy). */
    @Volatile var base: Long = 0
    val listener: ProgressListener = { d, t ->
        done = base + d
        // Multi-object tasks (parts = object count) know their total up front; t is one object's size.
        if (base == 0L && t > 0 && partsTotal == null) total = t
    }
}

private val RUNNING = listOf(TransferStatus.Running.name)

internal class TransferEngine(
    private val context: Context,
    private val repo: TransferRepositoryImpl,
    private val accounts: AccountRepositoryImpl,
    private val settings: SettingsRepositoryImpl,
    private val aclCache: AclCache,
    private val pageCache: PageCache,
) {
    private val dao get() = repo.dao

    suspend fun run(id: String, worker: CoroutineWorker): ListenableWorker.Result {
        repo.ready.await()
        val first = dao.get(id) ?: return ListenableWorker.Result.success()
        if (first.status !in ACTIVE) return ListenableWorker.Result.success()
        return repo.limiter.withPermit {
            if (dao.transition(id, ACTIVE, TransferStatus.Running.name) == 0) return@withPermit ListenableWorker.Result.success()
            val task = dao.get(id) ?: return@withPermit ListenableWorker.Result.success()
            try {
                worker.setForeground(repo.notifier.foregroundInfo())
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // Background FGS start not allowed (Android 12+) or similar: keep going without it.
            }
            var ctx = ErrorContext(task.bucketName, task.key)
            try {
                accounts.pool.acquire(task.accountId).use { lease ->
                    val gw = lease.gateway
                    when (TransferDirection.valueOf(task.direction)) {
                        TransferDirection.Upload -> { ctx = ctx.copy(action = "oss:PutObject"); upload(task, gw) }
                        TransferDirection.Download -> { ctx = ctx.copy(action = "oss:GetObject"); download(task, gw) }
                        TransferDirection.Delete -> { ctx = ctx.copy(action = "oss:DeleteObject"); delete(task, gw) }
                        TransferDirection.Copy -> { ctx = ctx.copy(action = "oss:PutObject"); copy(task, gw) }
                    }
                }
                ListenableWorker.Result.success()
            } catch (e: CancellationException) {
                withContext(NonCancellable) { onStopped(task) }
                throw e
            } catch (t: Throwable) {
                // Read before NonCancellable: inside it the context always reports active.
                val stopped = !currentCoroutineActive()
                withContext(NonCancellable) {
                    if (stopped) onStopped(task)
                    else dao.finishIf(id, RUNNING, TransferStatus.Failed.name, errorJson(ErrorMapper.map(t, ctx)), now())
                }
                ListenableWorker.Result.success()
            } finally {
                withContext(NonCancellable) { repo.notifier.remove(id) }
            }
        }
    }

    private suspend fun currentCoroutineActive() = kotlin.coroutines.coroutineContext.isActive

    /** Work was stopped: by pause/cancel (status already changed) or by the system (constraints, quota). */
    private suspend fun onStopped(task: TransferEntity) {
        val now = dao.get(task.id) ?: return
        when (now.status) {
            TransferStatus.Running.name -> dao.transition(
                task.id, RUNNING,
                if (now.wifiOnly) TransferStatus.WaitingForWifi.name else TransferStatus.Queued.name,
            )
            TransferStatus.Cancelled.name -> repo.cleanup(task.id)
        }
    }

    // ---------- progress ----------

    private suspend fun <T> tracked(task: TransferEntity, sink: ProgressSink, block: suspend () -> T): T = coroutineScope {
        val upload = task.direction == TransferDirection.Upload.name
        val sampler = launch {
            var lastDone = sink.done
            var lastAt = System.nanoTime()
            var bps = 0.0
            var lastWritten = -1L
            while (isActive) {
                delay(500)
                val done = sink.done
                val t = System.nanoTime()
                val dt = (t - lastAt) / 1e9
                if (done < lastDone) bps = 0.0
                else if (dt > 0) {
                    val inst = (done - lastDone) / dt
                    bps = if (bps == 0.0) inst else bps * 0.7 + inst * 0.3
                }
                lastDone = done; lastAt = t
                if (done != lastWritten || bps > 0) {
                    lastWritten = done
                    dao.progress(task.id, done, sink.total, bps.toLong(), sink.partsDone, sink.partsTotal)
                    repo.notifier.update(task.id, LiveProgress(currentName(task), upload, done, sink.total))
                }
            }
        }
        try {
            block()
        } finally {
            sampler.cancel()
            withContext(NonCancellable) {
                dao.progress(task.id, sink.done, sink.total, 0, sink.partsDone, sink.partsTotal)
            }
        }
    }

    private suspend fun currentName(task: TransferEntity) = dao.get(task.id)?.displayName ?: task.displayName

    // ---------- upload ----------

    private suspend fun upload(task: TransferEntity, gw: OssGateway) {
        val payload = AppJson.decodeFromString(UploadPayload.serializer(), requireNotNull(task.payloadJson))
        val options = payload.options.toModel()
        val bucket = BucketRef(task.bucketName, task.bucketRegion)
        val srcUri = Uri.parse(requireNotNull(task.localUri))
        var baseName = payload.baseName
        var contentType = task.mimeType
        var originalSize = if (task.totalBytes > 0) task.totalBytes else querySize(context, srcUri)

        var source: UploadSource = if (srcUri.scheme == "file") UploadSource.LocalFile(File(requireNotNull(srcUri.path)))
        else UploadSource.ContentUri(srcUri, originalSize)

        if (options.compressImages && ImageCompressor.canCompress(contentType, baseName)) {
            val out = TransferRepositoryImpl.compressedFile(context, task.id)
            val ok = (out.exists() && out.length() > 0) ||
                withContext(Dispatchers.IO) { ImageCompressor.compress(context, srcUri, out) }
            if (ok && (originalSize <= 0 || out.length() < originalSize)) {
                source = UploadSource.LocalFile(out)
                contentType = "image/webp"
                baseName = UploadNaming.withExtension(baseName, ".webp")
            } else {
                out.delete()
            }
        }
        if (originalSize < 0) originalSize = 0

        var index = when (options.conflict) {
            ConflictPolicy.Overwrite -> 0
            else -> firstFreeIndex(gw, bucket, payload.targetPrefix, baseName, options.conflict)
        }
        if (index < 0) return skip(task)

        val sink = ProgressSink(0, source.size.coerceAtLeast(0))
        val checkpoint = TransferRepositoryImpl.checkpointDir(context, task.id).apply { mkdirs() }
        var finalKey: String
        var finalName: String
        while (true) {
            finalName = UploadNaming.conflictName(baseName, index)
            finalKey = payload.targetPrefix + finalName
            dao.retarget(task.id, finalKey, finalName, contentType, sink.total)
            try {
                tracked(task, sink) {
                    gw.upload(
                        UploadRequest(
                            bucket = bucket, key = finalKey, source = source, contentType = contentType,
                            storageClass = options.storageClass,
                            forbidOverwrite = options.conflict != ConflictPolicy.Overwrite,
                            checkpointDir = checkpoint,
                        ),
                        sink.listener,
                    )
                }
                break
            } catch (e: OssException) {
                if (e.kind != OssErrorKind.ObjectAlreadyExists) throw e
                when (options.conflict) {
                    ConflictPolicy.Skip -> return skip(task)
                    ConflictPolicy.AutoRename -> {
                        index++
                        if (index > 999) throw e
                        checkpoint.deleteRecursively(); checkpoint.mkdirs()
                        sink.done = 0
                    }
                    ConflictPolicy.Overwrite -> throw e
                }
            }
        }

        pageCache.invalidate(task.accountId, bucket.name, finalKey)
        val format = options.copyLinkFormat
        if (format != null) {
            runCatching { copyLink(task, gw, bucket, finalKey, finalName, format) }
        }
        dao.finishIf(task.id, RUNNING, TransferStatus.Completed.name, null, now())
        repo.cleanup(task.id)
    }

    /**
     * Index n for "name (n).ext" that is free (0 = original name). With Skip, -1 when the name is taken.
     * When HEAD is not permitted, returns 0 and relies on forbid-overwrite at upload time.
     */
    private suspend fun firstFreeIndex(gw: OssGateway, bucket: BucketRef, prefix: String, name: String, policy: ConflictPolicy): Int {
        var n = 0
        while (n <= 999) {
            try {
                gw.headObject(bucket, prefix + UploadNaming.conflictName(name, n))
            } catch (e: OssException) {
                return if (e.kind == OssErrorKind.NoSuchKey) n else 0
            }
            if (policy == ConflictPolicy.Skip) return -1
            n++
        }
        return n
    }

    private suspend fun skip(task: TransferEntity) {
        val error = UiError(
            kind = ErrorKind.AlreadyExists,
            title = "已跳过",
            message = "目标文件夹里已有同名文件，按设置没有上传。",
        )
        dao.finishIf(task.id, RUNNING, TransferStatus.Cancelled.name, errorJson(error), now())
        repo.cleanup(task.id)
    }

    private suspend fun copyLink(task: TransferEntity, gw: OssGateway, bucket: BucketRef, key: String, name: String, format: app.yunxia.core.data.LinkFormat) {
        val s = settings.settings.value
        val url = if (aclCache.aclOf(task.accountId, gw, bucket).isPublic()) {
            gw.publicUrl(bucket, key, s.customDomain)
        } else {
            val max = SharePolicy.maxExpirySeconds(accounts.stsRemainingMillis(accounts.record(task.accountId)))
            if (max <= 0) return
            gw.presignGet(bucket, key, SharePolicy.cap(s.defaultShareExpiry.seconds, max), null, s.customDomain)
        }
        val formatted = LinkFormatter.format(url, name, format)
        dao.setCopiedLink(task.id, formatted)
        // Copy the links of the whole batch so a multi-file upload yields all links at once.
        val links = task.batchId?.let { b ->
            dao.batch(b).mapNotNull { e -> if (e.id == task.id) formatted else e.copiedLink.takeIf { e.status == TransferStatus.Completed.name } }
        } ?: listOf(formatted)
        withContext(Dispatchers.Main) {
            context.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText("云匣链接", links.joinToString("\n")))
        }
    }

    // ---------- download ----------

    private suspend fun download(task: TransferEntity, gw: OssGateway) {
        val bucket = BucketRef(task.bucketName, task.bucketRegion)
        val temp = TransferRepositoryImpl.downloadTemp(context, task.id)
        temp.parentFile?.mkdirs()
        val sink = ProgressSink(temp.length(), task.totalBytes)
        tracked(task, sink) {
            gw.download(DownloadRequest(bucket, task.key, temp), sink.listener)
        }
        val uri = withContext(Dispatchers.IO) { DownloadPublisher.publish(context, temp, task.displayName, task.mimeType) }
        dao.setLocalUri(task.id, uri)
        dao.finishIf(task.id, RUNNING, TransferStatus.Completed.name, null, now())
        temp.delete()
    }

    // ---------- delete ----------

    private suspend fun delete(task: TransferEntity, gw: OssGateway) {
        val payload = AppJson.decodeFromString(DeletePayload.serializer(), requireNotNull(task.payloadJson))
        val bucket = BucketRef(task.bucketName, task.bucketRegion)
        // Counting pass for honest progress.
        var count = payload.keys.size.toLong()
        var bytes = 0L
        for (prefix in payload.prefixes) forEachPage(gw, bucket, prefix) { page -> count += page.size; bytes += page.sumOf { it.second } }
        val sink = ProgressSink(0, bytes).apply { partsTotal = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(); partsDone = 0 }
        var deleted = 0
        var firstFailure: Pair<String, String>? = null
        suspend fun deleteBatch(keys: List<String>, size: Long, counted: Boolean = true) {
            if (keys.isEmpty()) return
            val result = gw.deleteObjects(bucket, keys)
            if (counted) deleted = (deleted + result.deleted.size).coerceAtMost(count.toInt())
            if (firstFailure == null) firstFailure = result.failed.entries.firstOrNull()?.toPair()
            sink.partsDone = deleted
            sink.done += size
        }
        tracked(task, sink) {
            payload.keys.chunked(1000).forEach { deleteBatch(it, 0) }
            for (prefix in payload.prefixes) {
                forEachPage(gw, bucket, prefix) { page -> deleteBatch(page.map { it.first }, page.sumOf { it.second }) }
                deleteBatch(listOf(prefix), 0, counted = false) // folder marker, if any (already counted when listed)
            }
        }
        (payload.keys + payload.prefixes).forEach { pageCache.invalidate(task.accountId, bucket.name, it) }
        firstFailure?.let { (key, code) ->
            throw OssException(ErrorMapper.kindFromCode(code), code = code, message = "删除 $key 失败", deniedAction = "oss:DeleteObject")
        }
        dao.finishIf(task.id, RUNNING, TransferStatus.Completed.name, null, now())
    }

    // ---------- copy / move ----------

    private data class CopyItem(val source: String, val target: String, val size: Long, val eTag: String?)

    private suspend fun copy(task: TransferEntity, gw: OssGateway) {
        val payload = AppJson.decodeFromString(CopyPayload.serializer(), requireNotNull(task.payloadJson))
        val bucket = BucketRef(task.bucketName, task.bucketRegion)
        val items = ArrayList<CopyItem>()
        for (spec in payload.specs) {
            if (spec.sourceKey.endsWith("/")) {
                // The gateway's listing drops the folder's own marker object; copy (and, for a move, delete) it too,
                // otherwise renaming or moving an empty folder would do nothing.
                try {
                    val marker = gw.headObject(bucket, spec.sourceKey)
                    items += CopyItem(spec.sourceKey, spec.targetKey, marker.size, marker.eTag)
                } catch (e: OssException) {
                    if (e.kind != OssErrorKind.NoSuchKey) throw e
                }
                var token: String? = null
                do {
                    val page = gw.listObjects(bucket, spec.sourceKey, null, token, 1000)
                    page.objects.forEach { e ->
                        items += CopyItem(e.key, spec.targetKey + e.key.removePrefix(spec.sourceKey), e.size, e.eTag)
                    }
                    token = page.nextContinuationToken
                } while (token != null)
            } else {
                val meta = gw.headObject(bucket, spec.sourceKey)
                items += CopyItem(spec.sourceKey, spec.targetKey, meta.size, meta.eTag)
            }
        }
        val sink = ProgressSink(0, items.sumOf { it.size }).apply { partsTotal = items.size; partsDone = 0 }
        val copied = ArrayList<String>()
        var conflicts = 0
        tracked(task, sink) {
            for ((i, item) in items.withIndex()) {
                try {
                    gw.copyObject(bucket, item.source, item.target, forbidOverwrite = true, onProgress = sink.listener)
                    copied += item.source
                } catch (e: OssException) {
                    if (e.kind != OssErrorKind.ObjectAlreadyExists) throw e
                    // A retry after an interruption finds its own earlier copy: same ETag means done.
                    val existing = runCatching { gw.headObject(bucket, item.target).eTag }.getOrNull()
                    if (existing != null && existing == item.eTag) copied += item.source else conflicts++
                }
                sink.base += item.size
                sink.done = sink.base
                sink.partsDone = i + 1
                if (payload.deleteSource && copied.size >= 1000) {
                    deleteOrThrow(gw, bucket, copied.toList()); copied.clear()
                }
            }
            if (payload.deleteSource && copied.isNotEmpty()) deleteOrThrow(gw, bucket, copied.toList())
        }
        payload.specs.forEach {
            pageCache.invalidate(task.accountId, bucket.name, it.sourceKey)
            pageCache.invalidate(task.accountId, bucket.name, it.targetKey)
            pageCache.invalidate(task.accountId, bucket.name, parentPrefixOf(it.targetKey))
        }
        if (conflicts > 0) {
            val verb = if (payload.deleteSource) "移动" else "复制"
            throw app.yunxia.core.data.AppException(
                UiError(
                    kind = ErrorKind.AlreadyExists,
                    title = "有 $conflicts 个文件没有$verb",
                    message = "目标位置已有同名文件，这些文件保持原样。请改名或删除同名文件后重试。",
                    retryable = true,
                ),
            )
        }
        dao.finishIf(task.id, RUNNING, TransferStatus.Completed.name, null, now())
    }

    private suspend fun deleteOrThrow(gw: OssGateway, bucket: BucketRef, keys: List<String>) {
        val result = gw.deleteObjects(bucket, keys)
        result.failed.entries.firstOrNull()?.let { (key, code) ->
            throw OssException(ErrorMapper.kindFromCode(code), code = code, message = "删除 $key 失败", deniedAction = "oss:DeleteObject")
        }
    }

    /** Recursive listing in pages of (key, size). */
    private suspend fun forEachPage(gw: OssGateway, bucket: BucketRef, prefix: String, action: suspend (List<Pair<String, Long>>) -> Unit) {
        var token: String? = null
        do {
            val page = gw.listObjects(bucket, prefix, null, token, 1000)
            if (page.objects.isNotEmpty()) action(page.objects.map { it.key to it.size })
            token = page.nextContinuationToken
        } while (token != null)
    }

    private fun errorJson(e: UiError) = AppJson.encodeToString(UiErrorDto.serializer(), e.toDto())
    private fun now() = System.currentTimeMillis()
}
