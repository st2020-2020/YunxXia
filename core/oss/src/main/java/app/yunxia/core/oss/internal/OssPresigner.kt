package app.yunxia.core.oss.internal

import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.EndpointMode

/**
 * Presigned and public object URLs. Our own V4 signer is used (not the SDK's) so the result is a
 * pure function of its inputs: testable, uses the gateway's clock offset, and works for CNAME
 * domains without a per-domain SDK client.
 */
internal object OssPresigner {
    fun presignGet(
        bucket: BucketRef,
        key: String,
        expiresInSeconds: Long,
        process: String?,
        customDomain: String?,
        credentials: SigningCredentials,
        nowMillis: Long,
        mode: EndpointMode,
    ): String {
        OssEndpoints.requireValidExpiry(expiresInSeconds)
        require(key.isNotEmpty()) { "key must not be empty" }
        val region = OssEndpoints.normalizeRegion(bucket.region)
        val extra = process?.trim()?.takeIf { it.isNotEmpty() }?.let { listOf("x-oss-process" to it) } ?: emptyList()
        val query = OssV4Signer.presignQuery(
            method = "GET",
            bucket = bucket.name,
            key = key,
            region = region,
            extraQuery = extra,
            credentials = credentials,
            nowMillis = nowMillis,
            expiresSeconds = expiresInSeconds,
        )
        return OssEndpoints.objectUrl(host(bucket, customDomain, mode), key, query)
    }

    fun publicUrl(bucket: BucketRef, key: String, customDomain: String?, mode: EndpointMode): String =
        OssEndpoints.objectUrl(host(bucket, customDomain, mode), key)

    private fun host(bucket: BucketRef, customDomain: String?, mode: EndpointMode): String =
        OssEndpoints.normalizeDomain(customDomain) ?: OssEndpoints.bucketHost(bucket.name, bucket.region, mode)
}
