package app.yunxia.feature.preview.xlsx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridAxisTest {
    private val rows = Axis(30) { 20f }

    @Test fun keepsFrozenHitsSeparateWhileScrollingAndRevealingCells() {
        val axis = GridAxis(rows, frozen = 2, start = 10f, length = 120f, scale = 1f, scroll = 85f)
        val (header, body) = axis.slices()
        assertEquals(listOf(0, 1), header.indices)
        assertEquals(listOf(6, 7, 8, 9, 10), body.indices)
        assertEquals(-1, axis.index(9f))
        assertEquals(0, axis.index(10f))
        assertEquals(1, axis.index(49f))
        assertEquals(6, axis.index(50f))
        assertEquals(10, axis.index(129f))
        assertEquals(85f, axis.offsetToReveal(1, 1))
        assertEquals(80f, axis.offsetToReveal(6, 6))
        assertEquals(85f, axis.offsetToReveal(7, 8))
        assertEquals(100f, axis.offsetToReveal(10, 10))
        assertEquals(220f, axis.offsetToReveal(13, 19))
    }

    @Test fun temporarilyReleasesAnOversizeFreeze() {
        val axis = GridAxis(rows, frozen = 2, start = 0f, length = 80f, scale = 1f, scroll = 120f)
        assertEquals(listOf(6, 7, 8, 9), axis.slices().single().indices)
        assertEquals(6, axis.index(0f))
        assertEquals(0f, axis.offsetToReveal(0, 0))
    }

    @Test fun skipsHiddenRangesAndNeverPaintsFrozenCellsTwice() {
        val columns = Axis(16_384) { if (it in 2..16_380) 0f else 28.5f }
        for (scale in listOf(.55f, .913f, 1.3f, 2.5f)) {
            val axis = GridAxis(columns, frozen = 2, start = 70.5f, length = 350f, scale = scale, scroll = 0f)
            val (fixed, body) = axis.slices()
            assertEquals(listOf(0, 1), fixed.indices)
            assertEquals(listOf(16_381, 16_382, 16_383), body.indices)
            assertEquals(16_381, axis.index(body.from))
            assertEquals(fixed.until, body.from)
        }
        assertTrue(GridAxis(Axis(0) { 0f }, 0, 0f, 200f, 1f, 0f).slices().isEmpty())
    }
}
