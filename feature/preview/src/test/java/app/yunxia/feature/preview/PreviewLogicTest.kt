package app.yunxia.feature.preview

import app.yunxia.core.data.FileItem
import app.yunxia.core.data.FileKind
import app.yunxia.core.data.Location
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.StorageClass
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewLogicTest {
    private val bucket = BucketRef("b", "cn-hangzhou")

    private fun file(key: String, kind: FileKind = FileKind.Image, sc: StorageClass = StorageClass.Standard) =
        FileItem.File(key.substringAfterLast('/'), bucket, key, 10, null, "e", sc, kind)

    @Test fun siblingIndexFindsCurrentAmongImagesOnly() {
        val items = listOf(
            FileItem.Folder("sub", Location(bucket, "a/sub/")),
            file("a/1.jpg"), file("a/notes.txt", FileKind.Text), file("a/2.jpg"), file("a/3.jpg"),
        )
        val g = buildGallery(items, file("a/3.jpg"))
        assertEquals(listOf("a/1.jpg", "a/2.jpg", "a/3.jpg"), g.images.map { it.key })
        assertEquals(2, g.index)
    }

    @Test fun galleryAddsCurrentWhenMissingAndDeduplicates() {
        val g = buildGallery(listOf(file("a/1.jpg"), file("a/1.jpg")), file("a/9.jpg"))
        assertEquals(listOf("a/9.jpg", "a/1.jpg"), g.images.map { it.key })
        assertEquals(0, g.index)
    }

    @Test fun parentPrefix() {
        assertEquals("a/b/", parentPrefix("a/b/c.jpg"))
        assertEquals("", parentPrefix("c.jpg"))
    }

    @Test fun subtitleFormatting() {
        val ms = java.time.ZonedDateTime.of(2026, 12, 8, 21, 14, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals("3 / 14 · 12月8日 21:14", imageSubtitle(3, 14, ms, ZoneOffset.UTC))
        assertEquals("1 / 1", imageSubtitle(1, 1, null))
        assertEquals("12月8日 09:05", formatPreviewDate(
            java.time.ZonedDateTime.of(2026, 12, 8, 9, 5, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli(), ZoneOffset.UTC,
        ))
    }

    @Test fun kindRouting() {
        assertEquals(PreviewKind.Image, routeFor(FileKind.Image, StorageClass.Standard))
        assertEquals(PreviewKind.Image, routeFor(FileKind.Image, StorageClass.Archive))
        assertEquals(PreviewKind.Video, routeFor(FileKind.Video, StorageClass.IA))
        assertEquals(PreviewKind.Audio, routeFor(FileKind.Audio, StorageClass.Standard))
        assertEquals(PreviewKind.Text, routeFor(FileKind.Text, StorageClass.Standard))
        assertEquals(PreviewKind.Pdf, routeFor(FileKind.Pdf, StorageClass.Standard))
        assertEquals(PreviewKind.Spreadsheet, routeFor(FileKind.Spreadsheet, StorageClass.Standard))
        assertEquals(PreviewKind.Archived, routeFor(FileKind.Spreadsheet, StorageClass.DeepColdArchive))
        assertEquals(PreviewKind.Spreadsheet, routeFor(FileKind.Spreadsheet, StorageClass.Archive, ignoreArchive = true))
        assertEquals(PreviewKind.Unsupported, routeFor(FileKind.Archive, StorageClass.Standard))
        assertEquals(PreviewKind.Unsupported, routeFor(FileKind.Other, StorageClass.Unknown))
        assertEquals(PreviewKind.Archived, routeFor(FileKind.Pdf, StorageClass.ColdArchive))
        assertEquals(PreviewKind.Pdf, routeFor(FileKind.Pdf, StorageClass.Archive, ignoreArchive = true))
    }

    @Test fun cacheKeysAreStableAndDistinct() {
        val f = file("a/1.jpg")
        assertEquals(imageCacheKey(f, false), imageCacheKey(f, false))
        assertTrue(imageCacheKey(f, false) != imageCacheKey(f, true))
    }

    @Test fun chunkLinesSplitsLongLinesAndStripsCr() {
        val lines = chunkLines("ab\r\n" + "x".repeat(10) + "\nz", maxChars = 4)
        assertEquals(listOf("ab", "xxxx", "xxxx", "xx", "z"), lines)
    }

    @Test fun clockFormatting() {
        assertEquals("1:05", formatClock(65_000))
        assertEquals("1:01:01", formatClock(3_661_000))
    }
}
