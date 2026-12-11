package app.yunxia.core.data.internal.objects

import app.yunxia.core.data.DeleteEstimate
import app.yunxia.core.data.ErrorKind
import app.yunxia.core.data.FileDetails
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FileKind
import app.yunxia.core.data.FileKinds
import app.yunxia.core.data.FilePage
import app.yunxia.core.data.LinkFormatter
import app.yunxia.core.data.Location
import app.yunxia.core.data.ObjectRepository
import app.yunxia.core.data.ShareLink
import app.yunxia.core.data.ShareRequest
import app.yunxia.core.data.internal.GB
import app.yunxia.core.data.internal.SharePolicy
import app.yunxia.core.data.internal.account.AccountRepositoryImpl
import app.yunxia.core.data.internal.bucket.AclCache
import app.yunxia.core.data.internal.bucket.isPublic
import app.yunxia.core.data.internal.error.ErrorContext
import app.yunxia.core.data.internal.error.ErrorMapper
import app.yunxia.core.data.internal.error.appError
import app.yunxia.core.data.internal.error.mapErrors
import app.yunxia.core.data.internal.settings.SettingsRepositoryImpl
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.ListPage
import app.yunxia.core.oss.ObjectEntry
import app.yunxia.core.oss.OssErrorKind
import app.yunxia.core.oss.OssException
import app.yunxia.core.oss.OssGateway
import app.yunxia.core.oss.StorageClass
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** One file or folder to copy; folders are prefixes ending with "/" on both sides. */
internal data class CopySpec(val sourceKey: String, val targetKey: String)

/** Long-running object operations that run as transfer tasks. */
internal interface BackgroundOps {
    suspend fun enqueueDelete(accountId: String, bucket: BucketRef, keys: List<String>, prefixes: List<String>): String
    suspend fun enqueueCopy(accountId: String, bucket: BucketRef, specs: List<CopySpec>, deleteSource: Boolean): String
}

internal const val INLINE_DELETE_LIMIT = 1000

internal fun thumbnailProcess(sizePx: Int) = "image/resize,m_lfit,w_$sizePx,h_$sizePx/format,webp"

internal fun StorageClass.isArchive() =
    this == StorageClass.Archive || this == StorageClass.ColdArchive || this == StorageClass.DeepColdArchive

/** Parent prefix of a key or folder prefix: "a/b/c.txt" → "a/b/", "a/b/" → "a/", "x" → "". */
internal fun parentPrefixOf(keyOrPrefix: String): String {
    val t = keyOrPrefix.trimEnd('/')
    return if (t.contains('/')) t.substringBeforeLast('/') + "/" else ""
}

internal fun nameOf(keyOrPrefix: String) = keyOrPrefix.trimEnd('/').substringAfterLast('/')

internal class ObjectRepositoryImpl(
    private val accounts: AccountRepositoryImpl,
    private val settings: SettingsRepositoryImpl,
    private val aclCache: AclCache,
    private val pageCache: PageCache,
    private val background: () -> BackgroundOps,
) : ObjectRepository {

    private fun current() = accounts.pool.current()

    override suspend fun cachedPage(location: Location): FilePage? {
        val accountId = accounts.session.value?.accountId ?: return null
        return pageCache.get(accountId, location)
    }

    override suspend fun listPage(location: Location, token: String?, pageSize: Int): FilePage =
        mapErrors(ErrorContext(location.bucket.name, location.prefix, "oss:ListObjects")) {
            val (record, gw) = current()
            val page = gw.listObjects(location.bucket, location.prefix, "/", token, pageSize.coerceIn(1, 1000))
            val result = toFilePage(location, page)
            if (token == null) pageCache.put(record.id, location, result)
            result
        }

    private fun toFilePage(location: Location, page: ListPage): FilePage {
        val folders = page.folders
            .filter { it != location.prefix && it.startsWith(location.prefix) }
            .map { FileItem.Folder(nameOf(it), Location(location.bucket, it)) }
        val files = page.objects
            .filter { it.key != location.prefix && !it.key.endsWith("/") }
            .map { it.toFile(location.bucket) }
        return FilePage(folders + files, page.nextContinuationToken)
    }

    override suspend fun search(location: Location, query: String, token: String?): FilePage =
        mapErrors(ErrorContext(location.bucket.name, location.prefix, "oss:ListObjects")) {
            val q = query.trimStart('/')
            val (_, gw) = current()
            val page = gw.listObjects(location.bucket, location.prefix + q, null, token, 200)
            val items = page.objects.filter { it.key != location.prefix }.map { e ->
                if (e.key.endsWith("/")) FileItem.Folder(nameOf(e.key), Location(location.bucket, e.key))
                else e.toFile(location.bucket)
            }
            FilePage(items.sortedBy { it !is FileItem.Folder }, page.nextContinuationToken)
        }

    override suspend fun details(bucket: BucketRef, key: String): FileDetails =
        mapErrors(ErrorContext(bucket.name, key, "oss:GetObject")) {
            val (record, gw) = current()
            val meta = gw.headObject(bucket, key)
            val acl = aclCache.aclOf(record.id, gw, bucket)
            val name = nameOf(key)
            val file = FileItem.File(name, bucket, key, meta.size, meta.lastModifiedMillis, meta.eTag, meta.storageClass, FileKinds.of(name))
            FileDetails(
                file = file,
                contentType = meta.contentType,
                crc64 = meta.crc64,
                userMeta = meta.userMeta,
                effectiveAcl = acl,
                publicUrl = if (acl.isPublic()) gw.publicUrl(bucket, key, settings.settings.value.customDomain) else null,
                imageSize = null,
            )
        }

    override suspend fun createFolder(parent: Location, name: String): Location {
        val clean = name.trim().trim('/')
        if (clean.isEmpty() || clean.contains('/') || clean == "." || clean == "..") {
            throw appError(ErrorKind.Unknown, "文件夹名称不可用", "名称不能为空，也不能包含「/」。请换一个名称。")
        }
        val target = parent.child(clean)
        return mapErrors(ErrorContext(parent.bucket.name, target.prefix, "oss:PutObject")) {
            val (record, gw) = current()
            gw.putEmptyObject(parent.bucket, target.prefix)
            pageCache.invalidate(record.id, parent.bucket.name, target.prefix)
            target
        }
    }

    override suspend fun estimateDelete(bucket: BucketRef, keys: List<String>, folderPrefixes: List<String>): DeleteEstimate =
        mapErrors(ErrorContext(bucket.name, folderPrefixes.firstOrNull() ?: keys.firstOrNull(), "oss:ListObjects")) {
            val (_, gw) = current()
            var count = 0L
            var bytes = 0L
            val sizes = sizesOf(gw, bucket, keys)
            for (k in keys) {
                val s = sizes[k] ?: continue
                count++; bytes += s
            }
            for (prefix in folderPrefixes.distinct()) {
                forEachObject(gw, bucket, prefix) { e -> count++; bytes += e.size }
            }
            DeleteEstimate(count, bytes, versioningEnabled = null)
        }

    override suspend fun delete(bucket: BucketRef, keys: List<String>, folderPrefixes: List<String>): String? =
        mapErrors(ErrorContext(bucket.name, folderPrefixes.firstOrNull() ?: keys.firstOrNull(), "oss:DeleteObject")) {
            val (record, gw) = current()
            val all = LinkedHashSet(keys)
            var tooMany = all.size > INLINE_DELETE_LIMIT
            for (prefix in folderPrefixes.distinct()) {
                if (tooMany) break
                all += prefix
                tooMany = !forEachObjectWhile(gw, bucket, prefix) { e -> all += e.key; all.size <= INLINE_DELETE_LIMIT }
            }
            if (tooMany) return@mapErrors background().enqueueDelete(record.id, bucket, keys, folderPrefixes)
            if (all.isNotEmpty()) {
                val result = gw.deleteObjects(bucket, all.toList())
                result.failed.entries.firstOrNull()?.let { (key, code) ->
                    throw OssException(ErrorMapper.kindFromCode(code), code = code, message = "删除 $key 失败", deniedAction = "oss:DeleteObject")
                }
            }
            (keys + folderPrefixes).forEach { pageCache.invalidate(record.id, bucket.name, it) }
            null
        }

    override suspend fun rename(bucket: BucketRef, key: String, newName: String): String {
        val clean = newName.trim()
        if (clean.isEmpty() || clean.contains('/')) {
            throw appError(ErrorKind.Unknown, "名称不可用", "名称不能为空，也不能包含「/」。请换一个名称。")
        }
        val isFolder = key.endsWith("/")
        val newKey = parentPrefixOf(key) + clean + if (isFolder) "/" else ""
        if (newKey == key) return key
        return mapErrors(ErrorContext(bucket.name, newKey, "oss:PutObject")) {
            val (record, gw) = current()
            if (isFolder) {
                background().enqueueCopy(record.id, bucket, listOf(CopySpec(key, newKey)), deleteSource = true)
            } else {
                val size = gw.headObject(bucket, key).size
                if (size >= GB) {
                    background().enqueueCopy(record.id, bucket, listOf(CopySpec(key, newKey)), deleteSource = true)
                } else {
                    gw.copyObject(bucket, key, newKey, forbidOverwrite = true)
                    deleteOrThrow(gw, bucket, listOf(key))
                    pageCache.invalidate(record.id, bucket.name, key)
                }
            }
            newKey
        }
    }

    override suspend fun move(bucket: BucketRef, keys: List<String>, folderPrefixes: List<String>, target: Location): String? =
        transfer(bucket, keys, folderPrefixes, target, deleteSource = true)

    /** Keys ending in "/" are folders and are copied recursively (the contract has no separate folder list). */
    override suspend fun copy(bucket: BucketRef, keys: List<String>, target: Location): String? =
        transfer(bucket, keys.filterNot { it.endsWith("/") }, keys.filter { it.endsWith("/") }, target, deleteSource = false)

    private suspend fun transfer(
        bucket: BucketRef, keys: List<String>, folderPrefixes: List<String>, target: Location, deleteSource: Boolean,
    ): String? {
        if (target.bucket.name != bucket.name) {
            throw appError(ErrorKind.Unknown, "暂不支持跨 Bucket 操作", "目前只能在同一个 Bucket 内移动或复制。请选择「${bucket.name}」里的文件夹。")
        }
        folderPrefixes.firstOrNull { target.prefix.startsWith(it) }?.let {
            throw appError(ErrorKind.Unknown, "不能放到自己里面", "不能把文件夹「${nameOf(it)}」移动或复制到它自己或它的子文件夹里。请选择其他位置。")
        }
        val specs = keys.map { CopySpec(it, target.prefix + nameOf(it)) } +
            folderPrefixes.map { CopySpec(it, target.prefix + nameOf(it) + "/") }
        val effective = specs.filter { it.sourceKey != it.targetKey }
        if (effective.isEmpty()) return null
        val action = if (deleteSource) "oss:DeleteObject" else "oss:PutObject"
        return mapErrors(ErrorContext(bucket.name, target.prefix, action)) {
            val (record, gw) = current()
            val sizes = sizesOf(gw, bucket, keys)
            val needsBackground = folderPrefixes.isNotEmpty() || sizes.values.any { it >= GB } || effective.size > 20
            if (needsBackground) return@mapErrors background().enqueueCopy(record.id, bucket, effective, deleteSource)
            for (spec in effective) gw.copyObject(bucket, spec.sourceKey, spec.targetKey, forbidOverwrite = true)
            if (deleteSource) deleteOrThrow(gw, bucket, effective.map { it.sourceKey })
            effective.forEach {
                pageCache.invalidate(record.id, bucket.name, it.sourceKey)
                pageCache.invalidate(record.id, bucket.name, it.targetKey)
            }
            null
        }
    }

    override fun thumbnailUrl(file: FileItem.File, sizePx: Int): String? {
        if (!settings.settings.value.showThumbnails) return null
        if (file.kind != FileKind.Image || file.storageClass.isArchive()) return null
        return try {
            val (_, gw) = accounts.pool.currentOrNull() ?: return null
            gw.presignGet(file.bucket, file.key, 86_400, thumbnailProcess(sizePx.coerceIn(16, 4096)))
        } catch (t: Throwable) {
            null
        }
    }

    override fun thumbnailCacheKey(file: FileItem.File, sizePx: Int): String =
        "${file.bucket.name}/${file.key}@${file.eTag.orEmpty()}#$sizePx"

    override fun previewUrl(bucket: BucketRef, key: String, process: String?): String = try {
        current().second.presignGet(bucket, key, 3_600, process)
    } catch (t: Throwable) {
        throw if (t is app.yunxia.core.data.AppException) t
        else app.yunxia.core.data.AppException(ErrorMapper.map(t, ErrorContext(bucket.name, key, "oss:GetObject")), t)
    }

    override suspend fun shareLink(bucket: BucketRef, key: String, request: ShareRequest): ShareLink =
        mapErrors(ErrorContext(bucket.name, key, "oss:GetObject")) {
            val (record, gw) = current()
            val max = maxShareExpirySeconds()
            val domain = request.customDomain?.trim()?.takeIf { it.isNotEmpty() } ?: settings.settings.value.customDomain
            val name = nameOf(key)
            if (request.expirySeconds == null) {
                val acl = aclCache.aclOf(record.id, gw, bucket)
                if (!acl.isPublic()) {
                    throw appError(
                        ErrorKind.AccessDenied, "这个 Bucket 不是公共读",
                        "只有公共读的 Bucket 才有永久公开地址。请改用限时链接，或在 OSS 控制台把 Bucket 设为公共读。",
                    )
                }
                val url = gw.publicUrl(bucket, key, domain)
                ShareLink(url, LinkFormatter.format(url, name, request.format), null, max)
            } else {
                if (max <= 0) {
                    throw appError(
                        ErrorKind.CredentialsExpired, "临时凭证已过期",
                        "STS 临时凭证已失效，无法生成链接。请到「账号管理」里粘贴新的 AccessKey ID、Secret 和 Security Token。",
                    )
                }
                val seconds = SharePolicy.cap(request.expirySeconds, max)
                val url = gw.presignGet(bucket, key, seconds, null, domain)
                ShareLink(url, LinkFormatter.format(url, name, request.format), System.currentTimeMillis() + seconds * 1000, max)
            }
        }

    override fun maxShareExpirySeconds(): Long =
        SharePolicy.maxExpirySeconds(accounts.stsRemainingMillis(accounts.session.value?.record))

    override suspend fun readText(bucket: BucketRef, key: String, maxBytes: Long): String =
        mapErrors(ErrorContext(bucket.name, key, "oss:GetObject")) {
            val bytes = current().second.readBytes(bucket, key, maxBytes)
            decodeUtf8Prefix(bytes)
        }

    // ---------- helpers ----------

    private suspend fun deleteOrThrow(gw: OssGateway, bucket: BucketRef, keys: List<String>) {
        val result = gw.deleteObjects(bucket, keys)
        result.failed.entries.firstOrNull()?.let { (key, code) ->
            throw OssException(ErrorMapper.kindFromCode(code), code = code, message = "删除 $key 失败", deniedAction = "oss:DeleteObject")
        }
    }

    /** Sizes of [keys], read by listing their parent folders (one request per 1000 entries, not per key). */
    private suspend fun sizesOf(gw: OssGateway, bucket: BucketRef, keys: List<String>): Map<String, Long> {
        val out = HashMap<String, Long>()
        val wanted = keys.filterNot { it.endsWith("/") }
        for ((parent, group) in wanted.groupBy { parentPrefixOf(it) }) {
            if (group.size <= 3) {
                for (k in group) {
                    try {
                        out[k] = gw.headObject(bucket, k).size
                    } catch (e: OssException) {
                        if (e.kind != OssErrorKind.NoSuchKey) throw e
                    }
                }
                continue
            }
            val remaining = group.toHashSet()
            var token: String? = null
            do {
                val page = gw.listObjects(bucket, parent, "/", token, 1000)
                for (e in page.objects) if (remaining.remove(e.key)) out[e.key] = e.size
                token = page.nextContinuationToken
            } while (token != null && remaining.isNotEmpty())
        }
        return out
    }

    private suspend fun forEachObject(gw: OssGateway, bucket: BucketRef, prefix: String, action: (ObjectEntry) -> Unit) {
        forEachObjectWhile(gw, bucket, prefix) { action(it); true }
    }

    /** Lists everything under [prefix] recursively; returns false if [action] asked to stop early. */
    private suspend fun forEachObjectWhile(gw: OssGateway, bucket: BucketRef, prefix: String, action: (ObjectEntry) -> Boolean): Boolean {
        var token: String? = null
        do {
            val page = gw.listObjects(bucket, prefix, null, token, 1000)
            for (e in page.objects) if (!action(e)) return false
            token = page.nextContinuationToken
        } while (token != null)
        return true
    }

    private fun ObjectEntry.toFile(bucket: BucketRef): FileItem.File {
        val name = nameOf(key)
        return FileItem.File(name, bucket, key, size, lastModifiedMillis, eTag, storageClass, FileKinds.of(name))
    }

    companion object {
        /** UTF-8 decode that drops a multi-byte character cut off at the end of a ranged read. */
        fun decodeUtf8Prefix(bytes: ByteArray): String {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE)
            var end = bytes.size
            // Back off over an incomplete trailing sequence (at most 3 bytes).
            var i = end - 1
            var cont = 0
            while (i >= 0 && cont < 3 && (bytes[i].toInt() and 0xC0) == 0x80) { i--; cont++ }
            if (i >= 0) {
                val lead = bytes[i].toInt() and 0xFF
                val need = when {
                    lead >= 0xF0 -> 3
                    lead >= 0xE0 -> 2
                    lead >= 0xC0 -> 1
                    else -> 0
                }
                if (need > cont) end = i
            }
            return decoder.decode(ByteBuffer.wrap(bytes, 0, end)).toString()
        }
    }
}
