package app.yunxia.core.data.internal.bucket

import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.OssGateway
import kotlinx.coroutines.CancellationException

/** No cached bucket fallback: a file may override the bucket in either direction. */
internal suspend fun OssGateway.effectiveObjectAcl(bucket: BucketRef, key: String): Acl? =
    resolveObjectAcl({ getObjectAcl(bucket, key) }, { getBucketAcl(bucket) })

internal suspend fun resolveObjectAcl(readObject: suspend () -> Acl, readBucket: suspend () -> Acl): Acl? =
    try {
        val acl = readObject()
        val effective = if (acl == Acl.Default) readBucket() else acl
        effective.takeUnless { it == Acl.Default || it == Acl.Unknown }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Missing GetObjectAcl/GetBucketAcl and network failures do not block signed links.
        null
    }

internal fun Acl?.isPublic() = this == Acl.PublicRead || this == Acl.PublicReadWrite
