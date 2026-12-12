package app.yunxia.feature.browser

import app.yunxia.core.data.BucketSummary
import app.yunxia.core.oss.Acl
import app.yunxia.core.oss.BucketRef
import app.yunxia.core.oss.BucketStat
import app.yunxia.core.oss.StorageClass
import org.junit.Assert.*
import org.junit.Test

class StorageHomeTest {
    private val first = BucketSummary(BucketRef("one", "cn-shanghai"), StorageClass.Standard, null, null)
    private val other = first.copy(ref = BucketRef("two", "cn-beijing"))

    @Test fun selectionSurvivesReorderingAndMissingSpaceFallsBack() {
        assertEquals(1, spaceIndex(listOf(other, first), "one"))
        assertEquals(0, spaceIndex(listOf(first), "gone"))
    }

    @Test fun swipingIsCircularButIgnoresTapsAndSingleSpace() {
        assertEquals(0, spaceAfterDrag(0, 1, 150f, 800f))
        assertEquals(0, spaceAfterDrag(0, 3, 12f, 900f))
        assertEquals(0, spaceAfterDrag(0, 3, -35f, -80f))
        assertEquals(1, spaceAfterDrag(0, 3, -35f, -800f))
        assertEquals(2, spaceAfterDrag(0, 3, 60f, 0f))
        assertEquals(0, spaceAfterDrag(2, 3, -60f, 0f))
    }

    @Test fun unknownUsageIsNotZeroAndPublicAccessStaysVisible() {
        assertFalse(spaceCaption(first).contains("已用"))
        val empty = first.copy(stat = BucketStat(0, 0), acl = Acl.PublicReadWrite)
        assertTrue(spaceCaption(empty).contains("0 B"))
        assertTrue(spaceCaption(empty).contains("公共读写"))
    }
}
