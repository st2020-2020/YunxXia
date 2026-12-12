package app.yunxia.core.data

import androidx.datastore.preferences.core.preferencesOf
import app.yunxia.core.data.internal.store.AppJson
import app.yunxia.core.data.internal.store.DiscardUnownedUploadPath
import app.yunxia.core.data.internal.store.PrefsStore
import app.yunxia.core.data.internal.store.SettingsDto
import app.yunxia.core.data.internal.store.toDto
import app.yunxia.core.oss.BucketRef
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class HistoryRepositoryTest {
    private val history = HistoryRepository()
    private val a = BucketRef("notes", "cn-hangzhou")
    private val b = BucketRef("photos", "cn-shanghai")
    private val dir = Location(a, "docs/")
    private val position = ReadingProgress(7, .45f, "rev-3")
    private val state get() = history.observe("a").value

    @Test fun isolatesAccountsAndBucketsAndDeduplicatesByFullKey() {
        history.openFile("a", a, "docs/readme.md")
        history.saveProgress("a", a, "docs/readme.md", position)
        history.openFile("a", b, "docs/readme.md")
        history.openFile("a", a, "readme.md")
        history.openFile("a", a, "docs/readme.md")
        assertEquals(3, state.files.size)
        assertEquals(dir, state.files.first().parent)
        assertEquals(position, state.progress(a, "docs/readme.md"))
        assertNull(state.progress(b, "docs/readme.md"))
        assertNull(state.progress(a, "readme.md"))
        assertNull(history.observe("b").value.progress(a, "docs/readme.md"))
    }

    @Test fun pauseHidesExistingRecordsAndIgnoresAllNewVisits() {
        history.openFile("a", a, "one")
        history.openDirectory("a", dir)
        history.rememberQuery("a", "  docs/r  ")
        history.saveProgress("a", a, "one", position)
        history.setEnabled("a", false)
        history.openFile("a", a, "two")
        history.openDirectory("a", Location(a))
        history.rememberQuery("a", "secret")
        history.saveProgress("a", a, "one", ReadingProgress())
        assertNull(state.progress(a, "one"))
        assertTrue(state.files.isEmpty() && state.queries.isEmpty() && state.directories.isEmpty())
        assertEquals(Location(a), state.lastLocation(a))
        assertTrue(state.hasRecords)
        history.setEnabled("a", true)
        assertEquals("one", state.files.single().key)
        assertEquals(listOf("docs/r"), state.queries)
        assertEquals(dir, state.lastLocation(a))
        assertEquals(position, state.progress(a, "one"))
    }

    @Test fun selectiveClearAndLateUpdatesCannotRecreateData() {
        history.selectSpace("a", b)
        history.openFile("a", a, "one")
        history.openDirectory("a", dir)
        history.rememberQuery("a", "docs")
        history.rememberQuery("b", "two")
        history.clear("a", searchOnly = true)
        assertTrue(state.queries.isEmpty())
        assertEquals("one", state.files.single().key)
        history.clear("a")
        history.saveProgress("a", a, "one", position)
        assertFalse(state.hasRecords)
        assertEquals(b, state.selectedSpace)
        assertEquals(Location(a), state.lastLocation(a))
        assertEquals(listOf("two"), history.observe("b").value.queries)
        val previous = history.observe("b")
        history.forget("b")
        history.openFile("b", b, "two")
        assertFalse(previous.value.enabled)
        assertFalse(history.observe("b").value.hasRecords)
    }

    @Test fun recentListsAreBoundedAndRootIsNotARecentFolder() {
        repeat(60) {
            history.openDirectory("a", dir.child("note$it"))
            history.openFile("a", a, "note$it")
            history.rememberQuery("a", "note$it")
        }
        history.openDirectory("a", Location(a))
        history.rememberQuery("a", "note58")
        assertEquals("note58", state.queries.first())
        assertEquals(8, state.queries.distinct().size)
        assertEquals(6, state.directories.size)
        assertEquals(40, state.files.size)
        assertEquals(Location(a), state.lastLocation(a))
    }

    @Test fun persistenceRoundTripAndLegacySettings() {
        val doc = HistoryDoc(
            space = a.toDto(), directories = listOf(dir.toDto()), queries = listOf("文档"),
            files = listOf(ReadFileDto(a.toDto(), "手册.pdf", 7, .45f, "rev-3")),
        )
        val saved = HistoryDoc.decode(doc.encode())
        assertEquals(doc, saved)
        assertEquals(position, saved.visible().progress(a, "手册.pdf"))
        assertEquals(HistoryDoc(), HistoryDoc.decode("broken"))
    }

    @Test fun legacySettingsDiscardUnownedPathOnly() = runTest {
        val raw = """{"lastUploadLocation":{"bucket":{"name":"old"}},"autoLockMinutes":5,"unknown":true}"""
        val input = preferencesOf(PrefsStore.SETTINGS to raw)
        assertTrue(DiscardUnownedUploadPath.shouldMigrate(input))
        val migrated = DiscardUnownedUploadPath.migrate(input)
        assertFalse(DiscardUnownedUploadPath.shouldMigrate(migrated))
        val json = migrated[PrefsStore.SETTINGS]!!
        assertFalse(json.contains("old"))
        assertTrue(json.contains("unknown"))
        val settings = AppJson.decodeFromString(SettingsDto.serializer(), json).toModel()
        assertEquals(5, settings.autoLockMinutes)
        assertEquals(settings, settings.toDto().toModel())
    }

    @Test fun uploadPathsFollowAccountPauseAndClear() {
        history.rememberUpload("a", dir)
        history.rememberUpload("b", Location(b))
        assertEquals(dir, state.lastUpload)
        assertEquals(dir, state.lastLocation(a))
        history.setEnabled("a", false)
        assertNull(state.lastUpload)
        history.rememberUpload("a", Location(b, "other/"))
        history.setEnabled("a", true)
        assertEquals(dir, state.lastUpload)
        assertEquals(b, state.selectedSpace)
        history.clear("a")
        assertNull(state.lastUpload)
        assertEquals(Location(b), history.observe("b").value.lastUpload)
    }
}
