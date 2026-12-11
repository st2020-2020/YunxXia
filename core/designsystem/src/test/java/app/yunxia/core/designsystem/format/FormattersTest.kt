package app.yunxia.core.designsystem.format

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun ms(y: Int, m: Int, d: Int, h: Int, min: Int) =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun bytes() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("4 KB", formatBytes(4096))
        assertEquals("1.8 MB", formatBytes((1.8 * 1024 * 1024).toLong()))
        assertEquals("248 MB", formatBytes(248L * 1024 * 1024))
        assertEquals("1.2 GB", formatBytes((1.2 * 1024 * 1024 * 1024).toLong()))
        assertEquals("1 MB", formatBytes(1024L * 1024 - 10))
    }

    @Test fun dates() {
        val now = ms(2026, 12, 10, 22, 0)
        assertEquals("今天 21:14", formatShortDate(ms(2026, 12, 10, 21, 14), now, zone))
        assertEquals("12-08 21:14", formatShortDate(ms(2026, 12, 8, 21, 14), now, zone))
        assertEquals("2025-12-31", formatShortDate(ms(2025, 12, 31, 8, 0), now, zone))
    }

    @Test fun speedAndEta() {
        assertEquals("1.2 MB/s", formatSpeed((1.2 * 1024 * 1024).toLong()))
        assertEquals("还剩 3 秒", formatEta(3))
        assertEquals("还剩约 9 分钟", formatEta(540))
        assertEquals("还剩约 2 小时", formatEta(7200))
    }

    @Test fun counts() {
        assertEquals("12,904", formatCount(12_904))
        assertEquals("8.4 万", formatCount(84_000))
        assertEquals("210 万", formatCount(2_100_000))
        assertEquals("1.2 亿", formatCount(120_000_000))
    }

    @Test fun regions() {
        assertEquals("华东1（杭州）", regionDisplayName("cn-hangzhou"))
        assertEquals("新加坡", regionDisplayName("ap-southeast-1"))
        assertEquals("xx-unknown-9", regionDisplayName("xx-unknown-9"))
    }
}
