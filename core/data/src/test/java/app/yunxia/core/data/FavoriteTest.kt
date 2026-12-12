package app.yunxia.core.data

import app.yunxia.core.data.internal.store.AppJson
import app.yunxia.core.data.internal.store.FavoriteDto
import app.yunxia.core.data.internal.store.toDto
import app.yunxia.core.oss.BucketRef
import org.junit.Assert.*
import org.junit.Test

class FavoriteTest {
    private val a = BucketRef("docs", "cn-shanghai")
    private val b = BucketRef("backup", "cn-shanghai")

    @Test fun previousFolderRecordsRemainReadable() {
        val json = """{"location":{"bucket":{"name":"docs","region":"cn-shanghai"},"prefix":"notes/"},"label":"笔记"}"""
        assertEquals(Favorite(Location(a, "notes/"), "笔记"), AppJson.decodeFromString(FavoriteDto.serializer(), json).toModel())
    }

    @Test fun pinsKeepTheirExactObjectKeyAndDoNotReplaceParentOrAnotherBucket() {
        val folder = Favorite(Location(a, "notes/"), "笔记")
        val key = "notes/清单.md"
        val pins = listOf(folder).withFileFavorite(a, key, true).withFileFavorite(b, key, true)
            .withFileFavorite(a, key, true)
        assertEquals(3, pins.size)
        assertEquals(Favorite(folder.location, "清单.md", key), pins.last().toDto().toModel())
        val remaining = pins.withFileFavorite(a, key, false)
        assertEquals(listOf(folder, pins[1]), remaining)
        assertEquals(b, remaining.last().location.bucket)
    }
}
