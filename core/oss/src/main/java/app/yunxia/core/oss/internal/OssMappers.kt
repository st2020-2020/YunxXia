package app.yunxia.core.oss.internal

import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.ListPage
import app.yunxia.core.oss.ObjectEntry
import app.yunxia.core.oss.ObjectMeta
import app.yunxia.core.oss.StorageClass
import java.util.Locale

/** Pure conversions from OSS wire values to the gateway's models. */
internal object OssMappers {
    fun storageClass(value: String?): StorageClass = when (value?.trim()?.lowercase(Locale.US)) {
        null, "", "standard" -> StorageClass.Standard
        "ia" -> StorageClass.IA
        "archive" -> StorageClass.Archive
        "coldarchive" -> StorageClass.ColdArchive
        "deepcoldarchive" -> StorageClass.DeepColdArchive
        else -> StorageClass.Unknown
    }

    /** Header value for x-oss-storage-class, or null for "no header". */
    fun storageClassHeader(value: StorageClass?): String? = when (value) {
        StorageClass.Standard -> "Standard"
        StorageClass.IA -> "IA"
        StorageClass.Archive -> "Archive"
        StorageClass.ColdArchive -> "ColdArchive"
        StorageClass.DeepColdArchive -> "DeepColdArchive"
        StorageClass.Unknown, null -> null
    }

    fun acl(value: String?): Acl = when (value?.trim()?.lowercase(Locale.US)) {
        "private" -> Acl.Private
        "public-read" -> Acl.PublicRead
        "public-read-write" -> Acl.PublicReadWrite
        "default" -> Acl.Default
        else -> Acl.Unknown
    }

    fun isArchiveLike(sc: StorageClass) =
        sc == StorageClass.Archive || sc == StorageClass.ColdArchive || sc == StorageClass.DeepColdArchive

    private fun Map<String, String>.ci(name: String): String? =
        entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    /** ObjectMeta from HEAD response headers. */
    fun objectMeta(key: String, headers: Map<String, String>): ObjectMeta {
        val sc = storageClass(headers.ci("x-oss-storage-class"))
        val restore = headers.ci("x-oss-restore")
        val restored: Boolean? = if (isArchiveLike(sc)) {
            restore != null && restore.replace(" ", "").contains("ongoing-request=\"false\"")
        } else {
            null
        }
        val userMeta = LinkedHashMap<String, String>()
        for ((name, value) in headers) {
            if (name.length > META_PREFIX.length && name.regionMatches(0, META_PREFIX, 0, META_PREFIX.length, ignoreCase = true)) {
                userMeta[name.substring(META_PREFIX.length).lowercase(Locale.US)] = value
            }
        }
        return ObjectMeta(
            key = key,
            size = headers.ci("Content-Length")?.trim()?.toLongOrNull() ?: 0L,
            contentType = headers.ci("Content-Type"),
            lastModifiedMillis = headers.ci("Last-Modified")?.let { ClockSkew.parseRfc822(it) },
            eTag = headers.ci("ETag")?.trim()?.trim('"'),
            crc64 = headers.ci(CRC64_HEADER),
            storageClass = sc,
            userMeta = userMeta,
            restored = restored,
        )
    }

    fun crc64(headers: Map<String, String>?): String? = headers?.ci(CRC64_HEADER)

    fun header(headers: Map<String, String>?, name: String): String? = headers?.ci(name)

    /** One SDK object summary, as plain values. */
    data class RawObject(val key: String, val size: Long, val lastModifiedMillis: Long?, val eTag: String?, val storageClass: String?)

    /**
     * ListObjects (V1) page -> [ListPage]. Folders are the common prefixes; the zero-byte folder
     * marker equal to [prefix] itself is dropped. The marker of the next page is NextMarker, or the
     * last key / prefix returned when OSS omits it.
     */
    fun listPage(
        prefix: String,
        commonPrefixes: List<String>,
        objects: List<RawObject>,
        truncated: Boolean,
        nextMarker: String?,
    ): ListPage {
        val entries = objects
            .filterNot { prefix.isNotEmpty() && it.key == prefix && it.size == 0L }
            .map { ObjectEntry(it.key, it.size, it.lastModifiedMillis, it.eTag?.trim('"'), storageClass(it.storageClass)) }
        val next = if (truncated) {
            nextMarker?.takeIf { it.isNotEmpty() }
                ?: (objects.map { it.key } + commonPrefixes).maxOrNull()
        } else {
            null
        }
        return ListPage(folders = commonPrefixes.filter { it != prefix }, objects = entries, nextContinuationToken = next)
    }

    /** Adaptive multipart part size: about 1000 parts, rounded to MiB, within 1..8 MiB. */
    fun partSize(totalBytes: Long, requested: Long?): Long {
        if (requested != null) return requested.coerceIn(MIN_PART, MAX_PART_LIMIT)
        val mib = 1024L * 1024
        val target = (totalBytes + 999) / 1000
        return ((target + mib - 1) / mib * mib).coerceIn(1 * mib, 8 * mib)
    }

    const val MIN_PART = 100L * 1024
    private const val MAX_PART_LIMIT = 1024L * 1024 * 1024 // int-sized for the SDK; OSS caps parts at 5 GB
    const val META_PREFIX = "x-oss-meta-"
    const val CRC64_HEADER = "x-oss-hash-crc64ecma"
}
