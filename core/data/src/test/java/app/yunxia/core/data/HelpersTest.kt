package app.yunxia.core.data

import app.yunxia.core.data.internal.DownloadPolicy
import app.yunxia.core.data.internal.LockPolicy
import app.yunxia.core.data.internal.MB
import app.yunxia.core.data.internal.SharePolicy
import app.yunxia.core.data.internal.UploadNaming
import app.yunxia.core.data.internal.account.AccountRepositoryImpl
import app.yunxia.core.data.internal.objects.ObjectRepositoryImpl
import app.yunxia.core.data.internal.objects.parentPrefixOf
import app.yunxia.core.data.internal.objects.thumbnailProcess
import app.yunxia.core.oss.BucketRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.random.Random

class NamingTest {
    private val zone = ZoneOffset.ofHours(8)
    private val now = LocalDateTime.of(2026, 12, 10, 14, 30, 52).toInstant(zone).toEpochMilli()

    @Test
    fun keepTimestampRandom() {
        assertEquals("IMG_2041.heic", UploadNaming.targetName("IMG_2041.heic", NamingRule.Keep, now, zone))
        assertEquals("20261210-143052.heic", UploadNaming.targetName("IMG_2041.heic", NamingRule.Timestamp, now, zone))
        val random = UploadNaming.targetName("IMG_2041.heic", NamingRule.Random, now, zone, Random(1))
        assertTrue(random, Regex("[a-z0-9]{8}\\.heic").matches(random))
        assertEquals("20261210-143052", UploadNaming.targetName("README", NamingRule.Timestamp, now, zone))
    }

    @Test
    fun conflictSequence() {
        val seq = (0..3).map { UploadNaming.conflictName("photo.jpg", it) }
        assertEquals(listOf("photo.jpg", "photo (1).jpg", "photo (2).jpg", "photo (3).jpg"), seq)
        assertEquals("README (2)", UploadNaming.conflictName("README", 2))
        assertEquals(".env (1)", UploadNaming.conflictName(".env", 1))
        assertEquals("archive.tar (1).gz", UploadNaming.conflictName("archive.tar.gz", 1))
    }

    @Test
    fun sanitizeAndExtension() {
        assertEquals("a_b.txt", UploadNaming.sanitize(" a/b.txt "))
        assertEquals("未命名", UploadNaming.sanitize("  "))
        assertEquals("IMG_1.webp", UploadNaming.withExtension("IMG_1.heic", ".webp"))
    }
}

class LocationTest {
    private val b = BucketRef("photos", "cn-hangzhou")

    @Test
    fun crumbsParentChild() {
        val loc = Location(b, "2026/12/")
        assertEquals(listOf("", "2026/", "2026/12/"), loc.crumbs.map { it.prefix })
        assertEquals("12", loc.displayName)
        assertEquals(Location(b, "2026/"), loc.parent)
        assertEquals(Location(b, "2026/12/trip/"), loc.child("/trip/"))
        assertEquals("oss://photos/2026/12/", loc.ossPath)
        val root = Location(b)
        assertNull(root.parent)
        assertEquals("photos", root.displayName)
        assertEquals(listOf(root), root.crumbs)
    }

    @Test
    fun repeatedSlashesKeepTheExactObjectPrefix() {
        val dir = Location(b, "notes//draft/")
        assertEquals(listOf("", "notes/", "notes//", "notes//draft/"), dir.crumbs.map { it.prefix })
        assertEquals(Location(b, "notes//"), dir.parent)
        assertEquals(Location(b), Location(b, "/").parent)
        assertEquals("/", Location(b, "/").displayName)
    }

    @Test
    fun parsesOssPaths() {
        assertEquals("photos" to "2026/12/", OssPaths.parse("oss://photos/2026/12"))
        assertEquals("photos" to "", OssPaths.parse("oss://photos"))
        assertEquals("photos" to "a/b/", OssPaths.parse("  photos//a/b/ "))
        assertNull(OssPaths.parse("oss://"))
        assertEquals(Location(b, "x/"), OssPaths.toLocation("oss://photos/x", listOf(b)))
        assertNull(OssPaths.toLocation("oss://other/x", listOf(b)))
    }

    @Test
    fun parentPrefixes() {
        assertEquals("a/b/", parentPrefixOf("a/b/c.txt"))
        assertEquals("a/", parentPrefixOf("a/b/"))
        assertEquals("", parentPrefixOf("x.txt"))
    }
}

class LinkFormatterTest {
    @Test fun preservesSignedUrlAndEscapesUntrustedFileNames() {
        val url = "https://x/file?expires=10&signature=abc"
        assertEquals(
            "![a\\[a\\] b]($url)",
            LinkFormatter.format(url, "a[a]\nb.jpg", LinkFormat.Markdown),
        )
        assertEquals(
            "<img src=\"https://x/file?expires=10&amp;signature=abc\" alt=\"&quot; &amp; &lt;tag&gt;\">",
            LinkFormatter.format(url, "\" & <tag>.jpg", LinkFormat.Html),
        )
        assertEquals(
            "<a href=\"https://x/file?expires=10&amp;signature=abc\">&lt;name&gt;.pdf</a>",
            LinkFormatter.format(url, "<name>.pdf", LinkFormat.Html),
        )
    }

    @Test
    fun formats() {
        val url = "https://x/a.jpg"
        assertEquals(url, LinkFormatter.format(url, "a.jpg", LinkFormat.Url))
        assertEquals("![a](https://x/a.jpg)", LinkFormatter.format(url, "a.jpg", LinkFormat.Markdown))
        assertEquals("[doc.pdf](https://x/a.jpg)", LinkFormatter.format(url, "doc.pdf", LinkFormat.Markdown))
        assertEquals("<img src=\"https://x/a.jpg\" alt=\"a\">", LinkFormatter.format(url, "a.jpg", LinkFormat.Html))
        assertEquals("<a href=\"https://x/a.jpg\">doc.pdf</a>", LinkFormatter.format(url, "doc.pdf", LinkFormat.Html))
    }
}

class SharePolicyTest {
    @Test
    fun capsBySevenDaysAndSts() {
        assertEquals(604_800L, SharePolicy.maxExpirySeconds(null))
        assertEquals(3_600L, SharePolicy.maxExpirySeconds(3_600_000L))
        assertEquals(604_800L, SharePolicy.maxExpirySeconds(30L * 86_400_000L))
        assertEquals(0L, SharePolicy.maxExpirySeconds(-5_000L))
        assertEquals(3_600L, SharePolicy.cap(ShareExpiry.OneDay.seconds, 3_600L))
        assertEquals(86_400L, SharePolicy.cap(ShareExpiry.OneDay.seconds, 604_800L))
        assertEquals(1L, SharePolicy.cap(0, 604_800L))
    }

    @Test
    fun downloadConfirmation() {
        val s = AppSettings(downloadConfirmMb = 500, wifiOnlyThresholdMb = 200, bigDownloadWifiOnly = true)
        assertFalse(DownloadPolicy.shouldConfirm(100 * MB, s, metered = false))
        assertFalse(DownloadPolicy.shouldConfirm(300 * MB, s, metered = false))
        assertTrue(DownloadPolicy.shouldConfirm(300 * MB, s, metered = true))
        assertTrue(DownloadPolicy.shouldConfirm(500 * MB, s, metered = false))
        assertTrue(DownloadPolicy.needsWifi(201 * MB, s))
        assertFalse(DownloadPolicy.needsWifi(201 * MB, s.copy(bigDownloadWifiOnly = false)))
    }
}

class MiscTest {
    @Test
    fun masksAccessKeyId() {
        assertEquals("LTAI5t••••Kp3", AccountRepositoryImpl.maskAccessKeyId("LTAI5tAbCdEfGhIjKp3"))
        assertEquals("••••", AccountRepositoryImpl.maskAccessKeyId("ab"))
    }

    @Test
    fun thumbnailProcessString() {
        assertEquals("image/resize,m_lfit,w_256,h_256/format,webp", thumbnailProcess(256))
    }

    @Test
    fun utf8PrefixDropsCutCharacter() {
        val bytes = "你好世界".toByteArray(Charsets.UTF_8)
        assertEquals("你好", ObjectRepositoryImpl.decodeUtf8Prefix(bytes.copyOf(7)))
        assertEquals("你好世界", ObjectRepositoryImpl.decodeUtf8Prefix(bytes))
        assertEquals("abc", ObjectRepositoryImpl.decodeUtf8Prefix("abc".toByteArray()))
    }

    @Test
    fun lockPolicy() {
        val p = LockPolicy(initiallyLocked = true)
        assertTrue(p.locked.value)
        p.unlock()
        p.onBackground(0)
        p.onForeground(30_000, enabled = true, autoLockMinutes = 1)
        assertFalse(p.locked.value)
        p.onBackground(100_000)
        p.onForeground(160_000, enabled = true, autoLockMinutes = 1)
        assertTrue(p.locked.value)
        p.unlock()
        p.onBackground(0)
        p.onForeground(10_000_000, enabled = false, autoLockMinutes = 1)
        assertFalse(p.locked.value)
    }
}
