package app.yunxia.core.oss.internal

import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.EndpointMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PresignTest {
    private val bucket = BucketRef("photos-prod", "cn-hangzhou")
    private val ak = SigningCredentials("LTAI5tTestKey", "testSecret", null)
    private val sts = SigningCredentials("STS.NUtest", "stsSecret", "tok/en+=")
    private val now = 1_733_197_460_000L // 2024-12-03T03:44:20Z

    private fun presign(
        key: String = "dir/IMG 2041.jpg",
        expires: Long = 3600,
        process: String? = null,
        domain: String? = null,
        creds: SigningCredentials = ak,
        mode: EndpointMode = EndpointMode.Public,
        b: BucketRef = bucket,
        nowMillis: Long = now,
    ) = OssPresigner.presignGet(b, key, expires, process, domain, creds, nowMillis, mode)

    @Test
    fun urlShape_hostPathAndParameters() {
        val url = presign()
        assertTrue(url, url.startsWith("https://photos-prod.oss-cn-hangzhou.aliyuncs.com/dir/IMG%202041.jpg?"))
        val q = queryOf(url)
        assertEquals("OSS4-HMAC-SHA256", q["x-oss-signature-version"])
        assertEquals("LTAI5tTestKey/20241203/cn-hangzhou/oss/aliyun_v4_request", q["x-oss-credential"])
        assertEquals("20241203T034420Z", q["x-oss-date"])
        assertEquals("3600", q["x-oss-expires"])
        assertEquals(64, q["x-oss-signature"]!!.length)
        assertFalse(q.containsKey("x-oss-security-token"))
        // Slashes in the credential are percent-encoded in the URL, as the docs require.
        assertTrue(url.contains("x-oss-credential=LTAI5tTestKey%2F20241203%2Fcn-hangzhou%2Foss%2Faliyun_v4_request"))
        assertTrue(url.endsWith("x-oss-signature=" + q["x-oss-signature"]))
    }

    @Test
    fun signatureMatchesIndependentCanonicalRequest() {
        val url = presign(process = "image/resize,w_256")
        val q = queryOf(url)
        val canonical = "GET\n" +
            "/photos-prod/dir/IMG%202041.jpg\n" +
            "x-oss-credential=LTAI5tTestKey%2F20241203%2Fcn-hangzhou%2Foss%2Faliyun_v4_request" +
            "&x-oss-date=20241203T034420Z&x-oss-expires=3600" +
            "&x-oss-process=image%2Fresize%2Cw_256" +
            "&x-oss-signature-version=OSS4-HMAC-SHA256\n" +
            "\n" +
            "\n" +
            "UNSIGNED-PAYLOAD"
        val sts = OssV4Signer.stringToSign("20241203T034420Z", "20241203/cn-hangzhou/oss/aliyun_v4_request", canonical)
        val expected = OssV4Signer.signature(OssV4Signer.signingKey("testSecret", "20241203", "cn-hangzhou"), sts)
        assertEquals(expected, q["x-oss-signature"])
        assertEquals("image/resize,w_256", q["x-oss-process"])
    }

    @Test
    fun stsTokenIsIncludedAndSigned() {
        val q = queryOf(presign(creds = sts))
        assertEquals("tok/en+=", q["x-oss-security-token"])
        val withoutToken = queryOf(presign(creds = sts.copy(securityToken = null)))
        assertTrue(q["x-oss-signature"] != withoutToken["x-oss-signature"])
    }

    @Test
    fun customDomainUsesDomainHostAndSameSignature() {
        val plain = presign()
        val cname = presign(domain = "https://img.example.com/")
        assertTrue(cname, cname.startsWith("https://img.example.com/dir/IMG%202041.jpg?"))
        // The V4 canonical URI is /bucket/key whatever the host, so the signature is unchanged.
        assertEquals(queryOf(plain)["x-oss-signature"], queryOf(cname)["x-oss-signature"])
    }

    @Test
    fun accelerateModeUsesAccelerateHostButBucketRegionForSigning() {
        val url = presign(mode = EndpointMode.Accelerate)
        assertTrue(url, url.startsWith("https://photos-prod.oss-accelerate.aliyuncs.com/"))
        assertEquals("LTAI5tTestKey/20241203/cn-hangzhou/oss/aliyun_v4_request", queryOf(url)["x-oss-credential"])
    }

    @Test
    fun expiryBoundsEnforced() {
        assertThrows(IllegalArgumentException::class.java) { presign(expires = 0) }
        assertThrows(IllegalArgumentException::class.java) { presign(expires = 604_801) }
        assertEquals("1", queryOf(presign(expires = 1))["x-oss-expires"])
        assertEquals("604800", queryOf(presign(expires = 604_800))["x-oss-expires"])
    }

    @Test
    fun regionWithOssPrefixIsNormalized() {
        val url = presign(b = BucketRef("b1", "oss-cn-beijing"))
        assertTrue(url.startsWith("https://b1.oss-cn-beijing.aliyuncs.com/"))
        assertEquals("LTAI5tTestKey/20241203/cn-beijing/oss/aliyun_v4_request", queryOf(url)["x-oss-credential"])
    }

    @Test
    fun keyEncodingPerSegment() {
        val url = presign(key = "a/b c/d#e?f%g+h~i/中")
        assertTrue(url, url.startsWith("https://photos-prod.oss-cn-hangzhou.aliyuncs.com/a/b%20c/d%23e%3Ff%25g%2Bh~i/%E4%B8%AD?"))
    }

    @Test
    fun publicUrl_noQuery() {
        assertEquals(
            "https://photos-prod.oss-cn-hangzhou.aliyuncs.com/dir/IMG%202041.jpg",
            OssPresigner.publicUrl(bucket, "dir/IMG 2041.jpg", null, EndpointMode.Public),
        )
        assertEquals(
            "https://cdn.example.com/x.png",
            OssPresigner.publicUrl(bucket, "x.png", "cdn.example.com", EndpointMode.Public),
        )
    }

    @Test
    fun clockOffsetShiftsSigningTime() {
        val clock = ClockSkew(deviceClock = { now })
        clock.updateFromServerTime(now + 20 * 60_000L) // server 20 minutes ahead
        assertEquals(20 * 60_000L, clock.offsetMillis)
        val q = queryOf(presign(nowMillis = clock.now()))
        assertEquals("20241203T040420Z", q["x-oss-date"])
    }
}
