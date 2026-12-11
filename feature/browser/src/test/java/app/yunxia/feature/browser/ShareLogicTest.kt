package app.yunxia.feature.browser

import app.yunxia.core.data.BucketSummary
import app.yunxia.core.data.Favorite
import app.yunxia.core.data.Location
import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.BucketStat
import app.yunxia.core.oss.StorageClass
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLogicTest {
    private val zone = ZoneOffset.UTC
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) =
        LocalDateTime.of(y, m, d, h, min).toInstant(zone).toEpochMilli()

    @Test fun customExpiry() {
        assertEquals(7_200L, customExpirySeconds(2, ExpiryUnit.Hours))
        assertEquals(1_800L, customExpirySeconds(30, ExpiryUnit.Minutes))
        assertEquals(259_200L, customExpirySeconds(3, ExpiryUnit.Days))
        assertNull(customExpirySeconds(0, ExpiryUnit.Days))
        assertNull(customExpirySeconds(null, ExpiryUnit.Days))
    }

    @Test fun expiryCap() {
        assertTrue(isExpiryAllowed(3_600, 5_400))
        assertFalse(isExpiryAllowed(86_400, 5_400))
        assertFalse(isExpiryAllowed(0, 5_400))
    }

    @Test fun initialExpiryIsLoweredToWhatAccountAllows() {
        assertEquals(86_400, initialExpiry(86_400, 604_800))
        assertEquals(3_600, initialExpiry(86_400, 5_400))
        assertEquals(1_800, initialExpiry(86_400, 1_800))
    }

    @Test fun durations() {
        assertEquals("7 天", formatDuration(604_800))
        assertEquals("1 小时", formatDuration(3_600))
        assertEquals("1 小时 30 分钟", formatDuration(5_400))
        assertEquals("30 分钟", formatDuration(1_800))
    }

    @Test fun expiryDescriptions() {
        val now = at(2026, 12, 10, 21, 0)
        assertEquals("今天 23:30 过期", describeExpiry(at(2026, 12, 10, 23, 30), now, zone))
        assertEquals("明天 14:30 过期", describeExpiry(at(2026, 12, 11, 14, 30), now, zone))
        assertEquals("12-17 21:00 过期", describeExpiry(at(2026, 12, 17, 21, 0), now, zone))
        assertEquals("永久有效 · 任何人都能访问", describeExpiry(null, now, zone))
    }

    @Test fun stsExpiryText() {
        val now = 1_000_000_000L
        assertNull(stsExpiryText(null, now))
        assertEquals("STS · 已过期", stsExpiryText(now - 1, now))
        assertEquals("STS · 还剩 20 分钟", stsExpiryText(now + 20 * 60_000L, now))
        assertEquals("STS · 还剩 5 小时", stsExpiryText(now + 5 * 3_600_000L + 1000, now))
        assertEquals("STS · 还剩 2 天", stsExpiryText(now + 2 * 86_400_000L + 1000, now))
    }

    @Test fun qrMatrixIncludesQuietZone() {
        val m = qrMatrix("https://example.com/a")
        assertEquals(m.width, m.height)
        for (i in 0 until 4) {
            for (j in 0 until m.width) assertFalse(m[i, j])
        }
    }

    // ---------- Buckets ----------

    private fun bucket(name: String, region: String, bytes: Long? = null) =
        BucketSummary(BucketRef(name, region), StorageClass.Standard, Acl.Private, bytes?.let { BucketStat(it, 1) })

    @Test fun bucketSearchIsCaseInsensitive() {
        val all = listOf(bucket("Photos", "cn-hangzhou"), bucket("docs", "cn-hangzhou"))
        assertEquals(listOf("Photos"), filterBuckets(all, "photo").map { it.ref.name })
        assertEquals(2, filterBuckets(all, "  ").size)
    }

    @Test fun favoritesFilterByLabelOrBucket() {
        val favs = listOf(
            Favorite(Location(BucketRef("alpha", "cn-hangzhou"), "x/"), "旅行"),
            Favorite(Location(BucketRef("beta", "cn-hangzhou"), "y/"), "文档"),
        )
        assertEquals(listOf("旅行"), filterFavorites(favs, "旅").map { it.label })
        assertEquals(listOf("文档"), filterFavorites(favs, "BET").map { it.label })
    }

    @Test fun bucketsGroupByRegionAndSort() {
        val all = listOf(bucket("b", "cn-shanghai", 5), bucket("a", "cn-hangzhou", 1), bucket("c", "cn-hangzhou", 9), bucket("d", "cn-hangzhou"))
        val byName = groupBuckets(all, BucketSort.Name)
        assertEquals(2, byName.size)
        val hz = byName.first { it.region == "cn-hangzhou" }
        assertEquals("华东1（杭州）", hz.title)
        assertEquals(listOf("a", "c", "d"), hz.buckets.map { it.ref.name })
        assertEquals(listOf("c", "a", "d"), groupBuckets(all, BucketSort.Size).first { it.region == "cn-hangzhou" }.buckets.map { it.ref.name })
    }
}
