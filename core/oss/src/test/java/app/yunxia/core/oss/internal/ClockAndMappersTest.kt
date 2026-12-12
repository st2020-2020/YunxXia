package app.yunxia.core.oss.internal

import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.SdkOssGateway
import app.yunxia.core.oss.StorageClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockSkewTest {
    @Test
    fun parseServerTime_prefersBodyServerTime() {
        val body = "<Error><Code>RequestTimeTooSkewed</Code><RequestTime>2024-12-03T02:00:00.000Z</RequestTime>" +
            "<ServerTime>2024-12-03T03:44:20.000Z</ServerTime></Error>"
        assertEquals(1_733_197_460_000L, ClockSkew.parseServerTime("Tue, 03 Dec 2024 00:00:00 GMT", body))
    }

    @Test
    fun parseServerTime_fallsBackToDateHeader() {
        assertEquals(1_733_197_460_000L, ClockSkew.parseServerTime("Tue, 03 Dec 2024 03:44:20 GMT", "<Error/>"))
        assertEquals(1_733_197_460_000L, ClockSkew.parseServerTime("Tue, 03 Dec 2024 03:44:20 GMT", null))
        assertNull(ClockSkew.parseServerTime("garbage", null))
    }

    @Test
    fun offsetIsServerMinusDeviceAndPushedToSdkHook() {
        var device = 1_000_000L
        var hook: Long? = null
        val clock = ClockSkew(deviceClock = { device }, sdkHook = { hook = it })
        clock.updateFromServerTime(device - 30 * 60_000L)
        assertEquals(-30 * 60_000L, clock.offsetMillis)
        assertEquals(device - 30 * 60_000L, hook)
        device += 5_000
        assertEquals(device - 30 * 60_000L, clock.now())
    }

    @Test
    fun syncFromSdkIgnoresJitter() {
        var sdk = 400L
        val clock = ClockSkew(sdkOffset = { sdk })
        clock.syncFromSdk()
        assertEquals(0L, clock.offsetMillis)
        sdk = 120_000L
        clock.syncFromSdk()
        assertEquals(120_000L, clock.offsetMillis)
    }

    @Test
    fun skewedSigningUsesCorrectedTime() {
        val device = 1_733_197_460_000L // 03:44:20Z
        val clock = ClockSkew(deviceClock = { device })
        clock.setOffset(-3_600_000L)
        val headers = linkedMapOf<String, String>()
        OssV4Signer.signHeaders("GET", "b", null, "cn-hangzhou", emptyList(), headers, SigningCredentials("a", "s", null), clock.now())
        assertEquals("20241203T024420Z", headers["x-oss-date"])
    }
}

class OssMappersTest {
    @Test
    fun objectMetaFromHeaders() {
        val meta = OssMappers.objectMeta(
            "a/b.jpg",
            mapOf(
                "Content-Length" to "1887436",
                "Content-Type" to "image/jpeg",
                "Last-Modified" to "Tue, 03 Dec 2024 03:44:20 GMT",
                "ETag" to "\"5B3C1A2E053D763E1B002CC607C5A0FE\"",
                "x-oss-hash-crc64ecma" to "12345678901234567890",
                "x-oss-storage-class" to "Archive",
                "x-oss-restore" to "ongoing-request=\"false\", expiry-date=\"Sun, 16 Apr 2017 08:12:33 GMT\"",
                "X-Oss-Meta-Author" to "alice",
                "x-oss-meta-camera" to "X100",
                "x-oss-request-id" to "rid",
            ),
        )
        assertEquals(1_887_436L, meta.size)
        assertEquals("image/jpeg", meta.contentType)
        assertEquals(1_733_197_460_000L, meta.lastModifiedMillis)
        assertEquals("5B3C1A2E053D763E1B002CC607C5A0FE", meta.eTag)
        assertEquals("12345678901234567890", meta.crc64)
        assertEquals(StorageClass.Archive, meta.storageClass)
        assertEquals(mapOf("author" to "alice", "camera" to "X100"), meta.userMeta)
        assertEquals(true, meta.restored)
    }

    @Test
    fun restoredFlag() {
        assertNull(OssMappers.objectMeta("k", mapOf("Content-Length" to "1")).restored)
        assertEquals(false, OssMappers.objectMeta("k", mapOf("x-oss-storage-class" to "ColdArchive")).restored)
        assertEquals(
            false,
            OssMappers.objectMeta("k", mapOf("x-oss-storage-class" to "Archive", "x-oss-restore" to "ongoing-request=\"true\"")).restored,
        )
    }

    @Test
    fun storageClassAndAcl() {
        assertEquals(StorageClass.Standard, OssMappers.storageClass(null))
        assertEquals(StorageClass.IA, OssMappers.storageClass("IA"))
        assertEquals(StorageClass.DeepColdArchive, OssMappers.storageClass("DeepColdArchive"))
        assertEquals(StorageClass.Unknown, OssMappers.storageClass("Mystery"))
        assertEquals("ColdArchive", OssMappers.storageClassHeader(StorageClass.ColdArchive))
        assertNull(OssMappers.storageClassHeader(StorageClass.Unknown))
        assertEquals(Acl.PublicRead, OssMappers.acl("public-read"))
        assertEquals(Acl.PublicReadWrite, OssMappers.acl("public-read-write"))
        assertEquals(Acl.Private, OssMappers.acl("private"))
        assertEquals(Acl.Default, OssMappers.acl("default"))
        assertEquals(Acl.Unknown, OssMappers.acl("unsupported"))
        assertEquals(Acl.Unknown, OssMappers.acl(null))
    }

    @Test
    fun listPage_foldersMarkerSkipAndToken() {
        val page = OssMappers.listPage(
            prefix = "photos/",
            commonPrefixes = listOf("photos/2024/", "photos/2025/"),
            objects = listOf(
                OssMappers.RawObject("photos/", 0, null, null, null),
                OssMappers.RawObject("photos/a.jpg", 10, 5L, "\"E1\"", "IA"),
            ),
            truncated = true,
            nextMarker = "photos/a.jpg",
        )
        assertEquals(listOf("photos/2024/", "photos/2025/"), page.folders)
        assertEquals(listOf("photos/a.jpg"), page.objects.map { it.key })
        assertEquals("E1", page.objects[0].eTag)
        assertEquals(StorageClass.IA, page.objects[0].storageClass)
        assertEquals("photos/a.jpg", page.nextContinuationToken)
    }

    @Test
    fun listPage_rootKeepsObjectsAndEndsWithoutToken() {
        val page = OssMappers.listPage("", emptyList(), listOf(OssMappers.RawObject("a", 0, null, null, null)), false, "ignored")
        assertEquals(1, page.objects.size)
        assertNull(page.nextContinuationToken)
    }

    @Test
    fun listPage_truncatedWithoutNextMarkerUsesLastEntry() {
        val page = OssMappers.listPage("p/", listOf("p/z/"), listOf(OssMappers.RawObject("p/a", 1, null, null, null)), true, null)
        assertEquals("p/z/", page.nextContinuationToken)
    }

    @Test
    fun partSizeAdaptive() {
        val mib = 1024L * 1024
        assertEquals(1 * mib, OssMappers.partSize(6 * mib, null))
        assertEquals(1 * mib, OssMappers.partSize(900 * mib, null))
        assertEquals(2 * mib, OssMappers.partSize(1500 * mib, null))
        assertEquals(8 * mib, OssMappers.partSize(100_000 * mib, null))
        assertEquals(3 * mib, OssMappers.partSize(100 * mib, 3 * mib))
        assertEquals(100L * 1024, OssMappers.partSize(100 * mib, 10))
    }

    @Test
    fun contentRangeTotal() {
        assertEquals(2000L, SdkOssGateway.parseContentRangeTotal("bytes 100-1999/2000"))
        assertNull(SdkOssGateway.parseContentRangeTotal("bytes 0-1/*"))
        assertNull(SdkOssGateway.parseContentRangeTotal(null))
    }

    @Test
    fun endpoints() {
        assertEquals("oss-cn-hangzhou.aliyuncs.com", OssEndpoints.endpointHost("cn-hangzhou", app.yunxia.core.oss.EndpointMode.Public))
        assertEquals("oss-accelerate.aliyuncs.com", OssEndpoints.endpointHost("cn-hangzhou", app.yunxia.core.oss.EndpointMode.Accelerate))
        assertEquals("cn-shenzhen", OssEndpoints.normalizeRegion("oss-cn-shenzhen"))
        assertEquals("cn-shenzhen", OssEndpoints.normalizeRegion("oss-cn-shenzhen.aliyuncs.com"))
        assertEquals("img.example.com", OssEndpoints.normalizeDomain(" https://img.example.com// "))
        assertNull(OssEndpoints.normalizeDomain(" "))
    }
}

class ThrottledProgressTest {
    @Test
    fun throttlesToIntervalAndAlwaysEmitsCompletion() {
        var now = 0L
        val seen = ArrayList<Pair<Long, Long>>()
        val p = ThrottledProgress({ d, t -> seen += d to t }, intervalMs = 100, clock = { now })
        p.report(0, 1000)     // first: emitted
        now = 50; p.report(100, 1000) // throttled
        now = 120; p.report(200, 1000) // emitted
        now = 130; p.report(150, 1000) // backwards: dropped
        now = 140; p.report(1000, 1000) // completion: always emitted
        p.finish(1000, 1000) // already emitted
        assertEquals(listOf(0L to 1000L, 200L to 1000L, 1000L to 1000L), seen)
    }

    @Test
    fun finishEmitsWhenCompletionWasThrottledOrUnknownTotal() {
        val seen = ArrayList<Long>()
        val p = ThrottledProgress({ d, _ -> seen += d }, intervalMs = 100, clock = { 0L })
        p.report(10, 0)
        p.report(20, 0)
        p.finish(30, 30)
        assertEquals(listOf(10L, 30L), seen)
        assertTrue(seen.last() == 30L)
    }
}
