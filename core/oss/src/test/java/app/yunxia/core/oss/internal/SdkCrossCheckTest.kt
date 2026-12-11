package app.yunxia.core.oss.internal

import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.EndpointMode
import com.alibaba.sdk.android.oss.common.HttpMethod
import com.alibaba.sdk.android.oss.common.auth.OSSStsTokenCredentialProvider
import com.alibaba.sdk.android.oss.internal.RequestMessage
import com.alibaba.sdk.android.oss.signer.OSSSignerBase
import com.alibaba.sdk.android.oss.signer.OSSSignerParams
import com.alibaba.sdk.android.oss.signer.SignVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.net.URI

/**
 * Cross-checks our signer against the official SDK's OSSV4Signer (2.9.21), which runs on the JVM:
 * same inputs and time must give the same signature.
 */
class SdkCrossCheckTest {
    private val ak = "LTAI5tCrossCheckId"
    private val sk = "crossCheckSecret/+="
    private val token = "CAIS-sts-token+/="

    private fun sdkPresign(bucket: String, key: String, region: String, expires: Long, params: Map<String, String>, sts: Boolean): Map<String, String> {
        val msg = RequestMessage()
        msg.endpoint = URI("https://oss-$region.aliyuncs.com")
        msg.method = HttpMethod.GET
        msg.bucketName = bucket
        msg.objectKey = key
        params.forEach { (k, v) -> msg.parameters[k] = v }
        msg.isUseUrlSignature = true
        val provider = if (sts) {
            OSSStsTokenCredentialProvider(ak, sk, token)
        } else {
            object : OSSStsTokenCredentialProvider(ak, sk, "x") {
                override fun getFederationToken() =
                    com.alibaba.sdk.android.oss.common.auth.OSSFederationToken(ak, sk, null, Long.MAX_VALUE)
            }
        }
        val sp = OSSSignerParams("/$bucket/$key", provider).apply {
            product = "oss"
            this.region = region
            expiration = expires
        }
        OSSSignerBase.createRequestPresigner(SignVersion.V4, sp).presign(msg)
        return msg.parameters
    }

    private fun ours(bucket: String, key: String, region: String, expires: Long, process: String?, sts: Boolean, sdkDate: String): Map<String, String?> {
        val now = ClockSkew.parseIso8601(sdkDate)!!
        val url = OssPresigner.presignGet(
            BucketRef(bucket, region), key, expires, process, null,
            SigningCredentials(ak, sk, if (sts) token else null), now, EndpointMode.Public,
        )
        return queryOf(url)
    }

    @Test
    fun presign_matchesSdk_plainKey() = check("examplebucket", "exampleobject.txt", null, sts = false)

    @Test
    fun presign_matchesSdk_unicodeAndReservedCharsWithProcessAndSts() =
        check("my-bucket", "photos/2024 12/中文 a+b~*(1)&=.jpg", "image/resize,m_lfit,w_256/format,webp", sts = true)

    private fun check(bucket: String, key: String, process: String?, sts: Boolean) {
        val params = if (process != null) mapOf("x-oss-process" to process) else emptyMap()
        val sdk = sdkPresign(bucket, key, "cn-shanghai", 3600, params, sts)
        val sdkDate = sdk.getValue("x-oss-date")
        val mine = ours(bucket, key, "cn-shanghai", 3600, process, sts, sdkDate)
        assertEquals(sdk["x-oss-credential"], mine["x-oss-credential"])
        assertEquals(sdk["x-oss-expires"], mine["x-oss-expires"])
        assertEquals(sdk["x-oss-signature-version"], mine["x-oss-signature-version"])
        assertEquals(sdk["x-oss-security-token"], mine["x-oss-security-token"])
        assertNotNull(sdk["x-oss-signature"])
        assertEquals(sdk["x-oss-signature"], mine["x-oss-signature"])
    }

    @Test
    fun headerSigning_canonicalizationMatchesSdk() {
        val msg = RequestMessage()
        msg.endpoint = URI("https://oss-cn-hangzhou.aliyuncs.com")
        msg.method = HttpMethod.PUT
        msg.bucketName = "bkt"
        msg.objectKey = "dir/a b+c.bin"
        msg.parameters["partNumber"] = "3"
        msg.parameters["uploadId"] = "ABC*DEF"
        msg.headers["Content-Type"] = "application/octet-stream"
        msg.headers["x-oss-forbid-overwrite"] = "true"
        msg.headers["X-Oss-Meta-Owner"] = " alice "
        msg.headers["User-Agent"] = "ignored"
        val sp = OSSSignerParams("/bkt/dir/a b+c.bin", OSSStsTokenCredentialProvider(ak, sk, token)).apply {
            product = "oss"
            region = "cn-hangzhou"
        }
        OSSSignerBase.createRequestSigner(SignVersion.V4, sp).sign(msg)
        val auth = msg.headers.getValue("Authorization")
        val dateTime = msg.headers.getValue("Date") // the SDK puts the ISO-8601 time into Date
        val signed = msg.headers.filterKeys { it != "Authorization" }
        val canonical = OssV4Signer.canonicalRequest(
            "PUT",
            OssV4Signer.canonicalUri("bkt", "dir/a b+c.bin"),
            listOf("partNumber" to "3", "uploadId" to "ABC*DEF"),
            signed,
            emptySet(),
        )
        val date = dateTime.substring(0, 8)
        val sig = OssV4Signer.signature(
            OssV4Signer.signingKey(sk, date, "cn-hangzhou"),
            OssV4Signer.stringToSign(dateTime, OssV4Signer.scope(date, "cn-hangzhou"), canonical),
        )
        assertEquals("OSS4-HMAC-SHA256 Credential=$ak/$date/cn-hangzhou/oss/aliyun_v4_request,Signature=$sig", auth)
    }
}

/** Decoded query parameters of a URL. */
internal fun queryOf(url: String): Map<String, String?> =
    url.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate { part ->
        val k = java.net.URLDecoder.decode(part.substringBefore('='), "UTF-8")
        val v = if ('=' in part) java.net.URLDecoder.decode(part.substringAfter('='), "UTF-8") else null
        k to v
    }
