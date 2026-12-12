package app.yunxia.feature.browser

import app.yunxia.core.data.DeleteEstimate
import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FileKind
import app.yunxia.core.data.Location
import app.yunxia.core.data.SortField
import app.yunxia.core.data.SortOrder
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.StorageClass
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserLogicTest {
    private val bucket = BucketRef("my-bucket", "cn-hangzhou")
    private val root = Location(bucket)

    private fun file(name: String, size: Long = 1, modified: Long? = 0, kind: FileKind = FileKind.Other) =
        FileItem.File(name, bucket, "dir/$name", size, modified, null, StorageClass.Standard, kind)

    private fun folder(name: String) = FileItem.Folder(name, root.child(name))

    @Test fun filterKeepsFoldersAndMatchingKinds() {
        val items = listOf(
            folder("a"), file("x.jpg", kind = FileKind.Image), file("y.mp4", kind = FileKind.Video),
            file("z.pdf", kind = FileKind.Pdf), file("n.txt", kind = FileKind.Text), file("o.zip", kind = FileKind.Archive),
        )
        assertEquals(listOf("a", "x.jpg"), arrangeItems(items, TypeFilter.Images, SortOrder()).map { it.name })
        assertEquals(listOf("a", "y.mp4"), arrangeItems(items, TypeFilter.Videos, SortOrder()).map { it.name })
        assertEquals(listOf("a", "n.txt", "z.pdf"), arrangeItems(items, TypeFilter.Documents, SortOrder()).map { it.name })
        assertEquals(6, arrangeItems(items, TypeFilter.All, SortOrder()).size)
    }

    @Test fun spreadsheetsOpenDirectlyAndAppearInDocuments() {
        val name = "月度汇总.XLSX"
        val item = file(name, kind = app.yunxia.core.data.FileKinds.of(name))
        assertEquals(FileKind.Spreadsheet, item.kind)
        assertTrue(isPreviewable(item))
        assertEquals(listOf(item), arrangeItems(listOf(item), TypeFilter.Documents, SortOrder()))
        for (other in listOf("old.xls", "macros.xlsm", "archive.xlsx.zip")) {
            assertFalse(isPreviewable(file(other, kind = app.yunxia.core.data.FileKinds.of(other))))
        }
    }

    @Test fun foldersAlwaysComeFirst() {
        val items = listOf(file("a.txt"), folder("z"), file("b.txt"), folder("m"))
        val out = arrangeItems(items, TypeFilter.All, SortOrder(SortField.Size, ascending = false))
        assertEquals(listOf("m", "z"), out.take(2).map { it.name })
    }

    @Test fun sortByNameIsCaseInsensitiveAndReversible() {
        val items = listOf(file("b.txt"), file("A.txt"), file("c.txt"))
        assertEquals(listOf("A.txt", "b.txt", "c.txt"), arrangeItems(items, TypeFilter.All, SortOrder(SortField.Name, true)).map { it.name })
        assertEquals(listOf("c.txt", "b.txt", "A.txt"), arrangeItems(items, TypeFilter.All, SortOrder(SortField.Name, false)).map { it.name })
    }

    @Test fun sortByNameReversesFolderOrderToo() {
        val items = listOf(folder("a"), folder("b"))
        assertEquals(listOf("b", "a"), arrangeItems(items, TypeFilter.All, SortOrder(SortField.Name, false)).map { it.name })
        assertEquals(listOf("a", "b"), arrangeItems(items, TypeFilter.All, SortOrder(SortField.Size, false)).map { it.name })
    }

    @Test fun sortByModifiedAndSize() {
        val items = listOf(file("old", size = 5, modified = 10), file("new", size = 1, modified = 30), file("mid", size = 9, modified = 20), file("none", size = 2, modified = null))
        assertEquals(listOf("new", "mid", "old", "none"), arrangeItems(items, TypeFilter.All, SortOrder(SortField.Modified, false)).map { it.name })
        assertEquals(listOf("mid", "old", "none", "new"), arrangeItems(items, TypeFilter.All, SortOrder(SortField.Size, false)).map { it.name })
        assertEquals(listOf("new", "none", "old", "mid"), arrangeItems(items, TypeFilter.All, SortOrder(SortField.Size, true)).map { it.name })
    }

    @Test fun partialSortHintOnlyWhenMorePagesAndNotByName() {
        assertTrue(showPartialSortHint(SortOrder(SortField.Modified), hasMore = true))
        assertTrue(showPartialSortHint(SortOrder(SortField.Size), hasMore = true))
        assertFalse(showPartialSortHint(SortOrder(SortField.Name), hasMore = true))
        assertFalse(showPartialSortHint(SortOrder(SortField.Modified), hasMore = false))
        assertEquals("按时间排序只作用于已加载的 200 项", partialSortHint(SortOrder(SortField.Modified), 200))
        assertEquals("按大小排序只作用于已加载的 40 项", partialSortHint(SortOrder(SortField.Size), 40))
    }

    @Test fun dateSectionTitles() {
        val zone = ZoneOffset.UTC
        val dec8 = java.time.LocalDate.of(2026, 12, 8).atStartOfDay(zone).toInstant().toEpochMilli() + 3_600_000
        val now = java.time.LocalDate.of(2026, 12, 10).atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals("12月8日 周二", dateSectionTitle(dec8, now, zone))
        val lastYear = java.time.LocalDate.of(2025, 1, 6).atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals("2025年1月6日 周一", dateSectionTitle(lastYear, now, zone))
        assertEquals("更早", dateSectionTitle(null, now, zone))
    }

    @Test fun sectionsGroupConsecutiveDaysWhenSortedByTime() {
        val zone = ZoneOffset.UTC
        val d1 = java.time.LocalDate.of(2026, 12, 8).atStartOfDay(zone).toInstant().toEpochMilli()
        val d2 = d1 - 86_400_000
        val items = listOf(folder("f"), file("a", modified = d1 + 1000), file("b", modified = d1 + 500), file("c", modified = d2))
        val sections = buildSections(items, SortOrder(SortField.Modified, false), d1 + 86_400_000, zone)
        assertEquals(listOf("文件夹", "12月8日 周二", "12月7日 周一"), sections.map { it.title })
        assertEquals(listOf(1, 2, 1), sections.map { it.items.size })
        assertEquals(listOf("文件夹", "文件"), buildSections(items, SortOrder(), 0, zone).map { it.title })
    }

    @Test fun selectionSizeSumsFilesOnly() {
        val items = listOf(folder("d"), file("a", size = 100), file("b", size = 2_000), file("c", size = 30))
        val selected = setOf(items[0].selectionKey(), items[1].selectionKey(), items[2].selectionKey())
        assertEquals(2_100, selectedBytes(items, selected))
        assertEquals(0, selectedBytes(items, emptySet()))
        assertEquals(listOf("d", "a", "b"), selectedItems(items, selected).map { it.name })
    }

    @Test fun selectionKeysDoNotCollideBetweenFoldersAndFiles() {
        assertTrue(folder("x").selectionKey() != file("x").selectionKey())
    }

    @Test fun dragRangeIsInclusiveAndOrderIndependent() {
        val keys = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("b", "c", "d"), dragRange(keys, "b", "d"))
        assertEquals(listOf("b", "c", "d"), dragRange(keys, "d", "b"))
        assertEquals(listOf("c"), dragRange(keys, "c", "c"))
        assertTrue(dragRange(keys, "a", "zzz").isEmpty())
    }

    @Test fun deleteConfirmGating() {
        assertFalse(isDeleteConfirmEnabled(null, ""))
        assertTrue(isDeleteConfirmEnabled(DeleteEstimate(100, 1, null), ""))
        assertFalse(needsTypedConfirmation(100))
        assertTrue(needsTypedConfirmation(101))
        val big = DeleteEstimate(1_240, 10, true)
        assertFalse(isDeleteConfirmEnabled(big, ""))
        assertFalse(isDeleteConfirmEnabled(big, "124"))
        assertTrue(isDeleteConfirmEnabled(big, "1240"))
        assertTrue(isDeleteConfirmEnabled(big, " 1240 "))
    }

    @Test fun parseOssPathInsideBucket() {
        val ok = parseOssPath("oss://my-bucket/photos/2026", bucket) as PathParse.Ok
        assertEquals(Location(bucket, "photos/2026/"), ok.location)
        assertEquals(Location(bucket, ""), (parseOssPath("oss://my-bucket", bucket) as PathParse.Ok).location)
        assertEquals(Location(bucket, ""), (parseOssPath("  oss://my-bucket/  ", bucket) as PathParse.Ok).location)
        assertEquals(Location(bucket, "a/b/"), (parseOssPath("oss://my-bucket//a//b/", bucket) as PathParse.Ok).location)
    }

    @Test fun parseOssPathRejectsBadInput() {
        assertTrue(parseOssPath("my-bucket/photos", bucket) is PathParse.Invalid)
        assertTrue(parseOssPath("oss://other/photos", bucket) is PathParse.Invalid)
        assertTrue(parseOssPath("oss://", bucket) is PathParse.Invalid)
        assertTrue(parseOssPath("oss://my-bucket/a/../b", bucket) is PathParse.Invalid)
    }

    @Test fun ossPathRoundTrips() {
        val loc = Location(bucket, "a/b/")
        assertEquals(loc, (parseOssPath(loc.ossPath, bucket) as PathParse.Ok).location)
    }

    @Test fun nameValidation() {
        assertEquals("名称不能为空", validateName("  "))
        assertEquals("名称不能包含 /", validateName("a/b"))
        assertNull(validateName("新建文件夹"))
        assertEquals("名称没有变化", validateName("a.txt", current = "a.txt"))
        assertNull(validateName("b.txt", current = "a.txt"))
        assertEquals("名称不能是 . 或 ..", validateName(".."))
    }

    @Test fun renamePreselectsNameWithoutExtension() {
        assertEquals(0 until 8, renameSelection("IMG_2041.heic"))
        assertEquals(0 until 5, renameSelection("a.tar.gz"))
        assertEquals(0 until 6, renameSelection("README"))
        assertEquals(0 until 4, renameSelection(".env"))
    }

    @Test fun moveIntoSelfDetection() {
        val src = Location(bucket, "a/")
        assertTrue(isMoveIntoSelf("a/b/", Location(bucket, "a/b/c/"), src))
        assertTrue(isMoveIntoSelf("a/b/", Location(bucket, "a/b/"), src))
        assertFalse(isMoveIntoSelf("a/b/", Location(bucket, "a/bc/"), src))
        assertFalse(isMoveIntoSelf("a/b/", Location(BucketRef("other", "cn-hangzhou"), "a/b/"), src))
    }
}
