package app.yunxia.core.oss.internal

import app.yunxia.core.oss.EndpointMode

/** Host names and URLs for OSS public endpoints. */
internal object OssEndpoints {
    const val MAX_PRESIGN_EXPIRES = 604_800L

    /** Region endpoint host, e.g. "oss-cn-hangzhou.aliyuncs.com" (or the global accelerate endpoint). */
    fun endpointHost(region: String, mode: EndpointMode): String = when (mode) {
        EndpointMode.Accelerate -> "oss-accelerate.aliyuncs.com"
        EndpointMode.Public -> "oss-${normalizeRegion(region)}.aliyuncs.com"
    }

    /** Public region endpoint; used for account-level calls and GetBucketLocation regardless of mode. */
    fun publicEndpointHost(region: String): String = endpointHost(region, EndpointMode.Public)

    fun bucketHost(bucket: String, region: String, mode: EndpointMode): String =
        "$bucket.${endpointHost(region, mode)}"

    /** "oss-cn-hangzhou" or "oss-cn-hangzhou.aliyuncs.com" -> "cn-hangzhou". */
    fun normalizeRegion(region: String): String {
        var r = region.trim()
        if (r.endsWith(".aliyuncs.com")) r = r.removeSuffix(".aliyuncs.com")
        if (r.startsWith("oss-")) r = r.removePrefix("oss-")
        // Internal endpoints ("cn-hangzhou-internal") sign with the plain region id.
        return r.removeSuffix("-internal")
    }

    /** "img.example.com", "https://img.example.com/" -> "img.example.com". Null when blank. */
    fun normalizeDomain(domain: String?): String? {
        if (domain.isNullOrBlank()) return null
        var d = domain.trim()
        val scheme = d.indexOf("://")
        if (scheme >= 0) d = d.substring(scheme + 3)
        d = d.trimEnd('/')
        return d.ifEmpty { null }
    }

    fun objectUrl(host: String, key: String, query: List<Pair<String, String?>> = emptyList()): String = buildString {
        append("https://").append(host).append('/').append(OssEncoding.encodeKey(key))
        if (query.isNotEmpty()) append('?').append(queryString(query))
    }

    /** Query string with every name and value percent-encoded (so "/" in x-oss-credential becomes %2F). */
    fun queryString(query: List<Pair<String, String?>>): String = query.joinToString("&") { (k, v) ->
        if (v == null) OssEncoding.uriEncode(k) else OssEncoding.uriEncode(k) + "=" + OssEncoding.uriEncode(v)
    }

    fun requireValidExpiry(expiresInSeconds: Long) {
        require(expiresInSeconds in 1..MAX_PRESIGN_EXPIRES) {
            "expiresInSeconds must be within 1..$MAX_PRESIGN_EXPIRES, was $expiresInSeconds"
        }
    }
}
