package app.yunxia.core.oss.internal

import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.EndpointMode
import app.yunxia.core.oss.OssErrorKind
import app.yunxia.core.oss.OssException
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections

/** Exercises the OkHttp-based operations against a scripted fake server (an interceptor). */
class RestOperationsTest {
    private class Recorded(val request: Request, val body: String)

    private class FakeServer(val handler: (Request, Int) -> Response.Builder) : Interceptor {
        val requests: MutableList<Recorded> = Collections.synchronizedList(ArrayList())
        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            val body = req.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() } ?: ""
            val index = synchronized(requests) { requests += Recorded(req, body); requests.size - 1 }
            return handler(req, index).request(req).protocol(Protocol.HTTP_1_1).message("x").build()
        }
    }

    private fun ok(body: String = "", vararg headers: Pair<String, String>) = Response.Builder().code(200).body(body.toResponseBody()).also { b ->
        headers.forEach { (k, v) -> b.header(k, v) }
    }

    private fun error(code: Int, xml: String, vararg headers: Pair<String, String>) =
        Response.Builder().code(code).body(xml.toResponseBody()).also { b -> headers.forEach { (k, v) -> b.header(k, v) } }

    private val deviceNow = 1_733_197_460_000L // 2024-12-03T03:44:20Z

    private fun setup(server: FakeServer, clock: ClockSkew = ClockSkew(deviceClock = { deviceNow }), retries: Int = 0): Pair<RestOperations, ClockSkew> {
        val ok = OkHttpClient.Builder().addInterceptor(server).build()
        val http = OssHttpClient(ok, { SigningCredentials("LTAI5tTest", "secret", "sts-token") }, clock, retries, "test-agent")
        return RestOperations(http, EndpointMode.Public, "cn-hangzhou") to clock
    }

    private val bucket = BucketRef("bkt", "cn-shanghai")

    @Test
    fun bucketStat_requestIsSignedAndParsed() = runTest {
        val server = FakeServer { _, _ ->
            ok("<?xml version=\"1.0\" encoding=\"UTF-8\"?><BucketStat><Storage>52141756</Storage><ObjectCount>12904</ObjectCount>" +
                "<MultipartUploadCount>2</MultipartUploadCount></BucketStat>")
        }
        val (rest) = setup(server)
        val stat = rest.getBucketStat(bucket)
        assertEquals(52_141_756L, stat.storageBytes)
        assertEquals(12_904L, stat.objectCount)
        val req = server.requests.single().request
        assertEquals("https://bkt.oss-cn-shanghai.aliyuncs.com/?stat", req.url.toString())
        assertEquals("GET", req.method)
        assertEquals("20241203T034420Z", req.header("x-oss-date"))
        assertEquals("UNSIGNED-PAYLOAD", req.header("x-oss-content-sha256"))
        assertEquals("sts-token", req.header("x-oss-security-token"))
        val auth = req.header("Authorization")!!
        assertTrue(auth, auth.startsWith("OSS4-HMAC-SHA256 Credential=LTAI5tTest/20241203/cn-shanghai/oss/aliyun_v4_request,Signature="))
        // Verify the signature from scratch.
        val canonical = "GET\n/bkt/\nstat\n" +
            "x-oss-content-sha256:UNSIGNED-PAYLOAD\nx-oss-date:20241203T034420Z\nx-oss-security-token:sts-token\n\n\nUNSIGNED-PAYLOAD"
        val sig = OssV4Signer.signature(
            OssV4Signer.signingKey("secret", "20241203", "cn-shanghai"),
            OssV4Signer.stringToSign("20241203T034420Z", "20241203/cn-shanghai/oss/aliyun_v4_request", canonical),
        )
        assertTrue(auth.endsWith("Signature=$sig"))
    }

    @Test
    fun errorBody_mappedWithRequestIdStatusAndDeniedAction() = runTest {
        val server = FakeServer { _, _ ->
            error(
                403,
                "<Error><Code>AccessDenied</Code><Message>You have no right to access this bucket.</Message><RequestId>RID-42</RequestId></Error>",
                "x-oss-request-id" to "RID-42",
            )
        }
        val (rest) = setup(server)
        try {
            rest.getBucketStat(bucket)
            fail()
        } catch (e: OssException) {
            assertEquals(OssErrorKind.AccessDenied, e.kind)
            assertEquals("AccessDenied", e.code)
            assertEquals("RID-42", e.requestId)
            assertEquals(403, e.httpStatus)
            assertEquals("oss:GetBucketStat", e.deniedAction)
        }
    }

    @Test
    fun requestTimeTooSkewed_learnsOffsetAndRetriesOnceWithCorrectedDate() = runTest {
        val server = FakeServer { _, i ->
            if (i == 0) {
                error(
                    403,
                    "<Error><Code>RequestTimeTooSkewed</Code><Message>skewed</Message><RequestId>R1</RequestId>" +
                        "<RequestTime>2024-12-03T03:44:20.000Z</RequestTime><ServerTime>2024-12-03T04:44:20.000Z</ServerTime></Error>",
                    "Date" to "Tue, 03 Dec 2024 04:44:20 GMT",
                )
            } else {
                ok("<BucketStat><Storage>1</Storage><ObjectCount>1</ObjectCount></BucketStat>")
            }
        }
        val (rest, clock) = setup(server)
        rest.getBucketStat(bucket)
        assertEquals(3_600_000L, clock.offsetMillis)
        assertEquals(2, server.requests.size)
        assertEquals("20241203T034420Z", server.requests[0].request.header("x-oss-date"))
        assertEquals("20241203T044420Z", server.requests[1].request.header("x-oss-date"))
    }

    @Test
    fun requestTimeTooSkewed_twiceGivesClockSkewError() = runTest {
        val server = FakeServer { _, _ ->
            error(403, "<Error><Code>RequestTimeTooSkewed</Code><ServerTime>2024-12-03T04:44:20.000Z</ServerTime></Error>")
        }
        val (rest) = setup(server)
        try {
            rest.getBucketStat(bucket)
            fail()
        } catch (e: OssException) {
            assertEquals(OssErrorKind.ClockSkew, e.kind)
            assertTrue(e.retryable)
        }
        assertEquals(2, server.requests.size)
    }

    @Test
    fun serverErrorsRetriedUpToMaxRetries() = runTest {
        val server = FakeServer { _, i ->
            if (i < 2) error(503, "<Error><Code>ServiceUnavailable</Code></Error>")
            else ok("<BucketStat><Storage>7</Storage><ObjectCount>3</ObjectCount></BucketStat>")
        }
        val (rest) = setup(server, retries = 2)
        assertEquals(7L, rest.getBucketStat(bucket).storageBytes)
        assertEquals(3, server.requests.size)
    }

    @Test
    fun bucketLocation_directAndViaEndpointHint() = runTest {
        val direct = FakeServer { _, _ -> ok("<?xml version=\"1.0\"?><LocationConstraint>oss-cn-qingdao</LocationConstraint>") }
        assertEquals("cn-qingdao", setup(direct).first.getBucketLocation("bkt"))
        assertEquals("https://bkt.oss-cn-hangzhou.aliyuncs.com/?location", direct.requests.single().request.url.toString())

        val hinted = FakeServer { _, _ ->
            error(403, "<Error><Code>AccessDenied</Code><Message>The bucket you are attempting to access must be addressed using the specified endpoint.</Message>" +
                "<Endpoint>oss-ap-southeast-1.aliyuncs.com</Endpoint></Error>")
        }
        assertEquals("ap-southeast-1", setup(hinted).first.getBucketLocation("bkt"))
    }

    @Test
    fun copyObjectSimple_sendsCopySourceAndForbidOverwrite() = runTest {
        val server = FakeServer { _, _ -> ok("<CopyObjectResult><ETag>\"ABC\"</ETag><LastModified>x</LastModified></CopyObjectResult>") }
        val (rest) = setup(server)
        val etag = rest.copyObjectSimple(bucket, "dir/a b.txt", "dir/中.txt", forbidOverwrite = true)
        assertEquals("ABC", etag)
        val req = server.requests.single().request
        assertEquals("PUT", req.method)
        assertEquals("/dir/%E4%B8%AD.txt", req.url.encodedPath)
        assertEquals("/bkt/dir/a%20b.txt", req.header("x-oss-copy-source"))
        assertEquals("true", req.header("x-oss-forbid-overwrite"))
    }

    @Test
    fun copyObjectSimple_fileAlreadyExists() = runTest {
        val server = FakeServer { _, _ -> error(409, "<Error><Code>FileAlreadyExists</Code><Message>The object you specified already exists.</Message></Error>") }
        val (rest) = setup(server)
        try {
            rest.copyObjectSimple(bucket, "a", "b", forbidOverwrite = true)
            fail()
        } catch (e: OssException) {
            assertEquals(OssErrorKind.ObjectAlreadyExists, e.kind)
            assertNull(e.deniedAction)
        }
    }

    @Test
    fun copyObjectMultipart_initiatePartsComplete() = runTest {
        val size = 2L * RestOperations.MIN_COPY_PART + 5
        val server = FakeServer { req, _ ->
            val q = req.url.query ?: ""
            when {
                req.method == "POST" && q == "uploads" ->
                    ok("<InitiateMultipartUploadResult><Bucket>bkt</Bucket><Key>big.bin</Key><UploadId>UPLOAD1</UploadId></InitiateMultipartUploadResult>")
                req.method == "PUT" -> {
                    val n = req.url.queryParameter("partNumber")
                    ok("<CopyPartResult><ETag>\"E$n\"</ETag></CopyPartResult>", "ETag" to "\"E$n\"")
                }
                req.method == "POST" -> ok("<CompleteMultipartUploadResult><ETag>\"F\"</ETag></CompleteMultipartUploadResult>")
                else -> error(400, "<Error><Code>Unexpected</Code></Error>")
            }
        }
        val (rest) = setup(server)
        val progress = Collections.synchronizedList(ArrayList<Long>())
        rest.copyObjectMultipart(
            bucket, "src.bin", "big.bin", size,
            mapOf("Content-Type" to "video/mp4", "x-oss-meta-author" to "alice", "x-oss-request-id" to "r"),
            forbidOverwrite = true,
        ) { done, _ -> progress += done }

        val init = server.requests.first().request
        assertEquals("video/mp4", init.header("Content-Type"))
        assertEquals("alice", init.header("x-oss-meta-author"))
        assertEquals("true", init.header("x-oss-forbid-overwrite"))
        assertNull(init.header("x-oss-request-id"))

        val parts = server.requests.filter { it.request.method == "PUT" }.map { it.request }.sortedBy { it.url.queryParameter("partNumber") }
        assertEquals(3, parts.size)
        assertEquals("bytes=0-${RestOperations.MIN_COPY_PART - 1}", parts[0].header("x-oss-copy-source-range"))
        assertEquals("bytes=${2 * RestOperations.MIN_COPY_PART}-${size - 1}", parts[2].header("x-oss-copy-source-range"))
        assertTrue(parts.all { it.url.queryParameter("uploadId") == "UPLOAD1" && it.header("x-oss-copy-source") == "/bkt/src.bin" })

        val complete = server.requests.last()
        assertEquals("uploadId=UPLOAD1", complete.request.url.query)
        assertEquals("true", complete.request.header("x-oss-forbid-overwrite"))
        assertEquals(
            "<CompleteMultipartUpload><Part><PartNumber>1</PartNumber><ETag>&quot;E1&quot;</ETag></Part>" +
                "<Part><PartNumber>2</PartNumber><ETag>&quot;E2&quot;</ETag></Part>" +
                "<Part><PartNumber>3</PartNumber><ETag>&quot;E3&quot;</ETag></Part></CompleteMultipartUpload>",
            complete.body,
        )
        assertEquals(size, progress.last())
    }

    @Test
    fun copyObjectMultipart_abortsOnFailure() = runTest {
        val size = 2L * RestOperations.MIN_COPY_PART
        val server = FakeServer { req, _ ->
            when {
                req.method == "POST" -> ok("<InitiateMultipartUploadResult><UploadId>U2</UploadId></InitiateMultipartUploadResult>")
                req.method == "PUT" -> error(403, "<Error><Code>AccessDenied</Code><Message>denied</Message></Error>")
                req.method == "DELETE" -> Response.Builder().code(204).body("".toResponseBody())
                else -> error(400, "<Error/>")
            }
        }
        val (rest) = setup(server)
        try {
            rest.copyObjectMultipart(bucket, "s", "t", size, emptyMap(), false, null)
            fail()
        } catch (e: OssException) {
            assertEquals(OssErrorKind.AccessDenied, e.kind)
            assertEquals("oss:PutObject", e.deniedAction)
        }
        val abort = server.requests.last().request
        assertEquals("DELETE", abort.method)
        assertEquals("uploadId=U2", abort.url.query)
    }

    @Test
    fun planCopyParts_coversWholeObjectWithinPartLimit() {
        val size = 700L * 1024 * 1024 * 1024 // 700 GB
        val parts = RestOperations.planCopyParts(size)
        assertTrue(parts.size <= RestOperations.MAX_PARTS)
        assertEquals(0L, parts.first().first)
        assertEquals(size - 1, parts.last().last)
        assertEquals(size, parts.sumOf { it.length })
    }
}
