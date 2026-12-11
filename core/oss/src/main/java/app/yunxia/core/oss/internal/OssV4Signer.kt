package app.yunxia.core.oss.internal

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Credentials resolved for one request. [securityToken] is non-null for STS. */
internal data class SigningCredentials(
    val accessKeyId: String,
    val accessKeySecret: String,
    val securityToken: String?,
)

/** RFC 3986 percent-encoding as OSS V4 expects it (UriEncode in the OSS docs). */
internal object OssEncoding {
    private const val HEX = "0123456789ABCDEF"

    private fun isUnreserved(b: Int): Boolean =
        (b in 'A'.code..'Z'.code) || (b in 'a'.code..'z'.code) || (b in '0'.code..'9'.code) ||
            b == '-'.code || b == '_'.code || b == '.'.code || b == '~'.code

    /** Encodes every byte except A-Z a-z 0-9 - _ . ~ (and '/' when [keepSlash]). Space becomes %20. */
    fun uriEncode(value: String, keepSlash: Boolean = false): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(bytes.size + 16)
        for (raw in bytes) {
            val b = raw.toInt() and 0xFF
            if (isUnreserved(b) || (keepSlash && b == '/'.code)) {
                sb.append(b.toChar())
            } else {
                sb.append('%').append(HEX[b ushr 4]).append(HEX[b and 0x0F])
            }
        }
        return sb.toString()
    }

    /** Object key as a URL path: each segment encoded, '/' kept. */
    fun encodeKey(key: String): String = uriEncode(key, keepSlash = true)
}

/**
 * Signature Version 4 for OSS (OSS4-HMAC-SHA256), following
 * https://help.aliyun.com/zh/oss/developer-reference/recommend-to-use-signature-version-4 and
 * https://help.aliyun.com/zh/oss/developer-reference/add-signatures-to-urls .
 *
 * Pure functions; the caller supplies the (clock-skew corrected) time.
 */
internal object OssV4Signer {
    const val ALGORITHM = "OSS4-HMAC-SHA256"
    const val UNSIGNED_PAYLOAD = "UNSIGNED-PAYLOAD"
    private const val TERMINATOR = "aliyun_v4_request"
    private const val PRODUCT = "oss"

    const val H_DATE = "x-oss-date"
    const val H_CONTENT_SHA256 = "x-oss-content-sha256"
    const val H_SECURITY_TOKEN = "x-oss-security-token"
    const val H_AUTHORIZATION = "Authorization"

    fun formatDateTime(millis: Long): String = utcFormat("yyyyMMdd'T'HHmmss'Z'").format(Date(millis))

    fun formatDate(millis: Long): String = utcFormat("yyyyMMdd").format(Date(millis))

    private fun utcFormat(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun scope(date: String, region: String): String = "$date/$region/$PRODUCT/$TERMINATOR"

    /** "/bucket/key", "/bucket/" or "/", URI-encoded with '/' kept. */
    fun canonicalUri(bucket: String?, key: String?): String {
        val raw = buildString {
            append('/')
            if (!bucket.isNullOrEmpty()) {
                append(bucket).append('/')
                if (!key.isNullOrEmpty()) append(key)
            }
        }
        return OssEncoding.uriEncode(raw, keepSlash = true)
    }

    /**
     * Each name and value is encoded separately, then sorted by encoded name (stable, so repeated
     * names keep their order). A parameter with a null or empty value is written as the name only.
     */
    fun canonicalQuery(params: List<Pair<String, String?>>): String =
        params.map { (k, v) -> OssEncoding.uriEncode(k) to v?.let { OssEncoding.uriEncode(it) } }
            .sortedBy { it.first }
            .joinToString("&") { (k, v) -> if (v.isNullOrEmpty()) k else "$k=$v" }

    private fun isDefaultSigned(lowerName: String): Boolean =
        lowerName == "content-type" || lowerName == "content-md5" || lowerName.startsWith("x-oss-")

    /** Headers that take part in the signature: content-type, content-md5, x-oss-*, plus [additional]. */
    fun canonicalHeaders(headers: Map<String, String>, additional: Set<String>): String {
        val sorted = sortedMapOf<String, String>()
        for ((name, value) in headers) {
            val lower = name.lowercase(Locale.US)
            if (isDefaultSigned(lower) || lower in additional) sorted[lower] = value.trim()
        }
        return buildString { for ((k, v) in sorted) append(k).append(':').append(v).append('\n') }
    }

    /** Lower-cased, sorted additional header names that are actually present and not signed by default. */
    fun resolveAdditional(headers: Map<String, String>, requested: Set<String>): Set<String> {
        val present = headers.keys.map { it.lowercase(Locale.US) }.toSet()
        return requested.map { it.lowercase(Locale.US) }
            .filter { it in present && !isDefaultSigned(it) }
            .toSortedSet()
    }

    fun canonicalRequest(
        method: String,
        canonicalUri: String,
        query: List<Pair<String, String?>>,
        headers: Map<String, String>,
        additional: Set<String>,
        payloadHash: String = UNSIGNED_PAYLOAD,
    ): String = buildString {
        append(method.uppercase(Locale.US)).append('\n')
        append(canonicalUri).append('\n')
        append(canonicalQuery(query)).append('\n')
        append(canonicalHeaders(headers, additional)).append('\n')
        append(additional.joinToString(";")).append('\n')
        append(payloadHash)
    }

    fun stringToSign(dateTime: String, scope: String, canonicalRequest: String): String =
        "$ALGORITHM\n$dateTime\n$scope\n${sha256Hex(canonicalRequest)}"

    fun signingKey(secret: String, date: String, region: String): ByteArray {
        val kDate = hmac(("aliyun_v4$secret").toByteArray(Charsets.UTF_8), date)
        val kRegion = hmac(kDate, region)
        val kService = hmac(kRegion, PRODUCT)
        return hmac(kService, TERMINATOR)
    }

    fun signature(signingKey: ByteArray, stringToSign: String): String = hex(hmac(signingKey, stringToSign))

    /**
     * Signs a header-authenticated request. Adds x-oss-date, x-oss-content-sha256, x-oss-security-token
     * (STS) and Authorization to [headers] (mutated) and returns the Authorization value.
     */
    fun signHeaders(
        method: String,
        bucket: String?,
        key: String?,
        region: String,
        query: List<Pair<String, String?>>,
        headers: MutableMap<String, String>,
        credentials: SigningCredentials,
        nowMillis: Long,
        additionalHeaders: Set<String> = emptySet(),
    ): String {
        val dateTime = formatDateTime(nowMillis)
        val date = formatDate(nowMillis)
        headers[H_DATE] = dateTime
        headers[H_CONTENT_SHA256] = UNSIGNED_PAYLOAD
        if (!credentials.securityToken.isNullOrEmpty()) headers[H_SECURITY_TOKEN] = credentials.securityToken
        val additional = resolveAdditional(headers, additionalHeaders)
        val canonical = canonicalRequest(method, canonicalUri(bucket, key), query, headers, additional)
        val scope = scope(date, region)
        val sig = signature(signingKey(credentials.accessKeySecret, date, region), stringToSign(dateTime, scope, canonical))
        val auth = buildString {
            append(ALGORITHM).append(" Credential=").append(credentials.accessKeyId).append('/').append(scope)
            if (additional.isNotEmpty()) append(",AdditionalHeaders=").append(additional.joinToString(";"))
            append(",Signature=").append(sig)
        }
        headers[H_AUTHORIZATION] = auth
        return auth
    }

    /**
     * Query-string signature (presigned URL). Returns the full query: [extraQuery] first, then the
     * x-oss-* signing parameters, with x-oss-signature last. No headers are signed.
     */
    fun presignQuery(
        method: String,
        bucket: String,
        key: String,
        region: String,
        extraQuery: List<Pair<String, String?>>,
        credentials: SigningCredentials,
        nowMillis: Long,
        expiresSeconds: Long,
    ): List<Pair<String, String?>> {
        val dateTime = formatDateTime(nowMillis)
        val date = formatDate(nowMillis)
        val scope = scope(date, region)
        val query = ArrayList<Pair<String, String?>>(extraQuery)
        query += "x-oss-signature-version" to ALGORITHM
        query += "x-oss-credential" to "${credentials.accessKeyId}/$scope"
        query += "x-oss-date" to dateTime
        query += "x-oss-expires" to expiresSeconds.toString()
        if (!credentials.securityToken.isNullOrEmpty()) query += H_SECURITY_TOKEN to credentials.securityToken
        val canonical = canonicalRequest(method, canonicalUri(bucket, key), query, emptyMap(), emptySet())
        val sig = signature(signingKey(credentials.accessKeySecret, date, region), stringToSign(dateTime, scope, canonical))
        query += "x-oss-signature" to sig
        return query
    }

    fun sha256Hex(s: String): String =
        hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)))

    private fun hmac(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    fun hex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }
}
