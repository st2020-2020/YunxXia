package app.yunxia.core.oss.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OssV4SignerTest {

    /**
     * Worked PutObject example from "在Header中包含V4签名"
     * (https://help.aliyun.com/zh/oss/developer-reference/recommend-to-use-signature-version-4).
     */
    private val docHeaders = mapOf(
        "Content-Disposition" to "attachment",
        "Content-Length" to "3",
        "Content-MD5" to "ICy5YqxZB1uWSwcVLSNLcA==",
        "Content-Type" to "text/plain",
        "x-oss-content-sha256" to "UNSIGNED-PAYLOAD",
        "x-oss-date" to "20250411T064124Z",
    )
    private val docAdditional = setOf("content-disposition", "content-length")

    private val docCanonical = "PUT\n" +
        "/examplebucket/exampleobject\n" +
        "\n" +
        "content-disposition:attachment\n" +
        "content-length:3\n" +
        "content-md5:ICy5YqxZB1uWSwcVLSNLcA==\n" +
        "content-type:text/plain\n" +
        "x-oss-content-sha256:UNSIGNED-PAYLOAD\n" +
        "x-oss-date:20250411T064124Z\n" +
        "\n" +
        "content-disposition;content-length\n" +
        "UNSIGNED-PAYLOAD"

    @Test
    fun docExample_canonicalRequestMatchesDocs() {
        val additional = OssV4Signer.resolveAdditional(docHeaders, docAdditional)
        assertEquals(listOf("content-disposition", "content-length"), additional.toList())
        val canonical = OssV4Signer.canonicalRequest(
            "PUT",
            OssV4Signer.canonicalUri("examplebucket", "exampleobject"),
            emptyList(),
            docHeaders,
            additional,
        )
        assertEquals(docCanonical, canonical)
        // Hash printed in the docs' string to sign.
        assertEquals("c46d96390bdbc2d739ac9363293ae9d710b14e48081fcb22cd8ad54b63136eca", OssV4Signer.sha256Hex(canonical))
    }

    @Test
    fun docExample_stringToSignAndSignature() {
        val sts = OssV4Signer.stringToSign(
            "20250411T064124Z",
            OssV4Signer.scope("20250411", "cn-hangzhou"),
            docCanonical,
        )
        assertEquals(
            "OSS4-HMAC-SHA256\n20250411T064124Z\n20250411/cn-hangzhou/oss/aliyun_v4_request\n" +
                "c46d96390bdbc2d739ac9363293ae9d710b14e48081fcb22cd8ad54b63136eca",
            sts,
        )
        // The docs print the signing key (their real secret is not published) and the signature.
        val docKey = "3543b7686e65eda71e5e5ca19d548d78423c37e8ddba4dc9d83f90228b457c76".hexToBytes()
        assertEquals("053edbf550ebd239b32a9cdfd93b0b2b3f2d223083aa61f75e9ac16856d61f23", OssV4Signer.signature(docKey, sts))
    }

    @Test
    fun signingKeyChain_startsWithAliyunV4PlusSecret() {
        // Independently computed: HMAC chain over "aliyun_v4yourAccessKeySecret", 20250411, cn-hangzhou, oss, aliyun_v4_request.
        val key = OssV4Signer.signingKey("yourAccessKeySecret", "20250411", "cn-hangzhou")
        assertEquals("8a01ff4efcc65ca2cbc75375045c61ab5f3fa8b9a2d84f0add27ef16a25feb3c", OssV4Signer.hex(key))
    }

    @Test
    fun uriEncode_rfc3986() {
        assertEquals("a%20b%2Bc%2A~-_.%2F", OssEncoding.uriEncode("a b+c*~-_./"))
        assertEquals("dir/sub%20dir/%E4%B8%AD%E6%96%87.jpg", OssEncoding.encodeKey("dir/sub dir/中文.jpg"))
        assertEquals("a%3Fb%23c%25d%26e%3Df", OssEncoding.encodeKey("a?b#c%d&e=f"))
        assertEquals("%E2%9C%93", OssEncoding.uriEncode("✓"))
        assertEquals("dir//x", OssEncoding.encodeKey("dir//x"))
    }

    @Test
    fun canonicalUri_variants() {
        assertEquals("/", OssV4Signer.canonicalUri(null, null))
        assertEquals("/examplebucket/", OssV4Signer.canonicalUri("examplebucket", null))
        assertEquals("/b/a%20b/c%2Bd.txt", OssV4Signer.canonicalUri("b", "a b/c+d.txt"))
    }

    @Test
    fun canonicalQuery_encodesSortsAndKeepsBareNames() {
        val q = OssV4Signer.canonicalQuery(
            listOf(
                "uploadId" to "0004B999EF5A239BB9138C6227D6****",
                "partNumber" to "1",
                "acl" to null,
                "x-oss-process" to "image/resize,w_100",
                "empty" to "",
            ),
        )
        assertEquals(
            "acl&empty&partNumber=1&uploadId=0004B999EF5A239BB9138C6227D6%2A%2A%2A%2A&x-oss-process=image%2Fresize%2Cw_100",
            q,
        )
    }

    @Test
    fun canonicalHeaders_onlySignedHeadersLowercasedTrimmedSorted() {
        val h = OssV4Signer.canonicalHeaders(
            mapOf(
                "X-OSS-Meta-Author" to "  alice ",
                "Content-Type" to "image/jpeg",
                "User-Agent" to "test",
                "Host" to "b.oss-cn-hangzhou.aliyuncs.com",
                "x-oss-date" to "20240101T000000Z",
            ),
            emptySet(),
        )
        assertEquals("content-type:image/jpeg\nx-oss-date:20240101T000000Z\nx-oss-meta-author:alice\n", h)
    }

    @Test
    fun signHeaders_addsDateSha256TokenAndAuthorization() {
        val headers = linkedMapOf("Content-Type" to "application/octet-stream")
        val creds = SigningCredentials("STS.testid", "testsecret", "token-123")
        val now = 1_733_197_460_000L // 2024-12-03T03:44:20Z
        val auth = OssV4Signer.signHeaders("PUT", "bkt", "a.txt", "cn-hangzhou", emptyList(), headers, creds, now)
        assertEquals("20241203T034420Z", headers["x-oss-date"])
        assertEquals("UNSIGNED-PAYLOAD", headers["x-oss-content-sha256"])
        assertEquals("token-123", headers["x-oss-security-token"])
        assertTrue(auth.startsWith("OSS4-HMAC-SHA256 Credential=STS.testid/20241203/cn-hangzhou/oss/aliyun_v4_request,Signature="))
        // Recompute independently from the canonical pieces.
        val canonical = OssV4Signer.canonicalRequest(
            "PUT", "/bkt/a.txt", emptyList(), headers.filterKeys { it != "Authorization" }, emptySet(),
        )
        val sts = OssV4Signer.stringToSign("20241203T034420Z", "20241203/cn-hangzhou/oss/aliyun_v4_request", canonical)
        val sig = OssV4Signer.signature(OssV4Signer.signingKey("testsecret", "20241203", "cn-hangzhou"), sts)
        assertTrue(auth.endsWith(",Signature=$sig"))
        assertEquals(64, sig.length)
    }

    @Test
    fun signHeaders_withoutTokenHasNoTokenHeader() {
        val headers = linkedMapOf<String, String>()
        OssV4Signer.signHeaders("GET", null, null, "cn-beijing", emptyList(), headers, SigningCredentials("ak", "sk", null), 0L)
        assertTrue("x-oss-security-token" !in headers)
        assertEquals("19700101T000000Z", headers["x-oss-date"])
    }
}

internal fun String.hexToBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
