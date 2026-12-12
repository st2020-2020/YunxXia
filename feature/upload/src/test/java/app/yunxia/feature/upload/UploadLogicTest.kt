package app.yunxia.feature.upload

import app.yunxia.core.data.NamingRule
import app.yunxia.core.designsystem.component.FileTileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class UploadLogicTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = ZonedDateTime.of(2026, 12, 10, 14, 30, 52, 0, zone).toInstant().toEpochMilli()

    @Test
    fun keepRuleLeavesNameAlone() {
        assertEquals("IMG_2041.heic", previewName("IMG_2041.heic", NamingRule.Keep, now, zone))
    }

    @Test
    fun timestampRuleKeepsExtension() {
        assertEquals("20261210-143052.heic", previewName("IMG_2041.heic", NamingRule.Timestamp, now, zone))
        assertEquals("20261210-143052.gz", previewName("backup.tar.gz", NamingRule.Timestamp, now, zone))
    }

    @Test
    fun randomRuleKeepsExtensionAndHasNoOriginalName() {
        val name = previewName("IMG_2041.heic", NamingRule.Random, now, zone)
        assertEquals("k3x9q2m7.heic", name)
    }

    @Test
    fun namesWithoutUsableExtension() {
        assertEquals("20261210-143052", previewName("README", NamingRule.Timestamp, now, zone))
        assertEquals("20261210-143052", previewName(".env", NamingRule.Timestamp, now, zone))
        assertEquals("20261210-143052", previewName("trailing.", NamingRule.Timestamp, now, zone))
    }

    @Test
    fun previewLineMatchesSpec() {
        assertEquals(
            "IMG_2041.heic → 20261210-143052.heic",
            namingPreviewLine("IMG_2041.heic", NamingRule.Timestamp, now, zone),
        )
        assertEquals("IMG_2041.heic（保持原名）", namingPreviewLine("IMG_2041.heic", NamingRule.Keep, now, zone))
    }

    @Test
    fun folderNameValidation() {
        assertNull(validateFolderName("2026 旅行"))
        assertNotNull(validateFolderName("   "))
        assertNotNull(validateFolderName("a/b"))
        assertNotNull(validateFolderName(".."))
        assertNotNull(validateFolderName("x".repeat(256)))
    }

    @Test
    fun tileKinds() {
        assertEquals(FileTileKind.Image, tileKindFor("image/heic", "a.heic"))
        assertEquals(FileTileKind.Video, tileKindFor("video/mp4", "a.mp4"))
        assertEquals(FileTileKind.Pdf, tileKindFor(null, "a.PDF"))
        assertEquals(FileTileKind.Spreadsheet, tileKindFor("application/zip", "a.XLSX"))
        assertEquals(FileTileKind.Spreadsheet, tileKindFor("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "表格"))
        assertEquals(FileTileKind.Archive, tileKindFor("application/zip", "a.zip"))
        assertEquals(FileTileKind.Other, tileKindFor(null, "a.bin"))
    }
}
